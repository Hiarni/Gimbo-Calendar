package de.luma.calendar

import android.app.Application
import android.content.res.Configuration
import de.luma.calendar.data.CalendarDatabase
import de.luma.calendar.reminders.ReminderScheduler
import de.luma.calendar.widget.CalendarWidgets
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.onEach

class CalendarApplication : Application(), androidx.work.Configuration.Provider {
    override val workManagerConfiguration: androidx.work.Configuration get() = androidx.work.Configuration.Builder().build()
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + kotlinx.coroutines.CoroutineExceptionHandler { _, error -> android.util.Log.e("GimboCalendar", "Background task failed", error) })
    var safetyNet = 0L
    @Volatile internal var notified = true
    val database by lazy { CalendarDatabase.open(this) }
    val deviceConnections by lazy { de.luma.calendar.integrations.DeviceCalendarConnections(this, scope) }
    @OptIn(kotlinx.coroutines.FlowPreview::class)
    override fun onCreate() {
        super.onCreate()
        appearance = appearance(resources.configuration)
        deviceConnections.refresh(widgets = false)
        try { de.luma.calendar.reminders.ReminderRepair.schedule(this) } catch (error: Exception) { android.util.Log.e("GimboCalendar", "Cannot schedule reminder repair", error) }
        scope.launch {
            var problems: Any? = null; var schedule: Any? = null
            CalendarDatabase.get(this@CalendarApplication).subscriptions().observe()
                .catch { android.util.Log.e("GimboCalendar", "Cannot observe calendar subscriptions", it) }
                .collect { list ->
                    list.map { Triple(it.calendarId, it.error, it.updatedAt) }.takeIf { it != problems }?.let { problems = it
                        logged("Cannot check subscription problems") { de.luma.calendar.reminders.Notices.subscriptions(this@CalendarApplication, list) } }
                    list.map { it.calendarId to (it.checkedAt == 0L) }.takeIf { it != schedule }?.let { schedule = it
                        de.luma.calendar.data.SubscribedCalendars.ids.value = list.map { it.calendarId }.toSet()
                        logged("Cannot schedule calendar subscriptions") { de.luma.calendar.integrations.SubscriptionSchedule.configure(this@CalendarApplication, list) } }
                }
        }
        scope.launch {
            try {
                de.luma.calendar.integrations.AttachmentStore.dropDeadTemps(this@CalendarApplication)
                val maintenance = getSharedPreferences("maintenance", MODE_PRIVATE); val now = System.currentTimeMillis()
                if (now - maintenance.getLong("attachments-cleaned", 0) !in 0 until 86_400_000L) {
                    de.luma.calendar.data.TrashRepository(CalendarDatabase.get(this@CalendarApplication), { de.luma.calendar.data.SettingsStore(this@CalendarApplication).trashDays() }, de.luma.calendar.data.TrashClock(this@CalendarApplication)::jump).purge()
                    de.luma.calendar.integrations.NoteImages.dropOld(this@CalendarApplication)
                    de.luma.calendar.integrations.AttachmentStore(this@CalendarApplication).collectGarbage()
                    maintenance.edit().putLong("attachments-cleaned", now).apply()
                }
            }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { android.util.Log.e("GimboCalendar", "Cannot clean unreferenced attachment copies", error) }
        }
        scope.launch {
            val pending = mutableSetOf<String>()
            CalendarDatabase.get(this@CalendarApplication).invalidationTracker.createFlow("events", "calendars", "event_exceptions", "tasks", "travel_plans", "event_categories", "notes", emitInitialState = false)
                .onEach { tables -> synchronized(pending) { pending += tables; if (tables.any { it != "calendars" && it != "event_categories" }) try { de.luma.calendar.reminders.ReminderRepair.soon(this@CalendarApplication) } catch (error: Exception) { android.util.Log.e("GimboCalendar", "Cannot plan reminder rebuild", error) } } }
                .debounce(800)
                .catch { android.util.Log.e("GimboCalendar", "Cannot observe local events", it) }
                .collect {
                    val changed = synchronized(pending) { pending.toSet().also { pending.clear() } }
                    if (changed.isEmpty()) return@collect
                    try {
                        if (changed.any { it in setOf("events", "event_exceptions") }) ReminderScheduler.rebuild(this@CalendarApplication)
                        if (changed.any { it in setOf("events", "event_exceptions", "tasks", "travel_plans", "notes") }) de.luma.calendar.reminders.ExtraReminderScheduler.rebuild(this@CalendarApplication)
                        CalendarWidgets.update(this@CalendarApplication)
                        synchronized(pending) { if (pending.isEmpty()) de.luma.calendar.reminders.ReminderRepair.done(this@CalendarApplication) }
                    } catch (cancelled: CancellationException) { throw cancelled }
                    catch (error: Exception) { android.util.Log.e("GimboCalendar", "Cannot refresh reminders/widgets", error) }
                }
        }
    }
    private var appearance: String? = null
    private fun appearance(configuration: Configuration) = "${configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK}|${configuration.locales.toLanguageTags()}|${configuration.fontScale}|${configuration.densityDpi}"
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val current = appearance(newConfig)
        if (appearance != null && current != appearance) scope.launch { logged("Cannot update widgets") { CalendarWidgets.update(this@CalendarApplication) } }
        appearance = current
    }
    override fun onTerminate() { deviceConnections.close(); scope.cancel(); super.onTerminate() }
}
internal suspend fun logged(what: String, block: suspend () -> Unit) {
    try { block() } catch (cancelled: CancellationException) { throw cancelled } catch (error: Exception) { android.util.Log.e("GimboCalendar", what, error) }
}

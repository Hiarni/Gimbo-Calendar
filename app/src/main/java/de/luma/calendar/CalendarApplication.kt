package de.luma.calendar

import android.app.Application
import android.content.res.Configuration
import de.luma.calendar.data.CalendarDatabase
import de.luma.calendar.data.observeSnapshot
import de.luma.calendar.reminders.ReminderScheduler
import de.luma.calendar.widget.CalendarWidgets
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged

class CalendarApplication : Application(), androidx.work.Configuration.Provider {
    override val workManagerConfiguration: androidx.work.Configuration get() = androidx.work.Configuration.Builder().build()
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + kotlinx.coroutines.CoroutineExceptionHandler { _, error -> android.util.Log.e("GimboCalendar", "Background task failed", error) })
    var safetyNet = 0L
    val deviceConnections by lazy { de.luma.calendar.integrations.DeviceCalendarConnections(this, scope) }
    override fun onCreate() {
        super.onCreate()
        appearance = appearance(resources.configuration)
        deviceConnections.refresh(widgets = false)
        scope.launch {
            try { de.luma.calendar.integrations.AttachmentStore(this@CalendarApplication).collectGarbage() }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { android.util.Log.e("GimboCalendar", "Cannot clean unreferenced attachment copies", error) }
            CalendarDatabase.get(this@CalendarApplication).observeSnapshot(background = true).distinctUntilChanged()
                .catch { android.util.Log.e("GimboCalendar", "Cannot observe local events", it) }
                .collectLatest {
                    try {
                        ReminderScheduler.rebuild(this@CalendarApplication)
                        de.luma.calendar.reminders.ExtraReminderScheduler.rebuild(this@CalendarApplication)
                        CalendarWidgets.update(this@CalendarApplication)
                    } catch (cancelled: CancellationException) { throw cancelled }
                    catch (error: Exception) { android.util.Log.e("GimboCalendar", "Cannot refresh reminders/widgets", error) }
                }
        }
    }
    private var appearance: String? = null
    private fun appearance(configuration: Configuration) = "${configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK}|${configuration.orientation}|${configuration.locales.toLanguageTags()}"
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

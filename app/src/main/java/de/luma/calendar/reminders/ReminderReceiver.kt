package de.luma.calendar.reminders

import android.content.*
import de.luma.calendar.CalendarApplication
import de.luma.calendar.logged
import de.luma.calendar.widget.CalendarWidgets
import kotlinx.coroutines.launch

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        launchAsync(context) {
                logged("Cannot handle reminder") {
                    if (intent.action == ReminderScheduler.SNOOZE) ReminderScheduler.snooze(context, intent)
                    else ReminderScheduler.notify(context, intent.getLongExtra("id", -1), intent.getLongExtra("start", 0), intent.getStringExtra("occurrenceKey"), intent.getIntExtra("minutes", -1).takeIf { it >= 0 }, intent.getLongExtra("snoozedAt", -1).takeIf { it >= 0 })
                }
                logged("Cannot schedule reminders") { ReminderScheduler.rebuild(context) }
                logged("Cannot schedule extra reminders") { ExtraReminderScheduler.rebuild(context) }
        }
    }
}
class RescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in setOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED,
                Intent.ACTION_MY_PACKAGE_REPLACED, "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED")) return
        launchAsync(context) {
                if (intent.action == "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED") ReminderScheduler.forgetArmed(context)
                if (intent.action == Intent.ACTION_TIME_CHANGED) ReminderLedger.forgetFuture(context)
                if (intent.action == Intent.ACTION_TIME_CHANGED) logged("Cannot align the trash") { de.luma.calendar.data.TrashRepository.of(context).align() }
                rebuildAll(context)
                if (intent.action == Intent.ACTION_TIME_CHANGED || intent.action == Intent.ACTION_TIMEZONE_CHANGED) CalendarWidgets.forgetAll()
                logged("Cannot update widgets") { CalendarWidgets.update(context) }
                if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) { Notices.installDone(context); Notices.settle(context) }
                if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) logged("Cannot schedule shared calendars") { de.luma.calendar.integrations.SharedCalendars.configureBackground(context) }
        }
    }
}

internal fun BroadcastReceiver.launchAsync(context: Context, block: suspend () -> Unit) {
    val result: BroadcastReceiver.PendingResult? = goAsync()
    (context.applicationContext as CalendarApplication).scope.launch { try { block() } finally { result?.finish() } }
}

internal suspend fun rebuildAll(context: Context) {
    logged("Cannot schedule reminders") { ReminderScheduler.rebuild(context) }
    logged("Cannot schedule extra reminders") { ExtraReminderScheduler.rebuild(context) }
    logged("Cannot schedule shift reminders") { ShiftReminders.rebuild(context) }
}

class ReminderRepairWorker(context: Context, parameters: androidx.work.WorkerParameters) : androidx.work.CoroutineWorker(context, parameters) {
    override suspend fun doWork(): androidx.work.ListenableWorker.Result {
        rebuildAll(applicationContext)
        logged("Cannot update widgets") { CalendarWidgets.update(applicationContext) }
        return androidx.work.ListenableWorker.Result.success()
    }
}

object ReminderRepair {
    private const val WORK = "reminder-repair"
    const val SOON = "reminder-rebuild"
    fun soon(context: Context) {
        val work = try { androidx.work.WorkManager.getInstance(context) } catch (_: IllegalStateException) { return }
        work.enqueueUniqueWork(SOON, androidx.work.ExistingWorkPolicy.REPLACE, androidx.work.OneTimeWorkRequestBuilder<ReminderRepairWorker>().setInitialDelay(10, java.util.concurrent.TimeUnit.SECONDS).build())
    }
    fun done(context: Context) { try { androidx.work.WorkManager.getInstance(context).cancelUniqueWork(SOON) } catch (_: IllegalStateException) { } }
    fun schedule(context: Context, sdk: Int = android.os.Build.VERSION.SDK_INT) {
        val prefs = context.getSharedPreferences("maintenance", Context.MODE_PRIVATE); val wanted = sdk in 31..32
        if (!wanted && !prefs.getBoolean(WORK, false)) return
        val work = try { androidx.work.WorkManager.getInstance(context) } catch (_: IllegalStateException) { return }
        if (wanted) work.enqueueUniquePeriodicWork(WORK, androidx.work.ExistingPeriodicWorkPolicy.KEEP, androidx.work.PeriodicWorkRequestBuilder<ReminderRepairWorker>(1, java.util.concurrent.TimeUnit.DAYS).build())
        else work.cancelUniqueWork(WORK)
        prefs.edit().putBoolean(WORK, wanted).apply()
    }
}

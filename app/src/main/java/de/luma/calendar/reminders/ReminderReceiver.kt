package de.luma.calendar.reminders

import android.content.*
import de.luma.calendar.CalendarApplication
import de.luma.calendar.logged
import de.luma.calendar.widget.CalendarWidgets
import kotlinx.coroutines.launch

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val result = goAsync()
        (context.applicationContext as CalendarApplication).scope.launch {
            try {
                logged("Cannot handle reminder") {
                    if (intent.action == ReminderScheduler.SNOOZE) ReminderScheduler.snooze(context, intent)
                    else ReminderScheduler.notify(context, intent.getLongExtra("id", -1), intent.getLongExtra("start", 0), intent.getStringExtra("occurrenceKey"), intent.getIntExtra("minutes", -1).takeIf { it >= 0 }, intent.getLongExtra("snoozedAt", -1).takeIf { it >= 0 })
                }
                logged("Cannot schedule reminders") { ReminderScheduler.rebuild(context) }
                logged("Cannot schedule extra reminders") { ExtraReminderScheduler.rebuild(context) }
                logged("Cannot update widgets") { CalendarWidgets.update(context) }
            } finally { result.finish() }
        }
    }
}
class RescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in setOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED,
                Intent.ACTION_MY_PACKAGE_REPLACED, "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED")) return
        val result = goAsync()
        (context.applicationContext as CalendarApplication).scope.launch {
            try {
                logged("Cannot schedule reminders") { ReminderScheduler.rebuild(context) }
                logged("Cannot schedule extra reminders") { ExtraReminderScheduler.rebuild(context) }
                logged("Cannot schedule shift reminders") { ShiftReminders.rebuild(context) }
                if (intent.action == Intent.ACTION_TIME_CHANGED || intent.action == Intent.ACTION_TIMEZONE_CHANGED) CalendarWidgets.forgetAll()
                logged("Cannot update widgets") { CalendarWidgets.update(context) }
                if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) logged("Cannot schedule shared calendars") { de.luma.calendar.integrations.SharedCalendars.configureBackground(context) }
            } finally { result.finish() }
        }
    }
}

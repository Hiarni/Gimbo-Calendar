package de.luma.calendar.reminders

import android.app.*
import android.content.*
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import de.luma.calendar.*
import de.luma.calendar.data.ShiftStore
import de.luma.calendar.i18n.*
import de.luma.calendar.model.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.*

object ShiftReminders {
    private val mutex = Mutex()
    private const val TAG = "luma://shift/"
    private const val DAY = "gimbo-shift-day"
    const val CHANNEL = "shift-reminders"
    private fun pending(context: Context, at: Instant = Instant.EPOCH): PendingIntent = PendingIntent.getBroadcast(context, 0,
        Intent(context, ShiftReminderReceiver::class.java).setData(Uri.parse("luma://shift-evening")).putExtra("at", at.toEpochMilli()), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    private fun sent(delivered: Collection<String>, plan: Long, day: String) = delivered.any { it.substringAfter('|') == "shift|$plan|$day" }
    private fun title(context: Context, day: ShiftDay): String {
        val locale = context.resources.configuration.locales[0]
        return day.date.format(Formats.shortDay(locale)) + ": " + ShiftWork.line(day) { it.format(Formats.time(context, locale)) }
    }
    private fun body(plan: ShiftPlan, day: ShiftDay) = listOfNotNull(plan.name, day.phase?.name).joinToString(" · ")
    private fun show(context: Context, plan: ShiftPlan, day: ShiftDay, silent: Boolean = false) {
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java).setData(Uri.parse("$TAG${plan.id}/open/${day.date}")).putExtra("date", day.date.toString()),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        try { NotificationManagerCompat.from(context).notify("$TAG${plan.id}", 1, Notices.builder(context, CHANNEL, NotificationCompat.CATEGORY_REMINDER).setContentTitle(title(context, day)).setContentText(body(plan, day))
            .addExtras(android.os.Bundle().apply { putString(DAY, day.date.toString()) }).setOnlyAlertOnce(silent).setContentIntent(open).setAutoCancel(true).build()) } catch (_: SecurityException) { }
    }
    private fun refreshShown(base: Context, plans: List<ShiftPlan>) {
        val context = AppLocale.wrap(base); val own = ShiftEngine.own(plans).filter { it.remind }
        runCatching { context.getSystemService(NotificationManager::class.java).activeNotifications.filter { it.tag?.startsWith(TAG) == true } }.getOrDefault(emptyList()).forEach { item ->
            val extras = item.notification.extras; val date = extras.getString(DAY)?.let(LocalDate::parse) ?: return@forEach
            val plan = own.firstOrNull { "$TAG${it.id}" == item.tag }; val day = plan?.day(date)?.takeIf(ShiftWork::works)
            if (plan == null || day == null) NotificationManagerCompat.from(context).cancel(item.tag, item.id)
            else if (title(context, day) != extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() || body(plan, day) != extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()) show(context, plan, day, silent = true)
        }
    }
    suspend fun rebuild(context: Context) = mutex.withLock {
        val now = ZonedDateTime.now(); val delivered = ReminderLedger.delivered(context)
        val since = maxOf(now.minusNanos(ReminderLedger.GRACE_MILLIS * 1_000_000), now.toLocalDate().atStartOfDay(now.zone))
        val plans = ShiftStore(context).read()
        refreshShown(context, plans)
        val evening = ShiftWork.nextEvening(plans, since) { plan, at -> sent(delivered, plan.id, at.toLocalDate().plusDays(1).toString()) }?.toInstant()
        Notices.reminders(context, evening != null, "shifts")
        val next = evening ?: since.plusDays(60).toInstant().takeIf { de.luma.calendar.model.ShiftEngine.own(plans).any { it.remind } }
        if (next == null) context.getSystemService(AlarmManager::class.java).cancel(pending(context)) else ReminderScheduler.schedule(context, next, pending(context, next))
    }
    suspend fun notify(base: Context, atMillis: Long) = mutex.withLock {
        val context = AppLocale.wrap(base)
        val now = Instant.now(); val at = Instant.ofEpochMilli(atMillis)
        if (at > now.plusSeconds(60) || at.toEpochMilli() <= now.toEpochMilli() - ReminderLedger.GRACE_MILLIS) return@withLock
        val delivered = ReminderLedger.delivered(context)
        val due = ShiftWork.eveningDue(ShiftStore(context).read(), at.atZone(ZoneId.systemDefault())).map { (plan, day) -> Triple(plan, day, ReminderLedger.key("shift", plan.id, at, day.date.toString())) }.filter { !sent(delivered, it.first.id, it.second.date.toString()) && it.third !in delivered }
        if (due.isEmpty()) return@withLock
        ReminderLedger.mark(context, due.map { it.third }, now = now)
        if (!ReminderScheduler.notificationsAllowed(context)) return@withLock
        due.forEach { (plan, day) -> show(context, plan, day) }
    }
}
class ShiftReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        launchAsync(context) { logged("Cannot show shift reminder") { ShiftReminders.notify(context, intent.getLongExtra("at", 0)) }; logged("Cannot schedule shift reminders") { ShiftReminders.rebuild(context) } }
    }
}

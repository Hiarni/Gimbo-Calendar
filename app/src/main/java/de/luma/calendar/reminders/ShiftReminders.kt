package de.luma.calendar.reminders

import android.app.*
import android.content.*
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import de.luma.calendar.*
import de.luma.calendar.data.ShiftStore
import de.luma.calendar.i18n.*
import de.luma.calendar.model.ShiftWork
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.*

object ShiftReminders {
    private val mutex = Mutex()
    private const val CHANNEL = "shift-reminders"
    private fun pending(context: Context, at: Instant = Instant.EPOCH): PendingIntent = PendingIntent.getBroadcast(context, 0,
        Intent(context, ShiftReminderReceiver::class.java).setData(Uri.parse("luma://shift-evening")).putExtra("at", at.toEpochMilli()), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    private fun sent(delivered: Collection<String>, plan: Long, day: String) = delivered.any { it.substringAfter('|') == "shift|$plan|$day" }
    suspend fun rebuild(context: Context) = mutex.withLock {
        val now = ZonedDateTime.now(); val delivered = ReminderLedger.delivered(context)
        val since = maxOf(now.minusNanos(ReminderLedger.GRACE_MILLIS * 1_000_000), now.toLocalDate().atStartOfDay(now.zone))
        val next = ShiftWork.nextEvening(ShiftStore(context).read(), since) { plan, at -> sent(delivered, plan.id, at.toLocalDate().plusDays(1).toString()) }?.toInstant()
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
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CHANNEL, context.text("Schichterinnerungen"), NotificationManager.IMPORTANCE_DEFAULT))
        val locale = context.resources.configuration.locales[0]
        due.forEach { (plan, day) ->
            val tag = "luma://shift/${plan.id}"
            val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java).setData(Uri.parse("$tag/open/${day.date}")).putExtra("date", day.date.toString()),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val body = listOfNotNull(plan.name, day.phase?.name).joinToString(" · ")
            try { NotificationManagerCompat.from(context).notify(tag, 1, NotificationCompat.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(context.text("Morgen: %1\$s", ShiftWork.line(day) { it.format(Formats.time(context, locale)) })).setContentText(body).setContentIntent(open).setAutoCancel(true).build()) } catch (_: SecurityException) { }
        }
    }
}
class ShiftReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val result = goAsync(); (context.applicationContext as CalendarApplication).scope.launch {
            try { logged("Cannot show shift reminder") { ShiftReminders.notify(context, intent.getLongExtra("at", 0)) }; logged("Cannot schedule shift reminders") { ShiftReminders.rebuild(context) } } finally { result.finish() }
        }
    }
}

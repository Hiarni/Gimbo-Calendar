package de.luma.calendar.reminders

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.room.withTransaction
import de.luma.calendar.MainActivity
import de.luma.calendar.R
import de.luma.calendar.data.CalendarDatabase
import de.luma.calendar.model.*
import de.luma.calendar.i18n.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.time.*
import java.time.format.DateTimeFormatter

object ReminderScheduler {
    private val mutex = Mutex()
    const val CHANNEL = "calendar-reminders"
    const val SNOOZE = "de.luma.calendar.SNOOZE"
    private fun preferences(context: Context) = context.getSharedPreferences("event-alarm-state", Context.MODE_PRIVATE)
    fun unrestricted(context: Context): Boolean = context.getSystemService(android.os.PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)
    fun batteryIntent(context: Context) = Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, android.net.Uri.parse("package:${context.packageName}"))
    fun precise(context: Context): Boolean = Build.VERSION.SDK_INT < 31 || context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
    fun notificationsAllowed(context: Context): Boolean =
        (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) && NotificationManagerCompat.from(context).areNotificationsEnabled()

    fun forgetArmed(context: Context) { preferences(context).edit().remove("scheduled-at").commit() }
    @Volatile internal var settled = false
    private fun armedAlready(context: Context, identity: String): Boolean = identity.split('/').takeIf { it.size == 2 }?.let { (id, minutes) ->
        PendingIntent.getBroadcast(context, 0, Intent(context, ReminderReceiver::class.java).setData(Uri.parse("luma://reminder/$id/$minutes")), PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE) != null } == true
    private fun pending(context: Context, id: Long, minutes: Int? = null, start: Instant = Instant.EPOCH, key: String? = null, snoozedAt: Long? = null): PendingIntent = PendingIntent.getBroadcast(context, 0,
        Intent(context, ReminderReceiver::class.java).setData(Uri.parse("luma://${if (snoozedAt == null) "reminder" else "snoozed"}/$id" + (minutes?.let { "/$it" } ?: "")))
            .putExtra("id", id).putExtra("start", start.toEpochMilli()).putExtra("occurrenceKey", key).putExtra("minutes", minutes ?: -1).putExtra("snoozedAt", snoozedAt ?: -1),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    internal fun schedule(context: Context, trigger: Instant, intent: PendingIntent) {
        val alarm = context.getSystemService(AlarmManager::class.java)
        if (precise(context)) {
            try { alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger.toEpochMilli(), intent) }
            catch (_: SecurityException) { alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger.toEpochMilli(), intent) }
        } else alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger.toEpochMilli(), intent)
    }
    internal fun deliveryKey(occurrence: Occurrence, minutes: Int, trigger: Instant): String =
        ReminderLedger.key("event", occurrence.event.id, trigger, if (occurrence.event.allDay) "$minutes|day:${occurrence.start.toLocalDate()}T${occurrence.event.allDayReminderTime}" else "$minutes|${occurrence.key}")
    private class Alarm(val at: Instant, val identity: String?, val detail: String = "", val set: () -> Unit)
    private data class Snooze(val id: Long, val minutes: Int, val start: Long, val key: String, val original: Long, val fireAt: Long, val day: String = "") {
        val identity get() = "$id/$minutes"
        fun json() = JSONObject().put("id", id).put("minutes", minutes).put("start", start).put("key", key).put("original", original).put("fireAt", fireAt).put("day", day)
    }
    private fun snoozes(context: Context): List<Snooze> = runCatching {
        JSONArray(preferences(context).getString("snoozes", "[]")).let { a -> require(a.length() <= 400); (0 until a.length()).map { i -> val r = a.getJSONObject(i); Snooze(r.getLong("id"), r.getInt("minutes"), r.getLong("start"), r.getString("key"), r.getLong("original"), r.getLong("fireAt"), r.optString("day")) } }
    }.getOrDefault(emptyList())
    private fun writeSnoozes(context: Context, values: List<Snooze>) { if (!preferences(context).edit().putString("snoozes", JSONArray(values.map { it.json() }).toString()).commit()) android.util.Log.w("GimboCalendar", "Cannot store reminder state") }
    private fun validSnooze(record: Snooze, events: List<Event>, exceptions: List<EventException>): Occurrence? {
        val event = events.firstOrNull { it.id == record.id } ?: return null
        val date = Instant.ofEpochMilli(record.start).atZone(ZoneId.systemDefault()).toLocalDate()
        return EventEngine.occurrences(listOf(event), date.minusDays(1), date.plusDays(2), exceptions = exceptions).filter {
            record.minutes in it.event.reminderOffsets && if (record.day.isNotEmpty()) it.event.allDay && it.start.toLocalDate().toString() == record.day
            else it.start.toInstant().toEpochMilli() == record.start && it.event.reminderAt(it, record.minutes).toEpochMilli() == record.original
        }.let { found -> found.firstOrNull { it.key == record.key } ?: found.firstOrNull() }
    }
    suspend fun moveSnoozes(context: Context, from: Long, to: Long, originalStart: String) = mutex.withLock {
        val current = snoozes(context); val moved = current.filter { it.id == from && it.key.substringAfter('/') >= originalStart }
        if (from == to || moved.isEmpty()) return@withLock
        val alarm = context.getSystemService(AlarmManager::class.java)
        moved.forEach { alarm.cancel(pending(context, it.id, it.minutes, snoozedAt = it.fireAt)) }
        writeSnoozes(context, current - moved.toSet() + moved.map { it.copy(id = to, key = "$to/${it.key.substringAfter('/')}") })
    }
    suspend fun cancel(context: Context, event: Event) = mutex.withLock {
        val alarm = context.getSystemService(AlarmManager::class.java)
        val identities = preferences(context).getStringSet("scheduled", emptySet()).orEmpty()
        identities.filter { it.startsWith("${event.id}/") }.forEach { alarm.cancel(pending(context, event.id, it.substringAfter('/').toInt())) }
        event.reminderOffsets.forEach { alarm.cancel(pending(context, event.id, it)) }
        snoozes(context).filter { it.id == event.id }.forEach { alarm.cancel(pending(context, it.id, it.minutes, snoozedAt = it.fireAt)) }
        val stamps = preferences(context).getStringSet("scheduled-at", emptySet()).orEmpty()
        preferences(context).edit().putStringSet("scheduled", identities.filterNot { it.startsWith("${event.id}/") }.toSet()).putStringSet("scheduled-at", stamps.filterNot { it.startsWith("${event.id}/") }.toSet()).apply()
        NotificationManagerCompat.from(context).cancel(event.id.toString(), 1)
    }
    suspend fun rebuild(context: Context) = mutex.withLock {
        val alarm = context.getSystemService(AlarmManager::class.java)
        val now = Instant.now()
        val database = CalendarDatabase.get(context)
        val (events, exceptions) = database.withTransaction { database.events().all() to database.exceptions().all() }
        val previous = preferences(context).getStringSet("scheduled", emptySet()).orEmpty().toSet()
        val byEvent = exceptions.groupBy { it.eventId }
        val oldest = java.time.LocalDate.now().minusDays(2).toString()
        if (!preferences(context).getBoolean("legacy-cleared", false)) { events.forEach { alarm.cancel(pending(context, it.id)) }; preferences(context).edit().putBoolean("legacy-cleared", true).apply() }
        dismissMoved(context, events, byEvent)
        val ready = ReminderLedger.ready(context, "events"); val delivered = ReminderLedger.delivered(context); val armed = ReminderLedger.armed(context); val catching = ready && notificationsAllowed(context); val seen = mutableListOf<String>(); val upcoming = mutableListOf<String>()
        fun due(id: Long, r: EventEngine.ScheduledReminder): Instant? {
            val key = deliveryKey(r.occurrence, r.minutes, r.trigger)
            if (!ready && r.trigger <= now) seen += key
            if (r.trigger > now) upcoming += key
            return ReminderLedger.due(r.trigger, r.occurrence.end.toInstant(), now, !catching || ReminderLedger.has(delivered, key) || !ReminderLedger.has(armed, key))
        }
        fun following(e: Event, own: List<EventException>, first: EventEngine.ScheduledReminder) {
            var last = first
            repeat(8) {
                if (e.repeat == de.luma.calendar.model.Repeat.NONE || last.trigger > now.plusSeconds(ReminderLedger.FOLLOWING_SECONDS)) return
                last = EventEngine.nextReminders(e, last.trigger, exceptions = own).firstOrNull { it.minutes == first.minutes } ?: return
                if (last.trigger > now) upcoming += deliveryKey(last.occurrence, last.minutes, last.trigger)
            }
        }
        val reminders = events.filter { it.reminderOffsets.isNotEmpty() || byEvent.containsKey(it.id) }.filterNot { it.repeat == de.luma.calendar.model.Repeat.NONE && it.end.take(10) < oldest }.flatMap { e ->
            val own = byEvent[e.id].orEmpty()
            EventEngine.nextReminders(e, now.minusMillis(ReminderLedger.GRACE_MILLIS), exceptions = own).mapNotNull { first ->
            var r: EventEngine.ScheduledReminder? = first; var steps = 0
            while (r != null) { val hit = r; val at = due(e.id, hit); if (at != null) following(e, own, hit); if (at != null) return@mapNotNull Alarm(at, "${e.id}/${hit.minutes}", "${hit.occurrence.start.toInstant().toEpochMilli()}|${hit.occurrence.key}") { schedule(context, at, pending(context, e.id, hit.minutes, hit.occurrence.start.toInstant(), hit.occurrence.key)) }
                r = EventEngine.nextReminders(e, if (steps++ < 8) hit.trigger else now, exceptions = own).firstOrNull { it.minutes == hit.minutes } }
            null
        } }
        val waiting = mutableListOf<Snooze>()
        val retained = snoozes(context).mapNotNull { r ->
            alarm.cancel(pending(context, r.id, r.minutes, snoozedAt = r.fireAt))
            val o = validSnooze(r, events, exceptions)?.takeIf { it.end.toInstant().isAfter(now) }
            if (o == null) { if (r.fireAt > now.toEpochMilli() - ReminderLedger.SNOOZE_KEEP_MILLIS) waiting += r; return@mapNotNull null }
            if (r.fireAt <= now.toEpochMilli() && !(catching && r.fireAt > now.toEpochMilli() - ReminderLedger.GRACE_MILLIS)) { if (r.fireAt > now.toEpochMilli() - ReminderLedger.SNOOZE_KEEP_MILLIS) waiting += r; null }
            else r.copy(start = o.start.toInstant().toEpochMilli(), key = o.key, original = o.event.reminderAt(o, r.minutes).toEpochMilli())
        }
        writeSnoozes(context, retained + waiting)
        if (!ready) ReminderLedger.mark(context, seen, "events", now)
        ReminderLedger.arm(context, upcoming, now)
        val chosen = AlarmBudget.plan(context, "events", reminders + retained.map { r -> Instant.ofEpochMilli(r.fireAt).coerceAtLeast(now).let { at -> Alarm(at, null) { schedule(context, at, pending(context, r.id, r.minutes, Instant.ofEpochMilli(r.start), r.key, r.fireAt)) } } }) { it.at }
        val identities = chosen.mapNotNull { it.identity }.toSet()
        val exact = precise(context); val stamped = preferences(context).getStringSet("scheduled-at", emptySet()).orEmpty()
        val kept = stamped.filterTo(HashSet()) { it.substringBefore('@') in identities }
        if (identities != previous || kept.size != stamped.size) { if (!preferences(context).edit().putStringSet("scheduled", identities).putStringSet("scheduled-at", kept).commit()) android.util.Log.w("GimboCalendar", "Cannot store reminder state") }
        (previous - identities).forEach { key -> val parts = key.split('/'); if (parts.size == 2) alarm.cancel(pending(context, parts[0].toLong(), parts[1].toInt())) }
        fun stamp(item: Alarm) = item.identity?.let { "$it@${item.at.toEpochMilli()}@$exact@${item.detail}" }
        val stamps = chosen.mapNotNull(::stamp).toSet()
        chosen.forEach { item -> if (stamp(item)?.takeIf { it in kept && settled && item.at > now.plusSeconds(60) && armedAlready(context, item.identity!!) } == null) item.set() }
        if (stamps != kept) { if (!preferences(context).edit().putStringSet("scheduled-at", stamps).commit()) android.util.Log.w("GimboCalendar", "Cannot store reminder state") }
        settled = true
        Notices.reminders(context, identities.isNotEmpty() || retained.isNotEmpty())
    }
    val SNOOZE_DELAYS = listOf(10, 60)
    suspend fun snooze(context: Context, intent: Intent) = mutex.withLock {
        val id = intent.getLongExtra("id", -1)
        try { snoozeLocked(context, intent, id) } finally { NotificationManagerCompat.from(context).cancel(id.toString(), 1) }
    }
    private suspend fun snoozeLocked(context: Context, intent: Intent, id: Long) {
        val minutes = intent.getIntExtra("minutes", -1)
        val delay = intent.getIntExtra("delay", 10).takeIf { it in SNOOZE_DELAYS } ?: return
        val now = Instant.now()
        val record = Snooze(id, minutes, intent.getLongExtra("start", 0), intent.getStringExtra("occurrenceKey") ?: return, intent.getLongExtra("original", 0), now.plusSeconds(delay * 60L).toEpochMilli(), intent.getStringExtra("day").orEmpty())
        val db = CalendarDatabase.get(context)
        val (events, exceptions) = db.withTransaction { db.events().all() to db.exceptions().all() }
        val end = validSnooze(record, events, exceptions)?.end?.toInstant() ?: return
        if (!end.isAfter(now.plusSeconds(60))) return
        val snoozed = record.copy(fireAt = minOf(record.fireAt, end.minusSeconds(60).toEpochMilli()))
        val existing = snoozes(context)
        val values = existing.filterNot { it.identity == snoozed.identity } + snoozed
        if (values.size > 400) return
        writeSnoozes(context, values)
        if (existing.none { it.identity == record.identity }) AlarmBudget.add(context, "events")
        schedule(context, Instant.ofEpochMilli(snoozed.fireAt), pending(context, id, minutes, Instant.ofEpochMilli(snoozed.start), snoozed.key, snoozed.fireAt))
    }
    suspend fun notify(baseContext: Context, id: Long, startMillis: Long, occurrenceKey: String? = null, offset: Int? = null, snoozedAt: Long? = null) = mutex.withLock {
        val context = AppLocale.wrap(baseContext)
        val db = CalendarDatabase.get(context)
        val (parent, exceptions) = db.withTransaction { db.events().find(id) to db.exceptions().forEvent(id) }
        if (parent == null) return@withLock
        val start = Instant.ofEpochMilli(startMillis)
        val date = start.atZone(ZoneId.systemDefault()).toLocalDate()
        val occurrences = EventEngine.occurrences(listOf(parent), date.minusDays(1), date.plusDays(2), exceptions = exceptions)
        val occurrence = occurrences.firstOrNull { it.start.toInstant() == start && (occurrenceKey == null || it.key == occurrenceKey) } ?: return@withLock
        val event = occurrence.event
        val minutes = offset ?: event.reminderOffsets.firstOrNull() ?: return@withLock
        if (minutes !in event.reminderOffsets) return@withLock
        val expected = event.reminderAt(occurrence, minutes)
        val now = Instant.now()
        if (occurrence.end.toInstant() < now || !notificationsAllowed(context)) return@withLock
        if (snoozedAt != null) {
            val record = snoozes(context).firstOrNull { it.id == id && it.minutes == minutes && it.fireAt == snoozedAt && it.key == occurrence.key } ?: return@withLock
            if (record.fireAt > now.plusSeconds(60).toEpochMilli() || record.original != expected.toEpochMilli()) return@withLock
            writeSnoozes(context, snoozes(context).filterNot { it.identity == record.identity })
        } else if (expected > now.plusSeconds(60)) return@withLock
        else { val key = deliveryKey(occurrence, minutes, expected); if (ReminderLedger.has(ReminderLedger.delivered(context), key)) return@withLock; ReminderLedger.mark(context, listOf(key), now = now) }
        val due = occurrences.filter { it.end.toInstant() >= now && it.event.reminderOffsets.any { offset -> it.event.reminderAt(it, offset) == expected } }
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java).setData(Uri.parse("luma://event/$id/${Uri.encode(occurrence.key)}"))
            .putExtra("date", date.toString()).putExtra("eventId", id).putExtra("occurrenceKey", occurrence.key), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        fun snooze(delay: Int) = PendingIntent.getBroadcast(context, 0, Intent(context, ReminderReceiver::class.java).setAction(SNOOZE).setData(Uri.parse("luma://snooze/$id/$minutes/${Uri.encode(occurrence.key)}/$delay"))
            .putExtra("id", id).putExtra("minutes", minutes).putExtra("start", startMillis).putExtra("occurrenceKey", occurrence.key).putExtra("original", expected.toEpochMilli()).putExtra("delay", delay).putExtra("day", if (event.allDay) occurrence.start.toLocalDate().toString() else ""), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val locale = context.resources.configuration.locales[0]
        fun line(item: Occurrence): String {
            val local = if (item.event.allDay) item.start.toLocalDateTime() else item.start.withZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime()
            val day = if (local.toLocalDate() == LocalDate.now()) "" else local.toLocalDate().format(Formats.shortDay(locale))
            return listOf(day, if (item.event.allDay) context.text("Ganztägig") else local.format(Formats.time(context, locale)), item.title, item.event.location).filter { it.isNotBlank() }.joinToString(" · ")
        }
        val builder = Notices.builder(context, CHANNEL, NotificationCompat.CATEGORY_EVENT)
            .setContentTitle(if (due.size > 1) context.plural("%1\$s Terminerinnerungen", due.size) else occurrence.title)
            .setContentText(if (due.size > 1) due.joinToString(" · ") { it.title } else line(occurrence)).setContentIntent(open)
        SNOOZE_DELAYS.filter { occurrence.end.toInstant() > now.plusSeconds(it * 60L) }.forEach { delay -> builder.addAction(R.drawable.ic_notification, context.text(if (delay == 10) "10 Min. später" else "1 Std. später"), snooze(delay)) }
        if (due.size > 1) builder.setStyle(NotificationCompat.InboxStyle().also { inbox -> due.forEach { inbox.addLine(line(it)) } })
        else occurrence.event.notes.trim().takeIf { it.isNotEmpty() }?.let { builder.setStyle(NotificationCompat.BigTextStyle().bigText(line(occurrence) + "\n" + it.take(400))) }
        builder.addExtras(marks(occurrence).apply { if (due.size > 1) remove(ORIGINAL_START) })
        try { NotificationManagerCompat.from(context).notify(id.toString(), 1, builder.build()) } catch (_: SecurityException) { }
    }
    const val ORIGINAL_START = "de.luma.calendar.originalStart"
    private const val SHOWN_START = "de.luma.calendar.shownStart"
    private const val SHOWN_KEY = "de.luma.calendar.shownKey"
    private const val SHOWN_DAY = "de.luma.calendar.shownDay"
    internal fun marks(o: Occurrence) = android.os.Bundle().apply {
        o.originalStart?.let { putString(ORIGINAL_START, it) }
        putLong(SHOWN_START, o.start.toInstant().toEpochMilli()); putString(SHOWN_KEY, o.key); if (o.event.allDay) putString(SHOWN_DAY, o.start.toLocalDate().toString())
    }
    internal fun dismissMoved(context: Context, events: List<Event>, exceptions: Map<Long, List<EventException>>, prefix: String = "") {
        val shown = runCatching { context.getSystemService(android.app.NotificationManager::class.java).activeNotifications.filter { it.id == 1 && it.notification.extras.containsKey(SHOWN_START) } }.getOrDefault(emptyList())
        if (shown.isEmpty()) return
        val byId = events.associateBy { it.id }
        shown.forEach { item ->
            val id = item.tag?.takeIf { it.startsWith(prefix) }?.removePrefix(prefix)?.toLongOrNull() ?: return@forEach
            val event = byId[id]
            val extras = item.notification.extras; val start = extras.getLong(SHOWN_START); val day = extras.getString(SHOWN_DAY)
            val date = day?.let(java.time.LocalDate::parse) ?: Instant.ofEpochMilli(start).atZone(ZoneId.systemDefault()).toLocalDate()
            val valid = event != null && EventEngine.occurrences(listOf(event), date.minusDays(1), date.plusDays(2), exceptions = exceptions[event.id].orEmpty()).any {
                if (day != null) it.event.allDay && it.start.toLocalDate().toString() == day else it.key == extras.getString(SHOWN_KEY) && it.start.toInstant().toEpochMilli() == start
            }
            if (!valid) NotificationManagerCompat.from(context).cancel(item.tag, 1)
        }
    }
}

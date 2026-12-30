package de.luma.calendar.reminders

import android.app.*
import android.content.*
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.room.withTransaction
import de.luma.calendar.*
import de.luma.calendar.data.*
import de.luma.calendar.i18n.*
import de.luma.calendar.model.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.*

object ExtraReminderScheduler {
    const val TASKS = "calendar-tasks"
    const val DEPARTURES = "calendar-departures"
    const val NOTES = "calendar-notes"
    private val KINDS = setOf("task", "travel", "note")
    private val mutex = Mutex()
    internal const val SNOOZED = "snoozed"
    private const val TASK_DUE = "gimbo-task-due"
    private fun dueMark(task: CalendarTask) = "${task.due}T${task.reminderTime}"
    fun identity(kind: String, id: Long): String { require(kind in KINDS && id > 0); return "luma://extras/$kind/$id" }
    private fun pending(context: Context, kind: String, id: Long, start: Instant = Instant.EPOCH, key: String? = null) = PendingIntent.getBroadcast(context, 0,
        Intent(context, ExtraReminderReceiver::class.java).setData(Uri.parse(identity(kind, id))).putExtra("kind", kind).putExtra("id", id).putExtra("start", start.toEpochMilli()).putExtra("key", key), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    fun taskTime(task: CalendarTask, zone: ZoneId = ZoneId.systemDefault()): Instant? = if (task.completed || task.due == null || task.reminderTime == null) null else LocalDate.parse(task.due).atTime(LocalTime.parse(task.reminderTime)).atZone(zone).toInstant()
    fun departure(event: Event, plan: TravelPlan, now: Instant, exceptions: List<EventException> = emptyList()): Pair<Occurrence, Instant>? {
        if (event.allDay) return null
        plan.checked(); val today = now.atZone(ZoneId.systemDefault()).toLocalDate()
        return EventEngine.occurrences(listOf(event), today.minusDays(2), today.plusYears(5), exceptions = exceptions, maxOccurrences = 20000)
            .asSequence().filter { !it.event.allDay }.map { it to it.start.toInstant().minusSeconds((plan.minutes + plan.buffer) * 60L) }.firstOrNull { it.second > now }
    }
    internal fun noteTime(note: CalendarNote, zone: ZoneId = ZoneId.systemDefault()): Instant? = if (note.archived) null else note.reminder?.let { LocalDateTime.parse(it).atZone(zone).toInstant() }
    private fun noteKey(note: CalendarNote, time: Instant) = ReminderLedger.key("note", note.id, time, "day:${note.reminder}")
    private fun taskEnd(time: Instant) = maxOf(time.atZone(ZoneId.systemDefault()).toLocalDate().plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant(), time.plusMillis(ReminderLedger.GRACE_MILLIS))
    private fun noteEnd(time: Instant) = time.plusSeconds(86_400)
    internal fun taskKey(task: de.luma.calendar.model.CalendarTask, time: Instant) = ReminderLedger.key("task", task.id, time, "day:${task.due}T${task.reminderTime}")
    suspend fun rebuild(context: Context) = mutex.withLock {
        val db = CalendarDatabase.get(context); val snapshot = db.withTransaction { db.integrations().travel().let { travel -> Triple(if (travel.isEmpty()) emptyList() else db.events().all(), if (travel.isEmpty()) emptyList() else db.exceptions().all(), db.tasks().all()) to (travel to db.notes().all()) } }
        val (data, rest) = snapshot; val (travel, notes) = rest; val (events, exceptions, tasks) = data
        val prefs = context.getSharedPreferences("extra-reminders", 0); val previous = prefs.getStringSet("scheduled", emptySet()).orEmpty()
        val alarm = context.getSystemService(AlarmManager::class.java)
        class Alarm(val kind: String, val id: Long, val start: Instant, val trigger: Instant, val key: String? = null)
        fun schedule(value: Alarm) = ReminderScheduler.schedule(context, value.trigger, pending(context, value.kind, value.id, value.start, value.key))
        val now = Instant.now(); val since = now.minusMillis(ReminderLedger.GRACE_MILLIS)
        val byId = tasks.associateBy { it.id }
        val stored = TaskSnoozes.all(context); val pendingSnoozes = stored.filter { it.fireAt > since.toEpochMilli() }
        val snoozed = pendingSnoozes.filter { TaskSnoozes.valid(it, byId[it.id]) }.associateBy { it.id }
        TaskSnoozes.retain(context, stored.filter { it.fireAt > now.toEpochMilli() - ReminderLedger.SNOOZE_KEEP_MILLIS }.map { it.id }.toSet())
        val ready = ReminderLedger.ready(context, "extras"); val delivered = ReminderLedger.delivered(context); val armed = ReminderLedger.armed(context); val catching = ready && ReminderScheduler.notificationsAllowed(context); val seen = mutableListOf<String>(); val upcoming = mutableListOf<String>()
        fun due(key: String, trigger: Instant, end: Instant): Instant? { if (!ready && trigger <= now) seen += key; if (trigger > now) upcoming += key; return ReminderLedger.due(trigger, end, now, !catching || ReminderLedger.has(delivered, key) || !ReminderLedger.has(armed, key)) }
        val planned = travel.mapNotNull { p -> events.firstOrNull { it.id == p.eventId }?.let { event ->
            var next = departure(event, p, since, exceptions); var steps = 0
            while (next != null) { val (o, time) = next; val at = due(ReminderLedger.key("travel", event.id, time, o.key), time, o.start.toInstant())
                if (at != null) { var last = time; var ahead = 0
                    while (event.repeat != Repeat.NONE && ahead++ < 8 && last <= now.plusSeconds(ReminderLedger.FOLLOWING_SECONDS)) { val (later, leave) = departure(event, p, last, exceptions) ?: break; if (leave > now) upcoming += ReminderLedger.key("travel", event.id, leave, later.key); last = leave } }
                if (at != null) return@let Alarm("travel", event.id, o.start.toInstant(), at, o.key)
                next = departure(event, p, if (steps++ < 8) time else now, exceptions) }
            null
        } } + tasks.mapNotNull { task -> snoozed[task.id]?.let { entry -> Instant.ofEpochMilli(entry.fireAt).let { fire ->
            val start = taskTime(task) ?: Instant.ofEpochMilli(entry.original)
            if (fire > now) Alarm("task", task.id, start, fire, SNOOZED)
            else if (catching && ReminderLedger.key("task-snooze", task.id, fire) !in delivered) Alarm("task", task.id, start, now, SNOOZED) else null
        } } ?: taskTime(task)?.let { time -> due(taskKey(task, time), time, taskEnd(time))?.let { Alarm("task", task.id, time, it) } } } +
            notes.mapNotNull { note -> noteTime(note)?.let { time -> due(noteKey(note, time), time, noteEnd(time))?.let { Alarm("note", note.id, time, it) } } }
        if (!ready) ReminderLedger.mark(context, seen, "extras", now)
        ReminderLedger.arm(context, upcoming, now)
        val alive = travel.filter { p -> events.any { it.id == p.eventId && !it.allDay } }.map { identity("travel", it.eventId) }.toSet() + tasks.filter { taskTime(it) != null }.map { identity("task", it.id) } + notes.filter { noteTime(it) != null }.map { identity("note", it.id) }
        val current = planned.map { identity(it.kind, it.id) }.toSet()
        val armedBefore = prefs.getStringSet("alarms", null) ?: previous
        (armedBefore + current).forEach { uri -> val segments = Uri.parse(uri).pathSegments; if (segments.size == 2 && segments[0] in KINDS) segments[1].toLongOrNull()?.takeIf { it > 0 }?.let { id -> alarm.cancel(pending(context, segments[0], id)) } }
        ReminderScheduler.dismissMoved(context, events, exceptions.groupBy { it.eventId }, identity("travel", 1).dropLast(1))
        (previous - alive).forEach { NotificationManagerCompat.from(context).cancel(it, 1) }
        val marks = tasks.filter { taskTime(it) != null }.associate { identity("task", it.id) to dueMark(it) }
        runCatching { context.getSystemService(NotificationManager::class.java).activeNotifications.filter { it.notification.extras.containsKey(TASK_DUE) } }.getOrDefault(emptyList())
            .filter { it.notification.extras.getString(TASK_DUE) != marks[it.tag] }.forEach { NotificationManagerCompat.from(context).cancel(it.tag, it.id) }
        tasks.filter { task -> taskTime(task)?.let { it > now && !ReminderLedger.has(delivered, taskKey(task, it)) } == true }.forEach { NotificationManagerCompat.from(context).cancel(identity("task", it.id), 1) }
        notes.filter { note -> noteTime(note)?.let { it > now && !ReminderLedger.has(delivered, noteKey(note, it)) } == true }.forEach { NotificationManagerCompat.from(context).cancel(identity("note", it.id), 1) }
        if (!prefs.edit().putStringSet("scheduled", alive).putStringSet("alarms", current).commit()) android.util.Log.w("GimboCalendar", "Cannot store reminder state")
        AlarmBudget.plan(context, "extras", planned) { it.trigger }.forEach(::schedule)
        Notices.reminders(context, planned.isNotEmpty(), "extras")
        if (AlarmBudget.starved(context, "events")) ReminderScheduler.rebuild(context)
    }
    suspend fun notify(base: Context, kind: String, id: Long, start: Instant, key: String?): Unit = mutex.withLock {
        if (kind !in KINDS || id <= 0 || !ReminderScheduler.notificationsAllowed(base)) return
        val context = AppLocale.wrap(base)
        val db = CalendarDatabase.get(context); val now = Instant.now(); var date: LocalDate; val title: String; val body: String; val open: Intent; var actions = emptyList<Pair<String, PendingIntent>>(); var details = ""; var marks: android.os.Bundle? = null
        if (kind == "task") {
            val task = db.tasks().find(id) ?: return; val expected = taskTime(task) ?: return
            if (expected != start) return
            if (key == SNOOZED) {
                val entry = TaskSnoozes.get(context, id)?.takeIf { TaskSnoozes.valid(it, task) } ?: return
                if (entry.fireAt > now.plusSeconds(60).toEpochMilli()) return
                val delivery = ReminderLedger.key("task-snooze", id, Instant.ofEpochMilli(entry.fireAt)); if (delivery in ReminderLedger.delivered(context)) return; ReminderLedger.mark(context, listOf(delivery), now = now)
                TaskSnoozes.remove(context, id)
            } else {
                if (expected > now.plusSeconds(60) || now >= taskEnd(expected)) return
                val delivery = taskKey(task, expected); if (ReminderLedger.has(ReminderLedger.delivered(context), delivery)) return; ReminderLedger.mark(context, listOf(delivery), now = now)
            }
            actions = listOf(context.text("Erledigt") to TaskActions.intent(context, TaskActions.DONE, task, expected), context.text("Später") to TaskActions.intent(context, TaskActions.LATER, task, expected))
            title = task.title; date = LocalDate.parse(task.due); body = context.text(if (date < now.atZone(ZoneId.systemDefault()).toLocalDate()) "Überfällig" else "Aufgabe für heute"); details = task.notes.trim(); marks = android.os.Bundle().apply { putString(TASK_DUE, dueMark(task)) }
            open = Intent(context, MainActivity::class.java).putExtra("page", "tasks").putExtra("date", date.toString())
        } else if (kind == "note") {
            val note = db.notes().find(id) ?: return; val expected = noteTime(note) ?: return
            if (expected != start || expected > now.plusSeconds(60) || now >= noteEnd(expected)) return
            val delivery = noteKey(note, expected); if (ReminderLedger.has(ReminderLedger.delivered(context), delivery)) return; ReminderLedger.mark(context, listOf(delivery), now = now)
            val (heading, text) = note.preview()
            title = heading.ifBlank { context.text(note.untitled) }; body = text.lineSequence().firstOrNull()?.takeIf { it.isNotBlank() } ?: context.text("Erinnerung an deine Notiz"); details = text.substringAfter('\n', "")
            date = expected.atZone(ZoneId.systemDefault()).toLocalDate()
            open = Intent(context, MainActivity::class.java).putExtra("page", "tasks").putExtra("date", date.toString()).putExtra("noteId", note.id)
        } else {
            val (event, plan, changes) = db.withTransaction { Triple(db.events().find(id), db.integrations().travel().firstOrNull { it.eventId == id }, db.exceptions().forEvent(id)) }
            if (event == null || event.allDay || plan == null) return
            date = start.atZone(ZoneId.systemDefault()).toLocalDate()
            val o = EventEngine.occurrences(listOf(event), date.minusDays(1), date.plusDays(2), exceptions = changes).firstOrNull { it.start.toInstant() == start && (key == null || it.key == key) && !it.event.allDay } ?: return
            val expected = start.minusSeconds((plan.minutes + plan.buffer) * 60L)
            if (expected > now.plusSeconds(60) || o.start.toInstant() <= now) return
            val delivery = ReminderLedger.key("travel", id, expected, o.key); if (delivery in ReminderLedger.delivered(context)) return; ReminderLedger.mark(context, listOf(delivery), now = now)
            title = context.text("Zeit aufzubrechen · %1\$s", o.event.title); body = context.text("Fahrzeit %1\$s Min. + Puffer %2\$s Min.", plan.minutes, plan.buffer); marks = ReminderScheduler.marks(o)
            open = Intent(context, MainActivity::class.java).putExtra("date", date.toString()).putExtra("eventId", id).putExtra("occurrenceKey", o.key)
        }
        val channel = when (kind) { "task" -> TASKS; "note" -> NOTES; else -> DEPARTURES }
        val target = PendingIntent.getActivity(context, 0, open.setData(Uri.parse(identity(kind, id) + "/open/${start.toEpochMilli()}")), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val builder = Notices.builder(context, channel, NotificationCompat.CATEGORY_REMINDER).setContentTitle(title).setContentText(body).setContentIntent(target)
        marks?.let(builder::addExtras)
        details.takeIf { it.isNotEmpty() }?.let { builder.setStyle(NotificationCompat.BigTextStyle().bigText(body + "\n" + it.take(400))) }
        actions.forEach { (label, action) -> builder.addAction(R.drawable.ic_notification, label, action) }
        try { NotificationManagerCompat.from(context).notify(identity(kind, id), 1, builder.build()) } catch (_: SecurityException) { }
    }
    suspend fun snoozeTask(context: Context, id: Long, due: String?, start: Instant, fireAt: Instant, time: String? = null): Boolean = mutex.withLock {
        val task = CalendarDatabase.get(context).tasks().find(id) ?: return false
        val current = taskTime(task)
        if (due == null || task.due != due || current == null || (if (time == null) current != start else task.reminderTime != time)) return false
        TaskSnoozes.put(context, TaskSnoozes.Entry(id, due, current.toEpochMilli(), fireAt.toEpochMilli(), task.reminderTime.orEmpty()))
        true
    }
}
class ExtraReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        launchAsync(context) { logged("Cannot show extra reminder") { ExtraReminderScheduler.notify(context, intent.getStringExtra("kind").orEmpty(), intent.getLongExtra("id", -1), Instant.ofEpochMilli(intent.getLongExtra("start", 0)), intent.getStringExtra("key")) }; logged("Cannot schedule extra reminders") { ExtraReminderScheduler.rebuild(context) } }
    }
}

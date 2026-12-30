package de.luma.calendar.integrations

import androidx.room.withTransaction
import de.luma.calendar.data.CalendarDatabase
import de.luma.calendar.data.CalendarFiles
import de.luma.calendar.data.IcsFiles
import de.luma.calendar.model.*
import org.json.JSONObject
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.UUID

data class ExchangedTask(val uid: String, val task: CalendarTask, val withSteps: Boolean = true)
enum class TaskChange { NEW, UPDATE, UNCHANGED, LOCAL_CHANGED, CONFLICT }
data class TaskPreview(val incoming: ExchangedTask, val local: CalendarTask?, val origin: TaskOrigin?, val change: TaskChange)

object TaskExchange {
    private const val STEPS = "X-LUMA-STEPS"
    private val date = DateTimeFormatter.BASIC_ISO_DATE
    fun fingerprint(task: CalendarTask) = JSONObject().put("title", task.title).put("due", task.due ?: JSONObject.NULL).put("completed", task.completed).put("repeat", task.repeat.name).put("interval", task.interval).put("anchor", task.anchor ?: JSONObject.NULL).put("reminderTime", task.reminderTime ?: JSONObject.NULL).apply { if (task.important) put("important", true); if (task.notes.isNotEmpty()) put("notes", task.notes); if (task.repeatOn.isNotEmpty()) put("repeatOn", task.repeatOn); if (task.until != null) put("until", task.until); if (task.fromDone) put("fromDone", true); if (task.steps.isNotEmpty()) put("steps", NotePayloadConverter().items(task.steps)) }.toString()
    fun write(tasks: List<CalendarTask>, origins: List<TaskOrigin>, namespace: String): String {
        UUID.fromString(namespace); require(tasks.size <= 10000)
        val uids = origins.associate { it.taskId to it.uid }
        val lines = mutableListOf("BEGIN:VCALENDAR", "VERSION:2.0", "PRODID:-//Gimbo Kalender//Tasks 0.7//EN", "CALSCALE:GREGORIAN")
        tasks.forEach { t -> t.checked(); val uid = uids[t.id] ?: ownUid(namespace, t.id)
            require(uid.isNotBlank() && uid.length <= 512 && uid.none { it.isISOControl() })
            lines += "BEGIN:VTODO"; lines += "UID:$uid"; lines += "DTSTAMP:${DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC).format(Instant.now())}"
            lines += "SUMMARY:${IcsFiles.escape(t.title)}"; lines += "STATUS:${if (t.completed) "COMPLETED" else "NEEDS-ACTION"}"
            t.due?.let { lines += "DUE;VALUE=DATE:${LocalDate.parse(it).format(date)}" }
            if (t.important) lines += "PRIORITY:1"
            lines += "X-GIMBO-IMPORTANT:${if (t.important) 1 else 0}"
            if (t.notes.isNotBlank()) lines += "DESCRIPTION:${IcsFiles.escape(t.notes)}"
            lines += "$STEPS:${IcsFiles.escape(NotePayloadConverter().items(t.steps))}"
            if (t.repeat != Repeat.NONE) { lines += "DTSTART;VALUE=DATE:${LocalDate.parse(t.due).format(date)}"; lines += "X-GIMBO-ANCHOR;VALUE=DATE:${LocalDate.parse(t.anchor).format(date)}";
                lines += "RRULE:" + de.luma.calendar.data.RepeatRules.write(t.repeat, t.interval, t.repeatOn, LocalDate.parse(t.anchor)) + (t.until?.let { ";UNTIL=" + LocalDate.parse(it).format(date) } ?: "")
                if (t.fromDone) lines += "X-GIMBO-FROM-DONE:1" }
            t.reminderTime?.let { time ->
                val seconds = LocalTime.parse(time).toSecondOfDay()
                lines += "BEGIN:VALARM"; lines += "ACTION:DISPLAY"; lines += "TRIGGER;RELATED=END:${Duration.ofSeconds(seconds.toLong())}"; lines += "DESCRIPTION:${IcsFiles.escape(t.title)}"; lines += "END:VALARM"
            }
            lines += "END:VTODO"
        }
        lines += "END:VCALENDAR"
        return lines.joinToString("\r\n") { IcsFiles.fold(it) } + "\r\n"
    }
    fun scan(text: String, calendarId: Long, untitled: String = "Ohne Titel"): Pair<List<ExchangedTask>, Int> {
        val invalid = "Keine unterstützte Aufgaben-ICS-Datei. Nur VTODO mit Tagesdatum und einfachen Wiederholungen ist erlaubt."
        require(text.toByteArray().size <= CalendarFiles.MAX_BYTES)
        val lines = text.removePrefix("\uFEFF").replace("\r\n", "\n").replace("\r", "\n").replace(Regex("\n[ \t]"), "").lines().filter { it.isNotEmpty() }
        require(lines.firstOrNull() == "BEGIN:VCALENDAR" && lines.lastOrNull() == "END:VCALENDAR") { invalid }
        val result = mutableListOf<ExchangedTask>(); var p: MutableMap<String, String>? = null; var alarm: MutableMap<String, String>? = null; var reminder: String? = null; var skip: String? = null
        var broken = false; var skipped = 0; var open = false
        for (line in lines) try { when {
            skip != null -> if (line == "END:$skip") skip = null
            p == null && line == "BEGIN:VCALENDAR" -> { require(!open) { invalid }; open = true }
            p == null && line == "END:VCALENDAR" -> { require(open) { invalid }; open = false }
            !open -> throw IllegalArgumentException(invalid)
            p == null && line.removePrefix("BEGIN:") in setOf("VTIMEZONE", "VEVENT", "VJOURNAL") -> skip = line.removePrefix("BEGIN:")
            line == "BEGIN:VTODO" -> { require(p == null) { invalid }; p = mutableMapOf(); reminder = null }
            line == "BEGIN:VALARM" -> { require(p != null && alarm == null && reminder == null) { invalid }; alarm = mutableMapOf() }
            line == "END:VALARM" -> {
                val a = alarm ?: throw IllegalArgumentException(invalid); require(a.keys.all { it in setOf("ACTION", "TRIGGER;RELATED=END", "DESCRIPTION") } && a["ACTION"] == "DISPLAY") { invalid }
                val duration = Duration.parse(a["TRIGGER;RELATED=END"] ?: throw IllegalArgumentException(invalid)); require(duration.nano == 0) { invalid }; val seconds = duration.seconds
                require(seconds in 0..86340 && seconds % 60 == 0L) { invalid }; reminder = LocalTime.ofSecondOfDay(seconds).toString(); alarm = null
            }
            alarm != null -> { val colon = line.indexOf(':'); require(colon > 0 && alarm.put(line.substring(0, colon), line.substring(colon + 1)) == null) { invalid } }
            line == "END:VTODO" -> {
                val row = p ?: throw IllegalArgumentException(invalid); p = null
                if (broken || alarm != null) { broken = false; alarm = null; skipped++ } else runCatching {
                require(row.keys.all { it in setOf(STEPS, "UID", "SUMMARY", "STATUS", "DUE;VALUE=DATE", "DTSTART;VALUE=DATE", "X-GIMBO-ANCHOR;VALUE=DATE", "RRULE", "DTSTAMP", "CREATED", "LAST-MODIFIED", "SEQUENCE", "PERCENT-COMPLETE", "COMPLETED", "PRIORITY", "DESCRIPTION", "X-GIMBO-IMPORTANT", "X-GIMBO-FROM-DONE") }) { invalid }
                val flag = row["X-GIMBO-IMPORTANT"]?.also { require(it == "0" || it == "1") { invalid } }
                val priority = row["PRIORITY"]?.toIntOrNull()
                val uid = row["UID"] ?: throw IllegalArgumentException(invalid); require(uid.isNotBlank() && uid.length <= 512 && uid.none { it.isISOControl() }) { invalid }
                val due = row["DUE;VALUE=DATE"]?.let { LocalDate.parse(it, date).toString() }
                val start = row["DTSTART;VALUE=DATE"]?.let { LocalDate.parse(it, date).toString() }
                val anchor = row["X-GIMBO-ANCHOR;VALUE=DATE"]?.let { LocalDate.parse(it, date).toString() } ?: start ?: due
                val rule = row["RRULE"]?.let { de.luma.calendar.data.RepeatRules.fields(it) }
                val parsed = rule?.let { de.luma.calendar.data.RepeatRules.parse(it, LocalDate.parse(anchor)) }
                val repeat = parsed?.repeat ?: Repeat.NONE; val on = parsed?.on.orEmpty(); val interval = parsed?.interval ?: 1
                val until = rule?.get("UNTIL")?.let { LocalDate.parse(it.take(8), date).toString() } ?: rule?.get("COUNT")?.let { count ->
                    val times = count.toIntOrNull() ?: 0; require(times in 1..10000) { invalid }
                    Recurrence.untilAfter(LocalDate.parse(anchor).atStartOfDay(), repeat, on, interval, times)?.toString() }
                val fromDone = row["X-GIMBO-FROM-DONE"]?.also { require(it == "0" || it == "1") { invalid } } == "1"
                require(start == null || repeat != Repeat.NONE || start == due) { invalid }
                require(row["X-GIMBO-ANCHOR;VALUE=DATE"] == null || repeat != Repeat.NONE) { invalid }
                val status = row["STATUS"] ?: "NEEDS-ACTION"; require(status in setOf("COMPLETED", "NEEDS-ACTION")) { invalid }
                val percent = row["PERCENT-COMPLETE"]?.toInt() ?: if (status == "COMPLETED") 100 else 0
                require(percent in listOf(0, 100) && (percent == 100) == (status == "COMPLETED")) { invalid }
                val task = CalendarTask(title = IcsFiles.unescape(row["SUMMARY"].orEmpty()).trim().take(200).ifBlank { untitled }, due = due, completed = status == "COMPLETED", repeat = repeat, interval = interval, repeatOn = on, until = until, fromDone = fromDone, anchor = anchor, calendarId = calendarId, reminderTime = reminder,
                    important = flag?.let { it == "1" } ?: (priority in 1..4), notes = row["DESCRIPTION"]?.let(IcsFiles::unescape)?.take(CalendarTask.MAX_NOTES).orEmpty(),
                    steps = row[STEPS]?.let { NotePayloadConverter().readItems(IcsFiles.unescape(it)) }.orEmpty()).checked()
                ExchangedTask(uid, task, STEPS in row) }.onSuccess { result += it; require(result.size <= 10000) }.onFailure { skipped++ }
            }
            ignored(line) && !(p != null && line.startsWith("$STEPS:")) -> Unit
            line.startsWith("BEGIN:") || line.startsWith("END:") -> throw IllegalArgumentException(invalid)
            p != null -> { val colon = line.indexOf(':'); require(colon > 0 && p.put(line.substring(0, colon), line.substring(colon + 1)) == null) { invalid } }
            else -> { require(!line.startsWith("METHOD:") || line == "METHOD:PUBLISH") { invalid } }
        } } catch (e: RuntimeException) { if (p == null) throw e; broken = true; alarm = null }
        require(!open && p == null && alarm == null && skip == null && lines.count { it == "VERSION:2.0" } == lines.count { it == "BEGIN:VCALENDAR" } && result.isNotEmpty() && result.map { it.uid }.distinct().size == result.size) { invalid }
        return result to skipped
    }
    private val descriptive = setOf("CATEGORIES", "CLASS", "URL", "LOCATION", "COMMENT", "CONTACT", "GEO", "ORGANIZER", "ATTENDEE", "RELATED-TO", "ATTACH", "RESOURCES")
    private fun ignored(line: String) = line.substringBefore(':').substringBefore(';').uppercase().let { key -> key.startsWith("X-") && !key.startsWith("X-GIMBO-") || key in descriptive }
    fun namespace(context: android.content.Context): String? = context.getSharedPreferences("task-exchange", 0).getString("namespace", null)
    @Synchronized fun ownNamespace(context: android.content.Context): String = namespace(context) ?: java.util.UUID.randomUUID().toString().also { check(context.getSharedPreferences("task-exchange", 0).edit().putString("namespace", it).commit()) }
    fun ownUid(namespace: String, id: Long) = "$namespace-$id@luma.calendar"
    fun origins(tasks: List<CalendarTask>, known: List<TaskOrigin>, namespace: String?): List<TaskOrigin> {
        if (namespace == null) return known
        val ids = known.map { it.taskId }.toSet(); val uids = known.map { it.uid }.toSet()
        return known + tasks.filter { it.id !in ids }.map { TaskOrigin(ownUid(namespace, it.id), it.id, "") }.filter { it.uid !in uids }
    }
    fun ownTaskId(uid: String, namespace: String?): Long? = namespace?.let { Regex(Regex.escape(it) + "-([0-9]{1,18})@luma\\.calendar").matchEntire(uid)?.groupValues?.get(1)?.toLongOrNull() }
    suspend fun preview(db: CalendarDatabase, incoming: List<ExchangedTask>, namespace: String? = null): List<TaskPreview> = db.withTransaction {
        incoming.map { received ->
            val origin = db.integrations().origin(received.uid)
            val local = if (origin != null) db.tasks().find(origin.taskId) else ownTaskId(received.uid, namespace)?.let { db.tasks().find(it) }
            val entry = if (received.withSteps || local == null) received else received.copy(task = received.task.copy(steps = local.steps))
            val remote = fingerprint(entry.task); val current = local?.let(::fingerprint)
            val change = when {
                local == null -> TaskChange.NEW
                current == remote -> TaskChange.UNCHANGED
                origin == null -> TaskChange.CONFLICT
                current == origin.baseline -> TaskChange.UPDATE
                remote == origin.baseline -> TaskChange.LOCAL_CHANGED
                else -> TaskChange.CONFLICT
            }
            TaskPreview(entry, local, origin, change)
        }
    }
    suspend fun apply(db: CalendarDatabase, plan: List<TaskPreview>, replace: Set<String> = emptySet()): Int = db.withTransaction {
        require(plan.size <= 10000 && plan.map { it.incoming.uid }.distinct().size == plan.size)
        require(db.tasks().count() + plan.count { it.change == TaskChange.NEW } <= 10000)
        var changed = 0
        plan.forEach { p ->
            require(db.integrations().origin(p.incoming.uid) == p.origin && (p.local == null || db.tasks().find(p.local.id) == p.local)) { "Aufgaben wurden inzwischen geändert. Bitte den Import erneut öffnen." }
            if (p.change in setOf(TaskChange.CONFLICT, TaskChange.LOCAL_CHANGED) && p.incoming.uid !in replace) return@forEach
            val task = p.incoming.task.copy(id = p.local?.id ?: 0, calendarId = p.local?.calendarId ?: p.incoming.task.calendarId, position = p.local?.position ?: 0).checked()
            require(db.calendars().find(task.calendarId) != null)
            val id = if (p.local == null) db.tasks().insert(task) else { if (p.change != TaskChange.UNCHANGED) { check(db.tasks().update(task) == 1); changed++ }; task.id }
            if (p.local == null) changed++
            db.integrations().origin(TaskOrigin(p.incoming.uid, id, fingerprint(p.incoming.task)))
        }
        changed
    }
}

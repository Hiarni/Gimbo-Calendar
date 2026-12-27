package de.luma.calendar.model

import androidx.room.*
import org.json.*
import java.time.*

@Entity(tableName = "tasks", foreignKeys = [ForeignKey(entity = UserCalendar::class, parentColumns = ["id"], childColumns = ["calendarId"], onDelete = ForeignKey.RESTRICT)], indices = [Index("calendarId")])
@TypeConverters(NotePayloadConverter::class)
data class CalendarTask(@PrimaryKey(autoGenerate = true) val id: Long = 0, val title: String, val due: String? = null,
    val completed: Boolean = false, val repeat: Repeat = Repeat.NONE, val interval: Int = 1, val anchor: String? = due, val calendarId: Long = 1, val reminderTime: String? = null,
    @ColumnInfo(defaultValue = "0") val important: Boolean = false, @ColumnInfo(defaultValue = "''") val notes: String = "",
    @ColumnInfo(defaultValue = "''") val repeatOn: String = "", @ColumnInfo(defaultValue = "NULL") val until: String? = null, @ColumnInfo(defaultValue = "0") val fromDone: Boolean = false,
    @ColumnInfo(defaultValue = "0") val position: Long = 0, @ColumnInfo(defaultValue = "'[]'") val steps: List<NoteItem> = emptyList()) : java.io.Serializable {
    fun mergedWith(initial: CalendarTask, current: CalendarTask): CalendarTask {
        val dateEdited = due != initial.due || anchor != initial.anchor || repeat != initial.repeat || interval != initial.interval ||
            repeatOn != initial.repeatOn || until != initial.until || fromDone != initial.fromDone
        return copy(
            title = if (title == initial.title) current.title else title,
            completed = if (completed == initial.completed) current.completed else completed,
            due = if (dateEdited) due else current.due,
            anchor = if (dateEdited) anchor else current.anchor,
            repeat = if (dateEdited) repeat else current.repeat,
            interval = if (dateEdited) interval else current.interval,
            repeatOn = if (dateEdited) repeatOn else current.repeatOn,
            until = if (dateEdited) until else current.until,
            fromDone = if (dateEdited) fromDone else current.fromDone,
            calendarId = if (calendarId == initial.calendarId) current.calendarId else calendarId,
            reminderTime = if (reminderTime == initial.reminderTime) current.reminderTime else reminderTime,
            important = if (important == initial.important) current.important else important,
            notes = if (notes == initial.notes) current.notes else notes,
            position = current.position,
            steps = if (steps == initial.steps) current.steps else steps,
        )
    }
    fun checked(): CalendarTask {
        require(id >= 0 && title.isNotBlank() && title.length <= 200 && calendarId > 0) { "Bitte einen Titel mit höchstens 200 Zeichen eingeben." }
        require(reminderTime == null || due != null && reminderTime.matches(Regex("[0-2][0-9]:[0-5][0-9]")) && runCatching { LocalTime.parse(reminderTime) }.isSuccess) { "Für eine Aufgabenerinnerung Datum und gültige Uhrzeit wählen." }
        require(interval in 1..Recurrence.MAX_INTERVAL) { "Wiederholungsintervall: 1 bis 999." }
        require(notes.length <= MAX_NOTES) { "Notiz ist zu groß." }
        require(steps.size <= MAX_STEPS && steps.map { it.id }.distinct().size == steps.size && steps.all { it.id.length in 1..64 && it.text.isNotBlank() && it.text.length <= 200 }) { "Unteraufgaben: höchstens 50 mit je 200 Zeichen." }
        require(repeat == Repeat.NONE || due != null && anchor != null && !completed) { "Wiederholende Aufgaben benötigen ein Datum." }
        for (value in listOfNotNull(due, anchor)) require(LocalDate.parse(value).year in 1900..2100) { "Termine müssen zwischen 1900 und 2100 beginnen." }
        val pattern = if (repeat == Repeat.NONE || fromDone) "" else repeatOn
        if (repeat != Repeat.NONE) require(EventEngine.isOccurrence(Event(title = title, start = LocalDate.parse(anchor).atStartOfDay().toString(),
            end = LocalDate.parse(anchor).plusDays(1).atStartOfDay().toString(), allDay = true, repeat = repeat, interval = interval, repeatOn = pattern), LocalDate.parse(due).atStartOfDay()) && Recurrence.valid(repeat, pattern)) { "Der Beginn passt nicht zur gewählten Wiederholung." }
        require(repeat == Repeat.NONE || until == null || runCatching { LocalDate.parse(until) }.getOrNull()?.let { it.year <= 2100 && it >= LocalDate.parse(due) } == true) { "Das Serienende liegt vor dem Beginn." }
        val repeating = repeat != Repeat.NONE
        return copy(title = title.trim(), notes = notes.trimEnd(), repeatOn = if (repeating) Recurrence.plain(LocalDate.parse(anchor), repeat, pattern) else pattern, until = until.takeIf { repeating }, fromDone = fromDone && repeating, steps = steps.map { it.copy(text = it.text.trim()) })
    }
    fun postponed(to: LocalDate): CalendarTask {
        require(repeat == Repeat.NONE && !completed) { "Bitte Eingaben prüfen." }
        return copy(due = to.toString(), anchor = to.toString()).checked()
    }
    fun finish(today: LocalDate = LocalDate.now()): CalendarTask {
        if (repeat == Repeat.NONE) return copy(completed = !completed)
        val last = until?.let(LocalDate::parse)
        val from = if (fromDone) today else LocalDate.parse(anchor)
        val current = if (fromDone) today else maxOf(LocalDate.parse(due), today.minusDays(1))
        val pattern = if (!fromDone) repeatOn else if (repeat in listOf(Repeat.MONTHLY, Repeat.YEARLY) && today.dayOfMonth > 28) Recurrence.FIT + today.dayOfMonth else ""
        val next = Recurrence.sequence(from.atStartOfDay(), repeat, pattern, interval, current).firstOrNull()?.toLocalDate()
        if (next == null && last == null) error("Serienende: maximal 2100.")
        if (next == null || last != null && next > last) return copy(completed = true, repeat = Repeat.NONE, interval = 1, anchor = due, repeatOn = "", until = null, fromDone = false).checked()
        return copy(due = next.toString(), anchor = if (fromDone) next.toString() else anchor, steps = steps.map { it.copy(checked = false) }).checked()
    }
    val stepsDone: Int get() = steps.count { it.checked }
    companion object { const val MAX_NOTES = 2000; const val MAX_STEPS = 50 }
}

object TaskCodec {
    fun json(task: CalendarTask, id: Long = task.id): JSONObject = JSONObject().put("id", id).put("title", task.title).put("due", task.due ?: JSONObject.NULL)
        .put("reminderTime", task.reminderTime ?: JSONObject.NULL).put("completed", task.completed).put("repeat", task.repeat.name).put("interval", task.interval).put("anchor", task.anchor ?: JSONObject.NULL).put("calendarId", task.calendarId).put("important", task.important).put("notes", task.notes)
        .put("repeatOn", task.repeatOn).put("until", task.until ?: JSONObject.NULL).put("fromDone", task.fromDone).put("position", task.position)
        .apply { if (task.steps.isNotEmpty()) put("steps", JSONArray(NotePayloadConverter().items(task.steps))) }
    fun read(task: JSONObject, id: Long = task.getLong("id"), reminder: Boolean = true): CalendarTask = CalendarTask(id = id, title = task.getString("title"), due = if (task.isNull("due")) null else task.getString("due"), completed = task.getBoolean("completed"),
        reminderTime = if (!reminder || task.isNull("reminderTime")) null else task.getString("reminderTime"), repeat = Repeat.valueOf(task.getString("repeat")), interval = task.getInt("interval"), anchor = if (task.isNull("anchor")) null else task.getString("anchor"),
        calendarId = task.getLong("calendarId"), important = task.optBoolean("important", false), notes = task.optString("notes", ""), repeatOn = task.optString("repeatOn", ""), until = if (task.isNull("until")) null else task.getString("until"),
        fromDone = task.optBoolean("fromDone", false), position = task.optLong("position", 0), steps = task.optJSONArray("steps")?.let { NotePayloadConverter().readItems(it.toString()) }.orEmpty()).checked()
}

object TaskQuickAdd {
    fun parse(text: String, today: LocalDate, locale: java.util.Locale, calendarId: Long): CalendarTask? {
        val raw = text.trim().take(200)
        val important = raw.startsWith("!") || raw.endsWith("!")
        val (parsed, dated) = QuickAdd.scan(raw.trim('!', ' '), today, locale) ?: return null
        val due = (parsed.endDate.takeIf { parsed.rule == null } ?: parsed.date).takeIf { dated || parsed.time != null }
        val rule = parsed.rule
        return CalendarTask(title = parsed.title, due = due?.toString(), important = important, calendarId = calendarId, repeat = rule?.repeat ?: Repeat.NONE, interval = rule?.interval ?: 1,
            repeatOn = rule?.on.orEmpty(), until = rule?.until?.toString(),
            reminderTime = parsed.time?.takeIf { due != null }?.let { "%02d:%02d".format(java.util.Locale.ROOT, it.hour, it.minute) })
    }
}

enum class TaskSection { OVERDUE, TODAY, TOMORROW, LATER, UNDATED, DONE }

object TaskGroups {
    fun section(task: CalendarTask, today: LocalDate): TaskSection {
        if (task.completed) return TaskSection.DONE
        val due = task.due?.let(LocalDate::parse) ?: return TaskSection.UNDATED
        return when {
            due < today -> TaskSection.OVERDUE
            due == today -> TaskSection.TODAY
            due == today.plusDays(1) -> TaskSection.TOMORROW
            else -> TaskSection.LATER
        }
    }
    fun group(tasks: List<CalendarTask>, today: LocalDate): Map<TaskSection, List<CalendarTask>> =
        tasks.groupBy { section(it, today) }.mapValues { (_, list) -> list.sortedWith(compareBy<CalendarTask> { !it.important }.thenBy { it.due ?: "9999" }.thenBy { it.position }.thenBy { it.id }) }
            .toSortedMap(compareBy { it.ordinal })
}

package de.luma.calendar.model

import androidx.room.*
import java.time.*

@Entity(tableName = "tasks", foreignKeys = [ForeignKey(entity = UserCalendar::class, parentColumns = ["id"], childColumns = ["calendarId"], onDelete = ForeignKey.RESTRICT)], indices = [Index("calendarId")])
data class CalendarTask(@PrimaryKey(autoGenerate = true) val id: Long = 0, val title: String, val due: String? = null,
    val completed: Boolean = false, val repeat: Repeat = Repeat.NONE, val interval: Int = 1, val anchor: String? = due, val calendarId: Long = 1, val reminderTime: String? = null,
    @ColumnInfo(defaultValue = "0") val important: Boolean = false, @ColumnInfo(defaultValue = "''") val notes: String = "") : java.io.Serializable {
    fun checked(): CalendarTask {
        require(id >= 0 && title.isNotBlank() && title.length <= 200 && calendarId > 0) { "Bitte einen Titel mit höchstens 200 Zeichen eingeben." }
        require(reminderTime == null || due != null && reminderTime.matches(Regex("[0-2][0-9]:[0-5][0-9]")) && runCatching { LocalTime.parse(reminderTime) }.isSuccess) { "Für eine Aufgabenerinnerung Datum und gültige Uhrzeit wählen." }
        require(interval in 1..99) { "Intervall: 1 bis 99." }
        require(notes.length <= MAX_NOTES) { "Notiz ist zu groß." }
        require(repeat == Repeat.NONE || due != null && anchor != null && !completed) { "Wiederholende Aufgaben benötigen ein Datum." }
        for (value in listOfNotNull(due, anchor)) require(LocalDate.parse(value).year in 1900..2100) { "Termine müssen zwischen 1900 und 2100 beginnen." }
        if (repeat != Repeat.NONE) require(EventEngine.isOccurrence(Event(title = title, start = LocalDate.parse(anchor).atStartOfDay().toString(),
            end = LocalDate.parse(anchor).plusDays(1).atStartOfDay().toString(), allDay = true, repeat = repeat, interval = interval), LocalDate.parse(due).atStartOfDay())) { "Wiederholende Aufgaben benötigen ein Datum." }
        return copy(title = title.trim(), notes = notes.trimEnd())
    }
    fun postponed(to: LocalDate): CalendarTask {
        require(repeat == Repeat.NONE && !completed) { "Bitte Eingaben prüfen." }
        return copy(due = to.toString(), anchor = to.toString()).checked()
    }
    fun finish(today: LocalDate = LocalDate.now()): CalendarTask {
        if (repeat == Repeat.NONE) return copy(completed = !completed)
        val original = LocalDate.parse(anchor).atStartOfDay(); val current = maxOf(LocalDate.parse(due), today.minusDays(1))
        var step = 0L
        while (step <= 240000) {
            val next = EventEngine.candidate(original, repeat, step++ * interval) ?: continue
            require(next.year <= 2100) { "Serienende: maximal 2100." }
            if (next.toLocalDate() > current) return copy(due = next.toLocalDate().toString()).checked()
        }
        error("Serienende: maximal 2100.")
    }
    companion object { const val MAX_NOTES = 2000 }
}

object TaskQuickAdd {
    fun parse(text: String, today: LocalDate, locale: java.util.Locale, calendarId: Long): CalendarTask? {
        val raw = text.trim().take(200)
        val important = raw.startsWith("!") || raw.endsWith("!")
        val (parsed, dated) = QuickAdd.scan(raw.trim('!', ' '), today, locale) ?: return null
        val due = parsed.date.takeIf { dated || parsed.time != null }
        return CalendarTask(title = parsed.title, due = due?.toString(), important = important, calendarId = calendarId,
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
        tasks.groupBy { section(it, today) }.mapValues { (_, list) -> list.sortedWith(compareBy<CalendarTask> { !it.important }.thenBy { it.due ?: "9999" }.thenBy { it.id }) }
            .toSortedMap(compareBy { it.ordinal })
}

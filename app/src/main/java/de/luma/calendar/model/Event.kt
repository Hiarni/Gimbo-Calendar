package de.luma.calendar.model

import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.ColumnInfo
import java.time.*
import java.time.temporal.ChronoUnit

enum class Repeat(val label: String) { NONE("Einmalig"), DAILY("Täglich"), WEEKLY("Wöchentlich"), MONTHLY("Monatlich"), YEARLY("Jährlich") }
enum class Category(val label: String, val color: Long, val defaultCalendarId: Long) {
    PERSONAL("Privat", 0xFFB9A7FF, 1), WORK("Arbeit", 0xFF9DCBEA, 2), FAMILY("Familie", 0xFFA5D6BE, 3), BIRTHDAY("Geburtstag", 0xFFF0BD91, 4), HOLIDAY("Feiertag", 0xFFDBA7BC, 0)
}
@Entity(tableName = "events", foreignKeys = [ForeignKey(entity = UserCalendar::class, parentColumns = ["id"],
    childColumns = ["calendarId"], onDelete = ForeignKey.RESTRICT), ForeignKey(entity = EventCategory::class, parentColumns = ["id"], childColumns = ["categoryId"], onDelete = ForeignKey.SET_NULL)], indices = [Index("calendarId"), Index("categoryId")])
data class Event(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val start: String,
    val end: String,
    val zone: String = ZoneId.systemDefault().id,
    val allDay: Boolean = false,
    val category: Category = Category.PERSONAL,
    val location: String = "",
    val notes: String = "",
    val repeat: Repeat = Repeat.NONE,
    val interval: Int = 1,
    val until: String? = null,
    val reminderMinutes: Int = -1,
    @ColumnInfo(defaultValue = "1") val calendarId: Long = category.defaultCalendarId,
    @ColumnInfo(defaultValue = "NULL") val categoryId: Long? = null,
    @ColumnInfo(defaultValue = "'[]'") val additionalReminders: List<Int> = emptyList(),
    @ColumnInfo(defaultValue = "'00:00'") val allDayReminderTime: String = "00:00",
    @ColumnInfo(defaultValue = "NULL") val birthYear: Int? = null,
) : java.io.Serializable {
    val reminderOffsets: List<Int> get() = (listOf(reminderMinutes).filter { it >= 0 } + additionalReminders).distinct().sorted()
    fun reminderAt(occurrence: Occurrence, minutes: Int): Instant = if (allDay) occurrence.start.toLocalDate().atTime(LocalTime.parse(allDayReminderTime)).minusMinutes(minutes.toLong()).atZone(occurrence.start.zone).toInstant() else occurrence.start.toInstant().minusSeconds(minutes * 60L)
    fun checked(): Event {
        require(id >= 0 && category != Category.HOLIDAY) { "Ungültige Feiertagsdaten." }
        require(calendarId > 0) { "Bitte einen vorhandenen Kalender wählen." }
        require(title.isNotBlank() && title.length <= 200) { "Bitte einen Titel mit höchstens 200 Zeichen eingeben." }
        val from = runCatching { LocalDateTime.parse(start) }.getOrNull()
        val to = runCatching { LocalDateTime.parse(end) }.getOrNull()
        require(from != null && to != null && runCatching { ZoneId.of(zone) }.isSuccess && (until == null || runCatching { LocalDate.parse(until) }.isSuccess)) { "Bitte Eingaben prüfen." }
        require(birthYear == null || birthYear in 1900..2100) { "Bitte ein Geburtsjahr zwischen 1900 und 2100 eingeben." }
        require(from.year in 1900..2100 && to.year in 1900..2101) { "Termine müssen zwischen 1900 und 2100 beginnen." }
        require(to > from && Duration.between(from, to) <= Duration.ofDays(366)) { "Das Ende muss nach dem Beginn liegen; maximal 366 Tage." }
        require(allDay || repeat != Repeat.NONE || to.atZone(ZoneId.of(zone)).toInstant() > from.atZone(ZoneId.of(zone)).toInstant()) { "Der Zeitraum ist wegen des Sommerzeitwechsels ungültig." }
        require(interval in 1..99) { "Wiederholungsintervall: 1 bis 99." }
        require(reminderMinutes in -1..40320 && additionalReminders.size <= 4 && additionalReminders.all { it in 0..40320 && it != reminderMinutes } && additionalReminders.distinct().size == additionalReminders.size) { "Ungültige Erinnerung." }
        require(categoryId == null || categoryId > 0) { "Diese Kategorie wurde entfernt." }
        require(allDayReminderTime.matches(Regex("([01][0-9]|2[0-3]):[0-5][0-9]")) && LocalTime.parse(allDayReminderTime).second == 0) { "Ungültige Erinnerungszeit." }
        require(until == null || LocalDate.parse(until) >= from.toLocalDate()) { "Das Serienende liegt vor dem Beginn." }
        require(until == null || LocalDate.parse(until).year <= 2100) { "Serienende: maximal 2100." }
        require(!allDay || (from.toLocalTime() == LocalTime.MIDNIGHT && to.toLocalTime() == LocalTime.MIDNIGHT))
        require(location.length <= 1000 && notes.length <= 10000) { "Ort oder Notizen sind zu lang." }
        return copy(title = title.trim(), location = location.trim(), notes = notes.trim())
    }
}
data class Occurrence(val event: Event, val start: ZonedDateTime, val end: ZonedDateTime,
    val originalStart: String? = null, val changed: Boolean = false) : java.io.Serializable {
    val key: String get() = "${event.id}/${originalStart ?: start.toInstant()}"
    val age: Int? get() = event.birthYear?.let { start.year - it }?.takeIf { it >= 0 }
    val round: Boolean get() = age?.let { it > 0 && it % 10 == 0 } == true
    val title: String get() = if (event.category == Category.BIRTHDAY) (if (round) "🎉 " else "🎈 ") + event.title + (age?.let { " ($it)" } ?: "") else event.title
}

fun Occurrence.asSingleEvent(): Event {
    if (event.allDay) return event.copy(start = start.toLocalDate().atStartOfDay().toString(), end = end.toLocalDate().atStartOfDay().toString(), repeat = Repeat.NONE, interval = 1, until = null)
    val zone = ZoneId.of(event.zone)
    return event.copy(start = start.withZoneSameInstant(zone).toLocalDateTime().toString(), end = end.withZoneSameInstant(zone).toLocalDateTime().toString(),
        repeat = Repeat.NONE, interval = 1, until = null)
}

object EventEngine {
    fun occurrences(events: List<Event>, from: LocalDate, untilExclusive: LocalDate, viewZone: ZoneId = ZoneId.systemDefault(), exceptions: List<EventException> = emptyList(),
        maxOccurrences: Int = 10000, filterEvent: (Event) -> Boolean = { true }): List<Occurrence> {
        require(untilExclusive > from && ChronoUnit.DAYS.between(from, untilExclusive) <= 3660 && maxOccurrences in 1..100000)
        val rangeStart = from.atStartOfDay(viewZone).toInstant()
        val rangeEnd = untilExclusive.atStartOfDay(viewZone).toInstant()
        val byEvent = exceptions.groupBy { it.eventId }
        data class Cursor(val value: Occurrence, val iterator: Iterator<Occurrence>)
        val queue = java.util.PriorityQueue<Cursor>(compareBy<Cursor> { it.value.start.toEpochSecond() }.thenBy { it.value.start.nano }.thenBy { it.value.event.id }.thenBy { it.value.key })
        val earliest = from.minusDays(2).toString()
        val latest = untilExclusive.plusDays(2).toString()
        fun enqueue(iterator: Iterator<Occurrence>) { if (iterator.hasNext()) queue.add(Cursor(iterator.next(), iterator)) }
        events.forEach { event ->
            val own = byEvent[event.id]
            val changes = own?.associateBy { it.originalStart } ?: emptyMap()
            val outside = event.start.take(10) > latest || if (event.repeat == Repeat.NONE) event.end.take(10) < earliest else event.until != null && event.until < earliest &&
                LocalDate.parse(event.until).plusDays(ChronoUnit.DAYS.between(LocalDate.parse(event.start.take(10)), LocalDate.parse(event.end.take(10)))).toString() < earliest
            if (!outside && filterEvent(event)) enqueue(sequence {
                val last = event.until?.let(LocalDate::parse)
                val original = LocalDateTime.parse(event.start)
                val duration = Duration.between(original, LocalDateTime.parse(event.end))
                val zone = if (event.allDay) viewZone else ZoneId.of(event.zone)
                val lower = rangeStart.atZone(zone).toLocalDateTime().minus(duration).minusDays(1)
                val upper = rangeEnd.atZone(zone).toLocalDateTime().plusDays(1)
                var index = if (event.repeat == Repeat.NONE) 0L else maxOf(0, distance(original, lower, event.repeat) / event.interval - 1)
                while (true) {
                    val date = candidate(original, event.repeat, index * event.interval)
                    if (date == null) { if (index > distance(original, upper, event.repeat) / event.interval + 2) break; index++; continue }
                    if (date > upper || (last != null && date.toLocalDate() > last)) break
                    val start = date.atZone(zone)
                    val end = (if (event.allDay) date.plus(duration) else start.toLocalDateTime().plus(duration)).atZone(zone)
                    if (date.toString() !in changes && end.toInstant() > rangeStart && start.toInstant() < rangeEnd && end.toInstant() > start.toInstant())
                        yield(Occurrence(event, start, end, if (event.repeat == Repeat.NONE) null else date.toString()))
                    if (event.repeat == Repeat.NONE) break
                    index++
                }
            }.iterator())
            if (own == null) return@forEach
            val replacements = changes.values.mapNotNull { change ->
                val replacement = change.replacement
                if (replacement == null || !filterEvent(replacement) || !isOccurrence(event, LocalDateTime.parse(change.originalStart))) null else {
                    val zone = if (replacement.allDay) viewZone else ZoneId.of(replacement.zone)
                    val begin = LocalDateTime.parse(replacement.start).atZone(zone)
                    val length = Duration.between(LocalDateTime.parse(replacement.start), LocalDateTime.parse(replacement.end))
                    val end = (if (replacement.allDay) LocalDateTime.parse(replacement.start).plus(length) else begin.toLocalDateTime().plus(length)).atZone(zone)
                    if (end.toInstant() > rangeStart && begin.toInstant() < rangeEnd && end.toInstant() > begin.toInstant())
                        Occurrence(replacement.copy(id = event.id), begin, end, change.originalStart, changed = true) else null
                }
            }.sortedWith(compareBy<Occurrence> { it.start.toInstant() }.thenBy { it.key })
            enqueue(replacements.iterator())
        }

        return buildList { while (queue.isNotEmpty() && size < maxOccurrences) { val cursor = queue.remove(); add(cursor.value); enqueue(cursor.iterator) } }
    }

    data class ScheduledReminder(val occurrence: Occurrence, val minutes: Int, val trigger: Instant)
    fun nextReminders(event: Event, now: Instant, viewZone: ZoneId = ZoneId.systemDefault(), exceptions: List<EventException> = emptyList()): List<ScheduledReminder> {
        val offsets = (event.reminderOffsets + exceptions.filter { it.eventId == event.id }.flatMap { it.replacement?.reminderOffsets.orEmpty() }).distinct()
        if (offsets.isEmpty()) return emptyList()
        val today = now.atZone(viewZone).toLocalDate()
        val end = today.plusYears(5).coerceAtMost(LocalDate.of(2101, 1, 1))
        val nearEnd = today.plusDays(60).coerceAtMost(end)
        val near = occurrences(listOf(event), today.minusDays(2), nearEnd, viewZone, exceptions, maxOccurrences = 20000)
        val far by lazy { if (nearEnd == end) near else occurrences(listOf(event), today.minusDays(2), end, viewZone, exceptions, maxOccurrences = 20000) }
        val bound = nearEnd.atStartOfDay(viewZone).toInstant().minus(Duration.ofDays(29))
        fun pick(candidates: List<Occurrence>, minutes: Int) = candidates.asSequence().filter { minutes in it.event.reminderOffsets }.map { ScheduledReminder(it, minutes, it.event.reminderAt(it, minutes)) }.filter { it.trigger > now }.minByOrNull { it.trigger }
        return offsets.mapNotNull { minutes -> pick(near, minutes)?.takeIf { it.trigger < bound || nearEnd == end } ?: pick(far, minutes) }
    }

    fun isOccurrence(event: Event, date: LocalDateTime): Boolean {
        if (event.repeat == Repeat.NONE || event.interval !in 1..99) return false
        val original = LocalDateTime.parse(event.start)
        val step = distance(original, date, event.repeat)
        return step >= 0 && step % event.interval == 0L && candidate(original, event.repeat, step) == date &&
            (event.until == null || date.toLocalDate() <= LocalDate.parse(event.until))
    }

    private fun distance(start: LocalDateTime, end: LocalDateTime, repeat: Repeat): Long = when (repeat) {
        Repeat.NONE -> 0
        Repeat.DAILY -> ChronoUnit.DAYS.between(start.toLocalDate(), end.toLocalDate())
        Repeat.WEEKLY -> ChronoUnit.WEEKS.between(start.toLocalDate(), end.toLocalDate())
        Repeat.MONTHLY -> ChronoUnit.MONTHS.between(YearMonth.from(start), YearMonth.from(end))
        Repeat.YEARLY -> (end.year - start.year).toLong()
    }
    internal fun candidate(start: LocalDateTime, repeat: Repeat, step: Long): LocalDateTime? = when (repeat) {
        Repeat.NONE -> start
        Repeat.DAILY -> start.plusDays(step)
        Repeat.WEEKLY -> start.plusWeeks(step)
        Repeat.MONTHLY -> YearMonth.from(start).plusMonths(step).let { month ->
            if (start.dayOfMonth > month.lengthOfMonth()) null else month.atDay(start.dayOfMonth).atTime(start.toLocalTime())
        }
        Repeat.YEARLY -> YearMonth.of(start.year + step.toInt(), start.month).let { month ->
            if (start.dayOfMonth > month.lengthOfMonth()) null else month.atDay(start.dayOfMonth).atTime(start.toLocalTime())
        }
    }
}

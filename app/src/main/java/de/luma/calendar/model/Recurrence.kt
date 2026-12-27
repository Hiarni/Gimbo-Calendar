package de.luma.calendar.model

import java.time.*
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

object Recurrence {
    const val MAX_INTERVAL = 999
    const val LAST = "LAST"
    const val FIT = "FIT"
    const val WORKDAY = "WD"
    val codes = listOf("MO", "TU", "WE", "TH", "FR", "SA", "SU")
    val workdays = DayOfWeek.entries.take(5).toSet()
    private val nth = Regex("(-1|[1-4])(MO|TU|WE|TH|FR|SA|SU|WD)")
    private val fit = Regex("FIT(29|30|31)")

    fun weekdays(on: String): Set<DayOfWeek> = on.split(',').mapNotNull { code -> codes.indexOf(code).takeIf { it >= 0 }?.let { DayOfWeek.of(it + 1) } }.toSortedSet()
    fun weekdayCode(days: Set<DayOfWeek>): String = days.sorted().joinToString(",") { codes[it.value - 1] }
    fun ordinal(on: String): Pair<Int, String>? = nth.matchEntire(on)?.let { it.groupValues[1].toInt() to it.groupValues[2] }
    fun fitDay(on: String): Int? = fit.matchEntire(on)?.groupValues?.get(1)?.toInt()

    fun valid(repeat: Repeat, on: String): Boolean = on.isEmpty() || when (repeat) {
        Repeat.NONE, Repeat.DAILY -> false
        Repeat.WEEKLY -> weekdays(on).let { it.isNotEmpty() && weekdayCode(it) == on }
        Repeat.MONTHLY, Repeat.YEARLY -> on == LAST || nth.matches(on) || fit.matches(on)
    }

    fun distance(start: LocalDateTime, end: LocalDateTime, repeat: Repeat): Long = when (repeat) {
        Repeat.NONE -> 0
        Repeat.DAILY -> ChronoUnit.DAYS.between(start.toLocalDate(), end.toLocalDate())
        Repeat.WEEKLY -> ChronoUnit.WEEKS.between(monday(start.toLocalDate()), monday(end.toLocalDate()))
        Repeat.MONTHLY -> ChronoUnit.MONTHS.between(YearMonth.from(start), YearMonth.from(end))
        Repeat.YEARLY -> (end.year - start.year).toLong()
    }

    fun inPeriod(start: LocalDateTime, repeat: Repeat, on: String, step: Long): List<LocalDateTime> {
        val from = start.toLocalDate()
        val dates = when (repeat) {
            Repeat.NONE -> listOf(from)
            Repeat.DAILY -> listOf(from.plusDays(step))
            Repeat.WEEKLY -> if (on.isEmpty()) listOf(from.plusWeeks(step)) else monday(from).plusWeeks(step).let { week -> weekdays(on).map { week.plusDays(it.value - 1L) } }
            Repeat.MONTHLY -> listOfNotNull(dayIn(YearMonth.from(from).plusMonths(step), from.dayOfMonth, on))
            Repeat.YEARLY -> listOfNotNull(dayIn(YearMonth.of(from.year, from.month).plusYears(step), from.dayOfMonth, on))
        }
        return dates.filter { it >= from }.map { it.atTime(start.toLocalTime()) }
    }

    fun plain(start: LocalDate, repeat: Repeat, on: String): String = if (repeat == Repeat.WEEKLY && weekdays(on) == setOf(start.dayOfWeek)) "" else on

    fun matches(start: LocalDateTime, repeat: Repeat, on: String): Boolean = inPeriod(start, repeat, on, 0).firstOrNull() == start

    fun align(start: LocalDateTime, repeat: Repeat, on: String, interval: Int = 1): LocalDateTime {
        if (repeat == Repeat.NONE || on.isEmpty()) return start
        return (0L..12L).firstNotNullOfOrNull { step -> inPeriod(start, repeat, on, step * interval).firstOrNull() } ?: start
    }

    fun sequence(start: LocalDateTime, repeat: Repeat, on: String, interval: Int, after: LocalDate? = null): Sequence<LocalDateTime> = sequence {
        require(repeat != Repeat.NONE && interval in 1..MAX_INTERVAL)
        val end = distance(start, LocalDate.of(2101, 1, 1).atStartOfDay(), repeat) / interval + 1
        var index = after?.let { maxOf(0L, distance(start, it.atStartOfDay(), repeat) / interval - 1) } ?: 0L
        while (index <= end) {
            inPeriod(start, repeat, on, index++ * interval).forEach { if (it.year <= 2100 && (after == null || it.toLocalDate() > after)) yield(it) }
        }
    }

    fun untilAfter(start: LocalDateTime, repeat: Repeat, on: String, interval: Int, count: Int): LocalDate? =
        sequence(start, repeat, on, interval).take(count).lastOrNull()?.toLocalDate()

    fun ordinalFor(date: LocalDate): String = "${(date.dayOfMonth - 1) / 7 + 1}${codes[date.dayOfWeek.value - 1]}"
    fun lastFor(date: LocalDate): String = "-1${codes[date.dayOfWeek.value - 1]}"

    fun retarget(repeat: Repeat, on: String, from: LocalDate, to: LocalDate): String = when {
        on.isEmpty() || from == to -> on
        repeat == Repeat.WEEKLY -> if (weekdays(on) == setOf(to.dayOfWeek)) "" else on
        fitDay(on) != null -> if (to.dayOfMonth > 28 && (repeat == Repeat.MONTHLY || to.monthValue == 2)) FIT + to.dayOfMonth else ""
        else -> ordinal(on)?.takeIf { it.second != WORKDAY }?.let { (position, _) ->
            if (to.dayOfMonth > 28 || position < 0 && to.dayOfMonth > to.lengthOfMonth() - 7) lastFor(to) else ordinalFor(to) } ?: on
    }

    private fun monday(date: LocalDate) = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    private fun dayIn(month: YearMonth, day: Int, on: String): LocalDate? {
        if (on.isEmpty()) return if (day > month.lengthOfMonth()) null else month.atDay(day)
        if (on == LAST) return month.atEndOfMonth()
        fitDay(on)?.let { return month.atDay(minOf(it, month.lengthOfMonth())) }
        val (position, name) = ordinal(on) ?: return null
        if (name == WORKDAY) return if (position < 0) generateSequence(month.atEndOfMonth()) { it.minusDays(1) }.first { it.dayOfWeek in workdays }
            else generateSequence(month.atDay(1)) { it.plusDays(1) }.filter { it.dayOfWeek in workdays }.elementAt(position - 1)
        return month.atDay(1).with(TemporalAdjusters.dayOfWeekInMonth(position, DayOfWeek.of(codes.indexOf(name) + 1)))
    }
}

package de.luma.calendar.model

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

object DayPlan {
    val DURATIONS = listOf(15L, 30L, 60L, 90L, 120L)
    private val dayStart: LocalTime = LocalTime.of(8, 0)
    private val dayEnd: LocalTime = LocalTime.of(22, 0)

    fun roundUp(value: LocalDateTime): LocalDateTime {
        val base = value.withSecond(0).withNano(0)
        val exact = base == value && base.minute % 15 == 0
        return if (exact) base else base.withMinute(0).plusMinutes(((base.minute / 15) + 1) * 15L)
    }

    fun freeSlot(busy: List<Pair<LocalDateTime, LocalDateTime>>, day: LocalDate, now: LocalDateTime, minutes: Long): LocalTime? {
        val earliest = roundUp(maxOf(now, day.atTime(dayStart)))
        val latest = day.atTime(dayEnd)
        val blocks = busy.filter { it.second > it.first }.sortedBy { it.first }
        var start = earliest
        while (start.toLocalDate() == day && !start.plusMinutes(minutes).isAfter(latest)) {
            val clash = blocks.firstOrNull { it.first < start.plusMinutes(minutes) && it.second > start } ?: return start.toLocalTime()
            start = roundUp(clash.second)
        }
        if (earliest.toLocalDate() != day) return LocalTime.of(23, 0)
        return earliest.toLocalTime().takeIf { blocks.none { it.first < earliest.plusMinutes(minutes) && it.second > earliest } }
    }
}

package de.luma.calendar.data

import de.luma.calendar.model.*
import java.time.*

object RepeatRules {
    const val UNSUPPORTED = "Diese ICS-Wiederholung wird noch nicht unterstützt."
    data class Parsed(val repeat: Repeat, val interval: Int, val on: String)
    private val keys = setOf("FREQ", "INTERVAL", "UNTIL", "COUNT", "BYDAY", "BYMONTHDAY", "BYMONTH", "BYSETPOS", "WKST")
    private val working = Recurrence.weekdayCode(Recurrence.workdays)

    fun write(repeat: Repeat, interval: Int, on: String, start: LocalDate): String {
        val month = if (repeat == Repeat.YEARLY && on.isNotEmpty()) ";BYMONTH=${start.monthValue}" else ""
        val ordinal = Recurrence.ordinal(on)
        val fit = Recurrence.fitDay(on)
        val by = when {
            on.isEmpty() -> ""
            repeat == Repeat.WEEKLY -> ";BYDAY=$on"
            on == Recurrence.LAST -> ";BYMONTHDAY=-1"
            fit != null -> ";BYMONTHDAY=${(28..fit).joinToString(",")};BYSETPOS=-1"
            ordinal != null && ordinal.second == Recurrence.WORKDAY -> ";BYDAY=$working;BYSETPOS=${ordinal.first}"
            else -> ";BYDAY=$on"
        }
        return "FREQ=${repeat.name};INTERVAL=$interval$month$by"
    }

    fun fields(rule: String): Map<String, String> {
        val pairs = rule.trim().trimEnd(';').uppercase().split(';').map { part -> part.split('=', limit = 2).also { require(it.size == 2) { "Ungültige ICS-Datei." } } }
        return pairs.associate { it[0].trim() to it[1].trim() }.also { require(it.size == pairs.size) { "Ungültige ICS-Datei." } }
    }

    fun parse(r: Map<String, String>, start: LocalDate): Parsed {
        require(r.keys.all { it in keys }) { UNSUPPORTED }
        val named = Repeat.entries.firstOrNull { it != Repeat.NONE && it.name == r["FREQ"] } ?: error(UNSUPPORTED)
        val interval = r["INTERVAL"]?.toIntOrNull() ?: if ("INTERVAL" in r) 0 else 1
        require(interval in 1..Recurrence.MAX_INTERVAL && !("UNTIL" in r && "COUNT" in r)) { UNSUPPORTED }
        val weekdays = r["BYDAY"]?.split(',')?.map(String::trim)
        val plain = weekdays?.takeIf { list -> list.isNotEmpty() && list.all { it in Recurrence.codes } }?.let { Recurrence.weekdays(it.joinToString(",")) }
        require(weekdays == null || plain != null || weekdays.size == 1 && named in listOf(Repeat.MONTHLY, Repeat.YEARLY)) { UNSUPPORTED }
        val monthDays = r["BYMONTHDAY"]?.split(',')?.map { it.trim().toIntOrNull() ?: error(UNSUPPORTED) }?.sorted()
        val position = r["BYSETPOS"]?.let { it.toIntOrNull() ?: error(UNSUPPORTED) }
        require("BYMONTH" !in r || named == Repeat.YEARLY && r["BYMONTH"] == start.monthValue.toString()) { UNSUPPORTED }
        if (named == Repeat.DAILY || named == Repeat.WEEKLY) {
            require(monthDays == null && position == null) { UNSUPPORTED }
            if (plain == null) return Parsed(named, interval, "")
            if (named == Repeat.DAILY) {
                require(interval == 1) { UNSUPPORTED }
                return if (plain.size == 7) Parsed(Repeat.DAILY, 1, "") else weekly(1, plain, start)
            }
            require(interval == 1 || plain == setOf(start.dayOfWeek) || r["WKST"].let { it == null || it == "MO" || it == "SU" && DayOfWeek.SUNDAY !in plain && start.dayOfWeek != DayOfWeek.SUNDAY }) { UNSUPPORTED }
            return weekly(interval, plain, start)
        }
        require(weekdays == null || monthDays == null) { UNSUPPORTED }
        require(named == Repeat.MONTHLY || weekdays == null || "BYMONTH" in r) { UNSUPPORTED }
        val on = when {
            monthDays != null -> {
                require(named == Repeat.MONTHLY || "BYMONTH" in r || monthDays == listOf(start.dayOfMonth)) { UNSUPPORTED }
                when {
                    monthDays == listOf(-1) && position in listOf(null, 1, -1) -> Recurrence.LAST
                    monthDays == listOf(start.dayOfMonth) && position in listOf(null, 1, -1) -> ""
                    position == -1 && monthDays.size > 1 && monthDays.last() in 29..31 && monthDays == (28..monthDays.last()).toList() -> Recurrence.FIT + monthDays.last()
                    else -> error(UNSUPPORTED)
                }
            }
            weekdays != null -> when {
                plain == null -> weekdays.single().removePrefix("+").also { require(position == null) { UNSUPPORTED } }
                position == null -> error(UNSUPPORTED)
                plain.size == 1 -> "$position${Recurrence.weekdayCode(plain)}"
                plain == Recurrence.workdays -> "$position${Recurrence.WORKDAY}"
                else -> error(UNSUPPORTED)
            }
            else -> { require(position == null) { UNSUPPORTED }; "" }
        }
        require(Recurrence.valid(named, on)) { UNSUPPORTED }
        return Parsed(named, interval, on)
    }

    private fun weekly(interval: Int, days: Set<DayOfWeek>, start: LocalDate) =
        Parsed(Repeat.WEEKLY, interval, if (days == setOf(start.dayOfWeek)) "" else Recurrence.weekdayCode(days))
}

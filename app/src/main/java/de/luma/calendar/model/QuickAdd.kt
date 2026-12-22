package de.luma.calendar.model

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.MonthDay
import java.time.format.TextStyle
import java.util.Locale

object QuickAdd {
    data class Parsed(val title: String, val date: LocalDate, val time: LocalTime?, val end: LocalTime? = null, val endDate: LocalDate? = null)

    private val relative = mapOf("übermorgen" to 2L, "uebermorgen" to 2L, "heute" to 0L, "today" to 0L, "morgen" to 1L, "tomorrow" to 1L)
    private fun time(german: Boolean) = Regex("""(?:\b(?:um|at)\s+)?\b([01]?\d|2[0-3])(?:[:.]([0-5]\d))?\s*(uhr|h|(?:am|pm)${if (german) "(?!\\s+\\p{L})" else ""})?\b""", RegexOption.IGNORE_CASE)
    private const val TO = """(?:\s*[-–]\s*|\s+(?:bis|to|till|until)\s+)"""
    private fun range(german: Boolean) = Regex("""(?:\b(?:um|von|at|from)\s+)?\b([01]?\d|2[0-3])(?:[:.]([0-5]\d))?(?:\s*(uhr|h|am|pm))?$TO([01]?\d|2[0-3])(?:[:.]([0-5]\d))?\s*(uhr|h|(?:am|pm)${if (german) "(?!\\s+\\p{L})" else ""})?\b""", RegexOption.IGNORE_CASE)
    private fun date(german: Boolean) = Regex("""(?<!(?:um|at)\s)\b(?:am\s+|on\s+)?(\d{1,2})\.(\d{1,2})\.?(\d{4}|\d{2})?(?!\d)(?!\s*(?:uhr|h)(?!\p{L}))(?![ap]m\b)${if (german) "" else "(?!\\s+[ap]m\\b)"}""", RegexOption.IGNORE_CASE)

    fun parse(text: String, today: LocalDate, locale: Locale = Locale.getDefault(), allowEmpty: Boolean = false): Parsed? = scan(text, today, locale, allowEmpty)?.first

    fun scan(text: String, today: LocalDate, locale: Locale = Locale.getDefault(), allowEmpty: Boolean = false): Pair<Parsed, Boolean>? {
        var rest = " ${text.trim()} "
        var day: LocalDate? = null
        var at: LocalTime? = null
        var lastDay: LocalDate? = null
        val german = locale.language == "de"
        fun strong(match: MatchResult) = match.value.endsWith(".") || match.groupValues[3].isNotEmpty() || Regex("""^(am|on)\s""", RegexOption.IGNORE_CASE).containsMatchIn(match.value)
        fun timeRange(match: MatchResult) = !Regex("""^(am|on)\s""", RegexOption.IGNORE_CASE).containsMatchIn(match.value) && (
            match.groupValues[3].isEmpty() && match.value.last().isDigit() && Regex("""^$TO\d{1,2}(?:[:.]\d{2}(?![.\d])|\s*(?:uhr|h|[ap]m)\b)""", RegexOption.IGNORE_CASE).containsMatchIn(rest.substring(match.range.last + 1)) ||
            Regex("""\d[:.]\d{2}(?:\s{0,3}[-–]\s{0,3}|\s{1,3}(?:bis|to|till|until)\s{1,3})$""", RegexOption.IGNORE_CASE).containsMatchIn(rest.substring(0, match.range.first)))
        date(german).findAll(rest).filter { (german || strong(it)) && !timeRange(it) }.mapNotNull { match -> resolve(match, today)?.let { match to it } }
            .toList().let { found -> found.firstOrNull { (match) -> strong(match) } ?: found.firstOrNull() }?.let { (match, found) ->
            day = found
            val next = Regex("""^$TO(\d{1,2})\.(\d{1,2})\.?(\d{4}|\d{2})?(?!\d)(?!\s*(?:uhr|h)(?!\p{L}))(?!\s*[ap]m\b)""", RegexOption.IGNORE_CASE).find(rest.substring(match.range.last + 1))
            val second = next?.let { resolve(it, found) }
            lastDay = second?.takeIf { it >= found && java.time.temporal.ChronoUnit.DAYS.between(found, it) < 366 && (next.groupValues[3].isNotEmpty() || it.year == found.year || it.monthValue < found.monthValue) }
            rest = rest.replaceRange(match.range.first, match.range.last + 1 + if (second != null) next.value.length else 0, " \u0001 ")
        }
        val dated = day
        if (dated != null) {
            relative.keys.forEach { rest = beside(rest, it) }
            weekdays(locale).keys.forEach { rest = beside(rest, "(?:am\\s+|on\\s+|next\\s+|nächsten\\s+)?$it") }
        } else relative.entries.firstOrNull { Regex("""(?<!\p{L})${it.key}(?!\p{L})""", RegexOption.IGNORE_CASE).containsMatchIn(rest) }?.let { (word, offset) ->
            day = today.plusDays(offset); rest = rest.replace(Regex("""(?<!\p{L})$word(?!\p{L})""", RegexOption.IGNORE_CASE), " ")
        }
        if (dated == null) weekdays(locale).entries.firstOrNull { Regex("""(?<!\p{L})(?:am\s+|on\s+|next\s+|nächsten\s+)?${it.key}(?!\p{L})""", RegexOption.IGNORE_CASE).containsMatchIn(rest) }?.let { (word, weekday) ->
            if (day == null) day = today.plusDays(((weekday.value - today.dayOfWeek.value + 7) % 7).let { if (it == 0) 7 else it }.toLong())
            rest = rest.replace(Regex("""(?<!\p{L})(?:am\s+|on\s+|next\s+|nächsten\s+)?$word(?!\p{L})""", RegexOption.IGNORE_CASE), " ")
        }
        var until: LocalTime? = null
        range(german).findAll(rest).firstOrNull { (2..6).any { i -> it.groupValues[i].isNotEmpty() && i != 4 } }?.let { match ->
            val g = match.groupValues
            val flips = g[1].toInt() % 12 > g[4].toInt() % 12
            val other = mapOf("am" to "pm", "pm" to "am")
            val last = g[6].lowercase().ifEmpty { g[3].lowercase().let { if (flips) other[it] ?: it else it } }
            val first = g[3].lowercase().ifEmpty { if (flips) other[last] ?: last else last }
            at = LocalTime.of(hour(g[1].toInt(), first), g[2].toIntOrNull() ?: 0)
            until = LocalTime.of(hour(g[4].toInt(), last), g[5].toIntOrNull() ?: 0).takeIf { it != at }
            rest = rest.replaceRange(match.range, " ")
        }
        if (at == null) time(german).findAll(rest).filter { it.groupValues[2].isNotEmpty() || it.groupValues[3].isNotEmpty() || Regex("""\b(um|at)\s""", RegexOption.IGNORE_CASE).containsMatchIn(it.value) }.toList()
            .let { found -> found.firstOrNull { it.groupValues[3].lowercase() in setOf("uhr", "am", "pm") || Regex("""\b(um|at)\s""", RegexOption.IGNORE_CASE).containsMatchIn(it.value) } ?: found.firstOrNull { ':' in it.value } ?: found.firstOrNull() }?.let { match ->
            at = LocalTime.of(hour(match.groupValues[1].toInt(), match.groupValues[3].lowercase()), match.groupValues[2].toIntOrNull() ?: 0)
            rest = rest.replaceRange(match.range, " ")
        }
        val title = rest.replace('\u0001', ' ').replace(Regex("""\s+"""), " ").trim().trim(',', '-', '·').trim()
        if (title.isEmpty() && !(allowEmpty && (day != null || at != null))) return null
        return Parsed(title, day ?: today, at, until, lastDay) to (day != null)
    }

    private fun resolve(match: MatchResult, today: LocalDate): LocalDate? {
        val (d, m, y) = match.destructured
        val year = y.toIntOrNull()?.let { if (it >= 100) it else (today.year / 100 * 100 + it).let { full -> if (full > today.year + 50) full - 100 else if (full < today.year - 49) full + 100 else full } }
        return runCatching { if (year != null) LocalDate.of(year, m.toInt(), d.toInt()) else MonthDay.of(m.toInt(), d.toInt()).let { md -> generateSequence(today.year) { it + 1 }.take(9).filter { md.isValidYear(it) }.map { md.atYear(it) }.first { it >= today } } }.getOrNull()
    }

    private fun hour(value: Int, suffix: String) = when (suffix) { "pm" -> if (value < 12) value + 12 else value; "am" -> if (value == 12) 0 else value; else -> value }
    private fun beside(text: String, word: String) = text.replace(Regex("""(?<!\p{L})$word(?!\p{L})[\s,]*(?=\u0001)|(?<=\u0001)[\s,]*$word(?!\p{L})""", RegexOption.IGNORE_CASE), " ")

    private fun weekdays(locale: Locale): Map<String, DayOfWeek> = buildMap {
        for (language in listOf(locale, Locale.GERMAN, Locale.ENGLISH)) DayOfWeek.entries.forEach { put(it.getDisplayName(TextStyle.FULL, language).lowercase(language), it) }
    }
}

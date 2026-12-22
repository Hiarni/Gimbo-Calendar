package de.luma.calendar.model

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.MonthDay
import java.time.format.TextStyle
import java.util.Locale

object QuickAdd {
    data class Parsed(val title: String, val date: LocalDate, val time: LocalTime?)

    private val relative = mapOf("übermorgen" to 2L, "uebermorgen" to 2L, "heute" to 0L, "today" to 0L, "morgen" to 1L, "tomorrow" to 1L)
    private fun time(german: Boolean) = Regex("""(?:\b(?:um|at)\s+)?\b([01]?\d|2[0-3])(?:[:.]([0-5]\d))?\s*(uhr|h|(?:am|pm)${if (german) "(?!\\s+\\p{L})" else ""})?\b""", RegexOption.IGNORE_CASE)
    private fun range(german: Boolean) = Regex("""(?:\b(?:um|von|at|from)\s+)?\b([01]?\d|2[0-3])(?:[:.]([0-5]\d))?\s*[-–]\s*([01]?\d|2[0-3])(?:[:.]([0-5]\d))?\s*(uhr|h|(?:am|pm)${if (german) "(?!\\s+\\p{L})" else ""})?\b""", RegexOption.IGNORE_CASE)
    private fun date(german: Boolean) = Regex("""(?<!(?:um|at)\s)\b(?:am\s+|on\s+)?(\d{1,2})\.(\d{1,2})\.?(\d{4}|\d{2})?(?!\d)(?!\s*(?:uhr|h)(?!\p{L}))(?![ap]m\b)${if (german) "" else "(?!\\s+[ap]m\\b)"}""", RegexOption.IGNORE_CASE)

    fun parse(text: String, today: LocalDate, locale: Locale = Locale.getDefault(), allowEmpty: Boolean = false): Parsed? = scan(text, today, locale, allowEmpty)?.first

    fun scan(text: String, today: LocalDate, locale: Locale = Locale.getDefault(), allowEmpty: Boolean = false): Pair<Parsed, Boolean>? {
        var rest = " ${text.trim()} "
        var day: LocalDate? = null
        var at: LocalTime? = null
        date(locale.language == "de").findAll(rest).mapNotNull { match ->
            val (d, m, y) = match.destructured
            val year = y.toIntOrNull()?.let { if (it >= 100) it else (today.year / 100 * 100 + it).let { full -> if (full > today.year + 50) full - 100 else if (full < today.year - 49) full + 100 else full } }
            runCatching { if (year != null) LocalDate.of(year, m.toInt(), d.toInt()) else MonthDay.of(m.toInt(), d.toInt()).let { md -> generateSequence(today.year) { it + 1 }.take(9).filter { md.isValidYear(it) }.map { md.atYear(it) }.first { it >= today } } }.getOrNull()?.let { match to it }
        }.toList().let { found -> found.firstOrNull { (match) -> match.value.endsWith(".") || match.groupValues[3].isNotEmpty() || Regex("""^(am|on)\s""", RegexOption.IGNORE_CASE).containsMatchIn(match.value) } ?: found.firstOrNull() }?.let { (match, found) ->
            day = found; rest = rest.replaceRange(match.range, " ")
        }
        relative.entries.firstOrNull { Regex("""(?<!\p{L})${it.key}(?!\p{L})""", RegexOption.IGNORE_CASE).containsMatchIn(rest) }?.let { (word, offset) ->
            if (day == null) day = today.plusDays(offset); rest = rest.replace(Regex("""(?<!\p{L})$word(?!\p{L})""", RegexOption.IGNORE_CASE), " ")
        }
        weekdays(locale).entries.firstOrNull { Regex("""(?<!\p{L})(?:am\s+|on\s+|next\s+|nächsten\s+)?${it.key}(?!\p{L})""", RegexOption.IGNORE_CASE).containsMatchIn(rest) }?.let { (word, weekday) ->
            if (day == null) day = today.plusDays(((weekday.value - today.dayOfWeek.value + 7) % 7).let { if (it == 0) 7 else it }.toLong())
            rest = rest.replace(Regex("""(?<!\p{L})(?:am\s+|on\s+|next\s+|nächsten\s+)?$word(?!\p{L})""", RegexOption.IGNORE_CASE), " ")
        }
        range(locale.language == "de").findAll(rest).firstOrNull { it.groupValues[2].isNotEmpty() || it.groupValues[4].isNotEmpty() || it.groupValues[5].isNotEmpty() }?.let { match ->
            var hour = match.groupValues[1].toInt()
            when (match.groupValues[5].lowercase()) { "pm" -> if (hour < 12 && hour <= match.groupValues[3].toInt()) hour += 12; "am" -> if (hour == 12) hour = 0 }
            at = LocalTime.of(hour, match.groupValues[2].toIntOrNull() ?: 0)
            rest = rest.replaceRange(match.range, " ")
        }
        if (at == null) time(locale.language == "de").findAll(rest).firstOrNull { it.groupValues[2].isNotEmpty() || it.groupValues[3].isNotEmpty() || Regex("""\b(um|at)\s""", RegexOption.IGNORE_CASE).containsMatchIn(it.value) }?.let { match ->
            var hour = match.groupValues[1].toInt()
            when (match.groupValues[3].lowercase()) { "pm" -> if (hour < 12) hour += 12; "am" -> if (hour == 12) hour = 0 }
            at = LocalTime.of(hour, match.groupValues[2].toIntOrNull() ?: 0)
            rest = rest.replaceRange(match.range, " ")
        }
        val title = rest.replace(Regex("""\s+"""), " ").trim().trim(',', '-', '·').trim()
        if (title.isEmpty() && !(allowEmpty && (day != null || at != null))) return null
        return Parsed(title, day ?: today, at) to (day != null)
    }

    private fun weekdays(locale: Locale): Map<String, DayOfWeek> = buildMap {
        for (language in listOf(locale, Locale.GERMAN, Locale.ENGLISH)) DayOfWeek.entries.forEach { put(it.getDisplayName(TextStyle.FULL, language).lowercase(language), it) }
    }
}

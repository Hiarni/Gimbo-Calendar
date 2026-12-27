package de.luma.calendar.model

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.MonthDay
import java.time.format.TextStyle
import java.util.Locale

object QuickAdd {
    data class Parsed(val title: String, val date: LocalDate, val time: LocalTime?, val end: LocalTime? = null, val endDate: LocalDate? = null, val rule: RepeatRule? = null)

    private val relative = mapOf("übermorgen" to 2L, "uebermorgen" to 2L, "heute" to 0L, "today" to 0L, "morgen" to 1L, "tomorrow" to 1L)
    private fun time(german: Boolean) = Regex("""(?:\b(?:um|at)\s+)?\b([01]?\d|2[0-3])(?:[:.]([0-5]\d))?\s*(uhr|h|(?:am|pm)${if (german) "(?!\\s+\\p{L})" else ""})?\b""", RegexOption.IGNORE_CASE)
    private const val TO = """(?:\s*[-–]\s*|\s+(?:bis(?:\s+zum)?|to|till|until)\s+)"""
    private fun range(german: Boolean) = Regex("""(?:\b(?:um|von|at|from)\s+)?\b([01]?\d|2[0-3])(?:[:.]([0-5]\d))?(?:\s*(uhr|h|am|pm))?$TO([01]?\d|2[0-3])(?:[:.]([0-5]\d))?\s*(uhr|h|(?:am|pm)${if (german) "(?!\\s+\\p{L})" else ""})?\b""", RegexOption.IGNORE_CASE)
    private fun date(german: Boolean) = Regex("""(?<!\b(?:um|at)\s)\b(?:am\s+|on\s+)?(\d{1,2})\.(\d{1,2})\.?(\d{4}|\d{2})?(?!\d)(?!\s*(?:uhr|h)(?!\p{L}))(?![ap]m\b)${if (german) "" else "(?!\\s+[ap]m\\b)"}""", RegexOption.IGNORE_CASE)

    internal val months = listOf("jan(?:uary?)?|jänner|jaenner", "feb(?:ruary?)?|feber", "märz?|maerz|mar(?:ch)?", "apr(?:il)?", "mai|may", "jun[ie]?", "jul[iy]?", "aug(?:ust)?", "sept?(?:ember)?", "o[kc]t(?:ober)?", "nov(?:ember)?", "de[zc](?:ember)?")
    private const val DAY = """(\d{1,2})(?:\.|st|nd|rd|th)?"""
    private const val YEAR = """(?:,?\s+((?:19|20)\d{2})(?!\d|[:.]\d|\s*(?:uhr|h)\b))?"""
    private const val LINKS = "vom|von|ab(?:\\s+dem)?|(?:bis\\s+)?zum|bis|gegen|from|by|around|until|till"

    private const val LEAD = "am|on|next|this|nächsten|diesen|kommenden"
    private val fractions = setOf("24/7", "1/2", "1/3", "2/3", "1/4", "3/4")
    private fun shortDays(german: Boolean) = if (german) "(?i:mo|di|mi|do|fr|sa)|So" else "(?i:mon|tues?|wed|thu(?:rs?)?|fri|sun)|Sat"

    private fun exists(day: Int, month: Int, year: String) = runCatching { LocalDate.of(year.toIntOrNull() ?: 2001, month, day) }.isSuccess

    private fun span(first: Int, to: Int, month: Int, year: String): String? {
        val before = if (month == 1) 12 else month - 1
        val beforeYear = if (month == 1 && year.isNotEmpty()) "${year.toInt() - 1}" else year
        return if (first in 1..to) "$first.$month.$year-$to.$month.$year" else if (exists(first, before, beforeYear)) "$first.$before.$beforeYear-$to.$month.$year" else null
    }
    private fun sharedMonths(text: String) = Regex("""(?<![\p{L}\d:./])(\d{1,2})\.(?:\s*[-–]\s*|\s+bis(?:\s+zum)?\s+)(\d{1,2})\.(\d{1,2})(?:\.(\d{4}|\d{2})?)?(?!\d|[:.]\d|\s*(?:uhr|h)(?!\p{L}))""", RegexOption.IGNORE_CASE).replace(text) { match ->
        val (first, last, month, year) = match.destructured
        val full = if (year.length == 2) "20$year" else year
        if (runCatching { MonthDay.of(month.toInt(), last.toInt()) }.isFailure) match.value else span(first.toInt(), last.toInt(), month.toInt(), full) ?: match.value
    }

    private fun innerWeekday(text: String, german: Boolean, locale: Locale): String {
        val names = "(?:(?i:${weekdays(locale).keys.joinToString("|")})|${shortDays(german)})"
        val number = """\d{1,2}(?:\.|(?i:st|nd|rd|th)\b)?"""
        return Regex("""(?<![\p{L}\d])((?:$names\.?,?|(?i:vom|von|from))\s+(?:(?i:den|dem)\s+)?$number(?i:$TO))$names\.?,?\s+(?:(?i:den|dem)\s+)?(?=\d{1,2}(?:\.\s?\d{1,2}(?![\d:])|(?:\.|(?i:st|nd|rd|th))?\s*(?i:(?:of\s+)?(?:${months.joinToString("|")}))(?!\p{L})))""").replace(text) { it.groupValues[1] }
    }

    internal fun spelledDates(text: String, german: Boolean, locale: Locale): String {
        val names = months.joinToString("|")
        fun valid(day: Int, month: Int) = runCatching { MonthDay.of(month, day) }.isSuccess
        fun month(name: String) = months.indexOfFirst { Regex(it, RegexOption.IGNORE_CASE).matches(name) } + 1
        fun dayMonth(match: MatchResult): String {
            val (first, last, name, year) = match.destructured
            val to = last.toInt(); val month = month(name)
            if (!valid(to, month)) return match.value
            val end = "$to.$month.$year"
            val from = first.toIntOrNull() ?: return end
            val ordinal = Regex("""^\d+(?:\.|st|nd|rd|th)""", RegexOption.IGNORE_CASE).containsMatchIn(match.value)
            return (if (from <= to || ordinal) span(from, to, month, year) else null) ?: (match.value.substring(0, match.groups[2]!!.range.first - match.range.first) + end)
        }
        fun monthDay(match: MatchResult): String {
            val (name, first, last, year) = match.destructured
            val from = first.toInt(); val month = month(name)
            if (!valid(from, month)) return match.value
            val to = last.toIntOrNull() ?: return "$from.$month.$year"
            return if (to in from..31 && valid(to, month)) "$from.$month.$year-$to.$month.$year" else "$from.$month.$year -$last"
        }
        val pattern = java.time.format.DateTimeFormatterBuilder.getLocalizedDateTimePattern(java.time.format.FormatStyle.SHORT, null, java.time.chrono.IsoChronology.INSTANCE, locale)
        val monthFirst = pattern.indexOf('M') < pattern.indexOf('d')
        val clock = """\s*[ap]m\b|(?:[-–]|\s+(?:to|till|until)\s+)\d{1,2}(?:[:.]\d{2})?\s*[ap]m\b"""
        val monthDayAhead = if (monthFirst) """(?!\.?\s+(?:0?[1-9]|[12]\d|3[01])(?!\d|:|\.\d|$clock))""" else ""
        var result = Regex("""(?<![\p{L}\d:./])(?<!\b(?:um|at)\s)(?:$DAY\s*(?:[-–]|bis(?:\s+zum)?|to|till|until)\s*)?$DAY\s*(?:of\s+)?($names)(?!\p{L})$monthDayAhead\.?$YEAR""", RegexOption.IGNORE_CASE).replace(text) { match ->
            val name = match.groupValues[3]
            if (german && name.length == 3 && !name.equals("mai", true) && !Regex("""\.\s*$name""").containsMatchIn(match.value)) match.value else dayMonth(match)
        }
        if (german) return result
        result = Regex("""(?<!\p{L})($names)\.?\s+$DAY(?:\s*(?:[-–]|to|till|until)\s*$DAY(?!\d|[:/]|\.\d|\s*[ap]m\b))?(?!(?<=\d)(?:$clock))$YEAR(?!\d|[:/]|\.\d|\s*[ap]m\b)""", RegexOption.IGNORE_CASE).replace(result) { monthDay(it) }
        val slashes = result
        val weekday = "(?:(?<!\\p{L})(?:${weekdays(locale).keys.joinToString("|")}|${shortDays(false)})\\.?,?\\s+)"
        return Regex("""(?<![\p{L}\d:./])(\b(?:on|by|from|until|till)\s+)?(\d{1,2})/(\d{1,2})(?:/(\d{4}|\d{2}))?(?![\d/])""", RegexOption.IGNORE_CASE).replace(result) { match ->
            val (link, a, b, year) = match.destructured
            val (month, day) = if (monthFirst) a to b else b to a
            val prefix = slashes.substring(0, match.range.first)
            val ahead = Regex("""^\s*(?:[-–]|to|till|until)\s*($weekday)?(\d{1,2}/\d{1,2})""", RegexOption.IGNORE_CASE).find(slashes.substring(match.range.last + 1))
            val behind = Regex("""(\b(?:on|from)\s+$weekday?)?(?<![\d/])(\d{1,2}/\d{1,2})\s*(?:[-–]|to|till|until)\s*($weekday)?$""", RegexOption.IGNORE_CASE).find(prefix)
            val other = behind?.groupValues?.get(2) ?: ahead?.groupValues?.get(2)
            val sure = link.isNotEmpty() || year.isNotEmpty() || other != null && other !in fractions ||
                (if (behind != null) behind.groupValues[1] + behind.groupValues[3] else ahead?.groupValues?.get(1).orEmpty()).isNotEmpty() ||
                other != null && Regex("""\b(?:on|from)\s+$weekday$""", RegexOption.IGNORE_CASE).containsMatchIn(prefix)
            val fraction = !sure && "$a/$b" in fractions
            if (fraction || runCatching { MonthDay.of(month.toInt(), day.toInt()) }.isFailure) match.value else "$link${day.toInt()}.${month.toInt()}.$year"
        }
    }

    private fun spelledWeekdays(text: String, german: Boolean): String {
        val clock = """(?i)\s*,?\s*(?:(?:um|ab|gegen|von|bis|at|from|by|around)\s+\d|(?:[012]?\d|3[01])(?:[:.]\d|\s*[-–]\s*\d|\s*(?:uhr|h|[ap]m)\b))"""
        val short = shortDays(german)
        val lead = if (german) "am|nächsten|diesen|kommenden|bis|ab" else "on|next|this|by|until|till"
        return Regex("""(?<!\p{L})(?<!(?<!\p{L})(?:$short)\.?\s{0,2}(?:[-–/+&,]|und|bis|and|to)\s{0,2})(?:($short)\.?(?=$clock)|(?<=(?<!\p{L})(?i:$lead)\s)($short)(?!\p{L}|\.\s*\p{L})\.?)""").replace(text) { match ->
            val word = match.groupValues[1].ifEmpty { match.groupValues[2] }
            val language = if (german) Locale.GERMAN else Locale.ENGLISH
            DayOfWeek.entries.map { it.getDisplayName(TextStyle.FULL, language) }.first { it.startsWith(word.take(3), ignoreCase = true) }
        }
    }

    fun parse(text: String, today: LocalDate, locale: Locale = Locale.getDefault(), allowEmpty: Boolean = false): Parsed? = scan(text, today, locale, allowEmpty)?.first

    fun scan(text: String, today: LocalDate, locale: Locale = Locale.getDefault(), allowEmpty: Boolean = false): Pair<Parsed, Boolean>? = QuickRepeat.scan(text.trim(), today, locale, allowEmpty) ?: plain(text, today, locale, allowEmpty)

    internal fun plain(text: String, today: LocalDate, locale: Locale, allowEmpty: Boolean): Pair<Parsed, Boolean>? = scan(text.trim(), today, locale, allowEmpty, true)

    private fun scan(text: String, today: LocalDate, locale: Locale, allowEmpty: Boolean, spelled: Boolean): Pair<Parsed, Boolean>? {
        val german = locale.language == "de"
        val joined = innerWeekday(text, german, locale)
        val plain = if (german) sharedMonths(joined) else joined
        val source = if (spelled) spelledDates(plain, german, locale) else plain
        var rest = " ${spelledWeekdays(source, german)} "
        var day: LocalDate? = null
        var at: LocalTime? = null
        var lastDay: LocalDate? = null
        var before = ""
        fun strong(match: MatchResult) = match.value.endsWith(".") || match.groupValues[3].isNotEmpty() || Regex("""^(am|on)\s""", RegexOption.IGNORE_CASE).containsMatchIn(match.value)
        fun timeRange(match: MatchResult) = !Regex("""^(am|on)\s""", RegexOption.IGNORE_CASE).containsMatchIn(match.value) && (
            match.groupValues[3].isEmpty() && match.value.last().isDigit() && Regex("""^$TO\d{1,2}(?:[:.]\d{2}(?![.\d])|\s*(?:uhr|h|[ap]m)\b)""", RegexOption.IGNORE_CASE).containsMatchIn(rest.substring(match.range.last + 1)) ||
            Regex("""\d[:.]\d{2}(?:\s{0,3}[-–]\s{0,3}|\s{1,3}(?:bis|to|till|until)\s{1,3})$""", RegexOption.IGNORE_CASE).containsMatchIn(rest.substring(0, match.range.first)))
        date(german).findAll(rest).filter { (german || strong(it)) && !timeRange(it) }.mapNotNull { match -> resolve(match, today)?.let { match to it } }
            .toList().let { found -> found.firstOrNull { (match) -> strong(match) } ?: found.firstOrNull() }?.let { (match, found) ->
            day = found
            before = rest.substring(0, match.range.first)
            val next = Regex("""^$TO(?:(?:${weekdays(locale).keys.joinToString("|")}|${shortDays(german)})\.?,?\s+)?(?:den\s+)?(\d{1,2})\.(\d{1,2})\.?(\d{4}|\d{2})?(?!\d)(?!\s*(?:uhr|h)(?!\p{L}))(?!\s*[ap]m\b)""", RegexOption.IGNORE_CASE).find(rest.substring(match.range.last + 1))
            val second = next?.let { resolve(it, found) }
            lastDay = second?.takeIf { it >= found && java.time.temporal.ChronoUnit.DAYS.between(found, it) < 366 && (next.groupValues[3].isNotEmpty() || it.year == found.year || it.monthValue < found.monthValue) }
            rest = rest.replaceRange(match.range.first, match.range.last + 1 + if (second != null) next.value.length else 0, " \u0001 ")
        }
        val dated = day
        if (dated != null) {
            fun names(word: String, lead: String = "") = Regex("""(?<!\p{L})$lead$word(?!\p{L})""", RegexOption.IGNORE_CASE).containsMatchIn(rest)
            fun introduced(words: String) = Regex("""(?<!\p{L})(?:$words)\s+$""", RegexOption.IGNORE_CASE).containsMatchIn(before)
            val about = introduced("für|fürs|for|wegen|zum|about|of|des"); val origin = introduced("vom|from")
            if (source != plain && (about || origin || !german && Regex("""\d/\d""").containsMatchIn(text)) &&
                relative.any { (word, offset) -> today.plusDays(offset) != dated && names(word, "(?<!\\b(?:am|guten|jeden)\\s)") }) return scan(text, today, locale, allowEmpty, false)
            relative.keys.forEach { rest = beside(rest, it) }
            weekdays(locale).keys.forEach { rest = beside(rest, "(?:(?:$LEAD)\\s+)?$it(?:,?\\s+de[nm])?") }
            if (source != plain && (about || origin) && weekdays(locale).any { (word, weekday) -> weekday != dated.dayOfWeek &&
                    names(word, if (about) "(?<!\\b(?:black|good|cyber|jeden|every)\\s)(?<!\\u0001\\s{1,3}(?:[-–]|bis|to|till|until)\\s{1,3})" else "(?<!\\u0001\\s{1,3})(?:bis|by)\\s+") }) return scan(text, today, locale, allowEmpty, false)
        } else relative.entries.firstOrNull { Regex("""(?<!\p{L})${it.key}(?!\p{L})""", RegexOption.IGNORE_CASE).containsMatchIn(rest) }?.let { (word, offset) ->
            day = today.plusDays(offset); rest = rest.replace(Regex("""(?<!\p{L})$word(?!\p{L})""", RegexOption.IGNORE_CASE), " \u0001 ")
        }
        if (dated == null) weekdays(locale).entries.firstOrNull { Regex("""(?<!\p{L})(?:(?:$LEAD)\s+)?${it.key}(?!\p{L})""", RegexOption.IGNORE_CASE).containsMatchIn(rest) }?.let { (word, weekday) ->
            if (day == null) day = today.plusDays(((weekday.value - today.dayOfWeek.value + 7) % 7).let { if (it == 0) 7 else it }.toLong())
            rest = rest.replace(Regex("""(?<!\p{L})(?:(?:$LEAD)\s+)?$word(?!\p{L})""", RegexOption.IGNORE_CASE), " \u0001 ")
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
            rest = rest.replaceRange(match.range, " \u0001 ")
        }
        if (at == null) time(german).findAll(rest).filter { it.groupValues[2].isNotEmpty() || it.groupValues[3].isNotEmpty() || Regex("""\b(um|at)\s""", RegexOption.IGNORE_CASE).containsMatchIn(it.value) }.toList()
            .let { found -> found.firstOrNull { it.groupValues[3].lowercase() in setOf("uhr", "am", "pm") || Regex("""\b(um|at)\s""", RegexOption.IGNORE_CASE).containsMatchIn(it.value) } ?: found.firstOrNull { ':' in it.value } ?: found.firstOrNull() }?.let { match ->
            at = LocalTime.of(hour(match.groupValues[1].toInt(), match.groupValues[3].lowercase()), match.groupValues[2].toIntOrNull() ?: 0)
            rest = rest.replaceRange(match.range, " \u0001 ")
        }
        val title = rest.replace(Regex("""(?<!\p{L})(?:$LINKS)\s+(?=\u0001)""", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("""[\s,]*\u0001[\s,\u0001]*""")) { if (',' in it.value) ", " else " " }.replace(Regex("""\s+"""), " ").trim(' ', ',', '-', '·')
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

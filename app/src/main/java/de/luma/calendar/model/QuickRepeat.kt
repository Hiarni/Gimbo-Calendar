package de.luma.calendar.model

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.util.Locale

data class RepeatRule(val repeat: Repeat, val interval: Int = 1, val on: String = "", val until: LocalDate? = null)

internal class QuickRepeat private constructor(private val german: Boolean) {
    private data class Found(val repeat: Repeat, val interval: Int = 1, val days: Set<DayOfWeek> = emptySet(), val monthDay: Int? = null, val on: String = "", val adverb: Boolean = false)

    private val each = if (german) "jede[nrsm]?" else "(?:every|each)"
    private val full = if (german) listOf("montag", "dienstag", "mittwoch", "donnerstag", "freitag", "sams?tag|sonnabend", "sonntag") else listOf("monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday")
    private val brief = if (german) listOf("(?i:mo)", "(?i:di)", "(?i:mi)", "(?i:do)", "(?i:fr)", "(?i:sa)", "So") else listOf("(?i:mon)", "(?i:tues?)", "(?i:wed)", "(?i:thu(?:rs?)?)", "(?i:fri)", "(?i:sat)", "(?i:sun)")
    private val name = "(?i:(?:${full.joinToString("|")})s?)"
    private val day = "(?<!\\p{L})(?:$name|(?:${brief.joinToString("|")})\\.?)(?!\\p{L})"
    private val span = if (german) "[-–]|bis" else "[-–]|to|through|till"
    private val join = "(?:\\s*(?:,\\s*(?:(?i:und|and)\\s+)?|[/+&–-]\\s*)|\\s+(?i:und|and|u\\.|${if (german) "bis" else "to|through|till"})\\s+${if (german) "|\\s+(?=(?:Mo|Di|Mi|Do|Fr|Sa|So)(?!\\p{L}))" else ""})"
    private val list = "$day(?:$join$day)*"
    private val plural = "(?<!\\p{L})(?i:(?:${full.joinToString("|")}|${if (german) "mittwoch" else "sunday"})s)(?!\\p{L})"
    private val number = if (german) listOf("zwei", "drei", "vier", "fünf", "sechs", "sieben", "acht", "neun", "zehn", "elf", "zwölf") else listOf("two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve")
    private val count = "\\d{1,3}|${number.joinToString("|")}"
    private val ordinals = if (german) listOf("erste[nrs]?", "zweite[nrs]?", "dritte[nrs]?", "vierte[nrs]?", "fünfte[nrs]?", "sechste[nrs]?") else listOf("first", "second|other", "third", "fourth", "fifth", "sixth")
    private val last = if (german) "letzte[nrs]?" else "last"
    private val ordinal = "${ordinals.joinToString("|")}|\\d{1,3}(?:${if (german) "\\." else "st|nd|rd|th"})"
    private val unit = if (german) "tage?|wochen?|monate?|jahre?|quartale?" else "days?|weeks?|months?|years?|quarters?"
    private val workday = if (german) "werktage?|arbeitstage?" else "weekdays?|workdays?|working\\s+days?"
    private val weekend = if (german) "wochenenden?" else "weekends?"
    private val monthTail = if (german) "\\s+(?:im|des|eines|jede[nsm]|pro)\\s+monate?s?" else "\\s+(?:(?:of|in)\\s+)?(?:the|every|each|a)\\s+month"
    private val lead = if (german) "(?:(?:immer|jeweils|am|an|den)\\s+)*" else "(?:(?:always|on|the)\\s+)*"
    private fun regex(pattern: String) = Regex("(?<!\\p{L})$pattern", RegexOption.IGNORE_CASE)
    private fun strict(pattern: String) = Regex("(?<!\\p{L})$pattern")

    private val nth = strict("(?i:$lead)(?i:($each)\\s+)?(?i:$lead)(?i:($ordinal|$last))\\s+(?i:($day|$workday|${if (german) "tag" else "day"}))(?!\\p{L})(?i:($monthTail)(?!\\p{L}))?")
    private val eachDate = regex(if (german) "($each\\s+)(\\d{1,2})\\.(?!\\s*(?:\\d|(?:$unit|$workday|$weekend|stunden?|minuten?|sekunden?|mal|(?:${full.joinToString("|")})?(?:morgen|(?:vor|nach)?mittag|abend|nacht)|${QuickAdd.months.joinToString("|")}|$day)(?!\\p{L})))(?:$monthTail(?!\\p{L}))?"
        else "($each\\s+)(\\d{1,2})(?:st|nd|rd|th)(?!\\s+(?:$unit|$workday|$weekend|hours?|minutes?|seconds?|times?|mornings?|afternoons?|evenings?|nights?|(?:of\\s+)?(?:${QuickAdd.months.joinToString("|")})|$day)(?!\\p{L}))(?:$monthTail(?!\\p{L}))?")
    private val dateOfEach = regex(if (german) "(am\\s+|zum\\s+|immer\\s+am\\s+)(\\d{1,2})\\.\\s*(?:$monthTail)(?!\\p{L})" else "((?:on\\s+)?the\\s+)(\\d{1,2})(?:st|nd|rd|th)\\s+of\\s+(?:every|each)\\s+month(?!\\p{L})")
    private val monthEnd = regex("(?:$each)\\s+(?:monatsletzten?|monatsende)(?!\\p{L})")
    private val steps = strict("(?i:(?:${if (german) "aller?\\s+($count)|$each(?:\\s+($ordinal))?" else "(?:$each)\\s+(?:($count)|($ordinal))?"})\\s*(${if (german) "$unit|halbe[ns]?\\s+jahre?" else unit}))(?!\\p{L})")
    private val adverbs: List<Pair<Regex, Pair<Repeat, Int>>> = (if (german) listOf("täglich" to (Repeat.DAILY to 1), "(?:14|vierzehn)[- ]?t[äa]g(?:ig|lich)|(?:zwei|2)[- ]?wöchentlich" to (Repeat.WEEKLY to 2), "wöchentlich" to (Repeat.WEEKLY to 1),
        "(?:viertel|1/4)[- ]?jährlich|quartalsweise" to (Repeat.MONTHLY to 3), "halbjährlich" to (Repeat.MONTHLY to 6), "monatlich" to (Repeat.MONTHLY to 1), "jährlich" to (Repeat.YEARLY to 1))
    else listOf("daily" to (Repeat.DAILY to 1), "bi-?weekly|fortnightly" to (Repeat.WEEKLY to 2), "weekly" to (Repeat.WEEKLY to 1), "quarterly" to (Repeat.MONTHLY to 3), "monthly" to (Repeat.MONTHLY to 1), "yearly|annually" to (Repeat.YEARLY to 1)))
        .map { (pattern, value) -> regex("(?:$pattern)(?!\\p{L}|-\\p{L})") to value }
    private val listAhead = Regex("^\\s*,?\\s*(?i:$lead)($list)")
    private val listBehind = strict("(?i:$lead)($list)\\s*,?\\s*$")
    private val several = strict("(?i:$lead)($day(?:$join$day)+)")
    private val eachDays = strict("(?i:$each)(?i:\\s+($ordinal))?\\s+($list)${if (german) "(?i:\\s+morgen(?!\\p{L}))?" else ""}")
    private val eachWork = regex("(?:(?:$each)\\s+(?:$workday)|${if (german) "(?:immer\\s+)?(?:werktags|wochentags)" else "(?:on\\s+)?weekdays"})(?!\\p{L})")
    private val eachWeekend = regex("(?:(?:$each)\\s+(?:$weekend)|${if (german) "an\\s+(?:den\\s+)?wochenenden" else "(?:on\\s+)?weekends"})(?!\\p{L})")
    private val plurals = strict("(?i:$lead)($plural(?:$join$plural)*)")
    private val dayInMonth = regex(if (german) "(?:am|zum|den|immer\\s+am)\\s+(\\d{1,2})\\.(?!\\s*(?:\\d|(?:${QuickAdd.months.joinToString("|")})(?!\\p{L})))" else "(?:on\\s+)?the\\s+(\\d{1,2})(?:st|nd|rd|th)(?!\\s+(?:of\\s+)?(?:${QuickAdd.months.joinToString("|")})(?!\\p{L}))")
    private val perDay = if (german) "(?:am|im|in\\s+(?:der|einer)|an\\s+einem)\\s+(?:tag|woche|monat|jahr|stunde)" else "(?:in|on)\\s+(?:an?|the|one|each|every)\\s+(?:day|week|month|year|hour)"
    private val more = "\\s*(?:${if (german) "und|oder|u\\." else "and|or"}|[,&+/])\\s*(?:(?:${if (german) "am|den" else "on|the"})\\s+)?"
    private val pair = Regex("\\u0001$more(?:$ordinal|$last)(?![\\p{L}\\d])|(?<![\\p{L}\\d])(?:$ordinal|$last)$more\\u0001", RegexOption.IGNORE_CASE)
    private val times = (if (german) "mal" else "times").let { word -> regex("(?:(?:${if (german) "insgesamt|nur" else "for|only"})\\s+(\\d{1,3})\\s*$word|(\\d{1,3})\\s*$word(?!\\s+$perDay(?!\\p{L}))(?!\\s+(?!(?:${if (german) "um|ab|von|bis|am|im|in" else "at|from|until|till|through|starting|on|in"})(?!\\p{L}))\\p{L}))(?!\\p{L}|\\s*\\u0001)") }
    private val end = regex(if (german) "(?:bis(?:\\s+(?:zum|einschließlich))?)\\s+" else "(?:until|till|through)\\s+(?:the\\s+)?")

    private fun days(text: String): Set<DayOfWeek> {
        val found = Regex(day).findAll(text).map { match -> match to DayOfWeek.of(full.indices.first { i -> Regex("(?:(?i:(?:${full[i]})s?)|${brief[i]}\\.?)").matches(match.value) } + 1) }.toList()
        val result = mutableSetOf<DayOfWeek>()
        found.forEachIndexed { i, (match, value) ->
            result += value
            val before = found.getOrNull(i - 1) ?: return@forEachIndexed
            if (Regex("\\s*(?:$span)\\s*", RegexOption.IGNORE_CASE).matches(text.substring(before.first.range.last + 1, match.range.first))) generateSequence(before.second) { it.plus(1) }.takeWhile { it != value }.forEach { result += it }
        }
        return result
    }
    private fun count(text: String): Int = text.trimEnd('.').let { it.toIntOrNull() ?: Regex("\\d+").find(it)?.value?.toInt() ?: (number.indexOf(it.lowercase()).takeIf { i -> i >= 0 }?.plus(2)) ?: (ordinals.indexOfFirst { o -> Regex(o, RegexOption.IGNORE_CASE).matches(it) } + 1) }
    private fun hole(text: String, range: IntRange) = text.replaceRange(range, " \u0001 ")

    private fun nth(match: MatchResult, monthly: Boolean): Found? {
        val (every, order, what, tail) = match.destructured
        val final = Regex(last, RegexOption.IGNORE_CASE).matches(order)
        val position = if (final) -1 else count(order)
        val plain = Regex(if (german) "tag" else "day", RegexOption.IGNORE_CASE).matches(what)
        if (position !in -1..4 || position == 0) return null
        if (!monthly && !(tail.isNotEmpty() && (every.isNotEmpty() || !plain || Regex("(?i)jede|every|each").containsMatchIn(tail))) && !(every.isNotEmpty() && position in setOf(-1, 1))) return null
        if (plain) return if (final) Found(Repeat.MONTHLY, on = Recurrence.LAST) else Found(Repeat.MONTHLY, monthDay = position)
        val code = if (Regex(workday, RegexOption.IGNORE_CASE).matches(what)) Recurrence.WORKDAY else Recurrence.weekdayCode(days(what))
        return Found(Repeat.MONTHLY, on = "$position$code")
    }

    private fun find(text: String): Pair<Found, String>? {
        val step = steps.find(text)
        val adverb = adverbs.firstNotNullOfOrNull { (pattern, value) -> pattern.find(text)?.let { it to value } }
        val monthly = step != null && Regex("mon.*", RegexOption.IGNORE_CASE).matches(step.groupValues[3]) || adverb?.second?.first == Repeat.MONTHLY
        nth.findAll(text).forEach { match -> nth(match, monthly)?.let { found ->
            val rest = hole(text, match.range)
            if (!monthly) return found to rest
            val other = steps.find(rest)?.range ?: adverbs.firstNotNullOfOrNull { (pattern, _) -> pattern.find(rest)?.range } ?: return found to rest
            return found.copy(interval = interval(step, adverb?.second)) to hole(rest, other)
        } }
        (dateOfEach.find(text) ?: eachDate.find(text))?.let { match -> match.groupValues[2].toInt().takeIf { it in 1..31 }?.let { return Found(Repeat.MONTHLY, monthDay = it) to hole(text, match.range) } }
        if (german) monthEnd.find(text)?.let { return Found(Repeat.MONTHLY, on = Recurrence.LAST) to hole(text, it.range) }
        eachWork.find(text)?.let { return Found(Repeat.WEEKLY, days = Recurrence.workdays) to hole(text, it.range) }
        eachWeekend.find(text)?.let { return Found(Repeat.WEEKLY, days = setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)) to hole(text, it.range) }
        if (step != null) return units(text, step.range, unit(step.groupValues[3]), interval(step, null))
        eachDays.find(text)?.let { return Found(Repeat.WEEKLY, it.groupValues[1].ifEmpty { null }?.let(::count) ?: 1, days(it.groupValues[2])) to hole(text, it.range) }
        if (adverb != null) return units(text, adverb.first.range, adverb.second.first, adverb.second.second)?.let { (found, rest) -> found.copy(adverb = true) to rest }
        plurals.find(text)?.let { return Found(Repeat.WEEKLY, days = days(it.groupValues[1])) to hole(text, it.range) }
        return null
    }
    private fun unit(word: String) = when (word.first().lowercaseChar()) { 't', 'd' -> Repeat.DAILY; 'w' -> Repeat.WEEKLY; 'm', 'q', 'h' -> Repeat.MONTHLY; else -> Repeat.YEARLY }
    private fun interval(step: MatchResult?, adverb: Pair<Repeat, Int>?): Int {
        if (step == null) return adverb?.second ?: 1
        val times = step.groupValues[1].ifEmpty { step.groupValues[2] }.ifEmpty { null }?.let(::count) ?: 1
        return times * when (step.groupValues[3].first().lowercaseChar()) { 'q' -> 3; 'h' -> 6; else -> 1 }
    }
    private fun units(text: String, range: IntRange, repeat: Repeat, interval: Int): Pair<Found, String>? {
        if (repeat == Repeat.WEEKLY) {
            listAhead.find(text.substring(range.last + 1))?.let { return Found(repeat, interval, days(it.groupValues[1])) to hole(text, range.first..range.last + it.value.length) }
            listBehind.find(text.substring(0, range.first))?.let { return Found(repeat, interval, days(it.groupValues[1])) to hole(text, it.range.first..range.last) }
        }
        val rest = hole(text, range)
        if (repeat == Repeat.WEEKLY) several.find(rest)?.let { return Found(repeat, interval, days(it.groupValues[1])) to hole(rest, it.range) }
        if (repeat == Repeat.MONTHLY) dayInMonth.find(rest)?.let { match -> match.groupValues[1].toInt().takeIf { it in 1..31 }?.let { return Found(repeat, interval, monthDay = it) to hole(rest, match.range) } }
        return Found(repeat, interval) to rest
    }

    private fun until(text: String, today: LocalDate, repeat: Repeat, locale: Locale): Pair<LocalDate, String>? {
        val months = QuickAdd.months.joinToString("|")
        end.findAll(text).forEach { match ->
            val before = text.substring(0, match.range.first)
            if (repeat == Repeat.YEARLY && Regex("""\d{1,2}\.(?:\s*(?i:$months)\.?|\d{1,2}\.?(?:\d{4}|\d{2})?)?\s*$|(?i:$months)\s+\d{1,2}(?:st|nd|rd|th)?\s*$|\d/\d{1,2}\s*$""").containsMatchIn(before)) return@forEach
            val link = if (german) "bis " else "until "
            val tail = text.substring(match.range.last + 1)
            Regex(if (german) "^(?:(?:ende|jahresende)(?:\\s+des\\s+jahres)?)(?!\\p{L}|\\s+(?:$months))" else "^end\\s+of\\s+(?:the\\s+)?year(?!\\p{L})", RegexOption.IGNORE_CASE).find(tail)?.let { return LocalDate.of(today.year, 12, 31) to before + " \u0001 " + tail.substring(it.value.length) }
            Regex("^(?:${if (german) "ende\\s+" else "(?:the\\s+)?end\\s+of\\s+"})?($months)(?!\\p{L})(?:\\s+((?:19|20)\\d{2}))?(?!\\.?\\s*\\d)", RegexOption.IGNORE_CASE).find(tail)?.let { found ->
                val month = QuickAdd.months.indexOfFirst { Regex(it, RegexOption.IGNORE_CASE).matches(found.groupValues[1]) } + 1
                val year = found.groupValues[2].toIntOrNull() ?: if (month < today.monthValue) today.year + 1 else today.year
                return YearMonth.of(year, month).atEndOfMonth() to before + " \u0001 " + tail.substring(found.value.length)
            }
            val spelled = QuickAdd.spelledDates(link + tail, german, locale)
            val found = Regex("^$link(?:$day,?\\s+)?(?i:den\\s+|dem\\s+)?(\\d{1,2})\\.(\\d{1,2})(\\.?)(\\d{4}|\\d{2})?(?![\\d:])(?!\\s*(?i:uhr|h|[ap]m)(?!\\p{L}))").find(spelled) ?: return@forEach
            val (d, m, dot, y) = found.destructured
            if (dot.isEmpty() && Regex("(?i)\\d\\s*(?:uhr|h)?\\s*$").containsMatchIn(before)) return@forEach
            val date = runCatching { y.toIntOrNull()?.let { LocalDate.of(if (it < 100) 2000 + it else it, m.toInt(), d.toInt()) } ?: LocalDate.of(today.year, m.toInt(), d.toInt()).let { if (it < today) it.plusYears(1) else it } }.getOrNull() ?: return@forEach
            return date to before + " \u0001 " + spelled.substring(found.value.length)
        }
        return null
    }

    private fun scan(text: String, today: LocalDate, locale: Locale, allowEmpty: Boolean): Pair<QuickAdd.Parsed, Boolean>? {
        val (found, cut) = find(text) ?: return null
        if (found.interval !in 1..Recurrence.MAX_INTERVAL || found.repeat == Repeat.MONTHLY && pair.containsMatchIn(cut)) return null
        var rest = cut
        var number: Int? = null
        times.find(rest)?.let { match -> match.groupValues.drop(1).first { it.isNotEmpty() }.toInt().takeIf { it > 0 }?.let { number = it; rest = hole(rest, match.range) } }
        val limit = until(rest, today, found.repeat, locale)?.let { (date, left) -> rest = left; date }
        val (parsed, dated) = QuickAdd.plain(rest, today, locale, allowEmpty || !found.adverb) ?: return null
        if (parsed.title.isEmpty() && (found.adverb || !allowEmpty)) return null
        val from = if (dated) parsed.date else today
        val on = when {
            found.days.isNotEmpty() -> Recurrence.weekdayCode(found.days)
            found.monthDay != null -> if (found.monthDay > 28) Recurrence.FIT + found.monthDay else ""
            found.repeat == Repeat.MONTHLY && found.on.isEmpty() && from.dayOfMonth > 28 -> Recurrence.FIT + from.dayOfMonth
            else -> found.on
        }
        val start = if (found.monthDay != null) generateSequence(YearMonth.from(from)) { it.plusMonths(1) }.map { it.atDay(minOf(found.monthDay, it.lengthOfMonth())) }.first { it >= from }
            else Recurrence.align(from.atStartOfDay(), found.repeat, on).toLocalDate()
        if (number == null && limit != null && limit < start) return null
        val pattern = Recurrence.plain(start, found.repeat, on)
        val until = number?.let { Recurrence.untilAfter(start.atStartOfDay(), found.repeat, pattern, found.interval, it) } ?: limit
        val value = parsed.copy(date = start, endDate = parsed.endDate?.plusDays(ChronoUnit.DAYS.between(parsed.date, start)), rule = RepeatRule(found.repeat, found.interval, pattern, until?.takeIf { it >= start && it.year <= 2100 }))
        return value to true
    }

    companion object {
        private val languages by lazy { QuickRepeat(true) to QuickRepeat(false) }
        fun scan(text: String, today: LocalDate, locale: Locale, allowEmpty: Boolean): Pair<QuickAdd.Parsed, Boolean>? =
            (if (locale.language == "de") languages.first else languages.second).scan(" $text ", today, locale, allowEmpty)
    }
}

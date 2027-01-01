package de.luma.calendar.widget

import android.graphics.Typeface
import android.graphics.text.LineBreaker
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint

internal class ChipTitles(size: Float, private val room: Int, bold: Int = 0) {
    private val paint = TextPaint().apply { textSize = size; typeface = Typeface.create("sans-serif-condensed", Typeface.NORMAL).let { if (bold == 0) it else Typeface.create(it, (400 + bold).coerceIn(1, 1000), false) } }
    private val known = HashMap<Triple<String, Int, Int>, String?>()

    private fun layout(text: String, room: Int) = StaticLayout.Builder.obtain(text, 0, text.length, paint, room).setIncludePad(false).setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_FULL).setBreakStrategy(LineBreaker.BREAK_STRATEGY_HIGH_QUALITY).build()
    private fun wide(text: String) = paint.measureText(text)
    private fun fits(text: String, lines: Int, room: Int): Boolean {
        if (wide(text) <= room) return true
        if (lines == 1 || room < 1) return false
        val sign = text.substringBefore(' ', "")
        if (sign.isNotEmpty() && sign.none(Char::isLetterOrDigit) && wide(sign + " " + text.substringAfter(' ').substringBefore(' ')) > room) return false
        return layout(text, room).lineCount <= lines
    }
    fun long(before: String, title: String) = wide(before + title) > room && wide(best(before, title, 2)) > room
    private fun whole(before: String, title: String, lines: Int, room: Int = this.room): String? = known.getOrPut(Triple(before + "\n" + title, lines, room)) { forms(title).map { before + it }.firstOrNull { fits(it, lines, room) } }
    fun best(before: String, title: String, lines: Int, room: Int = this.room): String = whole(before, title, lines, room) ?: (before + forms(title).last()).let { text ->
        if (lines == 1 || room < 1) return@let text
        val cut = text.take(layout(text, room).let { it.getLineEnd(minOf(lines, it.lineCount) - 1) }).trimEnd()
        if (fits("$cut…", lines, room)) "$cut…" else cut
    }

    companion object {
        fun bold(configuration: android.content.res.Configuration): Int = if (android.os.Build.VERSION.SDK_INT < 31) 0 else configuration.fontWeightAdjustment.takeIf { it != android.content.res.Configuration.FONT_WEIGHT_ADJUSTMENT_UNDEFINED } ?: 0
        private val suffix = Regex("\\s*\\([^()]*\\)\\s*$")
        private fun Int.symbol() = Character.isWhitespace(this) || Character.getType(this).toByte().let { it == Character.OTHER_SYMBOL || it == Character.MODIFIER_SYMBOL || it == Character.SURROGATE || it == Character.FORMAT || it == Character.NON_SPACING_MARK || it == Character.ENCLOSING_MARK }
        fun plain(text: String): String {
            var from = 0; var to = text.length
            while (from < to && text.codePointAt(from).symbol()) from += Character.charCount(text.codePointAt(from))
            while (to > from && text.codePointBefore(to).symbol()) to -= Character.charCount(text.codePointBefore(to))
            return text.substring(from, to)
        }
        fun forms(title: String): List<String> {
            val short = title.replace(suffix, "").ifBlank { title }
            return listOf(title, short, plain(short).ifBlank { short }).distinct()
        }
    }
}

internal class ChipPlan<T>(val chips: List<Triple<T, Int, Int>>, val hidden: Int)

internal fun <T> planChips(values: List<T>, taken: Set<Int>, fit: Int, long: Set<T>, always: Boolean): ChipPlan<T> {
    fun place(limit: Int, lines: (T, Boolean) -> Int): List<Triple<T, Int, Int>> {
        val free = (0 until limit).filterTo(sortedSetOf()) { it !in taken }
        val placed = mutableListOf<Triple<T, Int, Int>>()
        for (item in values) {
            fun spot(size: Int) = free.firstOrNull { start -> (0 until size).all { start + it in free } }
            val size = lines(item, spot(2) != null); val at = spot(size) ?: break
            repeat(size) { free.remove(at + it) }; placed += Triple(item, at, size)
        }
        return placed
    }
    val crowded = values.size + taken.size > fit
    if (always && fit >= 3 && (fit - 1 !in taken)) {
        fun lines(item: T, room: Boolean) = if (item in long && room) 2 else 1
        place(fit, ::lines).takeIf { it.size == values.size }?.let { return ChipPlan(it, 0) }
        return place(fit - 1, ::lines).let { ChipPlan(it, values.size - it.size) }
    }
    if (crowded) return place(if (fit >= 2) fit - 1 else fit) { _, _ -> 1 }.let { ChipPlan(it, values.size - it.size) }
    val doubled = values.filter { it in long }.fold(emptySet<T>()) { chosen, next -> (chosen + next).takeIf { set -> place(fit) { item, _ -> if (item in set) 2 else 1 }.size == values.size } ?: chosen }
    return ChipPlan(place(fit) { item, _ -> if (item in doubled) 2 else 1 }, 0)
}

internal class ChipBar<T>(val value: T, val from: Int, val days: Int, val lane: Int, val titled: Boolean = true) {
    fun split(side: (Int) -> Boolean): List<ChipBar<T>> {
        val cuts = (from + 1 until from + days).filter { side(it) != side(it - 1) }
        return (listOf(from) + cuts).zip(cuts + (from + days)).map { (start, end) -> ChipBar(value, start, end - start, lane, start == from) }
    }
}

internal fun <T> planEntries(values: List<T>, taken: Set<Int>, limit: Int): List<T?> {
    val waiting = ArrayDeque(values)
    return (0 until limit).map { if (it in taken) null else waiting.removeFirstOrNull() }.take(maxOf((taken.maxOrNull() ?: -1) + 1, minOf(limit, values.size + taken.size)))
}

internal fun <T> planBars(days: List<List<T>?>, fit: Int, shift: (T) -> Boolean, counted: Boolean = true): List<ChipBar<T>> {
    val bars = mutableListOf<ChipBar<T>>()
    days.flatMap { it.orEmpty() }.distinct().filterNot(shift).forEach { value ->
        val span = days.indices.filter { days[it]?.contains(value) == true }
        if (span.size < 2) return@forEach
        val limit = if (counted && fit >= 2 && span.any { days[it]!!.size > fit }) fit - 1 else fit
        fun free(day: Int, lane: Int) = lane >= days[day]!!.count(shift) && bars.none { it.lane == lane && day - it.from in 0 until it.days }
        fun run(from: Int, lane: Int) = span.dropWhile { it < from }.takeWhile { free(it, lane) }.size
        var at = span.first()
        while (at <= span.last()) {
            val lane = (0 until limit).maxByOrNull { run(at, it) } ?: return@forEach
            val length = run(at, lane)
            if (length >= 2) bars += ChipBar(value, at, length, lane)
            at += maxOf(length, 1)
        }
    }
    return bars
}

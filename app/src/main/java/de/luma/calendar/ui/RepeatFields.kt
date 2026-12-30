package de.luma.calendar.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import de.luma.calendar.i18n.*
import de.luma.calendar.model.*
import java.time.*
import java.time.format.TextStyle

data class RepeatChoice(val repeat: Repeat = Repeat.NONE, val interval: String = "1", val on: String = "", val until: String? = null, val count: String? = null, val fromDone: Boolean = false, val rhythm: String? = null) : java.io.Serializable {
    val steps: Int get() = if (repeat == Repeat.NONE) 1 else interval.toIntOrNull() ?: 0
    val pattern: String get() = if (repeat == Repeat.NONE || fromDone) "" else on
    fun begin(start: LocalDateTime): LocalDateTime = Recurrence.align(start, repeat, pattern, if (steps > 0 && rhythm == rhythm(repeat, steps, start.toLocalDate())) steps else 1)
    fun end(start: LocalDateTime): String? = when {
        repeat == Repeat.NONE -> null
        count == null -> until
        else -> {
            val times = count.toIntOrNull() ?: 0
            require(times in 1..MAX_COUNT) { "Anzahl der Termine: 1 bis 999." }
            require(steps in 1..Recurrence.MAX_INTERVAL) { "Wiederholungsintervall: 1 bis 999." }
            Recurrence.untilAfter(begin(start), repeat, pattern, steps, times)?.toString()
        }
    }
    fun moved(from: LocalDate, to: LocalDate): RepeatChoice = copy(on = Recurrence.retarget(repeat, on, from, to))
    fun preview(start: LocalDateTime, limit: Int): List<LocalDate> {
        if (repeat == Repeat.NONE || steps !in 1..Recurrence.MAX_INTERVAL) return emptyList()
        val last = runCatching { end(start) }.getOrNull()?.let(LocalDate::parse)
        return Recurrence.sequence(begin(start), repeat, pattern, steps).map { it.toLocalDate() }.takeWhile { last == null || it <= last }.take(limit).toList()
    }
    companion object {
        const val MAX_COUNT = 999
        fun of(event: Event) = RepeatChoice(event.repeat, event.interval.toString(), event.repeatOn, event.until, rhythm = LocalDateTime.parse(event.start).let { start -> known(event.repeat, event.interval, event.repeatOn, start) })
        fun of(task: CalendarTask) = RepeatChoice(task.repeat, task.interval.toString(), task.repeatOn, task.until, fromDone = task.fromDone, rhythm = task.due?.let { known(task.repeat, task.interval, task.repeatOn, LocalDate.parse(it).atStartOfDay()) })
        private fun rhythm(repeat: Repeat, interval: Int, start: LocalDate) = "$repeat|$interval|$start"
        private fun known(repeat: Repeat, interval: Int, on: String, start: LocalDateTime) = if (repeat != Repeat.NONE && Recurrence.matches(start, repeat, on)) rhythm(repeat, interval, start.toLocalDate()) else null
    }
}

internal fun Texts.ordinalDay(on: String): String? {
    if (on == Recurrence.LAST) return this("Am letzten Tag des Monats")
    Recurrence.fitDay(on)?.let { return this("Am %1\$s., sonst am letzten Tag", it) }
    val (position, code) = Recurrence.ordinal(on) ?: return null
    if (code == Recurrence.WORKDAY) return when (position) { -1 -> this("Am letzten Werktag"); 1 -> this("Am ersten Werktag"); else -> this("Am %1\$s. Werktag", position) }
    val day = DayOfWeek.of(Recurrence.codes.indexOf(code) + 1).getDisplayName(TextStyle.FULL_STANDALONE, locale)
    return when (position) { -1 -> this("Am letzten %1\$s", day); 1 -> this("Am ersten %1\$s", day); 2 -> this("Am zweiten %1\$s", day); 3 -> this("Am dritten %1\$s", day); else -> this("Am vierten %1\$s", day) }
}

internal fun Texts.repeatText(repeat: Repeat, interval: Int, on: String = "", fromDone: Boolean = false): String {
    val base = if (interval == 1 || repeat == Repeat.NONE) this(repeat.label) else this(when (repeat) { Repeat.DAILY -> "Alle %1\$s Tage"; Repeat.WEEKLY -> "Alle %1\$s Wochen"; Repeat.MONTHLY -> "Alle %1\$s Monate"; else -> "Alle %1\$s Jahre" }, interval)
    val detail = if (repeat == Repeat.WEEKLY) Recurrence.weekdays(on).takeIf { it.isNotEmpty() }?.joinToString(", ") { it.getDisplayName(TextStyle.SHORT_STANDALONE, locale) } else ordinalDay(on)
    return listOfNotNull(base, detail, this("ab dem Erledigen").takeIf { fromDone }).joinToString(" · ")
}
internal fun Texts.repeatNote(repeat: Repeat, interval: Int, on: String, until: String?): String? = if (repeat == Repeat.NONE) null else
    repeatText(repeat, interval, on) + (until?.let { " · " + this("Bis %1\$s", mediumDate(it, locale)) } ?: "")
internal fun Texts.repeatText(event: Event) = repeatText(event.repeat, event.interval, event.repeatOn)
internal fun Texts.repeatText(task: CalendarTask) = repeatText(task.repeat, task.interval, task.repeatOn, task.fromDone)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RepeatFields(choice: RepeatChoice, start: LocalDateTime, task: Boolean = false, onChange: (RepeatChoice) -> Unit) {
    val t = texts()
    val day = start.toLocalDate()
    var picking by rememberSaveable { mutableStateOf(false) }
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Repeat.entries.forEach { item -> ChoiceChip(choice.repeat == item, { if (choice.repeat != item) onChange(choice.copy(repeat = item, on = "")) }, { Text(t(item.label)) }, Modifier.testTag("repeat-${item.name}")) }
        }
        if (choice.repeat == Repeat.NONE) return@Column
        val steps = choice.steps
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(t("Wiederholen alle"))
            OutlinedTextField(choice.interval, { onChange(choice.copy(interval = it.filter(Char::isDigit).take(3))) }, Modifier.width(88.dp).testTag("repeat-interval"), singleLine = true,
                isError = steps !in 1..Recurrence.MAX_INTERVAL, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), shape = RoundedCornerShape(14.dp))
            Text(t(when (choice.repeat) { Repeat.DAILY -> "Tage"; Repeat.WEEKLY -> "Wochen"; Repeat.MONTHLY -> "Monate"; else -> "Jahre" }), Modifier.weight(1f))
            FilledTonalIconButton({ onChange(choice.copy(interval = (steps - 1).coerceIn(1, Recurrence.MAX_INTERVAL).toString())) }, Modifier.testTag("repeat-less"), enabled = steps > 1) { Text("−", style = MaterialTheme.typography.titleLarge) }
            FilledTonalIconButton({ onChange(choice.copy(interval = (steps + 1).coerceIn(1, Recurrence.MAX_INTERVAL).toString())) }, Modifier.testTag("repeat-more"), enabled = steps < Recurrence.MAX_INTERVAL) { Icon(Icons.Add, t("Abstand vergrößern")) }
        }
        if (task) Row(Modifier.fillMaxWidth().testTag("repeat-from-done").toggleable(choice.fromDone, role = Role.Switch) { onChange(choice.copy(fromDone = it)) }, verticalAlignment = Alignment.CenterVertically) {
            Text(t("Ab dem Erledigen zählen"), Modifier.weight(1f)); Switch(choice.fromDone, null)
        }
        if (!choice.fromDone) when (choice.repeat) {
            Repeat.WEEKLY -> {
                val chosen = Recurrence.weekdays(choice.on).ifEmpty { setOf(day.dayOfWeek) }
                fun choose(days: Set<DayOfWeek>) { if (days.isNotEmpty()) onChange(choice.copy(on = if (days == setOf(day.dayOfWeek)) "" else Recurrence.weekdayCode(days))) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DayOfWeek.entries.forEach { d -> ChoiceChip(d in chosen, { choose(if (d in chosen) chosen - d else chosen + d) }, { Text(d.getDisplayName(TextStyle.SHORT_STANDALONE, t.locale)) }, Modifier.testTag("repeat-day-${d.name}")) }
                    ChoiceChip(chosen == Recurrence.workdays, { choose(if (chosen == Recurrence.workdays) setOf(day.dayOfWeek) else Recurrence.workdays) }, { Text(t("Werktage")) }, Modifier.testTag("repeat-workdays"))
                }
            }
            Repeat.MONTHLY, Repeat.YEARLY -> {
                val monthly = choice.repeat == Repeat.MONTHLY
                val same = if (monthly) t("Am %1\$s.", day.dayOfMonth) else t("Am %1\$s", day.format(Formats.pattern(t.locale, "MMMMd")))
                val options = buildList {
                    add("" to same)
                    val fit = if (monthly) day.dayOfMonth.takeIf { it > 28 } else day.dayOfMonth.takeIf { it == 29 && day.monthValue == 2 }
                    fit?.let { add(Recurrence.FIT + it to t.ordinalDay(Recurrence.FIT + it)!!) }
                    if (day.dayOfMonth <= 28) add(Recurrence.ordinalFor(day).let { it to t.ordinalDay(it)!! })
                    if (day.dayOfMonth > day.lengthOfMonth() - 7) add(Recurrence.lastFor(day).let { it to t.ordinalDay(it)!! })
                    add(Recurrence.LAST to t.ordinalDay(Recurrence.LAST)!!)
                    if (monthly) listOf("1WD", "-1WD").forEach { add(it to t.ordinalDay(it)!!) }
                    if (none { it.first == choice.on }) t.ordinalDay(choice.on)?.let { add(choice.on to it) }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { options.forEach { (code, label) -> ChoiceChip(choice.on == code, { onChange(choice.copy(on = code)) }, { Text(label) }, Modifier.testTag("repeat-on-${code.ifEmpty { "SAME" }}")) } }
                if (choice.on.isEmpty() && (monthly && day.dayOfMonth > 28 || day.dayOfMonth == 29 && day.monthValue == 2)) Text(t("Fehlende Kalendertage werden übersprungen (z. B. 31. Februar)."), style = MaterialTheme.typography.bodySmall, color = quiet)
            }
            else -> Unit
        }
        Text(t("Endet"), style = MaterialTheme.typography.labelLarge, color = quiet)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ChoiceChip(choice.until == null && choice.count == null, { onChange(choice.copy(until = null, count = null)) }, { Text(t("Ohne Ende")) }, Modifier.testTag("repeat-endless"))
            ChoiceChip(choice.until != null && choice.count == null, { picking = true }, { Text(if (choice.until != null && choice.count == null) t("Bis %1\$s", mediumDate(choice.until, t.locale)) else t("Bis Datum")) }, Modifier.testTag("repeat-until"))
            if (!task) ChoiceChip(choice.count != null, { if (choice.count == null) onChange(choice.copy(count = "10", until = null)) }, { Text(t("Nach Anzahl")) }, Modifier.testTag("repeat-count"))
        }
        choice.count?.let { count -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(t("Nach"))
            OutlinedTextField(count, { onChange(choice.copy(count = it.filter(Char::isDigit).take(3))) }, Modifier.width(88.dp).testTag("repeat-count-value"), singleLine = true,
                isError = (count.toIntOrNull() ?: 0) !in 1..RepeatChoice.MAX_COUNT, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), shape = RoundedCornerShape(14.dp))
            Text(t("Terminen"))
        } }
        if (steps in 1..Recurrence.MAX_INTERVAL) {
            Text(t.repeatText(choice.repeat, steps, choice.pattern, choice.fromDone), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("repeat-summary"))
            val format = Formats.pattern(t.locale, if (choice.repeat == Repeat.YEARLY || steps > 90) "EyMMMd" else "MMMEd")
            val dates = remember(choice, start) { choice.preview(start, 5) }
            if (!choice.fromDone && dates.isNotEmpty()) Text(t("Termine: %1\$s", dates.take(4).joinToString("  ·  ") { it.format(format) } + if (dates.size > 4) " …" else ""), style = MaterialTheme.typography.bodySmall, color = quiet, modifier = Modifier.testTag("repeat-preview"))
        }
    }
    if (picking) DatePickerDialog(choice.until?.let(LocalDate::parse) ?: day.plusYears(1), { picking = false }) { onChange(choice.copy(until = it.toString(), count = null)); picking = false }
}

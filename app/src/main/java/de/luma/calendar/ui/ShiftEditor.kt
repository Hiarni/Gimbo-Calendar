package de.luma.calendar.ui

import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.luma.calendar.*
import de.luma.calendar.i18n.*
import de.luma.calendar.model.*
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import android.content.Intent
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.flow.first

@Composable internal fun GoRow(label: String, note: String?, tag: String, icon: androidx.compose.ui.graphics.vector.ImageVector? = null, enabled: Boolean = true, onClick: () -> Unit) =
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(enabled, role = Role.Button, onClick = onClick).heightIn(min = 48.dp).padding(vertical = 4.dp).alpha(if (enabled) 1f else .5f).testTag(tag), verticalAlignment = Alignment.CenterVertically) {
        icon?.let { Icon(it, null, Modifier.padding(end = 12.dp).size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(label)
            note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis) }
        }
        Icon(Icons.Right, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }

@Composable private fun EditGroup(title: String, content: @Composable ColumnScope.() -> Unit) = Column {
    Text(title, Modifier.padding(start = 4.dp, bottom = 6.dp).semantics { heading() }, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainer, border = cardBorder()) { Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), content = content) }
}

@Composable private fun Small(text: String, tag: String? = null) = Text(text, if (tag == null) Modifier else Modifier.testTag(tag), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

internal fun cycleColumns(days: Int) = listOf(7, 6, 5).firstOrNull { days % it == 0 } ?: 7

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
internal const val PAST_HINT = "Das gilt auch für vergangene Monate. Soll es erst ab einem Tag gelten: Plan beenden, duplizieren und die Kopie ab diesem Tag laufen lassen."

@Composable fun ShiftPlanEditor(draft: ShiftDraft, state: CalendarState, holidays: Map<LocalDate, String>, onSave: (ShiftPlan) -> Unit, onRemove: (() -> Unit)? = null, onCancel: () -> Unit) {
    val t = texts(); val locale = t.locale
    val today = rememberToday()
    val context = LocalContext.current
    val initial = draft.initial
    var plan by draft.plan
    var page by rememberSaveable { mutableStateOf(if (draft.new && initial.cycle == ShiftPresets.cycle(ShiftPresets.models.last())) "rhythm" else "") }
    var remindField by rememberSaveable { mutableStateOf(false) }
    var brush by rememberSaveable { mutableStateOf(initial.cycle.first()) }
    var typeEdit by rememberSaveable { mutableStateOf<ShiftType?>(null) }
    var breakEdit by rememberSaveable { mutableStateOf<Pair<Int, ShiftBreak>?>(null) }
    var dateField by rememberSaveable { mutableStateOf<String?>(null) }
    var dayEdit by rememberSaveable { mutableStateOf<LocalDate?>(null) }
    var month by rememberSaveable { mutableStateOf<String?>(null) }
    var discard by rememberSaveable { mutableStateOf(false) }
    var removing by rememberSaveable { mutableStateOf(false) }
    var sorting by rememberSaveable { mutableStateOf(false) }
    val list = rememberLazyListState()
    var addType by remember { mutableStateOf(false) }
    val problem = runCatching { plan.checked() }.exceptionOrNull()?.message?.let { t(it) }
    val n = plan.cycle.size
    val activeBrush = brush.takeIf { id -> plan.types.any { it.id == id } } ?: plan.cycle.first()
    val reference = remember(plan, today) { if (problem == null) runCatching { plan.referenceDate(today) }.getOrNull() else null }
    val position = remember(plan, reference) { reference?.let { runCatching { plan.positionAt(it) }.getOrNull() } }
    fun leave() { if (plan != initial) discard = true else onCancel() }
    fun back() { page = "" }

    when (page) {
        "pay" -> return PaySetupPage(plan, ShiftPayroll.month(maxOf(today, LocalDate.parse(plan.from)), plan.pay.cut), holidays.keys, false, ::back, { plan = it; page = "bonus" }, onSave = { plan = it; back() })
        "bonus" -> return PayEntryPage(plan, ShiftPayroll.month(maxOf(today, LocalDate.parse(plan.from)), plan.pay.cut), null, bonusLeft(plan.pay) ?: PayKind.BONUS, holidays.keys, false, ::back) { plan = plan.copy(pay = it(plan.pay)); back() }
    }

    val preview: @Composable (Boolean) -> Unit = { editable ->
        val home = plan.firstMonth(today); val shown = month?.let(YearMonth::parse) ?: home
        val days = remember(plan, shown) { runCatching { plan.checked().days(shown.atDay(1), shown.plusMonths(1).atDay(1)) }.getOrDefault(emptyList()) }
        val counts = remember(plan, shown) { runCatching { ShiftWork.month(plan.checked().let { it.copy(pay = it.pay.copy(cut = 1)) }, shown, emptySet()) }.getOrNull() }
        Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainer, border = cardBorder()) { Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!editable) Text(t("So sieht der Monat damit aus"), style = MaterialTheme.typography.titleSmall)
            MonthBar(shown.atDay(1).format(Formats.monthTitle(locale)), "shift-preview-month", shown != home, { month = null }) { month = shown.plusMonths(it).toString() }
            ShiftDayGrid(days, today, holidays, state.settings.mondayFirst, "shift-preview", small = true) { dayEdit = it }
            counts?.let { c -> Small(t("%1\$s · %2\$s Stunden", t.plural("%1\$s Schichten", c.counts.filterKeys { !it.off }.values.sum()), hours(c.total))) }
            ShiftLegend(plan, days)
            if (editable) Small(t("Tippe auf einen Tag, um ihn einzeln zu ändern."))
        } }
    }

    @Composable fun sub(title: String, subtitle: String?, content: @Composable ColumnScope.() -> Unit) = PayPage(title, subtitle, "shift-page-$page", ::back, action = { Button(::back, Modifier.padding(end = 12.dp).testTag("shift-page-done")) { Text(t("Fertig")) } }) {
        problem?.let { Text(it, Modifier.testTag("shift-error"), color = MaterialTheme.colorScheme.error) }
        content()
    }

    val dates = (plan.overrides.keys + plan.records.keys).sorted()
    val cycle = t.plural("%1\$s Tage", n)
    val began = LocalDate.parse(plan.from); val run = t(if (began > today) "ab %1\$s" else "seit %1\$s", began.format(Formats.mediumDate(locale))) + ", " + (plan.end?.let { t("bis %1\$s", LocalDate.parse(it).format(Formats.mediumDate(locale))) } ?: t("ohne Ende"))
    when (page) {
        "rhythm" -> sub(t("Rhythmus"), t("%1\$s, wiederholt sich", cycle)) {
            SectionCard(t("1. Schicht wählen")) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { plan.types.forEach { type -> ShiftBrush(type, activeBrush == type.id) { brush = type.id } } }
            }
            SectionCard(t("2. Auf die Tage tippen")) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp), maxItemsInEachRow = cycleColumns(n)) {
                    plan.cycle.forEachIndexed { i, id ->
                        Box(Modifier.testTag("shift-cell-$i")) { ShiftCell(plan.type(id), "${i + 1}", size = 42, selected = i == position, description = t("Tag %1\$s: %2\$s", i + 1, plan.type(id)?.name.orEmpty())) { plan = plan.copy(cycle = plan.cycle.toMutableList().also { it[i] = activeBrush }) } }
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton({ plan = plan.withCycle(plan.cycle + activeBrush, today) }, enabled = n < 366, modifier = Modifier.testTag("shift-day-add")) { Text(t("Tag anfügen")) }
                    OutlinedButton({ plan = plan.withCycle(plan.cycle.dropLast(1), today) }, enabled = n > 1, modifier = Modifier.testTag("shift-day-drop")) { Text(t("Letzten entfernen")) }
                }
            }
            SectionCard(if (reference == null || reference == today) t("3. Wo stehst du heute?") else t("3. Wo stehst du am %1\$s?", reference.pretty(locale))) {
                if (reference != null && position != null) {
                    if (n > 7) {
                        val scroll = rememberScrollState()
                        val step = with(LocalDensity.current) { 44.dp.roundToPx() }
                        LaunchedEffect(position) { scroll.animateScrollTo((position - 3).coerceAtLeast(0) * step) }
                        Row(Modifier.horizontalScroll(scroll), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            plan.cycle.forEachIndexed { i, id ->
                                Box(Modifier.testTag("shift-start-$i")) {
                                    ShiftCell(plan.type(id), "${i + 1}", size = 40, selected = i == position, description = t("Tag %1\$s: %2\$s", i + 1, plan.type(id)?.name.orEmpty())) { plan = plan.withPositionAt(reference, i) }
                                }
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton({ plan = plan.withPositionAt(reference, position - 1) }, Modifier.testTag("shift-today-minus")) { Icon(Icons.Left, t("Einen Tag früher")) }
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            val same = (1 until n).takeWhile { plan.cycle[(position + it) % n] == plan.cycle[position] }.size
                            Text(t("Tag %1\$s von %2\$s", position + 1, n), Modifier.testTag("shift-today"), style = MaterialTheme.typography.titleSmall)
                            Small(plan.type(plan.cycle[position])?.name.orEmpty() + if (same > 0) ", " + t.plural("noch %1\$s Tage", same) else "")
                        }
                        IconButton({ plan = plan.withPositionAt(reference, position + 1) }, Modifier.testTag("shift-today-plus")) { Icon(Icons.Right, t("Einen Tag später")) }
                    }
                } else if (problem == null) Small(t("Der Plan läuft dauerhaft in einer Sonderphase."))
            }
            preview(false)
        }
        "types" -> sub(t("Schichten"), plan.name) {
            SectionCard(null) {
                Text(t("Zeiten, Farben und Kürzel. Frei-Tage zählen keine Stunden."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                plan.types.forEach { type ->
                    Surface(onClick = { typeEdit = type }, shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, border = cardBorder(), modifier = Modifier.testTag("shift-type-${type.id}")) {
                        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            ShiftCell(type, size = 32)
                            Column(Modifier.weight(1f)) {
                                Text(type.name, style = MaterialTheme.typography.titleSmall)
                                Text(listOf(type.time().ifEmpty { t(if (type.off) "Frei" else "Ganztägig") }, if (type.minutes > 0) t("%1\$s Std.", hours(type.paid)) else "", if (type.rest > 0) t("%1\$s Min. Pause", type.rest) else "", if (type.bonus > 0) t("Zulage %1\$s", money(type.bonus.toLong(), t)) else "", if (type.credit) t("Geplante Stunden anrechnen") else "", if (!type.shown) t("ausgeblendet") else "").filter(String::isNotEmpty).joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            MoreMenu(type.name, "shift-type-more-${type.id}") { run ->
                                MenuEntry(t("Bearbeiten"), Icons.Edit, "shift-type-edit") { run { typeEdit = type } }
                                MenuEntry(t("Duplizieren"), Icons.Copy, "shift-type-copy", enabled = plan.types.size < 20) { run { plan = plan.copy(types = plan.types.flatMap { if (it.id == type.id) listOf(it, it.copy(id = freeType(plan), name = t("%1\$s (Kopie)", it.name.take(20)).take(30))) else listOf(it) }) } }
                                if (plan.types.size > 1) MenuEntry(t("Reihenfolge ändern"), Icons.Drag, "shift-type-order") { run { sorting = true } }
                                MenuLine()
                                MenuEntry(t("Löschen"), Icons.Delete, "shift-type-delete", danger = true, enabled = plan.types.size > 1 && !plan.uses(type.id)) { run { plan = plan.copy(types = plan.types.filterNot { it.id == type.id }) } }
                            }
                        }
                    }
                }
                if (plan.types.size < 20) Box {
                    OutlinedButton({ addType = true }, Modifier.testTag("shift-type-add")) { Icon(Icons.Add, null); Spacer(Modifier.width(8.dp)); Text(t("Schicht hinzufügen")) }
                    DropdownMenu(addType, { addType = false }) {
                        ShiftPresets.types.values.filter { preset -> plan.types.none { it.id == preset.id } }.forEach { preset ->
                            DropdownMenuItem({ Text(t(preset.name)) }, { plan = plan.copy(types = plan.types + preset.copy(name = t(preset.name))); addType = false }, leadingIcon = { Box(Modifier.size(12.dp).background(Color(preset.color), CircleShape)) })
                        }
                        DropdownMenuItem({ Text(t("Eigene Schicht")) }, {
                            typeEdit = ShiftType(freeType(plan), "", "", gimboPalette[plan.types.size % gimboPalette.size], "08:00", "16:00"); addType = false
                        })
                    }
                }
            }
        }
        "breaks" -> sub(t("Sonderphasen"), plan.name) {
            SectionCard(null) {
                Text(t("Wiederkehrende Blöcke, die den Rhythmus unterbrechen, zum Beispiel alle 3 Monate 3 Wochen Regie. Danach geht es an einer wählbaren Stelle weiter."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                plan.breaks.forEachIndexed { index, rule ->
                    Surface(onClick = { breakEdit = index to rule }, shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, border = cardBorder(), modifier = Modifier.testTag("shift-break-$index")) {
                        Column(Modifier.fillMaxWidth().padding(12.dp)) {
                            Text(rule.name, style = MaterialTheme.typography.titleSmall)
                            Text(t("%1\$s ab %2\$s · %3\$s", if (rule.every == 1) t(if (rule.unit == ShiftEvery.WEEKS) "Jede Woche" else "Jeden Monat") else t(if (rule.unit == ShiftEvery.WEEKS) "Alle %1\$s Wochen" else "Alle %1\$s Monate", rule.every), (rule.starts(LocalDate.of(2100, 12, 31)).firstOrNull() ?: LocalDate.parse(rule.first)).pretty(locale), t.plural("%1\$s Tage", rule.days)) + (rule.until?.let { " · " + t("bis %1\$s", LocalDate.parse(it).pretty(locale)) } ?: ""), style = MaterialTheme.typography.bodySmall)
                            Text(when (rule.resume) { ShiftResume.POSITION -> t("Danach weiter mit Tag %1\$s (%2\$s)", rule.position + 1, plan.type(plan.cycle.getOrElse(rule.position) { plan.cycle[0] })?.name.orEmpty()); else -> t(rule.resume.label) },
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                if (plan.breaks.size < 10) OutlinedButton({
                    val regie = plan.types.firstOrNull { it.id == "R" }?.id ?: plan.cycle.first()
                    val free = plan.types.firstOrNull { it.off && !it.credit }?.id ?: plan.types.firstOrNull { it.off }?.id ?: regie
                    breakEdit = -1 to ShiftBreak(t("Regie"), today.with(java.time.temporal.TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY)).toString(), 3, ShiftEvery.MONTHS, 21,
                        listOf(regie, regie, regie, regie, regie, free, free), byWeekday = true, position = 0)
                }, Modifier.testTag("shift-break-add")) { Icon(Icons.Add, null); Spacer(Modifier.width(8.dp)); Text(t("Sonderphase hinzufügen")) }
            }
        }
        "run" -> sub(t("Laufzeit"), run) {
            SectionCard(null, t("Der Beginn ändert den Rhythmus nicht: Der heutige Tag bleibt derselbe.")) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    AssistChip({ dateField = "from" }, { Text(t("Gilt ab %1\$s", LocalDate.parse(plan.from).format(Formats.mediumDate(locale)))) }, Modifier.testTag("shift-from"))
                    AssistChip({ dateField = "end" }, { Text(plan.end?.let { t("Endet %1\$s", LocalDate.parse(it).format(Formats.mediumDate(locale))) } ?: t("Ohne Ende")) })
                    if (plan.end != null) IconButton({ plan = plan.copy(end = null) }) { Icon(Icons.Close, t("Ende entfernen")) }
                }
            }
        }
        "target" -> sub(t("Soll-Stunden"), plan.name) {
            SectionCard(null, t("Soll-Stunden für Differenz und Saldo. Leer lassen, wenn es kein Soll gibt.")) { TargetFields(plan) { plan = it } }
        }
        "name" -> sub(t("Name und Person"), null) {
            SectionCard(t("Name")) { OutlinedTextField(plan.name, { plan = plan.copy(name = it.take(40)) }, Modifier.fillMaxWidth().testTag("shift-name"), label = { Text(t("Name")) }, singleLine = true) }
            if (plan.partner || state.shifts.any { it.id != initial.id }) SectionCard(t("Person")) {
                Row(Modifier.fillMaxWidth().toggleable(plan.partner, role = Role.Switch) { plan = plan.copy(partner = it) }.testTag("shift-partner"), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(t("Plan einer zweiten Person"), style = MaterialTheme.typography.titleSmall)
                        Small(t("Etwa für Partner oder Partnerin: erscheint im Kalender als schmaler Streifen unter deinen Schichten, gemeinsame freie Tage werden umrandet."))
                    }
                    Switch(plan.partner, null)
                }
            }
        }
        "remind" -> sub(t("Erinnerung am Vorabend"), plan.name) {
            SectionCard(null) {
                Text(t("Benachrichtigung am Abend vor jeder Schicht mit Schichtname und Zeiten. Freie Tage werden übersprungen."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(Modifier.toggleable(plan.remind, role = Role.Switch) { plan = plan.copy(remind = it) }.testTag("shift-remind"), verticalAlignment = Alignment.CenterVertically) {
                    Text(t("Am Vorabend erinnern"), Modifier.weight(1f))
                    Switch(plan.remind, null)
                }
                if (plan.remind) {
                    AssistChip({ remindField = true }, { Text(t("Um %1\$s", Formats.timeText(context, locale, plan.remindAt))) }, Modifier.testTag("shift-remind-time"))
                    if (!de.luma.calendar.reminders.ReminderScheduler.notificationsAllowed(context)) {
                        Text(t("Ohne Benachrichtigungsfreigabe bleiben Erinnerungen stumm; Freigabe später in den Einstellungen möglich."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        TextButton({ runCatching { context.startActivity(Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)) } }) { Text(t("Benachrichtigungen erlauben")) }
                    }
                }
            }
        }
        "changes" -> sub(t("Tagesänderungen"), plan.name) {
            SectionCard(null, t("Geänderte Tage: %1\$s", dates.size)) {
                dates.filter { it >= today.toString() }.take(30).ifEmpty { dates.takeLast(30) }.forEach { date ->
                    val day = remember(plan, date) { plan.day(LocalDate.parse(date)) }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(day.date.pretty(locale), Modifier.weight(1f))
                        Text((day.type?.name ?: t("keine Schicht")) + if (day.timed && day.length > 0) " " + Formats.timeText(context, locale, day.start!!) + "–" + Formats.timeText(context, locale, day.end!!) else "", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        IconButton({ plan = plan.copy(overrides = plan.overrides - date, records = plan.records - date) }) { Icon(Icons.Close, t("Änderung entfernen")) }
                    }
                }
            }
        }
        else -> {
            androidx.activity.compose.BackHandler(onBack = ::leave)
            val rows: LazyListScope.(Boolean) -> Unit = { withPreview ->
                if (withPreview) item { preview(true) }
                item { EditGroup(t("Plan")) {
                    GoRow(t("Rhythmus"), cycle + if (position != null && reference == today) " · " + t("heute ist Tag %1\$s", position + 1) else "", "shift-row-rhythm", Icons.Repeat) { page = "rhythm" }
                    GoRow(t("Schichten"), plan.types.joinToString(", ") { it.name }, "shift-row-types", Icons.Clock) { page = "types" }
                    GoRow(t("Sonderphasen"), plan.breaks.map { it.name }.distinct().joinToString(", ").ifEmpty { t("Keine") }, "shift-row-breaks", Icons.Bookmark) { page = "breaks" }
                    GoRow(t("Laufzeit"), run, "shift-row-run", Icons.Calendar) { page = "run" }
                    if (dates.isNotEmpty()) GoRow(t("Tagesänderungen"), t("Geänderte Tage: %1\$s", dates.size), "shift-row-changes", Icons.Edit) { page = "changes" }
                } }
                item { EditGroup(t("Stunden und Lohn")) {
                    GoRow(t("Soll-Stunden"), if (plan.target <= 0) t("Kein Soll") else t(if (plan.weekly) "%1\$s Std. pro Woche" else "%1\$s Std. pro Monat", hours(plan.target)), "shift-row-target", Icons.Clock) { page = "target" }
                    GoRow(t("Lohn"), paySummary(plan.pay), "shift-row-pay", Icons.Tune, problem == null) { page = "pay" }
                } }
                item { EditGroup(t("Mehr")) {
                    GoRow(t("Name und Person"), if (plan.partner) plan.name + " · " + t("Zweite Person") else plan.name, "shift-row-name", Icons.Edit) { page = "name" }
                    if (!plan.partner) GoRow(t("Erinnerung am Vorabend"), if (plan.remind) t("Um %1\$s", Formats.timeText(context, locale, plan.remindAt)) else t("Aus"), "shift-row-remind", Icons.Bell) { page = "remind" }
                } }
                if (onRemove != null) item {
                    TextButton({ if (plan != initial) removing = true else onRemove() }, Modifier.testTag("shift-remove")) { Icon(Icons.Delete, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.error); Spacer(Modifier.width(8.dp)); Text(t("Schichtplan löschen"), color = MaterialTheme.colorScheme.error) }
                }
            }
            Column(Modifier.fillMaxSize().imePadding()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(::leave) { Icon(Icons.Close, t("Abbrechen")) }
                    Column(Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(plan.name.ifBlank { t("Neuer Schichtplan") }, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (onRemove == null && plan.name.isNotBlank()) Small(t("Neuer Schichtplan"))
                    }
                    Button({ onSave(plan) }, Modifier.padding(end = 12.dp).testTag("shift-save"), enabled = problem == null && !state.busy) { Text(t("Speichern")) }
                }
                (problem ?: state.formError)?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp).testTag("shift-error")) }
                if (problem == null && !draft.new && plan.rewritesPast(initial, today)) Text(t(PAST_HINT), Modifier.padding(horizontal = 16.dp, vertical = 4.dp).testTag("shift-past"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                    val wide = maxWidth >= 720.dp
                    Row(Modifier.widthIn(max = if (wide) 1100.dp else 720.dp).fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        LazyColumn(Modifier.weight(1f).fillMaxHeight().testTag("shift-editor"), list, contentPadding = PaddingValues(start = 16.dp, end = if (wide) 0.dp else 16.dp, top = 4.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) { rows(!wide) }
                        if (wide) Column(Modifier.width(380.dp).fillMaxHeight().verticalScroll(rememberScrollState()).padding(top = 4.dp, end = 16.dp, bottom = 40.dp)) { preview(true) }
                    }
                }
            }
        }
    }
    if (removing && onRemove != null) AskDialog(t("%1\$s löschen?", t("Schichtplan")), t("Nicht gespeicherte Änderungen gehen verloren."), t("Löschen"), { removing = false }, !state.busy) { onRemove() }
    typeEdit?.let { type -> ShiftTypeDialog(type, plan, { typeEdit = null }, onRemove = { plan = plan.copy(types = plan.types.filterNot { it.id == type.id }); typeEdit = null }) { value ->
        plan = plan.copy(types = if (plan.types.any { it.id == value.id }) plan.types.map { if (it.id == value.id) value else it } else plan.types + value); typeEdit = null
    } }
    if (sorting) OrderDialog(plan.types.map { it.id to it.name }, { sorting = false }) { ids -> plan = plan.copy(types = plan.types.sortedBy { ids.indexOf(it.id) }); sorting = false }
    breakEdit?.let { (index, rule) -> ShiftBreakDialog(rule, plan, { breakEdit = null }, onRemove = if (index >= 0) ({ plan = plan.copy(breaks = plan.breaks.filterIndexed { i, _ -> i != index }); breakEdit = null }) else null) { value ->
        plan = plan.copy(breaks = if (index >= 0) plan.breaks.mapIndexed { i, b -> if (i == index) value else b } else plan.breaks + value); breakEdit = null
    } }
    if (remindField) {
        TimeDialog(t("Erinnerung am Vorabend"), LocalTime.parse(plan.remindAt), { remindField = false }) { plan = plan.copy(remindAt = it.toString()); remindField = false }
    }
    dayEdit?.let { date ->
        if (problem != null) dayEdit = null
        else ShiftDayDialog(plan, date, holidays, { dayEdit = null }, onRecord = { plan = plan.withRecord(date, it); dayEdit = null }, onRange = { until, id -> plan = plan.withDays(date, until, id) { t(it) }; dayEdit = null }) { id -> plan = plan.withDays(date, date, id) { t(it) }; dayEdit = null }
    }
    dateField?.let { field ->
        DatePickerDialog(LocalDate.parse(if (field == "from") plan.from else plan.end ?: plan.from), { dateField = null }) { d ->
            plan = if (field == "from") plan.withFrom(d, today) else plan.copy(end = d.toString()); dateField = null
        }
    }
    if (discard) DiscardChangesDialog({ discard = false; onCancel() }, { discard = false })
}

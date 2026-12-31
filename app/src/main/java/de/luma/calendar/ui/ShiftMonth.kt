package de.luma.calendar.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.luma.calendar.CalendarState
import de.luma.calendar.i18n.*
import de.luma.calendar.model.*
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.time.temporal.WeekFields

@Composable private fun dayHeight(view: ShiftView, small: Boolean): Dp = with(LocalDensity.current) {
    maxOf(if (small) 38.dp else 46.dp, when (view.cells) { ShiftCells.COLOR -> 18.sp.toDp() + 14.dp; ShiftCells.CODE -> 13.sp.toDp() + 17.sp.toDp() + if (small) 8.dp else 16.dp; ShiftCells.TIME -> 13.sp.toDp() + 17.sp.toDp() + 11.sp.toDp() + 8.dp })
}

@Composable private fun span(day: ShiftDay): String {
    val t = texts(); val start = day.start ?: return ""; val end = day.end ?: return ""
    fun short(value: String) = Formats.timeText(t.context, t.locale, value).lowercase(t.locale).filterNot { it.isWhitespace() || it == '\u202f' }.replace(":00", "").let { if (it.length > 1 && it[0] == '0' && it[1].isDigit()) it.drop(1) else it }
    return (short(start) + "–" + short(end)).takeIf { it.length <= 7 } ?: short(start)
}

@Composable private fun ShiftDayCell(day: ShiftDay, today: LocalDate, holiday: String?, view: ShiftView, height: Dp, modifier: Modifier, faded: Boolean, onClick: () -> Unit) {
    val t = texts(); val locale = t.locale
    val back = day.type?.let { Color(it.color) } ?: MaterialTheme.colorScheme.surfaceContainerHighest
    val ink = day.type?.let { Color(textOnAccent(it.color.toInt())) } ?: MaterialTheme.colorScheme.onSurfaceVariant
    val label = listOfNotNull(day.date.pretty(locale), day.type?.name ?: t("keine Schicht"), day.phase?.name, holiday, if (day.changed || day.timed) t("geändert") else null, day.record?.note?.ifEmpty { null }).joinToString(", ")
    Surface(onClick = onClick, shape = RoundedCornerShape(8.dp), color = back.copy(alpha = if (faded) .5f else if (day.phase != null) .75f else 1f),
        border = if (day.date == today) BorderStroke(2.dp, MaterialTheme.colorScheme.onSurface) else null,
        modifier = modifier.height(height).semantics(mergeDescendants = true) { contentDescription = label }) {
        Box {
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                if (view.cells == ShiftCells.COLOR) Text(day.date.dayOfMonth.toString(), fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold, color = ink, maxLines = 1)
                else {
                    Text(day.date.dayOfMonth.toString(), fontSize = 10.sp, lineHeight = 13.sp, color = ink.copy(alpha = .8f), maxLines = 1)
                    Text(day.type?.short ?: "", fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.Bold, color = ink, maxLines = 1, overflow = TextOverflow.Clip)
                    if (view.cells == ShiftCells.TIME) Text(span(day), fontSize = 9.sp, lineHeight = 11.sp, letterSpacing = 0.sp, color = ink, maxLines = 1, softWrap = false, overflow = TextOverflow.Clip)
                }
            }
            if (holiday != null) Box(Modifier.align(Alignment.TopEnd).padding(3.dp).size(6.dp).background(MaterialTheme.colorScheme.error, CircleShape).testTag("shift-holiday-${day.date}"))
            if (day.changed || day.record != null) Box(Modifier.align(Alignment.TopStart).padding(3.dp).size(6.dp).background(ink, CircleShape))
        }
    }
}

@Composable internal fun ShiftDayGrid(days: List<ShiftDay>, today: LocalDate, holidays: Map<LocalDate, String>, mondayFirst: Boolean, tag: String, view: ShiftView = ShiftView(), small: Boolean = false, onDay: (LocalDate) -> Unit) {
    val locale = texts().locale; val height = dayHeight(view, small)
    val offset = days.firstOrNull()?.let { weekOffset(it.date, mondayFirst) } ?: 0
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            if (view.weekNumbers) Spacer(Modifier.width(20.dp))
            (0 until 7).map { DayOfWeek.of(Math.floorMod((if (mondayFirst) 0 else 6) + it, 7) + 1) }.forEach {
                Text(it.getDisplayName(TextStyle.NARROW, locale), Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall, color = quiet)
            }
        }
        (0 until (offset + days.size + 6) / 7).forEach { week ->
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                if (view.weekNumbers) LimitText(1.2f) {
                    val number = days.first().date.minusDays(offset.toLong()).plusDays(week * 7L + if (mondayFirst) 0 else 1).get(WeekFields.ISO.weekOfWeekBasedYear())
                    val name = texts()("Kalenderwoche %1\$s", number)
                    Text(number.toString(), Modifier.width(20.dp).semantics { contentDescription = name }, textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall, color = quiet, maxLines = 1, softWrap = false)
                }
                (0 until 7).forEach { col ->
                    val day = days.getOrNull(week * 7 + col - offset)
                    if (day == null) Spacer(Modifier.weight(1f).height(height))
                    else ShiftDayCell(day, today, if (view.holidays) holidays[day.date] else null, view, height, Modifier.weight(1f).testTag("$tag-${day.date}"), view.dimPast && day.date < today) { onDay(day.date) }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun ShiftLegend(plan: ShiftPlan, days: List<ShiftDay>, modifier: Modifier = Modifier) {
    val counts = remember(days) { days.mapNotNull { it.type }.groupingBy { it.id }.eachCount() }
    val types = remember(plan, days) { (plan.types + days.mapNotNull { it.type }).distinctBy { it.id } }
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        types.forEach { type -> counts[type.id]?.let { count ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Box(Modifier.size(10.dp).background(Color(type.color), CircleShape)); Text("${type.name} $count", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } }
    }
}

@Composable internal fun MonthBar(title: String, tag: String, away: Boolean, onToday: () -> Unit, onStep: (Long) -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) {
    val t = texts()
    IconButton({ onStep(-1) }) { Icon(Icons.Left, t("Vorheriger Zeitraum")) }
    Text(title, Modifier.weight(1f).testTag(tag), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleSmall)
    if (away) IconButton(onToday, Modifier.testTag("$tag-today")) { Icon(Icons.Today, t("Heute")) }
    IconButton({ onStep(1) }) { Icon(Icons.Right, t("Nächster Zeitraum")) }
}

internal fun ShiftPlan.firstMonth(today: LocalDate): YearMonth = YearMonth.from(maxOf(minOf(today, end?.let(LocalDate::parse) ?: today), LocalDate.parse(from)))

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun ShiftPlanCard(plan: ShiftPlan, today: LocalDate, holidays: Map<LocalDate, String>, state: CalendarState, onEdit: () -> Unit, onAccount: (YearMonth?) -> Unit, onDay: (LocalDate) -> Unit, menu: @Composable ((() -> Unit) -> Unit) -> Unit) {
    val t = texts(); val locale = t.locale; val mondayFirst = state.settings.mondayFirst; val view = state.settings.shiftView
    val home = remember(plan.from, plan.end, today) { plan.firstMonth(today) }
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    val shown = chosen?.takeIf { !view.twoWeeks }?.let(YearMonth::parse) ?: home
    val begin = LocalDate.parse(plan.from); val finish = plan.end?.let(LocalDate::parse)
    val days = remember(plan, shown, view.twoWeeks, today, mondayFirst) {
        if (!view.twoWeeks) plan.days(shown.atDay(1), shown.plusMonths(1).atDay(1))
        else maxOf(minOf(today, finish ?: today), begin).let { it.minusDays(weekOffset(it, mondayFirst).toLong()) }.let { plan.days(it, it.plusDays(14)) }
    }
    val near = remember(plan, today) { plan.days(today, today.plusDays(2)) }
    val next = remember(plan, today) { plan.days(maxOf(today.plusDays(1), begin), maxOf(today, begin).plusDays(62)).firstOrNull { ShiftWork.works(it) } }
    val special = remember(plan, today) { plan.breaks.mapNotNull { rule -> rule.starts(today.plusYears(2)).firstOrNull { it >= today && plan.day(it).phase == rule }?.let { rule to it } }.minByOrNull { it.second } }
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainer, border = cardBorder(), modifier = Modifier.testTag("shift-plan-${plan.id}")) {
        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    FlowRow(verticalArrangement = Arrangement.spacedBy(4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                        Text(plan.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (plan.partner) Badge(t("Zweite Person"), "shift-partner-badge-${plan.id}")
                        if (!plan.enabled) Badge(t("Nicht im Kalender"), "shift-hidden-badge-${plan.id}")
                    }
                    val type = near[0].type
                    val now = if (today < begin) t("Beginnt am %1\$s", begin.pretty(locale)) else if (finish != null && today > finish) t("Beendet am %1\$s", finish.format(Formats.mediumDate(locale)))
                        else if (type?.off == true && !type.credit) t("Heute frei") else t("Heute: %1\$s", type?.label() ?: t("keine Schicht"))
                    val later = next?.takeIf { today >= begin || it.date > begin }?.let { if (it.date == today.plusDays(1)) t("Morgen: %1\$s", it.type?.name.orEmpty()) else t("Nächste Schicht: %1\$s", it.date.format(Formats.shortDay(locale)) + ", " + it.type?.name.orEmpty()) }
                    Text(listOfNotNull(now, near[0].phase?.name, later).joinToString(" · "), Modifier.testTag("shift-now-${plan.id}"), style = MaterialTheme.typography.bodyMedium, color = quiet)
                }
                MoreMenu(plan.name, "shift-more-${plan.id}", menu)
            }
            if (!view.twoWeeks) MonthBar(shown.atDay(1).format(Formats.monthTitle(locale)), "shift-month-title-${plan.id}", shown != home, { chosen = null }) { chosen = shown.plusMonths(it).toString() }
            ShiftDayGrid(days, today, holidays, mondayFirst, "shift-strip-${plan.id}", view, onDay = onDay)
            if (view.legend) ShiftLegend(plan, days, Modifier.testTag("shift-legend-${plan.id}"))
            val period = remember(plan, shown, today) { plan.periodOf(shown, today) }
            if (view.hours) ShiftTiles(plan, period, holidays.keys, view.twoWeeks) { onAccount(period) }
            special?.let { (rule, first) -> Text(t("Nächste Sonderphase: %1\$s ab %2\$s", rule.name, first.pretty(locale)), style = MaterialTheme.typography.bodySmall, color = quiet) }
            val compact = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
            val stacked = textRoom() < 300f
            @Composable fun account(modifier: Modifier) = FilledTonalButton({ onAccount(period) }, modifier.testTag("shift-hours-${plan.id}"), contentPadding = compact) { Text(t("Stunden & Lohn"), maxLines = 1, overflow = TextOverflow.Ellipsis) }
            if (stacked) account(Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (!stacked) account(Modifier.weight(1f))
                OutlinedButton(onEdit, Modifier.weight(1f).testTag("shift-edit-${plan.id}"), enabled = !state.busy, contentPadding = compact) { Text(t("Bearbeiten"), maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        }
    }
}

@Composable private fun Badge(text: String, tag: String) = Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.tertiaryContainer, modifier = Modifier.testTag(tag)) {
    Text(text, Modifier.padding(horizontal = 8.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onTertiaryContainer)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun ShiftTiles(plan: ShiftPlan, period: YearMonth, holidays: Set<LocalDate>, named: Boolean, onAccount: () -> Unit) {
    val t = texts(); val landed = rememberLanded(plan); val account = rememberShiftHours(landed, period, holidays)
    val tiles = listOfNotNull(
        t("Stunden") to (account.target?.let { t("%1\$s von %2\$s", hours(account.total), hours(it)) } ?: t("%1\$s Std.", hours(account.total))),
        if (account.target == null) t("Schichten") to account.shifts.toString() else t("Saldo") to (account.balance?.let { t("%1\$s Std.", signed(it)) } ?: "…"),
        if (account.pending) t(if (landed.pay.netted) "Netto" else "Brutto") to "…" else account.slip?.let { if (it.exact) t("Netto") to money(it.net, t) else t("Brutto") to money(it.gross, t) })
    LimitText(1.3f) { FlowRow(Modifier.fillMaxWidth().testTag("shift-balance-${plan.id}"), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        tiles.forEach { (title, value) ->
            Surface(onClick = onAccount, shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest, modifier = Modifier.weight(1f).widthIn(min = 96.dp)) {
                Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                    Text(title, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(value, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    } }
    if (holidayGap(landed, period, holidays)) HolidayNote()
    if (plan.pay.cut != 1 || named) Text(if (plan.pay.cut != 1) t("Abrechnung %1\$s", shiftPeriodTitle(plan, period)) else shiftPeriodTitle(plan, period), Modifier.testTag("shift-period-${plan.id}"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun ShiftSheet(title: String, tag: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) =
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 24.dp).testTag(tag), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge); content()
        }
    }

@Composable internal fun ShiftViewSheet(settings: AppSettings, onChange: (AppSettings) -> Unit, onDismiss: () -> Unit) {
    val t = texts(); val view = settings.shiftView
    fun change(value: ShiftView) = onChange(settings.copy(shiftView = value))
    @Composable fun switch(label: String, value: Boolean, tag: String, note: String? = null, set: (Boolean) -> Unit) {
        SettingSwitch(t(label), value, Modifier.heightIn(min = 48.dp).testTag(tag), set)
        note?.let { Text(t(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
    ShiftSheet(t("Ansicht einstellen"), "shift-view-sheet", onDismiss) {
        Text(t("Zeitraum"), style = MaterialTheme.typography.labelLarge)
        SwitchRow(listOf(false, true), view.twoWeeks, { t(if (it) "Zwei Wochen" else "Ganzer Monat") }, Modifier.fillMaxWidth(), { "shift-weeks-$it" }) { change(view.copy(twoWeeks = it)) }
        Text(t("In den Tagen"), style = MaterialTheme.typography.labelLarge)
        SwitchRow(ShiftCells.entries, view.cells, { t(it.label) }, Modifier.fillMaxWidth(), { "shift-cells-${it.name}" }) { change(view.copy(cells = it)) }
        switch("Kalenderwochen", view.weekNumbers, "shift-view-weeks") { change(view.copy(weekNumbers = it)) }
        switch("Feiertage markieren", view.holidays, "shift-view-holidays") { change(view.copy(holidays = it)) }
        switch("Legende mit Anzahl", view.legend, "shift-view-legend") { change(view.copy(legend = it)) }
        switch("Stunden und Lohn auf der Karte", view.hours, "shift-view-hours", "Aus: Beträge sieht man erst auf der Seite „Stunden & Lohn“.") { change(view.copy(hours = it)) }
        switch("Vergangene Tage blasser", view.dimPast, "shift-view-dim") { change(view.copy(dimPast = it)) }
        HorizontalDivider()
        switch("„Schichten“ in der unteren Leiste zeigen", settings.shiftNav, "shift-view-nav") { onChange(settings.copy(shiftNav = it)) }
    }
}

@Composable internal fun FreeTogetherSheet(plans: List<ShiftPlan>, today: LocalDate, onDismiss: () -> Unit) {
    val t = texts(); val locale = t.locale
    val runs = remember(plans, today) { ShiftWork.freeTogether(plans, today, today.plusMonths(3)).take(12) }
    ShiftSheet(t("Gemeinsam frei"), "shift-together-sheet", onDismiss) {
        Text(t("Tage ohne Arbeitsschicht in allen aktiven Plänen, nächste 3 Monate.") + if (plans.any { it.partner }) " " + t("Im Kalender sind sie umrandet.") else "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (runs.isEmpty()) Text(t("Keine gemeinsamen freien Tage in den nächsten 3 Monaten."), color = MaterialTheme.colorScheme.onSurfaceVariant)
        runs.forEach { (from, until) ->
            val weekend = generateSequence(from) { it.plusDays(1) }.takeWhile { it <= until }.map { it.dayOfWeek }.toSet().containsAll(setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY))
            Row(Modifier.testTag("shift-free-$from"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (from == until) from.pretty(locale) else "${from.pretty(locale)} – ${until.pretty(locale)}", Modifier.weight(1f))
                if (weekend) Badge(t("Wochenende"), "shift-weekend-$from")
            }
        }
    }
}

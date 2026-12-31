package de.luma.calendar.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import de.luma.calendar.i18n.*
import de.luma.calendar.model.*
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle

private enum class AccountSpan(val label: String) { OVERVIEW("Übersicht"), HOURS("Stunden"), PAY("Lohn"), YEAR("Jahr") }

@Composable internal fun shiftPeriodTitle(plan: ShiftPlan, month: YearMonth): String {
    val locale = texts().locale
    if (plan.pay.cut == 1) return month.atDay(1).format(Formats.monthTitle(locale))
    val (first, last) = ShiftPayroll.range(month, plan.pay.cut)
    return first.format(Formats.pattern(locale, "MMMd")) + " – " + last.format(Formats.mediumDate(locale))
}

@Composable internal fun ShiftAccountPage(raw: ShiftPlan, chosen: MutableState<String?>, holidays: Map<LocalDate, String>, known: suspend () -> Map<LocalDate, String>, onDay: (LocalDate) -> Unit, onPay: ((ShiftPlan) -> ShiftPlan) -> Unit, busy: Boolean, onBack: () -> Unit) {
    val t = texts(); val today = rememberToday()
    val plan = rememberLanded(raw)
    var page by rememberSaveable { mutableStateOf("") }
    var span by rememberSaveable { mutableStateOf(AccountSpan.OVERVIEW) }
    var exporting by rememberSaveable { mutableStateOf(false) }
    val shown = chosen.value?.let(YearMonth::parse) ?: ShiftPayroll.month(today, plan.pay.cut)
    fun show(value: YearMonth) { chosen.value = value.toString() }
    fun open(value: String) { if (value.isNotEmpty() && chosen.value == null) show(shown); page = value }
    fun pay(change: (ShiftPay) -> ShiftPay) = onPay { it.copy(pay = change(it.pay)) }
    val named = page.substringBefore(':'); val detail = page.substringAfter(':', "")
    when (named) {
        "setup", "ask" -> { fun keep(value: ShiftPlan) = onPay { it.copy(pay = value.pay.basedOn(it.pay), target = value.target, weekly = value.weekly, types = it.types.map { own -> value.types.firstOrNull { type -> type.id == own.id }?.let { type -> own.copy(pause = type.pause, pauseAt = type.pauseAt) } ?: own }) }
            return PaySetupPage(raw, shown, holidays.keys, busy, { page = detail }, { keep(it); page = "entry:$detail" }, named == "ask") { keep(it); page = detail } }
        "entry" -> return PayEntryPage(raw, shown, raw.pay.items.firstOrNull { it.id.toString() == detail }, bonusLeft(raw.pay) ?: PayKind.BONUS, holidays.keys, busy, { page = if (detail == "check") detail else "" }) { pay(it); page = if (detail == "check") detail else "" }
        "check" -> { val account = rememberShiftHours(plan, shown, holidays.keys); if (account.pending) return PayWaitPage(shiftPeriodTitle(raw, shown)) { page = "" } else if (account.slip == null) LaunchedEffect(Unit) { page = "" } else return PayCheckPage(holidays.keys, raw, account, busy, { page = "" }, onDay, { page = "setup:check" }) { value, done -> pay(value); if (done) page = "" } }
        "whatif" -> return PayWhatIfPage(plan, shown, holidays.keys, today) { page = "" }
    }
    BackHandler { if (span != AccountSpan.OVERVIEW) span = AccountSpan.OVERVIEW else onBack() }
    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack) { Icon(Icons.Back, t("Zurück")) }
            Column(Modifier.weight(1f)) {
                Text(t("Stunden & Lohn"), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(plan.name, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            MoreMenu(t("Stunden & Lohn"), "shift-account-menu") { run ->
                MenuEntry(t("Lohn einrichten"), Icons.Tune, "shift-setup-open") { run { open("setup") } }
                MenuEntry(t("Exportieren"), Icons.Share, "shift-export") { run { exporting = true } }
            }
        }
        val narrow = Modifier.align(Alignment.CenterHorizontally).widthIn(max = 720.dp).fillMaxWidth()
        SwitchRow(AccountSpan.entries, span, { t(it.label) }, narrow.padding(horizontal = 16.dp), { "shift-span-${it.name}" }) { span = it }
        Row(narrow.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            val step = if (span == AccountSpan.YEAR) 12L else 1L
            IconButton({ show(shown.minusMonths(step)) }, Modifier.testTag("shift-account-back"), enabled = shown.year > 1900) { Icon(Icons.Left, t("Vorheriger Zeitraum")) }
            Text(if (span != AccountSpan.YEAR) shiftPeriodTitle(plan, shown) else if (shown.year > today.year) t("%1\$s · Vorschau", shown.year.toString()) else shown.year.toString(), Modifier.weight(1f).testTag("shift-account-title"), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
            IconButton({ show(shown.plusMonths(step)) }, Modifier.testTag("shift-account-next"), enabled = shown.year < 2100) { Icon(Icons.Right, t("Nächster Zeitraum")) }
        }
        when (span) {
            AccountSpan.OVERVIEW -> AccountOverview(plan, shown, holidays.keys, narrow.weight(1f), ::open) { exporting = true }
            AccountSpan.HOURS -> AccountHours(plan, shown, holidays.keys, narrow.weight(1f), busy, { bank -> pay { it.banking(shown, bank) } }, onDay)
            AccountSpan.PAY -> AccountPay(plan, shown, holidays.keys, narrow.weight(1f), ::open)
            AccountSpan.YEAR -> YearAccount(plan, shown, holidays, narrow.weight(1f)) { show(it); span = AccountSpan.OVERVIEW }
        }
    }
    if (exporting) ShiftExportDialog(plan, holidays, shown, known) { exporting = false }
}

@Composable internal fun AccountCard(tag: String, accent: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    Surface(Modifier.fillMaxWidth().testTag(tag), shape = RoundedCornerShape(20.dp), color = if (accent) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
        contentColor = if (accent) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface, border = if (accent) null else cardBorder()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

@Composable internal fun AccountRow(label: String, value: String, note: String? = null, dot: Color? = null, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
        dot?.let { Box(Modifier.padding(end = 10.dp).size(10.dp).background(it, CircleShape)) }
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(label, style = LocalTextStyle.current.copy(hyphens = Hyphens.Auto))
            note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Text(value, fontWeight = FontWeight.SemiBold)
    }
}

@Composable private fun Quiet(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable internal fun PayCard(payout: ShiftPayout, entries: List<PayEntry> = emptyList()) {
    val t = texts(); val paid = payout.base != null
    @Composable fun value(number: Long) = if (paid) money(number, t) else t("%1\$s Std.", hours(number.toInt()))
    AccountCard("shift-pay-card") {
        payout.base?.let { base ->
            val steps = payout.parts.map { part -> t("%1\$s Std.", hours(part.minutes)) + " × " + money(part.rate.toLong(), t) }.joinToString(" + ")
            AccountRow(t(if (payout.monthly) "Monatsgehalt" else "Grundlohn"), value(base), if (payout.monthly) null else steps.ifEmpty { null })
        }
        payout.extras.filter { it.minutes > 0 || payout.extras.size <= 3 }.forEach { AccountRow("${t(it.kind.title)} ${ShiftExports.percent(it.rate, t.locale)}", value(it.value), t("%1\$s Std.", hours(it.minutes))) }
        payout.bonuses.forEach { AccountRow(t("Schichtzulage %1\$s", it.type.name), value(it.value), "${it.count} × ${money(it.type.bonus.toLong(), t)}") }
        payout.allowances.forEach { sum -> AccountRow(sum.allowance.name, value(sum.value), allowanceNote(sum)) }
        if (payout.average > 0) AccountRow(t("Durchschnitt für Urlaub und Krankheit"), value(payout.average))
        entries.forEach { AccountRow(it.item.label(t), value(it.value)) }
        if (payout.unrated) Text(t("Für die Zuschläge fehlt ein Stundensatz. Trage ihn oder die Soll-Stunden im Schichtplan ein."), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        if (!paid) { HorizontalDivider(); AccountRow(t("Zuschläge gesamt"), value(payout.total)) }
    }
}

@Composable private fun AccountList(tag: String, modifier: Modifier, content: LazyListScope.() -> Unit) =
    LazyColumn(modifier.testTag(tag), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun AccountOverview(plan: ShiftPlan, month: YearMonth, holidays: Set<LocalDate>, modifier: Modifier, onPage: (String) -> Unit, onExport: () -> Unit) {
    val t = texts(); val locale = t.locale; val today = rememberToday()
    val account = rememberShiftHours(plan, month, holidays); val payout = account.payout; val slip = account.slip
    val gap = remember(plan, month, holidays) { holidayGap(plan, month, holidays) }
    AccountList("shift-overview", modifier) {
        if (gap) item { HolidayNote() }
        item { AccountCard("shift-total", accent = true) {
            if (slip != null && slip.exact) NetHead(slip)
            else if (account.pending) {
                Text(t(if (plan.pay.netted) "Netto, voraussichtlich" else "Brutto gesamt"), style = MaterialTheme.typography.labelLarge)
                Text("…", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
            }
            else if (payout?.base != null) {
                Text(t("Brutto gesamt"), style = MaterialTheme.typography.labelLarge)
                Text(money(slip?.gross ?: payout.total, t), Modifier.testTag("shift-gross"), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
                Text(t(if (slip == null) "In diesem Zeitraum läuft der Schichtplan nicht." else "Netto: Trage unter „Lohn einrichten“ dein Land oder einen eigenen Satz ein."), style = MaterialTheme.typography.bodySmall)
            } else {
                val begin = LocalDate.parse(plan.from)
                Text(t(if (month > ShiftPayroll.month(today, plan.pay.cut) || begin > today) "Geplante Stunden" else "Stunden gesamt"), style = MaterialTheme.typography.labelLarge)
                Text(t("%1\$s Std.", hours(account.total)), Modifier.testTag("shift-gross"), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
                Text(listOfNotNull(t.plural("%1\$s Schichten", account.shifts), if (begin > today) t("Plan beginnt am %1\$s", begin.pretty(locale)) else null).joinToString(" · "), style = MaterialTheme.typography.bodySmall)
            }
        } }
        account.target?.let { target -> item { AccountCard("shift-target-card") {
            Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
                Text(t("%1\$s von %2\$s Std.", hours(account.total), hours(target)), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Text(t("%1\$s Std.", signed(account.total - target)), style = MaterialTheme.typography.titleMedium, color = if (account.total >= target) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            LinearProgressIndicator({ if (target == 0) 1f else (account.total.toFloat() / target).coerceIn(0f, 1f) }, Modifier.fillMaxWidth().height(8.dp), drawStopIndicator = {})
            AccountRow(t("Saldo seit Planbeginn"), account.balance?.let { t("%1\$s Std.", signed(it)) } ?: "…")
            if (account.paidOut || plan.pay.paid && !plan.pay.banks(month) && (account.period?.days?.sumOf { it.minutes.overtime } ?: 0) > 0) Quiet(t("Ausbezahlte Überstunden zählen nicht zum Saldo."))
        } } }
        item {
            val tiles = listOfNotNull(Tile("Eintragen", "Prämie, Abzug, Spesen", Icons.Add, "shift-entry-add") { onPage("entry") }.takeIf { slip != null || account.pending }, Tile("Lohnzettel prüfen", "mit der App vergleichen", Icons.Check, "shift-check-open") { onPage("check") }.takeIf { slip != null || account.pending },
                Tile("Zusatzschicht", "was bringt sie netto?", Icons.Clock, "shift-whatif-open") { onPage("whatif") }.takeIf { slip != null || account.pending }, Tile("Exportieren", "PDF oder Tabelle", Icons.Share, "shift-export-open", onExport))
            val columns = if (textRoom() < 320f) 1 else 2
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { tiles.chunked(columns).forEach { row ->
                Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) { row.forEach { ActionTile(it, Modifier.weight(1f).fillMaxHeight()) } }
            } }
        }
        val questions = payQuestions(plan)
        if (plan.pay.paid && questions.isNotEmpty()) item { AccountCard("shift-pay-questions") {
            Text(t("Noch offen"), style = MaterialTheme.typography.titleSmall)
            questions.forEach { question -> GoRow(t(question.title), t(question.note), "shift-question-${question.name}") { onPage("ask") } }
        } }
        if (!plan.pay.paid) item { AccountCard("shift-missing") {
            Text(t("Fehlt noch"), style = MaterialTheme.typography.titleSmall)
            if (plan.target == 0) GoRow(t("Soll-Stunden"), t("für Differenz und Saldo"), "shift-target-setup", Icons.Clock) { onPage("setup") }
            GoRow(t("Lohn oder Gehalt"), t("für Brutto und Netto, etwa 2 Minuten"), "shift-pay-setup", Icons.Tune) { onPage("setup") }
        } }
        item { Quiet(t(if (slip?.exact == true) "Vorausberechnung aus deinem Schichtplan, auf dem Gerät gerechnet. Verbindlich ist die Abrechnung deines Betriebs." else "Aus geplanten und eingetragenen Zeiten gerechnet, vor Steuern und Abgaben. Die Lohnabrechnung kann abweichen.")) }
    }
}

private class Tile(val title: String, val note: String, val icon: androidx.compose.ui.graphics.vector.ImageVector, val tag: String, val run: () -> Unit)
@Composable private fun ActionTile(tile: Tile, modifier: Modifier) {
    val t = texts()
    Surface(onClick = tile.run, modifier = modifier.testTag(tile.tag), shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainer, border = cardBorder()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Icon(tile.icon, null, Modifier.padding(bottom = 2.dp).size(20.dp), tint = MaterialTheme.colorScheme.primary)
            Text(t(tile.title), style = MaterialTheme.typography.titleSmall.copy(hyphens = Hyphens.Auto)); Quiet(t(tile.note))
        }
    }
}

@Composable private fun AccountHours(plan: ShiftPlan, month: YearMonth, holidays: Set<LocalDate>, modifier: Modifier, busy: Boolean, onBank: (Boolean) -> Unit, onDay: (LocalDate) -> Unit) {
    val t = texts(); val locale = t.locale
    val account = rememberShiftHours(plan, month, holidays)
    val days = account.period?.days.orEmpty(); val extra = days.sumOf { it.minutes.overtime }
    val changes = remember(account.period) { days.filter { it.day.timed || it.day.extra != null || it.day.record?.note?.isNotEmpty() == true || it.credited > 0 } }
    val weeks = remember(account.period) { days.groupBy { it.day.date.with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY)) }.map { (start, week) -> start.get(java.time.temporal.WeekFields.ISO.weekOfWeekBasedYear()) to week.sumOf { it.total } } }
    val gap = remember(plan, month, holidays) { holidayGap(plan, month, holidays) }
    AccountList("shift-hours", modifier) {
        if (gap) item { HolidayNote() }
        item { AccountCard("shift-kinds") {
            AccountRow(t("Stunden gesamt"), t("%1\$s Std.", hours(account.total)), account.target?.let { t("Soll %1\$s Std.", hours(it)) })
            if (extra > 0) AccountRow(t("Normalstunden"), t("%1\$s Std.", hours(account.total - extra)))
            if (account.credited > 0) AccountRow(t("davon angerechnet (Urlaub, Krank)"), t("%1\$s Std.", hours(account.credited)))
            AccountRow(t("Nacht"), t("%1\$s Std.", hours(account.night)), Formats.timeText(t.context, locale, plan.pay.nightFrom) + "–" + Formats.timeText(t.context, locale, plan.pay.nightTo))
            AccountRow(t("Sonntag"), t("%1\$s Std.", hours(account.sunday)))
            AccountRow(t("Feiertag"), t("%1\$s Std.", hours(account.holiday)), if (account.holidayShifts > 0) t.plural("%1\$s Schichten", account.holidayShifts) else null)
        } }
        if (extra > 0) item { AccountCard("shift-bank") {
            val bank = plan.pay.banks(month)
            AccountRow(t("Überstunden"), t("%1\$s Std.", hours(extra)), if (account.slip == null && !account.pending) null else t(if (bank) "bleiben auf dem Stundenkonto" else "werden ausgezahlt"))
            if (account.slip != null || account.pending) SwitchRow(listOf(false, true), bank, { t(if (it) "Zeitausgleich" else "Auszahlen") }, Modifier.fillMaxWidth(), { "shift-bank-$it" }) { if (it != bank && !busy) onBank(it) }
        } }
        if (weeks.any { it.second > 0 }) item { AccountCard("shift-weeks") {
            Text(t("Woche für Woche"), style = MaterialTheme.typography.titleSmall)
            val most = weeks.maxOf { it.second }.coerceAtLeast(1)
            LimitText(1.5f) { weeks.forEach { (number, total) ->
                Row(Modifier.fillMaxWidth().testTag("shift-week-$number").semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(t("KW %1\$s", number), Modifier.widthIn(min = 48.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    Box(Modifier.weight(1f).height(8.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(4.dp))) { if (total > 0) Box(Modifier.fillMaxWidth(total.toFloat() / most).fillMaxHeight().background(MaterialTheme.colorScheme.primary, RoundedCornerShape(4.dp))) }
                    Text(hours(total), Modifier.widthIn(min = 44.dp), textAlign = TextAlign.End, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
            } }
        } }
        if (changes.isNotEmpty()) item { AccountCard("shift-changes") {
            Text(t("Geänderte Tage"), style = MaterialTheme.typography.titleSmall)
            changes.forEach { row ->
                val day = row.day
                val difference = if (day.timed && day.type != null && day.type.minutes > 0) day.paid - day.type.paid else null
                PayLine(day.date.format(Formats.shortDay(locale)) + " · " + day.type?.name.orEmpty(), difference?.let { t("%1\$s Std.", signed(it)) } ?: t("%1\$s Std.", hours(row.total)),
                    listOfNotNull(if (day.length > 0) Formats.timeText(t.context, locale, day.start!!) + "–" + Formats.timeText(t.context, locale, day.end!!) else null, day.extra?.let { t(it) }, day.record?.note?.ifEmpty { null }).joinToString(" · ").ifEmpty { null }) { onDay(day.date) }
            }
        } }
        if (account.counts.isNotEmpty()) item { AccountCard("shift-counts") {
            Text(t("Tage im Monat"), style = MaterialTheme.typography.titleSmall)
            ShiftLegend(plan, days.map { it.day })
        } }
    }
}

@Composable private fun AccountPay(plan: ShiftPlan, month: YearMonth, holidays: Set<LocalDate>, modifier: Modifier, onPage: (String) -> Unit) {
    val t = texts()
    val account = rememberShiftHours(plan, month, holidays); val payout = account.payout; val slip = account.slip
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    val outside = plan.pay.paid && slip == null && !account.pending
    val gap = remember(plan, month, holidays) { holidayGap(plan, month, holidays) }
    AccountList("shift-pay", modifier) {
        if (gap) item { HolidayNote() }
        if (account.pending) item { AccountCard("shift-pay-wait") { Text(t("Wird berechnet …")) } }
        else if (payout != null && !outside) item { if (slip != null && (slip.exact || slip.entries.isNotEmpty())) SlipCard(payout, slip, { open = it }) { onPage("entry:" + it.id) } else PayCard(payout) }
        if (!plan.pay.paid) item { AccountCard("shift-pay-empty") {
            Text(t("Trage Lohn oder Gehalt ein, um dein Brutto zu sehen."))
            Button({ onPage("setup") }, Modifier.testTag("shift-pay-start")) { Text(t("Lohn eintragen")) }
        } }
        else if (outside) item { Quiet(t("In diesem Zeitraum läuft der Schichtplan nicht.")) }
        item { Quiet(t(if (slip?.exact == true) "Vorausberechnung aus deinem Schichtplan, auf dem Gerät gerechnet. Verbindlich ist die Abrechnung deines Betriebs." else "Aus geplanten und eingetragenen Zeiten gerechnet, vor Steuern und Abgaben. Die Lohnabrechnung kann abweichen.")) }
    }
    open?.let { key -> if (payout != null && slip != null) PayDetails(key, payout, slip, { onPage("setup") }) { open = null } }
}

@Composable private fun YearAccount(plan: ShiftPlan, shown: YearMonth, holidays: Map<LocalDate, String>, modifier: Modifier, onMonth: (YearMonth) -> Unit) {
    val t = texts(); val locale = t.locale; val year = shown.year
    val months by produceState<Pair<Int, List<ShiftHours>>?>(null, plan, year, holidays) { value = year to background { ShiftWork.year(plan, year, holidays.keys) } }
    val all = months?.takeIf { it.first == year }?.second
    if (all == null) { Box(modifier, contentAlignment = Alignment.Center) { CircularProgressIndicator() }; return }
    val paid = all.any { it.payout?.base != null }
    val slips = all.mapNotNull { it.slip }; val exact = slips.isNotEmpty() && slips.all { it.exact }
    fun value(hours: ShiftHours) = if (exact) hours.slip?.net ?: 0 else if (paid) hours.slip?.gross ?: 0 else hours.total.toLong()
    LazyColumn(modifier.testTag("shift-year"), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (all.isEmpty()) { item { Quiet(t("In diesem Jahr läuft der Schichtplan nicht.")) }; return@LazyColumn }
        if (all.any { holidayGap(plan, it.month, holidays.keys) }) item { HolidayNote() }
        item { AccountCard("shift-year-total", accent = true) {
            Text(t(if (exact) "Netto im Jahr" else if (paid) "Brutto im Jahr" else "Stunden gesamt"), style = MaterialTheme.typography.labelLarge)
            Text(if (paid) signedMoney(all.sumOf { value(it) }, t) else t("%1\$s Std.", hours(all.sumOf { it.total })), Modifier.testTag("shift-year-gross"), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
            Text(listOfNotNull(t("%1\$s Std.", hours(all.sumOf { it.total })), t.plural("%1\$s Schichten", all.sumOf { it.shifts }), if (exact) t("von %1\$s brutto", money(slips.sumOf { it.gross }, t)) else null, if (exact) t("im Schnitt %1\$s im Monat", signedMoney(slips.sumOf { it.net } / slips.size, t)) else null).joinToString(" · "), style = MaterialTheme.typography.bodySmall)
        } }
        item { AccountCard("shift-year-chart") {
            val most = all.maxOf { value(it) }.coerceAtLeast(1)
            LimitText(1.2f) { Row(Modifier.fillMaxWidth().height(132.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.Bottom) {
                (1..12).forEach { number ->
                    val entry = all.firstOrNull { it.month.monthValue == number }
                    val name = YearMonth.of(year, number).month
                    val label = name.getDisplayName(TextStyle.FULL_STANDALONE, locale) + ": " + (entry?.let { if (paid) money(value(it), t) else t("%1\$s Std.", hours(it.total)) } ?: "–")
                    Column(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(6.dp)).then(if (entry == null) Modifier else Modifier.clickable(role = Role.Button) { onMonth(entry.month) }).testTag("shift-bar-$number").semantics(mergeDescendants = true) { contentDescription = label },
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                        val height: Dp = if (entry == null) 2.dp else (104f * value(entry) / most).coerceAtLeast(2f).dp
                        val special = if (exact) entry?.slip?.specialNet?.coerceIn(0, value(entry).coerceAtLeast(0)) ?: 0 else 0
                        if (special > 0) Box(Modifier.fillMaxWidth().height((104f * special / most).dp).background(PaySpecialColor, RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)))
                        Box(Modifier.fillMaxWidth().height((height.value - 104f * special / most).coerceAtLeast(2f).dp).background(if (entry == null) MaterialTheme.colorScheme.outlineVariant else if (entry.month == shown) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primary.copy(alpha = .45f), RoundedCornerShape(topStart = if (special > 0) 0.dp else 4.dp, topEnd = if (special > 0) 0.dp else 4.dp)))
                        Text(name.getDisplayName(TextStyle.NARROW_STANDALONE, locale), Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            } }
            if (slips.any { it.special > 0 } && exact) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { Legend(t("Lohn"), MaterialTheme.colorScheme.primary); Legend(t("Urlaubs- und Weihnachtsgeld, Prämien"), PaySpecialColor) }
        } }
        if (exact) item { AccountCard("shift-year-parts") {
            AccountRow(t("Lohn und Zuschläge"), signedMoney(slips.sumOf { it.net - it.specialNet }, t), t.plural("%1\$s Monate netto", slips.size))
            PayKind.entries.filter { it.special }.forEach { kind -> slips.filter { slip -> slip.entries.any { it.item.kind == kind } }.takeIf { it.isNotEmpty() }?.let { months -> AccountRow(t(kind.title), money(months.sumOf { it.netOf(kind) }, t), t("netto") + " · " + months.joinToString(", ") { it.month.atDay(1).format(Formats.pattern(locale, "LLLL")) }) } }
            AccountRow(t("Sozialversicherung"), less(slips.sumOf { it.social }, t)); AccountRow(t(if (plan.pay.tax.land == PayLand.NONE) "Abzüge" else "Steuer"), less(slips.sumOf { it.tax }, t))
            slips.sumOf { it.result.free }.takeIf { it > 0 }?.let { AccountRow(t("Steuerfreie Zuschläge"), money(it, t), t("im Jahr")) }
        } }
        item { AccountCard("shift-year-months") {
            all.asReversed().forEach { entry ->
                AccountRow(if (plan.pay.cut == 1) entry.month.atDay(1).format(Formats.pattern(locale, "MMMM")) else shiftPeriodTitle(plan, entry.month), if (paid) signedMoney(value(entry), t) else t("%1\$s Std.", hours(entry.total)),
                    listOfNotNull(if (exact) t("%1\$s brutto", money(entry.slip?.gross ?: 0, t)) else null, if (paid) t("%1\$s Std.", hours(entry.total)) else null, entry.target?.let { t("Differenz %1\$s", signed(entry.total - it)) }).joinToString(" · ").ifEmpty { null },
                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button) { onMonth(entry.month) }.heightIn(min = 48.dp).testTag("shift-year-${entry.month}"))
            }
        } }
        item { AccountCard("shift-year-days") {
            Text(t("Tage im Jahr"), style = MaterialTheme.typography.titleSmall)
            plan.types.map { type -> type to all.sumOf { it.counts[type] ?: 0 } }.filter { it.second > 0 }.forEach { (type, count) -> AccountRow(type.name, count.toString(), dot = Color(type.color)) }
        } }
    }
}

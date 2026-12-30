package de.luma.calendar.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle

private enum class AccountSpan(val label: String) { MONTH("Monat"), YEAR("Jahr") }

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
    var span by rememberSaveable { mutableStateOf(AccountSpan.MONTH) }
    var exporting by rememberSaveable { mutableStateOf(false) }
    val shown = chosen.value?.let(YearMonth::parse) ?: ShiftPayroll.month(today, plan.pay.cut)
    fun show(value: YearMonth) { chosen.value = value.toString() }
    fun open(value: String) { if (value.isNotEmpty() && chosen.value == null) show(shown); page = value }
    fun pay(change: (ShiftPay) -> ShiftPay) = onPay { it.copy(pay = change(it.pay)) }
    val named = page.substringBefore(':'); val detail = page.substringAfter(':', "")
    when (named) {
        "setup" -> { fun keep(value: ShiftPlan) = onPay { it.copy(pay = value.pay.basedOn(it.pay), target = value.target, weekly = value.weekly) }
            return PaySetupPage(raw, shown, holidays.keys, busy, { page = detail }, { keep(it); page = "entry:$detail" }) { keep(it); page = detail } }
        "entry" -> return PayEntryPage(raw, shown, raw.pay.items.firstOrNull { it.id.toString() == detail }, bonusLeft(raw.pay) ?: PayKind.BONUS, holidays.keys, busy, { page = if (detail == "check") detail else "" }) { pay(it); page = if (detail == "check") detail else "" }
        "check" -> { val account = rememberShiftHours(plan, shown, holidays.keys); if (account.pending) return PayWaitPage(shiftPeriodTitle(raw, shown)) { page = "" } else if (account.slip == null) LaunchedEffect(Unit) { page = "" } else return PayCheckPage(raw, account, busy, { page = "" }, onDay, { page = "setup:check" }) { value, done -> pay(value); if (done) page = "" } }
        "whatif" -> return PayWhatIfPage(plan, shown, holidays.keys, today) { page = "" }
    }
    BackHandler { if (span == AccountSpan.YEAR) span = AccountSpan.MONTH else onBack() }
    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack) { Icon(Icons.Back, t("Zurück")) }
            Column(Modifier.weight(1f)) {
                Text(t("Stunden & Lohn"), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(plan.name, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton({ open("setup") }, Modifier.testTag("shift-setup-open")) { Icon(Icons.Tune, t("Lohn einrichten")) }
            IconButton({ exporting = true }, Modifier.testTag("shift-export")) { Icon(Icons.Share, t("Exportieren")) }
        }
        val narrow = Modifier.align(Alignment.CenterHorizontally).widthIn(max = 720.dp).fillMaxWidth()
        SwitchRow(AccountSpan.entries, span, { t(it.label) }, narrow.padding(horizontal = 16.dp), { "shift-span-${it.name}" }) { span = it }
        Row(narrow.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            val step = if (span == AccountSpan.MONTH) 1L else 12L
            IconButton({ show(shown.minusMonths(step)) }, Modifier.testTag("shift-account-back"), enabled = shown.year > 1900) { Icon(Icons.Left, t("Vorheriger Zeitraum")) }
            Text(if (span == AccountSpan.MONTH) shiftPeriodTitle(plan, shown) else if (shown.year > today.year) t("%1\$s · Vorschau", shown.year.toString()) else shown.year.toString(), Modifier.weight(1f).testTag("shift-account-title"), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
            IconButton({ show(shown.plusMonths(step)) }, Modifier.testTag("shift-account-next"), enabled = shown.year < 2100) { Icon(Icons.Right, t("Nächster Zeitraum")) }
        }
        if (span == AccountSpan.MONTH) MonthAccount(plan, shown, holidays, narrow.weight(1f), busy, ::open, { month, bank -> pay { it.banking(month, bank) } }, onDay)
        else YearAccount(plan, shown, holidays, narrow.weight(1f)) { show(it); span = AccountSpan.MONTH }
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

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun MonthAccount(plan: ShiftPlan, month: YearMonth, holidays: Map<LocalDate, String>, modifier: Modifier, busy: Boolean, onPage: (String) -> Unit, onBank: (YearMonth, Boolean) -> Unit, onDay: (LocalDate) -> Unit) {
    val t = texts(); val locale = t.locale
    val account = rememberShiftHours(plan, month, holidays.keys)
    val payout = account.payout; val slip = account.slip; val ready = slip != null && (slip.exact || slip.entries.isNotEmpty())
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    val changes = remember(account.period) { account.period?.days?.filter { it.day.timed || it.day.extra != null || it.day.record?.note?.isNotEmpty() == true || it.credited > 0 }.orEmpty() }
    LazyColumn(modifier.testTag("shift-hours"), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                Text(t("Stunden gesamt"), style = MaterialTheme.typography.labelLarge)
                Text(t("%1\$s Std.", hours(account.total)), Modifier.testTag("shift-gross"), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
                Text(t("Trage Lohn oder Gehalt ein, um dein Brutto zu sehen."), style = MaterialTheme.typography.bodySmall)
                Button({ onPage("setup") }, Modifier.testTag("shift-pay-setup")) { Text(t("Lohn eintragen")) }
            }
            val questions = payQuestions(plan).size
            if (questions > 0) OutlinedButton({ onPage("setup") }, Modifier.testTag("shift-pay-questions"), colors = ButtonDefaults.outlinedButtonColors(contentColor = LocalContentColor.current), border = BorderStroke(1.dp, LocalContentColor.current.copy(alpha = .5f))) { Icon(Icons.Info, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(t.plural("Noch %1\$s Angaben offen", questions)) }
        } }
        item { AccountCard("shift-target-card") {
            val target = account.target
            if (target == null) { AccountRow(t("Stunden gesamt"), t("%1\$s Std.", hours(account.total))); Quiet(t("Soll-Stunden im Schichtplan eintragen, um Differenz und Saldo zu sehen.")) }
            else {
                Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
                    Text(t("%1\$s von %2\$s Std.", hours(account.total), hours(target)), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    Text(t("%1\$s Std.", signed(account.total - target)), style = MaterialTheme.typography.titleMedium, color = if (account.total >= target) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                LinearProgressIndicator({ if (target == 0) 1f else (account.total.toFloat() / target).coerceIn(0f, 1f) }, Modifier.fillMaxWidth().height(8.dp), drawStopIndicator = {})
                AccountRow(t("Saldo seit Planbeginn"), account.balance?.let { t("%1\$s Std.", signed(it)) } ?: "…")
                if (plan.pay.paid && !plan.pay.banks(month) && (account.period?.days?.sumOf { it.minutes.overtime } ?: 0) > 0) Quiet(t("Ausbezahlte Überstunden zählen nicht zum Saldo."))
            }
            if (account.credited > 0) AccountRow(t("davon angerechnet (Urlaub, Krank)"), t("%1\$s Std.", hours(account.credited)))
        } }
        if (payout != null && !account.pending) item { if (ready) SlipCard(payout, slip!!, { open = it }) { onPage("entry:" + it.id) } else PayCard(payout) }
        if (slip != null || account.pending) {
            item { FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val wide = Modifier.weight(1f).widthIn(min = 160.dp * LocalDensity.current.fontScale)
                FilledTonalButton({ onPage("entry") }, wide.testTag("shift-entry-add")) { Icon(Icons.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(t("Eintragen")) }
                OutlinedButton({ onPage("check") }, wide.testTag("shift-check-open")) { Text(t("Lohnzettel prüfen")) }
                OutlinedButton({ onPage("whatif") }, wide.testTag("shift-whatif-open")) { Text(t("Was wäre, wenn …")) }
            } }
            val extra = account.period?.days?.sumOf { it.minutes.overtime } ?: 0
            if (extra > 0) item { AccountCard("shift-bank") {
                val bank = plan.pay.banks(month)
                AccountRow(t("Überstunden in diesem Monat"), t("%1\$s Std.", hours(extra)), t(if (bank) "bleiben auf dem Stundenkonto" else "werden ausgezahlt"))
                SwitchRow(listOf(false, true), bank, { t(if (it) "Zeitausgleich" else "Auszahlen") }, Modifier.fillMaxWidth(), { "shift-bank-$it" }) { if (it != bank && !busy) onBank(month, it) }
            } }
        }
        item { AccountCard("shift-kinds") {
            Text(t("Besondere Stunden"), style = MaterialTheme.typography.titleSmall)
            AccountRow(t("Nachtstunden (%1\$s–%2\$s)", Formats.timeText(t.context, locale, plan.pay.nightFrom), Formats.timeText(t.context, locale, plan.pay.nightTo)), t("%1\$s Std.", hours(account.night)))
            AccountRow(t("Sonntagsstunden"), t("%1\$s Std.", hours(account.sunday)))
            AccountRow(t("Feiertagsstunden"), t("%1\$s Std.", hours(account.holiday)))
            AccountRow(t("Schichten an Feiertagen"), account.holidayShifts.toString())
        } }
        if (changes.isNotEmpty()) item { AccountCard("shift-changes") {
            Text(t("Abweichungen"), style = MaterialTheme.typography.titleSmall)
            changes.forEach { row ->
                val day = row.day
                val difference = if (day.timed && day.type != null && day.type.minutes > 0) day.paid - day.type.paid else null
                AccountRow(day.date.format(Formats.shortDay(locale)) + " · " + day.type?.name.orEmpty(), difference?.let { t("%1\$s Std.", signed(it)) } ?: t("%1\$s Std.", hours(row.total)),
                    listOfNotNull(if (day.length > 0) Formats.timeText(t.context, locale, day.start!!) + "–" + Formats.timeText(t.context, locale, day.end!!) else null, day.extra?.let { t(it) }, day.record?.note?.ifEmpty { null }).joinToString(" · ").ifEmpty { null },
                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button) { onDay(day.date) }.heightIn(min = 48.dp))
            }
        } }
        if (account.counts.isNotEmpty()) item { AccountCard("shift-counts") {
            Text(t("Tage im Monat"), style = MaterialTheme.typography.titleSmall)
            plan.types.mapNotNull { type -> account.counts[type]?.let { type to it } }.forEach { (type, count) -> AccountRow(type.name, count.toString(), dot = Color(type.color)) }
        } }
        item { Quiet(t(if (slip?.exact == true) "Vorausberechnung aus deinem Schichtplan, auf dem Gerät gerechnet. Verbindlich ist die Abrechnung deines Betriebs." else "Aus geplanten und eingetragenen Zeiten gerechnet, vor Steuern und Abgaben. Die Lohnabrechnung kann abweichen.")) }
    }
    open?.let { key -> if (payout != null && slip != null) PayDetails(key, payout, slip, { onPage("setup") }) { open = null } }
}

@Composable private fun YearAccount(plan: ShiftPlan, shown: YearMonth, holidays: Map<LocalDate, String>, modifier: Modifier, onMonth: (YearMonth) -> Unit) {
    val t = texts(); val locale = t.locale; val year = shown.year
    val months by produceState<Pair<Int, List<ShiftHours>>?>(null, plan, year, holidays) { value = year to withContext(Dispatchers.Default) { ShiftWork.year(plan, year, holidays.keys) } }
    val all = months?.takeIf { it.first == year }?.second
    if (all == null) { Box(modifier, contentAlignment = Alignment.Center) { CircularProgressIndicator() }; return }
    val paid = all.any { it.payout?.base != null }
    val slips = all.mapNotNull { it.slip }; val exact = slips.isNotEmpty() && slips.all { it.exact }
    fun value(hours: ShiftHours) = if (exact) hours.slip?.net ?: 0 else if (paid) hours.slip?.gross ?: 0 else hours.total.toLong()
    LazyColumn(modifier.testTag("shift-year"), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (all.isEmpty()) { item { Quiet(t("In diesem Jahr läuft der Schichtplan nicht.")) }; return@LazyColumn }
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

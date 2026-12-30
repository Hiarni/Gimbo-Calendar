package de.luma.calendar.ui

import androidx.activity.compose.BackHandler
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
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

@Composable internal fun ShiftAccountPage(plan: ShiftPlan, chosen: MutableState<String?>, holidays: Map<LocalDate, String>, known: suspend () -> Map<LocalDate, String>, onEdit: () -> Unit, onDay: (LocalDate) -> Unit, onBack: () -> Unit) {
    val t = texts(); val today = rememberToday()
    var span by rememberSaveable { mutableStateOf(AccountSpan.MONTH) }
    var exporting by rememberSaveable { mutableStateOf(false) }
    val shown = chosen.value?.let(YearMonth::parse) ?: ShiftPayroll.month(today, plan.pay.cut)
    fun show(value: YearMonth) { chosen.value = value.toString() }
    BackHandler { if (span == AccountSpan.YEAR) span = AccountSpan.MONTH else onBack() }
    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack) { Icon(Icons.Back, t("Zurück")) }
            Column(Modifier.weight(1f)) {
                Text(t("Stunden & Lohn"), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(plan.name, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton({ exporting = true }, Modifier.testTag("shift-export")) { Icon(Icons.Share, t("Exportieren")) }
        }
        val narrow = Modifier.align(Alignment.CenterHorizontally).widthIn(max = 720.dp).fillMaxWidth()
        SwitchRow(AccountSpan.entries, span, { t(it.label) }, narrow.padding(horizontal = 16.dp), { "shift-span-${it.name}" }) { span = it }
        Row(narrow.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            val step = if (span == AccountSpan.MONTH) 1L else 12L
            IconButton({ show(shown.minusMonths(step)) }, Modifier.testTag("shift-account-back"), enabled = shown.year > 1900) { Icon(Icons.Left, t("Vorheriger Zeitraum")) }
            Text(if (span == AccountSpan.MONTH) shiftPeriodTitle(plan, shown) else shown.year.toString(), Modifier.weight(1f).testTag("shift-account-title"), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
            IconButton({ show(shown.plusMonths(step)) }, Modifier.testTag("shift-account-next"), enabled = shown.year < 2100) { Icon(Icons.Right, t("Nächster Zeitraum")) }
        }
        if (span == AccountSpan.MONTH) MonthAccount(plan, shown, holidays, narrow.weight(1f), onEdit, onDay)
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

@Composable private fun AccountRow(label: String, value: String, note: String? = null, dot: Color? = null, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
        dot?.let { Box(Modifier.padding(end = 10.dp).size(10.dp).background(it, CircleShape)) }
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(label)
            note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Text(value, fontWeight = FontWeight.SemiBold)
    }
}

@Composable private fun Quiet(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable internal fun PayCard(payout: ShiftPayout) {
    val t = texts(); val paid = payout.base != null
    @Composable fun value(number: Long) = if (paid) money(number, t) else t("%1\$s Std.", hours(number.toInt()))
    AccountCard("shift-pay-card") {
        payout.base?.let { base ->
            val steps = payout.parts.map { part -> t("%1\$s Std.", hours(part.minutes)) + " × " + money(part.rate.toLong(), t) }.joinToString(" + ")
            AccountRow(t(if (payout.monthly) "Monatsgehalt" else "Grundlohn"), value(base), if (payout.monthly) null else steps.ifEmpty { null })
        }
        payout.extras.filter { it.minutes > 0 || payout.extras.size <= 3 }.forEach { AccountRow("${t(it.kind.title)} ${ShiftExports.percent(it.rate, t.locale)}", value(it.value), t("%1\$s Std.", hours(it.minutes))) }
        payout.bonuses.forEach { AccountRow(t("Schichtzulage %1\$s", it.type.name), value(it.value), "${it.count} × ${money(it.type.bonus.toLong(), t)}") }
        payout.allowances.forEach { sum ->
            AccountRow(sum.allowance.name, value(sum.value), when (sum.allowance.unit) {
                AllowanceUnit.MONTH -> t("%1\$s pro Monat", money(sum.allowance.amount.toLong(), t))
                AllowanceUnit.SHIFT -> "${sum.count} × ${money(sum.allowance.amount.toLong(), t)}"
                AllowanceUnit.HOUR -> t("%1\$s Std.", hours(sum.count)) + " × " + money(sum.allowance.amount.toLong(), t)
                AllowanceUnit.PERCENT -> t("%1\$s Std.", hours(sum.count)) + " · " + ShiftExports.percent(sum.allowance.amount, t.locale)
            })
        }
        if (payout.unrated) Text(t("Für die Zuschläge fehlt ein Stundensatz. Trage ihn oder die Soll-Stunden im Schichtplan ein."), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        if (!paid) { HorizontalDivider(); AccountRow(t("Zuschläge gesamt"), value(payout.total)) }
    }
}

@Composable private fun MonthAccount(plan: ShiftPlan, month: YearMonth, holidays: Map<LocalDate, String>, modifier: Modifier, onEdit: () -> Unit, onDay: (LocalDate) -> Unit) {
    val t = texts(); val locale = t.locale
    val account = rememberShiftHours(plan, month, holidays.keys)
    val payout = account.payout
    val changes = remember(account.period) { account.period?.days?.filter { it.day.timed || it.day.extra != null || it.day.record?.note?.isNotEmpty() == true || it.credited > 0 }.orEmpty() }
    LazyColumn(modifier.testTag("shift-hours"), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { AccountCard("shift-total", accent = true) {
            if (payout?.base != null) {
                Text(t("Brutto gesamt"), style = MaterialTheme.typography.labelLarge)
                Text(money(payout.total, t), Modifier.testTag("shift-gross"), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
                payout.net?.let { Text(t("Netto etwa %1\$s, geschätzt mit deinen %2\$s Abzug", money(it, t), ShiftExports.percent(payout.deduct, locale)), Modifier.testTag("shift-net"), style = MaterialTheme.typography.bodySmall) }
            } else {
                Text(t("Stunden gesamt"), style = MaterialTheme.typography.labelLarge)
                Text(t("%1\$s Std.", hours(account.total)), Modifier.testTag("shift-gross"), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
                Text(t("Trage Lohn oder Gehalt ein, um dein Brutto zu sehen."), style = MaterialTheme.typography.bodySmall)
                FilledTonalButton(onEdit, Modifier.testTag("shift-pay-setup")) { Text(t("Lohn eintragen")) }
            }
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
            }
            if (account.credited > 0) AccountRow(t("davon angerechnet (Urlaub, Krank)"), t("%1\$s Std.", hours(account.credited)))
        } }
        if (payout != null) item { PayCard(payout) }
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
        item { Quiet(t("Aus geplanten und eingetragenen Zeiten gerechnet, vor Steuern und Abgaben. Die Lohnabrechnung kann abweichen.")) }
    }
}

@Composable private fun YearAccount(plan: ShiftPlan, shown: YearMonth, holidays: Map<LocalDate, String>, modifier: Modifier, onMonth: (YearMonth) -> Unit) {
    val t = texts(); val locale = t.locale; val year = shown.year
    val months by produceState<Pair<Int, List<ShiftHours>>?>(null, plan, year, holidays) { value = year to withContext(Dispatchers.Default) { ShiftWork.year(plan, year, holidays.keys) } }
    val all = months?.takeIf { it.first == year }?.second
    if (all == null) { Box(modifier, contentAlignment = Alignment.Center) { CircularProgressIndicator() }; return }
    val paid = all.any { it.payout?.base != null }
    fun value(hours: ShiftHours) = if (paid) hours.payout?.total ?: 0 else hours.total.toLong()
    LazyColumn(modifier.testTag("shift-year"), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (all.isEmpty()) { item { Quiet(t("In diesem Jahr läuft der Schichtplan nicht.")) }; return@LazyColumn }
        item { AccountCard("shift-year-total", accent = true) {
            Text(t(if (paid) "Brutto im Jahr" else "Stunden gesamt"), style = MaterialTheme.typography.labelLarge)
            Text(if (paid) money(all.sumOf { value(it) }, t) else t("%1\$s Std.", hours(all.sumOf { it.total })), Modifier.testTag("shift-year-gross"), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
            Text(listOfNotNull(t("%1\$s Std.", hours(all.sumOf { it.total })), t.plural("%1\$s Schichten", all.sumOf { it.shifts }), all.mapNotNull { it.payout?.net }.takeIf { it.isNotEmpty() }?.let { t("Netto etwa %1\$s", money(it.sum(), t)) }).joinToString(" · "), style = MaterialTheme.typography.bodySmall)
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
                        Box(Modifier.fillMaxWidth().height(height).background(if (entry == null) MaterialTheme.colorScheme.outlineVariant else if (entry.month == shown) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primary.copy(alpha = .45f), RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)))
                        Text(name.getDisplayName(TextStyle.NARROW_STANDALONE, locale), Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            } }
        } }
        item { AccountCard("shift-year-months") {
            all.asReversed().forEach { entry ->
                AccountRow(if (plan.pay.cut == 1) entry.month.atDay(1).format(Formats.pattern(locale, "MMMM")) else shiftPeriodTitle(plan, entry.month), if (paid) money(value(entry), t) else t("%1\$s Std.", hours(entry.total)),
                    listOfNotNull(if (paid) t("%1\$s Std.", hours(entry.total)) else null, entry.target?.let { t("Differenz %1\$s", signed(entry.total - it)) }).joinToString(" · ").ifEmpty { null },
                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button) { onMonth(entry.month) }.heightIn(min = 48.dp).testTag("shift-year-${entry.month}"))
            }
        } }
        item { AccountCard("shift-year-days") {
            Text(t("Tage im Jahr"), style = MaterialTheme.typography.titleSmall)
            plan.types.map { type -> type to all.sumOf { it.counts[type] ?: 0 } }.filter { it.second > 0 }.forEach { (type, count) -> AccountRow(type.name, count.toString(), dot = Color(type.color)) }
        } }
    }
}

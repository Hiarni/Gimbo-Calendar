package de.luma.calendar.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import de.luma.calendar.i18n.texts
import de.luma.calendar.model.*
import java.time.LocalDate

private enum class GuideStep(val title: String, val hint: String) {
    WAGE("Wie wirst du bezahlt?", "Auf der Abrechnung steht der Betrag oft als „Grundlohn“, „Stundensatz“ oder „Tabellenentgelt“. Nimm den Wert ohne Zuschläge und vor Abzügen."),
    TARGET("Wie viele Stunden sind vereinbart?", "Steht im Arbeitsvertrag, etwa 38,5 Stunden pro Woche. Daraus entstehen Differenz und Saldo, bei einem Gehalt auch der Stundensatz für Zuschläge."),
    BREAK("Wird deine Pause bezahlt?", "Eine unbezahlte Pause zählt nicht zur Arbeitszeit. Hier gilt sie für alle Schichten; einzelne kannst du später bei der Schicht ändern."),
    EXTRAS("Welche Zuschläge bekommst du?", "Zuschläge sind Prozente auf den Stundenlohn. Sie stehen im Tarif- oder Kollektivvertrag, im Arbeitsvertrag oder auf der Abrechnung. Was du nicht bekommst, bleibt leer."),
    ALLOWANCES("Bekommst du Zulagen?", "Zulagen sind feste Beträge, etwa für Schichtarbeit, Wechselschicht oder schwere Arbeit. Sie stehen auf der Abrechnung als eigene Zeile."),
    BILLING("Wie wird abgerechnet?", "Meist läuft die Abrechnung vom 1. bis zum Monatsende. Manche Betriebe rechnen etwa vom 16. bis zum 15."),
    CHECK("Passt das Ergebnis?", "Vergleiche den Monat mit deiner Abrechnung. Weicht etwas ab, geh zurück und passe den Wert an.")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun ShiftPayGuide(start: ShiftPlan, holidays: Set<LocalDate>, held: Map<PayMode, ShiftPay>, onCancel: () -> Unit, onDone: (ShiftPlan, Map<PayMode, ShiftPay>) -> Unit) {
    val t = texts()
    var plan by rememberSaveable(stateSaver = androidx.compose.runtime.saveable.Saver({ it.copy(overrides = emptyMap(), records = emptyMap()) }, { it.copy(overrides = start.overrides, records = start.records) })) { mutableStateOf(start) }
    var index by rememberSaveable { mutableIntStateOf(0) }
    var discard by rememberSaveable { mutableStateOf(false) }
    var mode by rememberSaveable { mutableStateOf(payMode(start.pay)) }
    var filled by rememberSaveable { mutableIntStateOf(0) }
    var samples by rememberSaveable { mutableStateOf(emptyList<Int>()) }
    val kept = rememberKeptPay(held)
    fun sample(rates: List<Int>) { plan.pay.sampled(rates, samples).let { (pay, used) -> plan = plan.copy(pay = pay); samples = used }; filled++ }
    val step = GuideStep.entries[index]
    fun leave() { if (plan != start) discard = true else onCancel() }
    BackHandler { if (index > 0) index-- else leave() }
    Column(Modifier.fillMaxSize().imePadding()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(::leave) { Icon(Icons.Close, t("Abbrechen")) }
            Text(t("Hilfe beim Ausfüllen"), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Text(t("%1\$s von %2\$s", index + 1, GuideStep.entries.size), Modifier.padding(end = 16.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LinearProgressIndicator({ (index + 1f) / GuideStep.entries.size }, Modifier.fillMaxWidth().padding(horizontal = 16.dp), drawStopIndicator = {})
        key(step) {
            Column(Modifier.align(Alignment.CenterHorizontally).widthIn(max = 720.dp).fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(16.dp).testTag("shift-guide-${step.name}"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(t(step.title), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
                Text(t(step.hint), color = MaterialTheme.colorScheme.onSurfaceVariant)
                when (step) {
                    GuideStep.WAGE -> WageFields(plan, mode, kept, { mode = it }) { plan = plan.copy(pay = it) }
                    GuideStep.TARGET -> {
                        TargetFields(plan) { plan = it }
                        if (plan.target > 0) GuideNote(if (plan.weekly) t("Das sind im Schnitt %1\$s Stunden im Monat.", hours(Math.round(plan.target * 52 / 12.0).toInt())) else t("Das sind im Schnitt %1\$s Stunden pro Woche.", hours(Math.round(plan.target * 12 / 52.0).toInt())))
                    }
                    GuideStep.BREAK -> BreakStep(plan) { plan = it }
                    GuideStep.EXTRAS -> {
                        Text(t("Beispielwerte einsetzen"), style = MaterialTheme.typography.titleSmall)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AssistChip({ sample(listOf(2500, 4000, 0, 5000, 12500, 0)) }, { Text(t("Deutschland")) }, Modifier.testTag("shift-guide-de"))
                            AssistChip({ sample(listOf(0, 0, 0, 0, 0, 5000)) }, { Text(t("Österreich")) }, Modifier.testTag("shift-guide-at"))
                        }
                        GuideNote(t("Deutschland: bis zu diesen Sätzen bleiben Zuschläge steuerfrei, ein Anspruch ist das nicht. Österreich: Überstunden mindestens 50 Prozent. Alles andere regelt dein Vertrag."))
                        key(filled) { SurchargeFields(plan.pay) { plan = plan.copy(pay = it) } }
                    }
                    GuideStep.ALLOWANCES -> if (plan.pay.paid) AllowanceFields(plan, false) { plan = plan.copy(pay = it) } else GuideNote(t("Zulagen brauchen einen Stundenlohn oder ein Gehalt. Ohne Betrag kannst du weitergehen."))
                    GuideStep.BILLING -> BillingStep(plan.pay) { plan = plan.copy(pay = it) }
                    GuideStep.CHECK -> CheckStep(plan, holidays)
                }
            }
        }
        Row(Modifier.align(Alignment.CenterHorizontally).widthIn(max = 720.dp).fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (index > 0) OutlinedButton({ index-- }, Modifier.weight(1f).testTag("shift-guide-back")) { Text(t("Zurück")) }
            if (step == GuideStep.CHECK) Button({ onDone(plan, kept.value) }, Modifier.weight(1f).testTag("shift-guide-done")) { Text(t("Übernehmen")) }
            else Button({ index++ }, Modifier.weight(1f).testTag("shift-guide-next")) { Text(t("Weiter")) }
        }
    }
    if (discard) DiscardChangesDialog({ discard = false; onCancel() }, { discard = false })
}

@Composable private fun GuideNote(text: String) = Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
    Text(text, Modifier.padding(12.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun BreakStep(plan: ShiftPlan, onChange: (ShiftPlan) -> Unit) {
    val t = texts()
    val timed = plan.types.filter { it.minutes > 0 }
    val common = timed.map { it.pause }.distinct().singleOrNull()
    fun set(minutes: Int) = onChange(plan.copy(types = plan.types.map { if (it.minutes > minutes) it.copy(pause = minutes, pauseAt = it.pauseAt.takeIf { minutes > 0 }) else it }))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(0, 30, 45, 60).forEach { minutes ->
            ChoiceChip(common == minutes, { set(minutes) }, { Text(if (minutes == 0) t("Ja, oder keine Pause") else t("%1\$s Min. unbezahlt", minutes)) }, Modifier.testTag("shift-guide-pause-$minutes"))
        }
    }
    timed.forEach { type ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ShiftCell(type, size = 28)
            Text(type.name + " · " + type.time(), Modifier.weight(1f))
            Text(t("%1\$s Std.", hours(type.paid)), fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable private fun BillingStep(pay: ShiftPay, onChange: (ShiftPay) -> Unit) {
    val t = texts(); val sign = payCurrency(t.context).getSymbol(t.locale)
    var gross by rememberSaveable { mutableIntStateOf(0) }
    var net by rememberSaveable { mutableIntStateOf(0) }
    var version by rememberSaveable { mutableIntStateOf(0) }
    key(version) { BillingFields(pay, pay.paid, onChange) }
    if (!pay.paid) return
    HorizontalDivider()
    Text(t("Abzüge aus einer Abrechnung ausrechnen"), style = MaterialTheme.typography.titleSmall)
    Text(t("Trage Brutto und Netto einer normalen Abrechnung ein, ohne Urlaubs- oder Weihnachtsgeld. Der Satz ist ein Schätzwert, Zuschläge können anders besteuert sein."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AmountField("shift-guide-gross", t("Brutto"), sign, 0, 6, Modifier.weight(1f)) { gross = it }
        AmountField("shift-guide-net", t("Netto"), sign, 0, 6, Modifier.weight(1f)) { net = it }
    }
    val rate = ShiftPay.deduction(gross, net)
    FilledTonalButton({ rate?.let { onChange(pay.copy(deduct = it)); version++ } }, Modifier.testTag("shift-guide-deduct"), enabled = rate != null) {
        Text(rate?.let { t("%1\$s Abzug übernehmen", ShiftExports.percent(it, t.locale)) } ?: t("Abzug übernehmen"))
    }
}

@Composable private fun CheckStep(plan: ShiftPlan, holidays: Set<LocalDate>) {
    val t = texts()
    val now = remember { LocalDate.now() }
    val first = remember(plan) { ShiftPayroll.month(maxOf(LocalDate.parse(plan.from), minOf(now, plan.end?.let(LocalDate::parse) ?: now)), plan.pay.cut) }
    var offset by rememberSaveable { mutableIntStateOf(0) }
    val month = first.plusMonths(offset.toLong())
    val problem = remember(plan) { runCatching { plan.checked() }.exceptionOrNull()?.message }
    if (problem != null) { Text(t(problem), color = MaterialTheme.colorScheme.error); return }
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton({ offset-- }, enabled = month.year > 1900) { Icon(Icons.Left, t("Vorheriger Zeitraum")) }
        Text(shiftPeriodTitle(plan, month), Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center, style = MaterialTheme.typography.titleMedium)
        IconButton({ offset++ }, enabled = month.year < 2100) { Icon(Icons.Right, t("Nächster Zeitraum")) }
    }
    val account = rememberShiftHours(plan, month, holidays)
    val payout = account.payout
    AccountCard("shift-guide-result", accent = true) {
        Text(t(if (payout?.base != null) "Brutto gesamt" else "Stunden gesamt"), style = MaterialTheme.typography.labelLarge)
        Text(if (payout?.base != null) money(payout.total, t) else t("%1\$s Std.", hours(account.total)), Modifier.testTag("shift-guide-gross-result"), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
        payout?.net?.let { Text(t("Netto etwa %1\$s", money(it, t)), style = MaterialTheme.typography.bodySmall) }
        if (payout?.base != null) Text(t("%1\$s Std.", hours(account.total)), style = MaterialTheme.typography.bodySmall)
    }
    if (payout != null) PayCard(payout)
    GuideNote(t("Oft weichen ab: Zuschläge vom Vormonat, Urlaubs- und Weihnachtsgeld, Sachbezüge und Stunden, die nicht im Schichtplan stehen."))
}

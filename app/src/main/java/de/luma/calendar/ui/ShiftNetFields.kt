package de.luma.calendar.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import de.luma.calendar.i18n.texts
import de.luma.calendar.model.*

@Composable internal fun PaySwitch(label: String, note: String?, value: Boolean, tag: String, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(value, role = Role.Switch, onValueChange = change).heightIn(min = 48.dp).testTag(tag), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(label)
            note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Switch(value, null)
    }
}

@Composable private fun CountRow(label: String, note: String?, value: Int, most: Int, tag: String, text: (Int) -> String = { it.toString() }, change: (Int) -> Unit) {
    val t = texts()
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            Text(label)
            note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        IconButton({ change(value - 1) }, Modifier.testTag("$tag-less"), enabled = value > 0) { Icon(Icons.Left, t("Weniger") + ": " + label) }
        Text(text(value), Modifier.widthIn(min = 28.dp).testTag(tag).semantics { contentDescription = "$label: ${text(value)}" }, textAlign = TextAlign.Center, fontWeight = FontWeight.SemiBold)
        IconButton({ change(value + 1) }, Modifier.testTag("$tag-more"), enabled = value < most) { Icon(Icons.Right, t("Mehr") + ": " + label) }
    }
}

@Composable private fun NumberField(tag: String, label: String, unit: String, start: Int, most: Int, hint: String?, change: (Int) -> Unit) {
    var text by rememberSaveable { mutableStateOf(if (start == 0) "" else start.toString()) }
    OutlinedTextField(text, { value -> if (value.length <= 4 && value.all(Char::isDigit) && (value.toIntOrNull() ?: 0) <= most) { text = value; change(value.toIntOrNull() ?: 0) } }, Modifier.width(190.dp).testTag(tag), label = { Text(label) }, suffix = { Text(unit) },
        singleLine = true, supportingText = hint?.let { { Text(it) } }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun JobChips(tax: PayTax, names: List<String>, change: (PayTax) -> Unit) {
    val t = texts()
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PayJob.entries.zip(names).forEach { (job, name) -> ChoiceChip(tax.job == job, { change(tax.copy(job = job)) }, { Text(t(name)) }, Modifier.testTag("shift-net-job-${job.name}")) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun NetFields(plan: ShiftPlan, window: PayWindow, onChange: (ShiftPay) -> Unit) {
    val t = texts(); val pay = plan.pay; val tax = pay.tax; val sign = payCurrency(t).getSymbol(t.locale)
    val land = tax.land ?: deviceLand(t)
    fun change(value: PayTax) = onChange(pay.copy(tax = value))
    ChoiceRow(t("Land für Steuern und Abgaben"), if (tax.land == null) t("Automatisch (%1\$s)", t(land.title)) else t(land.title), "shift-net-land") { window.value = "land" }
    key(land) {
        when (land) {
            PayLand.AT -> {
                JobChips(tax, listOf("Arbeiter, Angestellte", "Lehrling", "Geringfügig"), ::change)
                CountRow(t("Kinder unter 18"), t("Familienbonus Plus"), tax.kids, PayTax.MAX_KIDS, "shift-net-kids") { change(tax.copy(kids = it)) }
                CountRow(t("Kinder ab 18"), t("mit Familienbeihilfe"), tax.grown, PayTax.MAX_KIDS, "shift-net-grown") { change(tax.copy(grown = it)) }
                if (tax.children > 0) {
                    Text(t("Dein Anteil am Familienbonus"), style = MaterialTheme.typography.bodyMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { PayTax.SHARES.forEach { part -> ChoiceChip(tax.bonus == part, { change(tax.copy(bonus = part)) }, { Text(ShiftExports.percent(part * 100, t.locale)) }, Modifier.testTag("shift-net-bonus-$part")) } }
                    Text(t("Ab 2027 gibt es den ganzen Bonus nur noch mit einem Kind unter 4 Jahren, mit erhöhter Familienbeihilfe oder ohne zweiten Anspruchsberechtigten. Für 2026 zählen 75 Prozent als ganzer Bonus."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    PaySwitch(t("Alleinverdiener oder alleinerziehend"), t("Absetzbetrag, wenn er beim Betrieb gemeldet ist"), tax.single, "shift-net-single") { change(tax.copy(single = it)) }
                }
                NumberField("shift-net-km", t("Arbeitsweg, einfach"), "km", tax.km, PayTax.MAX_KM, t("Pendlerpauschale und Pendlereuro")) { change(tax.copy(km = it)) }
                if (tax.km > 0) PaySwitch(t("Mit Bus oder Bahn zumutbar"), t(if (tax.transit) "kleine Pendlerpauschale, ab 20 km" else "große Pendlerpauschale, ab 2 km"), tax.transit, "shift-net-transit") { change(tax.copy(transit = it)) }
                PaySwitch(t("Arbeitsort Wien"), t("anderer Wohnbaubeitrag"), tax.vienna, "shift-net-vienna") { change(tax.copy(vienna = it)) }
                PaySwitch(t("Arbeit begonnen ab 2027"), t("nur bei niedrigem Lohn wichtig"), tax.fresh, "shift-net-fresh") { change(tax.copy(fresh = it)) }
                AmountField("shift-net-exempt", t("Freibetrag"), sign, tax.exempt, 6, Modifier.width(190.dp), t("im Monat, nur mit Bescheid")) { change(tax.copy(exempt = it)) }
            }
            PayLand.DE -> {
                JobChips(tax, listOf("Arbeitnehmer", "Azubi", "Minijob"), ::change)
                if (tax.job == PayJob.MINOR) PaySwitch(t("Von der Rentenversicherung befreit"), t("sonst 3,6 Prozent Eigenanteil"), tax.waived, "shift-net-waived") { change(tax.copy(waived = it)) }
                else {
                    Text(t("Steuerklasse"), style = MaterialTheme.typography.bodyMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { (1..6).forEach { grade -> ChoiceChip(tax.grade == grade, { change(tax.copy(grade = grade)) }, { Text(PayGermany.roman(grade)) }, Modifier.testTag("shift-net-grade-$grade")) } }
                    CountRow(t("Kinder unter 25"), t("für die Pflegeversicherung"), tax.kids, PayTax.MAX_KIDS, "shift-net-kids") { change(tax.copy(kids = it)) }
                    if (tax.kids == 0) PaySwitch(t("Zuschlag für Kinderlose entfällt"), t("unter 23 Jahre oder Kinder ab 25"), tax.young, "shift-net-young") { change(tax.copy(young = it)) }
                    CountRow(t("Kinderfreibeträge"), t("steht auf dem Lohnzettel"), tax.halves, PayTax.MAX_KIDS * 2, "shift-net-halves", { plain(it * 50, t.locale).ifEmpty { "0" } }) { change(tax.copy(halves = it)) }
                    Text(t("Kirchensteuer"), style = MaterialTheme.typography.bodyMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf(0, 8, 9).forEach { rate -> ChoiceChip(tax.church == rate, { change(tax.copy(church = rate)) }, { Text(if (rate == 0) t("Keine") else ShiftExports.percent(rate * 100, t.locale)) }, Modifier.testTag("shift-net-church-$rate")) } }
                    PaySwitch(t("Arbeitsort Sachsen"), t("höherer Anteil an der Pflegeversicherung"), tax.saxony, "shift-net-saxony") { change(tax.copy(saxony = it)) }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        AmountField("shift-net-extra", t("Zusatzbeitrag"), "%", tax.extra, 2, Modifier.width(170.dp), t("deiner Krankenkasse"), most = 2_000) { change(tax.copy(extra = it)) }
                        AmountField("shift-net-exempt", t("Freibetrag"), sign, tax.exempt, 6, Modifier.width(190.dp), t("im Monat, nur mit Bescheid")) { change(tax.copy(exempt = it)) }
                        AmountField("shift-net-private", t("Privat versichert"), sign, tax.private, 6, Modifier.width(190.dp), t("eigener Anteil im Monat")) { change(tax.copy(private = it)) }
                    }
                }
            }
            PayLand.CH -> {
                Text(t("AHV, IV, EO und Arbeitslosenversicherung rechnet die App. Den Rest liest du auf deiner Abrechnung ab."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    AmountField("shift-net-accident", t("Nichtberufsunfall"), "%", tax.accident, 2, Modifier.width(170.dp), most = 2_000) { change(tax.copy(accident = it)) }
                    AmountField("shift-net-fund", t("Pensionskasse"), sign, tax.fund, 6, Modifier.width(170.dp), t("Betrag im Monat")) { change(tax.copy(fund = it)) }
                    AmountField("shift-net-source", t("Quellensteuer"), "%", tax.source, 3, Modifier.width(170.dp), t("leer, wenn du selbst zahlst"), most = 10_000) { change(tax.copy(source = it)) }
                }
            }
            PayLand.NONE -> DeductFields(pay, onChange)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun DeductFields(pay: ShiftPay, onChange: (ShiftPay) -> Unit) {
    val t = texts(); val sign = payCurrency(t).getSymbol(t.locale)
    var gross by rememberSaveable { mutableIntStateOf(0) }
    var net by rememberSaveable { mutableIntStateOf(0) }
    var version by rememberSaveable { mutableIntStateOf(0) }
    Text(t("Für dieses Land kennt die App die Regeln nicht. Mit einem eigenen Prozentsatz schätzt sie dein Netto."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    key(version) { AmountField("shift-pay-deduct", t("Abzüge für Netto"), "%", pay.deduct, 3, Modifier.width(170.dp), t("Eigener Schätzwert"), most = 10_000) { onChange(pay.copy(deduct = it)) } }
    Text(t("Abzüge aus einer Abrechnung ausrechnen"), style = MaterialTheme.typography.titleSmall)
    Text(t("Trage Brutto und Netto einer normalen Abrechnung ein, ohne Urlaubs- oder Weihnachtsgeld. Der Satz ist ein Schätzwert, Zuschläge können anders besteuert sein."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AmountField("shift-guide-gross", t("Brutto"), sign, 0, 8, Modifier.weight(1f), most = ShiftPay.MAX_WAGE) { gross = it }
        AmountField("shift-guide-net", t("Netto"), sign, 0, 8, Modifier.weight(1f), most = ShiftPay.MAX_WAGE) { net = it }
    }
    val rate = ShiftPay.deduction(gross, net)
    FilledTonalButton({ rate?.let { onChange(pay.copy(deduct = it)); version++ } }, Modifier.testTag("shift-guide-deduct"), enabled = rate != null) {
        Text(rate?.let { t("%1\$s Abzug übernehmen", ShiftExports.percent(it, t.locale)) } ?: t("Abzug übernehmen"))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun LeaveFields(plan: ShiftPlan, onChange: (ShiftPay) -> Unit) {
    val t = texts(); val pay = plan.pay; val now = ShiftPayroll.month(rememberToday(), pay.cut)
    fun bank(value: Boolean) { if (value != pay.banked) onChange(pay.banking(value, ShiftPayroll.month(java.time.LocalDate.parse(plan.from), pay.cut), now)) }
    PaySwitch(t("Urlaub und Krankheit mit Durchschnitt"), t("Zahlt für diese Tage auch die üblichen Zuschläge, gerechnet aus den drei Monaten davor."), pay.average, "shift-pay-average") { onChange(pay.copy(average = it, settled = (pay.settled + "average").distinct())) }
    Text(t("Überstunden"), style = MaterialTheme.typography.bodyMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ChoiceChip(!pay.banked, { bank(false) }, { Text(t("Auszahlen")) }, Modifier.testTag("shift-pay-paid"))
        ChoiceChip(pay.banked, { bank(true) }, { Text(t("Zeitausgleich")) }, Modifier.testTag("shift-pay-banked"))
    }
    Text(t("Zeitausgleich lässt die Überstunden auf dem Stundenkonto. Für einen freien Tag dafür wählst du am Tag „Zeitausgleich“. Jeder Monat lässt sich einzeln umstellen, vergangene Monate bleiben, wie sie sind."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

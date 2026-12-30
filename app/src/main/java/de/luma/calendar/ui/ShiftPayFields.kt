package de.luma.calendar.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import de.luma.calendar.i18n.AppLocale
import de.luma.calendar.i18n.Formats
import de.luma.calendar.i18n.LocalPayCurrency
import de.luma.calendar.i18n.Texts
import de.luma.calendar.i18n.texts
import de.luma.calendar.model.*
import java.text.NumberFormat
import java.time.LocalDate
import java.time.LocalTime
import java.util.Currency
import java.util.Locale

internal val ShiftExtraKind.title: String get() = when (this) {
    ShiftExtraKind.NIGHT -> "Nachtzuschlag"
    ShiftExtraKind.DEEP -> "Zuschlag tiefe Nacht"
    ShiftExtraKind.SATURDAY -> "Samstagszuschlag"
    ShiftExtraKind.SUNDAY -> "Sonntagszuschlag"
    ShiftExtraKind.HOLIDAY -> "Feiertagszuschlag"
    ShiftExtraKind.OVERTIME -> "Überstunden"
}

internal fun payCurrency(context: android.content.Context) = payCurrency(AppLocale.systemLocales(context).firstOrNull()?.country.orEmpty())
internal fun payCurrency(t: Texts): Currency = t.currency.takeIf { it.isNotEmpty() }?.let { runCatching { Currency.getInstance(it) }.getOrNull() } ?: payCurrency(t.context)
internal fun payCurrency(country: String): Currency =
    runCatching { Currency.getInstance(Locale.Builder().setRegion(country).build()) }.getOrNull() ?: Currency.getInstance("EUR")

internal fun hundredths(text: String, digits: Int): Int? =
    if (text.isEmpty()) 0 else Regex("\\d{0,$digits}([.,]\\d{0,2})?").matchEntire(text)?.let { ((text.replace(',', '.').trimEnd('.').toBigDecimalOrNull() ?: java.math.BigDecimal.ZERO) * java.math.BigDecimal(100)).toLong().takeIf { number -> number <= Int.MAX_VALUE }?.toInt() }

internal fun money(value: Long, t: Texts) = NumberFormat.getCurrencyInstance(t.locale).apply { val unit = payCurrency(t); currency = unit; unit.defaultFractionDigits.coerceAtLeast(0).let { minimumFractionDigits = it; maximumFractionDigits = it } }.format(value / 100.0)

internal fun plain(value: Int, locale: Locale) = if (value == 0) "" else NumberFormat.getNumberInstance(locale).apply { minimumFractionDigits = if (value % 100 == 0) 0 else 2; maximumFractionDigits = 2; isGroupingUsed = false }.format(value / 100.0)

@Composable internal fun paySummary(pay: ShiftPay): String {
    val t = texts()
    val amount = if (pay.salary > 0) t("%1\$s pro Monat", money(pay.salary.toLong(), t)) else if (pay.wage > 0) t("%1\$s pro Stunde", money(pay.wage.toLong(), t)) else null
    return listOfNotNull(amount).plus(listOf(t("Nacht") to pay.night, t("Tiefe Nacht") to pay.deep, t("Samstag") to pay.saturday, t("Sonntag") to pay.sunday, t("Feiertag") to pay.holiday, t("Überstunden") to pay.overtime)
        .filter { it.second > 0 }.map { (name, rate) -> "$name ${ShiftExports.percent(rate, t.locale)}" }).joinToString(" · ").ifEmpty { t("Keine") }
}

@Composable internal fun AmountField(tag: String, label: String, unit: String, start: Int, digits: Int, modifier: Modifier = Modifier.width(150.dp), hint: String? = null, most: Int = Int.MAX_VALUE, enabled: Boolean = true, zero: Boolean = false, onEmpty: () -> Unit = {}, change: (Int) -> Unit) {
    val first = if (zero) "0" else plain(start, texts().locale)
    var text by rememberSaveable { mutableStateOf(first) }
    OutlinedTextField(text, { value -> hundredths(value, digits)?.takeIf { it <= most || it <= (hundredths(text, digits) ?: 0) }?.let { number -> text = value; change(number); if (value.isEmpty()) onEmpty() } }, modifier.testTag(tag), enabled = enabled, label = { Text(label, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
        suffix = { Text(unit) }, singleLine = true, supportingText = hint?.let { { Text(it) } }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
}

internal val usualCurrencies = listOf("EUR", "CHF", "USD", "GBP")
internal fun currencies(locale: Locale): List<Currency> {
    val order = java.text.Collator.getInstance(locale)
    val all = Locale.getISOCountries().mapNotNull { country -> runCatching { Currency.getInstance(Locale.Builder().setRegion(country).build()) }.getOrNull() }.distinct()
    return usualCurrencies.map { Currency.getInstance(it) } + all.filter { it.currencyCode !in usualCurrencies }.sortedWith(compareBy(order) { it.getDisplayName(locale) })
}

internal typealias PayWindow = MutableState<String?>

@Composable internal fun CurrencyRow(window: PayWindow) {
    val t = texts(); val chosen = LocalPayCurrency.current
    val name = payCurrency(t).getDisplayName(t.locale)
    ChoiceRow(t("Währung"), if (chosen.code.isEmpty()) t("Automatisch (%1\$s)", name) else name, "pay-currency") { window.value = "currency" }
}

@Composable internal fun CurrencyRow() {
    val window = rememberSaveable { mutableStateOf<String?>(null) }
    CurrencyRow(window)
    if (window.value != null) CurrencyDialog { window.value = null }
}

@Composable private fun CurrencyDialog(onDismiss: () -> Unit) {
    val t = texts(); val chosen = LocalPayCurrency.current
    val all = remember(t.locale) { currencies(t.locale) }
    ChoiceDialog(t("Währung wählen"), listOf("" to t("Automatisch")) + all.map { it.currencyCode to it.getDisplayName(t.locale) }, chosen.code, onDismiss,
        notes = mapOf("" to t("Region des Handys: derzeit %1\$s", payCurrency(t.context).getDisplayName(t.locale))), signs = all.associate { it.currencyCode to it.getSymbol(t.locale) }, divider = usualCurrencies.size + 1) { chosen.pick(it) }
}

@Composable internal fun PayWindows(plan: ShiftPlan, window: PayWindow, onChange: (ShiftPay) -> Unit) {
    val t = texts(); val pay = plan.pay; val open = window.value ?: return
    fun close() { window.value = null }
    fun change(value: ShiftPay) { onChange(value); close() }
    when {
        open == "currency" -> CurrencyDialog(::close)
        open == "land" -> ChoiceDialog(t("Land für Steuern und Abgaben"), listOf("" to t("Automatisch")) + PayLand.entries.map { it.name to t(it.title) }, pay.tax.land?.name.orEmpty(), ::close,
            notes = mapOf("" to t("Region des Handys: derzeit %1\$s", t(deviceLand(t).title)), PayLand.CH.name to t("Quellensteuer und Pensionskasse als eigene Werte"), PayLand.NONE.name to t("Netto mit eigenem Prozentsatz"))) { pick -> onChange(pay.copy(tax = pay.tax.copy(land = pick.ifEmpty { null }?.let(PayLand::valueOf)))) }
        open == "raise" -> RaiseDialog(pay, payCurrency(t).getSymbol(t.locale), ::close) { raise -> change(pay.copy(raises = (pay.raises.filter { it.from != raise.from } + raise).sortedBy { it.from })) }
        open.startsWith("allowance:") -> { val index = open.substringAfter(':').toInt()
            AllowanceDialog(pay.allowances.getOrNull(index), plan.types.filter { !it.off }, deviceLand(t).let { pay.tax.land ?: it }, ::close) { value -> change(pay.copy(allowances = if (index < 0) pay.allowances + value else pay.allowances.mapIndexed { i, old -> if (i == index) value else old })) } }
        open.startsWith("time:") -> { val side = open.substringAfter(':')
            TimeDialog(t("Nachtstunden"), LocalTime.parse(when (side) { "from" -> pay.nightFrom; "to" -> pay.nightTo; "deepFrom" -> pay.deepFrom; else -> pay.deepTo }), ::close) { time ->
                val text = time.toString()
                val next = when (side) { "from" -> pay.copy(nightFrom = text); "to" -> pay.copy(nightTo = text); "deepFrom" -> pay.copy(deepFrom = text); else -> pay.copy(deepTo = text) }
                change(if (next.nightFrom != next.nightTo && next.deepFrom != next.deepTo) next else pay)
            } }
    }
}

internal val PayLand.title: String get() = when (this) { PayLand.AT -> "Österreich"; PayLand.DE -> "Deutschland"; PayLand.CH -> "Schweiz"; PayLand.NONE -> "Anderes Land" }

internal fun landOf(country: String, currency: String): PayLand = when {
    country == "AT" && currency == "EUR" -> PayLand.AT
    country == "DE" && currency == "EUR" -> PayLand.DE
    country == "CH" && currency == "CHF" -> PayLand.CH
    else -> PayLand.NONE
}
internal fun deviceLand(t: Texts): PayLand = landOf(AppLocale.systemLocales(t.context).firstOrNull()?.country.orEmpty(), payCurrency(t).currencyCode)
@Composable internal fun rememberLanded(plan: ShiftPlan): ShiftPlan { val land = deviceLand(texts()); return remember(plan, land) { plan.landed(land) } }

internal enum class PayMode(val label: String) { HOUR("Stundenlohn"), MONTH("Monatsgehalt"), HOURS("Nur Stunden") }

internal typealias KeptPay = MutableState<Map<PayMode, ShiftPay>>
@Composable internal fun rememberKeptPay(start: Map<PayMode, ShiftPay> = emptyMap()): KeptPay = rememberSaveable { mutableStateOf(start) }

internal fun ShiftPay.withSalary(value: Int, before: ShiftPay?) = when {
    value == 0 -> copy(salary = 0, wage = 0, raises = emptyList())
    salary == 0 && before != null -> copy(salary = value, wage = before.wage, raises = before.raises)
    else -> copy(salary = value)
}

internal fun payMode(pay: ShiftPay) = if (pay.salary > 0) PayMode.MONTH else if (pay.active && pay.wage == 0) PayMode.HOURS else PayMode.HOUR

@Composable internal fun PayFields(plan: ShiftPlan, kept: KeptPay, window: PayWindow, onGuide: () -> Unit, onChange: (ShiftPay) -> Unit) {
    val t = texts(); val pay = plan.pay
    var mode by rememberSaveable { mutableStateOf(payMode(pay)) }
    FilledTonalButton(onGuide, Modifier.fillMaxWidth().testTag("shift-pay-guide")) { Icon(Icons.Info, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(t("Hilfe beim Ausfüllen")) }
    WageFields(plan, mode, kept, window, { mode = it }, onChange)
    HorizontalDivider()
    Text(t("Zuschläge"), style = MaterialTheme.typography.titleSmall)
    SurchargeFields(pay, window, onChange)
    if (mode != PayMode.HOURS) {
        HorizontalDivider()
        Text(t("Zulagen"), style = MaterialTheme.typography.titleSmall)
        AllowanceFields(plan, window, onChange = onChange)
        HorizontalDivider()
        Text(t("Für dein Netto"), style = MaterialTheme.typography.titleSmall)
        NetFields(plan, window, onChange)
    }
    HorizontalDivider()
    Text(t("Abrechnung"), style = MaterialTheme.typography.titleSmall)
    BillingFields(pay, onChange)
    if (mode != PayMode.HOURS) LeaveFields(plan, onChange)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun WageFields(plan: ShiftPlan, mode: PayMode, held: KeptPay, window: PayWindow, onMode: (PayMode) -> Unit, onChange: (ShiftPay) -> Unit) {
    val t = texts(); val pay = plan.pay
    var kept by held
    val sign = payCurrency(t).getSymbol(t.locale)
    SwitchRow(PayMode.entries, mode, { t(it.label) }, Modifier.fillMaxWidth(), { "shift-pay-mode-${it.name}" }) { next ->
        if (next != mode) {
            if (mode != PayMode.MONTH || pay.salary > 0) kept = kept + (mode to pay)
            val old = kept[next]
            onMode(next); onChange(if (next == PayMode.HOURS) pay.copy(wage = 0, salary = 0, raises = emptyList()) else if (next == PayMode.MONTH) pay.withSalary(old?.salary ?: 0, old) else pay.copy(wage = old?.wage ?: 0, salary = old?.salary ?: 0, raises = old?.raises.orEmpty()))
        }
    }
    key(mode) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (mode == PayMode.HOUR) AmountField("shift-pay-wage", t("Stundenlohn"), sign, pay.wage, 8, most = ShiftPay.MAX_WAGE) { onChange(pay.copy(wage = it)) }
            if (mode == PayMode.MONTH) {
                AmountField("shift-pay-salary", t("Monatsgehalt"), sign, pay.salary, 8, most = ShiftPay.MAX_WAGE) { if (it == 0 && pay.salary > 0) kept = kept + (mode to pay.copy(salary = 0)); onChange(pay.withSalary(it, kept[mode])) }
                val derived = pay.copy(wage = 0).hourly(LocalDate.now(), plan.target, plan.weekly)
                key(pay.salary > 0) { AmountField("shift-pay-rate", t("Stundensatz"), sign, pay.wage, 8, Modifier.width(150.dp), most = ShiftPay.MAX_WAGE, enabled = pay.salary > 0, hint = if (pay.wage > 0 || pay.salary == 0) null else if (derived > 0) t("Berechnet: %1\$s", money(derived.toLong(), t)) else t("Fehlt für Zuschläge")) { onChange(pay.copy(wage = it)) } }
            }
        }
        if (mode == PayMode.MONTH) Text(t("Der Stundensatz gilt für Zuschläge und steigt bei einer Lohnänderung mit. Bleibt er leer, wird er aus Gehalt und Soll-Stunden berechnet. Überstunden kommen mit Stundensatz und Zuschlag zum Gehalt dazu."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (mode == PayMode.HOURS) Text(t("Ohne Betrag erscheinen die Zuschläge in Stunden."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (mode != PayMode.HOURS) {
            CurrencyRow(window)
            pay.raises.forEach { raise ->
                Row(Modifier.fillMaxWidth().testTag("shift-raise-${raise.from}"), verticalAlignment = Alignment.CenterVertically) {
                    Text(t("Ab %1\$s: %2\$s", LocalDate.parse(raise.from).format(Formats.mediumDate(t.locale)), money(raise.amount.toLong(), t)), Modifier.weight(1f))
                    IconButton({ onChange(pay.copy(raises = pay.raises - raise)) }) { Icon(Icons.Close, t("Entfernen")) }
                }
            }
            if (pay.paid && pay.raises.size < ShiftPay.MAX_RAISES) TextButton({ window.value = "raise" }, Modifier.testTag("shift-raise-add")) { Icon(Icons.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(t("Lohnänderung eintragen")) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun SurchargeFields(pay: ShiftPay, window: PayWindow, onChange: (ShiftPay) -> Unit) {
    val t = texts(); val context = LocalContext.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        AmountField("shift-pay-night", t("Nacht"), "%", pay.night, 3) { onChange(pay.copy(night = it)) }
        AmountField("shift-pay-deep", t("Tiefe Nacht"), "%", pay.deep, 3) { onChange(pay.copy(deep = it)) }
        AmountField("shift-pay-saturday", t("Samstag"), "%", pay.saturday, 3) { onChange(pay.copy(saturday = it)) }
        AmountField("shift-pay-sunday", t("Sonntag"), "%", pay.sunday, 3) { onChange(pay.copy(sunday = it)) }
        AmountField("shift-pay-holiday", t("Feiertag"), "%", pay.holiday, 3) { onChange(pay.copy(holiday = it)) }
        AmountField("shift-pay-overtime", t("Überstunden"), "%", pay.overtime, 3) { onChange(pay.copy(overtime = it)) }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AssistChip({ window.value = "time:from" }, { Text(t("Nacht ab %1\$s", Formats.timeText(context, t.locale, pay.nightFrom))) }, Modifier.testTag("shift-pay-from"))
        AssistChip({ window.value = "time:to" }, { Text(t("Nacht bis %1\$s", Formats.timeText(context, t.locale, pay.nightTo))) }, Modifier.testTag("shift-pay-to"))
        if (pay.deep > 0) {
            AssistChip({ window.value = "time:deepFrom" }, { Text(t("Tiefe Nacht ab %1\$s", Formats.timeText(context, t.locale, pay.deepFrom))) }, Modifier.testTag("shift-pay-deep-from"))
            AssistChip({ window.value = "time:deepTo" }, { Text(t("Tiefe Nacht bis %1\$s", Formats.timeText(context, t.locale, pay.deepTo))) }, Modifier.testTag("shift-pay-deep-to"))
        }
    }
    Text(t("Nacht kommt zu Samstag, Sonntag oder Feiertag dazu. Fällt ein Feiertag auf ein Wochenende, zählt nur der höhere Satz. Die tiefe Nacht ersetzt in ihrer Zeit den Nachtzuschlag. Überstunden sind die Zeit über die Schicht hinaus und jede zusätzliche Schicht an einem freien Tag, außer bei Ersatzruhe."),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun BillingFields(pay: ShiftPay, onChange: (ShiftPay) -> Unit) {
    val t = texts()
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        var day by rememberSaveable { mutableStateOf(pay.cut.toString()) }
        OutlinedTextField(day, { value -> if (value.length <= 2 && value.all(Char::isDigit) && (value.toIntOrNull() ?: 1) in 1..28) { day = value; onChange(pay.copy(cut = value.toIntOrNull() ?: 1)) } }, Modifier.width(150.dp).testTag("shift-pay-cut"), label = { Text(t("Beginnt am Tag")) },
            singleLine = true, supportingText = { Text(if (pay.cut == 1) t("1. bis Monatsende") else t("%1\$s. bis %2\$s.", pay.cut, pay.cut - 1)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun TargetFields(plan: ShiftPlan, onChange: (ShiftPlan) -> Unit) {
    val t = texts()
    val first = if (plan.target > 0) hours(plan.target) else ""
    var text by rememberSaveable { mutableStateOf(first) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(text, { value -> targetMinutes(value)?.let { minutes -> text = value; onChange(plan.copy(target = minutes)) } },
            Modifier.width(140.dp).testTag("shift-target"), label = { Text(t("Soll-Stunden")) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
        ChoiceChip(!plan.weekly, { onChange(plan.copy(weekly = false)) }, { Text(t("pro Monat")) })
        ChoiceChip(plan.weekly, { onChange(plan.copy(weekly = true)) }, { Text(t("pro Woche")) }, Modifier.testTag("shift-target-weekly"))
    }
}

private val AllowanceUnit.label: String get() = when (this) { AllowanceUnit.MONTH -> "pro Monat"; AllowanceUnit.SHIFT -> "pro Schicht"; AllowanceUnit.HOUR -> "pro Stunde"; AllowanceUnit.PERCENT -> "Prozent vom Lohn" }

private val allowanceIdeas = listOf("Schichtzulage" to AllowanceUnit.MONTH, "Wechselschichtzulage" to AllowanceUnit.MONTH, "Spätzulage" to AllowanceUnit.PERCENT, "Erschwerniszulage" to AllowanceUnit.HOUR, "Leistungszulage" to AllowanceUnit.MONTH, "Fahrtgeld" to AllowanceUnit.SHIFT, "Essenszuschuss" to AllowanceUnit.SHIFT)

@Composable internal fun AllowanceFields(plan: ShiftPlan, window: PayWindow, hint: Boolean = true, onChange: (ShiftPay) -> Unit) {
    val t = texts(); val pay = plan.pay
    if (hint) Text(t("Feste Beträge zusätzlich zum Lohn, etwa Schichtzulage, Wechselschicht oder Erschwernis."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    pay.allowances.forEachIndexed { index, allowance ->
        Surface(onClick = { window.value = "allowance:$index" }, shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, border = cardBorder(), modifier = Modifier.testTag("shift-allowance-$index")) {
            Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                    Text(allowance.name, style = MaterialTheme.typography.titleSmall)
                    Text(listOf(when (allowance.unit) { AllowanceUnit.PERCENT -> t("%1\$s vom Lohn", ShiftExports.percent(allowance.amount, t.locale)); AllowanceUnit.MONTH -> t("%1\$s pro Monat", money(allowance.amount.toLong(), t)); AllowanceUnit.SHIFT -> t("%1\$s pro Schicht", money(allowance.amount.toLong(), t)); AllowanceUnit.HOUR -> t("%1\$s pro Stunde", money(allowance.amount.toLong(), t)) },
                        plan.types.filter { it.id in allowance.types }.joinToString(", ") { it.name }).filter { it.isNotEmpty() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton({ onChange(pay.copy(allowances = pay.allowances.filterIndexed { i, _ -> i != index })) }) { Icon(Icons.Close, t("Entfernen") + ": " + allowance.name) }
            }
        }
    }
    plan.types.filter { it.bonus > 0 }.takeIf { it.isNotEmpty() }?.let { types -> Text(t("Bei der Schicht eingetragen: %1\$s", types.joinToString(", ") { "${it.name} ${money(it.bonus.toLong(), t)}" }), style = MaterialTheme.typography.bodySmall) }
    if (pay.allowances.size < ShiftPay.MAX_ALLOWANCES) OutlinedButton({ window.value = "allowance:-1" }, Modifier.testTag("shift-allowance-add")) { Icon(Icons.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(t("Zulage hinzufügen")) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun AllowanceDialog(start: ShiftAllowance?, types: List<ShiftType>, land: PayLand, onDismiss: () -> Unit, onSave: (ShiftAllowance) -> Unit) {
    val t = texts(); val sign = payCurrency(t).getSymbol(t.locale)
    var value by rememberSaveable { mutableStateOf(start ?: ShiftAllowance("", 0)) }
    val valid = runCatching { value.checked() }.isSuccess
    InputDialog(onDismiss, properties = fieldDialogUnless(value != (start ?: ShiftAllowance("", 0))), title = { Text(t(if (start == null) "Zulage hinzufügen" else "Zulage bearbeiten")) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (start == null && value.name.isEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                allowanceIdeas.forEachIndexed { index, (name, unit) -> val label = t(name); AssistChip({ value = value.copy(name = label, unit = unit, tax = if (name == "Erschwerniszulage" && land == PayLand.AT) AllowanceTax.FAVORED else AllowanceTax.NORMAL, types = if (name == "Spätzulage") types.filter { it.id == "S" }.map { it.id } else emptyList()) }, { Text(label) }, Modifier.testTag("shift-allowance-idea-$index")) }
            }
            OutlinedTextField(value.name, { value = value.copy(name = it.take(ShiftAllowance.MAX_NAME)) }, Modifier.fillMaxWidth().testTag("shift-allowance-name"), label = { Text(t("Name")) }, singleLine = true)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AllowanceUnit.entries.forEach { unit -> ChoiceChip(value.unit == unit, { value = value.copy(unit = unit) }, { Text(t(unit.label)) }, Modifier.testTag("shift-allowance-${unit.name}")) }
            }
            AmountField("shift-allowance-amount", t(if (value.unit == AllowanceUnit.PERCENT) "Prozentsatz" else "Betrag"), if (value.unit == AllowanceUnit.PERCENT) "%" else sign, value.amount, 8, Modifier.fillMaxWidth(), most = if (value.unit == AllowanceUnit.PERCENT) ShiftPay.MAX_RATE else ShiftPay.MAX_WAGE) { value = value.copy(amount = it) }
            if (land != PayLand.NONE) {
                Text(t("Steuer"), style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(AllowanceTax.NORMAL to "Normal", AllowanceTax.FAVORED to "Erschwernis", AllowanceTax.FREE to "Steuerfrei").filter { it.first != AllowanceTax.FAVORED || land == PayLand.AT || value.tax == it.first }
                        .forEach { (tax, label) -> ChoiceChip(value.tax == tax, { value = value.copy(tax = tax) }, { Text(t(label)) }, Modifier.testTag("shift-allowance-tax-${tax.name}")) }
                }
                if (land == PayLand.AT) Text(t("Erschwernis: Schmutz-, Erschwernis- und Gefahrenzulagen, steuerfrei zusammen mit Nacht und Sonntag. Normale Schichtzulagen sind steuerpflichtig. „Steuerfrei“ rechnet auch ohne Sozialversicherung, das passt für eine reine Schmutzzulage, wenn dein Lohnzettel sie so zeigt."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (value.unit != AllowanceUnit.MONTH && types.size > 1) {
                Text(t("Gilt für"), style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChoiceChip(value.types.isEmpty(), { value = value.copy(types = emptyList()) }, { Text(t("Alle Schichten")) })
                    types.forEach { type -> ChoiceChip(type.id in value.types, { value = value.copy(types = if (type.id in value.types) value.types - type.id else value.types + type.id) }, { Text(type.name) }, Modifier.testTag("shift-allowance-type-${type.id}")) }
                }
            }
        }
    }, confirmButton = { TextButton({ onSave(value.checked()) }, Modifier.testTag("shift-allowance-save"), enabled = valid) { Text(t("Übernehmen")) } }, dismissButton = { TextButton(onDismiss) { Text(t("Abbrechen")) } })
}

@Composable private fun RaiseDialog(pay: ShiftPay, sign: String, onDismiss: () -> Unit, onSave: (ShiftRaise) -> Unit) {
    val t = texts()
    val first = rememberSaveable { LocalDate.now().plusMonths(1).withDayOfMonth(1).toString() }
    var from by rememberSaveable { mutableStateOf(first) }
    var amount by rememberSaveable { mutableIntStateOf(0) }
    var dating by rememberSaveable { mutableStateOf(false) }
    InputDialog(onDismiss, properties = fieldDialogUnless(from != first || amount > 0), title = { Text(t("Lohnänderung eintragen")) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(t("Gilt ab dem gewählten Tag. Frühere Monate behalten ihren Lohn."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            AssistChip({ dating = true }, { Text(t("Gilt ab %1\$s", LocalDate.parse(from).format(Formats.mediumDate(t.locale)))) }, Modifier.testTag("shift-raise-from"))
            AmountField("shift-raise-amount", t(if (pay.salary > 0) "Monatsgehalt" else "Stundenlohn"), sign, 0, 8, Modifier.fillMaxWidth(), most = ShiftPay.MAX_WAGE) { amount = it }
        }
    }, confirmButton = { TextButton({ onSave(ShiftRaise(from, amount)) }, Modifier.testTag("shift-raise-save"), enabled = amount > 0) { Text(t("Übernehmen")) } }, dismissButton = { TextButton(onDismiss) { Text(t("Abbrechen")) } })
    if (dating) DatePickerDialog(LocalDate.parse(from), { dating = false }) { from = it.toString(); dating = false }
}

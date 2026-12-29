package de.luma.calendar.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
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
import de.luma.calendar.i18n.Texts
import de.luma.calendar.i18n.texts
import de.luma.calendar.model.*
import java.text.NumberFormat
import java.time.LocalTime
import java.util.Currency
import java.util.Locale

internal val ShiftExtraKind.title: String get() = when (this) {
    ShiftExtraKind.NIGHT -> "Nachtzuschlag"
    ShiftExtraKind.SUNDAY -> "Sonntagszuschlag"
    ShiftExtraKind.HOLIDAY -> "Feiertagszuschlag"
}

internal fun payCurrency(context: android.content.Context) = payCurrency(AppLocale.systemLocales(context).firstOrNull()?.country.orEmpty())
internal fun payCurrency(country: String): Currency =
    runCatching { Currency.getInstance(Locale.Builder().setRegion(country).build()) }.getOrNull() ?: Currency.getInstance("EUR")

internal fun hundredths(text: String, digits: Int): Int? =
    if (text.isEmpty()) 0 else Regex("\\d{0,$digits}([.,]\\d{0,2})?").matchEntire(text)?.let { ((text.replace(',', '.').trimEnd('.').toBigDecimalOrNull() ?: java.math.BigDecimal.ZERO) * java.math.BigDecimal(100)).toInt() }

private fun money(value: Long, t: Texts) = NumberFormat.getCurrencyInstance(t.locale).apply { val unit = payCurrency(t.context); currency = unit; unit.defaultFractionDigits.coerceAtLeast(0).let { minimumFractionDigits = it; maximumFractionDigits = it } }.format(value / 100.0)

private fun plain(value: Int, locale: Locale) = if (value == 0) "" else NumberFormat.getNumberInstance(locale).apply { minimumFractionDigits = if (value % 100 == 0) 0 else 2; maximumFractionDigits = 2; isGroupingUsed = false }.format(value / 100.0)

@Composable internal fun paySummary(pay: ShiftPay): String {
    val t = texts()
    return listOfNotNull(pay.night.takeIf { it > 0 }?.let { t("Nacht") to it }, pay.sunday.takeIf { it > 0 }?.let { t("Sonntag") to it }, pay.holiday.takeIf { it > 0 }?.let { t("Feiertag") to it })
        .map { (name, rate) -> "$name ${ShiftExports.percent(rate, t.locale)}" }.plus(listOfNotNull(pay.wage.takeIf { it > 0 }?.let { t("%1\$s pro Stunde", money(it.toLong(), t)) }))
        .joinToString(" · ").ifEmpty { t("Keine") }
}

@Composable internal fun PayRows(pay: ShiftPay, account: ShiftHours) {
    val t = texts()
    val payout = pay.payout(account.total, ShiftMinutes(account.planned, account.night, account.sunday, account.holiday, account.both)) ?: return
    val paid = payout.base != null
    @Composable fun value(number: Long) = if (paid) money(number, t) else t("%1\$s Std.", hours(number.toInt()))
    HorizontalDivider()
    Text(t("Zuschläge und Lohn"), style = MaterialTheme.typography.titleSmall)
    payout.base?.let { HoursRow(t("Grundlohn"), value(it)) }
    payout.extras.forEach { HoursRow("${t(it.kind.title)} ${ShiftExports.percent(it.rate, t.locale)}", value(it.value)) }
    HoursRow(t(if (paid) "Brutto gesamt" else "Zuschläge gesamt"), value(payout.total))
    Text(t("Aus den geplanten Zeiten gerechnet, ohne Pausen, vor Steuern und Abgaben."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun PayFields(pay: ShiftPay, onChange: (ShiftPay) -> Unit) {
    val t = texts(); val context = LocalContext.current
    var picking by rememberSaveable { mutableStateOf<String?>(null) }
    @Composable fun field(tag: String, label: String, unit: String, start: Int, digits: Int, change: (Int) -> ShiftPay) {
        val first = plain(start, t.locale)
        var text by rememberSaveable { mutableStateOf(first) }
        OutlinedTextField(text, { value -> hundredths(value, digits)?.let { number -> text = value; onChange(change(number)) } }, Modifier.width(150.dp).testTag(tag), label = { Text(label) },
            suffix = { Text(unit) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
    }
    Text(t("Nacht kommt zu Sonntag oder Feiertag dazu. Fällt ein Feiertag auf einen Sonntag, zählt nur der höhere Satz. Ohne Stundenlohn erscheinen die Zuschläge in Stunden."),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        field("shift-pay-night", t("Nacht"), "%", pay.night, 3) { pay.copy(night = it) }
        field("shift-pay-sunday", t("Sonntag"), "%", pay.sunday, 3) { pay.copy(sunday = it) }
        field("shift-pay-holiday", t("Feiertag"), "%", pay.holiday, 3) { pay.copy(holiday = it) }
        field("shift-pay-wage", t("Stundenlohn"), payCurrency(t.context).getSymbol(t.locale), pay.wage, 6) { pay.copy(wage = it) }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AssistChip({ picking = "from" }, { Text(t("Nacht ab %1\$s", Formats.timeText(context, t.locale, pay.nightFrom))) }, Modifier.testTag("shift-pay-from"))
        AssistChip({ picking = "to" }, { Text(t("Nacht bis %1\$s", Formats.timeText(context, t.locale, pay.nightTo))) }, Modifier.testTag("shift-pay-to"))
    }
    picking?.let { side ->
        TimeDialog(t("Nachtstunden"), LocalTime.parse(if (side == "from") pay.nightFrom else pay.nightTo), { picking = null }) { time ->
            val next = if (side == "from") pay.copy(nightFrom = time.toString()) else pay.copy(nightTo = time.toString())
            if (next.nightFrom != next.nightTo) onChange(next)
            picking = null
        }
    }
}

package de.luma.calendar.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.unit.dp
import de.luma.calendar.i18n.Texts
import de.luma.calendar.i18n.texts
import de.luma.calendar.model.*

internal val PaySocialColor = Color(0xFF6C7FD8)
internal val PayTaxColor = Color(0xFFCB7434)
internal val PaySpecialColor = Color(0xFFC98A1B)

internal fun less(value: Long, t: Texts) = if (value == 0L) money(0, t) else "−" + money(value, t)
internal fun signedMoney(value: Long, t: Texts) = if (value < 0) "−" + money(-value, t) else money(value, t)
internal fun PayItem.label(t: Texts) = name.ifEmpty { t(kind.title) }

@Composable internal fun landLine(slip: PaySlip): String { val t = texts()
    return if (slip.land == PayLand.NONE) t("eigener Satz") else t(slip.land.title) + ", " + if (slip.known) t("Werte %1\$s", slip.year.toString()) else t(if (slip.month.year < slip.year) "mit den Werten %1\$s, für %2\$s sind keine hinterlegt" else "mit den Werten %1\$s, %2\$s ist noch nicht hinterlegt", slip.year.toString(), slip.month.year.toString()) }

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun NetHead(slip: PaySlip) {
    val t = texts()
    Text(t("Netto, voraussichtlich"), style = MaterialTheme.typography.labelLarge)
    Text(signedMoney(slip.net, t), Modifier.testTag("shift-net"), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
    Text(t("von %1\$s brutto", money(slip.gross, t)) + " · " + landLine(slip), Modifier.testTag("shift-gross"), style = MaterialTheme.typography.bodySmall)
    val parts = listOf(Triple(t("Netto"), slip.net.coerceAtLeast(0), MaterialTheme.colorScheme.primary), Triple(t("Sozialversicherung"), slip.social, PaySocialColor), Triple(t(if (slip.land == PayLand.NONE) "Abzüge" else "Steuer"), slip.tax, PayTaxColor)).filter { it.second > 0 }
    if (parts.size > 1) {
        Row(Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(6.dp)), horizontalArrangement = Arrangement.spacedBy(2.dp)) { parts.forEach { (_, value, color) -> Box(Modifier.weight(value.toFloat()).fillMaxHeight().background(color)) } }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) { parts.forEach { (name, _, color) -> Legend(name, color) } }
    }
}

@Composable internal fun Legend(name: String, color: Color) = Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.padding(end = 6.dp).size(8.dp).background(color, CircleShape)); Text(name, style = MaterialTheme.typography.bodySmall) }

@Composable internal fun PayLine(label: String, value: String, note: String? = null, strong: Boolean = false, tag: String? = null, room: Boolean = false, onClick: (() -> Unit)? = null) {
    Row((if (tag == null) Modifier else Modifier.testTag(tag)).fillMaxWidth().then(if (onClick == null) Modifier else Modifier.clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button, onClick = onClick).heightIn(min = 48.dp)).semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(label, fontWeight = if (strong) FontWeight.SemiBold else null, style = LocalTextStyle.current.copy(hyphens = Hyphens.Auto))
            note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Text(value, fontWeight = FontWeight.SemiBold)
        if (room || onClick != null) Box(Modifier.width(24.dp), contentAlignment = Alignment.CenterEnd) { if (onClick != null) Icon(Icons.Right, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable private fun Head(text: String) = Text(text, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)

@Composable private fun cutNote(cut: PayCut): String? { val t = texts(); return if (cut.rate == 0) null else ShiftExports.percent(cut.rate, t.locale) }

@Composable internal fun CutsCard(slip: PaySlip, onOpen: ((String) -> Unit)? = null) = AccountCard("shift-cuts-card") { Cuts(slip, onOpen) }

@Composable private fun Cuts(slip: PaySlip, onOpen: ((String) -> Unit)?) {
    val t = texts()
    slip.cuts.forEach { cut ->
        val note = if (cut.kind == PayCutKind.TAX && slip.result.free > 0) t("steuerfrei: %1\$s", money(slip.result.free, t)) else cutNote(cut)
        PayLine(t(cut.kind.title), less(cut.value, t), note, tag = "shift-cut-${cut.kind.name}", room = onOpen != null, onClick = if (onOpen != null && cut.kind in slip.result.steps) ({ onOpen(cut.kind.name) }) else null)
    }
    HorizontalDivider()
    PayLine(t(if (slip.exact) "Netto" else "Bleibt vor Steuern"), signedMoney(slip.net, t), strong = true, tag = "shift-slip-net", room = onOpen != null)
}

@Composable internal fun SlipCard(payout: ShiftPayout, slip: PaySlip, onOpen: (String) -> Unit, onItem: (PayItem) -> Unit) {
    val t = texts()
    AccountCard("shift-pay-card") {
        Head(t("Bezüge"))
        payout.base?.let { base -> PayLine(t(if (payout.monthly) "Monatsgehalt" else "Grundlohn"), money(base, t), if (payout.monthly) null else baseSteps(payout, t), tag = "shift-line-base", room = true) }
        val extras = payout.extras.filter { it.value > 0 }
        if (extras.isNotEmpty()) PayLine(t("Zuschläge"), money(extras.sumOf { it.value }, t), extras.joinToString(", ") { t(it.kind.title) }, tag = "shift-line-extras") { onOpen("extras") }
        val named = payout.bonuses.map { t("Schichtzulage %1\$s", it.type.name) to it.value } + payout.allowances.map { it.allowance.name to it.value }
        if (named.isNotEmpty()) PayLine(t("Zulagen"), money(named.sumOf { it.second }, t), named.joinToString(", ") { it.first }, tag = "shift-line-allowances") { onOpen("allowances") }
        if (payout.average > 0) PayLine(t("Durchschnitt für Urlaub und Krankheit"), money(payout.average, t), t("übliche Zuschläge der drei Monate davor"), tag = "shift-line-average", room = true)
        slip.entries.filter { it.item.kind.plus && it.item.kind != PayKind.EXPENSES }.forEach { entry -> PayLine(entry.item.label(t), money(entry.value, t), itemNote(entry, t), tag = "shift-entry-${entry.item.id}") { onItem(entry.item) } }
        if (payout.unrated) Text(t("Für die Zuschläge fehlt ein Stundensatz. Trage ihn oder die Soll-Stunden im Schichtplan ein."), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        HorizontalDivider()
        PayLine(t("Brutto"), money(slip.gross, t), strong = true, tag = "shift-slip-gross", room = true)
        val rest = slip.entries.filter { !it.item.kind.plus || it.item.kind == PayKind.EXPENSES || it.item.kind == PayKind.BENEFIT }
        if (slip.cuts.isNotEmpty() || rest.isNotEmpty()) {
            Head(t("Abzüge"))
            rest.forEach { entry -> val spent = entry.item.kind == PayKind.EXPENSES
                PayLine(if (entry.item.kind == PayKind.BENEFIT) t("Sachbezug, schon erhalten") else entry.item.label(t), if (spent) "+" + money(entry.value, t) else less(entry.value, t), itemNote(entry, t), tag = "shift-rest-${entry.item.id}") { onItem(entry.item) } }
            Cuts(slip, onOpen)
        }
    }
}

internal fun baseSteps(payout: ShiftPayout, t: Texts): String? = payout.parts.joinToString(" + ") { part -> t("%1\$s Std.", ShiftExports.short(part.minutes, t.locale)) + " × " + money(part.rate.toLong(), t) }.ifEmpty { null }

private fun itemNote(entry: PayEntry, t: Texts): String? = when {
    entry.item.kind == PayKind.OVERTIME -> t("%1\$s Std.", ShiftExports.short(entry.item.minutes, t.locale))
    entry.item.every == PayEvery.YEAR -> t("jedes Jahr")
    entry.item.every == PayEvery.MONTH -> t("jeden Monat")
    entry.item.kind == PayKind.EXPENSES -> t("steuerfrei")
    else -> null
}

internal fun stepNote(step: PayStep, t: Texts): String? {
    val args = step.args.map { arg -> when (arg) { is Long -> money(arg, t); is Int -> ShiftExports.percent(arg, t.locale); else -> arg.toString() } }
    return step.note?.let { if (it == "%1\$s") args.single() else t(it, *args.toTypedArray()) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun PayDetails(open: String, payout: ShiftPayout, slip: PaySlip, onSetup: () -> Unit, onDismiss: () -> Unit) {
    val t = texts()
    val kind = PayCutKind.entries.firstOrNull { it.name == open }
    val steps = kind?.let { slip.result.steps[it] }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 24.dp).testTag("shift-details"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(when (open) { "extras" -> t("Zuschläge"); "allowances" -> t("Zulagen"); PayCutKind.TAX.name -> t("So entsteht die Lohnsteuer"); else -> t("So entstehen die Abgaben") }, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
            if (steps != null) steps.forEach { step ->
                if (step.strong) HorizontalDivider()
                PayLine(t(step.title), signedMoney(step.value, t), stepNote(step, t), step.strong)
            } else PayLines(payout, open == "extras")
            FlowEnd { TextButton({ onDismiss(); onSetup() }, Modifier.testTag("shift-details-setup")) { Text(t("Angaben ändern")) }; TextButton(onDismiss) { Text(t("Schließen")) } }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun FlowEnd(content: @Composable () -> Unit) = FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { content() }

@Composable internal fun PayLines(payout: ShiftPayout, extras: Boolean) {
    val t = texts()
    @Composable fun hoursText(minutes: Int) = t("%1\$s Std.", hours(minutes))
    if (extras) payout.extras.filter { it.minutes > 0 }.forEach { PayLine("${t(it.kind.title)} ${ShiftExports.percent(it.rate, t.locale)}", money(it.value, t), hoursText(it.minutes)) }
    else {
        payout.bonuses.forEach { PayLine(t("Schichtzulage %1\$s", it.type.name), money(it.value, t), "${it.count} × ${money(it.type.bonus.toLong(), t)}") }
        payout.allowances.forEach { sum -> PayLine(sum.allowance.name, money(sum.value, t), allowanceNote(sum)) }
    }
}

@Composable internal fun allowanceNote(sum: ShiftAllowanceSum): String { val t = texts()
    return when (sum.allowance.unit) {
        AllowanceUnit.MONTH -> t("%1\$s pro Monat", money(sum.allowance.amount.toLong(), t))
        AllowanceUnit.SHIFT -> "${sum.count} × ${money(sum.allowance.amount.toLong(), t)}"
        AllowanceUnit.HOUR -> t("%1\$s Std.", hours(sum.count)) + " × " + money(sum.allowance.amount.toLong(), t)
        AllowanceUnit.PERCENT -> t("%1\$s Std.", hours(sum.count)) + " · " + ShiftExports.percent(sum.allowance.amount, t.locale)
    }
}

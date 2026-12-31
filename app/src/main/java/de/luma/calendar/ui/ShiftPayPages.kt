package de.luma.calendar.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.luma.calendar.i18n.Formats
import de.luma.calendar.i18n.texts
import de.luma.calendar.model.*
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kotlin.math.abs

@Composable internal fun PayPage(title: String, subtitle: String?, tag: String, onBack: () -> Unit, close: Boolean = false, action: (@Composable () -> Unit)? = null, bottom: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val t = texts()
    BackHandler(onBack = onBack)
    Column(Modifier.fillMaxSize().imePadding()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack) { Icon(if (close) Icons.Close else Icons.Back, t(if (close) "Abbrechen" else "Zurück")) }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
            action?.invoke()
        }
        Column(Modifier.align(Alignment.CenterHorizontally).widthIn(max = 720.dp).fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 40.dp).testTag(tag), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
        bottom?.let { Surface(color = MaterialTheme.colorScheme.surfaceContainer) { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Box(Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) { it() } } } }
    }
}

@Composable private fun Title(text: String) = Text(text, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall)
@Composable private fun Faint(text: String, tag: String? = null) = Text(text, if (tag == null) Modifier else Modifier.testTag(tag), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

internal fun holidayGap(plan: ShiftPlan, month: YearMonth, holidays: Set<LocalDate>) = ShiftPayroll.range(month, plan.pay.cut).let { (first, last) -> ShiftWork.holidayGap(plan, first, last, holidays) }

@Composable internal fun HolidayNote() = Text(texts()("Für diesen Zeitraum sind keine Feiertage geladen, der Feiertagszuschlag fehlt deshalb. Einschalten oder laden: Einstellungen, Feiertage & Ferien."), Modifier.testTag("shift-holiday-gap"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)

@Composable private fun rememberPlanDraft(start: ShiftPlan) = rememberSaveable(stateSaver = Saver<ShiftPlan, ShiftPlan>({ it.copy(overrides = emptyMap(), records = emptyMap()) }, { it.copy(overrides = start.overrides, records = start.records) })) { mutableStateOf(start) }

@Composable private fun <T> rememberCounted(key: List<Any?>, count: () -> T): T? = produceState<T?>(null, key) { value = background { runCatching(count).getOrNull() } }.value

internal enum class PayQuestion(val title: String, val note: String) {
    TARGET("Soll-Stunden", "daraus entstehen Differenz, Stundensatz und Urlaubsgeld"),
    NET("Angaben für dein Netto", "damit Steuern und Abgaben zu dir passen"),
    BONUS("Urlaubs- und Weihnachtsgeld", "fehlt im Jahresnetto"),
    AVERAGE("Urlaub und Krankheit", "Zahlt der Betrieb dafür auch den Durchschnitt der Zuschläge?")
}

internal fun bonusLeft(pay: ShiftPay): PayKind? = listOf(PayKind.CHRISTMAS, PayKind.HOLIDAY).firstOrNull { kind -> pay.items.none { it.kind == kind } }

internal fun payQuestions(plan: ShiftPlan): List<PayQuestion> = with(plan.pay) {
    if (!paid) emptyList() else PayQuestion.entries.filter { q -> q.name.lowercase() !in settled && when (q) {
        PayQuestion.TARGET -> plan.target == 0
        PayQuestion.NET -> tax.copy(land = null) == PayTax() && tax.land != PayLand.NONE
        PayQuestion.BONUS -> bonusLeft(this) != null
        PayQuestion.AVERAGE -> !average && plan.types.any { it.credit } && (listOf(night, deep, saturday, sunday, holiday).any { it > 0 } || plan.types.any { it.bonus > 0 })
    } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun PaySetupPage(plan: ShiftPlan, month: YearMonth, holidays: Set<LocalDate>, busy: Boolean, onBack: () -> Unit, onSpecial: (ShiftPlan) -> Unit, ask: Boolean = false, onSave: (ShiftPlan) -> Unit) {
    val t = texts()
    var draft by rememberPlanDraft(plan)
    var mode by rememberSaveable { mutableStateOf(payMode(plan.pay)) }
    var open by rememberSaveable { mutableStateOf("") }
    var discard by rememberSaveable { mutableStateOf(false) }
    var guiding by rememberSaveable { mutableStateOf(false) }
    val kept = rememberKeptPay()
    val window = rememberSaveable { mutableStateOf<String?>(null) }
    fun pay(value: ShiftPay) { draft = draft.copy(pay = value) }
    fun settle(question: PayQuestion, value: ShiftPay = draft.pay) = pay(value.copy(settled = (value.settled + question.name.lowercase()).distinct()))
    fun toggle(key: String) { open = if (open == key) "" else key }
    val problem = runCatching { draft.checked() }.exceptionOrNull()?.message
    val landed = rememberLanded(draft)
    val slip = rememberCounted(listOf(landed, month, holidays)) { ShiftWork.month(landed.checked(), month, holidays).slip }
    val finished = if (draft.pay.paid) draft.copy(pay = draft.pay.copy(settled = (draft.pay.settled + "net").distinct())) else draft
    fun leave() { if (draft.copy(pay = draft.pay.basedOn(plan.pay)) != plan) discard = true else onBack() }
    val low = LocalConfiguration.current.screenHeightDp < 480
    val result: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(if (low) Modifier.widthIn(max = 260.dp) else Modifier.weight(1f)) {
                if (problem != null) Text(t(problem), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                else {
                    Text(if (slip?.exact == true) t("Netto, %1\$s", shiftPeriodTitle(draft, month)) else t("Brutto, %1\$s", shiftPeriodTitle(draft, month)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(slip?.let { signedMoney(if (it.exact) it.net else it.gross, t) } ?: "–", Modifier.testTag("shift-setup-net"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                }
            }
            Button({ onSave(finished) }, Modifier.padding(end = if (low) 12.dp else 0.dp).testTag("shift-setup-save"), enabled = problem == null && !busy) { Text(t("Fertig")) }
        }
    }
    if (guiding) return ShiftPayGuide(draft, holidays, kept.value, { guiding = false }) { done, held -> draft = done; kept.value = held; mode = payMode(done.pay); guiding = false }
    val questions = payQuestions(landed); val asked = remember { BringIntoViewRequester() }
    LaunchedEffect(Unit) { if (ask) { withFrameNanos { }; asked.bringIntoView() } }
    PayPage(t("Lohn einrichten"), plan.name, "shift-setup", ::leave, close = true, action = if (low) result else null, bottom = if (low) null else result) {
        FilledTonalButton({ guiding = true }, Modifier.fillMaxWidth().testTag("shift-pay-guide")) { Icon(Icons.Info, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(t("Hilfe beim Ausfüllen")) }
        if (draft.rewritesPast(plan, rememberToday())) Faint(t(PAST_HINT), "shift-past")
        if (holidayGap(draft, month, holidays)) HolidayNote()
        AccountCard("shift-setup-pay") {
            Title(t("Bezahlung"))
            WageFields(draft, mode, kept, window, { mode = it }, ::pay)
            TargetFields(draft) { draft = it }
        }
        if (mode != PayMode.HOURS) AccountCard("shift-setup-net-fields") { Title(t("Für dein Netto")); NetFields(draft, window, ::pay) }
        if (questions.isNotEmpty()) Box(Modifier.bringIntoViewRequester(asked)) { AccountCard("shift-setup-questions") {
            Title(t.plural("Noch %1\$s Angaben offen", questions.size))
            questions.forEach { question ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Info, null, Modifier.padding(top = 2.dp).size(18.dp), tint = PaySpecialColor)
                    Column(Modifier.weight(1f)) {
                        Text(t(question.title)); Faint(t(question.note))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            when (question) {
                                PayQuestion.BONUS -> { TextButton({ onSpecial(finished) }, Modifier.testTag("shift-ask-bonus-yes"), enabled = problem == null && !busy) { Text(t("Eintragen")) }; TextButton({ settle(question) }, Modifier.testTag("shift-ask-bonus-no")) { Text(t("Bekomme ich nicht")) } }
                                PayQuestion.AVERAGE -> { TextButton({ settle(question, draft.pay.copy(average = true)) }, Modifier.testTag("shift-ask-average-yes")) { Text(t("Ja")) }; TextButton({ settle(question) }, Modifier.testTag("shift-ask-average-no")) { Text(t("Nein")) } }
                                PayQuestion.NET -> TextButton({ settle(question) }, Modifier.testTag("shift-ask-net")) { Text(t("Passt so")) }
                                PayQuestion.TARGET -> TextButton({ settle(question) }, Modifier.testTag("shift-ask-target")) { Text(t("Gibt es nicht")) }
                            }
                        }
                    }
                }
            }
        } }
        FoldCard(t("Zuschläge"), paySummary(draft.pay.copy(wage = 0, salary = 0)), open == "extras", "shift-setup-extras", { toggle("extras") }) { SurchargeFields(draft.pay, window, ::pay) }
        if (mode != PayMode.HOURS) {
            FoldCard(t("Zulagen"), (draft.pay.allowances.map { it.name } + draft.types.filter { it.bonus > 0 }.map { it.name }).joinToString(" · ").ifEmpty { t("Keine") }, open == "allowances", "shift-setup-allowances", { toggle("allowances") }) { AllowanceFields(draft, window, onChange = ::pay) }
            FoldCard(t("Überstunden, Urlaub, Krankheit"), t(if (draft.pay.banked) "Zeitausgleich" else "Auszahlen") + " · " + t(if (draft.pay.average) "mit Durchschnitt" else "ohne Durchschnitt"), open == "leave", "shift-setup-leave", { toggle("leave") }) { key(draft.pay.average) { LeaveFields(draft, ::pay) } }
        }
        FoldCard(t("Abrechnung"), if (draft.pay.cut == 1) t("1. bis Monatsende") else t("%1\$s. bis %2\$s.", draft.pay.cut, draft.pay.cut - 1), open == "billing", "shift-setup-billing", { toggle("billing") }) { BillingFields(draft.pay, ::pay) }
        Faint(t("Alles wird auf dem Gerät gerechnet. Verbindlich ist die Abrechnung deines Betriebs."))
    }
    PayWindows(draft, window, ::pay)
    if (discard) DiscardChangesDialog({ discard = false; onBack() }, { discard = false })
}

internal data class PayFlow(val label: String, val value: Long)

internal fun flows(before: PaySlip?, after: PaySlip): List<PayFlow> {
    fun cut(slip: PaySlip?, kind: PayCutKind) = slip?.cuts?.filter { it.kind == kind }?.sumOf { it.value } ?: 0
    return (after.cuts + before?.cuts.orEmpty()).map { it.kind }.distinct().sorted().map { PayFlow(it.title, cut(before, it) - cut(after, it)) }.filter { it.value != 0L }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun PayEntryPage(plan: ShiftPlan, month: YearMonth, start: PayItem?, first: PayKind, holidays: Set<LocalDate>, busy: Boolean, onBack: () -> Unit, onSave: ((ShiftPay) -> ShiftPay) -> Unit) {
    val t = texts(); val pay = plan.pay; val sign = payCurrency(t).getSymbol(t.locale)
    fun usualMonth(kind: PayKind) = when (kind) { PayKind.CHRISTMAS -> month.withMonth(11); PayKind.HOLIDAY -> month.withMonth(6); else -> month }
    val fresh = PayItem((pay.items.maxOfOrNull { it.id } ?: 0) + 1, first, month.toString(), every = if (first.automatic) PayEvery.YEAR else PayEvery.ONCE)
    var item by rememberSaveable { mutableStateOf(start ?: fresh) }
    var chosen by rememberSaveable { mutableStateOf((if (start == null) usualMonth(first) else month).toString()) }
    val at = YearMonth.parse(chosen)
    var discard by rememberSaveable { mutableStateOf(false) }
    val landed = rememberLanded(plan)
    val usual = remember(landed, at) { PaySlips.usual(landed, at) }
    val rated = item.kind != PayKind.OVERTIME || pay.hourly(ShiftPayroll.range(at, pay.cut).second, plan.target, plan.weekly) > 0
    val valid = runCatching { item.checked() }.isSuccess && rated && !(item.amount == 0 && item.kind.automatic && usual == 0L)
    val older = start != null && start.every != PayEvery.ONCE && YearMonth.parse(start.month) < month
    val split = older && (start != item || at != month)
    val apart = start != null && start.every != PayEvery.ONCE && item.every == PayEvery.ONCE
    val origin = start?.let { own -> pay.items.firstOrNull(own::exception) }
    val moved = if ((origin ?: start)?.every == PayEvery.YEAR && item.every == PayEvery.YEAR) ChronoUnit.MONTHS.between(month, at) % 12 else 0L
    fun shifted(value: String) = minOf(YearMonth.parse(value).plusMonths(moved), YearMonth.of(2100, 12)).toString()
    val past = origin?.until?.let { month.toString() > it } == true
    val until = item.until?.takeIf { item.every != PayEvery.ONCE && !past }?.let { if (item.every == PayEvery.YEAR) maxOf(shifted(it), chosen) else it.takeIf { end -> end >= chosen } }
    val taken = (origin ?: start)?.takeIf { it.every != PayEvery.ONCE }?.let { own -> pay.items.filter { it.id != own.id && it.kind == own.kind && it.name == own.name }.mapNotNull { it.last }.filter { it < own.month }.maxOrNull() }
    fun fits(every: PayEvery) = every == PayEvery.ONCE || (taken == null || chosen > taken) && !(every == PayEvery.MONTH && (if (origin == null) item.until else origin.until)?.let { chosen > it } == true)
    fun landing(every: PayEvery): YearMonth = if (every == PayEvery.ONCE || taken == null || month.toString() > taken) month else if (every == PayEvery.YEAR) generateSequence(month) { it.plusYears(1) }.first { it.toString() > taken } else YearMonth.parse(taken).plusMonths(1)
    fun ended(value: PayItem) = value.copy(until = month.minusMonths(1).toString())
    fun saved(pay: ShiftPay): ShiftPay {
        val rest = pay.items.filter { it.id != start?.id }; val next = (pay.items.maxOfOrNull { it.id } ?: 0) + 1
        if (older && !split) return pay
        if (apart) return pay.copy(items = rest + start!!.without(month) + item.copy(id = next, month = month.toString(), of = start.id).checked())
        val replaced = if (item.every != PayEvery.ONCE) rest.firstOrNull { start?.exception(it) == true } else null
        val from = at.minusMonths(moved).toString()
        val value = item.copy(month = chosen, until = until, skip = (replaced?.skip.orEmpty().filter { it >= from && it != start!!.month } + item.skip).filter { gap -> gap != from || (replaced ?: start)?.let { series -> rest.any { it.exception(series) && it.month == gap } } == true }.map(::shifted)).checked()
        if (split) return pay.copy(items = rest.map { if (it.exception(start!!) && it.month >= month.toString()) it.copy(month = shifted(it.month), of = next) else it } + ended(start!!) + value.copy(id = next))
        if (start == null) return pay.copy(items = rest + value.copy(id = next))
        val others = rest.mapNotNull {
            if (it === replaced) (if (it.month < from) it.copy(until = listOfNotNull(it.until, YearMonth.parse(from).minusMonths(1).toString()).min(), skip = it.skip - start.month) else null)
            else if (replaced != null && it.exception(replaced) && it.month >= from) it.copy(month = shifted(it.month), of = value.id)
            else if (it.exception(start)) it.copy(month = shifted(it.month))
            else it
        }
        return pay.copy(items = others + value)
    }
    var deleting by rememberSaveable { mutableStateOf(false) }
    val slips = rememberCounted(listOf(landed, item, at, holidays)) {
        val before = landed.copy(pay = landed.pay.copy(items = landed.pay.items.mapNotNull { if (origin != null && it.id == origin.id && item.every != PayEvery.ONCE) null else if (it.id != start?.id) it else if (apart) it.without(month) else if (older) ended(it) else null }))
        ShiftWork.month(before, at, holidays).slip to ShiftWork.month(before.copy(pay = before.pay.copy(items = before.pay.items + item.checked().copy(id = 100_000, month = chosen, until = null, skip = emptyList()))), at, holidays).slip
    }
    fun leave() { if (item != (start ?: fresh) || at != (if (start == null) usualMonth(item.kind) else month)) discard = true else onBack() }
    PayPage(t(if (start == null) "Eintragen" else "Eintrag bearbeiten"), shiftPeriodTitle(plan, month), "shift-entry", ::leave, close = true, action = { Button({ onSave(::saved) }, Modifier.padding(end = 12.dp).testTag("shift-entry-save"), enabled = valid && !busy) { Text(t("Speichern")) } }) {
        AccountCard("shift-entry-kind") {
            listOf(true to "Dazu", false to "Weg").forEach { (plus, label) ->
                Title(t(label))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PayKind.entries.filter { it.plus == plus }.forEach { kind -> ChoiceChip(item.kind == kind, { if (start == null && kind != item.kind) chosen = usualMonth(kind).toString(); item = item.copy(kind = kind, amount = if (kind == PayKind.OVERTIME) 0 else item.amount, minutes = if (kind == PayKind.OVERTIME) item.minutes else 0,
                        every = if (start != null || kind == item.kind) item.every else if (kind.automatic) PayEvery.YEAR else if (kind in listOf(PayKind.UNION, PayKind.COUNCIL, PayKind.BENEFIT)) PayEvery.MONTH else PayEvery.ONCE) }, { Text(t(kind.title)) }, Modifier.testTag("shift-entry-${kind.name}")) }
                }
            }
        }
        AccountCard("shift-entry-fields") {
            if (item.kind == PayKind.OVERTIME) HoursField("shift-entry-hours", t("Stunden"), item.minutes.takeIf { it > 0 }) { item = item.copy(minutes = it ?: 0) }
            else AmountField("shift-entry-amount", if (item.kind.plus && item.kind != PayKind.EXPENSES) t("%1\$s brutto", t(item.kind.title)) else t(item.kind.title), sign, item.amount, 8, Modifier.fillMaxWidth(), most = ShiftPay.MAX_WAGE,
                hint = if (item.kind.automatic) (if (usual > 0) t("Leer: ein Monatslohn, derzeit %1\$s", money(usual, t)) else t("Trage einen Betrag ein oder die Soll-Stunden im Schichtplan.")) else null) { item = item.copy(amount = it) }
            hintOf(item.kind)?.let { Faint(t(it)) }
            if (!rated) Text(t("Dafür fehlt ein Stundensatz. Trage ihn oder die Soll-Stunden unter „Lohn einrichten“ ein."), Modifier.testTag("shift-entry-unrated"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            OutlinedTextField(item.name, { item = item.copy(name = it.take(PayItem.MAX_NAME)) }, Modifier.fillMaxWidth().testTag("shift-entry-name"), label = { Text(t("Eigener Name (freiwillig)")) }, singleLine = true)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(PayEvery.ONCE to t("Nur dieser Monat"), PayEvery.YEAR to t("Jedes Jahr im %1\$s", at.atDay(1).format(Formats.pattern(t.locale, "LLLL"))), PayEvery.MONTH to t("Jeden Monat")).forEach { (every, label) -> ChoiceChip(item.every == every, { if (older && every != PayEvery.YEAR || start != null && start.every != PayEvery.ONCE && every == PayEvery.ONCE || !fits(every)) chosen = landing(every).toString(); item = item.copy(every = every, until = if (origin == null) item.until else origin.until.takeIf { every != PayEvery.ONCE }) }, { Text(label) }, Modifier.testTag("shift-entry-${every.name}")) }
            }
            if (!apart && (!older || item.every == PayEvery.YEAR)) Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text(t(if (item.every == PayEvery.ONCE) "Ausgezahlt im" else "Zum ersten Mal im")); Text(shiftPeriodTitle(plan, if (older && !split) YearMonth.parse(start!!.month) else at), Modifier.testTag("shift-entry-month"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary) }
                IconButton({ chosen = at.minusMonths(1).toString() }, Modifier.testTag("shift-entry-earlier"), enabled = at.year > 1900 && !(older && at <= month) && (taken == null || item.every == PayEvery.ONCE || at.minusMonths(1).toString() > taken)) { Icon(Icons.Left, t("Vorheriger Monat")) }
                IconButton({ chosen = at.plusMonths(1).toString() }, Modifier.testTag("shift-entry-later"), enabled = at.year < 2100 && !(item.every == PayEvery.MONTH && until != null && at.toString() >= until)) { Icon(Icons.Right, t("Nächster Monat")) }
            }
            until?.takeIf { !apart }?.let { Faint(t("Endet mit %1\$s.", shiftPeriodTitle(plan, YearMonth.parse(it)))) }
            if (split || apart) Faint(t(if (apart) "Nur dieser Monat wird anders. Davor und danach bleibt der Eintrag, wie er ist." else "Gilt ab diesem Monat. Frühere Monate bleiben, wie sie sind."))
        }
        val after = slips?.second
        if (after != null && valid) AccountCard("shift-entry-effect") {
            val before = slips.first; val change = after.net - (before?.net ?: 0)
            PayLine(item.label(t), signedMoney((if (item.kind.plus) 1 else -1) * PaySlips.value(landed, at, item), t))
            flows(before, after).forEach { PayLine(t(it.label), signedMoney(it.value, t)) }
            if (item.kind == PayKind.BENEFIT) PayLine(t("Sachbezug, schon erhalten"), signedMoney(-PaySlips.value(landed, at, item), t))
            HorizontalDivider()
            PayLine(t(if (change >= 0) "Kommt netto dazu" else "Fehlt netto"), signedMoney(change, t), strong = true, tag = "shift-entry-net")
        }
        if (start != null) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            fun without(pay: ShiftPay, more: List<PayItem> = emptyList(), from: String = "") = pay.copy(items = pay.items.filter { it.id != start.id && !(it.month >= from && it.exception(start)) } + more)
            if (older) TextButton({ onSave { without(it, listOf(ended(start)), month.toString()) } }, Modifier.testTag("shift-entry-stop"), enabled = !busy) { Text(t("Ab diesem Monat beenden")) }
            if (deleting) AskDialog(t("In allen Monaten löschen?"), t("Auch frühere Monate rechnen dann ohne diesen Eintrag. Mit „Ab diesem Monat beenden“ bleiben sie, wie sie sind."), t("Löschen"), { deleting = false }, !busy) { onSave { without(it) } }
            TextButton({ if (older) deleting = true else onSave { without(it) } }, Modifier.testTag("shift-entry-delete"), enabled = !busy) { Text(t("Eintrag löschen"), color = MaterialTheme.colorScheme.error) }
        }
    }
    if (discard) DiscardChangesDialog({ discard = false; onBack() }, { discard = false })
}

private fun hintOf(kind: PayKind): String? = when (kind) {
    PayKind.OVERTIME -> "Zahlt Stunden vom Stundenkonto aus. Das Konto wird um diese Stunden kleiner."
    PayKind.EXPENSES -> "Steuerfrei und ohne Abgaben, etwa Taggeld oder Kilometergeld."
    PayKind.BENEFIT -> "Der Wert erhöht Steuern und Abgaben, ausgezahlt wird er nicht."
    PayKind.UNION -> "In Österreich senkt der Beitrag die Lohnsteuer."
    PayKind.SEIZURE -> "Trage den Betrag vom Lohnzettel ein, die App rechnet ihn nicht aus."
    else -> null
}

@Composable private fun HoursField(tag: String, label: String, start: Int?, change: (Int?) -> Unit) {
    val first = start?.let { ShiftExports.short(it, texts().locale) }.orEmpty()
    var text by rememberSaveable { mutableStateOf(first) }
    OutlinedTextField(text, { value -> hundredths(value, 3)?.let { number -> text = value; change(if (value.isEmpty()) null else ShiftPay.rounded(number * 60L, 100).toInt()) } }, Modifier.width(150.dp).testTag(tag), label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) }, suffix = { Text(texts()("Std.")) },
        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
}

internal sealed interface PayCause {
    data class Shift(val date: LocalDate, val minutes: Int) : PayCause
    data class Line(val label: String, val kind: ShiftExtraKind?, val value: Long) : PayCause
    data object Settings : PayCause
    data class Constant(val value: Long) : PayCause
}

internal object PayCheck {
    fun causes(hours: ShiftHours, slip: PaySlip, sheet: PaySheet): List<PayCause> {
        val payout = hours.payout ?: return emptyList(); val out = ArrayList<PayCause>()
        val minutes = sheet.minutes?.let { it - hours.total } ?: 0
        if (minutes != 0) hours.period?.days?.filter { it.day.timed || it.day.extra != null }?.firstOrNull { row -> val apart = row.day.paid - (row.day.type?.paid ?: 0); if (minutes < 0) listOf(row.minutes.overtime, row.minutes.worked, apart).any { it == -minutes } else apart == -minutes }?.let { out += PayCause.Shift(it.day.date, minutes) }
        val gross = sheet.gross?.let { it - slip.gross } ?: 0
        if (gross < -1 && out.isEmpty()) {
            val lines = payout.extras.map { PayCause.Line("", it.kind, it.value) } + payout.bonuses.map { PayCause.Line(it.type.name, null, it.value) } + payout.allowances.map { PayCause.Line(it.allowance.name, null, it.value) } + slip.entries.filter { it.item.kind.plus && it.item.kind != PayKind.EXPENSES }.map { PayCause.Line(it.item.name.ifEmpty { it.item.kind.title }, null, it.value) }
            lines.filter { it.value > 0 }.firstOrNull { abs(it.value + gross) <= 2 }?.let { out += it }
        }
        val social = sheet.social?.let { it - slip.social } ?: 0; val tax = sheet.tax?.let { it - slip.tax } ?: 0
        if (sheet.gross != null && abs(gross) <= 1 && (abs(social) > 2 || abs(tax) > 2) && slip.land != PayLand.NONE) out += PayCause.Settings
        val rest = sheet.net?.let { net -> net - slip.net - gross + social + tax } ?: 0
        if (abs(rest) > 2 && slip.land != PayLand.NONE && sheet.gross != null && sheet.social != null && sheet.tax != null) out += PayCause.Constant(rest)
        return out
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun PayWaitPage(subtitle: String, onBack: () -> Unit) = PayPage(texts()("Mit Lohnzettel prüfen"), subtitle, "shift-check-wait", onBack) { Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }

@Composable internal fun PayCheckPage(holidays: Set<LocalDate>, plan: ShiftPlan, hours: ShiftHours, busy: Boolean, onBack: () -> Unit, onDay: (LocalDate) -> Unit, onSetup: () -> Unit, onSave: ((ShiftPay) -> ShiftPay, Boolean) -> Unit) {
    val t = texts(); val slip = hours.slip ?: return; val key = hours.month.toString()
    val start = plan.pay.slips[key] ?: PaySheet()
    var sheet by rememberSaveable { mutableStateOf(start) }
    var discard by rememberSaveable { mutableStateOf(false) }
    fun kept(pay: ShiftPay) = pay.copy(slips = if (sheet.empty) pay.slips - key else pay.slips + (key to sheet))
    val sign = payCurrency(t).getSymbol(t.locale)
    fun leave() { if (sheet != start) discard = true else onBack() }
    PayPage(t("Mit Lohnzettel prüfen"), shiftPeriodTitle(plan, hours.month), "shift-check", ::leave, action = { Button({ onSave(::kept, true) }, Modifier.padding(end = 12.dp).testTag("shift-check-save"), enabled = sheet != start && !busy) { Text(t("Speichern")) } }) {
        if (holidayGap(plan, hours.month, holidays)) HolidayNote()
        AccountCard("shift-check-fields") {
            Faint(t("Trage nur ein, was du prüfen willst. Die Werte bleiben auf dem Gerät."))
            @Composable fun row(label: String, app: String, difference: String?, right: Boolean, field: @Composable () -> Unit) = FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).widthIn(min = 110.dp)) {
                    Text(label, fontWeight = FontWeight.SemiBold)
                    Faint(t("App: %1\$s", app))
                    difference?.let { Text(it, Modifier.testTag("shift-difference"), style = MaterialTheme.typography.bodySmall, color = if (right) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold) }
                }
                field()
            }
            val fits = t("stimmt überein")
            row(t("Stunden"), t("%1\$s Std.", hours(hours.total)), sheet.minutes?.let { if (it == hours.total) fits else t("%1\$s Std.", signed(it - hours.total)) }, sheet.minutes == hours.total) { HoursField("shift-check-hours", t("Lohnzettel"), sheet.minutes) { sheet = sheet.copy(minutes = it) } }
            @Composable fun amount(tag: String, label: String, app: Long, value: Int?, change: (Int?) -> Unit) = row(label, signedMoney(app, t), value?.let { if (abs(it - app) <= 1) fits else (if (it > app) "+" else "") + signedMoney(it - app, t) }, value != null && abs(value - app) <= 1) {
                AmountField(tag, t("Lohnzettel"), sign, value ?: 0, 8, most = ShiftPay.MAX_WAGE, zero = value == 0, onEmpty = { change(null) }) { change(it) } }
            amount("shift-check-gross", t("Brutto"), slip.gross, sheet.gross) { sheet = sheet.copy(gross = it) }
            if (slip.land != PayLand.NONE) {
                amount("shift-check-social", t("Sozialversicherung"), slip.social, sheet.social) { sheet = sheet.copy(social = it) }
                amount("shift-check-tax", t("Steuer"), slip.tax, sheet.tax) { sheet = sheet.copy(tax = it) }
            }
            amount("shift-check-net", t("Netto"), slip.net, sheet.net) { sheet = sheet.copy(net = it) }
        }
        val causes = remember(hours, sheet) { PayCheck.causes(hours, slip, sheet) }
        val different = listOf(sheet.gross to slip.gross, sheet.social to slip.social, sheet.tax to slip.tax, sheet.net to slip.net).any { (a, b) -> a != null && abs(a - b) > 1 } || sheet.minutes != null && sheet.minutes != hours.total
        if (!sheet.empty) AccountCard("shift-check-causes") {
            Title(t(if (different) "Mögliche Ursache" else "Alles passt"))
            if (!different) Faint(t("Deine Angaben stimmen mit dem Lohnzettel überein."))
            else if (causes.isEmpty()) Faint(t("Oft liegt es an Zuschlägen vom Vormonat, an Nachzahlungen oder an Stunden, die nicht im Schichtplan stehen."))
            causes.forEach { cause ->
                when (cause) {
                    is PayCause.Shift -> { Text(if (cause.minutes < 0) t("%1\$s Std. am %2\$s fehlen auf dem Lohnzettel.", hours(-cause.minutes), cause.date.format(Formats.mediumDate(t.locale))) else t("%1\$s Std. am %2\$s fehlen im Schichtplan.", hours(cause.minutes), cause.date.format(Formats.mediumDate(t.locale))))
                        TextButton({ onDay(cause.date) }, Modifier.testTag("shift-check-day")) { Text(t("Schicht ansehen")) } }
                    is PayCause.Line -> Text(t("%1\$s (%2\$s) fehlt auf dem Lohnzettel. Manche Betriebe zahlen Zuschläge erst im nächsten Monat.", cause.kind?.let { t(it.title) } ?: t(cause.label), money(cause.value, t)))
                    PayCause.Settings -> { Text(t("Das Brutto passt, die Abzüge nicht. Prüfe deine Angaben für das Netto.")); TextButton({ if (sheet != start) onSave(::kept, false); onSetup() }, Modifier.testTag("shift-check-setup")) { Text(t("Angaben ändern")) } }
                    is PayCause.Constant -> {
                        Text(t(if (cause.value < 0) "%1\$s werden zusätzlich abgezogen, etwa eine Umlage oder Kantine." else "%1\$s kommen steuerfrei dazu, etwa Spesen.", money(abs(cause.value), t)))
                        TextButton({
                            fun item(id: Int) = PayItem(id, if (cause.value < 0) PayKind.OTHER else PayKind.EXPENSES, key, abs(cause.value).coerceAtMost(ShiftPay.MAX_WAGE.toLong()).toInt(), PayEvery.MONTH, name = t("Ausgleich"))
                            onSave({ now -> val added = item((now.items.maxOfOrNull { it.id } ?: 0) + 1); kept(if (now.items.any { it !in plan.pay.items && it.copy(id = added.id) == added }) now else now.copy(items = now.items + added)) }, false)
                        }, Modifier.testTag("shift-check-keep"), enabled = !busy && !hours.stale) { Text(t("Ab jetzt jeden Monat mitrechnen")) }
                    }
                }
            }
        }
    }
    if (discard) DiscardChangesDialog({ discard = false; onBack() }, { discard = false })
}

private enum class WhatIf(val label: String) { SHIFT("Zusatzschicht"), RAISE("Mehr Lohn"), PART("Teilzeit") }

internal fun ShiftPay.raised(rate: Int) = copy(wage = raisedBy(wage, rate), salary = raisedBy(salary, rate), raises = raises.map { it.copy(amount = raisedBy(it.amount, rate)) })
private fun raisedBy(value: Int, rate: Int) = ShiftPay.rounded(value.toLong() * (10_000 + rate), 10_000).coerceAtMost(ShiftPay.MAX_WAGE.toLong()).toInt()

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun PayWhatIfPage(plan: ShiftPlan, month: YearMonth, holidays: Set<LocalDate>, today: LocalDate, onBack: () -> Unit) {
    val t = texts()
    var kind by rememberSaveable { mutableStateOf(WhatIf.SHIFT) }
    val work = plan.types.filter { it.minutes > 0 }
    var chosen by rememberSaveable { mutableStateOf(work.lastOrNull()?.id.orEmpty()) }
    var rate by rememberSaveable { mutableIntStateOf(300) }
    var share by rememberSaveable { mutableIntStateOf(80) }
    val day = remember(plan, month, today) { PaySlips.extraDay(plan, month, today) }
    val result = rememberCounted(listOf(plan, month, holidays, kind, chosen, rate, share)) {
        val before = ShiftWork.month(plan, month, holidays)
        val after = when (kind) {
            WhatIf.SHIFT -> day?.takeIf { chosen.isNotEmpty() }?.let { ShiftWork.month(plan.withDays(it, it, chosen), month, holidays) }
            WhatIf.RAISE -> ShiftWork.month(plan.copy(pay = plan.pay.raised(rate)), month, holidays)
            WhatIf.PART -> ShiftWork.month(plan, month, holidays, scale = share)
        }
        Triple(kind, before, after)
    }?.takeIf { it.first == kind }
    PayPage(t("Was wäre, wenn …"), shiftPeriodTitle(plan, month), "shift-whatif", onBack) {
        if (holidayGap(plan, month, holidays)) HolidayNote()
        SwitchRow(WhatIf.entries, kind, { t(it.label) }, Modifier.fillMaxWidth(), { "shift-whatif-${it.name}" }) { kind = it }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when (kind) {
                WhatIf.SHIFT -> work.forEach { type -> ChoiceChip(chosen == type.id, { chosen = type.id }, { Text(type.name) }, Modifier.testTag("shift-whatif-type-${type.id}")) }
                WhatIf.RAISE -> listOf(200, 300, 500, 1_000).forEach { value -> ChoiceChip(rate == value, { rate = value }, { Text("+" + ShiftExports.percent(value, t.locale)) }, Modifier.testTag("shift-whatif-rate-$value")) }
                WhatIf.PART -> listOf(50, 60, 75, 80, 90).forEach { value -> ChoiceChip(share == value, { share = value }, { Text(ShiftExports.percent(value * 100, t.locale)) }, Modifier.testTag("shift-whatif-share-$value")) }
            }
        }
        val before = result?.second?.slip; val after = result?.third?.slip
        if (kind == WhatIf.SHIFT && work.isEmpty()) Faint(t("Im Schichtplan gibt es keine Schicht mit Uhrzeit."))
        else if (result != null && (before == null || after == null)) Faint(t("In diesem Monat gibt es dafür keinen freien Tag."))
        if (before != null && after != null) {
            val net = after.exact; val change = if (net) after.net - before.net else after.gross - before.gross; val gross = after.gross - before.gross
            AccountCard("shift-whatif-result", accent = true) {
                Text(t(when (kind) { WhatIf.SHIFT -> if (net) "Diese Schicht bringt netto" else "Diese Schicht bringt brutto"; WhatIf.RAISE -> if (net) "Mehr Lohn bringt netto" else "Mehr Lohn bringt brutto"; WhatIf.PART -> if (net) "Teilzeit ändert dein Netto um" else "Teilzeit ändert dein Brutto um" }), style = MaterialTheme.typography.labelLarge)
                Text((if (change > 0) "+" else "") + signedMoney(change, t), Modifier.testTag("shift-whatif-net"), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
                val minutes = result.third!!.total - result.second.total
                Text(listOfNotNull(if (net) t("bei %1\$s brutto", signedMoney(gross, t)) else null, if (kind == WhatIf.SHIFT && minutes > 0) t("%1\$s je Stunde", signedMoney(ShiftPay.rounded(change * 60, minutes.toLong()), t)) else null, if (kind == WhatIf.PART) if (net) t("neues Netto %1\$s", signedMoney(after.net, t)) else t("neues Brutto %1\$s", signedMoney(after.gross, t)) else null).joinToString(" · "), style = MaterialTheme.typography.bodySmall)
            }
            AccountCard("shift-whatif-steps") {
                if (kind == WhatIf.SHIFT) {
                    val a = result.second.payout!!; val b = result.third!!.payout!!
                    PayLine(t(if (b.monthly) "Monatsgehalt" else "Grundlohn"), signedMoney((b.base ?: 0) - (a.base ?: 0), t))
                    b.extras.forEach { extra -> (extra.value - (a.extras.firstOrNull { it.kind == extra.kind }?.value ?: 0)).takeIf { it != 0L }?.let { PayLine("${t(extra.kind.title)} ${ShiftExports.percent(extra.rate, t.locale)}", signedMoney(it, t)) } }
                    ((b.bonuses.sumOf { it.value } + b.allowances.sumOf { it.value }) - (a.bonuses.sumOf { it.value } + a.allowances.sumOf { it.value })).takeIf { it != 0L }?.let { PayLine(t("Zulagen"), signedMoney(it, t)) }
                } else PayLine(t("Brutto"), signedMoney(gross, t))
                flows(before, after).forEach { PayLine(t(it.label), signedMoney(it.value, t)) }
            }
            if (kind == WhatIf.SHIFT && day != null) Faint(t("Gerechnet als zusätzliche Schicht am %1\$s, einem freien Tag.", day.format(Formats.mediumDate(t.locale))))
        }
    }
}

package de.luma.calendar.model

import java.time.LocalDate
import java.time.YearMonth

enum class PayKind(val title: String, val plus: Boolean, val special: Boolean = false) {
    CHRISTMAS("Weihnachtsgeld", true, true), HOLIDAY("Urlaubsgeld", true, true), BONUS("Prämie", true, true), BACKPAY("Nachzahlung", true), OVERTIME("Überstunden auszahlen", true),
    EXPENSES("Spesen, Kilometergeld", true), BENEFIT("Sachbezug, Dienstauto", true),
    ADVANCE("Vorschuss", false), UNION("Gewerkschaft", false), COUNCIL("Betriebsratsumlage", false), CANTEEN("Kantine", false), SEIZURE("Pfändung", false), OTHER("Eigener Abzug", false);
    val automatic: Boolean get() = this == CHRISTMAS || this == HOLIDAY
}

enum class PayEvery { ONCE, YEAR, MONTH }

data class PayItem(val id: Int, val kind: PayKind, val month: String, val amount: Int = 0, val every: PayEvery = PayEvery.ONCE, val minutes: Int = 0, val name: String = "", val until: String? = null, val skip: List<String> = emptyList(), val of: Int = 0) : java.io.Serializable {
    fun checked(): PayItem {
        fun valid(text: String) = runCatching { YearMonth.parse(text).year in 1900..2100 }.getOrDefault(false)
        require(id > 0 && valid(month) && (until == null || valid(until)) && skip.size <= ShiftPay.MAX_ITEMS && skip.all(::valid) && amount in 0..ShiftPay.MAX_WAGE && minutes in 0..MAX_MINUTES && name.length <= MAX_NAME) { "Bitte Eingaben prüfen." }
        require(if (kind == PayKind.OVERTIME) minutes > 0 else amount > 0 || kind.automatic) { "Bitte einen Betrag eintragen." }
        return copy(name = name.trim(), amount = if (kind == PayKind.OVERTIME) 0 else amount, minutes = if (kind == PayKind.OVERTIME) minutes else 0, until = until?.takeIf { every != PayEvery.ONCE && it >= month }, skip = if (every == PayEvery.ONCE) emptyList() else skip.filter { it >= month && (until == null || it <= until) }.distinct().sorted(), of = if (every == PayEvery.ONCE) of.coerceAtLeast(0) else 0)
    }
    fun at(at: YearMonth): Boolean = YearMonth.parse(month).let { start -> at >= start && (until == null || at <= YearMonth.parse(until)) && at.toString() !in skip && when (every) { PayEvery.ONCE -> at == start; PayEvery.YEAR -> at.month == start.month; PayEvery.MONTH -> true } }
    fun times(first: YearMonth, last: YearMonth): Int = if (last < first) 0 else generateSequence(first) { it.plusMonths(1) }.takeWhile { it <= last }.count(::at)
    val last: String? get() = until?.let { end -> if (every == PayEvery.YEAR) YearMonth.parse(month).let { first -> first.plusMonths(java.time.temporal.ChronoUnit.MONTHS.between(first, YearMonth.parse(end)) / 12 * 12).toString() } else end }
    fun without(month: YearMonth) = copy(skip = skip + month.toString())
    fun exception(series: PayItem) = every == PayEvery.ONCE && of == series.id
    companion object { const val MAX_NAME = 40; const val MAX_MINUTES = 60_000 }
}

data class PaySheet(val minutes: Int? = null, val gross: Int? = null, val social: Int? = null, val tax: Int? = null, val net: Int? = null) : java.io.Serializable {
    val empty: Boolean get() = listOf(minutes, gross, social, tax, net).all { it == null }
    fun checked(): PaySheet { require(listOfNotNull(gross, social, tax, net).all { it in 0..ShiftPay.MAX_WAGE } && (minutes ?: 0) in 0..PayItem.MAX_MINUTES) { "Bitte Eingaben prüfen." }; return this }
}

data class PayAverage(val favored: Long, val total: Long, val minutes: Int)

data class PayEntry(val item: PayItem, val value: Long)

data class PayEarlier(val months: Int = 0, val current: Long = 0, val special: Long = 0, val used: PayUsed = PayUsed(), val missing: Int = 0) {
    fun with(slip: PaySlip) = copy(months + 1, current + slip.current, special + slip.special, used + slip.result.used)
}

data class PaySlip(val month: YearMonth, val land: PayLand, val year: Int, val known: Boolean, val pay: Long, val entries: List<PayEntry>, val current: Long, val special: Long, val result: PayResult, val specialNet: Long = special) {
    private fun sum(match: (PayKind) -> Boolean) = entries.filter { match(it.item.kind) }.sumOf { it.value }
    val gross: Long get() = pay + sum { it.plus && it != PayKind.EXPENSES }
    val cuts: List<PayCut> get() = result.cuts
    val social: Long get() = cuts.filter { it.kind.social }.sumOf { it.value }
    val tax: Long get() = cuts.filter { !it.kind.social }.sumOf { it.value }
    val expenses: Long get() = sum { it == PayKind.EXPENSES }
    val benefit: Long get() = sum { it == PayKind.BENEFIT }
    fun netOf(kind: PayKind): Long = if (special == 0L) 0L else Math.round(specialNet.toDouble() * sum { it == kind } / special)
    val withheld: Long get() = sum { !it.plus }
    val net: Long get() = gross - benefit - social - tax - withheld + expenses
    val exact: Boolean get() = land != PayLand.NONE || cuts.isNotEmpty()
}

object PaySlips {
    fun usual(plan: ShiftPlan, month: YearMonth): Long {
        val pay = plan.pay; val day = ShiftPayroll.range(month, pay.cut).second
        if (pay.salary > 0) return pay.amountAt(day).toLong()
        val minutes = if (plan.weekly) ShiftPay.rounded(plan.target * 52L, 12) else plan.target.toLong()
        return ShiftPay.rounded(pay.amountAt(day) * minutes, 60)
    }

    fun value(plan: ShiftPlan, month: YearMonth, item: PayItem): Long = when {
        item.kind == PayKind.OVERTIME -> ShiftPay.rounded(plan.pay.hourly(ShiftPayroll.range(month, plan.pay.cut).second, plan.target, plan.weekly).toLong() * item.minutes * (10_000 + plan.pay.overtime), 600_000)
        item.amount == 0 && item.kind.automatic -> usual(plan, month)
        else -> item.amount.toLong()
    }

    fun entries(plan: ShiftPlan, month: YearMonth): List<PayEntry> = plan.pay.items.filter { it.at(month) }.map { PayEntry(it, value(plan, month, it)) }

    fun build(plan: ShiftPlan, month: YearMonth, payout: ShiftPayout?, earlier: PayEarlier, scale: Int = 100): PaySlip? {
        if (payout?.base == null) return null
        fun part(value: Long) = if (scale == 100) value else ShiftPay.rounded(value * scale, 100)
        val tax = plan.pay.tax; val land = tax.land ?: PayLand.NONE
        val entries = entries(plan, month).map { if (scale == 100 || it.item.amount > 0 || !it.item.kind.automatic) it else it.copy(value = part(it.value)) }
        fun sum(match: (PayKind) -> Boolean) = entries.filter { match(it.item.kind) }.sumOf { it.value }
        val pay = part(payout.total)
        val free = part(payout.allowances.filter { it.allowance.tax == AllowanceTax.FREE }.sumOf { it.value })
        val current = pay - free + sum { it.plus && !it.special && it != PayKind.EXPENSES }
        val special = sum { it.special }
        val relief = payout.relief
        fun settled(special: Long, earlier: PayEarlier) = if (land == PayLand.NONE) PayResult(if (plan.pay.deduct == 0) emptyList() else listOf(PayCut(PayCutKind.OWN, ShiftPay.rounded((current + special + free) * plan.pay.deduct, 10_000), plan.pay.deduct)))
            else PayRules.settle(PayInput(current, special, part(relief.favored), part(relief.spared), part(relief.overtime), sum { it == PayKind.UNION }, relief.days, relief.nightly, earlier.months, earlier.current, earlier.special, earlier.used), tax, month.year)
        val whole = if (earlier.missing == 0) earlier else earlier.copy(months = earlier.months + earlier.missing, current = earlier.current + current * earlier.missing, used = earlier.used + settled(0, earlier).used * earlier.missing)
        val result = settled(special, whole)
        val apart = if (special == 0L) 0L else special - (result.cuts.sumOf { it.value } - settled(0, whole).cuts.sumOf { it.value })
        return PaySlip(month, land, PayRules.valued(month.year), month.year in PayRules.years, pay, entries, current, special, result.copy(free = result.free + free), apart)
    }

    fun extraDay(plan: ShiftPlan, month: YearMonth, today: LocalDate): LocalDate? {
        val (first, last) = ShiftPayroll.range(month, plan.pay.cut)
        val open = plan.days(first, last.plusDays(1)).filter { it.type?.off == true && !it.type.credit && !it.changed }.map { it.date }
        return open.firstOrNull { it >= today && it.dayOfWeek.value < 6 } ?: open.firstOrNull { it.dayOfWeek.value < 6 } ?: open.firstOrNull()
    }
}

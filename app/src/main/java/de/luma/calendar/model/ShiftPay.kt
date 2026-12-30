package de.luma.calendar.model

import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.temporal.ChronoUnit

enum class ShiftExtraKind { NIGHT, DEEP, SATURDAY, SUNDAY, HOLIDAY, OVERTIME }

data class ShiftExtra(val kind: ShiftExtraKind, val rate: Int, val minutes: Int, val value: Long)

data class ShiftBonus(val type: ShiftType, val count: Int) { val value: Long get() = type.bonus.toLong() * count }

enum class AllowanceUnit { MONTH, SHIFT, HOUR, PERCENT }

data class ShiftAllowance(val name: String, val amount: Int, val unit: AllowanceUnit = AllowanceUnit.MONTH, val types: List<String> = emptyList()) : java.io.Serializable {
    fun checked(): ShiftAllowance {
        require(name.isNotBlank() && name.length <= MAX_NAME && amount in 1..(if (unit == AllowanceUnit.PERCENT) ShiftPay.MAX_RATE else ShiftPay.MAX_WAGE)) { "Bitte Eingaben prüfen." }
        return copy(name = name.trim(), types = if (unit == AllowanceUnit.MONTH) emptyList() else types.distinct())
    }
    companion object { const val MAX_NAME = 40 }
}

data class ShiftAllowanceSum(val allowance: ShiftAllowance, val count: Int, val value: Long)

data class ShiftPart(val rate: Int, val minutes: Int)

data class ShiftPayout(val base: Long?, val extras: List<ShiftExtra>, val bonuses: List<ShiftBonus> = emptyList(), val parts: List<ShiftPart> = emptyList(), val monthly: Boolean = false, val deduct: Int = 0,
    val allowances: List<ShiftAllowanceSum> = emptyList()) {
    val total: Long get() = (base ?: 0) + extras.sumOf { it.value } + bonuses.sumOf { it.value } + allowances.sumOf { it.value }
    val net: Long? get() = if (base == null || deduct == 0) null else total - ShiftPay.rounded(total * deduct, 10_000)
    operator fun plus(other: ShiftPayout) = copy(base = base?.plus(other.base ?: 0) ?: other.base, extras = (extras + other.extras).groupBy { it.kind }.toSortedMap().values.map { all -> all.first().copy(minutes = all.sumOf { it.minutes }, value = all.sumOf { it.value }) },
        bonuses = (bonuses + other.bonuses).groupBy { it.type }.map { (type, all) -> ShiftBonus(type, all.sumOf { it.count }) }, parts = (parts + other.parts).groupBy { it.rate }.map { (rate, all) -> ShiftPart(rate, all.sumOf { it.minutes }) },
        allowances = allowances.mapIndexed { i, sum -> sum.copy(count = sum.count + other.allowances[i].count, value = sum.value + other.allowances[i].value) })
    val unrated: Boolean get() = monthly && (extras.any { it.minutes > 0 } || allowances.any { it.allowance.unit == AllowanceUnit.PERCENT && it.count > 0 }) && parts.any { it.rate == 0 }
}

data class ShiftRaise(val from: String, val amount: Int) : java.io.Serializable

data class ShiftSlice(val total: Int, val minutes: ShiftMinutes, val rate: Int)

data class ShiftPay(val wage: Int = 0, val night: Int = 0, val sunday: Int = 0, val holiday: Int = 0, val nightFrom: String = "22:00", val nightTo: String = "06:00",
    val saturday: Int = 0, val deep: Int = 0, val deepFrom: String = "00:00", val deepTo: String = "04:00", val overtime: Int = 0, val salary: Int = 0,
    val deduct: Int = 0, val cut: Int = 1, val raises: List<ShiftRaise> = emptyList(), val allowances: List<ShiftAllowance> = emptyList()) : java.io.Serializable {
    val paid: Boolean get() = wage > 0 || salary > 0
    val active: Boolean get() = paid || listOf(night, sunday, holiday, saturday, deep, overtime).any { it > 0 }
    val extended: Boolean get() = this != ShiftPay(wage, night, sunday, holiday, nightFrom, nightTo)

    fun sampled(sample: List<Int>, used: List<Int>): Pair<ShiftPay, List<Int>> {
        val own = listOf(night, deep, saturday, sunday, holiday, overtime)
        val free = own.mapIndexed { i, rate -> rate == 0 || rate == used.getOrNull(i) }
        val next = own.mapIndexed { i, rate -> if (free[i]) sample[i] else rate }
        return copy(night = next[0], deep = next[1], saturday = next[2], sunday = next[3], holiday = next[4], overtime = next[5]) to sample.mapIndexed { i, rate -> if (free[i]) rate else 0 }
    }

    fun withoutAmounts() = ShiftPay(nightFrom = nightFrom, nightTo = nightTo, cut = cut)

    fun checked(): ShiftPay {
        require(listOf(wage, salary).all { it in 0..MAX_WAGE } && listOf(night, sunday, holiday, saturday, deep, overtime).all { it in 0..MAX_RATE } && deduct in 0..10_000 && cut in 1..28) { "Bitte Eingaben prüfen." }
        require(listOf(nightFrom, nightTo, deepFrom, deepTo).all { it.length == 5 && runCatching { LocalTime.parse(it) }.isSuccess } && nightFrom != nightTo && deepFrom != deepTo) { "Bitte Eingaben prüfen." }
        require(raises.size <= MAX_RAISES && raises.map { it.from }.distinct().size == raises.size && raises.all { it.amount in 1..MAX_WAGE && runCatching { LocalDate.parse(it.from).year in 1900..2100 }.getOrDefault(false) }) { "Bitte Eingaben prüfen." }
        require(allowances.size <= MAX_ALLOWANCES) { "Bitte Eingaben prüfen." }
        return copy(raises = raises.sortedBy { it.from }, allowances = allowances.map { it.checked() })
    }

    fun fitting(types: List<String>) = if (allowances.all { it.types.isEmpty() || types.containsAll(it.types) }) this
        else copy(allowances = allowances.mapNotNull { a -> if (a.types.isEmpty()) a else a.copy(types = a.types.filter { it in types }).takeIf { it.types.isNotEmpty() } })

    fun amountAt(date: LocalDate): Int = date.toString().let { day -> raises.filter { it.from <= day }.maxByOrNull { it.from }?.amount } ?: if (salary > 0) salary else wage

    fun hourly(date: LocalDate, target: Int, weekly: Boolean): Int = when {
        salary == 0 -> if (wage == 0) 0 else amountAt(date)
        wage > 0 -> rounded(wage.toLong() * amountAt(date), salary.toLong()).coerceAtMost(MAX_WAGE.toLong()).toInt()
        target <= 0 -> 0
        weekly -> rounded(amountAt(date) * 60L * 12, target * 52L).toInt()
        else -> rounded(amountAt(date) * 60L, target.toLong()).toInt()
    }

    fun settle(slices: List<ShiftSlice>, fixed: Long, bonuses: List<ShiftBonus> = emptyList(), sums: List<ShiftAllowanceSum> = emptyList()): ShiftPayout? {
        if (!active) return null
        val parts = listOf<Triple<ShiftExtraKind, Int, (ShiftMinutes) -> Int>>(
            Triple(ShiftExtraKind.NIGHT, night) { it.night - if (deep > 0) it.deepNight else 0 },
            Triple(ShiftExtraKind.DEEP, deep) { it.deep },
            Triple(ShiftExtraKind.SATURDAY, saturday) { it.saturday - if (holiday >= saturday) it.saturdayBoth else 0 },
            Triple(ShiftExtraKind.SUNDAY, sunday) { it.sunday - if (holiday >= sunday) it.both else 0 },
            Triple(ShiftExtraKind.HOLIDAY, holiday) { it.holiday - (if (holiday >= sunday) 0 else it.both) - if (holiday >= saturday) 0 else it.saturdayBoth },
            Triple(ShiftExtraKind.OVERTIME, if (salary > 0 && (overtime > 0 || slices.any { it.minutes.overtime > 0 })) overtime + 10_000 else overtime) { it.overtime })
        val extras = parts.filter { it.second > 0 }.map { (kind, rate, count) ->
            val minutes = slices.sumOf { count(it.minutes) }
            ShiftExtra(kind, rate, minutes, if (paid) rounded(slices.sumOf { count(it.minutes).toLong() * it.rate } * rate, 60L * 10_000) else rounded(minutes.toLong() * rate, 10_000))
        }
        val base = if (salary > 0) fixed else if (wage > 0) rounded(slices.sumOf { it.total.toLong() * it.rate }, 60) else null
        return ShiftPayout(base, extras, if (paid) bonuses else emptyList(), slices.groupBy { it.rate }.map { (rate, all) -> ShiftPart(rate, all.sumOf { it.total }) }.filter { it.minutes > 0 }, salary > 0, deduct, if (paid) sums else emptyList())
    }

    companion object {
        const val MAX_WAGE = 99_999_999
        const val MAX_RATE = 99_999
        const val MAX_RAISES = 60
        const val MAX_ALLOWANCES = 20
        fun deduction(gross: Int, net: Int): Int? = if (gross <= 0 || net !in 1..gross) null else rounded((gross - net) * 10_000L, gross.toLong()).toInt()
        internal fun rounded(value: Long, by: Long) = (value + by / 2) / by
    }
}

object ShiftPayroll {
    fun range(month: YearMonth, cut: Int): Pair<LocalDate, LocalDate> = if (cut <= 1) month.atDay(1) to month.atEndOfMonth() else month.minusMonths(1).atDay(cut) to month.atDay(cut - 1)
    fun month(date: LocalDate, cut: Int): YearMonth = YearMonth.from(date).let { if (cut > 1 && date.dayOfMonth >= cut) it.plusMonths(1) else it }
    fun length(month: YearMonth, cut: Int): Int = range(month, cut).let { (first, last) -> ChronoUnit.DAYS.between(first, last).toInt() + 1 }

    fun payout(plan: ShiftPlan, period: ShiftPeriod): ShiftPayout? = if (!plan.pay.active) null else period.days.groupBy { month(it.day.date, plan.pay.cut) }.values.mapNotNull { part(plan, it) }.reduceOrNull(ShiftPayout::plus)

    private fun part(plan: ShiftPlan, days: List<ShiftDayHours>): ShiftPayout? {
        val pay = plan.pay
        val length = length(month(days.first().day.date, pay.cut), pay.cut).toLong()
        val from = LocalDate.parse(plan.from); val end = plan.end?.let(LocalDate::parse)
        fun monthly(amount: (LocalDate) -> Int) = ShiftPay.rounded(days.map { it.day.date }.filter { it >= from && (end == null || it <= end) }.sumOf { amount(it).toLong() }, length)
        val fixed = if (pay.salary == 0) 0L else monthly(pay::amountAt)
        val bonuses = plan.types.filter { it.bonus > 0 }.mapNotNull { type -> days.count { it.day.type?.id == type.id && ShiftWork.works(it.day) }.takeIf { it > 0 }?.let { ShiftBonus(type, it) } }
        val slices = days.map { ShiftSlice(it.total, it.minutes, pay.hourly(it.day.date, plan.target, plan.weekly)) }
        val sums = pay.allowances.map { allowance ->
            val chosen = days.indices.filter { i -> days[i].day.let { day -> ShiftWork.works(day) && (allowance.types.isEmpty() || day.type?.id in allowance.types) } }
            val minutes = chosen.sumOf { slices[it].minutes.worked }
            when (allowance.unit) {
                AllowanceUnit.MONTH -> ShiftAllowanceSum(allowance, 1, monthly { allowance.amount })
                AllowanceUnit.SHIFT -> ShiftAllowanceSum(allowance, chosen.size, allowance.amount.toLong() * chosen.size)
                AllowanceUnit.HOUR -> ShiftAllowanceSum(allowance, minutes, ShiftPay.rounded(allowance.amount.toLong() * minutes, 60))
                AllowanceUnit.PERCENT -> ShiftAllowanceSum(allowance, minutes, ShiftPay.rounded(chosen.sumOf { slices[it].minutes.worked.toLong() * slices[it].rate } * allowance.amount, 60L * 10_000))
            }
        }
        return pay.settle(slices, fixed, bonuses, sums)
    }
}

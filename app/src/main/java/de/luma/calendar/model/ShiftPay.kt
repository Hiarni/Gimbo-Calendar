package de.luma.calendar.model

import java.time.LocalTime

enum class ShiftExtraKind { NIGHT, SUNDAY, HOLIDAY }

data class ShiftExtra(val kind: ShiftExtraKind, val rate: Int, val minutes: Int, val value: Long)

data class ShiftPayout(val base: Long?, val extras: List<ShiftExtra>) {
    val total: Long get() = (base ?: 0) + extras.sumOf { it.value }
}

data class ShiftPay(val wage: Int = 0, val night: Int = 0, val sunday: Int = 0, val holiday: Int = 0, val nightFrom: String = "22:00", val nightTo: String = "06:00") : java.io.Serializable {
    val active: Boolean get() = wage > 0 || night > 0 || sunday > 0 || holiday > 0

    fun withoutAmounts() = ShiftPay(nightFrom = nightFrom, nightTo = nightTo)

    fun checked(): ShiftPay {
        require(wage in 0..MAX_WAGE && listOf(night, sunday, holiday).all { it in 0..MAX_RATE }) { "Bitte Eingaben prüfen." }
        require(listOf(nightFrom, nightTo).all { it.length == 5 && runCatching { LocalTime.parse(it) }.isSuccess } && nightFrom != nightTo) { "Bitte Eingaben prüfen." }
        return this
    }

    fun payout(total: Int, minutes: ShiftMinutes): ShiftPayout? {
        if (!active) return null
        val holidayWins = holiday >= sunday
        val parts = listOf(Triple(ShiftExtraKind.NIGHT, night, minutes.night), Triple(ShiftExtraKind.SUNDAY, sunday, minutes.sunday - if (holidayWins) minutes.both else 0),
            Triple(ShiftExtraKind.HOLIDAY, holiday, minutes.holiday - if (holidayWins) 0 else minutes.both))
        return ShiftPayout(if (wage > 0) rounded(total.toLong() * wage, 60) else null, parts.filter { it.second > 0 }.map { (kind, rate, count) ->
            ShiftExtra(kind, rate, count, if (wage > 0) rounded(count.toLong() * wage * rate, 60L * 10_000) else rounded(count.toLong() * rate, 10_000))
        })
    }

    companion object {
        const val MAX_WAGE = 99_999_999
        const val MAX_RATE = 99_999
        private fun rounded(value: Long, by: Long) = (value + by / 2) / by
    }
}

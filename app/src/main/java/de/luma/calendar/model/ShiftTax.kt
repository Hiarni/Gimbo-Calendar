package de.luma.calendar.model

import java.math.BigDecimal
import java.math.RoundingMode

enum class PayLand { AT, DE, CH, NONE }

enum class PayJob { STAFF, APPRENTICE, MINOR }

data class PayTax(val land: PayLand? = null, val job: PayJob = PayJob.STAFF, val kids: Int = 0, val grown: Int = 0, val bonus: Int = 75, val single: Boolean = false,
    val km: Int = 0, val transit: Boolean = true, val vienna: Boolean = false, val fresh: Boolean = false, val exempt: Int = 0,
    val grade: Int = 1, val church: Int = 0, val extra: Int = 290, val saxony: Boolean = false, val young: Boolean = false, val halves: Int = 0, val waived: Boolean = false, val private: Int = 0,
    val source: Int = 0, val accident: Int = 0, val fund: Int = 0) : java.io.Serializable {
    val children: Int get() = kids + grown
    fun checked(): PayTax {
        require(kids in 0..MAX_KIDS && bonus in SHARES && grown in 0..MAX_KIDS && km in 0..MAX_KM && exempt in 0..ShiftPay.MAX_WAGE && grade in 1..6 && church in setOf(0, 8, 9) && extra in 0..2_000 && halves in 0..MAX_KIDS * 2 &&
            private in 0..ShiftPay.MAX_WAGE && source in 0..10_000 && accident in 0..2_000 && fund in 0..ShiftPay.MAX_WAGE) { "Bitte Eingaben prüfen." }
        return this
    }
    companion object { const val MAX_KIDS = 12; const val MAX_KM = 500; val SHARES = listOf(100, 75, 50) }
}

enum class PayCutKind(val title: String, val social: Boolean = true) {
    SOCIAL("Sozialversicherung"), PENSION("Rentenversicherung"), HEALTH("Krankenversicherung"), CARE("Pflegeversicherung"), JOBLESS("Arbeitslosenversicherung"),
    AHV("AHV, IV, EO"), ALV("Arbeitslosenversicherung"), ACCIDENT("Nichtberufsunfall"), FUND("Pensionskasse"),
    TAX("Lohnsteuer", false), SOLI("Solidaritätszuschlag", false), CHURCH("Kirchensteuer", false), SOURCE("Quellensteuer", false), OWN("Abzüge (eigener Satz)", false)
}

data class PayCut(val kind: PayCutKind, val value: Long, val rate: Int = 0)

data class PayStep(val title: String, val value: Long, val note: String? = null, val args: List<Any> = emptyList(), val strong: Boolean = false)

data class PayInput(val current: Long, val special: Long = 0, val favored: Long = 0, val spared: Long = favored, val overtime: Long = 0, val union: Long = 0, val days: Int = 20, val nightly: Boolean = false,
    val months: Int = 0, val before: Long = 0, val given: Long = 0, val used: PayUsed = PayUsed())

data class PayUsed(val health: Long = 0, val pension: Long = 0, val fixed: Long = 0, val sixth: Long = 0) {
    operator fun plus(other: PayUsed) = PayUsed(health + other.health, pension + other.pension, fixed + other.fixed, sixth + other.sixth)
    operator fun times(count: Int) = PayUsed(health * count, pension * count, fixed * count, sixth * count)
}

data class PayResult(val cuts: List<PayCut>, val steps: Map<PayCutKind, List<PayStep>> = emptyMap(), val free: Long = 0, val used: PayUsed = PayUsed())

internal fun share(value: Long, rate: Int): Long = ShiftPay.rounded(value * rate, 10_000)

object PayRules {
    val years = 2026..2027
    fun valued(year: Int) = year.coerceIn(years)

    fun settle(input: PayInput, tax: PayTax, year: Int): PayResult = when (tax.land) {
        PayLand.AT -> PayAustria.settle(input, tax, valued(year))
        PayLand.DE -> PayGermany.settle(input, tax, valued(year))
        PayLand.CH -> PaySwiss.settle(input, tax)
        else -> PayResult(emptyList())
    }
}

object PayAustria {
    private class Values(val tariff: List<Pair<Long, Int>>, val traffic: Long, val sole: List<Long>, val cap: Long, val sixth: Long, val hours: Int, val most: Long, val tiers: List<Pair<Long, Int>>, val freshTiers: List<Pair<Long, Int>>)
    private val rates = listOf(0, 20, 30, 40, 48, 50, 55)
    private fun tariff(vararg euros: Long) = euros.map { it * 100 }.plus(Long.MAX_VALUE / 1000).zip(rates)
    private val values = mapOf(
        2026 to Values(tariff(13_539, 21_992, 36_458, 70_365, 104_859, 1_000_000), 49_600, listOf(61_200, 82_800, 27_300), 693_000, 261_500, 15, 17_000,
            listOf(222_500L to 0, 242_700L to 100, 263_000L to 200), listOf(222_500L to 0, 242_700L to 100, 263_000L to 200)),
        2027 to Values(tariff(13_846, 22_491, 37_285, 71_960, 107_236, 1_000_000), 50_800, listOf(62_600, 84_700, 28_000), 741_000, 267_500, 10, 12_000,
            listOf(232_700L to 50, 253_900L to 150, 275_100L to 250), listOf(232_700L to 100, 253_900L to 200)))
    const val MINOR = 55_110L
    private const val FREE = 62_000L
    private val special = listOf(2_438_000L to 600, 2_500_000L to 2_700, 3_333_300L to 3_575)

    fun overtimeHours(year: Int) = values.getValue(PayRules.valued(year)).hours
    fun relief(nightly: Boolean) = if (nightly) 60_000L else 40_000L

    private fun jobless(amount: Long, tax: PayTax, v: Values): Int = ((if (tax.fresh) v.freshTiers else v.tiers).firstOrNull { amount <= it.first }?.second ?: 295).let { if (tax.job == PayJob.APPRENTICE) minOf(it, 115) else it }

    private fun yearly(amount: Long, v: Values): Long {
        var sum = 0L; var under = 0L
        for ((limit, rate) in v.tariff) { if (amount > under) sum += (minOf(amount, limit) - under) * rate; under = limit }
        return sum
    }

    private fun commute(tax: PayTax, days: Int): Long {
        val full = if (tax.transit) when { tax.km < 20 -> 0L; tax.km <= 40 -> 5_800L; tax.km <= 60 -> 11_300L; else -> 16_800L }
            else when { tax.km < 2 -> 0L; tax.km <= 20 -> 3_100L; tax.km <= 40 -> 12_300L; tax.km <= 60 -> 21_400L; else -> 30_600L }
        return part(full, days)
    }
    private fun part(full: Long, days: Int) = when { days >= 11 -> full; days >= 8 -> ShiftPay.rounded(full * 2, 3); days >= 4 -> ShiftPay.rounded(full, 3); else -> 0 }

    fun settle(input: PayInput, tax: PayTax, year: Int): PayResult {
        val v = values.getValue(year)
        val minor = tax.job == PayJob.MINOR && input.current <= MINOR
        val health = if (tax.job == PayJob.APPRENTICE) 167 else 387
        val chamber = if (tax.job == PayJob.APPRENTICE) 0 else if (tax.vienna) 125 else 100
        val rate = if (minor) 0 else health + 1025 + jobless(input.current, tax, v) + chamber
        val social = share(minOf(input.current, v.cap), rate)
        val specialRate = if (minor) 0 else health + 1025 + jobless(input.special, tax, v)
        val specialSocial = share(minOf(input.special, (v.cap * 2 - input.given).coerceAtLeast(0)), specialRate)

        val sixth = if (input.special == 0L) 0L else (input.before + input.current) * 2 / (input.months + 1)
        val within = minOf(input.special, (sixth - input.used.sixth).coerceAtLeast(0))
        val relieved = sixth <= v.sixth; val over = input.special - within
        val low = if (input.special == 0L) 0L else within - specialSocial * within / input.special
        val used = input.used.fixed
        val exemption = minOf(low, (FREE - used).coerceAtLeast(0))
        var left = low - exemption; var gone = (used - FREE).coerceAtLeast(0); var fixed = 0L
        if (relieved) left = 0 else for ((limit, percent) in special) { val room = (limit - gone).coerceAtLeast(0); val piece = minOf(left, room); fixed += piece * percent; left -= piece; gone = (gone - limit).coerceAtLeast(0) }
        val specialTax = ShiftPay.rounded(fixed, 10_000)
        val high = left + if (over == 0L) 0L else over - specialSocial * over / input.special

        val favored = minOf(input.favored, relief(input.nightly)); val extra = minOf(input.overtime, v.most)
        val travel = commute(tax, input.days)
        val base = (input.current - social - favored - extra - travel - tax.exempt - input.union + high).coerceAtLeast(0)
        val raw = ShiftPay.rounded(yearly((base * 12 - 13_200).coerceAtLeast(0), v), 1_200)
        val family = minOf(raw, (tax.kids * 16_668L + tax.grown * 5_834L).let { ShiftPay.rounded(it * (if (tax.bonus == 75 && year < 2027) 100 else tax.bonus), 100) })
        val traffic = v.traffic
        val sole = if (!tax.single || tax.children == 0) 0L else v.sole.let { (one, two, more) -> if (tax.children == 1) one else two + (tax.children - 2) * more }
        val euro = if (travel == 0L) 0L else part(tax.km * 600L, input.days)
        val credits = traffic + sole + euro
        val exact = yearly((base * 12 - 13_200).coerceAtLeast(0), v) - (family * 12 + credits) * 100
        val wageTax = if (exact <= 0) 0L else (exact + 599) / 1_200

        val steps = buildList {
            add(PayStep("Brutto", input.current)); add(PayStep("Sozialversicherung", -social))
            if (favored > 0) add(PayStep("Zuschläge Nacht, Sonntag, Feiertag", -favored, if (input.favored > favored) "steuerfrei bis %1\$s im Monat, du hast %2\$s" else "steuerfrei bis %1\$s im Monat", listOf(relief(input.nightly), input.favored)))
            if (extra > 0) add(PayStep("Überstundenzuschlag", -extra, "steuerfrei bis %1\$s für %2\$s Überstunden", listOf(v.most, v.hours.toString())))
            if (travel > 0) add(PayStep("Pendlerpauschale", -travel, "%1\$s km Arbeitsweg", listOf(tax.km.toString())))
            if (tax.exempt > 0) add(PayStep("Freibetrag vom Finanzamt", -tax.exempt.toLong()))
            if (input.union > 0) add(PayStep("Gewerkschaft", -input.union))
            if (high > 0) add(PayStep("Sonderzahlung über dem Jahressechstel", high))
            add(PayStep("Zu versteuern", base, strong = true))
            val shown = listOf(family, ShiftPay.rounded(traffic, 12), ShiftPay.rounded(sole, 12), ShiftPay.rounded(euro, 12)).sum()
            add(PayStep("Steuer nach Tarif", if (wageTax > 0) wageTax + shown else raw, "Stufen %1\$s", listOf(rates.take(1 + v.tariff.indexOfFirst { base * 12 - 13_200 <= it.first }).joinToString(", ") { "$it %" })))
            if (family > 0) add(PayStep("Familienbonus Plus", -family))
            add(PayStep("Verkehrsabsetzbetrag", -ShiftPay.rounded(traffic, 12), "bekommt jeder Arbeitnehmer"))
            if (sole > 0) add(PayStep("Alleinverdiener, Alleinerzieher", -ShiftPay.rounded(sole, 12)))
            if (euro > 0) add(PayStep("Pendlereuro", -ShiftPay.rounded(euro, 12)))
            if (input.special > 0) add(PayStep("Steuer auf Sonderzahlungen", specialTax, if (relieved) "steuerfrei, weil dein Lohn unter der Grenze liegt" else "6 Prozent, die ersten 620 im Jahr sind frei"))
            add(PayStep("Lohnsteuer", wageTax + specialTax, strong = true))
        }
        val parts = buildList {
            add(PayStep("Brutto", input.current))
            if (input.current > v.cap) add(PayStep("Höchstbeitragsgrundlage", v.cap, "darüber fallen keine Beiträge an"))
            if (minor) add(PayStep("Geringfügig", 0, "bis %1\$s im Monat ohne Beiträge", listOf(MINOR)))
            else {
                val on = minOf(input.current, v.cap)
                add(PayStep("Krankenversicherung", -share(on, health), "%1\$s", listOf(health))); add(PayStep("Pensionsversicherung", -share(on, 1025), "%1\$s", listOf(1025)))
                val rest = rate - health - 1025
                add(PayStep("Arbeitslosenversicherung", -share(on, rest - chamber), "%1\$s", listOf(rest - chamber)))
                if (chamber > 0) add(PayStep("Arbeiterkammer, Wohnbauförderung", -(social - share(on, health) - share(on, 1025) - share(on, rest - chamber)), "%1\$s", listOf(chamber)))
            }
            if (input.special > 0) add(PayStep("Beiträge auf Sonderzahlungen", -specialSocial, "%1\$s", listOf(specialRate)))
            add(PayStep("Sozialversicherung", -(social + specialSocial), strong = true))
        }
        return PayResult(listOf(PayCut(PayCutKind.SOCIAL, social + specialSocial, rate), PayCut(PayCutKind.TAX, wageTax + specialTax)), mapOf(PayCutKind.SOCIAL to parts, PayCutKind.TAX to steps), favored + extra, PayUsed(fixed = low, sixth = within))
    }
}

object PayGermany {
    private class Values(val health: Long, val pension: Long, val minor: Long, val factor: Double, val childless: Int)
    private val values = mapOf(2026 to Values(581_250, 845_000, 60_300, .6619, 60), 2027 to Values(637_500, 885_000, 63_300, .7683, 90))
    private const val MIDI = 200_000L
    private const val FLOOR = 17_500L
    private val past = mapOf(2026 to (551_250L to 805_000L), 2027 to (581_250L to 845_000L))

    fun minor(year: Int) = values.getValue(PayRules.valued(year)).minor
    private fun dec(text: String) = BigDecimal(text)
    private fun BigDecimal.down(scale: Int = 0): BigDecimal = setScale(scale, RoundingMode.FLOOR)

    fun tariff(amount: BigDecimal): BigDecimal {
        val x = amount.down()
        val ten = dec("10000")
        return when {
            x <= dec("12348") -> BigDecimal.ZERO
            x <= dec("17799") -> ((x - dec("12348")).divide(ten)).let { (dec("914.51") * it + dec("1400")) * it }
            x <= dec("69878") -> ((x - dec("17799")).divide(ten)).let { (dec("173.10") * it + dec("2397")) * it + dec("1034.87") }
            x <= dec("277825") -> dec("0.42") * x - dec("11135.63")
            else -> dec("0.45") * x - dec("19470.38")
        }.down()
    }

    private fun steep(x: BigDecimal): BigDecimal {
        fun plain(z: BigDecimal) = ((tariff(z * dec("1.25")) - tariff(z * dec("0.75"))) * dec("2")).max((z * dec("0.14")).down())
        val first = dec("14071"); val second = dec("34939"); val third = dec("222260")
        return when {
            x > third -> plain(second) + (third - second) * dec("0.42") + (x - third) * dec("0.45")
            x > second -> plain(second) + (x - second) * dec("0.42")
            x > first -> plain(x).min(plain(first) + (x - first) * dec("0.42"))
            else -> plain(x)
        }.down()
    }

    private fun byGrade(amount: BigDecimal, grade: Int): BigDecimal = amount.max(BigDecimal.ZERO).down().let { when (grade) { 3 -> tariff((it.divide(dec("2"))).down()) * dec("2"); 5, 6 -> steep(it); else -> tariff(it) } }

    private fun care(tax: PayTax): Int = when (tax.kids) { 0, 1 -> 180; 2 -> 155; 3 -> 130; 4 -> 105; else -> 80 } + if (tax.saxony) 50 else 0
    private fun solo(tax: PayTax, v: Values) = if (tax.kids == 0 && !tax.young) v.childless else 0

    private fun taxable(year: BigDecimal, tax: PayTax, v: Values): BigDecimal {
        fun part(limit: Long, rate: BigDecimal) = year.min(BigDecimal(limit * 12).movePointLeft(2)) * rate.movePointLeft(4)
        val pension = part(v.pension, dec("930"))
        val medical = if (tax.private > 0) BigDecimal(if (tax.grade == 6) 0L else tax.private * 12L).movePointLeft(2) else part(v.health, BigDecimal(700 + care(tax) + solo(tax, v)) + BigDecimal(tax.extra).divide(dec("2")))
        val jobless = if (tax.grade == 6) BigDecimal.ZERO else part(v.pension, dec("130"))
        val provision = (pension + medical.max((medical + jobless).min(dec("1900")))).setScale(0, RoundingMode.CEILING)
        val own = (if (tax.grade == 6) 0 else 1266) + if (tax.grade == 2) 4260 + 240 * (tax.kids - 1).coerceAtLeast(0) else 0
        return year - BigDecimal(own) - provision - BigDecimal(tax.exempt * 12L).movePointLeft(2)
    }

    private class Year(val wage: Long, val soli: Long, val church: Long, val solid: Boolean)

    private fun yearly(year: Long, tax: PayTax, v: Values): Year {
        val base = taxable(BigDecimal(year).movePointLeft(2), tax, v)
        val wage = byGrade(base, tax.grade)
        val relief = BigDecimal(tax.halves * if (tax.grade == 4) 2439 else 4878)
        val measure = if (tax.halves == 0 || tax.grade > 4) wage else byGrade(base - relief, tax.grade)
        val limit = dec(if (tax.grade == 3) "40700" else "20350")
        val soli = if (measure <= limit) BigDecimal.ZERO else (measure * dec("0.055")).min((measure - limit) * dec("0.119"))
        fun cents(value: BigDecimal) = value.movePointRight(2).down().toLong()
        return Year(cents(wage), cents(soli), cents(measure * BigDecimal(tax.church).movePointLeft(2)), measure > limit)
    }

    fun settle(input: PayInput, tax: PayTax, year: Int): PayResult {
        val v = values.getValue(year)
        val owed = (input.current - input.spared).coerceAtLeast(0); val taxed = (input.current - input.favored).coerceAtLeast(0)
        if (tax.job == PayJob.MINOR && owed <= v.minor) {
            val all = owed + input.special; val small = all in 1 until FLOOR
            val pension = if (tax.waived) 0L else if (small) share(FLOOR, 1860) - share(all, 1500) else share(all, 360)
            return PayResult(listOf(PayCut(PayCutKind.PENSION, pension, if (tax.waived || small) 0 else 360), PayCut(PayCutKind.TAX, 0)), (if (small && !tax.waived) mapOf(PayCutKind.PENSION to listOf(PayStep("Brutto", all), PayStep("Rentenversicherung", -pension, "Mindestbeitrag, gerechnet von %1\$s. Mit einem versicherten Hauptjob gelten nur 3,6 Prozent.", listOf(FLOOR), true))) else emptyMap()) + mapOf(PayCutKind.TAX to listOf(PayStep("Brutto", input.current), PayStep("Lohnsteuer", 0, "Minijob bis %1\$s: Die Steuer zahlt der Betrieb.", listOf(v.minor), true))), input.current - owed)
        }
        val slide = tax.job != PayJob.APPRENTICE && owed in v.minor + 1..MIDI
        val own = if (slide) ShiftPay.rounded(MIDI * (owed - v.minor), MIDI - v.minor) else owed
        val whole = if (!slide) owed else (v.factor * v.minor + (MIDI.toDouble() / (MIDI - v.minor) - v.minor.toDouble() / (MIDI - v.minor) * v.factor) * (owed - v.minor)).toLong()
        fun room(limit: Long, used: Long) = (limit * (input.months + 1) - used - minOf(owed, limit)).coerceIn(0, input.special)
        val healthOn = minOf(own, v.health); val pensionOn = minOf(own, v.pension); val half = 730 * 2 + tax.extra
        val privately = tax.private > 0
        val late = input.months < 3 && input.special > if (privately) room(v.pension, input.used.pension) else room(v.health, input.used.health)
        fun more(limit: Long, used: Long, before: Long) = if (late) ((before - owed) * 12).coerceIn(0, input.special) else room(limit, used)
        val healthMore = more(v.health, input.used.health, past.getValue(year).first); val pensionMore = more(v.pension, input.used.pension, past.getValue(year).second)
        val health = if (privately) tax.private.toLong() else ShiftPay.rounded((healthOn + healthMore) * half, 20_000)
        val nursing = if (privately) 0L else ShiftPay.rounded((healthOn + healthMore) * care(tax) + (minOf(whole, v.health) + healthMore) * solo(tax, v), 10_000)
        val pension = share(pensionOn + pensionMore, 930); val jobless = share(pensionOn + pensionMore, 130)

        val table = values.getValue(2026)
        val plain = yearly(taxed * 12, tax, table); val less = if (input.special == 0L || input.given == 0L) plain else yearly(taxed * 12 + input.given, tax, table); val more = if (input.special == 0L) plain else yearly(taxed * 12 + input.given + input.special, tax, table)
        val apart = more.wage - less.wage
        val wageTax = plain.wage / 12 + apart; val soli = plain.soli / 12 + if (more.solid) apart * 55 / 1000 else 0; val church = plain.church / 12 + apart * tax.church / 100
        val steps = buildList {
            add(PayStep("Brutto", input.current))
            if (input.favored > 0) add(PayStep("Zuschläge Nacht, Sonntag, Feiertag", -input.favored, "steuerfrei nach Paragraf 3b"))
            add(PayStep("Zu versteuern", taxed, strong = true))
            if (tax.exempt > 0) add(PayStep("Freibetrag vom Finanzamt", -tax.exempt.toLong()))
            add(PayStep("Lohnsteuer laut Tarif", plain.wage / 12, "Steuerklasse %1\$s, Pauschalen und Vorsorge sind abgezogen", listOf(roman(tax.grade))))
            if (input.special > 0) add(PayStep("Steuer auf Sonderzahlungen", apart, "Unterschied der Jahressteuer mit und ohne Zahlung"))
            add(PayStep("Lohnsteuer", wageTax, if (year == 2027) "vorerst nach den Regeln von 2026, später wird korrigiert" else null, strong = true))
        }
        return PayResult(listOfNotNull(PayCut(PayCutKind.PENSION, pension, 930), PayCut(PayCutKind.HEALTH, health, if (privately) 0 else 730 + tax.extra / 2), if (privately) null else PayCut(PayCutKind.CARE, nursing, care(tax) + solo(tax, v)), PayCut(PayCutKind.JOBLESS, jobless, 130),
            PayCut(PayCutKind.TAX, wageTax), PayCut(PayCutKind.SOLI, soli).takeIf { soli > 0 }, PayCut(PayCutKind.CHURCH, church, tax.church * 100).takeIf { tax.church > 0 }), mapOf(PayCutKind.TAX to steps), input.favored, PayUsed(minOf(owed, v.health) + if (late) 0 else healthMore, minOf(owed, v.pension) + if (late) 0 else pensionMore))
    }

    fun roman(grade: Int) = listOf("I", "II", "III", "IV", "V", "VI")[grade - 1]
}

object PaySwiss {
    private const val CAP = 1_235_000L
    fun settle(input: PayInput, tax: PayTax): PayResult {
        val all = input.current + input.special
        val before = input.before + input.given
        val room = minOf(before + all, CAP * (input.months + 1)) - minOf(before, CAP * input.months)
        return PayResult(listOfNotNull(PayCut(PayCutKind.AHV, share(all, 530), 530), PayCut(PayCutKind.ALV, share(room, 110), 110),
            PayCut(PayCutKind.ACCIDENT, share(room, tax.accident), tax.accident).takeIf { tax.accident > 0 }, PayCut(PayCutKind.FUND, tax.fund.toLong()).takeIf { tax.fund > 0 },
            PayCut(PayCutKind.SOURCE, share(all, tax.source), tax.source).takeIf { tax.source > 0 }))
    }
}

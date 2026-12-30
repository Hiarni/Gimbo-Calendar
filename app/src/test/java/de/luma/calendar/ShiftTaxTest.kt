package de.luma.calendar

import de.luma.calendar.data.CalendarFiles
import de.luma.calendar.model.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class ShiftTaxTest {
    private val berlin = ZoneId.of("Europe/Berlin")
    private val austria = PayTax(PayLand.AT)
    private val germany = PayTax(PayLand.DE)
    private fun PayResult.cut(kind: PayCutKind) = cuts.filter { it.kind == kind }.sumOf { it.value }
    private fun PayResult.total() = cuts.sumOf { it.value }
    private fun cents(text: String) = text.replace(".", "").toLong()

    @Test fun austriaMatchesTheOfficialTable() {
        listOf("700.00" to "587.16", "1000.00" to "838.80", "1500.00" to "1258.20", "2000.00" to "1617.38", "2300.00" to "1814.29", "2400.00" to "1856.21", "2500.00" to "1914.23", "2600.00" to "1954.95", "2700.00" to "2012.30", "2800.00" to "2069.65",
            "3000.00" to "2184.36", "3500.00" to "2471.11", "4000.00" to "2741.95", "5000.00" to "3233.53", "6000.00" to "3725.11", "7000.00" to "4216.69", "7400.00" to "4408.91", "7500.00" to "4459.97", "8000.00" to "4719.97").forEach { (gross, net) ->
            assertEquals(gross, cents(net), cents(gross) - PayRules.settle(PayInput(cents(gross)), austria.copy(fresh = true), 2027).total())
        }
        fun tax(value: PayTax) = PayRules.settle(PayInput(740_000), value, 2027).cut(PayCutKind.TAX)
        assertEquals(cents("4461.08") - cents("4408.91"), tax(austria.copy(kids = 1)) - tax(austria.copy(kids = 1, single = true)))
        listOf(100 to 16_668L, 75 to 12_501L, 50 to 8_334L).forEach { (part, value) -> assertEquals(value, tax(austria) - tax(austria.copy(kids = 1, bonus = part))) }
        fun before(value: PayTax) = PayRules.settle(PayInput(740_000), value, 2026).cut(PayCutKind.TAX)
        assertEquals(before(austria.copy(kids = 1, bonus = 100)), before(austria.copy(kids = 1)))
    }

    @Test fun austriaKeepsNightAndOvertimeFree() {
        val month = PayInput(398_851, favored = 45_094, overtime = 694)
        val plain = PayRules.settle(month, austria, 2026)
        assertEquals(72_072, plain.cut(PayCutKind.SOCIAL)); assertEquals(40_470, plain.cut(PayCutKind.TAX)); assertEquals(40_694, plain.free)
        assertEquals(20_812, PayRules.settle(month, austria.copy(kids = 1, km = 25), 2026).cut(PayCutKind.TAX))
        assertEquals(45_094 + 694L, PayRules.settle(month.copy(nightly = true), austria, 2026).free)
        assertEquals(42_391, PayRules.settle(PayInput(410_000, favored = 40_000), austria, 2027).cut(PayCutKind.TAX))
        val steps = plain.steps.getValue(PayCutKind.TAX); assertEquals(286_085L, steps.single { it.title == "Zu versteuern" }.value); assertEquals(40_470L, steps.dropWhile { it.title != "Steuer nach Tarif" }.dropLast(1).sumOf { it.value }); assertEquals(286_085L, steps.takeWhile { !it.strong }.sumOf { it.value })
        plain.steps.getValue(PayCutKind.SOCIAL).let { parts -> assertEquals(-72_072L, parts.drop(1).dropLast(1).sumOf { it.value }) }
        assertEquals(0, PayRules.settle(PayInput(55_110), austria.copy(job = PayJob.MINOR), 2026).total())
        assertEquals(share(150_000, 1192), PayRules.settle(PayInput(150_000), austria.copy(job = PayJob.APPRENTICE), 2026).cut(PayCutKind.SOCIAL))
    }

    @Test fun austriaTaxesSpecialPaymentsApart() {
        fun more(special: Long, given: Long = 0, months: Int = 5): Pair<Long, Long> {
            val before = PayInput(300_000, months = months, before = 300_000L * months, given = given, used = PayUsed(fixed = given, sixth = given))
            val a = PayRules.settle(before, austria, 2026); val b = PayRules.settle(before.copy(special = special), austria, 2026)
            return b.cut(PayCutKind.SOCIAL) - a.cut(PayCutKind.SOCIAL) to b.cut(PayCutKind.TAX) - a.cut(PayCutKind.TAX)
        }
        assertEquals(50_527L to 11_008L, more(296_000)); assertEquals(50_527L to 14_728L, more(296_000, given = 300_000))
        assertTrue(more(600_000, given = 300_000).second > 14_728 * 2 + 60_000)
        val small = PayInput(100_000, special = 100_000); assertEquals(0L, PayRules.settle(small, austria, 2026).cut(PayCutKind.TAX))
    }

    @Test fun germanyMatchesPublishedTables() {
        val rows = mapOf(150_000L to listOf("9.25", "0.00", "0.00", "9.25", "152.83", "174.58"), 200_000L to listOf("88.16", "16.25", "0.00", "88.16", "298.00", "342.33"), 250_000L to listOf("187.33", "98.83", "0.00", "187.33", "465.66", "510.00"),
            300_000L to listOf("293.08", "198.75", "35.33", "293.08", "625.66", "665.00"), 350_000L to listOf("405.50", "305.25", "110.16", "405.50", "779.33", "822.33"), 400_000L to listOf("524.50", "418.33", "201.83", "524.50", "944.91", "989.25"),
            500_000L to listOf("782.41", "664.50", "401.83", "782.41", "1280.33", "1324.58"), 600_000L to listOf("1074.33", "944.33", "620.66", "1074.33", "1624.25", "1668.50"), 800_000L to listOf("1810.33", "1661.25", "1155.33", "1810.33", "2386.08", "2430.41"),
            1_000_000L to listOf("2632.75", "2483.58", "1809.00", "2632.75", "3208.50", "3252.83"))
        val wrong = rows.flatMap { (gross, taxes) -> taxes.mapIndexedNotNull { i, tax -> PayRules.settle(PayInput(gross), germany.copy(grade = i + 1), 2026).cut(PayCutKind.TAX).takeIf { it != cents(tax) }?.let { "$gross ${i + 1}: $it statt $tax" } } }
        assertEquals(emptyList<String>(), wrong)
        listOf(800_000L to "13.62", 1_000_000L to "111.49", 500_000L to "0.00").forEach { (gross, soli) -> assertEquals(cents(soli), PayRules.settle(PayInput(gross), germany, 2026).cut(PayCutKind.SOLI)) }
        assertEquals(4_196L, PayRules.settle(PayInput(400_000), germany.copy(church = 8), 2026).cut(PayCutKind.CHURCH)); assertEquals(23_694L, PayRules.settle(PayInput(1_000_000), germany.copy(church = 9), 2026).cut(PayCutKind.CHURCH))
    }

    @Test fun germanyShieldsSurchargesAndSmallJobs() {
        val month = PayRules.settle(PayInput(398_851, favored = 45_094), germany, 2026)
        assertEquals(listOf(32_899L, 30_954L, 8_490L, 4_599L), listOf(PayCutKind.PENSION, PayCutKind.HEALTH, PayCutKind.CARE, PayCutKind.JOBLESS).map { month.cut(it) })
        assertEquals(41_416.0, month.cut(PayCutKind.TAX).toDouble(), 5.0)
        assertEquals(2_171L, PayRules.settle(PayInput(60_300), germany.copy(job = PayJob.MINOR), 2026).total()); assertEquals(0L, PayRules.settle(PayInput(60_300), germany.copy(job = PayJob.MINOR, waived = true), 2026).total())
        val midi = PayRules.settle(PayInput(100_000), germany, 2026); val full = PayRules.settle(PayInput(100_000), germany.copy(job = PayJob.APPRENTICE), 2026)
        assertTrue(midi.total() < full.total()); assertEquals(ShiftPay.rounded(200_000L * 39_700, 139_700).let { share(it, 930) }, midi.cut(PayCutKind.PENSION))
        assertEquals(share(637_500, 270), PayRules.settle(PayInput(900_000), germany, 2027).cut(PayCutKind.CARE)); assertEquals(share(637_500, 180), PayRules.settle(PayInput(900_000), germany.copy(kids = 1), 2027).cut(PayCutKind.CARE))
        val special = PayRules.settle(PayInput(300_000, special = 300_000, months = 10, before = 3_000_000), germany, 2026).cut(PayCutKind.TAX) - PayRules.settle(PayInput(300_000), germany, 2026).cut(PayCutKind.TAX)
        assertTrue("$special", special in 60_000..80_000)
        assertEquals(25_000L, PayRules.settle(PayInput(700_000), germany.copy(private = 25_000), 2026).cut(PayCutKind.HEALTH))
    }

    @Test fun switzerlandUsesOwnRatesForTheRest() {
        val result = PayRules.settle(PayInput(600_000), PayTax(PayLand.CH, source = 500, accident = 120, fund = 30_000), 2026)
        assertEquals(listOf(31_800L, 6_600L, 7_200L, 30_000L, 30_000L), result.cuts.map { it.value })
        assertEquals(share(1_235_000, 110), PayRules.settle(PayInput(1_500_000), PayTax(PayLand.CH), 2026).cut(PayCutKind.ALV))
    }

    private val early = ShiftType("F", "Früh", "F", 0xFFF2B33D, "06:00", "14:00")
    private val night = ShiftType("N", "Nacht", "N", 0xFF6A6FD8, "22:00", "06:00")
    private val free = ShiftType("X", "Frei", "–", 0xFF4CAF50, off = true)
    private fun plan(type: ShiftType, pay: ShiftPay, target: Int = 160 * 60) = ShiftPlan(1, "Plan", listOf(type, free), List(5) { type.id } + listOf("X", "X"), "2026-01-05", target = target, pay = pay).checked()
    private fun hours(plan: ShiftPlan, month: String, holidays: Set<LocalDate> = emptySet()) = ShiftWork.month(plan, YearMonth.parse(month), holidays, berlin)

    @Test fun theShieldFollowsEachLand() {
        val pay = ShiftPay(wage = 2_000, night = 3_000, sunday = 6_000, holiday = 15_000)
        fun relief(land: PayLand, type: ShiftType = night, holidays: Set<LocalDate> = emptySet(), rates: ShiftPay = pay) = hours(plan(type, rates.copy(tax = PayTax(land))), "2026-06", holidays).payout!!.relief
        val shifts = 22
        assertEquals(shifts * 8 * 600L, relief(PayLand.AT).favored)
        assertEquals(shifts * (4 * 500L + 4 * 600L), relief(PayLand.DE).favored)
        val late = early.copy(start = "14:00", end = "22:00"); val evening = pay.copy(nightFrom = "20:00")
        assertEquals(22 * 2 * 600L, relief(PayLand.AT, late, rates = evening).favored); assertEquals(22 * 2 * 500L, relief(PayLand.DE, late, rates = evening).favored)
        assertEquals(0L, relief(PayLand.AT, early.copy(start = "13:00", end = "21:00"), rates = evening).favored)
        val day = LocalDate.parse("2026-06-03")
        assertEquals(8 * 2_500L, relief(PayLand.DE, early, setOf(day)).favored); assertEquals(8 * 3_000L, relief(PayLand.AT, early, setOf(day)).favored)
        val rich = relief(PayLand.DE, night, rates = pay.copy(wage = 6_000)); assertEquals(shifts * (4 * 1_250L + 4 * 1_500L), rich.favored); assertEquals(rich.favored / 2, rich.spared)
        assertTrue(relief(PayLand.AT).nightly); assertFalse(relief(PayLand.AT, early).nightly); assertEquals(0L, relief(PayLand.CH).favored)
    }

    @Test fun oneOffPaymentsRepeatAndReachTheYear() {
        val items = listOf(PayItem(1, PayKind.CHRISTMAS, "2026-11", every = PayEvery.YEAR), PayItem(2, PayKind.HOLIDAY, "2026-06", 296_000, PayEvery.YEAR), PayItem(3, PayKind.UNION, "2026-03", 2_500, PayEvery.MONTH, until = "2026-04"), PayItem(4, PayKind.EXPENSES, "2026-03", 5_000), PayItem(5, PayKind.BENEFIT, "2026-03", 10_000))
        val plan = plan(early, ShiftPay(wage = 1_850, tax = austria, items = items))
        val year = ShiftWork.year(plan, 2026, emptySet(), berlin).associateBy { it.month.monthValue }
        assertEquals(296_000L, year.getValue(11).slip!!.special); assertEquals(296_000L, year.getValue(6).slip!!.special); assertEquals(0L, year.getValue(12).slip!!.special)
        (6..11 step 5).forEach { assertEquals(year.getValue(it).slip, hours(plan, "2026-%02d".format(it)).slip) }
        assertEquals(3_720L, year.getValue(11).slip!!.let { slip -> slip.tax - hours(plan.copy(pay = plan.pay.copy(items = items.drop(1))), "2026-11").slip!!.tax } - year.getValue(6).slip!!.let { slip -> slip.tax - hours(plan.copy(pay = plan.pay.copy(items = items.take(1))), "2026-06").slip!!.tax })
        val march = year.getValue(3).slip!!
        assertEquals(march.pay + 10_000, march.gross); assertEquals(march.gross - 10_000 - march.social - march.tax - 2_500 + 5_000, march.net)
        assertTrue(march.tax < hours(plan.copy(pay = plan.pay.copy(items = items.filter { it.kind != PayKind.UNION })), "2026-03").slip!!.tax)
        assertEquals(0L, year.getValue(5).slip!!.withheld); assertEquals(2, items[2].times(YearMonth.of(2026, 1), YearMonth.of(2027, 12)))
    }

    @Test fun overtimeIsPaidOrBanked() {
        val base = plan(early, ShiftPay(wage = 2_000, overtime = 5_000, tax = austria)).withRecord(LocalDate.parse("2026-03-02"), ShiftRecord("06:00", "16:00", 0))
        val paid = hours(base, "2026-03"); val banked = hours(base.copy(pay = base.pay.copy(flipped = listOf("2026-03"))), "2026-03")
        assertEquals(6_000L, paid.payout!!.total - banked.payout!!.total); assertEquals(2_000L, paid.payout!!.relief.overtime); assertEquals(paid.total, banked.total)
        val out = base.copy(pay = base.pay.copy(items = listOf(PayItem(1, PayKind.OVERTIME, "2026-03", minutes = 120))))
        assertEquals(6_000L, hours(out, "2026-03").slip!!.entries.single().value)
        val end = LocalDate.parse("2026-03-31"); assertEquals(ShiftWork.balance(base, end, berlin)!! - 120, ShiftWork.balance(out, end, berlin)!!)
        val off = base.withDays(LocalDate.parse("2026-03-03"), LocalDate.parse("2026-03-03"), "ZA") { it }
        assertEquals(paid.payout!!.total, hours(off, "2026-03").payout!!.total); assertEquals(paid.total - 480, hours(off, "2026-03").total)
    }

    @Test fun leaveCanCarryTheUsualSurcharges() {
        val pay = ShiftPay(wage = 2_000, night = 2_500, tax = austria, average = true)
        val leave = plan(night, pay).withDays(LocalDate.parse("2026-06-01"), LocalDate.parse("2026-06-05"), "U") { it }
        val june = hours(leave, "2026-06").payout!!
        assertEquals(5 * 8 * 500L, june.average); assertEquals(hours(plan(night, pay), "2026-06").payout!!.total, june.total)
        val sick = hours(plan(night, pay).withDays(LocalDate.parse("2026-06-01"), LocalDate.parse("2026-06-05"), "K") { it }, "2026-06").payout!!
        assertEquals(june.total, sick.total); assertEquals(5 * 8 * 500L, sick.relief.favored - june.relief.favored)
        assertEquals(0L, hours(leave.copy(pay = pay.copy(average = false)), "2026-06").payout!!.average)
    }

    @Test fun austriaTaxesWhatExceedsTheSixth() {
        fun tax(current: Long, special: Long, months: Int = 0) = PayRules.settle(PayInput(current, special, months = months, before = current * months), austria, 2026).cut(PayCutKind.TAX)
        assertEquals(0L, tax(100_000, 200_000)); assertEquals(57_600.0, tax(100_000, 500_000).toDouble(), 100.0)
        assertTrue(tax(120_000, 500_000, 5) > tax(120_000, 240_000, 5) + 50_000)
        assertEquals(500_000.0, (tax(5_000_000, 10_000_000) - tax(5_000_000, 9_000_000)).toDouble(), 20_000.0)
    }

    @Test fun austriaKeepsTheCommuterAllowanceDuringLeave() {
        val plan = plan(early, ShiftPay(wage = 1_850, tax = austria.copy(km = 30, transit = false)))
        fun away(id: String) = hours(plan.withDays(LocalDate.parse("2026-06-01"), LocalDate.parse("2026-06-30"), id) { it }, "2026-06")
        val worked = hours(plan, "2026-06").payout!!.relief.days
        listOf("U", "K").forEach { assertEquals(worked, away(it).payout!!.relief.days) }; assertEquals(0, away("ZA").payout!!.relief.days)
        fun tax(plan: ShiftPlan) = hours(plan, "2026-06").slip!!.tax
        assertEquals(tax(plan), tax(plan.withDays(LocalDate.parse("2026-06-08"), LocalDate.parse("2026-06-30"), "U") { it }))
        val works = plan.copy(types = plan.types + ShiftType("B", "Betriebsurlaub", "B", 0xFF4CAF50, off = true, credit = true), cycle = List(5) { "B" } + listOf("X", "X")); assertEquals(worked, hours(works, "2026-06").payout!!.relief.days)
    }

    @Test fun germanyFollowsTheRulesForSpecialPayments() {
        fun special(current: Long, value: Long, tax: PayTax = germany) = PayRules.settle(PayInput(current, value), tax, 2026)
        fun PayTax.extra(current: Long, value: Long, kind: PayCutKind) = special(current, value, this).cut(kind) - special(current, 0, this).cut(kind)
        assertEquals(17_743L, germany.extra(700_000, 850_000, PayCutKind.SOLI)); assertEquals(15_713L, germany.extra(750_000, 750_000, PayCutKind.SOLI)); assertEquals(17_319L, germany.extra(800_000, 800_000, PayCutKind.SOLI))
        val church = germany.copy(church = 9, halves = 2, kids = 1)
        assertEquals(9_063L, church.extra(400_000, 400_000, PayCutKind.CHURCH)); assertEquals(7_110L, church.copy(grade = 3).extra(400_000, 400_000, PayCutKind.CHURCH))
        listOf(300_000L to 1_711L, 400_000L to 3_693L, 500_000L to 5_918L).forEach { (current, value) -> assertEquals(value.toDouble(), special(current, 0, church.copy(grade = 4)).cut(PayCutKind.CHURCH).toDouble(), 1.0) }
        assertEquals(11_175L, special(100_000, 0, germany.copy(grade = 6)).cut(PayCutKind.TAX))
        fun again(given: Long) = PayRules.settle(PayInput(300_000, 300_000, months = 10, before = 3_000_000, given = given), germany, 2026).cut(PayCutKind.TAX)
        assertEquals(2_100.0, (again(300_000) - again(0)).toDouble(), 100.0)
        assertEquals(PayRules.settle(PayInput(300_000), germany, 2026).cuts, PayRules.settle(PayInput(300_000), germany.copy(grown = 2), 2026).cuts)
        val minor = germany.copy(job = PayJob.MINOR); assertEquals(1_755L, PayRules.settle(PayInput(10_000), minor, 2026).total()); assertEquals(630L, PayRules.settle(PayInput(17_500), minor, 2026).total()); assertEquals(0L, PayRules.settle(PayInput(10_000), minor.copy(waived = true), 2026).total())
    }

    @Test fun germanyTaxesTheYear2027LikeTheYearBeforeForNow() {
        listOf(300_000L, 700_000L, 900_000L).forEach { current ->
            fun year(value: Int) = PayRules.settle(PayInput(current), germany, value)
            assertEquals(year(2026).cut(PayCutKind.TAX), year(2027).cut(PayCutKind.TAX)); assertTrue(year(2026).cut(PayCutKind.CARE) < year(2027).cut(PayCutKind.CARE))
        }
    }

    @Test fun austriaCountsOnlyTheFavouredPartAgainstTheSixth() {
        fun tax(used: PayUsed) = PayRules.settle(PayInput(400_000, 400_000, months = 5, before = 1_000_000 + 400_000, given = 600_000, used = used), austria, 2026).cut(PayCutKind.TAX)
        assertTrue(tax(PayUsed(fixed = 400_000, sixth = 400_000)) < tax(PayUsed(fixed = 400_000, sixth = 600_000)))
        val first = PayRules.settle(PayInput(200_000, 600_000, months = 2, before = 400_000), austria, 2026); assertEquals(400_000L, first.used.sixth)
    }

    @Test fun germanyUsesThePreviousYearForEarlyPayments() {
        fun more(months: Int, special: Long, tax: PayTax = germany) = PayInput(500_000, special, months = months, before = 500_000L * months, used = PayUsed(500_000, 500_000) * months).let { PayRules.settle(it, tax, 2026).cut(PayCutKind.HEALTH) - PayRules.settle(it.copy(special = 0), tax, 2026).cut(PayCutKind.HEALTH) }
        val rate = 730 + germany.extra / 2
        assertEquals(share(500_000, rate).toDouble(), more(2, 500_000).toDouble(), 1.0); assertEquals(share(615_000, rate).toDouble(), more(0, 900_000).toDouble(), 1.0); assertEquals(share(325_000, rate).toDouble(), more(3, 500_000).toDouble(), 1.0)
        val used = PayRules.settle(PayInput(500_000, 500_000, months = 2, before = 1_000_000, used = PayUsed(1_000_000, 1_000_000)), germany, 2026).used; assertEquals(500_000L, used.health)
    }

    @Test fun aPlanStartedDuringTheYearAssumesTheSameJobBefore() {
        listOf(PayLand.AT, PayLand.DE, PayLand.CH).forEach { land ->
            fun slip(from: String) = plan(early, ShiftPay(salary = 400_000, tax = PayTax(land, accident = 150), items = listOf(PayItem(1, PayKind.CHRISTMAS, "2026-11")))).copy(from = from, anchor = "2026-01-05").let { ShiftWork.month(it, YearMonth.of(2026, 11), emptySet(), berlin).slip to ShiftWork.year(it, 2026, emptySet(), berlin).single { month -> month.month == YearMonth.of(2026, 11) }.slip }
            val whole = slip("2026-01-01"); val late = slip("2026-11-01"); assertEquals("$land", whole.first!!.net, late.first!!.net); assertEquals(late.first, late.second)
        }
    }

    @Test fun privatelyInsuredInClassSixHasNoProvision() {
        val six = germany.copy(grade = 6); fun tax(value: PayTax) = PayRules.settle(PayInput(300_000), value, 2026).cut(PayCutKind.TAX)
        assertEquals(tax(six.copy(private = 10_000)), tax(six.copy(private = 50_000))); assertTrue(tax(six.copy(private = 50_000)) > tax(six))
    }

    @Test fun anExportAcrossTheYearsMatchesEveryMonth() {
        val plan = plan(early, ShiftPay(salary = 400_000, tax = austria, items = listOf(PayItem(1, PayKind.BONUS, "2026-12", 100_000), PayItem(2, PayKind.BONUS, "2027-01", 100_000)))).copy(from = "2026-01-01")
        val slips = ShiftExports.build(plan, LocalDate.parse("2026-12-01"), LocalDate.parse("2027-01-31"), emptyMap(), berlin).slips
        assertEquals(listOf("2026-12", "2027-01").map { hours(plan, it).slip }, slips)
    }

    @Test fun thePayPeriodDecidesWhetherOvertimeIsBanked() {
        val base = plan(early, ShiftPay(wage = 2_000, cut = 15, tax = austria)).withDays(LocalDate.parse("2026-01-24"), LocalDate.parse("2026-01-24"), "F") { it }; val end = LocalDate.parse("2026-02-14")
        fun balance(vararg flipped: String) = ShiftWork.balance(base.copy(pay = base.pay.copy(flipped = flipped.toList())), end, berlin)!!
        assertEquals(balance(), balance("2026-01")); assertEquals(balance() + 480, balance("2026-02"))
    }

    @Test fun germanyCapsOnlyWhatOwesContributions() {
        fun care(favored: Long): Long {
            val month = PayInput(550_000 + favored, favored = favored); val used = PayRules.settle(month, germany, 2026).used
            val all = (1..10).fold(PayUsed()) { sum, _ -> sum + used }
            fun cuts(special: Long) = PayRules.settle(month.copy(special = special, months = 10, before = month.current * 10, used = all), germany, 2026).let { it.cut(PayCutKind.HEALTH) + it.cut(PayCutKind.CARE) }
            return cuts(550_000) - cuts(0)
        }
        assertEquals(care(0), care(45_000)); assertEquals(38_328.0, care(45_000).toDouble(), 2.0)
    }

    @Test fun everyMonthMatchesTheYearAndTheExport() {
        listOf(PayLand.AT, PayLand.DE, PayLand.CH).forEach { land ->
            val pay = ShiftPay(salary = 1_000_000, tax = PayTax(land, accident = 150), items = listOf(PayItem(1, PayKind.BONUS, "2026-03", 4_000_000), PayItem(2, PayKind.CHRISTMAS, "2026-11", every = PayEvery.YEAR)))
            val plan = plan(early, pay).copy(from = "2026-01-01", anchor = "2026-01-01"); val year = ShiftWork.year(plan, 2026, emptySet(), berlin)
            assertEquals(12, year.size); year.forEach { assertEquals("$land ${it.month}", it.slip, ShiftWork.month(plan, it.month, emptySet(), berlin).slip) }
            val export = ShiftExports.build(plan, LocalDate.parse("2026-01-01"), LocalDate.parse("2026-12-31"), emptyMap(), berlin); assertEquals(year.map { it.slip }, export.slips)
            if (land == PayLand.CH) { assertEquals(share(14_820_000, 110).toDouble(), year.sumOf { it.slip!!.result.cut(PayCutKind.ALV) }.toDouble(), 6.0); assertTrue(year.all { it.slip!!.result.cut(PayCutKind.ALV) > 0 }) }
            assertTrue(ShiftWork.quick(plan, YearMonth.of(2026, 11), emptySet(), berlin).let { it.pending && it.slip == null })
        }
    }

    @Test fun nothingIsPaidOutsideThePlan() {
        val pay = ShiftPay(wage = 2_000, tax = PayTax(PayLand.CH, fund = 30_000), items = listOf(PayItem(1, PayKind.CHRISTMAS, "2026-11", every = PayEvery.YEAR), PayItem(2, PayKind.OVERTIME, "2026-08", every = PayEvery.MONTH, minutes = 120)))
        val plan = plan(early, pay).copy(end = "2026-08-31")
        assertNull(hours(plan, "2026-11").slip); assertNotNull(hours(plan, "2026-08").slip); assertNull(hours(plan, "2020-01").slip)
        assertEquals(ShiftWork.balance(plan, LocalDate.parse("2026-08-31"), berlin), ShiftWork.balance(plan, LocalDate.parse("2026-12-31"), berlin))
    }

    @Test fun paidOvertimeLeavesTheHoursAccount() {
        val base = plan(early, ShiftPay(wage = 2_000, overtime = 5_000, tax = austria)).withRecord(LocalDate.parse("2026-03-02"), ShiftRecord("06:00", "16:00", 0)); val end = LocalDate.parse("2026-03-31")
        fun balance(pay: ShiftPay) = ShiftWork.balance(base.copy(pay = pay), end, berlin)!!
        assertEquals(balance(base.pay.copy(banked = true)) - 120, balance(base.pay)); assertEquals(balance(base.pay), balance(base.pay.copy(banked = true, flipped = listOf("2026-03"))))
        assertEquals(balance(base.pay.copy(banked = true)), balance(base.pay.withoutAmounts()))
        val out = base.copy(pay = base.pay.copy(items = listOf(PayItem(1, PayKind.OVERTIME, "2026-03", minutes = 120))))
        assertEquals(ShiftWork.balance(out, end, berlin), ShiftExports.build(out.copy(pay = out.pay.withoutAmounts()), LocalDate.parse("2026-03-01"), end, emptyMap(), berlin, whole = out).balance)
    }

    @Test fun anExtraShiftWithoutTimesLeavesTheHoursAccountToo() {
        val base = plan(early, ShiftPay(wage = 2_000, tax = austria)).withDays(LocalDate.parse("2026-03-07"), LocalDate.parse("2026-03-07"), "F") { it }; val end = LocalDate.parse("2026-03-31")
        fun balance(banked: Boolean, last: LocalDate = end) = ShiftWork.balance(base.copy(pay = base.pay.copy(banked = banked)), last, berlin)!!
        assertEquals(balance(true) - 480, balance(false)); assertEquals(balance(true, LocalDate.parse("2026-03-06")), balance(false, LocalDate.parse("2026-03-06")))
    }

    @Test fun aMonthlyHardshipAllowanceIsFreeOnlyOnce() {
        val pay = ShiftPay(wage = 2_000, average = true, tax = austria, allowances = listOf(ShiftAllowance("Schmutz", 20_000, AllowanceUnit.MONTH, tax = AllowanceTax.FAVORED)))
        assertEquals(20_000L, hours(plan(early, pay).withDays(LocalDate.parse("2026-06-01"), LocalDate.parse("2026-06-05"), "K") { it }, "2026-06").payout!!.relief.favored)
    }

    @Test fun theExtraShiftNeedsAReallyFreeDay() {
        val plan = plan(early, ShiftPay(wage = 2_000)).withDays(LocalDate.parse("2026-06-10"), LocalDate.parse("2026-06-10"), "ZA") { it }
        assertEquals(LocalDate.parse("2026-06-06"), PaySlips.extraDay(plan, YearMonth.of(2026, 6), LocalDate.parse("2026-06-01")))
    }

    @Test fun aPartOfAMonthIncludesTheAverageForLeave() {
        val pay = ShiftPay(wage = 2_000, night = 2_500, average = true); val leave = plan(night, pay).withDays(LocalDate.parse("2026-04-07"), LocalDate.parse("2026-04-08"), "U") { it }
        fun export(plan: ShiftPlan, first: String = "2026-04-02") = ShiftExports.build(plan, LocalDate.parse(first), LocalDate.parse("2026-04-30"), emptyMap(), berlin)
        val with = export(leave); val without = export(leave.copy(pay = pay.copy(average = false)))
        assertTrue(with.payout!!.average > 0); assertEquals(with.payout!!.average, with.payout!!.total - without.payout!!.total)
        fun lines(export: ShiftExport) = ShiftExports.summary(export, ShiftExportLabels(), java.util.Locale.GERMANY).toMap()
        assertTrue("Durchschnitt für Urlaub und Krankheit (EUR)" in lines(with)); assertFalse("Durchschnitt für Urlaub und Krankheit (EUR)" in lines(without)); assertTrue("Durchschnitt für Urlaub und Krankheit (EUR)" in lines(export(leave, "2026-04-01")))
    }

    @Test fun switchingTheDefaultKeepsThePast() {
        val first = YearMonth.of(2026, 1); val now = YearMonth.of(2026, 6); val start = ShiftPay(wage = 100, flipped = listOf("2026-03", "2026-08"))
        val next = start.banking(true, first, now)
        (1..5).forEach { assertEquals(start.banks(YearMonth.of(2026, it)), next.banks(YearMonth.of(2026, it))) }; assertTrue((6..12).all { next.banks(YearMonth.of(2026, it)) })
        assertEquals(start, start.banking(false, first, now)); assertEquals(start.copy(flipped = listOf("2026-03")), next.banking(false, first, now))
        assertEquals(listOf("2026-05", "2026-06"), ShiftPay().banking(YearMonth.of(2026, 5), true).banking(now, true).banking(now, true).flipped); assertEquals(emptyList<String>(), ShiftPay(flipped = listOf("2026-05")).banking(YearMonth.of(2026, 5), false).flipped)
        val saved = start.copy(items = listOf(PayItem(1, PayKind.BONUS, "2026-05", 100))); assertEquals(saved.copy(night = 100), start.copy(night = 100, flipped = emptyList()).basedOn(saved))
    }

    @Test fun smallThingsAroundEntriesHold() {
        assertTrue(PayItem(1, PayKind.BONUS, "2026-05", 100, PayEvery.ONCE, until = "2026-04").checked().at(YearMonth.of(2026, 5)))
        assertEquals("2026-05", PayItem(1, PayKind.BONUS, "2026-05", 100, PayEvery.MONTH, until = "2026-05").checked().until)
        ShiftPay(wage = 100, settled = List(21) { "average" }).checked(); assertEquals(ShiftPay.MAX_WAGE, ShiftPay(salary = ShiftPay.MAX_WAGE).hourly(LocalDate.parse("2026-01-01"), 10, false))
        val out = plan(early, ShiftPay(wage = 3_000, tax = austria, items = listOf(PayItem(1, PayKind.OVERTIME, "2026-05", minutes = 600), PayItem(2, PayKind.CHRISTMAS, "2026-05"))))
        fun values(scale: Int) = ShiftWork.month(out, YearMonth.of(2026, 5), emptySet(), berlin, scale).slip!!.entries.map { it.value }
        assertEquals(values(100)[0], values(50)[0]); assertEquals(ShiftPay.rounded(values(100)[1], 2), values(50)[1])
        val rich = plan(early, ShiftPay(wage = 2_000, tax = austria, items = List(2) { PayItem(it + 1, PayKind.BONUS, "2026-05", 2_000_000_000) })); hours(rich, "2026-05").slip!!.let { assertEquals(it.specialNet, it.netOf(PayKind.BONUS)) }
        val away = plan(early, ShiftPay()).copy(cycle = listOf("F", "X")).withDays(LocalDate.parse("2026-05-05"), LocalDate.parse("2026-05-06"), "K") { it }.withDays(LocalDate.parse("2026-05-01"), LocalDate.parse("2026-05-10"), "ZA") { it }
        assertTrue(away.overrides.values.count { it == "ZA" } in 4..5); assertTrue("K" in away.overrides.values)
        val part = plan(early, ShiftPay(wage = 2_000, deduct = 3_200, tax = austria)); fun net(plan: ShiftPlan) = ShiftExports.summary(ShiftExports.build(plan, LocalDate.parse("2026-04-02"), LocalDate.parse("2026-04-30"), emptyMap(), berlin), ShiftExportLabels(), java.util.Locale.GERMANY).toMap()["Netto geschätzt (EUR)"]
        assertNull(net(part)); assertNotNull(net(part.copy(pay = part.pay.copy(tax = PayTax()))))
    }

    @Test fun aTemplateHasNoGapsFromExceptions() {
        val pay = ShiftPay(wage = 2_000, items = listOf(PayItem(1, PayKind.UNION, "2026-01", 2_000, PayEvery.MONTH, skip = listOf("2026-03")), PayItem(2, PayKind.UNION, "2026-03", 3_000, of = 1)))
        assertEquals(listOf(2_000), plan(early, pay).asTemplate(1, "Vorlage").pay.items.filter { it.at(YearMonth.parse("2026-03")) }.map { it.amount })
    }

    @Test fun aSwappedShiftIsPaidOnceWhenTheDayOffIsEnteredAsOff() {
        val base = plan(early, ShiftPay(wage = 2_000)); val saturday = LocalDate.parse("2026-03-07"); val off = LocalDate.parse("2026-04-08"); val end = LocalDate.parse("2026-04-30")
        val swapped = base.withDays(saturday, saturday, "F") { it }.withRecord(saturday, ShiftRecord(offset = true)).withDays(off, off, "X") { it }
        fun total(plan: ShiftPlan) = listOf("2026-03", "2026-04").sumOf { hours(plan, it).payout!!.total }
        assertEquals(total(base), total(swapped)); assertEquals(ShiftWork.balance(base, end, berlin), ShiftWork.balance(swapped, end, berlin))
    }

    @Test fun everythingSurvivesTheBackup() {
        val pay = ShiftPay(salary = 300_000, tax = PayTax(PayLand.DE, PayJob.APPRENTICE, 1, 2, 50, true, 30, false, true, true, 10_000, 3, 9, 250, true, true, 3, true, 5_000, 120, 130, 140), average = true, banked = true, flipped = listOf("2026-05"), settled = listOf("bonus"),
            items = listOf(PayItem(1, PayKind.OTHER, "2026-05", 500, PayEvery.MONTH, name = "Parkplatz", until = "2026-09"), PayItem(2, PayKind.OVERTIME, "2026-05", minutes = 90)), slips = mapOf("2026-05" to PaySheet(10_000, 300_000, null, 0, 200_000)), allowances = listOf(ShiftAllowance("Schmutz", 100, AllowanceUnit.HOUR, tax = AllowanceTax.FAVORED)))
        val plan = plan(early, pay)
        assertEquals(listOf(plan), ShiftCodec.read(JSONArray(ShiftCodec.json(listOf(plan)).toString())))
        fun version(plan: ShiftPlan) = JSONObject(CalendarFiles.backup(emptyList(), shifts = listOf(plan))).getInt("version")
        assertEquals(10, version(plan)); assertEquals(9, version(plan(early, ShiftPay(salary = 300_000)))); assertEquals(10, version(plan(early, ShiftPay(salary = 300_000_000))))
        assertEquals(listOf(plan), CalendarFiles.readCalendarBackup(CalendarFiles.backup(emptyList(), shifts = listOf(plan))).shifts)
        plan.asTemplate(1, "Vorlage").pay.let { assertEquals(1, it.items.size); assertTrue(it.slips.isEmpty()); assertEquals(pay.tax, it.tax) }
        assertThrows(IllegalArgumentException::class.java) { PayItem(1, PayKind.BONUS, "2026-05").checked() }; assertThrows(IllegalArgumentException::class.java) { PayTax(church = 7).checked() }
        assertEquals(PayLand.AT, plan(early, ShiftPay(wage = 100)).landed(PayLand.AT).pay.tax.land); assertEquals(PayLand.DE, plan.landed(PayLand.AT).pay.tax.land)
    }

    @Test fun theExportCarriesCutsAndEntriesOnlyForWholeMonths() {
        val pay = ShiftPay(wage = 2_000, night = 2_500, tax = austria, average = true, items = listOf(PayItem(1, PayKind.BONUS, "2026-04", 50_000), PayItem(2, PayKind.COUNCIL, "2026-04", 850, PayEvery.MONTH), PayItem(3, PayKind.EXPENSES, "2026-04", 3_000, name = "Taggeld")))
        val worked = plan(night, pay).withDays(LocalDate.parse("2026-04-07"), LocalDate.parse("2026-04-08"), "U") { it }; val labels = ShiftExportLabels()
        fun lines(first: String, last: String) = ShiftExports.summary(ShiftExports.build(worked, LocalDate.parse(first), LocalDate.parse(last), emptyMap(), berlin), labels, java.util.Locale.GERMANY).toMap()
        fun text(value: Long) = ShiftExports.decimal(value, java.util.Locale.GERMANY)
        val april = hours(worked, "2026-04").slip!!; val one = lines("2026-04-01", "2026-04-30")
        assertEquals(text(april.gross), one["Brutto gesamt (EUR)"]); assertEquals(text(april.net), one["Netto geschätzt (EUR)"]); assertEquals("-" + text(april.tax), one["Lohnsteuer (EUR)"]); assertEquals("-8,50", one["Betriebsratsumlage (EUR)"]); assertEquals("30,00", one["Taggeld (EUR)"]); assertEquals("500,00", one["Prämie (EUR)"]); assertTrue(labels.average + " (EUR)" in one)
        assertEquals(text(april.net + hours(worked, "2026-05").slip!!.net), lines("2026-04-01", "2026-05-31")["Netto geschätzt (EUR)"])
        val partial = lines("2026-04-02", "2026-04-30"); assertFalse("Netto geschätzt (EUR)" in partial); assertFalse("Prämie (EUR)" in partial)
    }
}

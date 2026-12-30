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
        assertEquals(cents("4461.08") - cents("4408.91"), tax(austria.copy(kids = 1)) - tax(austria.copy(kids = 1, single = true))); assertEquals(16_668L, tax(austria) - tax(austria.copy(kids = 1)))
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
            val before = PayInput(300_000, months = months, before = 300_000L * months, given = given)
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
        assertEquals(6_000L, paid.payout!!.total - banked.payout!!.total); assertEquals(120, banked.payout!!.saved); assertEquals(2_000L, paid.payout!!.relief.overtime); assertEquals(paid.total, banked.total)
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

    @Test fun everythingSurvivesTheBackup() {
        val pay = ShiftPay(salary = 300_000, tax = PayTax(PayLand.DE, PayJob.APPRENTICE, 1, 2, true, true, 30, false, true, true, 10_000, 3, 9, 250, true, true, 3, true, 5_000, 120, 130, 140), average = true, banked = true, flipped = listOf("2026-05"), settled = listOf("bonus"),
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

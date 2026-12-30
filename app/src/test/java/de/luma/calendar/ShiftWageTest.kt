package de.luma.calendar

import de.luma.calendar.data.*
import de.luma.calendar.model.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class ShiftWageTest {
    private val berlin = ZoneId.of("Europe/Berlin")
    private val monday = LocalDate.parse("2026-03-02")
    private val early = ShiftType("F", "Früh", "F", 0xFFF2B33D, "06:00", "14:00")
    private val night = ShiftType("N", "Nacht", "N", 0xFF6A6FD8, "22:00", "06:00")
    private val free = ShiftType("X", "Frei", "–", 0xFF4CAF50, off = true)
    private fun week(type: ShiftType, pay: ShiftPay = ShiftPay(), target: Int = 0) = ShiftPlan(1, "Plan", listOf(type, free), List(5) { type.id } + listOf("X", "X"), monday.toString(), target = target, pay = pay).checked()
    private fun month(plan: ShiftPlan, month: String, holidays: Set<LocalDate> = emptySet()) = ShiftWork.month(plan, YearMonth.parse(month), holidays, berlin)
    private fun minutes(type: ShiftType, date: LocalDate, pay: ShiftPay, holidays: Set<LocalDate> = emptySet()) = ShiftWork.minutes(ShiftDay(date, type, 0, null, false), holidays, berlin, pay)

    @Test fun decemberExampleAddsUp() {
        val pay = ShiftPay(wage = 1850, night = 2500, saturday = 1000, sunday = 5000, overtime = 2500, deduct = 3200)
        val models = ShiftPresets.plan(1, ShiftPresets.models.first(), LocalDate.parse("2026-07-29"), { it }, "Plan")
        val plan = models.copy(target = 160 * 60, pay = pay, types = models.types.map { if (it.off || it.minutes == 0) it else it.copy(pause = 30, bonus = if (it.id == "N") 600 else 0) })
            .let { base -> base.withRecord(base.days(LocalDate.parse("2026-12-01"), LocalDate.parse("2027-01-01")).first { it.type?.id == "F" }.date, ShiftRecord("06:00", "15:30", 30)) }.checked()
        val account = month(plan, "2026-12"); val payout = account.payout!!
        assertEquals(22, account.shifts); assertEquals(22 * 450 + 90, account.total)
        assertEquals(account.total * 1850L / 60, payout.base!!); assertEquals(90, payout.extras.single { it.kind == ShiftExtraKind.OVERTIME }.minutes)
        assertEquals(694L, payout.extras.single { it.kind == ShiftExtraKind.OVERTIME }.value)
        assertEquals(account.counts.entries.single { it.key.id == "N" }.value * 600L, payout.bonuses.single().value)
        assertEquals(payout.base!! + payout.extras.sumOf { it.value } + payout.bonuses.sumOf { it.value }, payout.total)
        assertEquals(Math.round(payout.total * .68), payout.net)
    }

    @Test fun theBreakLeavesHoursAndTheWindowItFallsInto() {
        val plain = minutes(night, monday, ShiftPay(night = 2500)); assertEquals(480, plain.night)
        assertEquals(450, minutes(night.copy(pause = 30), monday, ShiftPay(night = 2500)).night)
        val window = ShiftPay(night = 2500, nightFrom = "00:00", nightTo = "04:00")
        assertEquals(210, minutes(night.copy(pause = 30, pauseAt = "01:00"), monday, window).night); assertEquals(240, minutes(night.copy(pause = 30, pauseAt = "04:30"), monday, window).night)
        assertEquals(450, night.copy(pause = 30).paid); assertEquals(month(week(early), "2026-04").total - 22 * 30, month(week(early.copy(pause = 30)), "2026-04").total)
        assertThrows(IllegalArgumentException::class.java) { early.copy(pause = 480).checked() }
    }

    @Test fun deepNightReplacesTheNightRateAndSaturdayCounts() {
        val pay = ShiftPay(wage = 2000, night = 2500, deep = 4000, saturday = 1000)
        val friday = monday.plusDays(4)
        val plan = ShiftPlan(1, "Plan", listOf(night, free), listOf("N") + List(6) { "X" }, friday.toString(), end = friday.toString(), pay = pay).checked()
        val extras = month(plan, "2026-03").payout!!.extras.associate { it.kind to (it.minutes to it.value) }
        assertEquals(240 to 2000L, extras[ShiftExtraKind.NIGHT]); assertEquals(240 to 3200L, extras[ShiftExtraKind.DEEP]); assertEquals(360 to 1200L, extras[ShiftExtraKind.SATURDAY])
        val both = month(plan.copy(pay = pay.copy(holiday = 10000)), "2026-03", setOf(friday.plusDays(1))).payout!!.extras.associate { it.kind to it.minutes }
        assertEquals(360, both[ShiftExtraKind.HOLIDAY]); assertEquals(0, both[ShiftExtraKind.SATURDAY] ?: 0)
    }

    @Test fun raisesOnlyTouchDaysFromTheirDate() {
        val plan = week(early, ShiftPay(wage = 1000, raises = listOf(ShiftRaise("2026-05-01", 2000), ShiftRaise("2026-04-16", 1500))))
        assertEquals(22 * 8 * 1000L, month(plan, "2026-03").payout!!.base)
        val april = month(plan, "2026-04").payout!!
        assertEquals(11 * 8 * 1000L + 11 * 8 * 1500L, april.base); assertEquals(listOf(1000, 1500), april.parts.map { it.rate }.sorted())
        assertEquals(month(plan, "2026-05").total / 60 * 2000L, month(plan, "2026-05").payout!!.base)
    }

    @Test fun aSalaryStaysTheSameAndIsSharedByDay() {
        val plan = week(early, ShiftPay(salary = 300000, sunday = 5000, overtime = 2500), target = 160 * 60)
        assertEquals(300000L, month(plan, "2026-04").payout!!.base); assertEquals(300000L, month(plan, "2026-05").payout!!.base)
        assertEquals(290323L, month(plan, "2026-03").payout!!.base)
        val longer = month(plan.withRecord(LocalDate.parse("2026-04-01"), ShiftRecord("06:00", "15:00", 0)), "2026-04").payout!!
        assertEquals(1875, plan.pay.hourly(monday, plan.target, false))
        assertEquals(60 to 2344L, longer.extras.single { it.kind == ShiftExtraKind.OVERTIME }.let { it.minutes to it.value }); assertEquals(302344L, longer.total)
        assertTrue(month(plan.copy(target = 0).withRecord(LocalDate.parse("2026-04-01"), ShiftRecord("06:00", "15:00", 0)), "2026-04").payout!!.unrated)
    }

    @Test fun thePayPeriodMayStartInsideTheMonth() {
        assertEquals(LocalDate.parse("2026-03-16") to LocalDate.parse("2026-04-15"), ShiftPayroll.range(YearMonth.of(2026, 4), 16))
        assertEquals(YearMonth.of(2027, 1), ShiftPayroll.month(LocalDate.parse("2026-12-16"), 16)); assertEquals(YearMonth.of(2026, 12), ShiftPayroll.month(LocalDate.parse("2026-12-15"), 16))
        val plan = week(early, ShiftPay(wage = 1000, cut = 16))
        assertEquals(23 * 480, month(plan, "2026-04").total)
        assertEquals((1..12).sumOf { month(plan, "2026-%02d".format(it)).total }, ShiftWork.year(plan, 2026, emptySet(), berlin).sumOf { it.total })
    }

    @Test fun recordedTimesReplaceThePlanAndLeaveWithTheShift() {
        val day = monday.plusDays(1)
        val plan = week(early.copy(pause = 30)).withRecord(day, ShiftRecord("07:00", "17:00", 60, "Vertretung"))
        assertEquals(540, plan.day(day).paid); assertEquals(90, plan.day(day).overtime); assertEquals("07:00", plan.day(day).start)
        assertEquals(450, plan.day(day.plusDays(1)).paid); assertEquals(plan, plan.withRecord(day.plusDays(2), ShiftRecord()))
        val event = ShiftEngine.events(listOf(plan), day, day.plusDays(1), berlin).single(); assertTrue(event.start, event.start.endsWith("07:00")); assertTrue(event.end, event.end.endsWith("17:00"))
        assertEquals(listOf(ShiftRecord(note = "Vertretung")), plan.withDays(day, day, "X") { it }.records.values.toList()); assertEquals(1, plan.withDays(day, day, "F") { it }.records.size)
        assertThrows(IllegalArgumentException::class.java) { plan.withRecord(day, ShiftRecord("07:00", "08:00", 60)) }
    }

    @Test fun theQuickBalanceMatchesDayByDay() {
        val rule = ShiftBreak("Regie", "2026-06-01", 3, ShiftEvery.MONTHS, 21, listOf("F", "F", "F", "F", "F", "X", "X"), byWeekday = true)
        val plans = listOf(week(night, target = 9600), week(night.copy(pause = 45, pauseAt = "02:30"), target = 2310).copy(weekly = true), week(early, target = 9600).copy(breaks = listOf(rule)),
            week(night, target = 9600).withDays(monday.plusDays(9), monday.plusDays(12), "U") { it }.withRecord(monday.plusDays(3), ShiftRecord("20:00", "07:00", 30)))
        val last = LocalDate.parse("2027-11-30")
        plans.forEach { plan ->
            val slow = generateSequence(monday) { it.plusDays(1) }.takeWhile { it <= last }.sumOf { ShiftWork.period(plan, it, it, emptySet(), berlin).total }
            assertEquals(slow, ShiftWork.total(plan, monday, last, berlin))
        }
    }

    @Test fun plansBackupAndTemplatesKeepEverything() {
        val pay = ShiftPay(wage = 1850, night = 2500, saturday = 1000, deep = 4000, deepFrom = "00:00", deepTo = "05:00", overtime = 2500, deduct = 3200, cut = 16, raises = listOf(ShiftRaise("2027-01-01", 1920)), allowances = listOf(ShiftAllowance("Schichtzulage", 10500), ShiftAllowance("Spätzulage", 1000, AllowanceUnit.PERCENT, listOf("F"))))
        val plan = week(early.copy(pause = 30, pauseAt = "10:00", bonus = 600), pay).withRecord(monday, ShiftRecord("06:00", "15:00", 30, "länger")).checked()
        assertEquals(listOf(plan), ShiftCodec.read(JSONArray(ShiftCodec.json(listOf(plan)).toString())))
        fun version(plans: List<ShiftPlan>, templates: List<ShiftPlan> = emptyList()) = CalendarFiles.backup(emptyList(), shifts = plans, shiftTemplates = templates)
        assertEquals(9, JSONObject(version(listOf(plan))).getInt("version")); assertTrue(JSONObject(version(listOf(week(early)))).getInt("version") < 9)
        val template = plan.asTemplate(1, "Vorlage"); assertTrue(template.records.isEmpty() && template.overrides.isEmpty()); assertEquals(pay, template.pay)
        val back = CalendarFiles.readCalendarBackup(version(listOf(plan), listOf(template)))
        assertEquals(listOf(plan), back.shifts); assertEquals(listOf(template), back.shiftTemplates)
        assertEquals(monday.plusDays(7).toString(), template.started(4, "Neu", monday.plusDays(7)).from)
    }

    @Test fun allowancesCountPerMonthShiftHourAndPercent() {
        val all = listOf(ShiftAllowance("Schicht", 10500), ShiftAllowance("Fahrt", 350, AllowanceUnit.SHIFT), ShiftAllowance("Schmutz", 75, AllowanceUnit.HOUR, listOf("F")), ShiftAllowance("Spät", 1000, AllowanceUnit.PERCENT, listOf("F")), ShiftAllowance("Fremd", 500, AllowanceUnit.SHIFT, listOf("N")))
        val plan = week(early.copy(pause = 30), ShiftPay(wage = 2000)).let { it.copy(types = it.types + night, pay = it.pay.copy(allowances = all)) }.checked()
        val april = month(plan, "2026-04").payout!!
        assertEquals(listOf(10500L, 22 * 350L, 12375L, 33000L, 0L), april.allowances.map { it.value }); assertEquals(330000L + 10500 + 7700 + 12375 + 33000, april.total)
        assertEquals(Math.round(10500 * 30 / 31.0), month(plan, "2026-03").payout!!.allowances.first().value)
        val holiday = month(plan.withDays(LocalDate.parse("2026-04-01"), LocalDate.parse("2026-04-03"), "U") { it }, "2026-04").payout!!
        assertEquals(19 * 350L, holiday.allowances[1].value); assertEquals(10500L, holiday.allowances[0].value)
        assertEquals(listOf("Schicht", "Fahrt", "Schmutz", "Spät"), plan.copy(types = plan.types - night).checked().pay.allowances.map { it.name })
        assertTrue(month(plan.copy(pay = plan.pay.copy(wage = 0, night = 2500)), "2026-04").payout!!.allowances.isEmpty())
        assertThrows(IllegalArgumentException::class.java) { plan.copy(pay = ShiftPay(wage = 1000, allowances = listOf(ShiftAllowance(" ", 100)))).checked() }
        assertEquals(3200, ShiftPay.deduction(300000, 204000)); assertNull(ShiftPay.deduction(100, 200)); assertNull(ShiftPay.deduction(0, 0)); assertEquals(0, ShiftPay.deduction(100, 100))
    }

    @Test fun orderAndNightlyPause() {
        val items = listOf(1L, 2L, 3L)
        assertEquals(listOf(3L, 1L, 2L), arranged(items, listOf(3L, 9L, 1L)) { it }); assertSame(items, arranged(items, emptyList()) { it }); assertEquals(listOf(2L, 3L, 1L), moved(items, 0, 2)); assertEquals(items, moved(items, 0, 5))
        assertEquals(18, (0..23).count { de.luma.calendar.integrations.connectionHour(it) }); assertFalse(de.luma.calendar.integrations.connectionHour(5))
    }
}

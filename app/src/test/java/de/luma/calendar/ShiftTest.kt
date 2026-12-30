package de.luma.calendar

import de.luma.calendar.model.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class ShiftTest {
    private fun d(v: String) = LocalDate.parse(v)
    private val model = ShiftPresets.models.first()
    private fun plan(breaks: List<ShiftBreak> = emptyList(), overrides: Map<String, String> = emptyMap()) =
        ShiftPresets.plan(1, model, d("2026-01-01"), { it }).let { it.copy(types = it.types + ShiftPresets.types.getValue("R"), breaks = breaks, overrides = overrides) }.checked()
    private fun codes(p: ShiftPlan, from: String, days: Int) = p.days(d(from), d(from).plusDays(days.toLong())).joinToString("") { it.type?.id ?: "." }

    @Test fun threeByThreeRotationRepeatsEveryTwelveDays() {
        assertEquals("FFFSSSNNNXXXFFFSSSNNNXXX", codes(plan(), "2026-01-01", 24))
        assertEquals("FFFSSS", codes(plan(), "2026-01-13", 6))
        assertEquals("........", codes(plan(), "2025-12-24", 8))
    }

    @Test fun storedMittagTypeIsShownAsSpaet() {
        val stored = ShiftCodec.json(plan()).put("types", org.json.JSONArray().put(org.json.JSONObject().put("id", "M").put("name", "Mittag").put("short", "M").put("color", 0xFFE8743B).put("start", "14:00").put("end", "22:00")))
            .put("cycle", org.json.JSONArray(listOf("M")))
        val type = ShiftCodec.read(stored).types.single()
        assertEquals("Spät", type.name); assertEquals("S", type.short); assertEquals("M", type.id)
    }

    @Test fun regiePhaseEveryThreeMonthsResumesWithSpaetAndThenFrueh() {
        val regie = ShiftBreak("Regie", "2026-03-02", 3, ShiftEvery.MONTHS, 21, listOf("R", "R", "R", "R", "R", "X", "X"), byWeekday = true, position = 3)
        val p = plan(listOf(regie))
        assertEquals("RRRRRXXRRRRRXXRRRRRXX", codes(p, "2026-03-02", 21))
        assertEquals("SSSNNNXXXFFFSSS", codes(p, "2026-03-23", 15))
        assertEquals(d("2026-06-02"), regie.starts(d("2026-12-31")).elementAt(1))
        assertEquals("R", p.day(d("2026-06-02")).type?.id)
        assertEquals("S", p.day(d("2026-06-23")).type?.id)
        assertEquals(3, p.day(d("2026-06-23")).position)
        assertNotNull(p.day(d("2026-06-10")).phase)
    }

    @Test fun pauseContinuesWhereInterruptedAndContinueKeepsCounting() {
        val base = ShiftBreak("Kur", "2026-01-05", 6, ShiftEvery.MONTHS, 7, listOf("X"))
        assertEquals("FFFS", codes(plan(), "2026-01-01", 4))
        assertEquals("XXXXXXXSSN", codes(plan(listOf(base.copy(resume = ShiftResume.PAUSE))), "2026-01-05", 10))
        assertEquals(codes(plan(), "2026-01-12", 12), codes(plan(listOf(base.copy(resume = ShiftResume.CONTINUE))), "2026-01-12", 12))
    }

    @Test fun overridesChangeSingleDaysWithoutMovingTheRotation() {
        val p = plan(overrides = mapOf("2026-01-02" to "X", "2026-01-03" to ""))
        assertEquals("FX.SSS", codes(p, "2026-01-01", 6))
        assertTrue(p.day(d("2026-01-02")).changed)
    }

    @Test fun nightAndTwentyFourHourShiftsEndNextDayAndCountHours() {
        val zone = ZoneId.of("Europe/Vienna")
        val night = ShiftEngine.events(listOf(plan()), d("2026-01-07"), d("2026-01-08"), zone).single()
        assertEquals("2026-01-07T22:00", night.start); assertEquals("2026-01-08T06:00", night.end)
        assertTrue(ShiftEngine.isShift(night)); assertFalse(ShiftEngine.isShift(Event(id = 1, title = "x", start = night.start, end = night.end)))
        assertEquals(1440, ShiftPresets.types.getValue("D").minutes)
        assertEquals(0, ShiftPresets.types.getValue("X").minutes)
        assertEquals(9 * 8 * 60, plan().days(d("2026-01-01"), d("2026-01-13")).mapNotNull { it.type }.sumOf { it.minutes })
        assertTrue(ShiftEngine.events(listOf(plan().copy(enabled = false)), d("2026-01-01"), d("2026-02-01")).isEmpty())
        val free = ShiftEngine.events(listOf(plan()), d("2026-01-10"), d("2026-01-11")).single()
        assertTrue(free.allDay)
    }

    @Test fun everyPresetIsValidAndCodecRoundTrips() {
        ShiftPresets.models.forEachIndexed { i, m -> ShiftPresets.plan(i + 1L, m, d("2026-05-01"), { it }) }
        val regie = ShiftBreak("Regie", "2026-03-02", 3, ShiftEvery.MONTHS, 21, listOf("R", "R", "R", "R", "R", "X", "X"), byWeekday = true, position = 3, until = "2030-01-01")
        val p = plan(listOf(regie), mapOf("2026-02-01" to "X")).copy(end = "2031-01-01").checked()
        assertEquals(listOf(p), ShiftCodec.read(org.json.JSONArray(ShiftCodec.json(listOf(p)).toString())))
    }

    @Test fun invalidPlansAreRejected() {
        val tooLong = ShiftBreak("Regie", "2026-03-02", 1, ShiftEvery.WEEKS, 21, listOf("X"))
        assertThrows(IllegalArgumentException::class.java) { plan(listOf(tooLong)) }
        assertThrows(IllegalArgumentException::class.java) { plan().copy(cycle = listOf("Z")).checked() }
        assertThrows(IllegalArgumentException::class.java) { plan(overrides = mapOf("2026-01-01" to "Z")) }
    }
    @Test fun rotationRunsThroughYearEndLeapDayAndMonthEnds() {
        val p = plan()
        assertEquals("NNXXXF", codes(p, "2027-12-29", 6))
        assertEquals("X", p.day(d("2028-02-29")).type?.id)
        assertEquals(9, p.day(d("2028-02-29")).position)
        assertEquals("F", p.day(d("2028-03-03")).type?.id)
        val days = p.days(d("2027-12-25"), d("2028-01-08"))
        assertEquals((0 until 14).map { Math.floorMod(java.time.temporal.ChronoUnit.DAYS.between(d("2026-01-01"), d("2027-12-25").plusDays(it.toLong())), 12L).toInt() }, days.map { it.position })
        val monthEnd = ShiftBreak("Regie", "2026-01-31", 3, ShiftEvery.MONTHS, 7, listOf("R"))
        assertEquals(listOf(d("2026-01-31"), d("2026-04-30"), d("2026-07-31"), d("2026-10-31"), d("2027-01-31")), monthEnd.starts(d("2027-02-01")).toList())
    }

    @Test fun phaseThatStartedBeforeThePlanStillApplies() {
        val regie = ShiftBreak("Regie", "2025-12-22", 3, ShiftEvery.MONTHS, 21, listOf("R"), position = 3)
        val p = plan(listOf(regie))
        assertEquals("R", p.day(d("2026-01-01")).type?.id)
        assertNotNull(p.day(d("2026-01-11")).phase)
        assertEquals("SSSNNN", codes(p, "2026-01-12", 6))
    }

    @Test fun nightShiftsKeepWallClockTimesAcrossDaylightSaving() {
        val zone = ZoneId.of("Europe/Berlin")
        val night = ShiftType("N", "Nacht", "N", 0xFF6A6FD8, "22:00", "06:00")
        val p = ShiftPlan(1, "N", listOf(night), listOf("N"), "2026-01-01").checked()
        val spring = ShiftEngine.events(listOf(p), d("2026-03-28"), d("2026-03-29"), zone).single()
        assertEquals("2026-03-29T06:00", spring.end)
        assertEquals(7 * 60, ShiftWork.span(p.day(d("2026-03-28")), zone)!!.let { java.time.Duration.between(it.first, it.second).toMinutes().toInt() })
        assertEquals(9 * 60, ShiftWork.span(p.day(d("2026-10-24")), zone)!!.let { java.time.Duration.between(it.first, it.second).toMinutes().toInt() })
    }

    @Test fun startDateInFutureOrPastAndPositionCanBeSetForAReferenceDay() {
        val future = plan().copy(from = "2026-02-01").checked()
        assertEquals("....", codes(future, "2026-01-28", 4).take(4))
        assertEquals(d("2026-02-01"), future.referenceDate(d("2026-01-10")))
        val started = future.withPositionAt(d("2026-02-01"), 0)
        assertEquals("FFFSSS", codes(started, "2026-02-01", 6))
        assertEquals(d("2026-03-10"), plan().referenceDate(d("2026-03-10")))
        val moved = plan().withPositionAt(d("2026-03-10"), 4)
        assertEquals(4, moved.positionAt(d("2026-03-10")))
        assertEquals(5, moved.positionAt(d("2026-03-11")))
        val regie = ShiftBreak("Regie", "2026-03-02", 3, ShiftEvery.MONTHS, 21, listOf("R"), position = 3)
        val withRegie = plan(listOf(regie))
        assertEquals(d("2026-03-23"), withRegie.referenceDate(d("2026-03-10")))
        val shifted = withRegie.withPositionAt(d("2026-03-25"), 0)
        assertEquals(withRegie.anchor, shifted.anchor)
        assertEquals(10, shifted.breaks.single().position)
        assertEquals(0, shifted.positionAt(d("2026-03-25")))
        assertEquals(codes(withRegie, "2026-01-01", 60), codes(shifted, "2026-01-01", 60))
    }

    @Test fun vacationRangeReplacesOnlyWorkingDaysAndCountsPlannedHours() {
        val p = plan().withDays(d("2026-01-01"), d("2026-01-14"), "U")
        assertTrue(p.types.single { it.id == "U" }.credit)
        assertEquals("UUUUUUUUUXXXUU", codes(p, "2026-01-01", 14))
        assertEquals(11, p.overrides.size)
        val hours = ShiftWork.month(p, java.time.YearMonth.of(2026, 1), emptySet(), ZoneId.of("Europe/Berlin"))
        val normal = ShiftWork.month(plan(), java.time.YearMonth.of(2026, 1), emptySet(), ZoneId.of("Europe/Berlin"))
        assertEquals(normal.planned, hours.total)
        assertEquals(11 * 480, hours.credited)
        assertEquals(11, hours.counts.entries.single { it.key.id == "U" }.value)
        val back = p.withDays(d("2026-01-03"), d("2026-01-05"), null)
        assertEquals("UUFSSUUUUXXXUU", codes(back, "2026-01-01", 14))
        assertEquals("X", p.withDays(d("2026-01-02"), d("2026-01-02"), "X").day(d("2026-01-02")).type?.id)
        assertEquals("F", plan().withDays(d("2026-01-02"), d("2026-01-02"), "F").day(d("2026-01-02")).type?.id)
        assertTrue(plan().withDays(d("2026-01-02"), d("2026-01-02"), "F").overrides.isEmpty())
        assertEquals("S", plan().withDays(d("2026-01-10"), d("2026-01-10"), "S").day(d("2026-01-10")).type?.id)
        val sick = plan().withDays(d("2026-01-02"), d("2026-01-02"), "K") { if (it == "Krank") "Sick" else it }
        assertEquals("Sick", sick.type("K")?.name)
    }

    @Test fun olderStoredPlansAreRepairedInsteadOfLost() {
        val good = plan()
        val old = ShiftCodec.json(good.copy(types = good.types + ShiftPresets.types.getValue("U").copy(credit = false)))
        old.getJSONArray("types").let { a -> (0 until a.length()).forEach { a.getJSONObject(it).remove("credit") } }
        old.put("overrides", org.json.JSONObject().put("2026-01-02", "Z").put("2026-01-03", "X"))
        val read = ShiftCodec.read(old)
        assertTrue(read.type("U")!!.credit)
        assertEquals(mapOf("2026-01-03" to "X"), read.overrides)
        val broken = ShiftCodec.json(good.copy(id = 2)).put("cycle", org.json.JSONArray())
        val (plans, skipped) = ShiftCodec.readTolerant(org.json.JSONArray().put(ShiftCodec.json(good)).put(broken))
        assertEquals(listOf(good), plans); assertEquals(1, skipped)
    }

    @Test fun severalPlansAtOnceGetSeparateCalendarsAndEvents() {
        val a = plan(); val b = plan().copy(id = 2, name = "Partner", anchor = "2025-12-26").checked()
        val events = ShiftEngine.events(listOf(a, b), d("2026-01-01"), d("2026-01-02"))
        assertEquals(2, events.map { it.id }.distinct().size)
        assertEquals(setOf("Früh · Mein Schichtplan", "Nacht · Partner"), events.map { it.title }.toSet())
        assertEquals(setOf(1L, 2L), events.map { ShiftEngine.planOf(it) }.toSet())
        assertEquals(ShiftEngine.calendars(listOf(a, b)).size, ShiftEngine.calendars(listOf(a, b)).map { it.id }.distinct().size)
    }

    @Test fun sicknessReplacesVacationOverSeveralDays() {
        val p = plan().withDays(d("2026-01-01"), d("2026-01-14"), "U").withDays(d("2026-01-02"), d("2026-01-02"), "X").withDays(d("2026-01-02"), d("2026-01-11"), "K")
        assertEquals("UXKKKKKKKXXXUU", codes(p, "2026-01-01", 14))
        assertEquals("UXKKKKKKKXXXUU", codes(p.withDays(d("2026-01-01"), d("2026-01-14"), "U"), "2026-01-01", 14))
    }
    @Test fun movingASplitPhaseKeepsItsFirstOccurrence() {
        val split = ShiftBreak("Regie", "2026-03-02", 3, ShiftEvery.MONTHS, 21, listOf("F"), since = "2026-06-02")
        assertEquals(listOf("2026-06-01", "2026-09-01"), split.startingAt(d("2026-03-01")).starts(d("2026-09-30")).map { it.toString() }.toList())
        assertEquals(listOf("2026-07-02", "2026-10-02"), split.startingAt(d("2026-04-02")).starts(d("2026-10-31")).map { it.toString() }.toList())
        assertEquals(listOf("2026-07-01", "2026-10-01"), split.startingAt(d("2026-07-01")).starts(d("2026-10-31")).map { it.toString() }.toList())
        assertEquals("2026-04-02", split.copy(since = null).startingAt(d("2026-04-02")).starts(d("2026-04-30")).single().toString())
    }
    @Test fun onlyOnePartnerPlanIsShownAtATime() {
        val plans = listOf(plan().copy(id = 1), plan().copy(id = 2, partner = true), plan().copy(id = 3, partner = true, enabled = false))
        assertEquals(listOf(true, false, true), ShiftPartner.enabled(plans, 3, true).map { it.enabled })
        assertEquals(listOf(false, true, false), ShiftPartner.enabled(plans, 1, false).map { it.enabled })
    }

    @Test fun aLongerRhythmKeepsTodayButNeverTouchesASpecialPhase() {
        val today = LocalDate.parse("2026-12-30"); val plain = ShiftPresets.plan(1, ShiftPresets.models[0], LocalDate.parse("2026-06-01"), { it }); val at = plain.positionAt(today)
        assertEquals(at, plain.withCycle(plain.cycle + "F", today).positionAt(today)); assertEquals(minOf(at!!, 10), plain.withCycle(plain.cycle.dropLast(1), today).positionAt(today))
        val regie = ShiftBreak("Regie", "2026-07-06", 3, ShiftEvery.MONTHS, 21, listOf("X")); val longer = plain.copy(breaks = listOf(regie)).withCycle(plain.cycle + "F", today)
        assertEquals(13, longer.cycle.size); assertEquals(listOf(regie), longer.breaks); assertEquals(0, longer.day(LocalDate.parse("2027-01-27")).position)
        val later = plain.copy(breaks = listOf(regie.copy(first = "2027-02-01", position = 11))); assertEquals(at, later.withCycle(plain.cycle + "F", today).positionAt(today)); assertEquals(10, later.withCycle(plain.cycle.dropLast(1), today).breaks.single().position)
    }

    @Test fun theShownMonthLeadsToAPayPeriodWithShifts() {
        val plan = ShiftPresets.plan(1, ShiftPresets.models[0], LocalDate.parse("2026-06-01"), { it }).let { it.copy(pay = it.pay.copy(cut = 15)) }
        fun month(text: String) = java.time.YearMonth.parse(text)
        val today = LocalDate.parse("2026-12-30")
        assertEquals(month("2027-01"), plan.periodOf(month("2026-12"), today)); assertEquals(month("2026-12"), plan.periodOf(month("2026-11"), today)); assertEquals(month("2026-12"), plan.periodOf(month("2026-12"), LocalDate.parse("2026-12-10")))
        assertEquals(month("2026-10"), plan.copy(end = "2026-10-10").periodOf(month("2026-10"), today)); assertEquals(month("2027-02"), plan.copy(from = "2027-01-20").periodOf(month("2027-01"), LocalDate.parse("2026-12-10")))
        assertEquals(month("2026-12"), plan.copy(pay = plan.pay.copy(cut = 1)).periodOf(month("2026-12"), today))
    }
}

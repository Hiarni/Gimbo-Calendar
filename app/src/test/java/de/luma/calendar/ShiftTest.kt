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
}

package de.luma.calendar

import de.luma.calendar.data.ShiftExportPdf
import de.luma.calendar.data.ShiftStore
import de.luma.calendar.model.*
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import android.graphics.Bitmap
import android.graphics.Canvas
import java.time.*
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ShiftExportPartnerTest {
    private val berlin = ZoneId.of("Europe/Berlin")
    private val de = Locale.GERMANY
    private fun d(v: String) = LocalDate.parse(v)
    private val early = ShiftType("F", "Früh", "F", 0xFFF2B33D, "06:00", "14:00")
    private val late = ShiftType("S", "Spät", "S", 0xFFE8743B, "14:00", "22:00")
    private val night = ShiftType("N", "Nacht", "N", 0xFF6A6FD8, "22:00", "06:00")
    private val free = ShiftType("X", "Frei", "–", 0xFF4CAF50, off = true)
    private val vacation = ShiftType("U", "Urlaub", "U", 0xFF2BB673, off = true, credit = true)
    private val sick = ShiftType("K", "Krank", "K", 0xFFB0B0B0, off = true, credit = true)
    private fun plan(id: Long, types: List<ShiftType>, cycle: String, anchor: String, vararg overrides: Pair<String, String>) =
        ShiftPlan(id, "Plan $id", types, cycle.map { it.toString() }, anchor, overrides = overrides.toMap()).checked()

    @Test fun exportMatchesHoursAccountWithNightAcrossMidnightSundayHolidayAndMonthBoundary() {
        val p = plan(1, listOf(night, free), "NX", "2026-03-02").copy(target = 40 * 60, weekly = true).checked()
        val holidays = mapOf(d("2026-03-04") to "Testtag", d("2026-03-15") to "Ostern")
        val march = ShiftWork.account(p, YearMonth.of(2026, 3), holidays.keys, berlin)
        val export = ShiftExports.build(p, d("2026-03-01"), d("2026-03-31"), holidays, berlin)
        with(export.period) {
            assertEquals(march.planned, worked); assertEquals(march.night, night); assertEquals(march.sunday, sunday)
            assertEquals(march.holiday, holiday); assertEquals(march.holidayShifts, holidayShifts); assertEquals(march.target, target)
            assertEquals(march.total - march.target!!, difference)
        }
        assertEquals(march.balance, export.balance)
        assertEquals(ShiftWork.account(p, YearMonth.of(2026, 4), holidays.keys, berlin).balance, ShiftExports.build(p, d("2026-04-01"), d("2026-04-30"), holidays, berlin).balance)
        val first = export.period.days.first { it.day.date == d("2026-03-02") }
        assertEquals(LocalTime.of(22, 0), first.start!!.toLocalTime()); assertEquals(d("2026-03-03"), first.end!!.toLocalDate())
        assertEquals(480, first.minutes.worked); assertEquals(480, first.minutes.night)
        val boundary = ShiftExports.build(p, d("2026-03-02"), d("2026-03-30"), holidays, berlin).period.days.last()
        assertEquals(d("2026-03-30"), boundary.day.date); assertEquals(480, boundary.minutes.worked); assertEquals(480, boundary.minutes.night)
        val saturday = export.period.days.first { it.day.date == d("2026-03-14") }
        assertEquals(480, saturday.minutes.worked); assertEquals(360, saturday.minutes.sunday); assertEquals(360, saturday.minutes.holiday)
        assertEquals(3086, ShiftWork.target(p, d("2026-02-20"), d("2026-03-10")))
        assertEquals(ShiftWork.target(p, YearMonth.of(2026, 3)), ShiftWork.target(p, d("2026-03-01"), d("2026-03-31")))
        val row = ShiftExports.rows(export, ShiftExportLabels(), de).first { it[0] == "04.03.2026" }
        assertEquals(listOf("04.03.2026", "Mi.", "Nacht", "22:00", "06:00", "8,00", "8,00", "", "2,00", "", "", "Testtag"), row)
    }

    @Test fun vacationAndSickAreCreditedLikeTheHoursAccount() {
        val p = plan(1, listOf(early, late, free, vacation, sick), "FSX", "2026-01-01", "2026-01-07" to "U", "2026-01-08" to "K", "2026-01-09" to "X").copy(target = 160 * 60).checked()
        val account = ShiftWork.account(p, YearMonth.of(2026, 1), emptySet(), berlin)
        val export = ShiftExports.build(p, d("2026-01-01"), d("2026-01-31"), emptyMap(), berlin)
        assertEquals(account.credited, export.period.credited)
        assertEquals(480 + 480, export.period.credited)
        assertEquals(account.total, export.period.total)
        assertEquals(account.balance, export.balance)
        val rows = ShiftExports.rows(export, ShiftExportLabels(), de)
        assertEquals("Urlaub", rows[6][9]); assertEquals("8,00", rows[6][10]); assertEquals("", rows[6][5]); assertTrue(rows[6][11].contains("geändert"))
        assertEquals("Krank", rows[7][9]); assertEquals("8,00", rows[7][10])
        assertEquals("", rows[8][9]); assertEquals("", rows[8][10])
        val sunday = export.period.days.first { it.day.date == d("2026-01-04") }
        assertEquals(sunday.minutes.worked, sunday.minutes.sunday)
    }

    @Test fun csvUsesSemicolonsBomDecimalCommaAndEscapesText() {
        val p = plan(1, listOf(early, free), "FX", "2026-01-01").copy(name = "Team; \"A\"", target = 100 * 60).checked()
        val export = ShiftExports.build(p, d("2026-01-01"), d("2026-01-31"), mapOf(d("2026-01-01") to "Neujahr"), berlin)
        val csv = ShiftExports.csv(export, ShiftExportLabels(), de)
        assertTrue(csv.startsWith("\uFEFFDatum;Tag;Schicht;Beginn;Ende;Stunden;"))
        val lines = csv.removePrefix("\uFEFF").split("\r\n")
        assertEquals(12, lines[0].split(';').size)
        assertEquals("01.01.2026;Do.;Früh;06:00;14:00;8,00;;;8,00;;;Neujahr", lines[1])
        assertTrue(lines.contains("Schichtplan;\"Team; \"\"A\"\"\""))
        assertTrue(lines.any { it.startsWith("Summe;;;;;128,00;") })
        assertTrue(lines.contains("Differenz;28,00"))
        val english = ShiftExports.csv(export, ShiftExportLabels(), Locale.UK)
        assertTrue(english.contains("2026-01-01;Thu;Früh;06:00;14:00;8.00;"))
        assertEquals("'=SUM(A1)", ShiftExports.cell("=SUM(A1)"))
        assertEquals("\"'-1;2\"", ShiftExports.cell("-1;2"))
        assertEquals("-1,50", ShiftExports.cell("-1,50", text = false))
        assertEquals("\"a\nb\"", ShiftExports.cell("a\nb"))
        assertEquals("\" x\"", ShiftExports.cell(" x"))
        assertEquals("0,33", ShiftExports.number(20, de)); assertEquals("−1,50", ShiftExports.number(-90, de, signed = true)); assertEquals("+2,00", ShiftExports.number(120, de, signed = true))
        assertEquals("Team-A-2026-01-01-2026-01-31.csv", ShiftExports.fileName(p, d("2026-01-01"), d("2026-01-31"), "csv"))
        assertThrows(IllegalArgumentException::class.java) { ShiftExports.build(p, d("2026-01-01"), d("2027-01-02"), emptyMap()) }
        assertEquals(366, ShiftExports.build(p, d("2026-01-01"), d("2027-01-01"), emptyMap()).period.days.size)
        assertThrows(IllegalArgumentException::class.java) { ShiftExports.build(p, d("2026-02-01"), d("2026-01-31"), emptyMap()) }
    }

    @Test fun aLongSummaryContinuesOnFurtherPages() {
        for (lines in listOf(0, 1, 46, 47, 48, 95, 200)) {
            val summary = ShiftExportPdf.layout(31, lines).filter { it.summary }
            assertEquals((0 until lines).toList(), summary.flatMap { it.lines.toList() })
            assertTrue(summary.all { 62f + ShiftExportPdf.summaryHeight(it.lines.count()) <= 800f || it.rows.count() > 0 })
        }
        val pay = ShiftPay(wage = 2_000, tax = PayTax(PayLand.AT), items = (1..60).map { PayItem(it, PayKind.EXPENSES, "2026-01", 100, name = "Fahrt $it") })
        val plan = plan(1, listOf(early, free), "FFFFFXX", "2026-01-05").copy(pay = pay).checked()
        val export = ShiftExports.build(plan, d("2026-01-01"), d("2026-01-31"), emptyMap(), berlin); val drawn = ArrayList<Pair<String, Float>>()
        val canvas = object : Canvas(Bitmap.createBitmap(ShiftExportPdf.WIDTH, ShiftExportPdf.HEIGHT, Bitmap.Config.ARGB_8888)) { override fun drawText(text: String, x: Float, y: Float, paint: android.graphics.Paint) { drawn += text to y } }
        ShiftExportPdf.draw(export, ShiftExportLabels(), de, d("2026-02-01")) { _, paint -> paint(canvas) }
        val summary = ShiftExports.summary(export, ShiftExportLabels(), de, signed = true)
        assertTrue(summary.size > 60); summary.forEach { (label, _) -> assertTrue(label, drawn.any { it.first == label && it.second <= 800f }) }
        assertEquals(1, drawn.count { it.first == ShiftExportLabels().sum })
    }

    @Test fun pdfIsWrittenOnSeveralA4Pages() {
        val single = ShiftExportPdf.layout(31, 5)
        assertEquals(1, single.size); assertEquals(0..30, single.single().rows); assertTrue(single.single().summary)
        val year = ShiftExportPdf.layout(366, 5)
        assertTrue(year.size > 5)
        assertEquals((0 until 366).toList(), year.flatMap { it.rows.toList() })
        assertEquals(listOf(true), year.filter { it.summary }.map { it.summary }); assertTrue(year.last().summary)
        val p = plan(1, listOf(early, late, night, free, vacation), "FFSSNNXX", "2026-01-01", "2026-03-03" to "U").copy(target = 38 * 60, weekly = true).checked()
        val export = ShiftExports.build(p, d("2026-01-01"), d("2026-12-31"), mapOf(d("2026-05-01") to "Tag der Arbeit"), berlin)
        val inked = ArrayList<Int>()
        val pages = ShiftExportPdf.draw(export, ShiftExportLabels(), de, d("2026-12-20")) { index, paint ->
            val bitmap = Bitmap.createBitmap(ShiftExportPdf.WIDTH, ShiftExportPdf.HEIGHT, Bitmap.Config.ARGB_8888)
            paint(Canvas(bitmap))
            val pixels = IntArray(bitmap.width * bitmap.height).also { bitmap.getPixels(it, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height) }
            assertEquals(inked.size, index)
            inked += pixels.count { it != 0 }
        }
        assertEquals(year.size, pages)
        assertEquals(year.size, inked.size)
        assertTrue(inked.all { it > 500 })
    }

    @Test fun emptyAndFreePlansExportWithoutErrors() {
        val p = plan(1, listOf(free), "X", "2026-01-01")
        val export = ShiftExports.build(p, d("2025-12-01"), d("2025-12-31"), emptyMap(), berlin)
        assertEquals(0, export.period.total); assertNull(export.period.target); assertNull(export.balance)
        assertTrue(ShiftExports.rows(export, ShiftExportLabels(), de).all { it[2].isEmpty() })
        assertTrue(ShiftExports.csv(export, ShiftExportLabels(), de).contains("Summe;;;;;0,00;0,00;0,00;0,00;;0,00;"))
        assertEquals(1, ShiftExportPdf.draw(export, ShiftExportLabels(), de, d("2026-01-01")) { _, paint -> paint(Canvas(Bitmap.createBitmap(ShiftExportPdf.WIDTH, ShiftExportPdf.HEIGHT, Bitmap.Config.ARGB_8888))) })
        assertNull(ShiftPartner.view(emptyList(), d("2026-01-01"), d("2026-02-01")))
        assertNull(ShiftPartner.view(listOf(p), d("2026-01-01"), d("2026-02-01")))
        assertNull(ShiftPartner.view(listOf(p.copy(partner = true)), d("2026-01-01"), d("2026-01-01")))
    }

    @Test fun partnerPlanIsMarkedSeparatelyAndCommonFreeDaysAreFound() {
        val mine = plan(1, listOf(early, free), "FFFFFXX", "2026-01-05", "2026-01-12" to "X", "2026-01-13" to "X")
        val partner = plan(2, listOf(late, free, vacation), "XXSSSSS", "2026-01-05", "2026-01-12" to "U").copy(name = "Anna", partner = true).checked()
        val view = ShiftPartner.view(listOf(mine, partner), d("2026-01-05"), d("2026-01-19"))!!
        assertEquals("Anna", view.plan.name)
        assertEquals("S", view[d("2026-01-07")]?.type?.id)
        assertFalse(view[d("2026-01-07")]!!.together)
        assertNull(view[d("2026-01-05")])
        assertNull(view[d("2026-01-13")]!!.type)
        assertTrue(view[d("2026-01-12")]!!.together)
        assertEquals("U", view[d("2026-01-12")]?.type?.id)
        assertEquals(setOf(d("2026-01-12"), d("2026-01-13")), view.days.filterValues { it.together }.keys)
        assertEquals(ShiftWork.freeTogether(listOf(mine, partner), d("2026-01-05"), d("2026-01-19")).flatMap { (a, b) -> generateSequence(a) { it.plusDays(1) }.takeWhile { it <= b }.toList() }.toSet(),
            view.days.filterValues { it.together }.keys)
        assertTrue(ShiftPartner.view(listOf(mine, partner.copy(enabled = false)), d("2026-01-05"), d("2026-01-19")) == null)
        assertTrue(ShiftPartner.view(listOf(partner), d("2026-01-05"), d("2026-01-19"))!!.days.values.none { it.together })
        assertTrue(ShiftEngine.events(listOf(mine, partner), d("2026-01-05"), d("2026-01-12")).all { ShiftEngine.planOf(it) == 1L })
        assertTrue(ShiftEngine.events(listOf(mine, partner), d("2026-01-05"), d("2026-01-12")).none { it.title.contains("·") })
        assertTrue(ShiftEngine.calendars(listOf(mine, partner)).all { it.id > ShiftEngine.CALENDAR_BASE - 200 })
        assertEquals(listOf(mine, partner), ShiftCodec.read(JSONArray(ShiftCodec.json(listOf(mine, partner)).toString())))
        assertFalse(ShiftCodec.read(ShiftCodec.json(partner).apply { remove("partner") }).partner)
        val ben = partner.copy(id = 3, name = "Ben")
        assertEquals(listOf(false, false, true), ShiftPartner.saved(listOf(mine, partner), ben).map { it.partner })
        assertEquals(listOf(mine, partner.copy(enabled = false)), ShiftPartner.saved(listOf(mine, partner), partner.copy(enabled = false)))
        assertEquals(listOf(mine.copy(name = "Neu"), partner), ShiftPartner.saved(listOf(mine, partner), mine.copy(name = "Neu")))
        assertEquals(7, Regex("BEGIN:VEVENT").findAll(ShiftStore.ics(partner, d("2026-01-05"), d("2026-01-12"), berlin)).count())
    }
}

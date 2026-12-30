package de.luma.calendar

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import de.luma.calendar.data.*
import de.luma.calendar.model.*
import de.luma.calendar.ui.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ShiftRulesTest {
    private val berlin = ZoneId.of("Europe/Berlin")
    private val saturday = LocalDate.parse("2026-03-07")
    private val early = ShiftType("F", "Früh", "F", 0xFFF2B33D, "06:00", "14:00")
    private val night = ShiftType("N", "Nacht", "N", 0xFF6A6FD8, "22:00", "06:00")
    private val free = ShiftType("X", "Frei", "–", 0xFF4CAF50, off = true)
    private fun single(type: ShiftType, date: LocalDate, pay: ShiftPay = ShiftPay()) = ShiftPlan(1, "Plan", listOf(type, free), listOf(type.id), date.toString(), end = date.toString(), pay = pay).checked()
    private fun day(plan: ShiftPlan, date: LocalDate) = ShiftWork.period(plan, date, date, emptySet(), berlin).days.single()
    private fun week(pay: ShiftPay = ShiftPay()) = ShiftPlan(1, "Plan", listOf(early, free), List(5) { "F" } + listOf("X", "X"), "2026-03-02", pay = pay).checked()

    @Test fun aLateStartAfterMidnightBelongsToTheNextDay() {
        val plan = single(night, saturday, ShiftPay(wage = 2000, sunday = 5000)).withRecord(saturday, ShiftRecord("00:30", "06:00"))
        val row = day(plan, saturday)
        assertEquals(LocalDateTime.parse("2026-03-08T00:30"), row.start!!.toLocalDateTime()); assertEquals(330, row.minutes.sunday); assertEquals(330, row.minutes.worked)
        val event = ShiftEngine.events(listOf(plan), saturday, saturday.plusDays(1), berlin).single()
        assertEquals("2026-03-08T00:30", event.start); assertEquals("2026-03-08T06:00", event.end); assertEquals(saturday, ShiftEngine.dateOf(event))
        assertEquals(330, ShiftWork.total(plan, saturday, saturday, berlin))
    }
    @Test fun anEarlyStartBeforeMidnightBelongsToTheDayBefore() {
        val plan = single(night.copy(start = "00:00", end = "06:00"), saturday, ShiftPay(wage = 2000, saturday = 1000)).withRecord(saturday, ShiftRecord("23:30", "06:00"))
        val row = day(plan, saturday)
        assertEquals(LocalDateTime.parse("2026-03-06T23:30"), row.start!!.toLocalDateTime()); assertEquals(360, row.minutes.saturday)
        val event = ShiftEngine.events(listOf(plan), saturday, saturday.plusDays(1), berlin).single()
        assertEquals("2026-03-06T23:30", event.start); assertEquals(saturday, ShiftEngine.dateOf(event))
    }
    @Test fun aMovedShiftIsShownOnItsPlannedDay() {
        val sunday = saturday.plusDays(1); val nights = ShiftPlan(1, "Plan", listOf(night, free), listOf("N"), saturday.toString(), end = sunday.toString()).checked().withRecord(sunday, ShiftRecord("00:30", "06:00"))
        val event = ShiftEngine.events(listOf(nights), saturday, sunday.plusDays(1), berlin).last(); assertEquals("2026-03-09T00:30", event.start)
        val occurrence = ShiftEngine.moved(listOf(event), saturday, sunday.plusDays(1), berlin).single()
        assertTrue(onDay(occurrence, sunday, berlin)); assertFalse(onDay(occurrence, sunday.plusDays(1), berlin))
        assertTrue(ShiftEngine.moved(listOf(event), sunday.plusDays(1), sunday.plusDays(8), berlin).isEmpty())
    }
    @Test fun completelyMovedTimesTakeTheNearestNight() {
        fun start(from: String, to: String, begin: String, end: String) = day(single(ShiftType("T", "Dienst", "T", 0xFF4C8BF5, from, to), saturday).withRecord(saturday, ShiftRecord(begin, end)), saturday).start!!.toLocalDate()
        assertEquals(saturday.plusDays(1), start("16:00", "00:00", "00:30", "04:00")); assertEquals(saturday.plusDays(1), start("14:00", "22:00", "00:30", "04:00"))
        assertEquals(saturday.minusDays(1), start("00:00", "06:00", "20:00", "23:30")); assertEquals(saturday.minusDays(1), start("03:00", "11:00", "22:00", "01:00"))
        assertEquals(saturday, start("06:00", "14:00", "00:30", "04:00")); assertEquals(saturday, start("06:00", "14:00", "18:00", "23:00")); assertEquals(saturday, start("06:00", "14:00", "22:00", "23:30"))
        assertEquals(saturday, start("22:00", "06:00", "06:00", "14:00")); assertEquals(saturday, start("22:00", "06:00", "14:00", "20:00"))
    }
    @Test fun anExtraShiftIsOvertimeUnlessItIsTakenAsTimeOff() {
        val free = saturday; val pay = ShiftPay(wage = 2000, salary = 300_000, overtime = 5000)
        val plan = week(pay).withDays(free, free, "F"); val extra = day(plan, free)
        assertEquals("Mehrarbeit", extra.day.extra); assertEquals(480, extra.minutes.overtime)
        val payout = ShiftPayroll.payout(plan, ShiftWork.period(plan, free, free, emptySet(), berlin))!!
        assertEquals(24_000L, payout.extras.single { it.kind == ShiftExtraKind.OVERTIME }.value)
        val rest = plan.withRecord(free, ShiftRecord(offset = true)); assertEquals("Ersatzruhe", day(rest, free).day.extra); assertEquals(0, day(rest, free).minutes.overtime)
        assertEquals(ShiftWork.total(plan, free, free, berlin), ShiftWork.total(rest, free, free, berlin)); assertEquals(480, ShiftWork.total(rest, free, free, berlin))
        assertEquals(600, day(plan.withRecord(free, ShiftRecord("06:00", "16:00")), free).minutes.overtime); assertEquals(120, day(plan.withRecord(free, ShiftRecord("06:00", "16:00", offset = true)), free).minutes.overtime)
        assertEquals(rest, ShiftCodec.read(ShiftCodec.json(listOf(rest)).getJSONObject(0)))
        assertTrue(rest.withDays(free, free, null).records.isEmpty()); assertNull(day(week(pay), free).day.extra)
        val monday = LocalDate.parse("2026-03-02"); assertNull(week(pay).withDays(monday, monday, "X").day(monday).extra); assertEquals(0, day(week(pay), monday).minutes.overtime)
        val export = ShiftExports.build(rest, free, free, emptyMap(), berlin); assertTrue(ShiftExports.rows(export, ShiftExportLabels(), java.util.Locale.GERMAN).single().last().contains("Ersatzruhe"))
    }
    @Test fun extraWorkIsPaidWithoutASupplementAndInRealHours() {
        val pay = ShiftPay(wage = 2000, salary = 300_000); val month = YearMonth.of(2026, 3)
        val plan = week(pay).withDays(saturday, saturday, "F")
        val payout = ShiftPayroll.payout(plan, ShiftWork.period(plan, month.atDay(1), month.atEndOfMonth(), emptySet(), berlin))!!
        assertEquals(16_000L, payout.extras.single().value); assertEquals(290_323L + 16_000, payout.total)
        val quarter = ShiftPayroll.payout(plan, ShiftWork.period(plan, month.atDay(1), month.plusMonths(2).atEndOfMonth(), emptySet(), berlin))!!
        assertEquals(890_323L + 16_000, quarter.total); assertEquals(480, quarter.extras.single().minutes)
        assertTrue(ShiftPayroll.payout(week(pay), ShiftWork.period(week(pay), month.atDay(1), month.atEndOfMonth(), emptySet(), berlin))!!.extras.isEmpty())
        for ((date, worked) in listOf("2026-03-28" to 420, "2026-10-24" to 540)) LocalDate.parse(date).let { d ->
            val nights = ShiftPlan(1, "Plan", listOf(night, free), listOf("X"), "2026-01-01", pay = pay).checked().withDays(d, d, "N")
            assertEquals(worked, day(nights, d).minutes.worked); assertEquals(worked, day(nights, d).minutes.overtime)
        }
    }
    @Test fun otherTimesStayOnTheirDay() {
        fun start(type: ShiftType, from: String, to: String) = day(single(type, saturday).withRecord(saturday, ShiftRecord(from, to)), saturday).start!!.toLocalDate()
        assertEquals(saturday, start(night, "20:00", "04:00")); assertEquals(saturday, start(early, "22:00", "06:00")); assertEquals(saturday, start(early, "15:00", "23:00"))
        assertEquals(saturday, start(ShiftType("D", "Dienst", "D", 0xFF4C8BF5, "07:00", "07:00"), "08:00", "07:00")); assertEquals(saturday, start(ShiftType("T", "Tag", "T", 0xFF4C8BF5), "23:00", "01:00"))
    }
    @Test fun movedNightsKeepTheirLengthWhenTheClockChanges() {
        val date = LocalDate.parse("2026-10-24")
        val plan = single(night, date).withRecord(date, ShiftRecord("00:30", "06:00"))
        assertEquals(390, day(plan, date).minutes.worked); assertEquals(390, ShiftWork.total(plan, date, date, berlin))
    }
    @Test fun aFixedBreakKeepsItsClockTimeWhenTheClockChanges() {
        val date = LocalDate.parse("2026-10-24")
        val minutes = day(single(night.copy(pause = 30, pauseAt = "04:00"), date, ShiftPay(wage = 2000, night = 2500, deep = 4000)), date).minutes
        assertEquals(510, minutes.worked); assertEquals(300, minutes.deep)
    }
    @Test fun aBreakOutsideTheShiftIsNotKept() {
        assertNull(early.copy(pause = 30, pauseAt = "20:00").breakAt); assertNull(early.copy(pause = 30, pauseAt = "13:45").checked().pauseAt)
        assertEquals("13:30", early.copy(pause = 30, pauseAt = "13:30").checked().pauseAt); assertEquals("03:00", night.copy(pause = 30, pauseAt = "03:00").checked().pauseAt); assertEquals("06:00", early.copy(pause = 30, pauseAt = "06:00").breakAt)
    }
    @Test fun aRaiseTakesTheEnteredHourlyRateAlong() {
        val pay = ShiftPay(wage = 1875, salary = 300_000, raises = listOf(ShiftRaise("2026-07-01", 330_000)))
        assertEquals(1875, pay.hourly(LocalDate.parse("2026-06-30"), 9600, false)); assertEquals(2063, pay.hourly(LocalDate.parse("2026-07-01"), 9600, false))
    }
    @Test fun asPlannedKeepsTheTimesOfUnchangedDays() {
        val monday = LocalDate.parse("2026-03-02"); val long = ShiftRecord("06:00", "16:00", note = "Inventur")
        val plan = week().withRecord(monday, long).withRecord(monday.plusDays(1), long).withDays(monday.plusDays(3), monday.plusDays(3), "U")
        val back = plan.withDays(monday, monday.plusDays(6), null)
        assertTrue(back.overrides.isEmpty()); assertEquals(mapOf("2026-03-02" to long, "2026-03-03" to long), back.records)
        assertEquals(ShiftRecord(note = "Inventur"), plan.withDays(monday, monday, "U").records["2026-03-02"])
        assertTrue(week().withRecord(monday, ShiftRecord("06:00", "16:00")).withDays(monday, monday, "U").records.isEmpty())
    }
    @Test fun aYearCostsTheSameInOnePieceAndByMonth() {
        val type = early.copy(pause = 15)
        val plan = week(ShiftPay(wage = 1850, night = 2500, allowances = listOf(ShiftAllowance("Schicht", 5000), ShiftAllowance("Lärm", 33, AllowanceUnit.HOUR)))).copy(types = listOf(type, free), anchor = "2025-12-29", from = "2025-12-29").checked()
        val months = ShiftWork.year(plan, 2026, emptySet(), berlin)
        val whole = ShiftPayroll.payout(plan, ShiftWork.period(plan, LocalDate.parse("2026-01-01"), LocalDate.parse("2026-12-31"), emptySet(), berlin))!!
        assertEquals(months.sumOf { it.payout!!.total }, whole.total); assertEquals(261 * 465, whole.parts.single().minutes); assertEquals(60_000L, whole.allowances.first().value)
    }
    @Test fun samplesOnlyFillEmptyFieldsAndReplaceEachOther() {
        val germany = listOf(2500, 4000, 0, 5000, 12500, 0); val austria = listOf(0, 0, 0, 0, 0, 5000)
        val (first, used) = ShiftPay(night = 3000).sampled(germany, emptyList())
        assertEquals(ShiftPay(night = 3000, deep = 4000, sunday = 5000, holiday = 12500), first)
        val (second, again) = first.copy(sunday = 6000).sampled(austria, used)
        assertEquals(ShiftPay(night = 3000, sunday = 6000, overtime = 5000), second)
        assertEquals(ShiftPay(night = 3000, deep = 4000, sunday = 6000, holiday = 12500), second.sampled(germany, again).first)
    }
    @Test fun withoutASalaryRateAndRaisesWait() {
        val pay = ShiftPay(wage = 1875, salary = 300_000, raises = listOf(ShiftRaise("2026-07-01", 330_000)))
        val empty = pay.withSalary(0, null); assertFalse(empty.paid); assertTrue(empty.raises.isEmpty())
        assertEquals(pay.copy(salary = 310_000), empty.withSalary(310_000, pay.copy(salary = 0)))
    }
    @Test fun categoryCountsIncludeChangedDatesOnce() {
        val series = Event(id = 1, title = "Serie", start = "2026-03-02T09:00", end = "2026-03-02T10:00", repeat = Repeat.WEEKLY)
        val changes = listOf("2026-03-09T09:00", "2026-03-16T09:00").map { EventException(1, it, series.copy(categoryId = 7)) } + EventException(1, "2026-03-23T09:00", null)
        val counts = categoryCounts(listOf(series, series.copy(id = 2, categoryId = 7)), changes)
        assertEquals(2, counts[7L]); assertEquals(1, counts[null])
    }
    @Test fun farAwayDatesOfACategoryAreFound() {
        val today = LocalDate.parse("2026-12-30")
        fun event(id: Long, date: String, repeat: Repeat = Repeat.NONE) = Event(id = id, title = "T", start = "${date}T09:00", end = "${date}T10:00", repeat = repeat)
        fun found(events: List<Event>, exceptions: List<EventException> = emptyList(), near: Set<Long> = emptySet(), matches: (Event) -> Boolean = { true }) =
            beyond(events, exceptions, EventEngine.occurrences(events.filter { it.id in near }, today.minusYears(1), today.plusYears(1)), today, matches).map { it.event.id to it.start.toLocalDate().toString() }
        assertEquals(listOf(1L to "2022-05-01", 2L to "2030-05-01"), found(listOf(event(1, "2022-05-01"), event(2, "2030-05-01"), event(3, "2026-12-01"), event(4, "2020-01-01", Repeat.YEARLY)), near = setOf(3, 4)))
        assertEquals(listOf(1L to "2027-12-30", 2L to "2025-12-29"), found(listOf(event(1, "2027-12-30"), event(2, "2025-12-29").copy(start = "2025-12-29T00:00", end = "2025-12-30T00:00", allDay = true))))
        assertEquals(listOf(1L to "2023-06-26", 2L to "2029-01-01"), found(listOf(event(1, "2023-01-02", Repeat.WEEKLY).copy(until = "2023-06-30"), event(2, "2029-01-01", Repeat.WEEKLY))))
        val shift = event(9, "2022-05-02").copy(calendarId = ShiftEngine.CALENDAR_BASE - 1)
        assertEquals(listOf(1L), found(listOf(event(1, "2022-05-01"), shift)) { it.id != 9L }.map { it.first })
        val series = event(5, "2024-01-01", Repeat.WEEKLY)
        assertEquals(listOf(5L to "2024-06-04"), found(listOf(series), listOf(EventException(5, "2024-06-03T09:00", series.copy(start = "2024-06-04T09:00", end = "2024-06-04T10:00", repeat = Repeat.NONE, categoryId = 7)))) { it.categoryId == 7L })
    }
    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) fun longAllowanceNamesStayOffTheAmount() {
        val name = "Zulage für besonders lange Wechselschichten"; val drawn = ArrayList<Triple<String, Float, Float>>()
        val canvas = object : android.graphics.Canvas(android.graphics.Bitmap.createBitmap(10, 10, android.graphics.Bitmap.Config.ARGB_8888)) {
            override fun drawText(text: String, x: Float, y: Float, paint: android.graphics.Paint) { drawn += Triple(text, x, x + paint.measureText(text)); }
        }
        val plan = week(ShiftPay(wage = 2000, allowances = listOf(ShiftAllowance(name.take(40), 99_999_999))))
        val export = ShiftExports.build(plan, LocalDate.parse("2026-03-01"), LocalDate.parse("2026-03-31"), emptyMap(), berlin)
        ShiftExportPdf.draw(export, ShiftExportLabels(), java.util.Locale.GERMANY, saturday) { _, page -> page(canvas) }
        val label = drawn.indexOfLast { it.first.startsWith("Zulage für") }
        assertTrue(drawn.toString(), label >= 0); assertTrue(drawn[label].toString(), drawn[label].third < drawn[label + 1].second)
    }
    @Test fun mergingReachesTheTrashAndUndoPutsItBack() = runBlocking {
        val db = CalendarDatabase.memoryBuilder(ApplicationProvider.getApplicationContext<Application>()).build()
        try {
            val categories = CategoryRepository(db); val trash = TrashRepository(db)
            val training = categories.save(EventCategory(name = "Training")); val sport = categories.save(EventCategory(name = "Sport"))
            val event = Event(title = "Lauf", start = "2027-01-12T09:00", end = "2027-01-12T10:00", repeat = Repeat.WEEKLY, categoryId = training)
            val id = db.events().insert(event); db.exceptions().save(EventException(id, "2027-01-19T09:00", event.copy(id = id, repeat = Repeat.NONE, title = "Halle")))
            trash.event(id); val entry = db.trash().all().single().id; val before = db.trash().find(entry)!!.payload
            val removed = categories.merge(training, sport)!!
            Trash.readEvent(db.trash().find(entry)!!.payload).let { assertEquals(sport, it.event.categoryId); assertEquals(sport, it.exceptions.single().replacement!!.categoryId) }
            categories.bringBack(removed, sport); assertArrayEquals(before, db.trash().find(entry)!!.payload)
            categories.merge(training, sport); trash.restore(entry); assertEquals(sport, db.events().all().single().categoryId)
        } finally { db.close() }
    }
}

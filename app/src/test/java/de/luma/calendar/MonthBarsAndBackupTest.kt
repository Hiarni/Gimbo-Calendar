package de.luma.calendar

import de.luma.calendar.data.AutoBackup
import de.luma.calendar.model.*
import de.luma.calendar.ui.busyDays
import de.luma.calendar.ui.daySpan
import de.luma.calendar.ui.move
import de.luma.calendar.ui.overlapsDay
import org.junit.Assert.*
import org.junit.Test
import java.time.*

class MonthBarsAndBackupTest {
    private val berlin = ZoneId.of("Europe/Berlin")
    private fun span(start: String, end: String, allDay: Boolean = false, zone: String = berlin.id) =
        EventEngine.occurrences(listOf(Event(id = 1, title = "Bar", start = start, end = end, allDay = allDay, zone = zone)), LocalDate.parse("2026-10-01"), LocalDate.parse("2027-01-31"), berlin).single()
    private fun d(value: String) = LocalDate.parse(value)

    @Test fun allDayEventCoversEveryDayUpToItsExclusiveEnd() {
        assertEquals(d("2026-12-20") to d("2026-12-23"), daySpan(span("2026-12-20T00:00", "2026-12-24T00:00", allDay = true), berlin))
    }
    @Test fun timedEventsAcrossAndUpToMidnight() {
        assertEquals(d("2026-12-20") to d("2026-12-21"), daySpan(span("2026-12-20T22:00", "2026-12-21T02:00"), berlin))
        val untilMidnight = span("2026-12-20T20:00", "2026-12-21T00:00")
        assertEquals(d("2026-12-20") to d("2026-12-20"), daySpan(untilMidnight, berlin))
        assertFalse(overlapsDay(untilMidnight, d("2026-12-21"), berlin))
    }
    @Test fun spansAcrossMonthEndAndDaylightSavingChange() {
        assertEquals(d("2026-12-30") to d("2027-01-02"), daySpan(span("2026-12-30T00:00", "2027-01-03T00:00", allDay = true), berlin))
        assertEquals(d("2026-10-24") to d("2026-10-25"), daySpan(span("2026-10-24T22:00", "2026-10-26T00:00"), berlin))
    }
    @Test fun eventFromAnotherTimeZoneLandsOnTheLocalDay() {
        assertEquals(d("2026-12-21") to d("2026-12-21"), daySpan(span("2026-12-20T20:00", "2026-12-20T21:00", zone = "America/New_York"), berlin))
    }
    @Test fun yearViewMarksEveryDayOfAnEventButOnlyInsideTheYear() {
        val days = busyDays(listOf(span("2026-12-30T00:00", "2027-01-03T00:00", allDay = true), span("2026-12-20T22:00", "2026-12-21T02:00")), 2026, berlin)
        assertEquals(setOf(d("2026-12-20"), d("2026-12-21"), d("2026-12-30"), d("2026-12-31")), days)
        assertEquals(setOf(d("2027-01-01"), d("2027-01-02")), busyDays(listOf(span("2026-12-30T00:00", "2027-01-03T00:00", allDay = true)), 2027, berlin))
        assertEquals(d("2027-02-28"), move(d("2026-02-28"), CalendarView.YEAR, 1))
    }
    @Test fun backupRotationKeepsTheNewestFourAndIgnoresOtherFiles() {
        val names = (1..6).map { "Gimbo-Kalender-auto-2026-12-0$it.zip" } + listOf("Urlaub.zip", "Gimbo-Kalender-auto-notiz.txt", "Gimbo-Kalender-auto-2026-12-06.zip")
        assertEquals(listOf("Gimbo-Kalender-auto-2026-12-02.zip", "Gimbo-Kalender-auto-2026-12-01.zip"), AutoBackup.stale(names))
        assertTrue(AutoBackup.stale(names.take(4)).isEmpty())
        assertEquals(listOf("Gimbo-Kalender-auto-2026-12-31.zip"), AutoBackup.stale(listOf("2027-01-01", "2027-01-08", "2027-01-15", "2027-01-22", "2026-12-31").map { "Gimbo-Kalender-auto-$it.zip" }))
    }
}

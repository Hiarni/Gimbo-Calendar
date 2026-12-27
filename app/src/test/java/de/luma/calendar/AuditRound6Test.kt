package de.luma.calendar

import de.luma.calendar.data.IcsFiles
import de.luma.calendar.model.Event
import de.luma.calendar.model.UserCalendar
import de.luma.calendar.widget.copied
import de.luma.calendar.widget.withHorizon
import org.junit.Assert.assertEquals
import org.junit.Test

class AuditRound6Test {
    @Test fun offsetZoneSurvivesExportAndImport() {
        val imported = IcsFiles.read("BEGIN:VCALENDAR\r\nVERSION:2.0\r\nBEGIN:VEVENT\r\nUID:est-1\r\nSUMMARY:Call\r\nDTSTART;TZID=EST:20270115T100000\r\nDTEND;TZID=EST:20270115T110000\r\nEND:VEVENT\r\nEND:VCALENDAR\r\n").events.single()
        assertEquals("-05:00", imported.zone)
        val again = IcsFiles.read(IcsFiles.write(listOf(imported), UserCalendar.defaults(), emptyList())).events.single()
        assertEquals(imported.start, again.start)
        assertEquals("-05:00", again.zone)
    }
}

class TaskImportToleranceTest {
    private val thunderbird = listOf("BEGIN:VCALENDAR", "VERSION:2.0", "PRODID:-//Mozilla.org/NONSGML Mozilla Calendar V1.1//EN", "X-WR-CALNAME:Home",
        "BEGIN:VTIMEZONE", "TZID:Europe/Vienna", "BEGIN:STANDARD", "TZOFFSETFROM:+0200", "TZOFFSETTO:+0100", "DTSTART:19701025T030000", "END:STANDARD", "END:VTIMEZONE",
        "BEGIN:VTODO", "UID:tb-1", "SUMMARY:Milk", "X-MOZ-GENERATION:1", "CATEGORIES:Shopping", "CATEGORIES;LANGUAGE=de:Einkauf", "CLASS:PUBLIC", "END:VTODO", "END:VCALENDAR").joinToString("\r\n")

    @Test fun harmlessExtrasNoLongerRejectTheFile() {
        assertEquals("Milk", de.luma.calendar.integrations.TaskExchange.scan(thunderbird, 1).first.single().task.title)
    }

    @Test fun unsupportedContentIsStillRejected() {
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) { de.luma.calendar.integrations.TaskExchange.scan(thunderbird.replace("X-MOZ-GENERATION:1", "X-GIMBO-IMPORTANT:7"), 1).first }
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) { de.luma.calendar.integrations.TaskExchange.scan(thunderbird.replace("END:VTIMEZONE\r\n", ""), 1).first }
    }
}

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [35], application = CalendarApplication::class)
class HolidayImportSkippedTest {
    @Test fun importReportsHolidaysItCouldNotRead() {
        val store = de.luma.calendar.data.HolidayStore(androidx.test.core.app.ApplicationProvider.getApplicationContext()) { error("offline") }
        val ics = listOf("BEGIN:VCALENDAR", "VERSION:2.0",
            "BEGIN:VEVENT", "UID:a", "DTSTART;VALUE=DATE:20270501", "DTEND;VALUE=DATE:20270502", "SUMMARY:Staatsfeiertag", "END:VEVENT",
            "BEGIN:VEVENT", "UID:b", "DTSTART;VALUE=DATE:20270509", "DTEND;VALUE=DATE:20270510", "SUMMARY:Muttertag", "RRULE:FREQ=YEARLY;BYMONTH=5;BYDAY=2SU", "END:VEVENT",
            "BEGIN:VEVENT", "UID:c", "DTSTART;VALUE=DATE:20270517", "DTEND;VALUE=DATE:20270518", "SUMMARY:Wochentag", "RRULE:FREQ=YEARLY;BYWEEKNO=20", "END:VEVENT",
            "END:VCALENDAR").joinToString("\r\n")
        try {
            assertEquals(1, store.importCalendarIcs(ics, java.time.LocalDate.parse("2027-01-01")))
            val saved = java.io.File(androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>().filesDir, "holidays/import.json").readText()
            listOf("2027-05-09", "2028-05-14", "2029-05-13").forEach { org.junit.Assert.assertTrue(it, saved.contains("\"date\":\"$it\"")) }
        } finally { store.removeImport() }
    }

    @Test fun aRejectedImportKeepsTheYearlyRenewalOfTheOldOne() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
        val store = de.luma.calendar.data.HolidayStore(context) { error("offline") }
        val old = listOf("BEGIN:VCALENDAR", "VERSION:2.0", "BEGIN:VEVENT", "UID:h", "DTSTART;VALUE=DATE:20200501", "DTEND;VALUE=DATE:20200502", "SUMMARY:Feiertag", "RRULE:FREQ=YEARLY", "END:VEVENT", "END:VCALENDAR").joinToString("\r\n")
        val title = "x".repeat(200)
        val big = (listOf("BEGIN:VCALENDAR", "VERSION:2.0") + (1..1200).flatMap { listOf("BEGIN:VEVENT", "UID:b$it", "DTSTART;VALUE=DATE:20200501", "DTEND;VALUE=DATE:20200502", "SUMMARY:$title$it", "RRULE:FREQ=YEARLY", "END:VEVENT") } + "END:VCALENDAR").joinToString("\r\n")
        try {
            store.importCalendarIcs(old, java.time.LocalDate.parse("2027-01-01"))
            org.junit.Assert.assertThrows(IllegalArgumentException::class.java) { store.importCalendarIcs(big, java.time.LocalDate.parse("2027-01-01")) }
            org.junit.Assert.assertTrue(java.io.File(context.filesDir, "holidays/import.ics").exists())
        } finally { store.removeImport() }
    }
}

class WidgetReadWindowTest {
    @Test fun flippedMonthReadsAsFarAsTheLongestList() {
        val today = java.time.LocalDate.parse("2026-12-22")
        val shown = java.time.YearMonth.parse("2027-02")
        val (_, until) = de.luma.calendar.widget.CalendarWidgets.readWindow(listOf(shown, java.time.YearMonth.from(today)), today)
        assertEquals(true, until > shown.atDay(1).plusDays(90))
    }

    @Test fun monthFlippedBackNextToACountdownStillReadsFromItsStart() {
        val today = java.time.LocalDate.parse("2026-12-22")
        val back = java.time.YearMonth.parse("2026-02")
        val (from, until) = de.luma.calendar.widget.CalendarWidgets.readWindow(listOf(back, java.time.YearMonth.parse("2027-12"), java.time.YearMonth.from(today)), today)
        assertEquals(true, from <= back.atDay(1).minusDays(7))
        assertEquals(true, until <= from.plusYears(3))
    }
}

class WidgetCopyTest {
    @Test fun legacyMonthWidgetKeepsItsLayoutWhenCopiedToAnAgendaWidget() {
        val legacy = de.luma.calendar.widget.WidgetSettings()
        val copied = de.luma.calendar.widget.CalendarWidgets.partsOf(legacy, true)
        assertEquals(copied, de.luma.calendar.widget.CalendarWidgets.partsOf(legacy.copied(true), false))
    }

    @Test fun choosingDaysKeepsAWideMonthWidgetSideBySide() {
        val legacy = de.luma.calendar.widget.WidgetSettings()
        val changed = legacy.withHorizon(30, true)
        assertEquals(30, changed.horizon)
        assertEquals(de.luma.calendar.widget.CalendarWidgets.zones(legacy, true, 500, 200), de.luma.calendar.widget.CalendarWidgets.zones(changed, true, 500, 200))
    }

    @Test fun wideLegacyMonthWidgetStaysSideBySideWhenCopied() {
        val legacy = de.luma.calendar.widget.WidgetSettings()
        assertEquals(true, de.luma.calendar.widget.CalendarWidgets.zones(legacy, true, 500, 200).right.isNotEmpty())
        assertEquals(de.luma.calendar.widget.CalendarWidgets.zones(legacy, true, 500, 200), de.luma.calendar.widget.CalendarWidgets.zones(legacy.copied(true), false, 500, 200))
    }
}

class OwnSeriesTest {
    @Test fun subscribedSeriesAreNotOfferedForEditing() {
        val own = Event(id = 1, calendarId = 1, title = "Yoga", start = "2027-01-04T18:00", end = "2027-01-04T19:00", repeat = de.luma.calendar.model.Repeat.WEEKLY)
        val subscribed = own.copy(id = 2, calendarId = 77, title = "Abo")
        assertEquals(listOf(own), de.luma.calendar.ui.ownSeries(listOf(own, subscribed), setOf(77L)))
    }
}

class CalendarFilterTest {
    @Test fun shiftFilterStaysWhilePlansExistAndOtherFiltersGoWithTheirCalendar() {
        val calendars = listOf(UserCalendar(1, "Privat", 0xFF336699))
        assertEquals(false, de.luma.calendar.ui.calendarFilterGone(de.luma.calendar.model.ShiftEngine.CALENDAR_BASE, calendars, true))
        assertEquals(true, de.luma.calendar.ui.calendarFilterGone(de.luma.calendar.model.ShiftEngine.CALENDAR_BASE, calendars, false))
        assertEquals(false, de.luma.calendar.ui.calendarFilterGone(1, calendars, false))
        assertEquals(true, de.luma.calendar.ui.calendarFilterGone(2, calendars, false))
        assertEquals(false, de.luma.calendar.ui.calendarFilterGone(null, calendars, false))
        assertEquals(listOf(false, true), listOf(true, false).map { de.luma.calendar.ui.calendarFilterGone(0, calendars, true, it) })
    }
}

class IcsInteropTest {
    private fun event(uid: String, extra: String = "") = "BEGIN:VEVENT\r\nUID:$uid\r\nSUMMARY:$uid\r\nDTSTART;VALUE=DATE:20100101\r\nDTEND;VALUE=DATE:20100102\r\n$extra" + "END:VEVENT\r\n"
    private fun calendar(vararg events: String) = "BEGIN:VCALENDAR\r\nVERSION:2.0\r\n" + events.joinToString("") + "END:VCALENDAR\r\n"

    @Test fun concatenatedCalendarsAreAllRead() {
        assertEquals(setOf("a", "b"), IcsFiles.read(calendar(event("a")) + calendar(event("b"))).events.map { it.title }.toSet())
    }

    @Test fun seriesBeyond2100AreCutInsteadOfDropped() {
        val read = IcsFiles.read(calendar(event("until", "RRULE:FREQ=YEARLY;UNTIL=21991231\r\n"), event("count", "RRULE:FREQ=YEARLY;COUNT=100\r\n")))
        assertEquals(0, read.skipped)
        assertEquals(listOf("2100-12-31", "2100-01-01"), read.events.sortedByDescending { it.title }.map { it.until })
    }
}

package de.luma.calendar

import de.luma.calendar.model.QuickAdd
import de.luma.calendar.model.TaskQuickAdd
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale

class QuickAddTest {
    private val today = LocalDate.of(2026, 12, 16)

    @Test fun germanRelativeDayAndTime() {
        assertEquals(QuickAdd.Parsed("Zahnarzt", today.plusDays(1), LocalTime.of(10, 0)), QuickAdd.parse("Zahnarzt morgen 10 Uhr", today, Locale.GERMAN))
        assertEquals(QuickAdd.Parsed("Kino", today.plusDays(2), LocalTime.of(20, 15)), QuickAdd.parse("Kino übermorgen um 20:15", today, Locale.GERMAN))
    }

    @Test fun weekdayDateAndEnglish() {
        assertEquals(QuickAdd.Parsed("Training", LocalDate.of(2026, 12, 21), LocalTime.of(18, 30)), QuickAdd.parse("Training am Montag 18.30 Uhr", today, Locale.GERMAN))
        assertEquals(QuickAdd.Parsed("Party", LocalDate.of(2026, 12, 24), null), QuickAdd.parse("Party 24.12.", today, Locale.GERMAN))
        assertEquals(QuickAdd.Parsed("Dentist", LocalDate.of(2027, 1, 5), LocalTime.of(15, 0)), QuickAdd.parse("Dentist 5.1. at 3pm", today, Locale.ENGLISH))
        assertEquals(QuickAdd.Parsed("Call Anna", today, null), QuickAdd.parse("Call Anna", today, Locale.ENGLISH))
        assertEquals(QuickAdd.Parsed("Meeting", today.plusDays(7), LocalTime.of(9, 0)), QuickAdd.parse("Meeting next Wednesday 9:00", today, Locale.ENGLISH))
    }

    @Test fun dottedTimesAndGermanAmAreNoDatesOrMeridiem() {
        assertEquals(QuickAdd.Parsed("Training", LocalDate.of(2026, 12, 21), LocalTime.of(18, 10)), QuickAdd.parse("Training am Montag 18.10 Uhr", today, Locale.GERMAN))
        assertEquals(QuickAdd.Parsed("Treffen", today, LocalTime.of(9, 5)), QuickAdd.parse("Treffen um 9.05", today, Locale.GERMAN))
        assertEquals(QuickAdd.Parsed("Mittagessen am Markt", today, LocalTime.of(12, 0)), QuickAdd.parse("Mittagessen um 12 am Markt", today, Locale.GERMAN))
        assertEquals(QuickAdd.Parsed("Call with Anna", today, LocalTime.of(15, 0)), QuickAdd.parse("Call at 3pm with Anna", today, Locale.ENGLISH))
        assertEquals(QuickAdd.Parsed("Konzert", LocalDate.of(2027, 1, 18), LocalTime.of(20, 0)), QuickAdd.parse("Konzert 18.1. um 20 Uhr", today, Locale.GERMAN))
    }

    @Test fun timeRangesStartAtTheirFirstTime() {
        assertEquals(QuickAdd.Parsed("Meeting", today, LocalTime.of(14, 0), LocalTime.of(15, 0)), QuickAdd.parse("Meeting 14-15 Uhr", today, Locale.GERMAN))
        assertEquals(QuickAdd.Parsed("Meeting", today, LocalTime.of(14, 0), LocalTime.of(15, 0)), QuickAdd.parse("Meeting 2-3pm", today, Locale.ENGLISH))
        assertEquals(QuickAdd.Parsed("Arzt", today, LocalTime.of(14, 0), LocalTime.of(15, 0)), QuickAdd.parse("Arzt 14:00-15:00", today, Locale.GERMAN))
        assertEquals(QuickAdd.Parsed("Kurs", today.plusDays(1), LocalTime.of(9, 30), LocalTime.of(11, 0)), QuickAdd.parse("Kurs morgen von 9.30 – 11 Uhr", today, Locale.GERMAN))
        assertEquals(QuickAdd.Parsed("Brunch", today, LocalTime.of(11, 0), LocalTime.of(13, 0)), QuickAdd.parse("Brunch 11-1pm", today, Locale.ENGLISH))
        assertEquals(QuickAdd.Parsed("Zimmer 3-4 streichen", today, null), QuickAdd.parse("Zimmer 3-4 streichen", today, Locale.GERMAN))
    }

    @Test fun britishDottedTimesAreNoDates() {
        assertEquals(QuickAdd.Parsed("Dentist", today, LocalTime.of(9, 5)), QuickAdd.parse("Dentist 9.05am", today, Locale.ENGLISH))
        assertEquals(QuickAdd.Parsed("Lunch", today, LocalTime.of(12, 10)), QuickAdd.parse("Lunch 12.10 pm", today, Locale.ENGLISH))
        assertEquals(QuickAdd.Parsed("Treffen am Bahnhof", LocalDate.of(2026, 12, 24), null), QuickAdd.parse("Treffen 24.12 am Bahnhof", today, Locale.GERMAN))
    }

    @Test fun aDateWinsAndTheDayWordLeavesTheTitle() {
        assertEquals(QuickAdd.Parsed("Arzt", LocalDate.of(2026, 12, 14).let { if (it < today) it.plusYears(1) else it }, null), QuickAdd.parse("Arzt Montag 14.12.", today, Locale.GERMAN))
        assertEquals(QuickAdd.Parsed("Zahnarzt", LocalDate.of(2027, 5, 3), null), QuickAdd.parse("Zahnarzt morgen 3.5.", today, Locale.GERMAN))
    }

    @Test fun rangesWithWordsSuffixesOnBothSidesAndTheirEnd() {
        assertEquals(QuickAdd.Parsed("Meeting", today, LocalTime.of(14, 0), LocalTime.of(15, 0)), QuickAdd.parse("Meeting von 14 bis 15 Uhr", today, Locale.GERMAN))
        assertEquals(QuickAdd.Parsed("Call", today, LocalTime.of(14, 0), LocalTime.of(15, 0)), QuickAdd.parse("Call 2pm-3pm", today, Locale.ENGLISH))
        assertEquals(QuickAdd.Parsed("Call", today, LocalTime.of(14, 0), LocalTime.of(15, 30)), QuickAdd.parse("Call from 2 to 3:30pm", today, Locale.ENGLISH))
        assertEquals(QuickAdd.Parsed("Lunch", today, LocalTime.of(11, 0), LocalTime.of(12, 0)), QuickAdd.parse("Lunch 11-12pm", today, Locale.ENGLISH))
        assertEquals(QuickAdd.Parsed("Training", today, LocalTime.of(18, 10), LocalTime.of(19, 30)), QuickAdd.parse("Training 18.10-19.30 Uhr", today, Locale.GERMAN))
        assertEquals(QuickAdd.Parsed("Workshop", today, LocalTime.of(9, 0), LocalTime.of(17, 0)), QuickAdd.parse("Workshop 9-17 Uhr", today, Locale.GERMAN))
        val (start, end) = de.luma.calendar.ui.quickTimes(today, LocalTime.of(22, 0), java.time.ZoneId.of("Europe/Berlin"), LocalTime.of(2, 0))
        assertEquals(today.atTime(22, 0) to today.plusDays(1).atTime(2, 0), start to end)
    }

    @Test fun onlyDayWordsNextToTheDateLeaveTheTitle() {
        assertEquals("Black Friday Sale", QuickAdd.parse("Black Friday Sale 27.11.", today, Locale.GERMAN)!!.title)
        assertEquals("Guten Morgen Frühstück", QuickAdd.parse("Guten Morgen Frühstück 24.12.", today, Locale.GERMAN)!!.title)
        assertEquals("Arzt", QuickAdd.parse("Arzt 14.12., Montag", today, Locale.GERMAN)!!.title)
    }

    @Test fun dateRangesBecomeAllDayAndTimeRangesStayTimes() {
        assertEquals(QuickAdd.Parsed("Urlaub", LocalDate.of(2027, 10, 18), null, null, LocalDate.of(2027, 10, 20)), QuickAdd.parse("Urlaub 18.10.-20.10.", today, Locale.GERMAN))
        assertEquals(QuickAdd.Parsed("Urlaub", LocalDate.of(2027, 10, 18), null, null, LocalDate.of(2027, 10, 20)), QuickAdd.parse("Urlaub 18.10. bis 20.10", today, Locale.GERMAN))
        assertEquals(QuickAdd.Parsed("Ski", LocalDate.of(2026, 12, 30), null, null, LocalDate.of(2027, 1, 3)), QuickAdd.parse("Ski 30.12.-3.1.", today, Locale.GERMAN))
        assertEquals(QuickAdd.Parsed("Sport", today, LocalTime.of(7, 12), LocalTime.of(8, 0)), QuickAdd.parse("Sport 7.12-8 Uhr", today, Locale.GERMAN))
        assertEquals(QuickAdd.Parsed("Kurs", today.plusDays(1), LocalTime.of(9, 10), LocalTime.of(11, 0)), QuickAdd.parse("Kurs morgen von 9.10 – 11 Uhr", today, Locale.GERMAN))
        assertEquals(QuickAdd.Parsed("Yoga", today, LocalTime.of(9, 0), LocalTime.of(10, 5)), QuickAdd.parse("Yoga 9.00-10.05", today, Locale.GERMAN))
        assertEquals(QuickAdd.Parsed("Meeting", today, LocalTime.of(9, 10), LocalTime.of(10, 0)), QuickAdd.parse("Meeting 9.10-10am", today, Locale.ENGLISH))
    }

    @Test fun meridiemOnTheStartCarriesToTheEnd() {
        assertEquals(QuickAdd.Parsed("Lunch", today, LocalTime.of(12, 0), LocalTime.of(13, 0)), QuickAdd.parse("Lunch 12pm-1", today, Locale.ENGLISH))
        assertEquals(QuickAdd.Parsed("Call", today, LocalTime.of(11, 0), LocalTime.of(13, 0)), QuickAdd.parse("Call 11am-1", today, Locale.ENGLISH))
        assertEquals(QuickAdd.Parsed("Party", today, LocalTime.of(23, 0), LocalTime.of(1, 0)), QuickAdd.parse("Party 11pm-1", today, Locale.ENGLISH))
        assertEquals(QuickAdd.Parsed("Meeting", today, LocalTime.of(14, 0)), QuickAdd.parse("Meeting 14-14 Uhr", today, Locale.GERMAN))
    }

    @Test fun englishDecimalsAreNoDatesAndAtWinsOverAnHourSuffix() {
        assertEquals(QuickAdd.Parsed("Run 10.5 miles", today, LocalTime.of(7, 0)), QuickAdd.parse("Run 10.5 miles 7am", today, Locale.ENGLISH))
        assertEquals(QuickAdd.Parsed("Gym 1.5h", today, LocalTime.of(18, 0)), QuickAdd.parse("Gym 1.5h at 6pm", today, Locale.ENGLISH))
        assertEquals(LocalDate.of(2027, 1, 5), QuickAdd.parse("Dentist 5.1. at 3pm", today, Locale.ENGLISH)!!.date)
    }

    @Test fun quickTimesNeverEndBeforeOrAtTheStart() {
        val berlin = java.time.ZoneId.of("Europe/Berlin"); val spring = LocalDate.of(2027, 3, 28)
        assertEquals(spring.atTime(3, 0) to spring.atTime(4, 0), de.luma.calendar.ui.quickTimes(spring, LocalTime.of(2, 0), berlin, LocalTime.of(3, 0)))
        assertEquals(spring.atTime(3, 15) to spring.atTime(4, 15), de.luma.calendar.ui.quickTimes(spring, LocalTime.of(2, 15), berlin, LocalTime.of(3, 0)))
        assertEquals(today.atTime(14, 0) to today.atTime(15, 0), de.luma.calendar.ui.quickTimes(today, LocalTime.of(14, 0), berlin, LocalTime.of(14, 0)))
    }

    @Test fun bothDaysMayCarryTheirWeekday() {
        val trip = QuickAdd.Parsed("Umzug", LocalDate.of(2026, 12, 28), null, null, LocalDate.of(2026, 12, 30))
        for (text in listOf("Umzug Mo 28. - Mi 30.12.", "Umzug Mo 28.-Mi 30.12.", "Umzug Mo. 28. bis Mi. 30.12.", "Umzug vom 28. bis Mi 30.12.", "Umzug von Montag, 28. bis Mittwoch, den 30. Dezember", "Umzug Mo 28. - 30.12.", "Mo 28. - Mi 30.12. Umzug"))
            assertEquals(text, trip, QuickAdd.parse(text, LocalDate.of(2026, 12, 1), Locale.GERMAN))
        for (text in listOf("Umzug Mon 28 - Wed 30 December", "Umzug from Monday 28th to Wednesday 30th December"))
            assertEquals(text, trip, QuickAdd.parse(text, LocalDate.of(2026, 12, 1), Locale.UK))
        assertEquals("Kapitel 3.", QuickAdd.parse("Kapitel 3. - Mi 30.12.", LocalDate.of(2026, 12, 1), Locale.GERMAN)!!.title)
        assertEquals(QuickAdd.Parsed("Kurs", LocalDate.of(2026, 12, 7), LocalTime.of(9, 0), LocalTime.of(10, 30)), QuickAdd.parse("Kurs Mo 9 - 10.30 Uhr", LocalDate.of(2026, 12, 1), Locale.GERMAN))
    }

    @Test fun dateRangesStayWithinAYearAndSameDayOrAmFormsWork() {
        assertEquals(QuickAdd.Parsed("Urlaub", LocalDate.of(2027, 10, 20), null), QuickAdd.parse("Urlaub 20.10.-18.10.", today, Locale.GERMAN))
        assertEquals(QuickAdd.Parsed("Projekt", LocalDate.of(2027, 3, 1), null), QuickAdd.parse("Projekt 1.3.2027-1.3.2028", today, Locale.GERMAN))
        assertEquals(LocalDate.of(2028, 2, 29), QuickAdd.parse("Projekt 1.3.2027-29.2.2028", today, Locale.GERMAN)!!.endDate)
        assertEquals(QuickAdd.Parsed("Urlaub", LocalDate.of(2027, 10, 18), null, null, LocalDate.of(2027, 10, 18)), QuickAdd.parse("Urlaub 18.10.-18.10.", today, Locale.GERMAN))
        assertEquals(QuickAdd.Parsed("Urlaub", LocalDate.of(2027, 10, 5), null, null, LocalDate.of(2027, 10, 7)), QuickAdd.parse("Urlaub am 5.10 - 7.10", today, Locale.GERMAN))
        assertEquals(QuickAdd.Parsed("Messe", LocalDate.of(2027, 10, 18), LocalTime.of(9, 0), LocalTime.of(17, 0), LocalDate.of(2027, 10, 20)), QuickAdd.parse("Messe 18.10.-20.10. 9-17 Uhr", today, Locale.GERMAN))
        val day = LocalDate.of(2027, 10, 18)
        assertEquals(day.atTime(9, 0) to day.plusDays(2).atTime(17, 0), de.luma.calendar.ui.quickTimes(day, LocalTime.of(9, 0), java.time.ZoneId.of("Europe/Berlin"), LocalTime.of(17, 0), day.plusDays(2)))
        assertEquals("2027-10-20", TaskQuickAdd.parse("Hausarbeit 18.10.-20.10.", today, Locale.GERMAN, 1)!!.due)
    }

    @Test fun hourSuffixLosesOnlyToExplicitTimesAndAmOnTheEndFlipsTheStart() {
        assertEquals(LocalTime.of(7, 0), QuickAdd.parse("Abfahrt 7h, Strecke 12.45 km", today, Locale.GERMAN)!!.time)
        assertEquals(QuickAdd.Parsed("Party", today, LocalTime.of(23, 0), LocalTime.of(1, 0)), QuickAdd.parse("Party 11-1am", today, Locale.ENGLISH))
        assertEquals(LocalTime.of(18, 0), QuickAdd.parse("Gym 1.5h 18:00", today, Locale.ENGLISH)!!.time)
        assertEquals(LocalTime.of(9, 30), QuickAdd.parse("Wandern 3h ab 9:30", today, Locale.GERMAN)!!.time)
    }

    @Test fun datesWithAYearAndTimesAfterADateStayWhatTheyAre() {
        assertEquals(QuickAdd.Parsed("Feier", LocalDate.of(2027, 12, 24), LocalTime.of(20, 0)), QuickAdd.parse("Feier 24.12.2027 - 20 Uhr", today, Locale.GERMAN))
        assertEquals(QuickAdd.Parsed("Zahnarzt", LocalDate.of(2027, 5, 15), LocalTime.of(10, 5)), QuickAdd.parse("Zahnarzt 15.5. - 10.05 Uhr", today, Locale.GERMAN))
        assertEquals(QuickAdd.Parsed("Zahnarzt", LocalDate.of(2027, 5, 3), LocalTime.of(9, 5)), QuickAdd.parse("Zahnarzt 3.5. - 9.05 Uhr", today, Locale.GERMAN))
    }

    @Test fun keepsNumbersThatAreNoTimeAndRejectsEmpty() {
        assertEquals(QuickAdd.Parsed("3 Kisten holen", today, null), QuickAdd.parse("3 Kisten holen", today, Locale.GERMAN))
        assertNull(QuickAdd.parse("morgen 10 Uhr", today, Locale.GERMAN))
    }
}

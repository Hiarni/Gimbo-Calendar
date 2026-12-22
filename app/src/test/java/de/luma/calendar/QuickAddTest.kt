package de.luma.calendar

import de.luma.calendar.model.QuickAdd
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
        assertEquals(QuickAdd.Parsed("Meeting", today, LocalTime.of(14, 0)), QuickAdd.parse("Meeting 14-15 Uhr", today, Locale.GERMAN))
        assertEquals(QuickAdd.Parsed("Meeting", today, LocalTime.of(14, 0)), QuickAdd.parse("Meeting 2-3pm", today, Locale.ENGLISH))
        assertEquals(QuickAdd.Parsed("Arzt", today, LocalTime.of(14, 0)), QuickAdd.parse("Arzt 14:00-15:00", today, Locale.GERMAN))
        assertEquals(QuickAdd.Parsed("Kurs", today.plusDays(1), LocalTime.of(9, 30)), QuickAdd.parse("Kurs morgen von 9.30 – 11 Uhr", today, Locale.GERMAN))
        assertEquals(QuickAdd.Parsed("Brunch", today, LocalTime.of(11, 0)), QuickAdd.parse("Brunch 11-1pm", today, Locale.ENGLISH))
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

    @Test fun keepsNumbersThatAreNoTimeAndRejectsEmpty() {
        assertEquals(QuickAdd.Parsed("3 Kisten holen", today, null), QuickAdd.parse("3 Kisten holen", today, Locale.GERMAN))
        assertNull(QuickAdd.parse("morgen 10 Uhr", today, Locale.GERMAN))
    }
}

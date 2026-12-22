package de.luma.calendar

import de.luma.calendar.model.ShiftPlan
import de.luma.calendar.model.ShiftType
import de.luma.calendar.ui.overviewShifts
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class AuditRound7Test {
    private val early = ShiftType("F", "Früh", "F", 0xFFF2B33D, "06:00", "14:00")
    private val late = ShiftType("S", "Spät", "S", 0xFFE8743B, "14:00", "22:00")

    @Test fun myDayShowsOnlyOwnShifts() {
        val today = LocalDate.of(2026, 3, 2)
        val own = ShiftPlan(1, "Ich", listOf(early), listOf("F"), today.toString())
        val partner = ShiftPlan(2, "Anna", listOf(late), listOf("S"), today.toString(), partner = true)
        assertEquals(listOf(1L), overviewShifts(listOf(own, partner), today).map { it.first.id })
        assertEquals(emptyList<Long>(), overviewShifts(listOf(own.copy(enabled = false), partner), today).map { it.first.id })
    }
}

class SystemLanguageTest {
    @Test fun firstDeviceLanguageTheAppKnowsWins() {
        assertEquals("de", de.luma.calendar.i18n.AppLocale.firstSupported(listOf(java.util.Locale.FRENCH, java.util.Locale.GERMANY)).language)
        assertEquals("fr", de.luma.calendar.i18n.AppLocale.firstSupported(listOf(java.util.Locale.FRENCH)).language)
    }
}

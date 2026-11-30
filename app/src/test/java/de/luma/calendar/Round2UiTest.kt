package de.luma.calendar

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import de.luma.calendar.data.SettingsStore
import de.luma.calendar.data.mondayFirstFor
import de.luma.calendar.model.*
import de.luma.calendar.ui.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.*
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class Round2UiTest {
    private val zone = ZoneId.of("Europe/Berlin")
    private fun occurrence(id: Long, start: String, minutes: Long = 60) = Event(id = id, title = "E$id", start = start, end = LocalDateTime.parse(start).plusMinutes(minutes).toString())
        .let { Occurrence(it, LocalDateTime.parse(it.start).atZone(zone), LocalDateTime.parse(it.end).atZone(zone)) }

    @Test fun weekBlocksUseTheHigherContrastTextColour() {
        assertEquals(android.graphics.Color.BLACK, textOnAccent(0xFFFF7070.toInt()))
        assertEquals(android.graphics.Color.BLACK, textOnAccent(0xFF69A1FF.toInt()))
        assertEquals(android.graphics.Color.WHITE, textOnAccent(0xFF201A35.toInt()))
    }
    @Test fun searchListsUpcomingFirstThenPastAndCapsAfterSorting() {
        val now = LocalDateTime.parse("2026-11-30T12:00").atZone(zone).toInstant()
        val past1 = occurrence(1, "2026-01-10T09:00"); val past2 = occurrence(2, "2026-11-01T09:00")
        val next1 = occurrence(3, "2026-12-01T09:00"); val next2 = occurrence(4, "2027-03-01T09:00"); val running = occurrence(5, "2026-11-30T11:30")
        val ordered = searchOrder(listOf(next2, past1, running, past2, next1, next1), now)
        assertEquals(listOf(5L, 3L, 4L, 2L, 1L), ordered.map { it.event.id })
        assertEquals(listOf(5L, 3L, 4L), searchOrder(listOf(past1, past2, next1, next2, running), now, cap = 3).map { it.event.id })
    }
    @Test fun weekendFollowsTheLocale() {
        assertEquals(setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY), weekendDays(Locale.GERMANY))
        assertEquals(setOf(DayOfWeek.FRIDAY, DayOfWeek.SATURDAY), weekendDays(Locale.forLanguageTag("he-IL")))
        assertEquals(setOf(DayOfWeek.FRIDAY), weekendDays(Locale.forLanguageTag("fa-IR")))
        assertEquals(setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY), weekendDays(Locale.forLanguageTag("ar-MA")))
    }
    @Test fun firstDayOfWeekDefaultsFromTheRegion() {
        assertFalse(mondayFirstFor(Locale.US, "US"))
        assertTrue(mondayFirstFor(Locale.GERMANY, "DE"))
        assertTrue(mondayFirstFor(Locale.ENGLISH, "DE"))
        assertFalse(mondayFirstFor(Locale.GERMAN, "US"))
    }
    @Test fun unchosenWeekStartFollowsTheLocaleAndAnExplicitChoiceIsKept() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val prefs = context.getSharedPreferences("calendar-settings", Context.MODE_PRIVATE); prefs.edit().clear().commit()
        val store = SettingsStore(context)
        val local = store.read().mondayFirst
        store.write(store.read().copy(theme = ThemeMode.DARK))
        assertFalse(prefs.contains("monday")); assertEquals(local, store.read().mondayFirst)
        store.write(store.read().copy(mondayFirst = !local))
        assertTrue(prefs.contains("monday")); assertEquals(!local, store.read().mondayFirst)
    }
    @Test fun todayAdvancesShortlyAfterMidnight() {
        assertEquals(31000L, millisUntilNextDay(LocalDateTime.parse("2026-11-30T23:59:30")))
        assertEquals(86401000L, millisUntilNextDay(LocalDateTime.parse("2026-11-30T00:00")))
    }
    @Test fun taskDatesAndSeriesEndsUseTheLocalizedFormat() {
        val text = mediumDate("2026-11-30", Locale.GERMANY)
        assertNotEquals("2026-11-30", text); assertTrue(text.contains("2026") && text.contains("30"))
        assertEquals("kein Datum", mediumDate("kein Datum", Locale.GERMANY))
    }
}

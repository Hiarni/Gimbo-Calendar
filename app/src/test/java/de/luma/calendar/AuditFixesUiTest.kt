package de.luma.calendar

import android.app.Application
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import de.luma.calendar.data.IcsFiles
import de.luma.calendar.model.*
import de.luma.calendar.ui.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*
import java.time.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "de-rDE")
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AuditFixesUiTest {
    @get:Rule val compose = createComposeRule()
    private val zone = ZoneId.systemDefault()
    private fun occurrence(event: Event) = Occurrence(event, LocalDateTime.parse(event.start).atZone(zone), LocalDateTime.parse(event.end).atZone(zone))

    @Test fun switchingADeviceAllDayEventToTimedUsesTheLocalZoneInsteadOfUtc() {
        val event = Event(id = 7, title = "Ausflug", start = "2026-10-14T00:00", end = "2026-10-15T00:00", allDay = true, zone = ZoneOffset.UTC.id, calendarId = 1)
        var saved: Event? = null
        compose.setContent { EventEditor(event, false, {}) { saved = it } }
        compose.onNodeWithText("Ganztägig").performSemanticsAction(SemanticsActions.OnClick) { it() }
        compose.onNodeWithText("Speichern").performSemanticsAction(SemanticsActions.OnClick) { it() }
        compose.waitForIdle()
        assertFalse(saved!!.allDay)
        assertEquals(zone.id, saved!!.zone)
    }

    @Test fun switchingAUtcTimedEventToAllDayAndBackKeepsItsTime() {
        val event = Event(id = 8, title = "Import", start = "2026-10-14T07:00", end = "2026-10-14T08:00", zone = ZoneOffset.UTC.id, calendarId = 1)
        var saved: Event? = null
        compose.setContent { EventEditor(event, false, {}) { saved = it } }
        repeat(2) { compose.onNodeWithText("Ganztägig").performSemanticsAction(SemanticsActions.OnClick) { it() } }
        compose.onNodeWithText("Speichern").performSemanticsAction(SemanticsActions.OnClick) { it() }
        compose.waitForIdle()
        assertEquals(ZoneOffset.UTC.id, saved!!.zone)
        assertEquals("2026-10-14T07:00", saved!!.start)
    }

    @Test fun dayViewShowsANightShiftOnlyOnItsStartDay() {
        val tuesday = LocalDate.of(2026, 10, 13)
        fun night(day: LocalDate) = Event(title = "Nachtschicht", start = day.minusDays(1).atTime(22, 0).toString(), end = day.atTime(6, 0).toString(), zone = zone.id, calendarId = ShiftEngine.CALENDAR_BASE - 100)
        compose.setContent { DayTimeline(tuesday, listOf(occurrence(night(tuesday)), occurrence(night(tuesday.plusDays(1)))), tuesday, {}, {}) }
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(0)
        assertEquals(1, compose.onAllNodesWithText("Nachtschicht", substring = true, useUnmergedTree = true).fetchSemanticsNodes().size)
    }

    @Test fun anEarlierSeriesEndDropsLaterSingleChangesSoTheEditorMustAsk() {
        val series = Event(id = 3, title = "Kurs", start = "2026-10-01T09:00", end = "2026-10-01T10:00", zone = zone.id, repeat = Repeat.WEEKLY)
        val skipped = EventException(3, "2026-12-24T09:00", null)
        assertNull(skipped.carriedTo(series, series.copy(until = "2026-12-01")))
        assertNotNull(skipped.carriedTo(series, series.copy(title = "Neuer Kurs")))
    }

    @Test fun nearlyUtf8IcsWithAStrayByteIsRejectedInsteadOfGarbled() {
        val bytes = "SUMMARY:Grüße ".toByteArray(Charsets.UTF_8) + byteArrayOf(0xA0.toByte())
        assertThrows(java.nio.charset.CharacterCodingException::class.java) { IcsFiles.decode(bytes) }
    }

    @Test fun removedCalendarIsReplacedInWidgetFilters() {
        val store = de.luma.calendar.widget.WidgetSettingsStore(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        store.write(5, de.luma.calendar.widget.WidgetSettings(calendars = setOf(2L, 3L), countdownCalendar = 2L))
        store.write(6, de.luma.calendar.widget.WidgetSettings(calendars = setOf(3L)))
        store.replaceCalendar(2L, 1L)
        assertEquals(setOf(1L, 3L), store.read(5).calendars)
        assertEquals(1L, store.read(5).countdownCalendar)
        assertEquals(setOf(3L), store.read(6).calendars)
    }

    @Test fun zeroTaskIntervalNamesTheIntervalNotTheDate() {
        val error = assertThrows(IllegalArgumentException::class.java) { CalendarTask(title = "Müll", due = "2026-10-14", repeat = Repeat.WEEKLY, interval = 0).checked() }
        assertEquals("Wiederholungsintervall: 1 bis 999.", error.message)
    }

    @Test fun realisticWindows1252GermanTextIsStillRead() {
        val bytes = "SUMMARY:Party „Spaß“ im Café’s Treff, viele Grüß…".toByteArray(charset("windows-1252"))
        assertTrue(IcsFiles.decode(bytes).contains("„Spaß“ im Café’s"))
    }

    @Test fun editingAMovedBirthdayKeepsCategoryAndBirthYear() {
        val event = Event(id = 9, title = "Oma", start = "2026-03-12T00:00", end = "2026-03-13T00:00", allDay = true, zone = zone.id, repeat = Repeat.YEARLY,
            category = Category.BIRTHDAY, birthYear = 1940, calendarId = Category.FAMILY.defaultCalendarId)
        var saved: Event? = null
        compose.setContent { androidx.compose.runtime.CompositionLocalProvider(LocalCalendars provides UserCalendar.defaults()) { EventEditor(event, false, {}) { saved = it } } }
        compose.onNodeWithText("Speichern").performSemanticsAction(SemanticsActions.OnClick) { it() }
        compose.waitForIdle()
        assertEquals(Category.BIRTHDAY, saved!!.category)
        assertEquals(1940, saved!!.birthYear)
    }
}

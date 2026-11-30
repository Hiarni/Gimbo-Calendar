package de.luma.calendar

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import de.luma.calendar.data.*
import de.luma.calendar.integrations.AttachmentStore
import de.luma.calendar.model.*
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ReliabilityDataTest {
    private val weekly = Event(id = 7, title = "Training", start = "2026-10-01T09:00", end = "2026-10-01T10:00", zone = "Europe/Berlin", repeat = Repeat.WEEKLY, calendarId = 1)
    private fun override(parent: Event, original: String, calendarId: Long = parent.calendarId) = EventException(parent.id, original,
        parent.copy(title = "Einzeln", start = original.replace("T09:00", "T18:00"), end = original.replace("T09:00", "T19:00"), repeat = Repeat.NONE, interval = 1, until = null, calendarId = calendarId)).checked(parent)

    @Test fun seriesEndChangeKeepsExceptionsThatStillBelongToTheSeries() {
        val shortened = weekly.copy(until = "2026-10-20")
        assertFalse(weekly.recurrenceChanged(shortened)); assertTrue(weekly.seriesChanged(shortened))
        val skip = EventException(weekly.id, "2026-10-08T09:00").checked(weekly)
        val late = EventException(weekly.id, "2026-10-22T09:00").checked(weekly)
        assertEquals(skip, skip.carriedTo(weekly, shortened))
        assertNull(late.carriedTo(weekly, shortened))
        assertNull(skip.carriedTo(weekly, weekly.copy(start = "2026-10-01T10:00", end = "2026-10-01T11:00")))
        assertNull(skip.carriedTo(weekly, weekly.copy(interval = 2)))
        assertEquals(late, late.carriedTo(weekly, weekly.copy(until = "2027-01-01")))
    }
    @Test fun movingSeriesToAnotherCalendarMovesOnlyOverridesOfTheOldCalendar() {
        val moved = weekly.copy(calendarId = 2)
        val carried = override(weekly, "2026-10-15T09:00").carriedTo(weekly, moved)!!
        assertEquals(2L, carried.calendarId); assertEquals(2L, carried.replacement!!.calendarId)
        assertEquals(carried, carried.checked(moved))
        val own = override(weekly, "2026-10-22T09:00", calendarId = 3)
        assertEquals(own, own.carriedTo(weekly, moved))
        val skip = EventException(weekly.id, "2026-10-08T09:00").checked(weekly)
        assertEquals(skip, skip.carriedTo(weekly, moved))
    }
    @Test fun invalidTimesFailWithTheAppMessageInsteadOfParserErrors() {
        val base = Event(title = "Urlaub", start = "2026-10-01T00:00", end = "2026-10-02T00:00", allDay = true, zone = "Europe/Berlin")
        listOf("24:00", "29:59", "7:00").forEach { time ->
            assertEquals("Ungültige Erinnerungszeit.", assertThrows(IllegalArgumentException::class.java) { base.copy(allDayReminderTime = time).checked() }.message)
        }
        assertEquals("23:59", base.copy(allDayReminderTime = "23:59").checked().allDayReminderTime)
        listOf(base.copy(start = "kaputt"), base.copy(end = "2026-13-01T00:00"), base.copy(zone = "Mars/Olympus"), base.copy(repeat = Repeat.DAILY, until = "2026-02-30")).forEach { event ->
            assertEquals("Bitte Eingaben prüfen.", assertThrows(IllegalArgumentException::class.java) { event.checked() }.message)
        }
    }
    @Test fun retryingFlowSurvivesErrorsButNotFatalOnes() = runBlocking {
        var attempts = 0; val errors = mutableListOf<Throwable>()
        val values = flow { attempts++; if (attempts < 3) error("kaputt $attempts"); emit(attempts) }.retrying({ errors += it }) { 0 }.toList()
        assertEquals(listOf(3), values); assertEquals(listOf("kaputt 1", "kaputt 2"), errors.map { it.message })
        assertThrows(OutOfMemoryError::class.java) { runBlocking { flow<Int> { throw OutOfMemoryError() }.retrying { 0 }.toList() } }
        Unit
    }
    @Test fun savingSeriesKeepsValidExceptionsAndMovesOverridesWithTheCalendar() = runBlocking {
        val context: Context = ApplicationProvider.getApplicationContext(); val db = CalendarDatabase.memoryBuilder(context).build()
        try {
            val repository = EventRepository(db)
            val parent = weekly.copy(id = 0, until = "2027-10-01").let { it.copy(id = repository.save(it)) }
            repository.exception(parent, "2026-10-08T09:00", null)
            repository.exception(parent, "2026-10-15T09:00", override(parent, "2026-10-15T09:00").replacement)
            repository.exception(parent, "2026-11-05T09:00", null)
            val moved = parent.copy(until = "2026-10-31", calendarId = 2); repository.save(moved)
            val left = db.exceptions().forEvent(parent.id)
            assertEquals(listOf("2026-10-08T09:00", "2026-10-15T09:00"), left.map { it.originalStart })
            assertEquals(listOf(2L), left.mapNotNull { it.replacement?.calendarId }); assertEquals(2L, left[1].calendarId)
            assertTrue(db.exceptions().forCalendar(1).isEmpty())
            repository.save(moved.copy(start = "2026-10-01T10:00", end = "2026-10-01T11:00"))
            assertTrue(db.exceptions().forEvent(parent.id).isEmpty())
        } finally { db.close() }
    }
    @Test fun archiveRestoreComparesTranslatedCalendarNames() = runBlocking {
        val context: Context = ApplicationProvider.getApplicationContext(); val db = CalendarDatabase.memoryBuilder(context).build()
        try {
            val backup = CalendarBackup(listOf(UserCalendar(id = 50, name = "Work", color = 0xFF112233)), listOf(Event(id = 9, title = "Import", start = "2026-10-01T09:00", end = "2026-10-01T10:00", zone = "Europe/Berlin", calendarId = 50)))
            AttachmentStore(context, db).restore(AttachmentArchive.Read(backup, emptyList(), emptyList())) { if (it == "Arbeit") "Work" else it }
            val names = db.calendars().all().map { it.name }
            assertTrue(names.contains("Work (Import 2)")); assertFalse(names.contains("Work"))
        } finally { db.close() }
    }
}

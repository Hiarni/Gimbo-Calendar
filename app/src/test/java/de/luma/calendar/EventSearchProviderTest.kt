package de.luma.calendar

import android.content.Context
import android.content.pm.PermissionInfo
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import de.luma.calendar.data.CalendarDatabase
import de.luma.calendar.integrations.EventSearchProvider
import de.luma.calendar.model.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class EventSearchProviderTest {
    private val zone = ZoneId.of("Europe/Vienna")
    private val now = ZonedDateTime.of(2026, 12, 30, 12, 0, 0, 0, zone).toInstant()
    private fun event(id: Long, title: String, start: String, end: String, location: String = "", repeat: Repeat = Repeat.NONE, allDay: Boolean = false, calendar: Long = 1) =
        Event(id = id, title = title, start = start, end = end, zone = zone.id, location = location, repeat = repeat, allDay = allDay, calendarId = calendar)
    private fun find(events: List<Event>, text: String, exceptions: List<EventException> = emptyList(), shifts: Boolean = false) =
        EventSearchProvider.find(events, exceptions, text, LocalDate.of(2026, 7, 1), LocalDate.of(2028, 1, 1), now, zone, shifts)

    @Test fun findsTitleAndPlaceWithoutAccents() {
        val events = listOf(event(1, "Zahnarzt Kontrolle", "2027-01-04T14:00", "2027-01-04T15:00", "Ringstraße 5, Graz"), event(2, "Müll", "2027-01-05T08:00", "2027-01-05T09:00"))
        assertEquals(listOf(1L), find(events, "zahnarzt graz").map { it.event.id })
        assertEquals(listOf(1L), find(events, "RINGSTRASSE").map { it.event.id })
        assertEquals(listOf(2L), find(events, "mull").map { it.event.id })
        assertTrue(find(events, "zahnarzt wien").isEmpty() && find(events, "  ").isEmpty())
    }

    @Test fun seriesGivesOnlyTheNextDateUpcomingBeforePast() {
        val events = listOf(event(1, "Training", "2026-11-02T18:00", "2026-11-02T19:00", repeat = Repeat.WEEKLY), event(2, "Training alt", "2026-10-01T18:00", "2026-10-01T19:00"))
        val moved = EventException(1, "2027-01-04T18:00", event(1, "Training", "2027-01-05T20:00", "2027-01-05T21:00"))
        val found = find(events, "training", listOf(moved))
        assertEquals(listOf(1L, 2L), found.map { it.event.id })
        assertEquals("2027-01-05T20:00", found.first().start.toLocalDateTime().toString())
    }

    @Test fun shiftsOnlyWhenTheyAreInLists() {
        val events = listOf(event(1, "Nachtdienst", "2027-01-04T20:00", "2027-01-05T06:00", calendar = ShiftEngine.CALENDAR_BASE))
        assertTrue(find(events, "nachtdienst").isEmpty())
        assertEquals(1, find(events, "nachtdienst", shifts = true).size)
    }

    @Test fun allDayIsMidnightUtc() {
        val row = EventSearchProvider.row(find(listOf(event(1, "Urlaub", "2027-01-04T00:00", "2027-01-06T00:00", allDay = true)), "urlaub").single())
        assertEquals(LocalDate.of(2027, 1, 4).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(), row[2])
        assertEquals(1, row[4])
    }

    @Test fun providerAnswersAndIsProtectedBySignature() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val day = LocalDate.now().plusDays(3)
        runBlocking { CalendarDatabase.get(context).events().insert(Event(title = "Friseur", start = day.atTime(10, 0).toString(), end = day.atTime(11, 0).toString(), location = "Hauptplatz 1")) }
        val base = Uri.parse("content://${context.packageName}.search")
        context.contentResolver.query(base.buildUpon().path("events").appendQueryParameter("q", "friseur").build(), null, null, null, null)!!.use {
            assertEquals(1, it.count); it.moveToFirst()
            assertEquals("Friseur", it.getString(1)); assertEquals("Hauptplatz 1", it.getString(5)); assertTrue(it.getString(6).contains("/"))
        }
        context.contentResolver.query(base.buildUpon().path("notes").appendQueryParameter("q", "friseur").build(), null, null, null, null)!!.use { assertEquals(0, it.count) }
        context.contentResolver.query(base.buildUpon().path("events").appendQueryParameter("q", "friseur").appendQueryParameter("from", "quatsch").appendQueryParameter("to", Long.MAX_VALUE.toString()).build(), null, null, null, null)!!.close()
        val provider = context.packageManager.resolveContentProvider("${context.packageName}.search", 0)!!
        assertEquals("${context.packageName}.permission.SEARCH", provider.readPermission); assertEquals(provider.readPermission, provider.writePermission)
        assertEquals(PermissionInfo.PROTECTION_SIGNATURE, context.packageManager.getPermissionInfo(provider.readPermission!!, 0).protection)
    }
}

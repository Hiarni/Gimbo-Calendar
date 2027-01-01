package de.luma.calendar

import de.luma.calendar.i18n.text
import de.luma.calendar.data.SubscriptionLinks
import de.luma.calendar.data.IcsFiles
import org.junit.Assert.assertEquals
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class AuditRound5Test {
    private fun ics(vararg events: List<String>) = (listOf("BEGIN:VCALENDAR", "VERSION:2.0") + events.flatMap { listOf("BEGIN:VEVENT") + it + "END:VEVENT" } + "END:VCALENDAR").joinToString("\r\n")

    @Test fun eventsSharingOneUidWithoutRecurrenceIdAreAllKept() {
        val text = ics(listOf("UID:1", "DTSTART:20261006T090000Z", "DTEND:20261006T100000Z", "SUMMARY:Erster"),
            listOf("UID:1", "DTSTART:20261007T090000Z", "DTEND:20261007T100000Z", "SUMMARY:Zweiter"),
            listOf("UID:1", "DTSTART:20261007T090000Z", "DTEND:20261007T100000Z", "SUMMARY:Zweiter"),
            listOf("UID:2", "DTSTART:20261008T090000Z", "DTEND:20261008T100000Z", "SUMMARY:Dritter"))
        val feed = IcsFiles.read(text)
        assertEquals(listOf("Erster", "Zweiter", "Dritter"), feed.events.map { it.title })
        assertEquals(0, feed.skipped)
        assertEquals(3, SubscriptionLinks.keys(feed).values.distinct().size)
    }

    @Test fun seriesSharingOneUidKeepTheirOwnCancelledDates() {
        val text = ics(listOf("UID:1", "DTSTART:20261006T090000Z", "DTEND:20261006T100000Z", "SUMMARY:Erster", "RRULE:FREQ=WEEKLY;COUNT=4", "EXDATE:20261013T090000Z"),
            listOf("UID:1", "DTSTART:20261007T090000Z", "DTEND:20261007T100000Z", "SUMMARY:Zweiter", "RRULE:FREQ=WEEKLY;COUNT=4", "EXDATE:20261021T090000Z"))
        val feed = IcsFiles.read(text)
        val first = feed.events.single { it.title == "Erster" }; val second = feed.events.single { it.title == "Zweiter" }
        assertEquals(1, feed.exceptions.count { it.eventId == first.id && it.replacement == null })
        assertEquals(1, feed.exceptions.count { it.eventId == second.id && it.replacement == null })
        val zone = java.time.ZoneOffset.UTC
        val shown = de.luma.calendar.model.EventEngine.occurrences(feed.events, java.time.LocalDate.parse("2026-10-01"), java.time.LocalDate.parse("2026-11-30"), zone, feed.exceptions)
        assertEquals(6, shown.size)
    }

    @Test fun aSeriesListedTwiceWithItsExceptionIsReadOnce() {
        val root = listOf("UID:A", "DTSTART:20261006T090000Z", "DTEND:20261006T100000Z", "SUMMARY:Jour fixe", "RRULE:FREQ=WEEKLY;COUNT=4")
        val moved = listOf("UID:A", "RECURRENCE-ID:20261013T090000Z", "DTSTART:20261014T090000Z", "DTEND:20261014T100000Z", "SUMMARY:Jour fixe")
        val feed = IcsFiles.read(ics(root, moved, root, moved))
        assertEquals(listOf("Jour fixe"), feed.events.map { it.title })
        assertEquals(1, feed.exceptions.size)
        assertEquals(0, feed.skipped)
    }

    @Test fun searchKeepsUpcomingBeforePastWithoutMergingDistantDays() {
        val zone = java.time.ZoneId.of("Europe/Vienna")
        fun at(day: String, hour: Int, title: String) = de.luma.calendar.model.EventEngine.occurrences(listOf(de.luma.calendar.model.Event(id = hour.toLong() + day.takeLast(2).toLong() * 100, title = title,
            start = "${day}T%02d:00".format(hour), end = "${day}T%02d:30".format(hour), zone = zone.id)), java.time.LocalDate.parse(day), java.time.LocalDate.parse(day).plusDays(1), zone).single()
        val now = java.time.ZonedDateTime.of(2026, 12, 21, 12, 0, 0, 0, zone).toInstant()
        val found = de.luma.calendar.ui.searchOrder(listOf(at("2026-12-10", 9, "Vorbei"), at("2026-12-28", 9, "Bald"), at("2027-01-05", 9, "Januar"), at("2026-12-21", 8, "Heute früh"), at("2026-12-21", 18, "Heute abend")), now)
        val sections = de.luma.calendar.ui.agendaSections(found, zone)
        assertEquals(listOf("2026-12", "2027-01", "2026-12"), sections.map { it.first.toString() })
        assertEquals(listOf("Heute abend", "Bald", "Januar", "Heute früh", "Vorbei"), sections.flatMap { m -> m.second.flatMap { d -> d.second.map { it.event.title } } })
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = CalendarApplication::class)
class AuditRound5ModelTest {
    @Test fun failedCalendarSaveIsReportedOnlyOnceInTheDialog() = kotlinx.coroutines.runBlocking {
        val app = org.robolectric.RuntimeEnvironment.getApplication() as CalendarApplication
        val model = CalendarViewModel(app)
        model.saveCalendar(de.luma.calendar.model.UserCalendar(0, "x".repeat(61), 0xFF69A1FF))
        kotlinx.coroutines.withTimeout(30_000) { model.state.first { it.calendarError != null && !it.busy } }
        org.junit.Assert.assertNull(kotlinx.coroutines.withTimeoutOrNull(500) { model.messages.first() })
        app.scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
        Unit
    }

    @Test fun failedCalendarRemovalShowsItsErrorInTheDialog() = kotlinx.coroutines.runBlocking {
        val app = org.robolectric.RuntimeEnvironment.getApplication() as CalendarApplication
        val model = CalendarViewModel(app)
        model.removeCalendar(1, 999)
        kotlinx.coroutines.withTimeout(30_000) { model.state.first { it.calendarError != null && !it.busy } }
        app.scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
        Unit
    }

    @Test fun removingASubscriptionNeverClaimsItsEventsWereMoved() = kotlinx.coroutines.runBlocking {
        val app = org.robolectric.RuntimeEnvironment.getApplication() as CalendarApplication
        val database = de.luma.calendar.data.CalendarDatabase.get(app); val model = CalendarViewModel(app)
        val own = de.luma.calendar.data.CalendarRepository(database).save(de.luma.calendar.model.UserCalendar(name = "Eigener", color = 0xFF51CAA4))
        val feed = de.luma.calendar.data.SubscriptionRepository(database).create(de.luma.calendar.model.UserCalendar(name = "Abo", color = 0xFF51CAA4), "https://example.org/a.ics", de.luma.calendar.model.CalendarBackup(emptyList(), emptyList()), 1)
        listOf(feed to "Abo entfernt", own to "Kalender gelöscht. Termine wurden übernommen.").forEach { (id, text) ->
            val message = async(kotlinx.coroutines.Dispatchers.Default, kotlinx.coroutines.CoroutineStart.UNDISPATCHED) { kotlinx.coroutines.withTimeout(30_000) { model.messages.first() } }
            model.removeCalendar(id, 1)
            org.junit.Assert.assertEquals(app.text(text), message.await())
        }
        app.scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
        Unit
    }

    @Test fun failedSaveWithoutEditorIsReportedAsMessage() = kotlinx.coroutines.runBlocking {
        val app = org.robolectric.RuntimeEnvironment.getApplication() as CalendarApplication
        val model = CalendarViewModel(app)
        model.save(de.luma.calendar.model.Event(title = " ", start = "2026-12-21T09:00", end = "2026-12-21T10:00"), inline = false)
        val message = kotlinx.coroutines.withTimeoutOrNull(30_000) { model.messages.first() }
        org.junit.Assert.assertNotNull(message)
        org.junit.Assert.assertNull(model.state.value.eventError)
        app.scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
        Unit
    }

    @Test fun newShiftPlanGetsAFreeIdEvenIfItsDraftIdWasTakenMeanwhile() {
        val draft = de.luma.calendar.model.ShiftPresets.plan(1, de.luma.calendar.model.ShiftPresets.models[0], java.time.LocalDate.of(2026, 12, 21), { it }).copy(name = "Neu")
        val saved = shiftPlansAfterSave(listOf(draft.copy(name = "Importiert")), draft, draft, new = true)
        assertEquals(listOf(1L to "Importiert", 2L to "Neu"), saved.map { it.id to it.name })
        assertEquals(listOf(1L to "Neu"), shiftPlansAfterSave(listOf(draft.copy(name = "Alt")), draft, draft, new = false).map { it.id to it.name })
    }
}

class TaskMergeTest {
    private val initial = de.luma.calendar.model.CalendarTask(id = 4, title = "Alt", due = "2026-12-21", calendarId = 1, notes = "a")

    @Test fun editorChangesWinAndUntouchedFieldsTakeTheNewerStoredValue() {
        val current = initial.copy(completed = true, important = true, due = "2026-12-28", anchor = "2026-12-28")
        val merged = initial.copy(title = "Neu", notes = "b").mergedWith(initial, current)
        assertEquals("Neu", merged.title); assertEquals("b", merged.notes)
        assertEquals(true, merged.completed); assertEquals(true, merged.important)
        assertEquals("2026-12-28", merged.due); assertEquals("2026-12-28", merged.anchor)
    }

    @Test fun anEditedDateKeepsTheEditorDateAndRepeat() {
        val current = initial.copy(due = "2026-12-28", anchor = "2026-12-28", title = "Fremd")
        val merged = initial.copy(due = "2027-01-05", anchor = "2027-01-05", repeat = de.luma.calendar.model.Repeat.WEEKLY).mergedWith(initial, current)
        assertEquals("2027-01-05", merged.due); assertEquals("2027-01-05", merged.anchor)
        assertEquals(de.luma.calendar.model.Repeat.WEEKLY, merged.repeat); assertEquals("Fremd", merged.title)
    }
}

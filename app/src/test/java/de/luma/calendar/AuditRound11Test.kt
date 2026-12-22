package de.luma.calendar

import android.app.AlarmManager
import android.app.Application
import androidx.test.core.app.ApplicationProvider
import de.luma.calendar.data.CalendarDatabase
import de.luma.calendar.model.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class AuditRound11Test {
    @Test fun departureRemindersAreScheduledAfterASubscriptionSync() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val db = CalendarDatabase.get(context)
        val next = ZonedDateTime.now().plusDays(1).withHour(10).truncatedTo(ChronoUnit.HOURS)
        val id = db.events().insert(Event(title = "Abo-Termin", start = next.toLocalDateTime().toString(), end = next.plusHours(1).toLocalDateTime().toString(), zone = next.zone.id))
        db.integrations().travel(TravelPlan(id, 30, 10))
        de.luma.calendar.integrations.synced(context)
        @Suppress("DEPRECATION") val travel = Shadows.shadowOf(context.getSystemService(AlarmManager::class.java)).scheduledAlarms
            .filter { Shadows.shadowOf(it.operation).savedIntent.getStringExtra("kind") == "travel" }
        assertEquals(listOf(next.toInstant().minusSeconds(2400).toEpochMilli()), travel.map { it.triggerAtTime })
    }

    @Test fun aFullAttachmentStoreStillRestoresTheEventsAndSkipsWhatDoesNotFit() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>(); val db = CalendarDatabase.memoryBuilder(context).build()
        try {
            val store = de.luma.calendar.integrations.AttachmentStore(context, db)
            val owner = db.events().insert(Event(title = "Alt", start = "2026-10-01T09:00", end = "2026-10-01T10:00", zone = "Europe/Vienna"))
            db.integrations().attach(EventAttachment(java.util.UUID.randomUUID().toString(), owner, "gross.pdf", "application/pdf", de.luma.calendar.integrations.AttachmentStore.MAX_TOTAL - 6))
            val folder = java.io.File(context.cacheDir, "restore-test").apply { mkdirs() }
            val files = listOf("a", "b").map { name -> java.io.File(folder, name).apply { writeText("12345") } }
            val backup = CalendarBackup(listOf(UserCalendar(id = 50, name = "Import", color = 0xFF112233)), listOf(Event(id = 9, calendarId = 50, title = "Import", start = "2026-10-02T09:00", end = "2026-10-02T10:00", zone = "Europe/Vienna")))
            val archive = de.luma.calendar.data.AttachmentArchive.Read(backup, files.map { EventAttachment(java.util.UUID.randomUUID().toString(), 9, it.name + ".txt", "text/plain", 5) to it })
            assertEquals(1 to 1, store.restore(archive))
            assertEquals(2, db.events().all().size); assertEquals(2, db.integrations().attachments().size)
        } finally { db.close() }
    }

    @Test fun anAllDaySeriesDayWithoutMidnightCanBeEditedAlone() {
        val cairo = java.time.ZoneId.of("Africa/Cairo")
        val event = Event(id = 3, title = "Ganztägig", start = "2026-04-20T00:00", end = "2026-04-21T00:00", zone = "Africa/Cairo", allDay = true, repeat = Repeat.DAILY)
        val occurrence = EventEngine.occurrences(listOf(event), java.time.LocalDate.of(2026, 4, 24), java.time.LocalDate.of(2026, 4, 25), cairo).single()
        val single = occurrence.asSingleEvent()
        assertEquals("2026-04-24T00:00", single.start); assertEquals("2026-04-25T00:00", single.end)
        single.checked()
    }

    @Test fun thePdfShiftExportFollowsTheLanguageAndTheTwelveHourClock() {
        val night = ShiftType("N", "Nacht", "N", 0xFF6A6FD8, "22:00", "06:00")
        val plan = ShiftPlan(1, "Plan", listOf(night), listOf("N"), "2026-03-02").checked()
        val export = ShiftExports.build(plan, LocalDate.of(2026, 3, 4), LocalDate.of(2026, 3, 4), emptyMap(), ZoneId.of("America/New_York"))
        val us = java.util.Locale.US
        val row = ShiftExports.rows(export, ShiftExportLabels(), us, de.luma.calendar.data.ShiftExportPdf.dates(us), de.luma.calendar.data.ShiftExportPdf.clock(us, false)).single()
        assertEquals("03/04/2026", row[0]); assertTrue(row[3], row[3].startsWith("10:00") && row[3].endsWith("PM")); assertTrue(row[4], row[4].endsWith("AM"))
        assertEquals("2026-03-04", ShiftExports.rows(export, ShiftExportLabels(), us).single()[0])
        assertEquals("04.03.2026", ShiftExports.rows(export, ShiftExportLabels(), java.util.Locale.GERMANY, de.luma.calendar.data.ShiftExportPdf.dates(java.util.Locale.GERMANY), de.luma.calendar.data.ShiftExportPdf.clock(java.util.Locale.GERMANY, true)).single()[0])
    }

    @Test fun leftoverRestoreFoldersAreRemovedAtStart() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val folder = java.io.File(context.cacheDir, "restore-${java.util.UUID.randomUUID()}").apply { mkdirs(); resolve("anhang").writeText("geheim") }
        de.luma.calendar.integrations.AttachmentStore.dropDeadTemps(context)
        assertFalse(folder.exists())
    }

    @Test fun floatingTimesUseTheCalendarTimeZoneOfTheFile() {
        val text = "BEGIN:VCALENDAR\r\nVERSION:2.0\r\nX-WR-TIMEZONE:America/New_York\r\nBEGIN:VEVENT\r\nUID:a\r\nDTSTART:20270510T090000\r\nDTEND:20270510T100000\r\nSUMMARY:Call\r\nEND:VEVENT\r\nEND:VCALENDAR\r\n"
        val event = de.luma.calendar.data.IcsFiles.read(text, ZoneId.of("Europe/Vienna")).events.single()
        assertEquals("America/New_York", event.zone); assertEquals("2027-05-10T09:00", event.start)
        assertEquals("Europe/Vienna", de.luma.calendar.data.IcsFiles.read(text.replace("X-WR-TIMEZONE:America/New_York\r\n", ""), ZoneId.of("Europe/Vienna")).events.single().zone)
        val second = text.replace("X-WR-TIMEZONE:America/New_York\r\n", "").replace("UID:a", "UID:b")
        assertEquals(listOf("Europe/Vienna", "Europe/Vienna"), de.luma.calendar.data.IcsFiles.read(text + second, ZoneId.of("Europe/Vienna")).events.map { it.zone })
    }

    @Test fun aTaskPlannedIntoTheMissingHourBecomesAValidEvent() {
        val zone = java.time.ZoneId.of("Europe/Vienna")
        val event = de.luma.calendar.ui.plannedEvent("Steuer", java.time.LocalDateTime.parse("2027-03-28T02:30"), 30, 1, Category.PERSONAL, zone)
        assertEquals("2027-03-28T03:30", event.start); assertEquals("2027-03-28T04:00", event.end)
        event.checked()
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = CalendarApplication::class)
class AuditRound11ModelTest {
    @Test fun otherWorkDoesNotLockTheEventEditor() = runBlocking {
        val app = org.robolectric.RuntimeEnvironment.getApplication() as CalendarApplication
        val model = CalendarViewModel(app)
        val seen = java.util.Collections.synchronizedList(mutableListOf<Boolean>())
        val watch = launch(kotlinx.coroutines.Dispatchers.Unconfined) { model.state.collect { seen += it.saving } }
        model.saveCalendar(UserCalendar(0, "Reise", 0xFF69A1FF))
        kotlinx.coroutines.withTimeout(30_000) { model.state.first { !it.busy } }
        assertFalse(true in seen)
        model.save(Event(title = "Arzt", start = "2027-05-03T09:00", end = "2027-05-03T10:00", zone = "Europe/Vienna", calendarId = 1))
        assertTrue(model.state.value.saving)
        kotlinx.coroutines.withTimeout(30_000) { model.state.first { !it.busy && !it.saving } }
        watch.cancel(); app.scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
        Unit
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = CalendarApplication::class)
class AuditRound11RepairTest {
    private fun planned() = androidx.work.WorkManager.getInstance(ApplicationProvider.getApplicationContext()).getWorkInfosForUniqueWork("reminder-repair").get().any { !it.state.isFinished }
    @Test fun androidTwelveRebuildsRemindersDailyAndNewerAndroidStops() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        de.luma.calendar.reminders.ReminderRepair.schedule(context, 31); assertTrue(planned())
        de.luma.calendar.reminders.ReminderRepair.schedule(context, 33); assertFalse(planned())
    }
}

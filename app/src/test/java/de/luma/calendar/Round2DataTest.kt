package de.luma.calendar

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import de.luma.calendar.data.*
import de.luma.calendar.model.*
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class Round2DataTest {
    private fun ics(vararg body: String) = (listOf("BEGIN:VCALENDAR", "VERSION:2.0", "PRODID:-//Test//EN") + body + "END:VCALENDAR").joinToString("\r\n") + "\r\n"
    private val europe = arrayOf("BEGIN:STANDARD", "DTSTART:16011028T030000", "RRULE:FREQ=YEARLY;BYDAY=-1SU;BYMONTH=10", "TZOFFSETFROM:+0200", "TZOFFSETTO:+0100", "END:STANDARD",
        "BEGIN:DAYLIGHT", "DTSTART:16010325T020000", "RRULE:FREQ=YEARLY;BYDAY=-1SU;BYMONTH=3", "TZOFFSETFROM:+0100", "TZOFFSETTO:+0200", "END:DAYLIGHT")
    private fun vevent(uid: String, start: String, vararg extra: String) = arrayOf("BEGIN:VEVENT", "UID:$uid", "SUMMARY:$uid", start, *extra, "END:VEVENT")

    @Test fun backupWithMoreThanTenThousandEventsCanBeRestored() {
        val events = (1..10001L).map { Event(id = it, title = "E$it", start = "2026-01-01T09:00", end = "2026-01-01T10:00", zone = "UTC", calendarId = 1) }
        val backup = CalendarFiles.readCalendarBackup(CalendarFiles.backup(events, UserCalendar.defaults()))
        assertEquals(10001, backup.events.size)
    }
    @Test fun completingOverdueRecurringTaskMovesToTodayOrLater() {
        val daily = CalendarTask(title = "Medikament", due = "2026-11-20", repeat = Repeat.DAILY).checked()
        assertEquals("2026-11-30", daily.finish(LocalDate.parse("2026-11-30")).due)
        assertEquals("2026-12-01", daily.copy(due = "2026-11-30").finish(LocalDate.parse("2026-11-30")).due)
        val weekly = CalendarTask(title = "Müll", due = "2026-10-01", repeat = Repeat.WEEKLY).checked()
        assertEquals("2026-12-03", weekly.finish(LocalDate.parse("2026-11-30")).due)
        assertEquals("2026-10-08", weekly.finish(LocalDate.parse("2026-09-01")).due)
    }
    @Test fun allDayEventOnMidnightDstDayStaysOnItsDay() {
        val azores = ZoneId.of("Atlantic/Azores")
        val day = Event(id = 1, title = "Ostern", start = "2027-03-28T00:00", end = "2027-03-29T00:00", allDay = true).checked()
        val o = EventEngine.occurrences(listOf(day), LocalDate.parse("2027-03-28"), LocalDate.parse("2027-03-29"), azores).single()
        assertEquals(LocalDateTime.parse("2027-03-29T00:00"), o.end.toLocalDateTime())
        assertTrue(EventEngine.occurrences(listOf(day), LocalDate.parse("2027-03-29"), LocalDate.parse("2027-03-30"), azores).isEmpty())
        val series = day.copy(start = "2026-03-28T00:00", end = "2026-03-29T00:00", repeat = Repeat.YEARLY)
        val change = EventException(1, "2027-03-28T00:00", series.copy(start = "2027-03-28T00:00", end = "2027-03-29T00:00", repeat = Repeat.NONE, title = "Geändert"))
        assertTrue(EventEngine.occurrences(listOf(series), LocalDate.parse("2027-03-29"), LocalDate.parse("2027-03-30"), azores, listOf(change)).isEmpty())
    }
    @Test fun aNotificationFromAnotherZoneStillFindsItsEvent() {
        val day = LocalDate.parse("2026-06-10"); val vienna = ZoneId.of("Europe/Vienna"); val tokyo = ZoneId.of("Asia/Tokyo"); val london = ZoneId.of("Europe/London")
        val whole = Event(id = 1, title = "Messe", start = "2026-06-10T00:00", end = "2026-06-11T00:00", allDay = true); val late = Event(id = 2, title = "Zug", start = "2026-06-10T23:00", end = "2026-06-10T23:30", zone = "Europe/Vienna")
        fun key(event: Event) = EventEngine.occurrences(listOf(event), day, day.plusDays(1), vienna).single().key
        fun found(event: Event, key: String?, zone: ZoneId) = de.luma.calendar.ui.targeted(listOf(event), day, key, emptyList(), zone)?.event?.title
        assertEquals("Messe", found(whole, key(whole), london)); assertEquals("Zug", found(late, key(late), tokyo)); assertNull(found(late, "2/x", vienna)); assertNull(found(late, null, tokyo)); assertEquals("Zug", found(late, null, vienna))
        assertNull(found(whole.copy(repeat = Repeat.DAILY), "1/2026-06-09T12:00", vienna))
    }
    @Test fun thisAndFollowingInsideSpringGapCanBeSaved() {
        val weekly = Event(id = 1, title = "Nacht", start = "2026-03-22T02:30", end = "2026-03-22T03:30", zone = "Europe/Berlin", repeat = Repeat.WEEKLY).checked()
        assertEquals("2026-03-29T02:30", weekly.futureDraft("2026-03-29T02:30").checked().start)
        assertThrows(IllegalArgumentException::class.java) { weekly.copy(start = "2026-03-29T02:30", end = "2026-03-29T03:00", repeat = Repeat.NONE).checked() }
    }
    @Test fun taskOriginsSurviveBackupAndAreValidated() {
        val tasks = listOf(CalendarTask(10, "A", calendarId = 1), CalendarTask(20, "B", calendarId = 1))
        val text = CalendarFiles.backup(emptyList(), UserCalendar.defaults(), tasks = tasks, origins = listOf(TaskOrigin("ext-b", 20, "base"), TaskOrigin("gone", 99, "")))
        assertEquals(listOf(TaskOrigin("ext-b", 2, "base")), CalendarFiles.readCalendarBackup(text).taskOrigins)
        val root = JSONObject(text)
        root.getJSONArray("taskOrigins").put(JSONObject().put("uid", "ext-b").put("task", 1).put("baseline", ""))
        assertThrows(IllegalArgumentException::class.java) { CalendarFiles.readCalendarBackup(root.toString()) }
        root.getJSONArray("taskOrigins").remove(1); root.getJSONArray("taskOrigins").getJSONObject(0).put("task", 3)
        assertThrows(IllegalArgumentException::class.java) { CalendarFiles.readCalendarBackup(root.toString()) }
        root.remove("taskOrigins")
        assertTrue(CalendarFiles.readCalendarBackup(root.toString()).taskOrigins.isEmpty())
    }
    @Test fun theLargestExchangedTaskStaysReadableInABackup() {
        val steps = List(CalendarTask.MAX_STEPS) { NoteItem(text = "\"\\/".repeat(66)) }
        val task = CalendarTask(10, "A".repeat(200), calendarId = 1, notes = "\"".repeat(CalendarTask.MAX_NOTES), steps = steps).checked()
        val baseline = de.luma.calendar.integrations.TaskExchange.fingerprint(task); assertTrue(baseline.length in 4097..TaskOrigin.MAX_BASELINE)
        val text = CalendarFiles.backup(emptyList(), UserCalendar.defaults(), tasks = listOf(task), origins = listOf(TaskOrigin("ext", 10, baseline)))
        assertEquals(baseline, CalendarFiles.readCalendarBackup(text).taskOrigins.single().baseline)
    }
    @Test fun importRestoresTaskOriginsWithoutReplacingExistingOnes() = runBlocking {
        val db = CalendarDatabase.memoryBuilder(ApplicationProvider.getApplicationContext()).build()
        try {
            val backup = CalendarBackup(UserCalendar.defaults(), emptyList(), tasks = listOf(CalendarTask(title = "A", calendarId = 1), CalendarTask(title = "B", calendarId = 1)),
                taskOrigins = listOf(TaskOrigin("ext-b", 2, "base")))
            CalendarRepository(db).import(backup)
            val b = db.tasks().all().single { it.title == "B" }
            assertEquals(TaskOrigin("ext-b", b.id, "base"), db.integrations().origin("ext-b"))
            CalendarRepository(db).import(backup)
            assertEquals(b.id, db.integrations().origin("ext-b")!!.taskId)
            assertEquals(4, db.tasks().all().size)
        } finally { db.close() }
    }
    @Test fun deeplyNestedJsonIsRejectedInsteadOfCrashing() {
        val text = "{\"a\":" + "[".repeat(1_000_000)
        val error = assertThrows(IllegalArgumentException::class.java) { CalendarFiles.readCalendarBackup(text) }
        assertEquals("Keine unterstützte Gimbo-Kalender-Sicherung.", error.message)
    }
    @Test fun storedPayloadsAreReadWithoutRevalidation() {
        val stored = EventCodec.json(Event(id = 1, title = "x", start = "2026-01-01T09:00", end = "2026-01-01T10:00", calendarId = 1)).put("title", "").toString()
        assertEquals("", EventPayloadConverter().decode(stored)!!.title)
        assertThrows(IllegalArgumentException::class.java) { EventCodec.read(JSONObject(stored)) }
    }
    @Test fun nextRemindersMatchFullExpansion() {
        val zone = ZoneId.of("Europe/Vienna")
        fun reference(event: Event, now: Instant, exceptions: List<EventException>): List<EventEngine.ScheduledReminder> {
            val offsets = (event.reminderOffsets + exceptions.filter { it.eventId == event.id }.flatMap { it.replacement?.reminderOffsets.orEmpty() }).distinct()
            val today = now.atZone(zone).toLocalDate()
            val all = EventEngine.occurrences(listOf(event), today.minusDays(2), today.plusYears(5).coerceAtMost(LocalDate.of(2101, 1, 1)), zone, exceptions, maxOccurrences = 20000)
            return offsets.mapNotNull { m -> all.asSequence().filter { m in it.event.reminderOffsets }.map { EventEngine.ScheduledReminder(it, m, it.event.reminderAt(it, m)) }.filter { it.trigger > now }.minByOrNull { it.trigger } }
        }
        val daily = Event(id = 1, title = "D", start = "2026-01-01T09:00", end = "2026-01-01T10:00", zone = zone.id, repeat = Repeat.DAILY, reminderMinutes = 10, calendarId = 1)
        val birthday = Event(id = 2, title = "B", start = "1990-07-14T00:00", end = "1990-07-15T00:00", allDay = true, repeat = Repeat.YEARLY, reminderMinutes = 0, additionalReminders = listOf(40320), allDayReminderTime = "23:30", calendarId = 4)
        val weekly = Event(id = 3, title = "W", start = "2026-01-05T08:00", end = "2026-01-05T09:00", zone = zone.id, repeat = Repeat.WEEKLY, reminderMinutes = 60, calendarId = 1)
        val cancelled = (0 until 30L).map { EventException(3, LocalDateTime.parse("2026-01-05T08:00").plusWeeks(it).toString()) }
        val moved = EventException(3, "2026-08-03T08:00", weekly.copy(start = "2026-08-04T23:00", end = "2026-08-04T23:30", repeat = Repeat.NONE, reminderMinutes = 1440, additionalReminders = listOf(120)))
        val far = Event(id = 4, title = "F", start = "2028-05-01T12:00", end = "2028-05-01T13:00", zone = "America/New_York", reminderMinutes = 30, calendarId = 1)
        val monthly = Event(id = 5, title = "M", start = "2026-01-31T00:00", end = "2026-02-01T00:00", allDay = true, repeat = Repeat.MONTHLY, reminderMinutes = 40320, calendarId = 1)
        val cases = listOf(daily to emptyList(), birthday to emptyList(), weekly to cancelled + moved, far to emptyList(), monthly to emptyList<EventException>())
        listOf("2026-01-01T00:00:00Z", "2026-03-29T00:30:00Z", "2026-06-20T12:00:00Z", "2026-07-30T22:00:00Z", "2100-12-01T00:00:00Z").map(Instant::parse).forEach { now ->
            cases.forEach { (event, exceptions) -> assertEquals("${event.title} $now", reference(event, now, exceptions), EventEngine.nextReminders(event, now, zone, exceptions)) }
        }
    }
    @Test fun customVTimezoneIsMappedByRulesNameAndLocation() {
        fun read(tzid: String, vararg extra: String) = IcsFiles.read(ics("BEGIN:VTIMEZONE", "TZID:$tzid", *extra, *europe, "END:VTIMEZONE",
            *vevent("w", "DTSTART;TZID=\"$tzid\":20270115T100000", "DTEND;TZID=\"$tzid\":20270115T110000"),
            *vevent("s", "DTSTART;TZID=\"$tzid\":20270715T100000", "DTEND;TZID=\"$tzid\":20270715T110000")), ZoneOffset.UTC).events
        val custom = read("Customized Time Zone")
        assertEquals(listOf(Instant.parse("2027-01-15T09:00:00Z"), Instant.parse("2027-07-15T08:00:00Z")), custom.map { LocalDateTime.parse(it.start).atZone(ZoneId.of(it.zone)).toInstant() })
        assertEquals("Europe/Amsterdam", read("(UTC+01:00) Amsterdam, Berlin, Bern, Rom, Stockholm, Wien").first().zone)
        assertEquals("Europe/Vienna", read("Lotus Zone", "X-LIC-LOCATION:Europe/Vienna").first().zone)
        val fixed = IcsFiles.read(ics("BEGIN:VTIMEZONE", "TZID:India", "BEGIN:STANDARD", "DTSTART:19700101T000000", "TZOFFSETFROM:+0530", "TZOFFSETTO:+0530", "END:STANDARD", "END:VTIMEZONE",
            *vevent("i", "DTSTART;TZID=India:20270115T100000", "DTEND;TZID=India:20270115T110000")), ZoneOffset.UTC).events.single()
        assertEquals(Instant.parse("2027-01-15T04:30:00Z"), LocalDateTime.parse(fixed.start).atZone(ZoneId.of(fixed.zone)).toInstant())
    }
    @Test fun icsImportCountsSkippedEntries() {
        val backup = IcsFiles.read(ics(*vevent("ok", "DTSTART:20270115T100000Z", "DTEND:20270115T110000Z", "RRULE:FREQ=WEEKLY"),
            *vevent("ok", "DTSTART:20270122T120000Z", "DTEND:20270122T130000Z", "RECURRENCE-ID;RANGE=THISANDFUTURE:20270122T100000Z"),
            *vevent("bad", "DTSTART:20270115T100000Z", "RRULE:FREQ=SECONDLY"),
            *vevent("gone", "DTSTART:20270115T100000Z", "STATUS:CANCELLED")), ZoneOffset.UTC)
        assertEquals(listOf("ok"), backup.events.map { it.title })
        assertEquals(2, backup.skipped)
        assertEquals(0, CalendarFiles.readCalendarBackup(CalendarFiles.backup(emptyList())).skipped)
    }
}

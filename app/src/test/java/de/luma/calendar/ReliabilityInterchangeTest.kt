package de.luma.calendar

import android.Manifest
import android.app.Application
import android.content.*
import android.database.*
import android.net.Uri
import android.provider.CalendarContract
import android.provider.ContactsContract
import androidx.test.core.app.ApplicationProvider
import de.luma.calendar.data.CalendarDatabase
import de.luma.calendar.data.IcsFiles
import de.luma.calendar.integrations.*
import de.luma.calendar.model.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver
import java.time.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ReliabilityInterchangeTest {
    private val context: Application get() = ApplicationProvider.getApplicationContext()
    private val namespace = "6f1c2a52-7d3e-4c1b-9a4f-0b8e5d2c7a10"
    private fun file(vararg body: String) = (listOf("BEGIN:VCALENDAR", "VERSION:2.0", "PRODID:-//Test//EN") + body.toList() + "END:VCALENDAR").joinToString("\r\n", postfix = "\r\n")
    private class Contacts(val rows: List<Pair<String, String>>) : ContentProvider() {
        override fun onCreate() = true
        override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor = MatrixCursor(projection!!).apply {
            rows.forEachIndexed { i, (name, date) -> val values = mapOf(ContactsContract.Data.CONTACT_ID to i.toLong(), ContactsContract.Data.DISPLAY_NAME to name, ContactsContract.CommonDataKinds.Event.START_DATE to date); addRow(projection.map { values[it] }.toTypedArray<Any?>()) }
        }
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = error("Read-only")
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = error("Read-only")
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = error("Read-only")
    }
    @Test fun icsImportSkipsUnsupportedPartsInsteadOfRejectingTheFile() {
        val text = file("BEGIN:VTODO", "UID:todo", "SUMMARY:Task", "BEGIN:VALARM", "ACTION:DISPLAY", "TRIGGER:-PT5M", "END:VALARM", "END:VTODO", "BEGIN:VJOURNAL", "UID:journal", "END:VJOURNAL",
            "BEGIN:VEVENT", "UID:meeting", "DTSTART;TZID=\"W. Europe Standard Time\":20261005T090000", "DURATION:PT1H30M", "SUMMARY:Meeting", "ORGANIZER;CN=\"Doe; Jane\":mailto:jane@example.test",
            "ATTENDEE;CN=Max:mailto:max@example.test", "CATEGORIES:Work,Private", "CATEGORIES:Other", "ATTACH;ENCODING=BASE64;VALUE=BINARY:" + "A".repeat(30000),
            "BEGIN:VALARM", "ACTION:NONE", "TRIGGER;VALUE=DATE-TIME:19760401T005545Z", "END:VALARM", "BEGIN:VALARM", "ACTION:DISPLAY", "TRIGGER:-P1W", "END:VALARM",
            "BEGIN:VALARM", "ACTION:AUDIO", "TRIGGER:-PT10M", "END:VALARM", "END:VEVENT",
            "BEGIN:VEVENT", "UID:rdate", "DTSTART:20261006T090000Z", "DTEND:20261006T100000Z", "RDATE:20261007T090000Z", "SUMMARY:Skipped", "END:VEVENT",
            "BEGIN:VEVENT", "UID:orphan", "RECURRENCE-ID:20261008T090000Z", "DTSTART:20261008T100000Z", "DTEND:20261008T110000Z", "SUMMARY:Invited", "END:VEVENT",
            "BEGIN:VEVENT", "UID:point", "DTSTART;TZID=/mozilla.org/20050126_1/Europe/Vienna:20261009T080000", "SUMMARY:", "END:VEVENT",
            "BEGIN:VEVENT", "UID:long", "DTSTART;value=date:20261010", "SUMMARY:" + "x".repeat(300), "END:VEVENT")
        for (variant in listOf(text, text.replace("\r\n", "\r"))) {
            val backup = IcsFiles.read(variant, untitled = "Untitled")
            assertEquals(listOf("Meeting", "Invited", "Untitled", "x".repeat(200)), backup.events.map { it.title })
            assertEquals(Repeat.NONE, backup.events[1].repeat); assertEquals("orphan#20261008T090000Z", backup.uids[backup.events[1].id])
            val meeting = backup.events[0]
            assertEquals("Europe/Berlin", meeting.zone); assertEquals("2026-10-05T09:00", meeting.start); assertEquals("2026-10-05T10:30", meeting.end)
            assertEquals(listOf(10080), meeting.reminderOffsets); assertEquals("Work", backup.categories.single().name); assertEquals(backup.categories.single().id, meeting.categoryId)
            assertEquals("Europe/Vienna", backup.events[2].zone); assertEquals("2026-10-09T08:01", backup.events[2].end)
            assertTrue(backup.events[3].allDay); assertEquals("2026-10-11T00:00", backup.events[3].end)
        }
        val error = assertThrows(IllegalArgumentException::class.java) { IcsFiles.read(file("BEGIN:VEVENT", "UID:rdate", "DTSTART:20261006T090000Z", "DTEND:20261006T100000Z", "RDATE:20261007T090000Z", "SUMMARY:Only", "END:VEVENT")) }
        assertEquals("Diese ICS-Funktion wird noch nicht unterstützt.", error.message)
    }
    @Test fun invalidAndDuplicateExdatesAndRecurrenceIdsAreDroppedPerOccurrence() {
        val backup = IcsFiles.read(file("BEGIN:VEVENT", "UID:series", "DTSTART;TZID=Europe/Berlin:20260105T090000", "DTEND;TZID=Europe/Berlin:20260105T100000", "RRULE:FREQ=WEEKLY", "SUMMARY:Series",
            "EXDATE;TZID=Europe/Berlin:20260112T090000,20260112T090000", "EXDATE;TZID=Europe/Berlin:20260113T090000", "END:VEVENT",
            "BEGIN:VEVENT", "UID:series", "RECURRENCE-ID;TZID=Europe/Berlin:20260114T090000", "DTSTART;TZID=Europe/Berlin:20260114T110000", "DTEND;TZID=Europe/Berlin:20260114T120000", "END:VEVENT",
            "BEGIN:VEVENT", "UID:series", "RECURRENCE-ID;TZID=Europe/Berlin:20260119T090000", "DTSTART;TZID=Europe/Berlin:20260119T110000", "DTEND;TZID=Europe/Berlin:20260119T120000", "END:VEVENT"))
        assertEquals("Series", backup.events.single().title)
        assertEquals(listOf("2026-01-12T09:00" to null, "2026-01-19T09:00" to "2026-01-19T11:00"), backup.exceptions.map { it.originalStart to it.replacement?.start })
    }
    @Test fun foldedUtf8SequencesAreJoinedBeforeDecoding() {
        val bytes = "BEGIN:VCALENDAR\r\nSUMMARY:Caf".toByteArray() + byteArrayOf(0xC3.toByte()) + "\r\n ".toByteArray() + byteArrayOf(0xA9.toByte()) + "\r\n\tX\nY".toByteArray()
        assertEquals("BEGIN:VCALENDAR\r\nSUMMARY:CaféX\nY", IcsFiles.decode(bytes))
    }
    @Test fun icsExportUsesStableUidsAndUtcInsteadOfZ() {
        val event = Event(id = 3, title = "Device copy", start = "2026-10-05T09:00", end = "2026-10-05T10:00", zone = "Z", repeat = Repeat.WEEKLY, reminderMinutes = 10)
        fun export() = IcsFiles.write(listOf(event), UserCalendar.defaults(), listOf(EventException(3, "2026-10-12T09:00")), namespace = namespace)
        val text = export()
        assertEquals(2, text.split("\r\n").count { it == "UID:$namespace-event-3@luma.calendar" })
        assertEquals(text.split("\r\n").filter { it.startsWith("UID:") }, export().split("\r\n").filter { it.startsWith("UID:") })
        assertFalse(text.contains("TZID=Z")); assertTrue(text.contains("DTSTART;TZID=UTC:20261005T090000")); assertTrue(text.contains("TZID:UTC"))
        val read = IcsFiles.read(text)
        assertEquals("UTC", read.events.single().zone); assertEquals(event.start, read.events.single().start); assertEquals("2026-10-12T09:00", read.exceptions.single().originalStart)
    }
    @Test fun recurringTaskExportUsesCurrentDueAndKeepsAnchorForOwnRoundTrip() {
        val task = CalendarTask(5, "Rent", "2026-03-31", repeat = Repeat.MONTHLY, anchor = "2026-01-31")
        val text = TaskExchange.write(listOf(task), emptyList(), namespace)
        assertTrue(text.contains("DTSTART;VALUE=DATE:20260331")); assertTrue(text.contains("DUE;VALUE=DATE:20260331")); assertTrue(text.contains("X-GIMBO-ANCHOR;VALUE=DATE:20260131"))
        val read = TaskExchange.scan(text, 1).first.single()
        assertEquals(task.copy(id = 0), read.task)
        val legacy = text.replace("DTSTART;VALUE=DATE:20260331", "DTSTART;VALUE=DATE:20260131").replace("X-GIMBO-ANCHOR;VALUE=DATE:20260131\r\n", "")
        assertEquals("2026-01-31", TaskExchange.scan(legacy, 1).first.single().task.anchor)
        assertEquals(5L, TaskExchange.ownTaskId(read.uid, namespace)); assertNull(TaskExchange.ownTaskId(read.uid, "1d0f4b7e-2c3a-4e5f-8a9b-0c1d2e3f4a5b"))
        assertNull(TaskExchange.ownTaskId("$namespace-event-5@luma.calendar", namespace)); assertNull(TaskExchange.ownTaskId(read.uid, null))
    }
    @Test fun reimportingOwnTaskExportMatchesLocalTasksInsteadOfDuplicating() = runBlocking {
        val db = CalendarDatabase.memoryBuilder(context).build()
        try {
            val id = db.tasks().insert(CalendarTask(title = "Report", due = "2030-10-01"))
            val exported = TaskExchange.scan(TaskExchange.write(db.tasks().all(), db.integrations().origins(), namespace), 1).first
            val plan = TaskExchange.preview(db, exported, namespace)
            assertEquals(TaskChange.UNCHANGED, plan.single().change); assertEquals(id, plan.single().local!!.id)
            TaskExchange.apply(db, plan); assertEquals(1, db.tasks().all().size); assertEquals(id, db.integrations().origin(exported.single().uid)!!.taskId)
            db.tasks().update(db.tasks().find(id)!!.copy(title = "Report v2"))
            assertEquals(TaskChange.LOCAL_CHANGED, TaskExchange.preview(db, exported, namespace).single().change)
            db.integrations().origins().forEach { db.tasks().delete(it.taskId) }; val fresh = db.tasks().insert(CalendarTask(title = "Other", due = "2030-10-02"))
            val renamed = exported.map { it.copy(uid = "$namespace-$fresh@luma.calendar") }
            assertEquals(TaskChange.CONFLICT, TaskExchange.preview(db, renamed, namespace).single().change)
            assertEquals(TaskChange.NEW, TaskExchange.preview(db, renamed).single().change)
        } finally { db.close() }
    }
    @Test fun birthdayImportSkipsBadContactsAndShowsLeapDayBirthdaysEveryYear() {
        ShadowContentResolver.registerProviderInternal(ContactsContract.AUTHORITY, Contacts(listOf("Leap" to "--02-29", "Old" to "1850-03-01", "Iso" to "1980-05-23T00:00:00.000Z",
            " " to "1990-01-01", "Broken" to "next Friday", "Plain" to "19750102")))
        val events = ContactBirthdays.read(context.contentResolver).events
        assertEquals(listOf("Leap", "Old", "Iso", "Plain"), events.map { it.title })
        assertEquals(listOf("2024-02-28T00:00", "2024-03-01T00:00", "1980-05-23T00:00", "1975-01-02T00:00"), events.map { it.start })
        assertEquals(listOf(null, null, 1980, 1975), events.map { it.birthYear })
        assertTrue(EventEngine.occurrences(events.take(1), LocalDate.parse("2027-01-01"), LocalDate.parse("2028-01-01"), ZoneOffset.UTC).isNotEmpty())
        ShadowContentResolver.registerProviderInternal(ContactsContract.AUTHORITY, Contacts(listOf("Broken" to "next Friday")))
        assertEquals("Ein Geburtstag hat ein nicht unterstütztes Datumsformat.", assertThrows(IllegalArgumentException::class.java) { ContactBirthdays.read(context.contentResolver) }.message)
    }
    @Test fun badDeviceRowsAreRepairedInsteadOfFailingTheWholeSource() {
        context.getSharedPreferences("device-calendar-links", 0).edit().clear().commit()
        Shadows.shadowOf(context).grantPermissions(Manifest.permission.READ_CALENDAR)
        val provider = MutableCalendarProvider(); ShadowContentResolver.registerProviderInternal(CalendarContract.AUTHORITY, provider)
        val base = LocalDate.now().plusDays(3).atTime(9, 0).atZone(ZoneId.of("Europe/Vienna")).toInstant()
        provider.rows += MutableCalendarProvider.Row(71, 7, "Zero", base, base)
        provider.rows += MutableCalendarProvider.Row(72, 7, "Long", base, base.plus(Duration.ofDays(400)))
        provider.rows += MutableCalendarProvider.Row(73, 7, "  ", base.plusSeconds(7200), base.plusSeconds(10800), notes = "n".repeat(12000), location = "l".repeat(2000))
        val calendar = provider.calendars.single()
        val events = DeviceCalendars.snapshot(context.contentResolver, calendar, LocalDate.now().minusYears(1), LocalDate.now().plusYears(1)).events
        assertEquals(4, events.size)
        val zero = events.first { it.title == "Zero" }; assertEquals(LocalDateTime.parse(zero.start).plusMinutes(1), LocalDateTime.parse(zero.end))
        val long = events.first { it.title == "Long" }; assertEquals(LocalDateTime.parse(long.start).plusDays(366), LocalDateTime.parse(long.end))
        val blank = events.first { it.notes.isNotEmpty() && it.title == calendar.name && it.location.length == 1000 }; assertEquals(10000, blank.notes.length)
        DeviceCalendarLinksStore(context).connect(calendar)
        val sources = DeviceCalendarSources.read(context, LocalDate.now().minusYears(1), LocalDate.now().plusYears(1))
        assertEquals(SourceStatus.READY, sources.sources.single().status); assertEquals(4, sources.events.size)
        provider.calendars = (1L..120L).map { DeviceCalendar(it, "Calendar $it", "user@example.test", 0xFF9DCBEA, "calendar.test") }.toMutableList()
        assertEquals(120, DeviceCalendars.list(context.contentResolver).size)
    }
    @Test fun ownOrganizerEventsStayEditableAndAllDayWritesUseUtc() {
        Shadows.shadowOf(context).grantPermissions(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
        val provider = WritableCalendarProvider(); ShadowContentResolver.registerProviderInternal(CalendarContract.AUTHORITY, provider)
        val calendar = provider.calendars.single()
        provider.extras[70] = ContentValues().apply { put(CalendarContract.Events.HAS_ATTENDEE_DATA, 1) }; provider.attendees[70] = listOf("WORK@example.test")
        val edit = DeviceCalendarMutations.prepare(context, calendar, 70)
        assertEquals(70L, DeviceCalendarMutations.write(context, edit, edit.draft.copy(title = "Own meeting"))); assertEquals("Own meeting", provider.rows.single().title)
        provider.attendees[70] = listOf("work@example.test", "guest@example.test")
        assertThrows(IllegalArgumentException::class.java) { DeviceCalendarMutations.prepare(context, calendar, 70) }
        provider.attendees[70] = listOf("work@example.test"); provider.extras[70]!!.put(CalendarContract.Events.ORGANIZER, "boss@example.test")
        assertThrows(IllegalArgumentException::class.java) { DeviceCalendarMutations.prepare(context, calendar, 70, true) }
        val draft = DeviceCalendarMutations.prepare(context, calendar, null, date = LocalDate.of(2030, 1, 2))
        val id = DeviceCalendarMutations.write(context, draft, draft.draft.copy(title = "All day", allDay = true, start = "2030-01-02T00:00", end = "2030-01-03T00:00"))!!
        assertEquals("UTC", provider.rows.first { it.id == id }.zone)
    }
}

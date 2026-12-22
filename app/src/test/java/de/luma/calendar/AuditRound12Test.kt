package de.luma.calendar

import de.luma.calendar.integrations.TaskExchange
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.security.MessageDigest

class AuditRound12Test {
    private fun file(vararg todos: List<String>) = (listOf("BEGIN:VCALENDAR", "VERSION:2.0") + todos.flatMap { listOf("BEGIN:VTODO") + it + "END:VTODO" } + "END:VCALENDAR").joinToString("\r\n")

    @Test fun oneUnsupportedTaskIsSkippedInsteadOfRejectingTheFile() {
        val (tasks, skipped) = TaskExchange.scan(file(
            listOf("UID:a", "SUMMARY:Einkaufen", "DUE;VALUE=DATE:20261224"),
            listOf("UID:b", "SUMMARY:Läuft", "STATUS:IN-PROCESS"),
            listOf("UID:c", "SUMMARY:Zone", "DUE;TZID=Europe/Berlin:20261224T170000"),
            listOf("UID:d", "SUMMARY:Alarm", "BEGIN:VALARM", "ACTION:AUDIO", "TRIGGER:-PT5M", "END:VALARM"),
            listOf("UID:e", "SUMMARY:Serie", "DTSTART;VALUE=DATE:20261201", "DUE;VALUE=DATE:20261203", "RRULE:FREQ=WEEKLY")), 1)
        assertEquals(listOf("a"), tasks.map { it.uid })
        assertEquals(4, skipped)
    }

    @Test fun aFileWithOnlyUnsupportedTasksIsStillRejected() {
        assertTrue(runCatching { TaskExchange.scan(file(listOf("UID:b", "SUMMARY:Läuft", "STATUS:IN-PROCESS")), 1) }.isFailure)
    }

    @Test fun theUpdateFileMustMatchTheSignedHashAndBeANewerBuildOfThisApp() {
        val file = File.createTempFile("update", ".apk").apply { writeBytes(byteArrayOf(1, 2, 3)); deleteOnExit() }
        val hash = MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }
        val app = "dev.hiarni.gimbo.calendar"
        var parsed = false
        val archive = { parsed = true; app to 29L }
        assertNull(Updater.verify(file, hash, archive, app, 28))
        parsed = false
        assertEquals("Das Update ist nicht signiert", Updater.verify(file, null, archive, app, 28)); assertFalse(parsed)
        assertEquals("Das Update ist nicht signiert", Updater.verify(file, "0".repeat(64), archive, app, 28)); assertFalse(parsed)
        assertEquals("Die Datei ist kein gültiges Update", Updater.verify(file, hash, archive, app, 29))
        assertEquals("Die Datei ist kein gültiges Update", Updater.verify(file, hash, { "evil.app" to 99L }, app, 28))
        assertEquals("Die Datei ist kein gültiges Update", Updater.verify(file, hash, { null }, app, 28))
    }

    @Test fun anAllDayDurationKeepsMidnightWhereTheDayStartsAtOne() {
        val text = listOf("BEGIN:VCALENDAR", "VERSION:2.0", "BEGIN:VEVENT", "UID:x", "DTSTART;VALUE=DATE:20260424", "DURATION:P1D", "SUMMARY:Feiertag", "END:VEVENT", "END:VCALENDAR").joinToString("\r\n")
        val event = de.luma.calendar.data.IcsFiles.read(text, java.time.ZoneId.of("Africa/Cairo")).events.single()
        assertEquals("2026-04-24T00:00" to "2026-04-25T00:00", event.start to event.end)
    }

    @Test fun anOccurrenceWithoutCategoryStaysWithoutAfterExportAndImport() {
        val sport = de.luma.calendar.model.EventCategory(7, "Sport", 0xFF00AA00)
        val series = de.luma.calendar.model.Event(id = 1, title = "Training", start = "2026-12-01T18:00", end = "2026-12-01T19:00", zone = "Europe/Vienna", repeat = de.luma.calendar.model.Repeat.WEEKLY, categoryId = 7)
        val change = de.luma.calendar.model.EventException(1, "2026-12-08T18:00", series.copy(start = "2026-12-08T19:00", end = "2026-12-08T20:00", repeat = de.luma.calendar.model.Repeat.NONE, categoryId = null))
        val text = de.luma.calendar.data.IcsFiles.write(listOf(series), de.luma.calendar.model.UserCalendar.defaults(), listOf(change), listOf(sport))
        val read = de.luma.calendar.data.IcsFiles.read(text, java.time.ZoneId.of("Europe/Vienna"))
        assertNotNull(read.events.single().categoryId)
        assertNull(read.exceptions.single().replacement!!.categoryId)
    }

    @Test fun subscriptionNamesUnescapeLikeEveryOtherIcsText() {
        assertEquals("A\\nB", de.luma.calendar.data.SubscriptionLinks.calendarName("BEGIN:VCALENDAR\r\nX-WR-CALNAME:A\\\\nB\r\n"))
        assertEquals("Müll, Papier; Bio Tonne", de.luma.calendar.data.SubscriptionLinks.calendarName("X-WR-CALNAME:Müll\\, Papier\\; Bio\\nTonne\r\n"))
    }
}

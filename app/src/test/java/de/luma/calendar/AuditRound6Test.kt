package de.luma.calendar

import de.luma.calendar.data.IcsFiles
import de.luma.calendar.model.Event
import de.luma.calendar.model.UserCalendar
import org.junit.Assert.assertEquals
import org.junit.Test

class AuditRound6Test {
    @Test fun offsetZoneSurvivesExportAndImport() {
        val imported = IcsFiles.read("BEGIN:VCALENDAR\r\nVERSION:2.0\r\nBEGIN:VEVENT\r\nUID:est-1\r\nSUMMARY:Call\r\nDTSTART;TZID=EST:20270115T100000\r\nDTEND;TZID=EST:20270115T110000\r\nEND:VEVENT\r\nEND:VCALENDAR\r\n").events.single()
        assertEquals("-05:00", imported.zone)
        val again = IcsFiles.read(IcsFiles.write(listOf(imported), UserCalendar.defaults(), emptyList())).events.single()
        assertEquals(imported.start, again.start)
        assertEquals("-05:00", again.zone)
    }
}

class TaskImportToleranceTest {
    private val thunderbird = listOf("BEGIN:VCALENDAR", "VERSION:2.0", "PRODID:-//Mozilla.org/NONSGML Mozilla Calendar V1.1//EN", "X-WR-CALNAME:Home",
        "BEGIN:VTIMEZONE", "TZID:Europe/Vienna", "BEGIN:STANDARD", "TZOFFSETFROM:+0200", "TZOFFSETTO:+0100", "DTSTART:19701025T030000", "END:STANDARD", "END:VTIMEZONE",
        "BEGIN:VTODO", "UID:tb-1", "SUMMARY:Milk", "X-MOZ-GENERATION:1", "CATEGORIES:Shopping", "CATEGORIES;LANGUAGE=de:Einkauf", "CLASS:PUBLIC", "END:VTODO", "END:VCALENDAR").joinToString("\r\n")

    @Test fun harmlessExtrasNoLongerRejectTheFile() {
        assertEquals("Milk", de.luma.calendar.integrations.TaskExchange.read(thunderbird, 1).single().task.title)
    }

    @Test fun unsupportedContentIsStillRejected() {
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) { de.luma.calendar.integrations.TaskExchange.read(thunderbird.replace("X-MOZ-GENERATION:1", "X-GIMBO-IMPORTANT:7"), 1) }
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) { de.luma.calendar.integrations.TaskExchange.read(thunderbird.replace("END:VTIMEZONE\r\n", ""), 1) }
    }
}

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

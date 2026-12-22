package de.luma.calendar

import de.luma.calendar.integrations.TaskExchange
import org.junit.Assert.*
import org.junit.Test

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
}

package de.luma.calendar

import de.luma.calendar.integrations.TaskExchange
import org.junit.Assert.*
import org.junit.Test

class AuditRound13Test {
    private fun block(uid: String) = listOf("BEGIN:VCALENDAR", "VERSION:2.0", "BEGIN:VTODO", "UID:$uid", "SUMMARY:$uid", "END:VTODO", "END:VCALENDAR")

    @Test fun taskFilesWithSeveralCalendarBlocksAreRead() {
        assertEquals(listOf("a", "b"), TaskExchange.scan((block("a") + block("b")).joinToString("\r\n"), 1).first.map { it.uid })
    }

    @Test fun nestedOrLooseCalendarBlocksAreStillRejected() {
        val nested = block("a").dropLast(1) + block("b") + "END:VCALENDAR"
        assertTrue(runCatching { TaskExchange.scan(nested.joinToString("\r\n"), 1) }.isFailure)
        val loose = block("a") + "SUMMARY:x" + block("b")
        assertTrue(runCatching { TaskExchange.scan(loose.joinToString("\r\n"), 1) }.isFailure)
        val noVersion = block("a") + block("b").filter { it != "VERSION:2.0" }
        assertTrue(runCatching { TaskExchange.scan(noVersion.joinToString("\r\n"), 1) }.isFailure)
    }
}

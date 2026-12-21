package de.luma.calendar

import de.luma.calendar.data.SubscriptionLinks
import de.luma.calendar.data.IcsFiles
import org.junit.Assert.assertEquals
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
}

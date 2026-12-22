package de.luma.calendar

import de.luma.calendar.model.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class AuditRound10Test {
    private val zone = ZoneId.of("Europe/Berlin")
    private fun occurrence(start: String, end: String, category: Category = Category.PERSONAL) =
        EventEngine.occurrences(listOf(Event(id = 1, title = "x", start = start, end = end, zone = zone.id, category = category)), LocalDate.of(2025, 1, 1), LocalDate.of(2028, 1, 1), zone).single()

    @Test fun yearDataCountsEachEventOncePerMonthInOnePass() {
        val data = de.luma.calendar.ui.yearData(listOf(occurrence("2026-12-30T09:00", "2027-02-02T10:00"), occurrence("2027-03-01T09:00", "2027-03-01T10:00"),
            occurrence("2027-05-01T00:00", "2027-05-02T00:00", Category.HOLIDAY)), 2027, zone, true)
        assertEquals(listOf(1, 1, 1, 0, 0, 0, 0, 0, 0, 0, 0, 0), data.months.toList())
        assertEquals(3, data.occurrences)
        assertEquals(setOf(LocalDate.of(2027, 5, 1)), data.holidays)
        assertEquals(1, data.days[LocalDate.of(2027, 1, 15)])
    }
}

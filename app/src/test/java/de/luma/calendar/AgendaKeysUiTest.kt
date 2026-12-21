package de.luma.calendar

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "de-rDE")
class AgendaKeysUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun searchWithPastAndUpcomingHitsOnTheSameDayDoesNotCrash() {
        val zone = java.time.ZoneId.systemDefault()
        fun at(day: String, hour: Int, title: String) = de.luma.calendar.model.EventEngine.occurrences(listOf(de.luma.calendar.model.Event(id = hour.toLong() + day.takeLast(2).toLong() * 100, title = title,
            start = "${day}T%02d:00".format(hour), end = "${day}T%02d:30".format(hour), zone = zone.id)), java.time.LocalDate.parse(day), java.time.LocalDate.parse(day).plusDays(1), zone).single()
        val now = java.time.LocalDateTime.of(2026, 12, 21, 12, 0).atZone(zone).toInstant()
        val found = de.luma.calendar.ui.searchOrder(listOf(at("2026-12-21", 8, "Heute früh"), at("2026-12-21", 18, "Heute abend"), at("2026-12-28", 9, "Bald")), now)
        compose.setContent { de.luma.calendar.ui.AgendaList(found, java.time.LocalDate.of(2026, 12, 21), {}, {}) }
        compose.waitForIdle()
        assertEquals(1, compose.onAllNodesWithText("Heute früh").fetchSemanticsNodes().size)
    }
}

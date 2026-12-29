package de.luma.calendar

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import de.luma.calendar.data.SettingsStore
import de.luma.calendar.data.ShiftStore
import de.luma.calendar.model.*
import de.luma.calendar.ui.dayCounts
import de.luma.calendar.ui.yearLayout
import de.luma.calendar.ui.yearShifts
import kotlinx.coroutines.Job
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import java.time.LocalDate
import java.time.ZoneId

class YearLayoutTest {
    @Test fun phoneOverviewFillsTheScreenWithThreeColumnsAndBiggerDays() {
        val layout = yearLayout(360.dp, 610.dp, large = false)
        assertEquals(3, layout.columns)
        assertTrue(layout.fill)
        assertTrue(layout.cellWidth >= 14.5.dp)
        assertTrue(layout.cellHeight >= 16.dp)
    }

    @Test fun landscapeUsesSixColumnsAndLargeModeTwo() {
        assertEquals(6, yearLayout(800.dp, 300.dp, large = false).columns)
        val large = yearLayout(360.dp, 610.dp, large = true)
        assertEquals(2, large.columns)
        assertFalse(large.fill)
        assertTrue(large.cellWidth >= 22.dp)
        assertEquals(4, yearLayout(800.dp, 300.dp, large = true).columns)
    }

    @Test fun tooLittleHeightFallsBackToScrollingSquares() {
        val layout = yearLayout(320.dp, 280.dp, large = false)
        assertFalse(layout.fill)
        assertEquals(3, layout.columns)
        assertEquals(layout.cellWidth, layout.cellHeight)
    }

    @Test fun dayCountsCountEveryEventPerDayAcrossMultiDaySpans() {
        val zone = ZoneId.of("Europe/Berlin")
        fun occurrence(start: String, end: String) = EventEngine.occurrences(listOf(Event(id = 1, title = "x", start = start, end = end, zone = zone.id)), LocalDate.of(2026, 1, 1), LocalDate.of(2027, 1, 1), zone).single()
        val counts = dayCounts(listOf(occurrence("2026-03-02T09:00", "2026-03-02T10:00"), occurrence("2026-03-02T12:00", "2026-03-04T08:00")), 2026, zone)
        assertEquals(2, counts[LocalDate.of(2026, 3, 2)])
        assertEquals(1, counts[LocalDate.of(2026, 3, 3)])
        assertEquals(1, counts[LocalDate.of(2026, 3, 4)])
        assertNull(counts[LocalDate.of(2026, 3, 5)])
    }

    @Test fun yearShiftsMarkWorkDaysOfOwnPlansOnly() {
        val early = ShiftType("F", "Früh", "F", 0xFFF2B33D, "06:00", "14:00")
        val free = ShiftType("X", "Frei", "–", 0xFF4CAF50, off = true)
        val start = LocalDate.of(2026, 1, 1)
        val shifts = yearShifts(listOf(ShiftPlan(1, "Ich", listOf(early, free), listOf("F", "X"), start.toString()), ShiftPlan(2, "Anna", listOf(early, free), listOf("X", "F"), start.toString(), partner = true)), 2026)
        assertEquals(0xFFF2B33D, shifts[start])
        assertNull(shifts[start.plusDays(1)])
        assertEquals(0xFFF2B33D, shifts[start.plusDays(2)])
        assertEquals(183, shifts.size)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = CalendarApplication::class, qualifiers = "de-rDE-w411dp-h891dp")
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class YearViewUiTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<CalendarApplication>()
    private fun await(block: () -> Boolean) { compose.waitUntil(10000) { compose.waitForIdle(); block() } }
    private fun top(tag: String) = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.top
    @After fun cleanup() { app.scope.coroutineContext[Job]?.cancel() }

    private fun openYear() {
        compose.onNodeWithTag("nav-calendar").performClick()
        compose.onNodeWithTag("view-YEAR").performClick()
        await { compose.onAllNodesWithTag("year-grid").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun overviewShowsShiftsHidesTheButtonAndOpensTheTappedDay() {
        val today = LocalDate.now()
        val early = ShiftType("F", "Früh", "F", 0xFFF2B33D, "06:00", "14:00")
        val free = ShiftType("X", "Frei", "–", 0xFF4CAF50, off = true)
        ShiftStore(app).write(listOf(ShiftPlan(1, "Ich", listOf(early, free), listOf("F", "X"), today.toString())))
        ActivityScenario.launch(MainActivity::class.java).use {
            openYear()
            await { compose.onAllNodes(hasTestTag("year-day-$today") and hasContentDescription("Schicht", substring = true)).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("nav-create").assertDoesNotExist()
            assertEquals(top("year-month-1"), top("year-month-3"), 0.5f)
            assertTrue(top("year-month-4") > top("year-month-1"))
            val spoken = compose.onNodeWithTag("year-day-$today").fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.ContentDescription].joinToString()
            assertTrue(spoken, spoken.contains("Heute") && spoken.contains("Schicht"))
            compose.onNodeWithTag("year-day-$today").performClick()
            await { compose.onAllNodes(hasTestTag("view-DAY") and isSelected()).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("nav-create").assertExists()
        }
    }

    @Test fun largeMonthsShowTwoPerRowAndKeepTheButton() {
        SettingsStore(app).run { write(read().copy(yearLarge = true)) }
        ActivityScenario.launch(MainActivity::class.java).use {
            openYear()
            assertEquals(top("year-month-1"), top("year-month-2"), 0.5f)
            assertTrue(top("year-month-3") > top("year-month-1"))
            compose.onNodeWithTag("nav-create").assertExists()
        }
    }
}

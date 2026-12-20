package de.luma.calendar

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import de.luma.calendar.data.*
import de.luma.calendar.model.*
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*
import java.time.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = CalendarApplication::class, qualifiers = "de-rDE")
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ShiftPartnerMonthUiTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<CalendarApplication>()
    private fun await(block: () -> Boolean) { compose.waitUntil(10000) { compose.waitForIdle(); block() } }
    private fun description(day: LocalDate) = compose.onNodeWithTag("calendar-day-$day").fetchSemanticsNode().config[SemanticsProperties.ContentDescription].joinToString()
    @After fun cleanup() { app.scope.coroutineContext[Job]?.cancel() }

    @Test fun partnerPlanAppearsAsStripInTheMonthWithoutBecomingAnOwnShift() {
        val today = LocalDate.now()
        val early = ShiftType("F", "Früh", "F", 0xFFF2B33D, "06:00", "14:00")
        val late = ShiftType("S", "Spät", "S", 0xFFE8743B, "14:00", "22:00")
        val free = ShiftType("X", "Frei", "–", 0xFF4CAF50, off = true)
        ShiftStore(app).write(listOf(ShiftPlan(1, "Ich", listOf(early, free), listOf("F", "X"), today.toString()), ShiftPlan(2, "Anna", listOf(late, free), listOf("S", "X"), today.toString(), partner = true)))
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.onNodeWithTag("nav-calendar").performClick()
            compose.onNodeWithTag("view-MONTH").performClick()
            await { runCatching { description(today).contains("Anna: Spät") }.getOrDefault(false) }
            assertTrue(description(today).contains("Früh"))
            assertFalse(description(today).contains("Gemeinsam frei"))
            assertFalse(description(today).contains("Spät · Anna"))
            if (today.plusDays(1).month == today.month) assertTrue(description(today.plusDays(1)).contains("Gemeinsam frei"))
        }
    }
}

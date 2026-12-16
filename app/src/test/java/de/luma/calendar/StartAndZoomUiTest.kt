package de.luma.calendar

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import de.luma.calendar.data.*
import de.luma.calendar.model.*
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*
import java.time.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = CalendarApplication::class, qualifiers = "de-rDE")
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StartTodayUiTest {
    private val compose = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(object : ExternalResource() {
        override fun before() { ApplicationProvider.getApplicationContext<CalendarApplication>().let { SettingsStore(it).run { write(read().copy(startToday = true)) } } }
    }).around(compose)
    @After fun cleanup() { (compose.activity.application as CalendarApplication).scope.coroutineContext[Job]?.cancel() }
    private fun await(block: () -> Boolean) { compose.waitUntil(10000) { compose.waitForIdle(); block() } }
    @Test fun startTodayOpensTheOverviewAndBackReturnsToTheCalendar() {
        val model = androidx.lifecycle.ViewModelProvider(compose.activity)[CalendarViewModel::class.java]
        await { !model.state.value.loading && model.state.value.holidaysLoaded }
        await { compose.onAllNodesWithTag("planning-overview").fetchSemanticsNodes().isNotEmpty() }
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        await { compose.onAllNodesWithTag("calendar-day-${LocalDate.now()}").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("planning-overview").assertDoesNotExist()
        assertFalse(compose.activity.isFinishing)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = CalendarApplication::class, qualifiers = "de-rDE")
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WeekZoomUiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    @After fun cleanup() { (compose.activity.application as CalendarApplication).scope.coroutineContext[Job]?.cancel() }
    private val model get() = androidx.lifecycle.ViewModelProvider(compose.activity)[CalendarViewModel::class.java]
    private fun await(block: () -> Boolean) { compose.waitUntil(10000) { compose.waitForIdle(); block() } }
    @Test fun pinchingTheWeekMakesHoursTaller() {
        await { !model.state.value.loading && model.state.value.holidaysLoaded }
        compose.onNodeWithText("Woche").performClick()
        await { compose.onAllNodesWithTag("week-timeline").fetchSemanticsNodes().isNotEmpty() }
        fun top(label: String) = compose.onAllNodesWithText(label).onFirst().fetchSemanticsNode().positionInRoot.y
        fun hour() = top("10:00") - top("09:00")
        val before = hour()
        compose.onNodeWithTag("week-timeline").performTouchInput { pinch(center - Offset(0f, 40f), center - Offset(0f, 160f), center + Offset(0f, 40f), center + Offset(0f, 160f)) }
        await { hour() > before * 1.5f }
        compose.onNodeWithTag("week-timeline").performTouchInput { pinch(center - Offset(120f, 0f), center - Offset(5f, 0f), center + Offset(120f, 0f), center + Offset(5f, 0f)) }
        await { hour() < before }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = CalendarApplication::class, qualifiers = "de-rDE")
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class YearAndSearchUiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    @After fun cleanup() { (compose.activity.application as CalendarApplication).scope.coroutineContext[Job]?.cancel() }
    private val model get() = androidx.lifecycle.ViewModelProvider(compose.activity)[CalendarViewModel::class.java]
    private fun await(block: () -> Boolean) { compose.waitUntil(10000) { compose.waitForIdle(); block() } }
    @Test fun yearOpensTheTappedMonthAndSearchFiltersByTime() {
        await { !model.state.value.loading && model.state.value.holidaysLoaded }
        compose.onNodeWithTag("view-YEAR").performClick()
        await { compose.onAllNodesWithTag("year-grid").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText(LocalDate.now().year.toString()).assertExists()
        compose.onNodeWithTag("year-grid").performScrollToNode(hasTestTag("year-month-3"))
        compose.onNodeWithTag("year-month-3").performClick()
        await { compose.onAllNodesWithTag("calendar-day-${LocalDate.now().withMonth(3).withDayOfMonth(1)}").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("nav-search").performClick()
        compose.onNodeWithTag("search-scope-1").performClick().assertIsSelected()
        compose.onNodeWithTag("search-scope-0").assertIsNotSelected()
    }
}

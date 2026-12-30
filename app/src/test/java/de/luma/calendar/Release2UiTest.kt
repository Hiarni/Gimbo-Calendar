package de.luma.calendar

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import de.luma.calendar.data.*
import de.luma.calendar.i18n.Formats
import de.luma.calendar.model.*
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*
import java.time.*
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = CalendarApplication::class, qualifiers = "de-rDE")
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Release2UiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val model get() = androidx.lifecycle.ViewModelProvider(compose.activity)[CalendarViewModel::class.java]
    private fun await(block: () -> Boolean) { compose.waitUntil(10000) { compose.waitForIdle(); block() } }
    @Before fun clear() {
        await { !model.state.value.loading && model.state.value.holidaysLoaded }
        while (model.state.value.shifts.isNotEmpty()) { val id = model.state.value.shifts.first().id; model.removeShiftPlan(id); await { !model.state.value.busy && model.state.value.shifts.none { it.id == id } } }
        val db = CalendarDatabase.get(compose.activity)
        runBlocking { db.tasks().all().forEach { db.tasks().delete(it.id) }; db.events().all().forEach { db.events().delete(it.id) } }
        await { model.state.value.shifts.isEmpty() && model.state.value.events.isEmpty() && model.state.value.tasks.isEmpty() && !model.state.value.busy }
    }
    @After fun cleanup() { (compose.activity.application as CalendarApplication).scope.coroutineContext[Job]?.cancel() }
    private fun title(month: YearMonth) = month.atDay(1).format(Formats.monthTitle(Locale.GERMANY))

    @Config(qualifiers = "de-rDE-w411dp-h891dp")
    @Test fun swipingWalksThroughEveryMonthWithoutSkippingTheCurrentOne() {
        compose.onNodeWithTag("nav-calendar").performClick()
        val now = YearMonth.now()
        compose.onNodeWithText(title(now)).assertExists()
        repeat(3) { compose.onNodeWithTag("month-swipe").performTouchInput { swipeLeft() }; compose.waitForIdle() }
        compose.onNodeWithText(title(now.plusMonths(3))).assertExists()
        repeat(3) { compose.onNodeWithTag("month-swipe").performTouchInput { swipeRight() }; compose.waitForIdle() }
        compose.onNodeWithText(title(now)).assertExists()
        compose.onNodeWithTag("month-swipe").performTouchInput { swipeRight() }; compose.waitForIdle()
        compose.onNodeWithText(title(now.minusMonths(1))).assertExists()
    }

    @Test fun shiftPlanFromSettingsAppearsInCalendarAndSingleDayCanBeChanged() {
        val today = LocalDate.now()
        compose.onNodeWithTag("nav-calendar").performClick()
        compose.onNodeWithTag("nav-settings").performClick()
        compose.onNodeWithTag("settings-list").performScrollToNode(hasTestTag("settings-group-shifts")); compose.onNodeWithTag("settings-group-shifts").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick) { it() }
        compose.waitForIdle(); compose.onNodeWithText("Schichtpläne verwalten").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick) { it() }
        compose.onNodeWithTag("shift-create").performClick()
        compose.onNodeWithTag("shift-preset-0").performSemanticsAction(SemanticsActions.OnClick) { it() }
        compose.waitForIdle()
        compose.onNodeWithTag("shift-editor").performScrollToNode(hasTestTag("shift-row-rhythm")); compose.onNodeWithTag("shift-row-rhythm").performSemanticsAction(SemanticsActions.OnClick) { it() }; compose.waitForIdle()
        compose.onNodeWithTag("shift-today").assertTextContains("Tag 1", substring = true)
        compose.onNodeWithTag("shift-page-done").performClick()
        compose.onNodeWithTag("shift-save").performClick()
        await { model.state.value.shifts.size == 1 && !model.state.value.busy }
        val plan = model.state.value.shifts.single()
        assertEquals("F", plan.day(today).type?.id)
        assertEquals("S", plan.day(today.plusDays(3)).type?.id)
        compose.onNodeWithTag("shift-plan-${plan.id}").assertExists()
        compose.onNodeWithContentDescription("Zurück").performClick()
        compose.onNodeWithContentDescription("Zurück").performClick()
        compose.onNodeWithTag("nav-calendar").performClick()
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(2)
        compose.onAllNodes(hasText("Früh") and hasClickAction()).onLast().performSemanticsAction(SemanticsActions.OnClick) { it() }
        await { !model.state.value.busy }
        compose.onNodeWithTag("shift-day-X").performSemanticsAction(SemanticsActions.OnClick) { it() }
        await { model.state.value.shifts.single().overrides[today.toString()] == "X" && !model.state.value.busy }
        assertEquals("X", model.state.value.shifts.single().day(today).type?.id)
        assertTrue(model.state.value.shifts.single().day(today).changed)
    }

    @Test fun dayPlannerShowsShiftAndCompletesDueTask() {
        val today = LocalDate.now()
        model.saveShiftPlan(ShiftPresets.plan(1, ShiftPresets.models[0], today, { it }, "Werk"))
        await { model.state.value.shifts.size == 1 && !model.state.value.busy }
        model.saveTask(CalendarTask(title = "Heute erledigen", due = today.toString(), calendarId = 1))
        await { model.state.value.shifts.size == 1 && model.state.value.tasks.size == 1 && !model.state.value.busy }
        compose.onNodeWithTag("nav-overview").performClick()
        compose.onNodeWithTag("planning-overview").performScrollToNode(hasTestTag("day-planner"))
        compose.onNodeWithText("Früh · 06:00–14:00").assertExists()
        val task = model.state.value.tasks.single()
        compose.onNodeWithTag("day-task-${task.id}").performClick()
        await { model.state.value.tasks.singleOrNull()?.completed == true && !model.state.value.busy }
    }

    @Test fun settingsOverviewOpensSectionsAndReturns() {
        compose.onNodeWithTag("nav-calendar").performClick()
        compose.onNodeWithTag("nav-settings").performClick()
        listOf("look", "size", "calendar", "holidays", "shifts", "organize", "notes", "tasks", "gestures", "reminders", "widgets", "connect", "backup", "transfer", "trash", "about").forEach { compose.onNodeWithTag("settings-list").performScrollToNode(hasTestTag("settings-group-$it")) }
        compose.onNodeWithTag("settings-group-about").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick) { it() }
        compose.onNodeWithTag("settings-list").performScrollToNode(hasText("PROGRAMM-UPDATE"))
        compose.onNodeWithText("PROGRAMM-UPDATE").assertExists()
        compose.onNodeWithTag("settings-list").performScrollToNode(hasTestTag("settings-group-calendar"))
        compose.onNodeWithTag("settings-group-calendar").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick) { it() }
        compose.onNodeWithText("PROGRAMM-UPDATE").assertDoesNotExist()
        compose.onNodeWithTag("settings-list").performScrollToNode(hasText("Terminliste unter dem Monat"))
        compose.onNodeWithText("Terminliste unter dem Monat").performClick()
        await { !model.state.value.settings.monthList }
        compose.onNodeWithText("Terminliste unter dem Monat").performClick()
        await { model.state.value.settings.monthList }
        compose.onNodeWithTag("settings-back").performClick()
        compose.onNodeWithTag("settings-list").assertDoesNotExist()
    }
}

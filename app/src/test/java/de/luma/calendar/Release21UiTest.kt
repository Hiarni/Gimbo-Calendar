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
class Release21UiTest {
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

    @Test fun shiftsCanShowAsCodeAreHiddenInAgendaAndSitOnTopOfTheWeek() {
        val today = LocalDate.now()
        model.saveShiftPlan(ShiftPresets.plan(1, ShiftPresets.models[0], today, { it }, "Werk"))
        await { model.state.value.shifts.size == 1 && !model.state.value.busy }
        model.settings(model.state.value.settings.copy(shiftStyle = ShiftStyle.CODE))
        compose.onNodeWithTag("nav-calendar").performClick()
        compose.onNodeWithTag("view-MONTH").performClick()
        await { compose.onAllNodesWithTag("shift-code-$today", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("nav-agenda").performSemanticsAction(SemanticsActions.OnClick) { it() }
        compose.waitForIdle()
        assertTrue(compose.onAllNodesWithText("Früh", substring = true).fetchSemanticsNodes().isEmpty())
        model.settings(model.state.value.settings.copy(shiftsInLists = true))
        await { compose.onAllNodesWithText("Früh", substring = true).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("view-WEEK").performSemanticsAction(SemanticsActions.OnClick) { it() }
        await { compose.onAllNodesWithTag("week-shift-$today", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        model.settings(model.state.value.settings.copy(shiftStyle = ShiftStyle.CHIP, shiftsInLists = false))
    }

    @Test fun dueTaskCanBeScheduledAsAnEventToday() {
        val today = LocalDate.now()
        model.saveTask(CalendarTask(title = "Steuer machen", due = today.toString(), calendarId = 1))
        await { model.state.value.tasks.size == 1 && !model.state.value.busy }
        compose.onNodeWithTag("nav-overview").performClick()
        val task = model.state.value.tasks.single()
        compose.onNodeWithTag("planning-overview").performScrollToNode(hasTestTag("day-plan-${task.id}"))
        compose.onNodeWithTag("day-plan-${task.id}").performClick()
        compose.onNodeWithTag("day-plan-confirm").performClick()
        await { !model.state.value.busy && model.state.value.events.any { it.title == "Steuer machen" } }
        val event = model.state.value.events.single { it.title == "Steuer machen" }
        assertEquals(today, LocalDateTime.parse(event.start).toLocalDate())
        assertEquals(60L, Duration.between(LocalDateTime.parse(event.start), LocalDateTime.parse(event.end)).toMinutes())
    }
}

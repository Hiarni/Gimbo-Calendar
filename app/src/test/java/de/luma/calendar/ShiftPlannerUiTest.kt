package de.luma.calendar

import android.app.Application
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import de.luma.calendar.model.*
import de.luma.calendar.ui.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "de-rDE")
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ShiftPlannerUiTest {
    @get:Rule val compose = createComposeRule()
    private val today = LocalDate.now()
    private fun draft() = ShiftDraft(ShiftPresets.plan(1, ShiftPresets.models[0], today, { it }))
    private fun click(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).performSemanticsAction(SemanticsActions.OnClick) { it() }

    @Test fun startDayIsPickedFromTheRotationAndVacationIsSetFromThePreview() {
        var saved: ShiftPlan? = null
        val draft = draft()
        compose.setContent { ShiftPlanEditor(draft, CalendarState(), emptyMap(), { saved = it }) {} }
        click("shift-row-rhythm")
        compose.onNodeWithTag("shift-today").assertTextContains("Tag 1", substring = true)
        compose.onNodeWithTag("shift-start-4").onChildren().onFirst().performSemanticsAction(SemanticsActions.OnClick) { it() }
        compose.onNodeWithTag("shift-today").assertTextContains("Tag 5", substring = true)
        click("shift-page-done")
        compose.onNodeWithTag("shift-editor").performScrollToNode(hasTestTag("shift-preview-$today"))
        click("shift-preview-$today")
        click("shift-day-U")
        compose.onNodeWithTag("shift-save").performSemanticsAction(SemanticsActions.OnClick) { it() }
        compose.waitForIdle()
        val plan = saved!!
        assertEquals(4, plan.positionAt(today))
        assertEquals("U", plan.day(today).type?.id)
        assertTrue(plan.type("U")!!.credit)
        assertEquals("S", plan.planned(today)?.id)
    }

    @Test fun shiftsAreFoundOnTheirOwnPage() {
        val draft = draft()
        compose.setContent { ShiftPlanEditor(draft, CalendarState(), emptyMap(), {}) {} }
        compose.onNodeWithTag("shift-type-F").assertDoesNotExist()
        compose.onNodeWithTag("shift-editor").performScrollToNode(hasTestTag("shift-row-types"))
        click("shift-row-types")
        compose.onNodeWithTag("shift-type-F").assertExists()
    }

    @Config(qualifiers = "de-rDE-w891dp-h411dp")
    @Test fun landscapeShowsThePreviewBesideTheSettings() {
        val draft = draft()
        compose.setContent { ShiftPlanEditor(draft, CalendarState(), emptyMap(), {}) {} }
        compose.onNodeWithTag("shift-preview-month").assertIsDisplayed()
        compose.onNodeWithTag("shift-row-rhythm").assertIsDisplayed()
    }
}

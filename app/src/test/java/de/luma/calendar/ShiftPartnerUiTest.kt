package de.luma.calendar

import android.app.Application
import androidx.compose.runtime.mutableStateOf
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
import java.time.YearMonth

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "de-rDE")
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ShiftPartnerUiTest {
    @get:Rule val compose = createComposeRule()
    private val today = LocalDate.now()
    private val early = ShiftType("F", "Früh", "F", 0xFFF2B33D, "06:00", "14:00")
    private val late = ShiftType("S", "Spät", "S", 0xFFE8743B, "14:00", "22:00")
    private val free = ShiftType("X", "Frei", "–", 0xFF4CAF50, off = true)
    private val mine = ShiftPlan(1, "Ich", listOf(early, free), listOf("F", "X"), today.toString()).checked()
    private val partner = ShiftPlan(2, "Anna", listOf(late, free), listOf("S", "X"), today.toString(), partner = true).checked()
    private fun click(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).performSemanticsAction(SemanticsActions.OnClick) { it() }

    @Test fun weekAndDayShowAPartnerStripThatCanBeHidden() {
        val plans = mutableStateOf(listOf(mine, partner))
        compose.setContent { WeekTimeline(today, emptyList(), today, {}, { _, _ -> }, {}, count = 3, plans = plans.value) { _, _ -> } }
        compose.onNodeWithTag("week-partner-$today", useUnmergedTree = true).assertExists().assertContentDescriptionEquals("Anna: Spät")
        compose.onNodeWithTag("week-partner-${today.plusDays(1)}", useUnmergedTree = true).assertContentDescriptionEquals("Gemeinsam frei")
        plans.value = listOf(mine, partner.copy(enabled = false))
        compose.waitForIdle()
        compose.onNodeWithTag("week-partner-$today", useUnmergedTree = true).assertDoesNotExist()
        plans.value = emptyList()
        compose.waitForIdle()
        compose.onNodeWithTag("week-timeline").assertExists()
    }

    @Test fun dayViewNamesThePartnerShift() {
        compose.setContent { DayTimeline(today, emptyList(), today, {}, {}, plans = listOf(mine, partner)) }
        compose.onNodeWithTag("day-partner-$today", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("Anna: Spät", substring = true).assertExists()
    }

    @Test fun editorMarksASecondPlanAsPartner() {
        var saved: ShiftPlan? = null
        val draft = ShiftDraft(mine.copy(id = 3, name = "Zweiter Plan"))
        compose.setContent { ShiftPlanEditor(draft, CalendarState(shifts = listOf(mine)), emptyMap(), { saved = it }) {} }
        click("shift-partner")
        compose.onNodeWithTag("shift-save").performSemanticsAction(SemanticsActions.OnClick) { it() }
        compose.waitForIdle()
        assertTrue(saved!!.partner)
    }

    @Test fun editorHidesPartnerSwitchForTheOnlyPlan() {
        compose.setContent { ShiftPlanEditor(ShiftDraft(mine), CalendarState(shifts = listOf(mine)), emptyMap(), {}) {} }
        compose.onNodeWithTag("shift-partner").assertDoesNotExist()
    }

    @Test fun exportDialogSwitchesBetweenMonthAndFreeRange() {
        compose.setContent { ShiftExportDialog(mine, emptyMap(), YearMonth.of(2026, 3)) {} }
        compose.onNodeWithTag("shift-export-title").assertTextContains("März 2026")
        click("shift-export-range")
        compose.onNodeWithTag("shift-export-from").assertTextContains("Von", substring = true)
        compose.onNodeWithTag("shift-export-until").assertTextContains("Bis", substring = true)
        click("shift-export-pdf")
        compose.onNodeWithTag("shift-export-save").assertIsEnabled()
        compose.onNodeWithTag("shift-export-share").assertIsEnabled()
    }
}

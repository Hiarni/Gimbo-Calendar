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
        compose.onNodeWithTag("shift-editor").performScrollToNode(hasTestTag("shift-row-name")); click("shift-row-name"); compose.waitForIdle()
        click("shift-partner"); click("shift-page-done"); compose.waitForIdle()
        compose.onNodeWithTag("shift-save").performSemanticsAction(SemanticsActions.OnClick) { it() }
        compose.waitForIdle()
        assertTrue(saved!!.partner)
    }

    @Test fun editorHidesPartnerSwitchForTheOnlyPlan() {
        compose.setContent { ShiftPlanEditor(ShiftDraft(mine), CalendarState(shifts = listOf(mine)), emptyMap(), {}) {} }
        compose.onNodeWithTag("shift-editor").performScrollToNode(hasTestTag("shift-row-name")); click("shift-row-name"); compose.waitForIdle(); compose.onNodeWithTag("shift-name").assertExists()
        compose.onNodeWithTag("shift-partner").assertDoesNotExist()
    }

    @Test fun theExportMentionsMissingHolidaysOnlyWhenPayIsIncluded() {
        val paid = mine.copy(pay = ShiftPay(wage = 2000, holiday = 10000))
        compose.setContent { ShiftExportDialog(paid, emptyMap(), YearMonth.from(java.time.LocalDate.parse(paid.from))) {} }
        compose.onNodeWithTag("shift-holiday-gap").assertExists(); compose.onNodeWithTag("shift-export-pay").performScrollTo().performClick(); compose.onNodeWithTag("shift-holiday-gap").assertDoesNotExist()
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

    @Test fun savingHoursWaitsForTheHolidaysAndSurvivesClosing() {
        val uri = android.net.Uri.parse("content://de.luma.test/plan.csv"); val out = java.io.ByteArrayOutputStream()
        org.robolectric.Shadows.shadowOf(androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>().contentResolver).registerOutputStream(uri, out)
        val registry = object : androidx.activity.result.ActivityResultRegistry() {
            override fun <I, O> onLaunch(requestCode: Int, contract: androidx.activity.result.contract.ActivityResultContract<I, O>, input: I, options: androidx.core.app.ActivityOptionsCompat?) { dispatchResult(requestCode, uri) }
        }
        val owner = object : androidx.activity.result.ActivityResultRegistryOwner { override val activityResultRegistry = registry }
        val holidays = kotlinx.coroutines.CompletableDeferred<Map<LocalDate, String>>(); val open = androidx.compose.runtime.mutableStateOf(true)
        compose.setContent { androidx.compose.runtime.CompositionLocalProvider(androidx.activity.compose.LocalActivityResultRegistryOwner provides owner) {
            if (open.value) ShiftExportDialog(mine, emptyMap(), YearMonth.of(2026, 3), { holidays.await() }) {}
        } }
        click("shift-export-save"); compose.waitForIdle(); assertEquals(0, out.size())
        open.value = false; compose.waitForIdle()
        holidays.complete(mapOf(LocalDate.of(2026, 3, 2) to "Testfeiertag"))
        compose.waitUntil(10000) { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); compose.waitForIdle(); "Testfeiertag" in out.toString("UTF-8") }
    }
}

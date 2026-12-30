package de.luma.calendar

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import de.luma.calendar.data.*
import de.luma.calendar.model.*
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*
import java.time.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = CalendarApplication::class, qualifiers = "de-rDE-w411dp-h891dp")
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ShiftEditorUiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val model get() = ViewModelProvider(compose.activity)[CalendarViewModel::class.java]
    private val state get() = model.state.value
    private val db get() = CalendarDatabase.get(compose.activity)
    private val today = LocalDate.now()
    private fun await(block: () -> Boolean) { compose.waitUntil(10000) { Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); compose.waitForIdle(); block() } }
    private fun settled(block: () -> Boolean) = await { !state.busy && block() }
    private fun shown(tag: String) = compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun click(tag: String) { await { shown(tag) }; compose.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick) { it() }; compose.waitForIdle() }
    private fun back() { compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }; compose.waitForIdle() }
    private fun undo() { await { compose.onAllNodesWithText("Rückgängig").fetchSemanticsNodes().isNotEmpty() }; compose.onNodeWithText("Rückgängig").performClick(); compose.waitForIdle(); settled { model.undo.value == null } }
    @Before fun ready() { await { !state.loading && state.holidaysLoaded && !state.sourcesLoading } }
    @After fun cleanup() {
        await { !state.busy }
        (compose.activity.application as CalendarApplication).scope.cancel()
        runBlocking { db.notes().all().forEach { db.notes().delete(it.id) }; db.tasks().all().forEach { db.tasks().delete(it.id) }; db.events().all().forEach { db.events().delete(it.id) }; db.categories().all().forEach { db.categories().delete(it.id) }; db.trash().clear() }
        ShiftStore(compose.activity).write(emptyList()); ShiftStore.templates(compose.activity).write(emptyList()); SettingsStore(compose.activity).write(AppSettings())
    }
    private fun event(event: Event): Event { val id = runBlocking { db.events().insert(event) }; settled { state.events.any { it.id == id } }; return state.events.single { it.id == id } }
    private val early = ShiftType("F", "Früh", "F", 0xFFF2B33D, "06:00", "14:00", pause = 30)
    private val free = ShiftType("X", "Frei", "–", 0xFF4CAF50, off = true)
    private fun plan(id: Long, name: String) = ShiftPlan(id, name, listOf(early, free), listOf("F"), today.minusDays(40).toString(), target = 9600, pay = ShiftPay(wage = 2000))
    private fun plans(vararg plans: ShiftPlan) { plans.forEach { model.saveShiftPlan(it, new = true); settled { state.shifts.any { stored -> stored.name == it.name } } } }
    private fun more(tag: String, entry: String) { click(tag); click(entry) }

    private fun open(plan: ShiftPlan) { plans(plan); model.settings(state.settings.copy(shiftNav = true)); click("nav-shifts") }
    private fun reach(tag: String, list: String = "shift-editor") { compose.onNodeWithTag(list).performScrollToNode(hasTestTag(tag)) }
    private fun type(tag: String, text: String) { await { shown(tag) }; compose.onNodeWithTag(tag).performTextReplacement(text); compose.waitForIdle() }
    private fun pay() { click("shift-edit-1"); reach("shift-fold-pay"); click("shift-fold-pay"); reach("shift-pay-guide") }

    @Test fun rotatingKeepsTheOpenEntryAndTheChosenKindOfPay() {
        open(plan(1, "Werk")); pay(); click("shift-pay-mode-MONTH"); type("shift-pay-salary", "3000"); reach("shift-raise-add"); click("shift-raise-add"); type("shift-raise-amount", "3200")
        fun turn(to: String) { org.robolectric.RuntimeEnvironment.setQualifiers(to); compose.activityRule.scenario.recreate(); compose.waitForIdle() }
        try {
            turn("+w891dp-h411dp-land"); await { shown("shift-raise-amount") }; compose.onNodeWithTag("shift-raise-amount").assertTextContains("3200")
            turn("+w411dp-h891dp-port"); await { shown("shift-raise-amount") }; compose.onNodeWithTag("shift-raise-amount").assertTextContains("3200")
            click("shift-raise-save"); reach("shift-pay-salary"); compose.onNodeWithTag("shift-pay-salary").assertTextContains("3000")
        } finally { org.robolectric.RuntimeEnvironment.setQualifiers("+w411dp-h891dp-port") }
    }

    @Test fun anUnsavedNoteIsNotLostByTappingAShift() {
        open(plan(1, "Werk")); click("shift-today-1"); type("shift-actual-note", "Inventur")
        click("shift-day-X"); compose.onNodeWithText("Änderungen verwerfen?").assertExists(); compose.onNodeWithText("Weiter bearbeiten").performClick(); compose.waitForIdle()
        compose.onNodeWithTag("shift-actual-note").assertTextContains("Inventur"); assertTrue(state.shifts.single().overrides.isEmpty())
        compose.onNodeWithText("Schließen").performClick(); compose.onNodeWithText("Änderungen verwerfen?").assertExists(); compose.onNodeWithText("Weiter bearbeiten").performClick(); compose.waitForIdle()
        click("shift-day-X"); compose.onNodeWithText("Verwerfen").performClick(); settled { state.shifts.single().overrides == mapOf(today.toString() to "X") }
        assertTrue(state.shifts.single().records.isEmpty())
    }
    @Test fun aNoteStaysReachableWithoutAShiftAndBeforeARange() {
        open(plan(1, "Werk")); click("shift-today-1"); type("shift-actual-note", "Inventur"); click("shift-record-save"); settled { state.shifts.single().records.isNotEmpty() }
        click("shift-today-1"); click("shift-day-none"); settled { state.shifts.single().overrides.isNotEmpty() }
        click("shift-today-1"); compose.onNodeWithTag("shift-actual-note").assertTextContains("Inventur"); assertFalse(shown("shift-actual"))
        type("shift-actual-note", "Neu"); click("shift-day-range"); await { compose.onAllNodesWithText("Übernehmen").fetchSemanticsNodes().isNotEmpty() }; compose.onNodeWithText("Übernehmen").performClick(); compose.waitForIdle()
        compose.onNodeWithText("Schließen").performClick(); compose.onNodeWithText("Änderungen verwerfen?").assertExists()
    }
    @Test fun aNightStartedAfterMidnightStaysOnItsDayInTheMonth() {
        val night = ShiftType("N", "Nacht", "N", 0xFF6A6FD8, "22:00", "06:00")
        model.settings(state.settings.copy(shiftStyle = ShiftStyle.CODE)); plans(ShiftPlan(1, "Werk", listOf(night, free), listOf("N"), today.toString(), end = today.toString()).checked().withRecord(today, ShiftRecord("00:30", "06:00")))
        fun code(date: LocalDate) = compose.onAllNodesWithTag("shift-code-$date", useUnmergedTree = true).fetchSemanticsNodes().size
        await { code(today) == 1 }; assertEquals(0, code(today.plusDays(1)))
    }
    @Test fun theGuideKnowsTheRateOfAnEmptiedSalary() {
        open(plan(1, "Werk").copy(pay = ShiftPay(wage = 1875, salary = 300_000))); pay(); reach("shift-pay-salary"); type("shift-pay-salary", ""); reach("shift-pay-guide"); click("shift-pay-guide"); click("shift-pay-mode-MONTH")
        type("shift-pay-salary", "3100"); compose.onNodeWithTag("shift-pay-rate").assertTextContains("18,75")
    }
    @Test fun theEditorKnowsTheRateEmptiedInTheGuide() {
        open(plan(1, "Werk").copy(pay = ShiftPay(wage = 1875, salary = 300_000))); pay(); click("shift-pay-guide"); type("shift-pay-salary", "")
        repeat(20) { if (shown("shift-guide-next")) click("shift-guide-next") }; click("shift-guide-done"); await { shown("shift-editor") }
        reach("shift-pay-mode-MONTH"); click("shift-pay-mode-MONTH"); reach("shift-pay-salary"); type("shift-pay-salary", "3100"); compose.onNodeWithTag("shift-pay-rate").assertTextContains("18,75")
    }
    @Test fun anExtraShiftCanBecomeTimeOff() {
        open(plan(1, "Werk").copy(cycle = listOf("X"))); click("shift-today-1"); assertFalse(shown("shift-extra-work")); click("shift-day-F"); settled { state.shifts.single().overrides.isNotEmpty() }
        click("shift-today-1"); compose.onNodeWithTag("shift-extra-hint").assertTextContains("Die ganze Schicht zählt als Überstunden."); click("shift-extra-rest"); click("shift-record-save")
        settled { state.shifts.single().records[today.toString()]?.offset == true }
        click("shift-today-1"); click("shift-extra-work"); click("shift-record-save"); settled { state.shifts.single().records.isEmpty() }
    }
    @Test fun aRestoredRateIsVisible() {
        open(plan(1, "Werk").copy(pay = ShiftPay(wage = 1875, salary = 300_000))); pay(); reach("shift-pay-salary"); type("shift-pay-salary", "")
        reach("shift-pay-mode-HOUR"); click("shift-pay-mode-HOUR"); click("shift-pay-mode-MONTH"); type("shift-pay-salary", "3100"); compose.onNodeWithTag("shift-pay-rate").assertTextContains("18,75")
    }
    @Test fun anAllowanceKeepsItsInputAndShrinksToAPercentage() {
        open(plan(1, "Werk")); pay(); reach("shift-allowance-add"); click("shift-allowance-add"); type("shift-allowance-name", "Lärm"); type("shift-allowance-amount", "1500,50"); click("shift-allowance-PERCENT")
        type("shift-allowance-amount", "1500,5"); compose.onNodeWithTag("shift-allowance-amount").assertTextContains("1500,5"); type("shift-allowance-amount", "1600"); compose.onNodeWithTag("shift-allowance-amount").assertTextContains("1500,5")
        compose.activityRule.scenario.onActivity { @Suppress("DEPRECATION") org.robolectric.shadows.ShadowDialog.getLatestDialog().onBackPressed() }; compose.waitForIdle(); compose.onNodeWithTag("shift-allowance-name").assertTextContains("Lärm")
    }
    @Test fun aSalaryHoldsRateAndRaisesUntilItIsThere() {
        open(plan(1, "Werk").copy(pay = ShiftPay(wage = 1875, salary = 300_000, raises = listOf(ShiftRaise("2027-07-01", 330_000)), tax = PayTax(land = PayLand.NONE)))); pay()
        reach("shift-pay-salary"); type("shift-pay-salary", ""); compose.onNodeWithTag("shift-pay-rate").assertIsNotEnabled(); assertFalse(shown("shift-raise-2027-07-01"))
        type("shift-pay-salary", "3100"); compose.onNodeWithTag("shift-pay-rate").assertIsEnabled()
        reach("shift-pay-deduct"); type("shift-pay-deduct", "32"); type("shift-pay-deduct", "150"); compose.onNodeWithTag("shift-pay-deduct").assertTextContains("32")
        click("shift-save"); settled { state.shifts.single().pay.salary == 310_000 }
        state.shifts.single().pay.let { assertEquals(1875, it.wage); assertEquals(1, it.raises.size); assertEquals(3200, it.deduct) }
    }
    @Test fun theWageSurvivesALookAtHoursOnlyInTheGuide() {
        open(plan(1, "Werk")); pay(); click("shift-pay-guide"); click("shift-pay-mode-HOURS"); click("shift-guide-next"); click("shift-guide-back"); click("shift-pay-mode-HOUR")
        compose.onNodeWithTag("shift-pay-wage").assertTextContains("20")
    }
    @Test fun aShiftUsedByAnAllowanceCannotBeRemoved() {
        val late = ShiftType("S", "Spät", "S", 0xFF4C8BF5, "14:00", "22:00")
        open(plan(1, "Werk").copy(types = listOf(early, late, free), pay = ShiftPay(wage = 2000, allowances = listOf(ShiftAllowance("Spätzulage", 500, AllowanceUnit.SHIFT, listOf("S"))))))
        click("shift-edit-1"); reach("shift-fold-types"); click("shift-fold-types"); reach("shift-type-S"); click("shift-type-S"); await { shown("shift-type-save") }; compose.onNodeWithText("In Zulagen verwendet").assertExists().assertIsNotEnabled()
    }
    @Test fun thePreviewCountsTheMonthItShows() {
        open(plan(1, "Werk").copy(from = today.withDayOfMonth(1).toString(), anchor = today.withDayOfMonth(1).toString(), pay = ShiftPay(wage = 2000, cut = 16)))
        click("shift-edit-1"); reach("shift-preview-month"); compose.onNodeWithText("${today.lengthOfMonth()} Schichten", substring = true).assertExists()
    }
    @Test fun theAccountKeepsItsMonthAndStaysClosedAfterUndo() {
        open(plan(1, "Werk").copy(pay = ShiftPay())); click("shift-hours-1"); click("shift-account-back")
        val title = compose.onNodeWithTag("shift-account-title").fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.Text].single().text
        reach("shift-pay-setup", "shift-hours"); click("shift-pay-setup"); await { shown("shift-setup-save") }; compose.onNodeWithContentDescription("Abbrechen").performClick(); await { shown("shift-account-title") }
        compose.onNodeWithTag("shift-account-title").assertTextEquals(title)
        model.removeShiftPlan(1); settled { state.shifts.isEmpty() }; undo(); settled { state.shifts.size == 1 }; await { shown("shift-plan-1") }; assertFalse(shown("shift-account-title"))
    }
    @Test fun anExportFromToStartsWithTheShownPeriod() {
        open(plan(1, "Werk").copy(pay = ShiftPay(wage = 2000, cut = 16))); click("shift-hours-1"); click("shift-export"); click("shift-export-range")
        val (first, last) = ShiftPayroll.range(ShiftPayroll.month(today, 16), 16); fun text(date: LocalDate) = date.format(de.luma.calendar.i18n.Formats.mediumDate(java.util.Locale.GERMANY))
        await { shown("shift-export-from") }; compose.onNodeWithTag("shift-export-from").assertTextContains(text(first), substring = true); compose.onNodeWithTag("shift-export-until").assertTextContains(text(last), substring = true)
    }
    @Test fun todayIsOnlyOfferedInsideThePlan() {
        open(plan(1, "Werk").copy(from = today.plusDays(20).toString(), anchor = today.plusDays(20).toString())); await { shown("shift-today-1") }; compose.onNodeWithTag("shift-today-1").assertIsNotEnabled()
        compose.onNodeWithTag("shift-strip-1-$today", useUnmergedTree = true).performSemanticsAction(SemanticsActions.OnClick) { it() }; await { shown("shift-day-outside") }; assertFalse(shown("shift-day-X"))
    }
    @Test fun aBreakOutsideTheShiftIsExplained() {
        open(plan(1, "Werk").copy(types = listOf(early.copy(pauseAt = "13:30"), free))); click("shift-edit-1"); reach("shift-fold-types"); click("shift-fold-types"); reach("shift-type-F"); click("shift-type-F"); await { shown("shift-type-pause-at") }
        assertFalse(shown("shift-type-pause-misfit")); compose.onNodeWithTag("shift-type-pause-60").performScrollTo(); click("shift-type-pause-60"); compose.onNodeWithTag("shift-type-pause-misfit").assertExists()
    }
}

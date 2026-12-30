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
class ShiftAccessUiTest {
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

    @Test fun theShiftButtonComesAndGoesAndOpensThePlanner() {
        plans(plan(1, "Werk")); assertFalse(shown("nav-shifts"))
        model.settings(state.settings.copy(shiftNav = true)); click("nav-shifts"); await { shown("shift-plan-1") }
        compose.onNodeWithTag("nav-shifts").assertIsSelected(); compose.onNodeWithContentDescription("Zurück").assertDoesNotExist()
        compose.onNodeWithTag("shift-list").performScrollToNode(hasTestTag("shift-nav-switch")); click("shift-nav-switch"); await { !shown("nav-shifts") }
        assertFalse(SettingsStore(compose.activity).read().shiftNav); compose.onNodeWithContentDescription("Zurück").assertExists()
    }
    @Test fun todaysRealHoursAreEnteredFromTheCardAndShowInThePay() {
        plans(plan(1, "Werk")); model.settings(state.settings.copy(shiftNav = true)); click("nav-shifts")
        click("shift-today-1"); click("shift-actual"); compose.onNodeWithTag("shift-actual-pause").performTextReplacement("90"); compose.onNodeWithTag("shift-actual-note").performTextReplacement("Lange Pause")
        click("shift-record-save"); settled { state.shifts.single().records.isNotEmpty() }
        assertEquals(ShiftRecord("06:00", "14:00", 90, "Lange Pause"), state.shifts.single().records[today.toString()]); assertEquals(390, state.shifts.single().day(today).paid)
        click("shift-hours-1"); await { shown("shift-gross") }; compose.onNodeWithTag("shift-hours").performScrollToNode(hasTestTag("shift-changes")); compose.onNodeWithText("−1 Std.").assertExists()
        click("shift-span-YEAR"); await { shown("shift-year") }; click("shift-bar-${today.monthValue}"); await { shown("shift-hours") }
        back(); await { shown("shift-plan-1") }
        click("shift-today-1"); click("shift-actual"); compose.onNodeWithTag("shift-actual-note").performTextReplacement(""); click("shift-record-save"); settled { state.shifts.single().records.isEmpty() }
    }
    @Test fun plansAreCopiedSortedAndKeptAsTemplates() {
        plans(plan(1, "Werk"), plan(2, "Nebenjob")); model.settings(state.settings.copy(shiftNav = true)); click("nav-shifts")
        more("shift-more-1", "shift-template"); compose.onNodeWithTag("name-field").performTextReplacement("Meine Woche"); click("name-save"); settled { state.shiftTemplates.size == 1 }
        more("shift-more-1", "shift-copy"); await { shown("shift-save") }; click("shift-save"); settled { state.shifts.size == 3 }; assertEquals("Werk (Kopie)", state.shifts.last().name)
        model.arrangeShiftPlans(listOf(2, 1)); settled { state.shifts.map { it.id } == listOf(2L, 1L, 3L) }
        click("shift-add-top"); click("shift-own-1"); await { shown("shift-save") }; click("shift-save"); settled { state.shifts.size == 4 }
        assertEquals(today.toString(), state.shifts.last().from); assertEquals(2000, state.shifts.last().pay.wage)
        click("shift-add-top"); more("shift-own-more-1", "shift-own-delete"); settled { state.shiftTemplates.isEmpty() }; undo(); settled { state.shiftTemplates.single().name == "Meine Woche" }
    }
    @Test fun theGuideFillsInThePayStepByStep() {
        plans(plan(1, "Werk").copy(target = 0, pay = ShiftPay())); model.settings(state.settings.copy(shiftNav = true)); click("nav-shifts"); click("shift-edit-1")
        fun reach(tag: String) { compose.onNodeWithTag("shift-editor").performScrollToNode(hasTestTag(tag)) }
        fun type(tag: String, text: String) { await { shown(tag) }; compose.onNodeWithTag(tag).performScrollTo().performTextReplacement(text) }
        reach("shift-fold-pay"); click("shift-fold-pay"); reach("shift-pay-guide"); click("shift-pay-guide")
        type("shift-pay-wage", "20"); click("shift-guide-next"); click("shift-target-weekly"); type("shift-target", "38,5"); compose.onNodeWithText("Das sind im Schnitt 166,83 Stunden im Monat.").assertExists(); click("shift-guide-next")
        click("shift-guide-pause-45"); click("shift-guide-next"); click("shift-guide-de"); compose.onNodeWithTag("shift-pay-holiday").assertTextContains("125"); click("shift-guide-next")
        click("shift-allowance-add"); click("shift-allowance-idea-0"); compose.onNodeWithTag("shift-allowance-amount").performTextReplacement("105"); click("shift-allowance-save"); click("shift-guide-next")
        click("shift-net-land"); click("choice-NONE"); type("shift-guide-gross", "3000"); type("shift-guide-net", "2040"); click("shift-guide-deduct"); compose.onNodeWithTag("shift-pay-deduct").assertTextContains("32"); back(); await { shown("shift-guide-ALLOWANCES") }; click("shift-guide-next"); click("shift-guide-next")
        click("shift-guide-next"); await { shown("shift-guide-gross-result") }; click("shift-guide-done"); await { shown("shift-allowance-0") }; compose.onNodeWithTag("shift-pay-wage").assertTextContains("20")
        click("shift-save"); settled { state.shifts.single().pay.paid }
        val saved = state.shifts.single(); assertEquals(ShiftPay(wage = 2000, night = 2500, deep = 4000, sunday = 5000, holiday = 12500, deduct = 3200, allowances = listOf(ShiftAllowance("Schichtzulage", 10500)), tax = PayTax(land = PayLand.NONE)), saved.pay)
        assertEquals(45, saved.types.first().pause); assertEquals(2310, saved.target); assertTrue(saved.weekly)
    }
    @Test fun theCurrencyIsChosenAtThePayAndCountsEverywhereWithoutConverting() {
        plans(plan(1, "Werk")); model.settings(state.settings.copy(shiftNav = true)); click("nav-shifts"); click("shift-edit-1")
        fun reach(tag: String) { compose.onNodeWithTag("shift-editor").performScrollToNode(hasTestTag(tag)) }
        fun gross() = compose.onNodeWithTag("shift-gross").fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString { it.text }
        reach("shift-fold-pay"); click("shift-fold-pay"); reach("shift-pay-guide"); compose.onNodeWithTag("shift-pay-wage").performScrollTo().performTextReplacement("21")
        compose.onNodeWithText("Automatisch (Euro)").assertExists(); compose.onNodeWithTag("shift-pay-wage").assertTextContains("€")
        click("pay-currency"); await { shown("choice-CHF") }; compose.onNodeWithText("Region des Handys: derzeit Euro").assertExists(); compose.onNodeWithTag("choice-").assertIsSelected(); click("choice-CHF"); await { state.settings.currency == "CHF" }
        compose.onNodeWithText("Schweizer Franken").assertExists(); compose.onNodeWithTag("shift-pay-wage").assertTextContains("CHF"); compose.onNodeWithTag("shift-pay-wage").assertTextContains("21")
        assertEquals("CHF", SettingsStore(compose.activity).read().currency)
        click("shift-save"); settled { state.shifts.single().pay.wage == 2100 }; click("shift-hours-1"); await { shown("shift-gross") }; val francs = gross(); assertTrue(francs, "CHF" in francs && "€" !in francs)
        model.settings(state.settings.copy(currency = "")); compose.waitForIdle(); val euros = gross(); assertTrue(euros, "€" in euros)
        val number = Regex("[0-9][0-9.,’']*"); fun amount(text: String): String { return number.find(text)!!.value.filter { it.isDigit() } }
        assertEquals(amount(francs), amount(euros))
    }
    @Test fun theCurrencyIsAlsoFoundInTheSettings() {
        click("nav-settings"); await { shown("settings-list") }; compose.onNodeWithTag("settings-list").performScrollToNode(hasTestTag("settings-group-shifts")); click("settings-group-shifts"); await { shown("pay-currency") }
        click("pay-currency"); compose.onNodeWithTag("choice-search").performTextReplacement("zł"); await { shown("choice-PLN") }; assertFalse(shown("choice-USD"))
        compose.onNodeWithTag("choice-search").performTextReplacement("usd"); click("choice-USD"); await { state.settings.currency == "USD" }; assertFalse(shown("choice-list")); compose.onNodeWithText("US-Dollar").assertExists()
        click("pay-currency"); await { shown("choice-") }; click("choice-"); await { state.settings.currency.isEmpty() }; compose.onNodeWithText("Automatisch (Euro)").assertExists()
    }
    @Test fun enteringPayFromTheAccountLandsAtThePayFields() {
        plans(plan(1, "Werk").copy(pay = ShiftPay()).withRecord(today, ShiftRecord("06:00", "15:00", 30))); model.settings(state.settings.copy(shiftNav = true)); click("nav-shifts")
        click("shift-hours-1"); click("shift-pay-setup"); await { shown("shift-setup") }; compose.onNodeWithTag("shift-pay-wage").assertIsDisplayed().performTextReplacement("20"); compose.onNodeWithTag("shift-target").performScrollTo().performTextReplacement("160")
        await { compose.onNodeWithTag("shift-setup-net").fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.Text].single().text.contains("€") }; click("shift-setup-save"); settled { state.shifts.single().pay.wage == 2000 }; assertEquals(9600, state.shifts.single().target); assertEquals(1, state.shifts.single().records.size); await { shown("shift-net") }
    }
    @Test fun mergedCategoriesCanBeSeparatedAgain() {
        listOf("Sport", "Training", "Büro").forEach { name -> model.saveCategory(EventCategory(name = name)); settled { state.categories.any { it.name == name } } }
        fun id(name: String) = state.categories.single { it.name == name }.id
        val sport = id("Sport"); val training = id("Training")
        val moved = event(Event(title = "Lauf", start = today.atTime(9, 0).toString(), end = today.atTime(10, 0).toString(), categoryId = training))
        val kept = event(Event(title = "Yoga", start = today.atTime(11, 0).toString(), end = today.atTime(12, 0).toString(), categoryId = sport))
        fun category(event: Event) = runBlocking { db.events().find(event.id)!!.categoryId }
        model.mergeCategories(training, sport); settled { state.categories.none { it.id == training } }; assertEquals(sport, category(moved))
        undo(); settled { state.categories.any { it.name == "Training" } }; assertEquals(id("Training"), category(moved)); assertEquals(sport, category(kept))
    }
    @Test fun templatesAreCreatedEditedPinnedAndUsed() {
        click("nav-settings"); await { shown("settings-list") }; compose.onNodeWithTag("settings-list").performScrollToNode(hasTestTag("settings-group-organize")); click("settings-group-organize")
        compose.onNode(hasText("Vorlagen") and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick) { it() }
        click("template-add"); await { shown("template-name") }; compose.onNode(hasSetTextAction() and hasText("Titel")).performTextReplacement("Visite"); compose.onNodeWithText("Speichern").performClick()
        settled { state.templates.size == 1 }; val first = state.templates.single(); assertEquals("Visite", first.name)
        click("template-${first.id}"); await { shown("template-name") }; compose.onNodeWithTag("template-name").performTextReplacement("Runde"); compose.onNodeWithText("Speichern").performClick(); settled { state.templates.single().name == "Runde" }
        assertEquals("Visite", state.templates.single().event.title)
        more("template-more-${first.id}", "template-copy"); settled { state.templates.size == 2 }; more("template-more-${first.id}", "template-pin"); settled { state.settings.pinnedTemplates == setOf(first.id) }
        more("template-more-${first.id}", "template-use"); await { compose.onAllNodesWithText("Ein neuer Moment.").fetchSemanticsNodes().isNotEmpty() }; compose.onNode(hasSetTextAction() and hasText("Visite")).assertExists()
    }
}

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
class CategoryPageUiTest {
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

    private fun category(name: String): Long { model.saveCategory(EventCategory(name = name)); settled { state.categories.any { it.name == name } }; return state.categories.single { it.name == name }.id }
    private fun categories() {
        click("nav-settings"); await { shown("settings-list") }; compose.onNodeWithTag("settings-list").performScrollToNode(hasTestTag("settings-group-organize")); click("settings-group-organize")
        compose.onNode(hasText("Kategorien") and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick) { it() }; await { shown("category-list") }
    }
    private fun at(date: LocalDate, title: String, category: Long? = null) = event(Event(title = title, start = date.atTime(9, 0).toString(), end = date.atTime(10, 0).toString(), categoryId = category))

    @Test fun showingACategoryLeavesTheCalendarAsItWas() {
        val sport = category("Sport"); at(today, "Lauf", sport); at(today, "Zahnarzt"); at(today.minusYears(3), "Altes Turnier", sport)
        categories(); click("category-more-$sport"); click("category-show"); await { compose.onAllNodesWithText("Altes Turnier", substring = true).fetchSemanticsNodes().isNotEmpty() }
        assertTrue(compose.onAllNodesWithText("Zahnarzt", substring = true).fetchSemanticsNodes().isEmpty())
        click("nav-calendar"); await { compose.onAllNodesWithText("Zahnarzt", substring = true).fetchSemanticsNodes().isNotEmpty() }
    }
    @Test fun holdingTheHandleDragsInsteadOfSelecting() {
        val first = category("Sport"); val second = category("Training"); categories()
        val rows = listOf(first, second).sortedBy { compose.onNodeWithTag("category-$it").fetchSemanticsNode().boundsInRoot.top }
        val menu = compose.onNodeWithTag("category-more-${rows[0]}").fetchSemanticsNode().boundsInRoot; val row = compose.onNodeWithTag("category-${rows[0]}").fetchSemanticsNode().boundsInRoot
        val step = compose.onNodeWithTag("category-${rows[1]}").fetchSemanticsNode().boundsInRoot.top - row.top
        compose.onNodeWithTag("category-${rows[0]}").performTouchInput {
            down(androidx.compose.ui.geometry.Offset(menu.left - row.left - 20 * density, row.height / 2)); advanceEventTime(700); repeat(12) { moveBy(androidx.compose.ui.geometry.Offset(0f, step * 1.2f / 12)); advanceEventTime(16) }; up()
        }
        assertFalse(shown("selection-bar")); settled { state.settings.categoryOrder == rows.reversed() }
    }
}

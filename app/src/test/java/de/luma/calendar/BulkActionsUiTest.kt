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
class BulkActionsUiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val model get() = ViewModelProvider(compose.activity)[CalendarViewModel::class.java]
    private val state get() = model.state.value
    private fun await(block: () -> Boolean) { compose.waitUntil(10000) { Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); compose.waitForIdle(); block() } }
    private fun settled(block: () -> Boolean) = await { !state.busy && block() }
    private fun click(tag: String) { await { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }; compose.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick) { it() }; compose.waitForIdle() }
    private fun hold(tag: String) { compose.onNodeWithTag(tag).performTouchInput { longClick() }; compose.waitForIdle() }
    private fun undo() { await { compose.onAllNodesWithText("Rückgängig").fetchSemanticsNodes().isNotEmpty() }; compose.onNodeWithText("Rückgängig").performClick() }
    private fun gone(tag: String) = compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isEmpty()
    @Before fun ready() { await { !state.loading && state.holidaysLoaded && !state.sourcesLoading } }
    @After fun cleanup() {
        await { !state.busy }
        (compose.activity.application as CalendarApplication).scope.cancel()
        runBlocking { val db = CalendarDatabase.get(compose.activity); db.notes().all().forEach { db.notes().delete(it.id) }; db.tasks().all().forEach { db.tasks().delete(it.id) }; db.events().all().forEach { db.events().delete(it.id) }; db.trash().clear() }
        SettingsStore(compose.activity).write(AppSettings())
    }
    private fun tasks(vararg tasks: CalendarTask) { tasks.forEach { task -> val count = state.tasks.size; model.saveTask(task); settled { state.tasks.size == count + 1 } }; click("nav-tasks") }
    private fun task(title: String) = state.tasks.single { it.title == title }

    @Test fun severalTasksAreMarkedDeletedAndBroughtBack() {
        tasks(CalendarTask(title = "Eins"), CalendarTask(title = "Zwei"), CalendarTask(title = "Drei"))
        hold("task-${task("Eins").id}"); compose.onNodeWithText("1 ausgewählt").assertExists(); assertTrue(gone("task-add"))
        compose.onNodeWithTag("task-${task("Zwei").id}").performClick(); compose.onNodeWithText("2 ausgewählt").assertExists()
        click("selection-delete"); compose.onNodeWithText("2 Aufgaben löschen?").assertExists(); compose.onNodeWithText("Gelöschtes bleibt 30 Tage im Papierkorb.").assertExists()
        click("delete-confirm"); settled { state.tasks.map { it.title } == listOf("Drei") }; assertTrue(gone("selection-bar"))
        compose.onNodeWithText("2 Aufgaben gelöscht").assertExists()
        undo(); settled { state.tasks.size == 3 }
    }
    @Test fun markedTasksAreFinishedMovedAndStarredTogether() {
        val today = LocalDate.now()
        tasks(CalendarTask(title = "Eins"), CalendarTask(title = "Zwei", due = today.toString()), CalendarTask(title = "Serie", due = today.toString(), repeat = Repeat.DAILY))
        hold("task-${task("Eins").id}"); click("selection-all"); compose.onNodeWithText("3 ausgewählt").assertExists()
        click("selection-date"); click("selection-date-1")
        settled { listOf("Eins", "Zwei").all { task(it).due == today.plusDays(1).toString() } && task("Serie").due == today.toString() }
        undo(); settled { task("Eins").due == null && task("Zwei").due == today.toString() }
        hold("task-${task("Eins").id}"); compose.onNodeWithTag("task-${task("Zwei").id}").performClick()
        click("selection-important"); settled { task("Eins").important && task("Zwei").important }
        hold("task-${task("Eins").id}"); compose.onNodeWithTag("task-${task("Zwei").id}").performClick()
        click("selection-done"); settled { task("Eins").completed && task("Zwei").completed }
        click("tasks-show-done"); click("tasks-clear-done"); click("delete-confirm"); settled { state.tasks.map { it.title } == listOf("Serie") }
    }
    @Test fun oneTaskHasItsOwnMenuAndGoesWithoutAQuestion() {
        tasks(CalendarTask(title = "Umzug", steps = listOf(NoteItem("a", "Kisten", true), NoteItem("b", "Wagen"))))
        val id = task("Umzug").id
        click("task-more-$id"); click("task-copy"); settled { state.tasks.size == 2 }
        assertEquals(listOf(false, false), task("Umzug (Kopie)").steps.map { it.checked })
        compose.onNodeWithTag("task-steps-$id").performClick(); click("task-step-remove-$id-a"); settled { task("Umzug").steps.map { it.text } == listOf("Wagen") }
        compose.onNodeWithTag("task-step-new-$id").performTextInput("Schlüssel"); click("task-step-add-$id"); settled { task("Umzug").steps.map { it.text } == listOf("Wagen", "Schlüssel") }
        click("task-more-$id"); click("task-later"); settled { task("Umzug").due == LocalDate.now().plusDays(1).toString() }
        click("task-more-$id"); click("task-delete"); assertTrue(gone("delete-confirm")); settled { state.tasks.none { it.id == id } }
        undo(); settled { state.tasks.firstOrNull { it.title == "Umzug" }?.steps?.size == 2 }
    }
    @Test fun withoutATrashEveryDeletionAsksFirst() {
        tasks(CalendarTask(title = "Alt"), CalendarTask(title = "Neu"))
        model.deleteTask(task("Alt")); settled { state.tasks.size == 1 }; click("nav-calendar")
        click("nav-settings"); compose.onNodeWithTag("settings-list").performScrollToNode(hasTestTag("settings-group-trash")); click("settings-group-trash")
        click("trash-days"); compose.onNodeWithTag("trash-days-0").performScrollTo(); click("trash-days-0")
        await { !gone("trash-days-confirm") }; assertEquals(30, state.settings.trashDays); click("trash-days-confirm")
        settled { state.settings.trashDays == 0 && model.trash.value?.isEmpty() == true }; assertEquals(0, SettingsStore(compose.activity).trashDays())
        click("nav-tasks"); click("task-more-${task("Neu").id}"); click("task-delete"); compose.onNodeWithTag("ask-text").assertTextContains("ausgeschaltet", substring = true); assertEquals(1, state.tasks.size)
        click("delete-confirm"); settled { state.tasks.isEmpty() }; assertEquals(0, compose.onAllNodesWithText("Rückgängig").fetchSemanticsNodes().size)
        assertTrue(runBlocking { CalendarDatabase.get(compose.activity).trash().all().isEmpty() })
    }
    @Test fun trashEntriesAreMarkedAndBroughtBackTogether() {
        listOf("A", "B", "C").forEach { title -> model.saveNote(CalendarNote(title = title)); settled { state.notes.any { it.title == title } } }
        model.delete(state.notes.map { TrashKind.NOTE to it.id }); settled { state.notes.isEmpty() }
        click("nav-settings"); compose.onNodeWithTag("settings-list").performScrollToNode(hasTestTag("settings-group-trash")); click("settings-group-trash")
        await { model.trash.value?.size == 3 }; val entries = model.trash.value!!
        await { !gone("trash-${entries[0].id}") }
        hold("trash-${entries[0].id}"); compose.onNodeWithTag("trash-${entries[1].id}").performClick(); compose.onNodeWithText("2 ausgewählt").assertExists()
        click("selection-restore"); settled { state.notes.size == 2 }
        hold("trash-${entries[2].id}"); click("selection-delete"); click("trash-confirm"); settled { model.trash.value?.isEmpty() == true }; assertEquals(2, state.notes.size)
    }
    @Test fun notesTakeTheirSizeColourAndReminderFromTheCardMenu() {
        model.saveNote(CalendarNote(title = "Rezept", body = (1..30).joinToString("\n") { "Zeile $it" }, reminder = LocalDateTime.now().plusDays(1).withNano(0).toString())); settled { state.notes.size == 1 }
        val id = state.notes.single().id; click("nav-notes"); click("notes-view"); click("notes-view-3")
        fun height() = compose.onNodeWithTag("note-$id").fetchSemanticsNode().size.height
        val medium = height()
        click("note-menu-$id"); click("note-size"); click("note-size-LARGE"); settled { state.notes.single().size == NoteSize.LARGE }; compose.waitForIdle(); val large = height()
        click("note-menu-$id"); click("note-size"); click("note-size-SMALL"); settled { state.notes.single().size == NoteSize.SMALL }; compose.waitForIdle(); val small = height()
        assertTrue("$small $medium $large", small < medium && medium < large)
        click("note-menu-$id"); click("note-color"); compose.onNodeWithContentDescription("Farbe #FFD66A").performScrollTo().performClick(); click("color-done"); settled { state.notes.single().color == 0xFFFFD66A }
        undo(); settled { state.notes.single().color != 0xFFFFD66A }
        compose.onNodeWithTag("note-$id").performClick(); await { !gone("note-editor") }
        compose.onNodeWithTag("note-reminder-chip").assertIsDisplayed(); click("note-reminder-clear"); assertTrue(gone("note-reminder-chip"))
        compose.onNodeWithText("Speichern").performClick(); settled { state.notes.single().reminder == null }
        click("note-menu-$id"); click("note-delete"); settled { state.notes.isEmpty() }; undo(); settled { state.notes.size == 1 }
    }
}

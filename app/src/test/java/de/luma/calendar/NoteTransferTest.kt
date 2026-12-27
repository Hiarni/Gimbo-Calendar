package de.luma.calendar

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import de.luma.calendar.data.*
import de.luma.calendar.integrations.TaskExchange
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
@Config(sdk = [35], application = android.app.Application::class)
class NoteTransferTest {
    private val now = LocalDateTime.of(2027, 1, 12, 8, 0)
    private val list = CalendarNote(id = 3, title = "Umzug", body = "Kisten holen", kind = NoteKind.CHECKLIST, calendarId = 4, reminder = "2027-01-15T18:30",
        items = listOf(NoteItem("a", "Strom ummelden"), NoteItem("b", "Schlüssel", true), NoteItem("c", " Adresse ändern ")))

    @Test fun aChecklistBecomesOneTaskPerOpenPointOrOneWithSubtasks() {
        val tasks = NoteTransfer.tasks(list, now)
        assertEquals(listOf("Strom ummelden", "Adresse ändern"), tasks.map { it.checked().title }); assertTrue(tasks.all { it.due == "2027-01-15" && it.reminderTime == "18:30" && it.calendarId == 4L })
        val task = NoteTransfer.task(list, "?", now).checked()
        assertEquals("Umzug", task.title); assertEquals("Kisten holen", task.notes); assertEquals(listOf(false, true, false), task.steps.map { it.checked }); assertEquals(1, task.stepsDone)
        assertEquals(NoteTarget.entries, NoteTransfer.targets(list))
    }

    @Test fun textUsesItsFirstLineAsTitleAndPastRemindersAreDropped() {
        val note = CalendarNote(body = "\nZahnarzt\nKarte mitnehmen\n", reminder = "2027-01-01T10:00")
        val task = NoteTransfer.task(note, "?", now)
        assertEquals("Zahnarzt", task.title); assertEquals("Karte mitnehmen", task.notes); assertNull(task.due)
        assertEquals(listOf(NoteTarget.TASK, NoteTarget.EVENT), NoteTransfer.targets(note))
        val draft = Event(title = "", start = "2027-01-12T09:00", end = "2027-01-12T10:00")
        assertEquals("2027-01-12T09:00", NoteTransfer.event(note, draft, now).start)
        val event = NoteTransfer.event(list, draft, now)
        assertEquals("2027-01-15T18:30" to "2027-01-15T19:30", event.start to event.end); assertEquals("Umzug", event.checked().title); assertTrue(event.notes.contains("☑ Schlüssel"))
        assertEquals("?", NoteTransfer.task(CalendarNote(kind = NoteKind.CHECKLIST, items = listOf(NoteItem("a", "x"))), "?", now).title)
    }

    @Test fun tooLongTextIsShortenedAndSaysSo() {
        val note = CalendarNote(body = "w".repeat(300) + "\n" + "z".repeat(2500), items = List(60) { NoteItem("$it", "Punkt $it") }, kind = NoteKind.CHECKLIST)
        val task = NoteTransfer.task(note, "?", now).checked()
        assertEquals(200, task.title.length); assertTrue(task.notes.startsWith("w".repeat(300))); assertEquals(50, task.steps.size)
        assertTrue(NoteTransfer.shortened(note, NoteTarget.TASK)); assertFalse(NoteTransfer.shortened(note, NoteTarget.TASKS)); assertFalse(NoteTransfer.shortened(list, NoteTarget.TASK))
        NoteTransfer.event(note, Event(title = "", start = "2027-01-12T09:00", end = "2027-01-12T10:00"), now).checked()
    }

    @Test fun repeatingTasksStartTheirSubtasksAfresh() {
        val task = CalendarTask(title = "Putzen", due = "2027-01-12", repeat = Repeat.WEEKLY, anchor = "2027-01-12", steps = listOf(NoteItem("a", "Bad", true), NoteItem("b", "Küche", true)))
        val next = task.finish(LocalDate.of(2027, 1, 12))
        assertEquals("2027-01-19", next.due); assertTrue(next.steps.none { it.checked })
        assertTrue(task.copy(repeat = Repeat.NONE, anchor = null).finish(LocalDate.of(2027, 1, 12)).steps.all { it.checked })
        assertThrows(IllegalArgumentException::class.java) { task.copy(steps = List(51) { NoteItem("$it", "x") }).checked() }
        assertThrows(IllegalArgumentException::class.java) { task.copy(steps = listOf(NoteItem("a", " "))).checked() }
    }

    @Test fun subtasksTravelWithTheTaskFile() {
        val task = CalendarTask(id = 7, title = "Reise", steps = listOf(NoteItem("a", "Pass; Visum, Geld", true), NoteItem("b", "Ladegerät")))
        val back = TaskExchange.scan(TaskExchange.write(listOf(task), emptyList(), java.util.UUID.randomUUID().toString()), 1).first.single()
        assertEquals(task.steps, back.task.steps); assertTrue(back.withSteps)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = CalendarApplication::class, qualifiers = "de-rDE-w411dp-h891dp")
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NoteTransferUiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val model get() = ViewModelProvider(compose.activity)[CalendarViewModel::class.java]
    private fun await(block: () -> Boolean) { compose.waitUntil(20000) { Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); compose.waitForIdle(); block() } }
    private val state get() = model.state.value
    @Before fun ready() { await { !state.loading && state.holidaysLoaded && !state.sourcesLoading } }
    @After fun cleanup() {
        await { !state.busy }
        (compose.activity.application as CalendarApplication).scope.cancel()
        runBlocking { val db = CalendarDatabase.get(compose.activity); db.notes().all().forEach { db.notes().delete(it.id) }; db.tasks().all().forEach { db.tasks().delete(it.id) }; db.trash().clear() }
        SettingsStore(compose.activity).write(AppSettings())
    }

    @Test fun aChecklistCardTurnsIntoATaskWhoseSubtasksAreTickedInTheList() {
        model.saveNote(CalendarNote(title = "Umzug", kind = NoteKind.CHECKLIST, items = listOf(NoteItem("a", "Strom"), NoteItem("b", "Adresse")))); await { state.notes.size == 1 && !state.busy }
        compose.onNodeWithTag("nav-tasks").performClick()
        compose.onNodeWithContentDescription("Notizaktionen").performClick(); compose.onNodeWithTag("note-transfer-${state.notes.single().id}").performClick()
        compose.onNodeWithTag("transfer-TASK").performClick(); compose.onNodeWithTag("transfer-archive").performClick(); compose.onNodeWithTag("transfer-confirm").performClick()
        await { !state.busy && state.tasks.size == 1 && state.notes.single().archived }
        val task = state.tasks.single()
        compose.onNodeWithTag("notebook-tasks-tab").performClick()
        compose.onNodeWithTag("task-steps-${task.id}").performClick(); compose.onNodeWithTag("task-step-${task.id}-a").performClick()
        await { !state.busy && state.tasks.single().stepsDone == 1 }
        compose.onNodeWithText("1/2").assertExists()
        compose.onNodeWithTag("task-${task.id}").performTouchInput { click(androidx.compose.ui.geometry.Offset(width / 2f, 40f)) }
        compose.onNodeWithTag("task-step-new").performScrollTo().performTextInput("Schlüssel"); compose.onNodeWithTag("task-step-add").performClick()
        compose.onNodeWithText("Speichern").performClick()
        await { !state.busy && state.tasks.single().steps.map { it.text } == listOf("Strom", "Adresse", "Schlüssel") }
    }

    @Test fun aNoteOpensTheEventEditorWithItsText() {
        model.saveNote(CalendarNote(title = "Elternabend", body = "Raum 3")); await { state.notes.size == 1 && !state.busy }
        compose.onNodeWithTag("nav-tasks").performClick(); compose.onNodeWithTag("note-${state.notes.single().id}").performClick()
        await { compose.onAllNodesWithTag("note-editor").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("note-more").performClick(); compose.onNodeWithTag("note-transfer").performClick()
        compose.onNodeWithTag("transfer-EVENT").performClick(); compose.onNodeWithTag("transfer-confirm").performClick(); compose.waitForIdle()
        compose.onNodeWithTag("note-editor").assertDoesNotExist(); compose.onNode(hasText("Elternabend") and hasSetTextAction()).assertExists()
    }

    @Test fun theTrashPageRestoresAndDeletes() {
        listOf("Behalten", "Weg").forEach { title -> val count = state.notes.size; model.saveNote(CalendarNote(title = title)); await { state.notes.size == count + 1 && !state.busy } }
        val kept = state.notes.single { it.title == "Behalten" }
        state.notes.forEach { model.deleteNote(it.id) }; await { state.notes.isEmpty() && !state.busy }
        compose.onNodeWithContentDescription("Einstellungen").performClick()
        compose.onNodeWithTag("settings-list").performScrollToNode(hasTestTag("settings-group-organize")); compose.onNodeWithTag("settings-group-organize").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick) { it() }; compose.waitForIdle()
        compose.onNodeWithTag("settings-list").performScrollToNode(hasText("Papierkorb")); compose.onNode(hasText("Papierkorb") and hasClickAction()).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick) { it() }
        await { compose.onAllNodesWithText("Behalten").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("Wiederherstellen: Behalten").performClick(); await { !state.busy && state.notes.map { it.id } == listOf(kept.id) }
        compose.onNodeWithContentDescription("Endgültig löschen: Weg").performClick(); compose.onNodeWithTag("trash-confirm").performClick()
        await { compose.onAllNodesWithText("Der Papierkorb ist leer.").fetchSemanticsNodes().isNotEmpty() }
    }
}

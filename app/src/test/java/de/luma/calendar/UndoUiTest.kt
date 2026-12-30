package de.luma.calendar

import androidx.activity.compose.setContent
import androidx.compose.runtime.*
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import de.luma.calendar.data.*
import de.luma.calendar.model.*
import de.luma.calendar.reminders.ReminderLedger
import de.luma.calendar.ui.*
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
class UndoUiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val model get() = ViewModelProvider(compose.activity)[CalendarViewModel::class.java]
    private val state get() = model.state.value
    private val db get() = CalendarDatabase.get(compose.activity)
    private val today = LocalDate.now()
    private fun await(block: () -> Boolean) { compose.waitUntil(10000) { Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); compose.waitForIdle(); block() } }
    private fun settled(block: () -> Boolean) = await { !state.busy && block() }
    private fun shown(tag: String) = compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun click(tag: String) { await { shown(tag) }; compose.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick) { it() }; compose.waitForIdle() }
    private fun hold(tag: String) { compose.onNodeWithTag(tag).performTouchInput { longClick() }; compose.waitForIdle() }
    private fun back() { compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }; compose.waitForIdle() }
    private fun undo() { await { compose.onAllNodesWithText("Rückgängig").fetchSemanticsNodes().isNotEmpty() }; compose.onNodeWithText("Rückgängig").performClick(); compose.waitForIdle(); settled { model.undo.value == null } }
    @Before fun ready() { await { !state.loading && state.holidaysLoaded && !state.sourcesLoading } }
    @After fun cleanup() {
        await { !state.busy }
        (compose.activity.application as CalendarApplication).scope.cancel()
        runBlocking { db.notes().all().forEach { db.notes().delete(it.id) }; db.tasks().all().forEach { db.tasks().delete(it.id) }; db.events().all().forEach { db.events().delete(it.id) }; db.categories().all().forEach { db.categories().delete(it.id) }; db.trash().clear() }
        ShiftStore(compose.activity).write(emptyList()); SettingsStore(compose.activity).write(AppSettings())
    }
    private fun event(event: Event): Event { val id = runBlocking { db.events().insert(event) }; settled { state.events.any { it.id == id } }; return state.events.single { it.id == id } }
    private fun task(title: String, vararg steps: String): Long { model.saveTask(CalendarTask(title = title, steps = steps.map { NoteItem(text = it) })); settled { state.tasks.any { it.title == title } }; return state.tasks.single { it.title == title }.id }
    private fun plan(): ShiftPlan {
        val types = ShiftPresets.types.values.take(2)
        model.saveShiftPlan(ShiftPlan(id = 1, name = "Früh", types = types, cycle = types.map { it.id }, anchor = "2027-01-01"), new = true); settled { state.shifts.size == 1 }
        return state.shifts.single()
    }

    @Test fun undoLeavesLaterEditsOfAnEventAlone() {
        val first = event(Event(title = "Alt", start = today.atTime(9, 0).toString(), end = today.atTime(10, 0).toString()))
        fun now() = runBlocking { db.events().find(first.id)!! }
        fun chosen() = EventEngine.occurrences(listOf(now()), today, today.plusDays(3))
        model.moveOccurrences(chosen(), 1); settled { now().start == today.plusDays(1).atTime(9, 0).toString() }
        model.save(now().copy(title = "Neu")); settled { now().title == "Neu" }
        undo(); assertEquals("Neu", now().title); assertEquals(today.plusDays(1).atTime(9, 0).toString(), now().start)
        model.moveOccurrences(chosen(), 1); settled { now().start == today.plusDays(2).atTime(9, 0).toString() }
        undo(); assertEquals(today.plusDays(1).atTime(9, 0).toString(), now().start)
    }
    @Test fun undoNeverLeavesAnExceptionWithoutItsDate() {
        val series = event(Event(title = "Kurs", start = today.atTime(9, 0).toString(), end = today.atTime(10, 0).toString(), repeat = Repeat.DAILY, until = today.plusDays(5).toString()))
        fun changes() = runBlocking { db.exceptions().forEvent(series.id) }
        fun chosen() = EventEngine.occurrences(listOf(series), today, today.plusDays(1), exceptions = changes())
        model.changeOccurrences(chosen(), "%1\$s geändert") { it.copy(title = "Einzeln") }; settled { changes().size == 1 }
        model.deleteOccurrences(chosen()); settled { changes().single().replacement == null }
        undo(); assertEquals("Einzeln", changes().single().replacement!!.title)
        model.deleteOccurrences(chosen()); settled { changes().single().replacement == null }
        model.save(series.copy(start = today.atTime(11, 0).toString(), end = today.atTime(12, 0).toString())); settled { changes().isEmpty() }
        undo(); assertTrue(changes().isEmpty())
    }
    @Test fun undoStaysWhenTheScreenTurns() {
        val saved = plan(); model.removeShiftPlan(saved.id); settled { state.shifts.isEmpty() }
        await { compose.onAllNodesWithText("Rückgängig").fetchSemanticsNodes().isNotEmpty() }
        compose.activityRule.scenario.recreate(); undo(); settled { state.shifts == listOf(saved) }
        compose.activityRule.scenario.recreate(); compose.waitForIdle(); compose.onNodeWithText("Rückgängig").assertDoesNotExist()
    }
    @Test fun aShiftPlanComesBackWithItsDeliveredReminders() {
        val saved = plan(); val key = ReminderLedger.key("shift", saved.id, Instant.now(), "heute"); ReminderLedger.mark(compose.activity, setOf(key))
        model.removeShiftPlan(saved.id); settled { state.shifts.isEmpty() }; assertFalse(key in ReminderLedger.delivered(compose.activity))
        undo(); settled { state.shifts == listOf(saved) }; assertTrue(key in ReminderLedger.delivered(compose.activity))
    }
    @Test fun aShiftPlanComesBackBesideANewOne() {
        val saved = plan(); val key = ReminderLedger.key("shift", saved.id, Instant.now(), "heute"); ReminderLedger.mark(compose.activity, setOf(key)); model.removeShiftPlan(saved.id); settled { state.shifts.isEmpty() }
        model.saveShiftPlan(saved.copy(name = "Neu"), new = true); settled { state.shifts.singleOrNull()?.name == "Neu" }; assertEquals(saved.id, state.shifts.single().id)
        undo(); settled { state.shifts.map { it.name } == listOf("Früh", "Neu") }; assertEquals(2, state.shifts.map { it.id }.distinct().size); assertFalse(key in ReminderLedger.delivered(compose.activity))
        val partner = saved.copy(id = 4, partner = true); assertEquals(listOf(false, true), de.luma.calendar.shiftPlansRestored(listOf(partner.copy(id = 9)), partner, 0).map { it.enabled })
    }
    @Test fun undoKeepsALaterOrderOfTheTasks() {
        val id = task("Eins"); model.changeTasks(listOf(id), "%1\$s geändert") { it.copy(important = true) }; settled { state.tasks.single().important }
        runBlocking { db.tasks().place(id, 77) }; undo(); val back = runBlocking { db.tasks().find(id)!! }; back.let { assertFalse(it.important); assertEquals(77L, it.position) }
    }
    @Test fun undoWorksWhenTheOldCalendarIsGone() {
        val gone = runBlocking { db.calendars().insert(UserCalendar(name = "Weg", color = 0xFF4C8BF5)) }; val stays = runBlocking { db.calendars().insert(UserCalendar(name = "Bleibt", color = 0xFF4C8BF5)) }; settled { state.calendars.any { it.id == stays } }
        fun make(title: String, calendar: Long, repeat: Repeat = Repeat.NONE) = event(Event(title = title, start = today.atTime(9, 0).toString(), end = today.atTime(10, 0).toString(), calendarId = calendar, repeat = repeat))
        val events = listOf(make("X", gone), make("Z", stays)); val series = make("Serie", 1L, Repeat.DAILY); val taskId = runBlocking { db.tasks().insert(CalendarTask(title = "Aufgabe", calendarId = gone)) }
        runBlocking { EventRepository(db).exception(series, series.start, series.copy(title = "Einzeln", calendarId = gone, repeat = Repeat.NONE)) }
        fun chosen() = EventEngine.occurrences(events + series, today, today.plusDays(1), exceptions = runBlocking { db.exceptions().all() })
        assertEquals(3, chosen().size)
        model.changeOccurrences(chosen(), "%1\$s geändert") { it.copy(calendarId = 1L, title = it.title + "!") }; settled { runBlocking { db.events().find(events[0].id)!! }.title == "X!" }
        runBlocking { CalendarRepository(db).removeAndMove(gone, 1L) }; undo()
        assertEquals(listOf("X" to 1L, "Z" to stays), events.map { e -> runBlocking { db.events().find(e.id)!! }.let { it.title to it.calendarId } })
        runBlocking { db.exceptions().forEvent(series.id).single() }.let { assertEquals("Einzeln", it.replacement!!.title); assertEquals(1L, it.calendarId) }
        runBlocking { db.tasks().delete(taskId); db.events().all().forEach { db.events().delete(it.id) }; db.calendars().delete(stays) }
    }
    @Test fun hundredsOfDatesChangeAndComeBack() {
        val series = event(Event(title = "Täglich", start = today.atTime(9, 0).toString(), end = today.atTime(10, 0).toString(), repeat = Repeat.DAILY))
        val chosen = EventEngine.occurrences(listOf(series), today, today.plusDays(365)); assertEquals(365, chosen.size)
        model.changeOccurrences(chosen, "%1\$s geändert") { it.copy(title = "Anders") }; settled { runBlocking { db.exceptions().count() } == 365 }
        undo(); assertEquals(0, runBlocking { db.exceptions().count() })
    }
    @Test fun deletingAShiftPlanWithUnsavedChangesAsksFirst() {
        plan(); click("nav-overview"); await { compose.onAllNodes(hasScrollToNodeAction()).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasTestTag("day-planner"))
        compose.onNodeWithTag("day-planner").onChildren().filter(hasClickAction() and !hasText("Kalender")).onFirst().performClick()
        click("shift-edit-1"); compose.onNodeWithTag("shift-editor").performScrollToNode(hasTestTag("shift-row-name")); click("shift-row-name"); await { shown("shift-name") }; compose.onNodeWithTag("shift-name").performTextReplacement("Spät"); click("shift-page-done")
        compose.onNodeWithTag("shift-editor").performScrollToNode(hasTestTag("shift-remove")); click("shift-remove")
        compose.onNodeWithTag("ask-text").assertTextContains("Nicht gespeicherte Änderungen gehen verloren."); assertEquals(1, state.shifts.size)
        click("delete-confirm"); settled { state.shifts.isEmpty() }
    }
    @Test fun backEndsTheSelectionBeforeTheSearch() {
        val id = task("Milch"); model.saveNote(CalendarNote(title = "Milchreis")); settled { state.notes.size == 1 }; val note = state.notes.single().id
        listOf(Triple("nav-tasks", "tasks-search", "task-$id"), Triple("nav-notes", "notes-search", "note-$note")).forEach { (page, search, row) ->
            click(page); click("$search-open"); compose.onNodeWithTag(search).performTextInput("Milch"); await { shown(row) }
            hold(row); assertTrue(shown("selection-bar")); back(); assertFalse(page, shown("selection-bar"))
            compose.onNodeWithTag(search).assertTextContains("Milch"); back(); assertFalse(page, shown(search))
        }
    }
    @Test fun anEmptySubtaskFieldCanBeClosed() {
        val id = task("Leer"); click("nav-tasks"); click("task-more-$id"); click("task-add-step"); await { shown("task-step-new-$id") }
        click("task-step-close-$id"); assertFalse(shown("task-step-new-$id"))
    }
    @Test fun theDeleteQuestionStaysAboveTheEditorAfterTurning() {
        model.saveNote(CalendarNote(title = "Entwurf", body = "alt")); settled { state.notes.size == 1 }
        click("nav-notes"); compose.onNodeWithTag("note-${state.notes.single().id}").performClick(); await { compose.onAllNodes(hasSetTextAction() and hasText("alt")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(hasSetTextAction() and hasText("alt")).performTextReplacement("neu"); click("note-more"); click("note-delete"); assertTrue(shown("ask-text"))
        compose.activityRule.scenario.recreate(); await { shown("ask-text") && shown("note-more") }
        val latest = org.robolectric.shadows.ShadowDialog.getLatestDialog()
        val question = compose.onNodeWithTag("ask-text").fetchSemanticsNode().root as androidx.compose.ui.platform.ViewRootForTest
        assertSame(latest.window!!.decorView, question.view.rootView)
    }
    @Test fun clearedEntriesComeBackOnceAndNotAfterConverting() {
        model.saveNote(CalendarNote(title = "Liste", kind = NoteKind.CHECKLIST, items = listOf(NoteItem("b", "B"), NoteItem("a", "A", true), NoteItem("c", "C")))); settled { state.notes.size == 1 }
        click("nav-notes"); click("note-${state.notes.single().id}")
        click("note-clear-checked"); click("note-clear-undo"); listOf("A", "B", "C").forEach { text -> compose.onAllNodes(hasSetTextAction() and hasText(text)).assertCountEquals(1) }
        fun top(text: String) = compose.onNode(hasSetTextAction() and hasText(text)).fetchSemanticsNode().positionInRoot.y
        assertTrue(top("B") < top("A") && top("A") < top("C"))
        click("note-clear-checked"); click("note-more"); click("note-convert"); click("note-more"); click("note-convert")
        assertFalse(shown("note-clear-undo")); compose.onAllNodes(hasSetTextAction() and hasText("B")).assertCountEquals(1)
    }
    @Test fun renamingATemplateAsksBeforeDroppingTheName() {
        val template = EventTemplate(id = 5, name = "Muster", event = Event(title = "Muster", start = today.atTime(9, 0).toString(), end = today.atTime(10, 0).toString()))
        val shown = mutableStateOf(state.copy(templates = listOf(template)))
        compose.activityRule.scenario.onActivity { it.setContent { TemplateManager(shown.value, model) {} } }
        click("template-5"); compose.onNodeWithTag("template-name").performTextReplacement("Anders"); compose.onNodeWithContentDescription("Abbrechen").performClick(); compose.waitForIdle()
        compose.onNodeWithText("Änderungen verwerfen?").assertExists(); assertTrue(shown("template-name"))
    }
    @Test fun theDeleteQuestionEndsWithItsSelection() {
        val all = listOf(EventCategory(id = 1, name = "Eins"), EventCategory(id = 2, name = "Zwei"), EventCategory(id = 3, name = "Drei"))
        val shown = mutableStateOf(state.copy(categories = all))
        compose.activityRule.scenario.onActivity { it.setContent { CategoryManager(shown.value, model) {} } }
        await { shown("category-1") }; hold("category-1"); compose.onNodeWithTag("category-2").performClick(); click("selection-delete"); assertTrue(shown("ask-text"))
        shown.value = shown.value.copy(loading = true, categories = emptyList()); compose.waitForIdle(); assertTrue(shown("ask-text"))
        shown.value = shown.value.copy(loading = false, categories = all.takeLast(1)); compose.waitForIdle(); assertFalse(shown("ask-text"))
        hold("category-3"); assertTrue(shown("selection-bar")); assertFalse(shown("ask-text"))
    }
}

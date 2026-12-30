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
        runBlocking { val db = CalendarDatabase.get(compose.activity); db.notes().all().forEach { db.notes().delete(it.id) }; db.tasks().all().forEach { db.tasks().delete(it.id) }; db.events().all().forEach { db.events().delete(it.id) }; db.categories().all().filter { it.name in listOf("Sammeln", "Probe") }.forEach { db.categories().delete(it.id) }; db.trash().clear() }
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
    @Test fun openSubtasksStayOpenAfterLeavingAndRestarting() {
        listOf("Umzug", "Garten").forEach { model.saveTask(CalendarTask(title = it, steps = listOf(NoteItem("a", "Kisten")))); settled { state.tasks.any { task -> task.title == it } } }
        model.saveTask(CalendarTask(title = "Leer")); settled { state.tasks.size == 3 }
        val open = task("Umzug").id; val closed = task("Garten").id; val empty = task("Leer").id
        OpenTasks(compose.activity)[open] = true
        click("nav-tasks"); await { !gone("task-step-$open-a") }; assertTrue(gone("task-step-$closed-a"))
        compose.onNodeWithTag("task-steps-$open").performClick(); compose.onNodeWithTag("task-steps-$closed").performClick(); compose.waitForIdle()
        assertEquals(listOf(closed), OpenTasks(compose.activity).all())
        click("nav-calendar"); click("nav-tasks"); await { !gone("task-step-$closed-a") }; assertTrue(gone("task-step-$open-a"))
        click("task-more-$empty"); click("task-add-step"); compose.waitForIdle()
        assertEquals(listOf(closed), OpenTasks(compose.activity).all())
        compose.onNodeWithTag("task-step-new-$empty").performTextInput("Neu"); click("task-step-add-$empty"); settled { task("Leer").steps.size == 1 }
        await { OpenTasks(compose.activity).all() == listOf(closed, empty) }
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
    private fun events(vararg events: Event): List<Event> { val db = CalendarDatabase.get(compose.activity); val ids = runBlocking { events.map { db.events().insert(it) } }; settled { ids.all { id -> state.events.any { it.id == id } } }; return ids.map { id -> state.events.single { it.id == id } } }
    private fun key(event: Event, day: LocalDate = LocalDate.now()) = EventEngine.occurrences(listOf(event), day, day.plusDays(1)).first().key
    @Test fun severalEventsAreMarkedMovedAndDeletedWithoutTouchingTheRestOfASeries() {
        val today = LocalDate.now()
        val (one, two, series) = events(Event(title = "Zahnarzt", start = today.atTime(9, 0).toString(), end = today.atTime(10, 0).toString()), Event(title = "Friseur", start = today.atTime(11, 0).toString(), end = today.atTime(12, 0).toString()),
            Event(title = "Training", start = today.atTime(18, 0).toString(), end = today.atTime(19, 0).toString(), repeat = Repeat.DAILY, until = today.plusDays(4).toString()))
        val work = runBlocking { CalendarDatabase.get(compose.activity).categories().insert(EventCategory(name = "Sammeln")) }; settled { state.categories.any { it.id == work } }
        click("nav-calendar"); click("nav-agenda"); await { !gone("occurrence-${key(one)}") }
        hold("occurrence-${key(one)}"); compose.onNodeWithTag("occurrence-${key(series)}").performClick(); compose.onNodeWithText("2 ausgewählt").assertExists(); assertTrue(gone("nav-create"))
        click("selection-date"); click("selection-date-1")
        settled { state.events.single { it.id == one.id }.start == today.plusDays(1).atTime(9, 0).toString() && state.exceptions.singleOrNull { it.eventId == series.id }?.replacement?.start == today.plusDays(1).atTime(18, 0).toString() }
        undo(); settled { state.events.single { it.id == one.id } == one && state.exceptions.none { it.eventId == series.id } }
        hold("occurrence-${key(one)}"); compose.onNodeWithTag("occurrence-${key(two)}").performClick(); click("selection-category"); click("selection-category-1"); settled { state.events.count { it.categoryId == work } == 2 }
        hold("occurrence-${key(one)}"); compose.onNodeWithTag("occurrence-${key(series)}").performClick(); click("selection-delete")
        compose.onNodeWithTag("ask-text").assertTextContains("Von Serien verschwinden nur die markierten Termine.", substring = true); click("delete-confirm")
        settled { state.events.none { it.id == one.id } && state.events.any { it.id == series.id } && state.exceptions.single { it.eventId == series.id }.replacement == null }
        undo(); settled { state.events.any { it.id == one.id } && state.exceptions.none { it.eventId == series.id } }
        hold("occurrence-${key(two)}"); click("nav-calendar".takeIf { !gone(it) } ?: "selection-close"); assertTrue(gone("selection-bar"))
    }
    @Test fun aMarkedDateOfASeriesChangesAloneAndKeepsItsCalendarStraight() {
        val today = LocalDate.now(); val db = CalendarDatabase.get(compose.activity)
        val club = runBlocking { db.calendars().insert(UserCalendar(name = "Verein", color = 0xFF4C8BF5)) }
        val sport = runBlocking { db.categories().insert(EventCategory(name = "Sammeln")) }; settled { state.calendars.any { it.id == club } && state.categories.any { it.id == sport } }
        val series = events(Event(title = "Training", start = today.atTime(18, 0).toString(), end = today.atTime(19, 0).toString(), repeat = Repeat.DAILY, until = today.plusDays(4).toString())).single()
        fun chosen() = EventEngine.occurrences(state.events, today, today.plusDays(1), exceptions = state.exceptions).filter { it.event.id == series.id }
        fun changes() = runBlocking { db.exceptions().forEvent(series.id) }
        model.changeOccurrences(chosen(), "%1\$s geändert") { it.copy(categoryId = sport) }; settled { changes().size == 1 && state.exceptions.any { it.eventId == series.id } }
        assertEquals(series, state.events.single { it.id == series.id }); assertEquals(sport, changes().single().replacement!!.categoryId)
        model.changeOccurrences(chosen(), "%1\$s geändert") { it.copy(calendarId = club) }; settled { changes().single().calendarId == club && state.exceptions.any { it.calendarId == club } }
        assertEquals(club, changes().single().replacement!!.calendarId); assertEquals(sport, changes().single().replacement!!.categoryId)
        undo(); settled { changes().single().let { it.calendarId == 1L && it.replacement!!.calendarId == 1L } && state.exceptions.none { it.calendarId == club } }
        model.changeOccurrences(chosen(), "%1\$s geändert") { it.copy(calendarId = club) }; settled { changes().single().calendarId == club }
        runBlocking { CalendarRepository(db).removeAndMove(club, 1L) }
        assertTrue(changes().all { it.calendarId == 1L && it.replacement!!.calendarId == 1L }); assertTrue(runBlocking { db.calendars().all() }.none { it.id == club })
        runBlocking {
            val json = CalendarFiles.backup(db.events().all(), db.calendars().all(), db.exceptions().all(), categories = db.categories().all())
            val restored = androidx.room.Room.inMemoryDatabaseBuilder(compose.activity, CalendarDatabase::class.java).addCallback(CalendarDatabase.defaultsCallback).allowMainThreadQueries().build()
            try {
                CalendarRepository(restored).import(CalendarFiles.readCalendarBackup(json))
                assertEquals("Training", restored.events().all().single().title); assertEquals(today.atTime(18, 0).toString(), restored.exceptions().all().single().originalStart); assertNotNull(restored.exceptions().all().single().replacement!!.categoryId)
            } finally { restored.close() }
        }
    }
    @Test fun notesHiddenByTheSearchAreNotDeleted() {
        listOf("Einkauf", "Urlaub").forEachIndexed { index, title -> model.saveNote(CalendarNote(title = title)); settled { state.notes.size == index + 1 } }
        fun note(title: String) = state.notes.single { it.title == title }
        click("nav-notes"); hold("note-${note("Einkauf").id}"); compose.onNodeWithTag("note-${note("Urlaub").id}").performClick(); compose.onNodeWithText("2 ausgewählt").assertExists()
        model.changeNotes(listOf(note("Einkauf").id), "%1\$s archiviert") { it.copy(archived = true) }; settled { note("Einkauf").archived }; await { compose.onAllNodesWithText("1 ausgewählt").fetchSemanticsNodes().isNotEmpty() }
        click("selection-delete"); settled { state.notes.map { it.title } == listOf("Einkauf") }
    }
    @Test fun aLongPressWorksInTheDayListToo() {
        val today = LocalDate.now(); model.settings(state.settings.copy(dayGrid = false, dayStart = 9)); settled { !state.settings.dayGrid }
        val event = events(Event(title = "Zahnarzt", start = today.atStartOfDay().toString(), end = today.plusDays(1).atStartOfDay().toString(), allDay = true)).single()
        click("nav-calendar"); click("view-DAY"); compose.waitForIdle(); compose.onNode(hasScrollToIndexAction()).performScrollToIndex(0); await { !gone("occurrence-${key(event)}") }
        hold("occurrence-${key(event)}"); compose.onNodeWithText("1 ausgewählt").assertExists(); compose.onNodeWithTag("selection-delete").assertIsEnabled()
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }; await { gone("selection-bar") }
        hold("occurrence-${key(event)}"); click("selection-delete"); settled { state.events.none { it.id == event.id } }
    }
    @Test fun hiddenEntriesLeaveTheSelection() {
        tasks(CalendarTask(title = "Milch"), CalendarTask(title = "Brot"))
        hold("task-${task("Milch").id}"); compose.onNodeWithTag("task-${task("Brot").id}").performClick(); compose.onNodeWithText("2 ausgewählt").assertExists()
        model.changeTasks(listOf(task("Milch").id), "%1\$s erledigt") { it.finish(LocalDate.now()) }; settled { task("Milch").completed }; await { compose.onAllNodesWithText("1 ausgewählt").fetchSemanticsNodes().isNotEmpty() }
        click("selection-delete"); settled { state.tasks.map { it.title } == listOf("Milch") }
    }
    @Test fun severalNotesTakeTheColourOfTheFirst() {
        model.saveNote(CalendarNote(title = "Lila", color = gimbo(0))); settled { state.notes.size == 1 }; model.saveNote(CalendarNote(title = "Grün", color = gimbo(3))); settled { state.notes.size == 2 }
        click("nav-notes"); hold("note-${state.notes.single { it.title == "Lila" }.id}"); compose.onNodeWithTag("note-${state.notes.single { it.title == "Grün" }.id}").performClick()
        click("selection-color"); await { !gone("color-done") }; val first = state.notes.first().color; val other = state.notes.last().color; assertNotEquals(first, other)
        click("color-done"); assertEquals(2, state.notes.map { it.color }.distinct().size)
        await { gone("color-sheet") }; click("selection-color"); await { !gone("color-done") }
        compose.onNodeWithTag("color-palette").onChildAt(de.luma.calendar.ui.gimboPalette.indexOf(first)).performSemanticsAction(SemanticsActions.OnClick) { it() }; click("color-done"); settled { state.notes.all { it.color == first } }
    }
    private fun gimbo(index: Int) = de.luma.calendar.ui.gimboPalette[index]
    @Test fun deletingAnOpenNoteWithNewTextAsksFirst() {
        model.saveNote(CalendarNote(title = "Entwurf", body = "alt")); settled { state.notes.size == 1 }; val id = state.notes.single().id
        click("nav-notes"); compose.onNodeWithTag("note-$id").performClick(); await { compose.onAllNodes(hasSetTextAction() and hasText("alt")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(hasSetTextAction() and hasText("alt")).performTextReplacement("viel neuer Text")
        click("note-more"); click("note-delete"); compose.onNodeWithTag("ask-text").assertTextContains("Nicht gespeicherte Änderungen gehen verloren.", substring = true); assertEquals(1, state.notes.size)
        click("delete-confirm"); settled { state.notes.isEmpty() }
    }
    @Test fun categoriesTemplatesAndShiftPlansComeBackAfterDeleting() {
        val db = CalendarDatabase.get(compose.activity); val category = runBlocking { db.categories().insert(EventCategory(name = "Probe")) }
        val event = events(Event(title = "Mit Kategorie", start = "2027-01-05T09:00", end = "2027-01-05T10:00", categoryId = category)).single()
        model.saveTemplate(EventTemplate(name = "Muster", event = event.copy(id = 0))); settled { state.templates.size == 1 }
        model.removeCategories(listOf(category)); settled { state.categories.none { it.id == category } && state.events.single().categoryId == null && state.templates.single().event.categoryId == null }
        undo(); settled { state.categories.any { it.id == category } && state.events.single() == event && state.templates.single().event.categoryId == category }
        val template = state.templates.single(); model.deleteTemplates(listOf(template.id)); settled { state.templates.isEmpty() }; undo(); settled { state.templates == listOf(template) }
        val plan = ShiftPresets.types.values.take(2).let { types -> ShiftPlan(id = 1, name = "Früh", types = types, cycle = types.map { it.id }, anchor = "2027-01-01") }
        model.saveShiftPlan(plan, new = true); settled { state.shifts.size == 1 }; val saved = state.shifts.single(); model.removeShiftPlan(saved.id); settled { state.shifts.isEmpty() }; undo(); settled { state.shifts == listOf(saved) }
        model.removeShiftPlan(saved.id); settled { state.shifts.isEmpty() }; model.deleteTemplates(listOf(template.id)); settled { state.templates.isEmpty() }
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

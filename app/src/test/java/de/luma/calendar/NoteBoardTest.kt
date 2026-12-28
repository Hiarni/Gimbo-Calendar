package de.luma.calendar

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import de.luma.calendar.data.*
import de.luma.calendar.model.*
import de.luma.calendar.reminders.ExtraReminderScheduler
import de.luma.calendar.ui.weekMoveDay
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
class NoteBoardTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val model get() = ViewModelProvider(compose.activity)[CalendarViewModel::class.java]
    private fun await(block: () -> Boolean) { compose.waitUntil(10000) { Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); compose.waitForIdle(); block() } }
    @Before fun ready() { await { !model.state.value.loading && model.state.value.holidaysLoaded && !model.state.value.sourcesLoading } }
    @After fun cleanup() {
        await { !model.state.value.busy }
        (compose.activity.application as CalendarApplication).scope.cancel()
        runBlocking { val db = CalendarDatabase.get(compose.activity); db.notes().all().forEach { db.notes().delete(it.id) }; db.tasks().all().forEach { db.tasks().delete(it.id) } }
        SettingsStore(compose.activity).write(AppSettings())
    }
    private fun add(vararg titles: String) { titles.forEach { title -> val count = model.state.value.notes.size; model.saveNote(CalendarNote(title = title, body = "Zeile")); await { model.state.value.notes.size == count + 1 && !model.state.value.busy } } }
    private fun order() = NoteOrder.sort(model.state.value.notes, model.state.value.settings.noteSort).map { it.title }
    private fun id(title: String) = model.state.value.notes.single { it.title == title }.id
    private fun drag(from: SemanticsNodeInteraction, to: SemanticsNodeInteraction, hold: Boolean = true) {
        val distance = to.fetchSemanticsNode().boundsInRoot.center - from.fetchSemanticsNode().boundsInRoot.center
        from.performTouchInput { down(center) }
        if (hold) compose.mainClock.advanceTimeBy(800)
        repeat(20) { from.performTouchInput { moveBy(distance * (1.1f / 20)) }; compose.waitForIdle() }
        from.performTouchInput { up() }
        compose.waitForIdle()
    }

    @Test fun notesAreMovedWithTheFingerInListAndGridAndStayThere() {
        add("C", "B", "A"); assertEquals(listOf("A", "B", "C"), order())
        compose.onNodeWithTag("nav-notes").performClick()
        drag(compose.onNodeWithTag("note-${id("A")}"), compose.onNodeWithTag("note-${id("C")}"))
        await { !model.state.value.busy && order() == listOf("B", "C", "A") }
        compose.onNodeWithTag("note-editor").assertDoesNotExist()
        val changed = model.state.value.notes.single { it.title == "A" }.let { it.updatedAt == it.createdAt || it.updatedAt - it.createdAt < 1000 }
        assertTrue(changed)
        add("Neu"); assertEquals(listOf("Neu", "B", "C", "A"), order())
        compose.onNodeWithTag("notes-view").performClick(); compose.onNodeWithTag("notes-view-2").performClick(); await { model.state.value.settings.notesGrid }
        drag(compose.onNodeWithTag("note-${id("A")}"), compose.onNodeWithTag("note-${id("Neu")}"))
        await { !model.state.value.busy && order().first() == "A" }
        model.saveNote(model.state.value.notes.single { it.title == "C" }.copy(title = "C2")); await { "C2" in order() && !model.state.value.busy }
        assertEquals("A", order().first())
    }
    @Test fun aLongPressWithoutMovingSelectsInsteadOfOpening() {
        add("Eins", "Zwei"); compose.onNodeWithTag("nav-notes").performClick()
        compose.onNodeWithTag("note-${id("Eins")}").performTouchInput { longClick() }; compose.waitForIdle()
        compose.onNodeWithTag("note-editor").assertDoesNotExist()
        compose.onNodeWithTag("selection-bar").assertExists(); compose.onNodeWithTag("nav-notes").assertDoesNotExist()
        compose.onNodeWithTag("note-${id("Zwei")}").performClick(); compose.onNodeWithTag("note-editor").assertDoesNotExist()
        compose.onNodeWithTag("selection-size").performClick(); compose.onNodeWithTag("selection-size-3").performClick()
        await { !model.state.value.busy && model.state.value.notes.all { it.size == NoteSize.WIDE } }
        compose.onNodeWithTag("selection-bar").assertDoesNotExist(); compose.onNodeWithTag("nav-notes").assertExists()
    }
    @Test fun draggingInAnotherSortTurnsThatOrderIntoTheOwnOne() {
        add("Birne", "Apfel", "Dattel", "Clementine"); compose.onNodeWithTag("nav-notes").performClick()
        compose.onNodeWithTag("notes-sort").performClick(); compose.onNodeWithTag("notes-sort-TITLE").performClick()
        await { order() == listOf("Apfel", "Birne", "Clementine", "Dattel") }
        compose.onNodeWithTag("note-${id("Dattel")}").fetchSemanticsNode().config[SemanticsActions.CustomActions].first { it.label == "Nach oben" }.action()
        await { !model.state.value.busy && model.state.value.settings.noteSort == NoteSort.MANUAL && order() == listOf("Apfel", "Birne", "Dattel", "Clementine") }
    }
    @Test fun checklistPointsAreDraggedAtTheirHandle() {
        val points = listOf("Eins", "Zwei", "Drei").map { NoteItem(text = it) }
        model.saveNote(CalendarNote(title = "Liste", kind = NoteKind.CHECKLIST, items = points)); await { model.state.value.notes.size == 1 && !model.state.value.busy }
        compose.onNodeWithTag("nav-notes").performClick(); compose.onNodeWithTag("note-${id("Liste")}").performTouchInput { click(Offset(60f, 24f)) }
        await { compose.onAllNodesWithTag("note-editor").fetchSemanticsNodes().isNotEmpty() }
        drag(compose.onNodeWithTag("note-drag-${points[0].id}"), compose.onNodeWithTag("note-drag-${points[2].id}"), hold = false)
        compose.onNodeWithText("Speichern").performClick()
        await { !model.state.value.busy && model.state.value.notes.single().items.map { it.text } == listOf("Zwei", "Drei", "Eins") }
    }
    @Test fun editorPinsColoursAndShowsTheLastChange() {
        add("Farbe"); compose.onNodeWithTag("nav-notes").performClick(); compose.onNodeWithTag("note-${id("Farbe")}").performClick()
        await { compose.onAllNodesWithTag("note-editor").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("note-pin").performClick(); compose.onNodeWithTag("note-palette").performClick()
        compose.onNodeWithContentDescription("Farbe #FFD66A").performScrollTo().performClick()
        compose.onNodeWithTag("note-more").performClick(); compose.onNodeWithText("Letzte Änderung", substring = true).assertExists(); compose.onNodeWithTag("note-calendar").performClick(); compose.onNodeWithText("Schließen").performClick()
        compose.onNodeWithText("Speichern").performClick()
        await { !model.state.value.busy && model.state.value.notes.single().let { it.pinned && it.color == 0xFFFFD66A } }
    }
    @Test fun notesAndTasksAreSeparatePagesWithTheirOwnSearch() {
        add("Einkauf"); listOf("Rechnung", "Paket").forEach { title -> val count = model.state.value.tasks.size; model.saveTask(CalendarTask(title = title)); await { model.state.value.tasks.size == count + 1 && !model.state.value.busy } }
        compose.onNodeWithTag("nav-notes").performClick()
        compose.onNodeWithTag("note-${id("Einkauf")}").assertExists(); compose.onNodeWithTag("notebook-add").assertExists(); compose.onNodeWithTag("task-add").assertDoesNotExist()
        compose.onNodeWithTag("nav-tasks").performClick()
        compose.onNodeWithTag("notebook-add").assertDoesNotExist(); compose.onNodeWithTag("task-add").assertExists()
        compose.onNodeWithTag("tasks-search-open").performClick(); compose.onNodeWithTag("tasks-search").performTextInput("rech"); compose.waitForIdle()
        fun task(title: String) = compose.onNodeWithTag("task-${model.state.value.tasks.single { it.title == title }.id}")
        task("Rechnung").assertExists(); task("Paket").assertDoesNotExist()
        compose.onNodeWithTag("tasks-search-open").performClick(); compose.waitForIdle(); task("Paket").assertExists()
    }
    @Test fun editorKeepsTheReminderInTheMenuAndShowsItUnderTheTitle() {
        add("Reise"); compose.onNodeWithTag("nav-notes").performClick(); compose.onNodeWithTag("note-${id("Reise")}").performClick()
        await { compose.onAllNodesWithTag("note-editor").fetchSemanticsNodes().isNotEmpty() }
        listOf("note-reminder", "note-lock", "note-labels", "note-calendar", "note-picture-add", "note-convert").forEach { compose.onNodeWithTag(it).assertDoesNotExist() }
        compose.onNodeWithTag("note-more").performClick()
        listOf("note-reminder", "note-lock", "note-labels", "note-calendar", "note-picture-add", "note-convert").forEach { compose.onNodeWithTag(it).assertExists() }
        compose.onNodeWithTag("note-labels").performClick(); compose.onNodeWithTag("note-labels-field").performTextInput("Urlaub"); compose.onNodeWithTag("note-labels-done").performClick()
        compose.onNodeWithText("Urlaub").assertExists(); compose.onNodeWithText("Speichern").performClick()
        await { !model.state.value.busy && model.state.value.notes.single().labels == listOf("Urlaub") }
    }
    @Test fun leavingWithChangesOffersToSave() {
        add("Alt"); compose.onNodeWithTag("nav-notes").performClick(); compose.onNodeWithTag("note-${id("Alt")}").performClick()
        await { compose.onAllNodesWithTag("note-editor").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("note-title").performTextReplacement("Neu")
        compose.onAllNodesWithContentDescription("Zurück").onLast().performClick()
        compose.onNodeWithTag("discard-save").performClick()
        await { !model.state.value.busy && order() == listOf("Neu") }
        compose.onNodeWithTag("note-editor").assertDoesNotExist()
    }
    @Test fun tasksOfOneDayCanBeReordered() {
        listOf("Eins", "Zwei", "Drei").forEach { title -> val count = model.state.value.tasks.size; model.saveTask(CalendarTask(title = title)); await { model.state.value.tasks.size == count + 1 && !model.state.value.busy } }
        fun task(title: String) = model.state.value.tasks.single { it.title == title }
        compose.onNodeWithTag("nav-tasks").performClick()
        drag(compose.onNodeWithTag("task-${task("Eins").id}"), compose.onNodeWithTag("task-${task("Drei").id}"))
        await { !model.state.value.busy && TaskGroups.group(model.state.value.tasks, LocalDate.now()).values.flatten().map { it.title } == listOf("Zwei", "Drei", "Eins") }
        model.saveTask(CalendarTask(title = "Vier")); await { model.state.value.tasks.size == 4 && !model.state.value.busy }
        assertEquals("Vier", TaskGroups.group(model.state.value.tasks, LocalDate.now()).values.flatten().last().title)
        compose.onNodeWithTag("task-${task("Zwei").id}").performTouchInput { longClick() }; compose.waitForIdle()
        compose.onNodeWithTag("selection-bar").assertExists()
    }
    @Test fun noteRemindersRingOnceAndFollowTheNote(): Unit = runBlocking {
        val context = compose.activity.applicationContext; val db = CalendarDatabase.get(context)
        Shadows.shadowOf(context as android.app.Application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val zone = ZoneId.systemDefault(); val soon = LocalDateTime.now().plusHours(3).withSecond(0).withNano(0)
        val id = db.notes().insert(CalendarNote(title = "", body = "Milch\nBrot", reminder = soon.toString()))
        ExtraReminderScheduler.rebuild(context)
        fun alarms() = Shadows.shadowOf(context.getSystemService(android.app.AlarmManager::class.java)).scheduledAlarms.mapNotNull { it.operation }.map { Shadows.shadowOf(it).savedIntent }.filter { it.getStringExtra("kind") == "note" }
        assertEquals(listOf(id), alarms().map { it.getLongExtra("id", 0) })
        val past = LocalDateTime.now().minusMinutes(2).withSecond(0).withNano(0)
        db.notes().update(db.notes().find(id)!!.copy(reminder = past.toString()))
        val notifications = Shadows.shadowOf(context.getSystemService(android.app.NotificationManager::class.java))
        ExtraReminderScheduler.notify(context, "note", id, soon.atZone(zone).toInstant(), null)
        assertNull(notifications.getNotification(ExtraReminderScheduler.identity("note", id), 1))
        ExtraReminderScheduler.notify(context, "note", id, past.atZone(zone).toInstant(), null)
        val shown = notifications.getNotification(ExtraReminderScheduler.identity("note", id), 1)
        assertEquals("Milch", shown.extras.getCharSequence("android.title").toString()); assertEquals("Brot", shown.extras.getCharSequence("android.text").toString())
        assertEquals(id, Shadows.shadowOf(shown.contentIntent).savedIntent.getLongExtra("noteId", 0))
        db.notes().update(db.notes().find(id)!!.copy(archived = true)); ExtraReminderScheduler.rebuild(context)
        assertTrue(alarms().isEmpty()); assertNull(notifications.getNotification(ExtraReminderScheduler.identity("note", id), 1))
    }
    @Test fun arrangingAFilteredListKeepsTheHiddenOnesInPlace() {
        assertEquals(listOf(5, 2, 1, 4, 3), NoteOrder.arrange(listOf(1, 2, 3, 4, 5), listOf(5, 1, 3)))
        assertEquals(listOf(2, 3, 1), NoteOrder.move(listOf(1, 2, 3), 1, 3)); assertEquals(listOf(3, 1, 2), NoteOrder.move(listOf(1, 2, 3), 3, 1))
        val days = (0L..6L).map { LocalDate.of(2026, 12, 21).plusDays(it) }
        assertEquals(days[4], weekMoveDay(days, days[2], 1.6f)); assertEquals(days[0], weekMoveDay(days, days[1], -5f)); assertEquals(days[3], weekMoveDay(days, days[3], .4f))
    }

    @Test fun aDragBackToTheStartDoesNotBlockTheArchive() {
        add("A", "B", "X", "Y")
        listOf("X", "Y").forEach { title -> model.saveNote(model.state.value.notes.single { it.title == title }.copy(archived = true)); await { model.state.value.notes.single { it.title == title }.archived && !model.state.value.busy } }
        compose.onNodeWithTag("nav-notes").performClick()
        fun shown() = order().filter { it in setOf("A", "B") }
        drag(compose.onNodeWithTag("note-${id("B")}"), compose.onNodeWithTag("note-${id("A")}")); await { !model.state.value.busy && shown() == listOf("A", "B") }
        val first = compose.onNodeWithTag("note-${id("A")}")
        val distance = compose.onNodeWithTag("note-${id("B")}").fetchSemanticsNode().boundsInRoot.center - first.fetchSemanticsNode().boundsInRoot.center
        first.performTouchInput { down(center) }; compose.mainClock.advanceTimeBy(800)
        listOf(1f, -1f).forEach { way -> repeat(20) { first.performTouchInput { moveBy(distance * (way * 1.1f / 20)) }; compose.waitForIdle() } }
        first.performTouchInput { up() }; compose.waitForIdle(); await { !model.state.value.busy }
        assertEquals(listOf("A", "B"), shown())
        compose.onNodeWithText("Archiv").performClick(); compose.waitForIdle()
        val before = order().filter { it in setOf("X", "Y") }
        drag(compose.onNodeWithTag("note-${id(before[0])}"), compose.onNodeWithTag("note-${id(before[1])}"))
        await { !model.state.value.busy && order().filter { it in setOf("X", "Y") } == before.reversed() }
    }
}

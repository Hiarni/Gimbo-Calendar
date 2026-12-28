package de.luma.calendar

import android.content.Intent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import de.luma.calendar.data.CalendarDatabase
import de.luma.calendar.model.*
import de.luma.calendar.widget.CalendarWidgets
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.*
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = CalendarApplication::class, qualifiers = "de-rDE")
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AuditRound5UiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val model get() = ViewModelProvider(compose.activity)[CalendarViewModel::class.java]
    private fun await(block: () -> Boolean) { compose.waitUntil(10000) { Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); compose.waitForIdle(); block() } }
    private fun exists(matcher: SemanticsMatcher) = compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()
    @Before fun ready() { await { !model.state.value.loading && model.state.value.holidaysLoaded && !model.state.value.sourcesLoading } }
    @After fun cleanup() {
        started?.let { compose.runOnUiThread { compose.activity.intent = it } }
        de.luma.calendar.data.SubscriptionLinks.pending.value = null
        (compose.activity.application as CalendarApplication).scope.cancel()
        runBlocking { val db = CalendarDatabase.get(compose.activity); db.notes().all().forEach { db.notes().delete(it.id) } }
    }
    private var started: Intent? = null
    private fun deliver(intent: Intent) = compose.runOnUiThread { if (started == null) started = compose.activity.intent; MainActivity::class.java.getDeclaredMethod("onNewIntent", Intent::class.java).apply { isAccessible = true }.invoke(compose.activity, intent) }
    private fun openNote(id: Long) = deliver(Shadows.shadowOf(CalendarWidgets.open(compose.activity, LocalDate.now(), page = "tasks", noteId = id)).savedIntent)

    private fun newNote() = deliver(Intent(compose.activity, MainActivity::class.java).putExtra("note", true))
    @Test fun aNoteDraftSurvivesTheTripThroughTheTasksWidgetAndIsAskedFor() {
        newNote(); await { exists(hasText("Inhalt")) }
        compose.onNodeWithText("Inhalt").performTextInput("Entwurf")
        deliver(Intent(compose.activity, MainActivity::class.java).putExtra("page", "tasks")); await { exists(hasTestTag("tasks-page")) }
        newNote(); await { exists(hasText("Änderungen verwerfen?")) }
        compose.onNodeWithText("Verwerfen").performClick()
        await { !exists(hasText("Änderungen verwerfen?")) }
    }
    @Test fun theIphoneGuideOpensAndLeadsToTheSubscriptions() {
        compose.onAllNodesWithTag("nav-settings").onFirst().performClick()
        await { exists(hasTestTag("settings-group-connect")) || runCatching { compose.onAllNodes(hasScrollToIndexAction()).onFirst().performScrollToNode(hasTestTag("settings-group-connect")) }.isSuccess }
        compose.onNodeWithTag("settings-group-connect").performScrollTo().performClick(); await { exists(hasText("Gemeinsam planen")) }
        compose.onNodeWithText("Gemeinsam planen").performScrollTo().performClick(); await { exists(hasTestTag("shared-calendars")) }
        compose.onNodeWithTag("shared-calendars").performScrollToNode(hasTestTag("iphone-guide"))
        Assert.assertFalse(exists(hasTestTag("iphone-subscribe")))
        compose.onNodeWithTag("iphone-guide").performClick(); await { exists(hasTestTag("iphone-subscribe")) }
        compose.onNodeWithTag("iphone-subscribe").performScrollTo()
        compose.onNodeWithTag("iphone-subscribe").performClick(); await { !exists(hasTestTag("shared-calendars")) && exists(hasText("Kalender abonnieren")) }
    }
    @Test fun aTickFromTheWidgetShowsUpInAnUnchangedEditor() {
        model.saveNote(CalendarNote(title = "Einkauf", kind = NoteKind.CHECKLIST, items = listOf(NoteItem("a", "Milch")), calendarId = model.state.value.defaultCalendarId())); await { model.state.value.notes.size == 1 && !model.state.value.busy }
        val note = model.state.value.notes.single()
        openNote(note.id); await { exists(hasSetTextAction() and hasText("Milch")) }
        val ticks = hasAnyAncestor(isDialog()) and isToggleable() and isOn()
        val before = compose.onAllNodes(ticks).fetchSemanticsNodes().size
        runBlocking { CalendarWidgets.checkItem(compose.activity, note.id, "a", true) }
        await { compose.onAllNodes(ticks).fetchSemanticsNodes().size == before + 1 }
    }
    @Test fun aTickFromTheWidgetReachesAChangedEditorAndSurvivesSaving() {
        model.saveNote(CalendarNote(title = "Einkauf", kind = NoteKind.CHECKLIST, items = listOf(NoteItem("a", "Milch"), NoteItem("b", "Brot")), calendarId = model.state.value.defaultCalendarId())); await { model.state.value.notes.size == 1 && !model.state.value.busy }
        val note = model.state.value.notes.single()
        openNote(note.id); await { exists(hasTestTag("note-title")) }
        compose.onNodeWithTag("note-title").performTextReplacement("Einkauf Samstag")
        val ticks = hasAnyAncestor(isDialog()) and isToggleable() and isOn()
        val before = compose.onAllNodes(ticks).fetchSemanticsNodes().size
        runBlocking { CalendarWidgets.checkItem(compose.activity, note.id, "a", true) }
        await { compose.onAllNodes(ticks).fetchSemanticsNodes().size == before + 1 }
        compose.onNodeWithTag("note-title").assertTextContains("Einkauf Samstag")
        compose.onNodeWithText("Speichern").performClick(); await { !exists(hasTestTag("note-title")) && !model.state.value.busy && model.state.value.notes.single().title != "Einkauf" }
        val saved = model.state.value.notes.single()
        Assert.assertEquals("Einkauf Samstag", saved.title); Assert.assertEquals(listOf(true, false), saved.items.map { it.checked })
    }
    @Test fun plusInTheTasksWidgetKeepsAnOpenDraftAndOtherwiseStartsEmpty() {
        val db = CalendarDatabase.get(compose.activity)
        runBlocking { db.tasks().all().forEach { db.tasks().delete(it.id) }; db.tasks().insert(CalendarTask(title = "Reifen")) }
        fun plus() = deliver(Intent(compose.activity, MainActivity::class.java).putExtra("page", "tasks").putExtra("newTask", true))
        deliver(Intent(compose.activity, MainActivity::class.java).putExtra("page", "tasks")); await { exists(hasText("Reifen")) }
        compose.onNodeWithText("Reifen").performClick(); await { exists(hasText("Aufgabe bearbeiten")) }
        compose.onNode(hasSetTextAction() and hasText("Reifen")).performTextInput("Neue ")
        plus(); compose.waitForIdle()
        Assert.assertTrue(exists(hasText("Aufgabe bearbeiten")))
        compose.onNodeWithText("Speichern").performClick()
        await { runBlocking { db.tasks().all().single().title.length } > 6 && !exists(hasText("Aufgabe bearbeiten")) }
        compose.onNode(hasText("Reifen", substring = true)).performClick(); await { exists(hasText("Aufgabe bearbeiten")) }
        plus(); await { !exists(hasText("Aufgabe bearbeiten")) && exists(hasText("Speichern")) }
        Assert.assertFalse(exists(hasSetTextAction() and hasText("Reifen", substring = true) and hasAnyAncestor(isDialog())))
        runBlocking { db.tasks().all().forEach { db.tasks().delete(it.id) } }
    }
    @Test fun widgetNoteTapAsksBeforeReplacingAnUnsavedNote() {
        val calendar = model.state.value.defaultCalendarId()
        model.saveNote(CalendarNote(title = "Erste Notiz", calendarId = calendar)); await { model.state.value.notes.size == 1 && !model.state.value.busy }
        model.saveNote(CalendarNote(title = "Zweite Notiz", calendarId = calendar)); await { model.state.value.notes.size == 2 && !model.state.value.busy }
        val first = model.state.value.notes.single { it.title == "Erste Notiz" }; val second = model.state.value.notes.single { it.title == "Zweite Notiz" }
        openNote(first.id); await { exists(hasSetTextAction() and hasText("Erste Notiz")) }
        compose.onNodeWithText("Inhalt").performTextInput("Ungespeichert")
        openNote(second.id); await { exists(hasText("Änderungen verwerfen?")) }
        compose.onNodeWithText("Weiter bearbeiten").performClick()
        await { !exists(hasText("Änderungen verwerfen?")) }
        Assert.assertTrue(exists(hasSetTextAction() and hasText("Ungespeichert")))
        openNote(second.id); await { exists(hasText("Änderungen verwerfen?")) }
        compose.onNodeWithText("Verwerfen").performClick()
        await { exists(hasSetTextAction() and hasText("Zweite Notiz")) && !exists(hasSetTextAction() and hasText("Ungespeichert")) }
        compose.onAllNodesWithContentDescription("Zurück").onLast().performClick()
        await { !exists(hasSetTextAction() and hasText("Zweite Notiz")) }
    }

    @Test fun discardingANewNoteForAnotherNewNoteClearsTheEditor() {
        fun newNote() = deliver(Intent(compose.activity, MainActivity::class.java).putExtra("note", true))
        await { !model.state.value.loading }
        newNote(); await { exists(hasText("Inhalt")) }
        compose.onNodeWithText("Inhalt").performTextInput("Verworfen")
        newNote(); await { exists(hasText("Änderungen verwerfen?")) }
        compose.onNodeWithText("Verwerfen").performClick()
        await { !exists(hasText("Änderungen verwerfen?")) && exists(hasText("Inhalt")) }
        Assert.assertFalse(exists(hasSetTextAction() and hasText("Verworfen")))
    }

    @Test fun savingACategoryKeepsAnOpenShiftPlanDraft() {
        val before = model.state.value
        model.saveCategory(EventCategory(name = "Prüfkategorie"))
        await { model.state.value.categoryCompletion > before.categoryCompletion && !model.state.value.busy }
        Assert.assertEquals(before.shiftCompletion, model.state.value.shiftCompletion)
        model.saveShiftPlan(ShiftPresets.plan(1, ShiftPresets.models[0], LocalDate.now(), { it }, "Werk"))
        await { model.state.value.shiftCompletion > before.shiftCompletion && !model.state.value.busy }
        Assert.assertEquals(before.categoryCompletion + 1, model.state.value.categoryCompletion)
    }

    @Test fun longShiftPlanShowsItsBalanceAfterBackgroundCalculation() {
        model.saveShiftPlan(ShiftPresets.plan(1, ShiftPresets.models[0], LocalDate.of(2000, 1, 3), { it }, "Werk").copy(target = 160))
        await { model.state.value.shifts.size == 1 && !model.state.value.busy }
        compose.onNodeWithTag("nav-overview").performClick()
        await { exists(hasScrollToNodeAction()) }
        compose.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasTestTag("day-planner"))
        compose.onNodeWithTag("day-planner").onChildren().filter(hasClickAction() and !hasText("Kalender")).onFirst().performClick()
        await { exists(hasTestTag("shift-plan-1")) }
        await { exists(hasText("Saldo", substring = true)) }
    }

    @Test fun subscriptionDialogAsksBeforeDroppingATypedName() {
        de.luma.calendar.data.SubscriptionLinks.pending.value = "https://example.org/kalender.ics"
        await { exists(hasTestTag("subscription-name")) }
        compose.onNodeWithTag("subscription-name").performTextInput("Team")
        compose.runOnUiThread { (org.robolectric.shadows.ShadowDialog.getLatestDialog() as androidx.activity.ComponentDialog).onBackPressedDispatcher.onBackPressed() }
        await { exists(hasText("Änderungen verwerfen?")) }
        compose.onNodeWithText("Weiter bearbeiten").performClick()
        await { !exists(hasText("Änderungen verwerfen?")) && exists(hasSetTextAction() and hasText("Team")) }
        compose.onNodeWithText("Abbrechen").performClick()
        await { exists(hasText("Änderungen verwerfen?")) }
        compose.onNodeWithText("Verwerfen").performClick()
        await { !exists(hasTestTag("subscription-name")) }
    }
}

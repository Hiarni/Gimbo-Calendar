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

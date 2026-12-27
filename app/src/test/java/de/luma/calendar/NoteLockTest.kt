package de.luma.calendar

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import de.luma.calendar.data.*
import de.luma.calendar.integrations.NoteLock
import de.luma.calendar.model.*
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = CalendarApplication::class, qualifiers = "de-rDE-w411dp-h891dp")
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NoteLockTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val model get() = ViewModelProvider(compose.activity)[CalendarViewModel::class.java]
    private val state get() = model.state.value
    private val original = NoteLock.prompt
    private var asked = 0
    private var allow = false
    private fun await(block: () -> Boolean) { compose.waitUntil(20000) { Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); compose.waitForIdle(); block() } }
    private fun secure(value: Boolean) = Shadows.shadowOf(compose.activity.getSystemService(android.app.KeyguardManager::class.java)).setIsDeviceSecure(value)
    private fun shown(tag: String) = compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    @Before fun ready() { NoteLock.prompt = { _, _, _, success -> asked++; if (allow) success() }; await { !state.loading && state.holidaysLoaded && !state.sourcesLoading } }
    @After fun cleanup() {
        NoteLock.prompt = original; await { !state.busy }
        (compose.activity.application as CalendarApplication).scope.cancel()
        runBlocking { val db = CalendarDatabase.get(compose.activity); db.notes().all().forEach { db.notes().delete(it.id) } }
        SettingsStore(compose.activity).write(AppSettings())
    }

    @Test fun aLockedNoteOpensOnlyAfterTheScreenLockAndLocksAgainInTheBackground() {
        secure(true); model.saveNote(CalendarNote(title = "Bank", body = "PIN 4711", locked = true)); await { state.notes.size == 1 && !state.busy }
        val id = state.notes.single().id
        compose.onNodeWithTag("nav-notes").performClick()
        compose.onNodeWithText("Bank").assertExists(); compose.onNodeWithText("PIN 4711", substring = true).assertDoesNotExist()
        compose.onNodeWithTag("note-$id").performClick(); compose.waitForIdle()
        assertEquals(1, asked); assertFalse(shown("note-editor"))
        allow = true; compose.onNodeWithTag("note-$id").performClick(); await { shown("note-editor") }
        compose.onNodeWithTag("note-body").assertTextContains("PIN 4711")
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED); compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        await { shown("note-locked") }; assertFalse(shown("note-editor"))
        compose.onNodeWithTag("note-unlock").performClick(); await { shown("note-editor") }; assertEquals(3, asked)
        compose.onAllNodesWithContentDescription("Zurück").onLast().performClick(); compose.waitForIdle()
        assertNull(model.unlockedNote)
    }

    @Test fun convertingClosesWithTheLockAndKeepsAPlainTitle() {
        secure(true); allow = true
        model.saveNote(CalendarNote(kind = NoteKind.CHECKLIST, items = listOf(NoteItem("a", "Tresor")), locked = true)); await { state.notes.size == 1 && !state.busy }
        compose.onNodeWithTag("nav-notes").performClick(); compose.onNodeWithTag("note-${state.notes.single().id}").performClick(); await { shown("note-editor") }
        fun convert() { compose.onNodeWithTag("note-more").performClick(); compose.onNodeWithTag("note-transfer").performClick(); await { shown("transfer-confirm") } }
        convert()
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED); compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        await { shown("note-locked") }; assertFalse(shown("transfer-confirm"))
        compose.onNodeWithTag("note-unlock").performClick(); await { shown("note-editor") }; assertFalse(shown("transfer-confirm"))
        convert(); compose.onNodeWithTag("transfer-TASK").performClick(); compose.onNodeWithTag("transfer-confirm").performClick()
        await { !state.busy && state.tasks.size == 1 }; assertEquals("Checkliste", state.tasks.single().title)
        runBlocking { CalendarDatabase.get(compose.activity).tasks().all().forEach { CalendarDatabase.get(compose.activity).tasks().delete(it.id) } }
    }

    @Test fun aPickerThatStaysInFrontKeepsTheLock() {
        model.unlockNote(7); model.leaveForPicker(); model.leftApp(); assertEquals(7L, model.unlockedNote)
        model.pickerClosed(); model.leftApp(); assertNull(model.unlockedNote)
    }

    @Test @Config(sdk = [29]) fun theDevicePinOpensWithoutAFingerprint() {
        secure(true); var opened = 0
        val shadow = Shadows.shadowOf(compose.activity); while (shadow.nextStartedActivityForResult != null) Unit
        repeat(2) { round ->
            compose.runOnUiThread { assertTrue(NoteLock.credential(compose.activity, "Bank", "Notiz entsperren") { opened++ }) }
            val started = shadow.nextStartedActivityForResult
            compose.runOnUiThread { shadow.receiveResult(started.intent, if (round == 0) android.app.Activity.RESULT_CANCELED else android.app.Activity.RESULT_OK, null) }
            assertEquals(round, opened)
        }
        val registry = compose.activity.activityResultRegistry; val contract = androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
        compose.runOnUiThread {
            val old = registry.register("note-credential", contract) { opened += 10 }; old.launch(android.content.Intent("alt"))
            val code = shadow.nextStartedActivityForResult.requestCode
            android.os.Bundle().let { state -> registry.onSaveInstanceState(state); old.unregister(); registry.onRestoreInstanceState(state) }
            registry.dispatchResult(code, android.app.Activity.RESULT_OK, null)
            NoteLock.credential(compose.activity, "Zweite", "Notiz entsperren") { opened++ }
        }
        assertEquals("an old answer opens nothing", 1, opened)
        compose.runOnUiThread { shadow.receiveResult(shadow.nextStartedActivityForResult.intent, android.app.Activity.RESULT_OK, null) }
        assertEquals(2, opened)
    }

    @Test fun lockingNeedsAScreenLock() {
        secure(false); compose.onNodeWithTag("nav-notes").performClick(); compose.onNodeWithTag("notebook-add").performClick(); await { shown("note-editor") }
        compose.onNodeWithTag("note-title").performTextInput("Neu")
        compose.onNodeWithTag("note-more").performClick(); compose.onNodeWithTag("note-lock").performClick()
        compose.onNodeWithText("Displaysperre", substring = true).assertExists()
        secure(true); compose.onNodeWithTag("note-more").performClick(); compose.onNodeWithTag("note-lock").performClick(); compose.onNodeWithTag("note-lock-confirm").performClick()
        compose.onNodeWithTag("note-locked-fact").assertExists(); compose.onNodeWithText("Speichern").performClick()
        await { !state.busy && state.notes.singleOrNull()?.locked == true }
        assertEquals(0, asked)
    }

    @Test fun contentStaysOutOfPreviewsSearchAndTheTrash() {
        val note = CalendarNote(title = "", body = "Geheimnis", kind = NoteKind.CHECKLIST, items = listOf(NoteItem("a", "Tresor")), locked = true)
        assertEquals("" to "", note.preview()); assertEquals("Gesperrte Notiz", note.untitled)
        secure(true); model.saveNote(note.copy(title = "Titel")); await { state.notes.size == 1 && !state.busy }
        compose.onNodeWithTag("nav-notes").performClick(); compose.onNodeWithTag("notes-search-open").performClick(); compose.onNodeWithTag("notes-search").performTextInput("tresor"); compose.waitForIdle()
        compose.onNodeWithText("Keine passenden Notizen.").assertExists()
    }
}

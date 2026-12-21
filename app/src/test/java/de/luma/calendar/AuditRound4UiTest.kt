package de.luma.calendar

import android.content.Intent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import de.luma.calendar.data.*
import de.luma.calendar.model.*
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = CalendarApplication::class, qualifiers = "en-rGB")
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AuditRound4UiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private lateinit var scenarioIntent: Intent
    private val model get() = ViewModelProvider(compose.activity)[CalendarViewModel::class.java]
    private val db get() = CalendarDatabase.get(compose.activity)
    private fun await(test: () -> Boolean) { compose.waitUntil(15000) { Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); compose.waitForIdle(); test() } }
    private fun send(intent: Intent) { org.robolectric.util.ReflectionHelpers.callInstanceMethod<Void>(compose.activity, "onNewIntent", org.robolectric.util.ReflectionHelpers.ClassParameter.from(Intent::class.java, intent.setClass(compose.activity, MainActivity::class.java))); await { true } }
    @Before fun setup() {
        scenarioIntent = compose.activity.intent
        await { !model.state.value.loading && model.state.value.holidaysLoaded && !model.state.value.sourcesLoading }
        runBlocking { db.events().all().forEach { db.events().delete(it.id) } }
        await { model.state.value.events.isEmpty() }
    }
    @After fun cleanup() { if (::scenarioIntent.isInitialized) compose.activity.intent = scenarioIntent; (compose.activity.application as CalendarApplication).scope.coroutineContext[Job]?.cancel(); runBlocking { db.events().all().forEach { db.events().delete(it.id) } } }

    @Test fun openingAReminderAsksBeforeReplacingAnUnsavedDraft() {
        val day = LocalDate.now()
        val id = runBlocking { db.events().insert(Event(title = "Dentist", start = day.atTime(15, 0).toString(), end = day.atTime(16, 0).toString(), zone = java.time.ZoneId.systemDefault().id, calendarId = model.state.value.defaultCalendarId())) }
        await { model.state.value.events.any { it.id == id } }
        send(Intent().putExtra("add", true).putExtra("date", day.toString()))
        compose.onNode(hasSetTextAction() and hasText("Title")).performTextInput("Half typed")
        await { true }
        send(Intent().putExtra("eventId", id).putExtra("date", day.toString()))
        await { compose.onAllNodesWithText("Keep editing").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Keep editing").performClick()
        await { true }
        compose.onNodeWithText("Half typed").assertExists()
        compose.onNodeWithText("Duplicate").assertDoesNotExist()
    }

    @Test fun anOutOfRangeDateFromAnotherAppDoesNotCrash() {
        send(Intent().putExtra("date", "+999999999-01-01"))
        await { true }
        compose.onNodeWithTag("go-today").assertExists()
        send(Intent().putExtra("date", "-999999999-01-01"))
        await { true }
        compose.onNodeWithTag("go-today").assertExists()
    }

    @Test fun settingsHeaderShowsAnUpdateFoundWhileSettingsAreOpen() {
        compose.onNodeWithTag("nav-settings").performClick(); await { true }
        compose.runOnUiThread { Updater.state = UpdateState.Available(UpdateInfo("9.9.9", "https://example.invalid/a.apk", 1, emptyList())) }
        try { await { compose.onAllNodesWithText("v9.9.9 available").fetchSemanticsNodes().isNotEmpty() } }
        finally { compose.runOnUiThread { Updater.state = UpdateState.Idle } }
    }

    @Test fun schedulingATaskSurvivesRotation() {
        val id = runBlocking { db.tasks().insert(CalendarTask(title = "Quarterly report", due = LocalDate.now().toString())) }
        await { model.state.value.tasks.any { it.id == id } }
        compose.onNodeWithTag("nav-overview").performClick(); await { true }
        compose.onNodeWithTag("planning-overview").performScrollToNode(hasTestTag("day-plan-$id")); compose.onNodeWithTag("day-plan-$id").performClick()
        await { compose.onAllNodesWithText("Quarterly report", substring = true).fetchSemanticsNodes().size >= 2 }
        compose.activityRule.scenario.recreate()
        await { !model.state.value.loading && compose.onAllNodesWithText("Quarterly report", substring = true).fetchSemanticsNodes().size >= 2 }
        runBlocking { db.tasks().delete(id) }
    }
}

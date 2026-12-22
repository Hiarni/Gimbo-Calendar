package de.luma.calendar

import android.content.Intent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import de.luma.calendar.data.*
import de.luma.calendar.model.*
import kotlinx.coroutines.*
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = CalendarApplication::class, qualifiers = "de-rDE")
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AuditRound14UiTest {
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

    @Test fun searchingAfterBrowsingYearsBackStillFindsUpcomingEvents() {
        val day = LocalDate.now().plusDays(7)
        runBlocking { db.events().insert(Event(title = "Zahnarzt Kontrolle", start = day.atTime(15, 0).toString(), end = day.atTime(16, 0).toString(), zone = java.time.ZoneId.systemDefault().id, calendarId = model.state.value.defaultCalendarId())) }
        await { model.state.value.events.isNotEmpty() }
        send(Intent().putExtra("date", LocalDate.now().minusYears(2).toString()))
        await { true }
        compose.onNodeWithTag("nav-search").performClick()
        compose.onNodeWithText("Titel, Ort oder Notiz suchen").performTextInput("Zahnarzt")
        compose.onNodeWithText("Kommend").performClick()
        await { compose.onAllNodesWithText("Zahnarzt Kontrolle").fetchSemanticsNodes().isNotEmpty() }
    }
}

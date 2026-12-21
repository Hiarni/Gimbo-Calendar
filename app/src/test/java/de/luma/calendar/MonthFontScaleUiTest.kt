package de.luma.calendar

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import de.luma.calendar.data.CalendarDatabase
import de.luma.calendar.model.Event
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.*
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = CalendarApplication::class, qualifiers = "de-rDE-w1280dp-h800dp-land-240dpi", fontScale = 1.3f)
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MonthFontScaleUiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val model get() = androidx.lifecycle.ViewModelProvider(compose.activity)[CalendarViewModel::class.java]
    private val db get() = CalendarDatabase.get(compose.activity)
    private fun await(block: () -> Boolean) { compose.waitUntil(15000) { Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); compose.waitForIdle(); block() } }
    private fun click(tag: String) = compose.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick) { it() }
    @Before fun ready() {
        compose.activity.getSharedPreferences("ui", 0).edit().putBoolean("setup-hidden", true).commit()
        await { !model.state.value.loading && model.state.value.holidaysLoaded }
    }
    @After fun cleanup() { (compose.activity.application as CalendarApplication).scope.coroutineContext[Job]?.cancel(); runBlocking { db.events().all().forEach { db.events().delete(it.id) } } }

    @Test fun largerSystemFontShowsOnlyEntriesThatFitAndCountsTheRest() {
        val day = LocalDate.now().withDayOfMonth(10)
        runBlocking { repeat(8) { db.events().insert(Event(title = "Eintrag $it", start = day.atStartOfDay().toString(), end = day.plusDays(1).atStartOfDay().toString(), zone = "UTC", allDay = true, calendarId = model.state.value.defaultCalendarId())) } }
        await { model.state.value.events.size == 8 }
        click("nav-calendar"); click("view-MONTH"); await { true }
        val cell = compose.onNodeWithTag("calendar-day-$day").fetchSemanticsNode().boundsInRoot
        val shown = compose.onAllNodes(hasText("Eintrag", substring = true), useUnmergedTree = true).fetchSemanticsNodes().map { it.boundsInRoot }.filter { it.top >= cell.top && it.top < cell.bottom }
        assertTrue(shown.isNotEmpty())
        val full = shown.maxOf { it.height }
        val visible = shown.count { it.height >= full - 1f && it.bottom <= cell.bottom + 0.5f }
        assertEquals("entries cut off at the cell edge", shown.size, visible)
        compose.onNodeWithText("+${8 - visible}", useUnmergedTree = true).assertExists()
    }
}

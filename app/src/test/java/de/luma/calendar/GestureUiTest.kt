package de.luma.calendar

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import de.luma.calendar.data.*
import de.luma.calendar.model.*
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*
import java.time.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = CalendarApplication::class, qualifiers = "de-rDE")
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GestureUiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val model get() = androidx.lifecycle.ViewModelProvider(compose.activity)[CalendarViewModel::class.java]
    private fun await(block: () -> Boolean) { compose.waitUntil(10000) { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); compose.waitForIdle(); block() } }
    @Before fun clear() {
        await { !model.state.value.loading && model.state.value.holidaysLoaded }
        val db = CalendarDatabase.get(compose.activity)
        runBlocking { db.tasks().all().forEach { db.tasks().delete(it.id) } }
        await { model.state.value.tasks.isEmpty() && !model.state.value.busy }
    }
    @After fun cleanup() { (compose.activity.application as CalendarApplication).scope.coroutineContext[Job]?.cancel() }

    @Test fun gestureSettingsAreStoredAndUnknownValuesFallBack() {
        val store = SettingsStore(compose.activity)
        store.write(AppSettings(swipePaging = false, pinchZoom = false, dayTap = DayGesture.OPEN, dayDoubleTap = DayGesture.CREATE, dayLongPress = DayGesture.NONE, taskSwipeLeft = TaskGesture.DELETE, taskSwipeRight = TaskGesture.IMPORTANT))
        val read = store.read()
        assertFalse(read.swipePaging); assertFalse(read.pinchZoom)
        assertEquals(DayGesture.OPEN, read.dayTap); assertEquals(DayGesture.CREATE, read.dayDoubleTap); assertEquals(DayGesture.NONE, read.dayLongPress)
        assertEquals(TaskGesture.DELETE, read.taskSwipeLeft); assertEquals(TaskGesture.IMPORTANT, read.taskSwipeRight)
        compose.activity.getSharedPreferences("calendar-settings", 0).edit().putString("task-swipe-left", "WRONG").putString("day-tap", "NONE").commit()
        store.read().let { assertEquals(TaskGesture.POSTPONE, it.taskSwipeLeft); assertEquals(DayGesture.SELECT, it.dayTap) }
    }

    @Test fun tappingADayCanOpenTheDayViewAndSwipingCanBeSwitchedOff() {
        model.settings(model.state.value.settings.copy(dayTap = DayGesture.OPEN, swipePaging = false))
        await { model.state.value.settings.dayTap == DayGesture.OPEN && !model.state.value.busy }
        compose.onNodeWithTag("nav-calendar").performClick()
        compose.onNodeWithTag("view-MONTH").performClick()
        val next = LocalDate.now().plusMonths(1).format(de.luma.calendar.i18n.Formats.monthTitle(java.util.Locale.GERMANY))
        compose.onNodeWithTag("month-swipe").performTouchInput { swipeLeft() }
        compose.waitForIdle()
        assertTrue(compose.onAllNodesWithText(next).fetchSemanticsNodes().isEmpty())
        val day = LocalDate.now().withDayOfMonth(15)
        compose.onNodeWithTag("calendar-day-$day").performClick()
        await { compose.onAllNodesWithTag("view-DAY").fetchSemanticsNodes().any { androidx.compose.ui.semantics.SemanticsProperties.Selected in it.config && it.config[androidx.compose.ui.semantics.SemanticsProperties.Selected] } }
        model.settings(model.state.value.settings.copy(dayTap = DayGesture.SELECT, swipePaging = true))
        await { model.state.value.settings.dayTap == DayGesture.SELECT && !model.state.value.busy }
    }

    @Test fun swipingATaskRunsTheChosenAction() {
        model.settings(model.state.value.settings.copy(taskSwipeLeft = TaskGesture.IMPORTANT))
        await { model.state.value.settings.taskSwipeLeft == TaskGesture.IMPORTANT && !model.state.value.busy }
        model.quickTask(CalendarTask(title = "Steuer", due = LocalDate.now().toString(), calendarId = model.state.value.calendars.first().id))
        await { model.state.value.tasks.size == 1 && !model.state.value.busy }
        val task = model.state.value.tasks.single()
        compose.onNodeWithTag("nav-tasks").performClick()
        compose.onNodeWithTag("notebook-tasks-tab").performClick()
        await { compose.onAllNodesWithTag("task-${task.id}").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("task-${task.id}").performTouchInput { swipeLeft() }
        await { model.state.value.tasks.single().important && !model.state.value.busy }
        assertFalse(model.state.value.tasks.single().completed)
        model.settings(model.state.value.settings.copy(taskSwipeLeft = TaskGesture.POSTPONE))
        await { model.state.value.settings.taskSwipeLeft == TaskGesture.POSTPONE && !model.state.value.busy }
    }

    @Test fun updateCanKeepTheFileAndFixesExpand() {
        Updater.keepFile(compose.activity, false)
        compose.onNodeWithTag("nav-calendar").performClick()
        compose.onNodeWithTag("nav-settings").performClick()
        compose.onNodeWithTag("settings-list").performScrollToNode(hasTestTag("settings-group-about"))
        compose.onNodeWithTag("settings-group-about").performSemanticsAction(SemanticsActions.OnClick) { it() }
        compose.onNodeWithTag("settings-list").performScrollToNode(hasTestTag("update-keep-file"))
        compose.onNodeWithTag("update-keep-file").performClick()
        assertTrue(Updater.keepFile(compose.activity))
        val fixes = Changelog.load(compose.activity, true).first().fixes
        if (fixes.isEmpty()) {
            assertTrue(compose.onAllNodesWithTag("changelog-fixes").fetchSemanticsNodes().isEmpty())
        } else {
            compose.onNodeWithTag("settings-list").performScrollToNode(hasTestTag("changelog-fixes"))
            assertTrue(compose.onAllNodesWithText("•  ${fixes.first()}").fetchSemanticsNodes().isEmpty())
            compose.onNodeWithTag("changelog-fixes").performClick()
            await { compose.onAllNodesWithText("•  ${fixes.first()}").fetchSemanticsNodes().isNotEmpty() }
        }
        Updater.keepFile(compose.activity, false)
    }
}

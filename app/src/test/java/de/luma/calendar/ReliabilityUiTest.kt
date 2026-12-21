package de.luma.calendar

import android.app.Application
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import de.luma.calendar.model.*
import de.luma.calendar.ui.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*
import java.time.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "de-rDE")
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReliabilityUiTest {
    @get:Rule val compose = createComposeRule()
    private val zone = ZoneId.systemDefault()
    private val day = LocalDate.parse("2026-10-14")
    private fun occurrence(event: Event) = Occurrence(event, LocalDateTime.parse(event.start).atZone(zone), LocalDateTime.parse(event.end).atZone(zone))

    @Test fun weekDragUsesTheLatestEventDataAfterRecomposition() {
        val event = Event(id = 5, title = "Alt", start = day.atTime(9, 0).toString(), end = day.atTime(10, 0).toString(), zone = zone.id)
        var occurrences by mutableStateOf(listOf(occurrence(event)))
        var moved: Pair<Occurrence, LocalDateTime>? = null
        compose.setContent { WeekTimeline(day, occurrences, day.plusYears(1), {}, { _, _ -> }, {}) { o, local -> moved = o to local } }
        compose.runOnIdle { occurrences = listOf(occurrence(event.copy(title = "Neu"))) }
        val tag = "week-event-${occurrences.single().key}"
        compose.onNodeWithText("Neu").assertExists()
        val distance = 72f * compose.onRoot().fetchSemanticsNode().layoutInfo.density.density
        compose.onNodeWithTag(tag).performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(650)
        compose.onNodeWithTag(tag).performTouchInput { moveBy(androidx.compose.ui.geometry.Offset(0f, distance), 200); up() }
        compose.waitForIdle()
        assertEquals("Neu", moved!!.first.event.title)
        assertEquals(day.atTime(10, 0), moved!!.second)
    }

    @Test fun eventsOfSubscribedCalendarsCannotBeDragged() {
        val event = Event(id = 8, calendarId = 77, title = "Abo", start = day.atTime(9, 0).toString(), end = day.atTime(10, 0).toString(), zone = zone.id)
        de.luma.calendar.data.SubscribedCalendars.ids.value = setOf(77L)
        try {
            var moved: Pair<Occurrence, LocalDateTime>? = null
            compose.setContent { WeekTimeline(day, listOf(occurrence(event)), day.plusYears(1), {}, { _, _ -> }, {}) { o, local -> moved = o to local } }
            val tag = "week-event-${occurrence(event).key}"
            val distance = 72f * compose.onRoot().fetchSemanticsNode().layoutInfo.density.density
            compose.onNodeWithTag(tag).performTouchInput { down(center) }
            compose.mainClock.advanceTimeBy(650)
            compose.onNodeWithTag(tag).performTouchInput { moveBy(androidx.compose.ui.geometry.Offset(0f, distance), 200); up() }
            compose.waitForIdle()
            assertEquals(null, moved)
        } finally { de.luma.calendar.data.SubscribedCalendars.ids.value = emptySet() }
    }

    @Test fun weekKeepsItsScrollPositionAcrossRecreation() {
        val restore = StateRestorationTester(compose)
        restore.setContent { WeekTimeline(day, emptyList(), day.plusYears(1), {}, { _, _ -> }, {}) { _, _ -> } }
        fun position() = compose.onAllNodes(SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange)).onFirst()
            .fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange].value()
        val first = position()
        compose.onNodeWithTag("week-timeline").performTouchInput { swipeUp(startY = bottom - 10f, endY = top + 10f) }
        compose.waitForIdle()
        val moved = position()
        assertNotEquals(first, moved, 1f)
        restore.emulateSavedInstanceStateRestore()
        compose.waitForIdle()
        assertEquals(moved, position(), 1f)
    }

    @Test fun draggingAnEventFromThePreviousDayKeepsItsRealStart() {
        val event = Event(id = 6, title = "Nacht", start = day.minusDays(1).atTime(22, 0).toString(), end = day.atTime(2, 0).toString(), zone = zone.id)
        val block = TimelineLayout.blocks(listOf(occurrence(event)), day, zone).single()
        assertEquals(0, block.startMinute)
        assertEquals(day.minusDays(1).atTime(23, 0), weekMoveStart(block, day, 58f, zone))
        val normal = TimelineLayout.blocks(listOf(occurrence(event.copy(id = 7, start = day.atTime(10, 5).toString(), end = day.atTime(11, 0).toString()))), day, zone).single()
        assertEquals(day.atTime(10, 30), weekMoveStart(normal, day, 30f, zone))
    }

    @Test fun completionCounterRestartsWithTheViewModelAfterProcessDeath() {
        val restoration = StateRestorationTester(compose)
        var base = 3L; var token = "first"; val delta = mutableLongStateOf(0); var completed = 0
        restoration.setContent { CompletionEffect(base + delta.longValue, token) { completed++ } }
        compose.waitForIdle(); assertEquals(0, completed)
        restoration.emulateSavedInstanceStateRestore()
        compose.waitForIdle(); assertEquals(0, completed)
        base = 0; token = "second"
        restoration.emulateSavedInstanceStateRestore()
        compose.waitForIdle(); assertEquals(0, completed)
        compose.runOnIdle { delta.longValue = 1 }
        compose.waitForIdle(); assertEquals(1, completed)
    }

    @Test fun futureEditCannotStartBeforeTheChosenOccurrence() {
        val parent = Event(id = 8, title = "Serie", start = "2026-10-01T09:00", end = "2026-10-01T10:00", repeat = Repeat.WEEKLY)
        val cutoff = "2026-10-15T09:00"
        assertFalse(futureStartAllowed(parent, cutoff, parent.copy(start = "2026-10-14T09:00", end = "2026-10-14T10:00")))
        assertTrue(futureStartAllowed(parent, cutoff, parent.copy(start = "2026-10-15T07:00", end = "2026-10-15T08:00")))
        assertTrue(futureStartAllowed(parent, cutoff, parent.copy(start = "2026-10-22T09:00", end = "2026-10-22T10:00")))
        assertTrue(futureStartAllowed(parent, parent.start, parent.copy(start = "2026-09-24T09:00", end = "2026-09-24T10:00")))
    }

    @Test fun switchingAllDayOffRestoresTheEarlierTimesOnTheCurrentDay() {
        assertEquals("2026-10-20T14:30" to "2026-10-20T16:15", timedAfterAllDay(LocalDateTime.parse("2026-10-20T00:00"), "2026-10-14T14:30" to "2026-10-14T16:15"))
        assertEquals("2026-10-20T23:00" to "2026-10-21T01:00", timedAfterAllDay(LocalDateTime.parse("2026-10-20T00:00"), "2026-10-14T23:00" to "2026-10-15T01:00"))
        assertEquals("2026-10-20T09:00" to "2026-10-20T10:00", timedAfterAllDay(LocalDateTime.parse("2026-10-20T00:00"), null))
    }
}

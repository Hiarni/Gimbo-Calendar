package de.luma.calendar

import android.content.Context
import android.view.View
import android.widget.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.*
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import de.luma.calendar.model.*
import de.luma.calendar.ui.*
import de.luma.calendar.widget.*
import org.junit.*
import org.junit.Assert.*
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*
import java.time.*

abstract class DeviceFit(private val font: Float) {
    @get:Rule(order = 0) val fonts = object : ExternalResource() { override fun before() { RuntimeEnvironment.setFontScale(font) } }
    @get:Rule(order = 1) val compose = createAndroidComposeRule<MainActivity>()
    private val model get() = ViewModelProvider(compose.activity)[CalendarViewModel::class.java]
    private fun settle() { repeat(4) { compose.mainClock.advanceTimeBy(500); Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); compose.waitForIdle() } }

    private fun whole(tag: String) {
        val nodes = compose.onAllNodes(hasAnyAncestor(hasTestTag(tag)) or hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().filter { it.config.contains(SemanticsActions.GetTextLayoutResult) }
        assertTrue(tag, nodes.isNotEmpty())
        nodes.forEach { node ->
            val result = mutableListOf<TextLayoutResult>(); node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(result)
            val text = result.single()
            assertEquals("$tag: ${text.layoutInput.text}", 1, text.lineCount)
            assertFalse("$tag: ${text.layoutInput.text}", text.isLineEllipsized(0))
            assertTrue("$tag: ${text.layoutInput.text} ${text.getLineRight(0) - text.getLineLeft(0)} in ${node.boundsInRoot} of ${node.size}", text.getLineRight(0) - text.getLineLeft(0) <= node.boundsInRoot.width + 2)
        }
    }

    @Test fun navigationAndViewSwitchAreFullyReadable() {
        compose.waitUntil(15_000) { settle(); !model.state.value.loading }; settle()
        listOf("nav-overview", "nav-calendar", "nav-notes", "nav-tasks", "view-MONTH", "view-WEEK", "view-DAY", "nav-agenda", "view-YEAR").forEach(::whole)
        val root = compose.onAllNodes(isRoot()).fetchSemanticsNodes().first().boundsInRoot
        listOf("nav-overview", "nav-tasks", "nav-settings", "go-today", "nav-search").forEach { tag ->
            val node = compose.onNodeWithTag(tag).fetchSemanticsNode()
            assertEquals(tag, node.size.width.toFloat(), node.boundsInRoot.width, 1f); assertEquals(tag, node.size.height.toFloat(), node.boundsInRoot.height, 1f)
            assertTrue(tag, node.boundsInRoot.right <= root.right && node.boundsInRoot.bottom <= root.bottom)
        }
        listOf("nav-notes" to "notes-search", "nav-tasks" to "tasks-search").forEach { (page, search) ->
            compose.onNodeWithTag(page).performClick(); settle()
            val field = compose.onAllNodes(hasTestTag(search) or hasTestTag("$search-open")).onFirst().fetchSemanticsNode()
            assertTrue(search, field.boundsInRoot.right <= root.right && field.boundsInRoot.right > root.right * .55f)
        }
    }

    @Test fun fiveNavigationEntriesStayReadable() {
        compose.waitUntil(15_000) { settle(); !model.state.value.loading }
        model.settings(model.state.value.settings.copy(shiftNav = true)); settle()
        listOf("nav-overview", "nav-calendar", "nav-shifts", "nav-notes", "nav-tasks").forEach(::whole)
        compose.onNodeWithTag("nav-shifts").performClick(); settle(); compose.onNodeWithTag("shift-create").assertExists()
        model.settings(model.state.value.settings.copy(shiftNav = false)); settle()
    }
}

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = CalendarApplication::class, qualifiers = "de-rDE-w320dp-h569dp-port-xhdpi")
class SmallPhoneFitTest : DeviceFit(1f)

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = CalendarApplication::class, qualifiers = "de-rDE-w320dp-h569dp-port-xhdpi")
class SmallPhoneLargeTextFitTest : DeviceFit(2f)

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = CalendarApplication::class, qualifiers = "de-rDE-w569dp-h320dp-land-xhdpi")
class SmallLandscapeFitTest : DeviceFit(1f)

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = CalendarApplication::class, qualifiers = "de-rDE-w1280dp-h800dp-land-hdpi")
class TabletLargeTextFitTest : DeviceFit(1.5f)

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "de-rDE-w800dp-h800dp-xhdpi")
class PageHeadFitTest {
    @get:Rule val compose = createComposeRule()
    @Test fun aSearchStaysVisibleWhenTheScreenGetsNarrow() {
        var width by mutableStateOf(700.dp); var query by mutableStateOf("")
        compose.setContent { Box(Modifier.width(width)) { PageHead("Notizen", 3, query, { query = it }, "Suchen", "notes-search") } }
        compose.onNodeWithTag("notes-search").performTextInput("abc")
        width = 360.dp; compose.waitForIdle()
        compose.onNodeWithTag("notes-search").assertIsDisplayed()
        compose.onNodeWithTag("notes-search").performTextClearance(); compose.waitForIdle()
        compose.onNodeWithTag("notes-search").assertIsDisplayed()
        compose.onNodeWithTag("notes-search-open").performClick(); compose.waitForIdle()
        compose.onNodeWithTag("notes-search").assertDoesNotExist()
    }
    @Config(qualifiers = "en-rGB-w411dp-h891dp-420dpi")
    @Test fun tomorrowIsWrittenInFullInTheAgenda() {
        val today = LocalDate.now()
        val event = Event(id = 1, title = "Yoga", start = today.plusDays(1).atTime(9, 0).toString(), end = today.plusDays(1).atTime(10, 0).toString(), calendarId = 1)
        val shown = EventEngine.occurrences(listOf(event), today, today.plusDays(3))
        compose.setContent { AgendaList(shown, today, {}, {}) }
        val node = compose.onNodeWithTag("agenda-day-${today.plusDays(1)}", useUnmergedTree = true).fetchSemanticsNode(); val result = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(result)
        assertEquals("Tomorrow", result.single().layoutInput.text.text); assertFalse(result.single().hasVisualOverflow)
        assertTrue(result.single().getLineRight(0) - result.single().getLineLeft(0) <= node.boundsInRoot.width + 1)
    }
    @Test fun aLowRailEntryIsReadOnceAndNamesTheHint() {
        compose.setContent { Column { RailEntry(false, "Notizen", "a", true, onClick = {}) { Icon(Icons.Add, "Notizen") }; RailEntry(false, "Einstellungen", "b", true, "Bitte prüfen", {}) { Icon(Icons.Add, "Einstellungen") } } }
        compose.onNodeWithTag("a").fetchSemanticsNode().config.let { assertEquals("Notizen", it[SemanticsProperties.Text].single().text); assertFalse(it.contains(SemanticsProperties.ContentDescription)) }
        assertEquals(listOf("Einstellungen · Bitte prüfen"), compose.onNodeWithTag("b").fetchSemanticsNode().config[SemanticsProperties.ContentDescription])
    }
}

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "de-rDE-xhdpi")
class NarrowWidgetFitTest {
    @Test fun twoDigitDaysStayWholeInNarrowWidgets() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val density = context.resources.displayMetrics.density
        listOf(1f, 1.5f).forEach { font ->
            RuntimeEnvironment.setFontScale(font)
            listOf(160 to 220, 180 to 280, 240 to 260).forEach { (width, height) -> listOf(WidgetPart.MONTH, WidgetPart.WEEK).forEach { part ->
                val view = CalendarWidgets.render(context, 70, false, AppSettings(theme = ThemeMode.DARK), emptyList(), UserCalendar.defaults(), emptyList(), emptyList(), false,
                    options = WidgetSettings(top = listOf(part), left = emptyList()), size = width to height, shown = YearMonth.of(2026, 12), week = LocalDate.of(2026, 12, 15)).apply(context, FrameLayout(context))
                val w = (width * density).toInt(); val h = (height * density).toInt()
                view.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)); view.layout(0, 0, w, h)
                val days = mutableListOf<TextView>()
                fun walk(v: View) { if (v.id == R.id.widget_day_number) days += v as TextView; if (v is android.view.ViewGroup) (0 until v.childCount).forEach { walk(v.getChildAt(it)) } }
                walk(view)
                val grid = view.findViewById<LinearLayout>(R.id.widget_days)
                (0 until grid.childCount).map { grid.getChildAt(it) }.forEach { row -> assertTrue("$part $width $font", row.bottom <= grid.height + 2) }
                assertTrue("$part $width", days.any { it.text.toString() == "15" })
                days.filter { it.text.length == 2 }.forEach { assertTrue("$part $width $font ${it.text}", it.paint.measureText(it.text.toString()) <= it.width - it.paddingLeft - it.paddingRight + 1) }
            } }
        }
    }
}

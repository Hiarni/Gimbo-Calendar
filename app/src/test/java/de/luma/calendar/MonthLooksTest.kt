package de.luma.calendar

import android.content.Context
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import de.luma.calendar.integrations.SchoolPeriod
import de.luma.calendar.model.*
import de.luma.calendar.ui.GimboTheme
import de.luma.calendar.ui.MonthGrid
import de.luma.calendar.ui.yearData
import de.luma.calendar.widget.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = CalendarApplication::class, qualifiers = "de-rDE-w411dp-h891dp-420dpi")
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MonthLooksTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val context: Context get() = compose.activity
    private val zone = ZoneId.systemDefault()
    private val first = LocalDate.of(2027, 1, 1)
    private val start = LocalDate.of(2026, 12, 28)
    private fun event(id: Long, title: String, from: LocalDate, days: Long = 1, category: Category = Category.PERSONAL) =
        Event(id = id, title = title, start = from.atStartOfDay().toString(), end = from.plusDays(days).atStartOfDay().toString(), allDay = true, category = category)
    private fun break_(from: LocalDate, days: Long) = SchoolPeriod("7f0c5f3e-0000-4000-8000-000000000001", from, from.plusDays(days), "Ferien", "Break", "AT", "AT-9", "").event(Locale.GERMAN)
    private val plan = ShiftPresets.plan(1, ShiftPresets.models.first(), first.plusDays(5), { it })

    private fun show(events: List<Event>, settings: AppSettings = AppSettings(shiftStyle = ShiftStyle.CODE), fill: Dp = Dp.Unspecified, plans: List<ShiftPlan> = emptyList()) {
        val all = events + ShiftEngine.events(plans, start, start.plusDays(42))
        compose.runOnUiThread { compose.activity.setContent { GimboTheme(settings) { MonthGrid(first.plusDays(20), start, EventEngine.occurrences(all, start, start.plusDays(42)), settings, first.plusDays(20), plans, {}, {}, fill) {} } } }
        compose.waitForIdle()
    }
    private fun bars(title: String) = compose.onAllNodes(hasText(title), useUnmergedTree = true).fetchSemanticsNodes().map { it.boundsInRoot }.sortedBy { it.top * 10 + it.left }
    private fun cell(day: LocalDate) = compose.onNodeWithTag("calendar-day-$day").fetchSemanticsNode().boundsInRoot

    @Test fun aBarIsSplitWhereTheMonthEndsAndKeepsItsLane() {
        val parts = ChipBar("A", 1, 5, 2).split { it < 4 }
        assertEquals(listOf(listOf(1, 3, 2, true), listOf(4, 2, 2, false)), parts.map { listOf(it.from, it.days, it.lane, it.titled) })
        assertEquals(1, ChipBar("A", 1, 5, 2).split { false }.size)
        assertEquals(listOf("x", null, "y"), planEntries(listOf("x", "y"), setOf(1), 3)); assertEquals(listOf(null, null, null), planEntries(emptyList<String>(), setOf(2), 4))
        assertEquals(listOf("x", "y"), planEntries(listOf("x", "y", "z"), emptySet(), 2)); assertEquals(emptyList<String?>(), planEntries(emptyList<String>(), emptySet(), 3))
    }
    @Test fun schoolBreaksAreNotPublicHolidays() {
        val single = Holiday("api/AT/1", first, name = "New Year", localName = "Neujahr", country = "AT").event(Locale.GERMAN)
        assertTrue(single.publicHoliday); assertFalse(break_(first, 1).publicHoliday); assertFalse(break_(first, 6).publicHoliday)
        assertFalse(SchoolPeriod("7f0c5f3e-0000-4000-8000-000000000001", first, first.plusDays(1), "Ferien", "Break", "AT", "AT-9", "").event(Locale.ENGLISH).publicHoliday)
        assertFalse(Holiday("import/1", first, first.plusDays(7), "Ferien", imported = true).event(Locale.GERMAN).publicHoliday); assertTrue(Holiday("import/2", first, first.plusDays(2), "Ostern", imported = true).event(Locale.GERMAN).publicHoliday)
        val year = yearData(EventEngine.occurrences(listOf(single, break_(first.plusDays(1), 2)), first, first.plusYears(1)), 2027, zone, true)
        assertEquals(setOf(first), year.holidays); assertEquals(setOf(first.plusDays(1), first.plusDays(2)), year.breaks)
    }
    @Test fun longEventsRunThroughTheWeekOnOneLine() {
        show(listOf(break_(LocalDate.of(2026, 12, 24), 14), event(2, "Mia", first.plusDays(10), 5), event(3, "Kurs", first.plusDays(13)), event(4, "Yoga", first.plusDays(11))), plans = listOf(plan))
        val breaks = bars("Ferien"); assertEquals(3, breaks.size)
        val width = cell(first.plusDays(5)).width
        assertTrue("$breaks $width", breaks[0].right <= cell(first.minusDays(1)).right && breaks[1].left >= cell(first).left && breaks[2].width > width * 2.8f)
        val mia = bars("Mia").single(); assertTrue(mia.width > width * 4.8f)
        listOf("Kurs", "Yoga").forEach { assertTrue(bars(it).single().top >= mia.bottom - 1f) }
        val numbers = (4..10).map { day -> compose.onAllNodes(hasText("$day"), useUnmergedTree = true).fetchSemanticsNodes().first().boundsInRoot.top }
        assertEquals("$numbers", 1, numbers.distinct().size)
    }
    @Test fun everyDayOfAWeekIsEquallyTall() {
        show((1L..3L).map { event(it, "T$it", first.plusDays(11)) })
        val heights = (10L..16L).map { cell(first.plusDays(it)).height }; assertEquals("$heights", 1, heights.distinct().size)
        show((1L..3L).map { event(it, "T$it", first.plusDays(11)) }, fill = 700.dp)
        assertEquals(1, (10L..16L).map { cell(first.plusDays(it)).height }.distinct().size)
    }
    @Test fun hiddenEntriesAreCountedBesideBars() {
        val settings = AppSettings(monthEntries = 3)
        show(listOf(event(1, "Kur", first.plusDays(10), 5)) + (2L..6L).map { event(it, "T$it", first.plusDays(11)) }, settings)
        assertEquals(2, (2..6).sumOf { bars("T$it").size }); compose.onNodeWithText("+3", useUnmergedTree = true).assertExists()
    }

    @Test fun aFullDayOnlyInterruptsTheBar() {
        fun bars(days: List<List<String>>) = planBars(days, 2, { it.startsWith("S") }, counted = false).filter { it.value == "C" }.map { Triple(it.from, it.days, it.lane) }
        assertEquals(listOf(Triple(3, 4, 0)), bars(listOf(listOf("A", "B"), listOf("A", "B"), listOf("A", "B", "C"), listOf("C"), listOf("C"), listOf("C"), listOf("C"))))
        assertEquals(listOf(Triple(0, 2, 0), Triple(3, 2, 0)), bars(listOf(listOf("C"), listOf("C"), listOf("S1", "S2", "C"), listOf("C"), listOf("C"), emptyList(), emptyList())))
    }
    @Test fun lowRowsKeepEntriesVisibleBesideShiftCodes() {
        listOf(262.dp, 292.dp, 340.dp).forEach { height ->
            show(listOf(event(1, "Arzt", first.plusDays(11))), fill = height, plans = listOf(plan))
            val day = cell(first.plusDays(11)); val title = bars("Arzt")
            val dots = compose.onAllNodesWithTag("day-dots-${first.plusDays(11)}", useUnmergedTree = true).fetchSemanticsNodes().map { it.boundsInRoot }
            assertTrue("$height $title $dots $day", title.any { it.bottom <= day.bottom + .5f } || dots.any { it.height >= 10f && it.bottom <= day.bottom + .5f })
            compose.onNodeWithTag("shift-code-${first.plusDays(11)}", useUnmergedTree = true).assertExists()
        }
    }
    @Config(qualifiers = "w360dp-h640dp-420dpi")
    @Test fun codesNeverCoverTheDayNumberInLowRows() {
        show(emptyList(), fill = 262.dp, plans = listOf(plan)); val day = first.plusDays(11)
        val code = compose.onNodeWithTag("shift-code-$day", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val number = bars("12").single { cell(day).contains(it.center) }
        assertTrue("$code $number", code.width > 0 && !code.overlaps(number))
    }
    @Config(qualifiers = "ar-ldrtl-w411dp-h891dp-420dpi")
    @Test fun longRightToLeftTitlesShowTheirStart() {
        show(listOf(event(1, "פגישה ארוכה מאוד עם כל המשפחה בבית", first.plusDays(11))), settings = AppSettings())
        val results = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        compose.onNodeWithText("פגישה", substring = true, useUnmergedTree = true).fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action!!(results)
        val result = results.single(); assertTrue("${result.multiParagraph.width} ${result.size}", result.multiParagraph.width <= result.size.width + 1f)
    }
    @Test fun shiftsOutsideTheShownWeeksReserveNoRoom() {
        val february = LocalDate.of(2027, 2, 1); val later = ShiftPresets.plan(1, ShiftPresets.models.first(), LocalDate.of(2027, 3, 1), { it })
        fun top(plans: List<ShiftPlan>): Float {
            val settings = AppSettings(shiftStyle = ShiftStyle.CODE); val all = EventEngine.occurrences(ShiftEngine.events(plans, february, february.plusDays(42)), february, february.plusDays(42))
            compose.runOnUiThread { compose.activity.setContent { GimboTheme(settings) { MonthGrid(february.plusDays(9), february, all, settings, february, plans, {}, {}) {} } } }; compose.waitForIdle()
            return compose.onAllNodes(hasText("15"), useUnmergedTree = true).fetchSemanticsNodes().first().boundsInRoot.top
        }
        assertEquals(top(emptyList()), top(listOf(later)), .5f)
    }
    @Test fun theYearTellsSchoolBreaksFromOtherLongImports() {
        val long = Holiday("import/5", first.plusDays(20), first.plusDays(27), "Betriebsruhe", imported = true).event(Locale.GERMAN)
        val year = yearData(EventEngine.occurrences(listOf(long, break_(first, 5)), first, first.plusYears(1)), 2027, zone, true)
        assertEquals(12, year.breaks.size); assertEquals((0L..4L).map { first.plusDays(it) }.toSet(), year.school)
    }
    @Test fun longImportsAreJudgedAlikeInTheYearAndTheShiftPlan() {
        val feast = Holiday("import/3", first, first.plusDays(6), "Fest", imported = true).event(Locale.GERMAN)
        val year = yearData(EventEngine.occurrences(listOf(feast), first, first.plusYears(1)), 2027, zone, true)
        assertTrue(year.holidays.isEmpty() && year.school.isEmpty()); assertEquals(6, year.breaks.size)
        assertTrue(ShiftWork.holidays(listOf(Holiday("import/3", first, first.plusDays(6), "Fest", imported = true)), Locale.GERMAN).isEmpty())
        assertEquals("Feiertage & Ferien", feast.calendarLabel(emptyList()) { it })
        assertTrue(Holiday("import/4", first, first.plusDays(4), "Fest", imported = true).event(Locale.GERMAN).publicHoliday)
    }
    @Config(qualifiers = "ar-ldrtl-w411dp-h891dp-420dpi")
    @Test fun barsLieOverTheirDaysInRightToLeftWidgets() {
        val view = widget(listOf(event(1, "Kur", first.plusDays(10), 3)), WidgetSettings(layout = WidgetLayout.MONTH, weekNumbers = true)) as ViewGroup
        view.layoutDirection = View.LAYOUT_DIRECTION_RTL
        view.measure(View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1600, View.MeasureSpec.EXACTLY)); view.layout(0, 0, 1000, 1600)
        fun place(v: View) = android.graphics.Rect(0, 0, v.width, v.height).also { view.offsetDescendantRectToMyCoords(v, it) }
        val bar = place(all(view).filterIsInstance<TextView>().single { it.id == R.id.widget_chip_text && it.text.toString() == "Kur" })
        val days = all(view).filter { it.id == R.id.widget_day_root && it.findViewById<TextView>(R.id.widget_day_number).text.toString() in listOf("11", "13") }.map(::place)
        assertEquals(2, days.size); assertTrue("$bar $days", kotlin.math.abs(bar.left - days.minOf { it.left }) < 8 && kotlin.math.abs(bar.right - days.maxOf { it.right }) < 8)
    }

    private fun all(v: View): List<View> = listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { all(v.getChildAt(it)) } else emptyList()
    private fun widget(events: List<Event>, options: WidgetSettings = WidgetSettings(layout = WidgetLayout.MONTH), month: Boolean = true, calendars: List<UserCalendar> = UserCalendar.defaults(), size: Pair<Int, Int> = 376 to 600) =
        CalendarWidgets.render(context, 81, month, AppSettings(theme = ThemeMode.DARK), events, calendars, emptyList(), emptyList(), false, options = options, size = size, shown = YearMonth.from(first), week = first).apply(context, FrameLayout(context))
    private fun number(view: View, day: Int, last: Boolean = false) = all(view).filterIsInstance<TextView>().filter { it.id == R.id.widget_day_number && it.text.toString() == "$day" }.let { if (last) it.last() else it.first() }
    private fun fill(text: TextView) = (text.parent as View).findViewById<ImageView>(R.id.widget_chip_background)

    @Test fun theWidgetFadesTheNeighbourMonthAndRepeatsTheTitleInside() {
        val view = widget(listOf(event(1, "Skikurs", first.minusDays(3), 5), event(2, "Post", first.minusDays(4)), event(3, "Bank", first.plusDays(11))))
        val bars = all(view).filterIsInstance<TextView>().filter { it.id == R.id.widget_chip_text && it.text.toString() == "Skikurs" }
        assertEquals(2, bars.size); assertEquals(listOf(52, 255), bars.map { fill(it).imageAlpha })
        assertEquals(listOf(52, 255), listOf("Post", "Bank").map { title -> fill(all(view).filterIsInstance<TextView>().single { it.text.toString() == title }).imageAlpha })
        assertEquals(100, Color.alpha(number(view, 31).currentTextColor)); assertEquals(255, Color.alpha(number(view, 12).currentTextColor))
        val february = CalendarWidgets.render(context, 82, true, AppSettings(theme = ThemeMode.DARK), emptyList(), UserCalendar.defaults(), emptyList(), emptyList(), false, options = WidgetSettings(layout = WidgetLayout.MONTH), size = 376 to 600, shown = YearMonth.of(2026, 11), week = first).apply(context, FrameLayout(context))
        assertEquals(number(february, 2, true).currentTextColor, number(february, 6, true).currentTextColor)
    }
    @Test fun schoolBreaksKeepWorkdaysInTheirNormalColour() {
        val view = widget(listOf(break_(first.plusDays(3), 2), Holiday("api/AT/2", first.plusDays(5), name = "Epiphany", localName = "Dreikönig", country = "AT").event(Locale.GERMAN)))
        assertEquals(number(view, 12).currentTextColor, number(view, 4).currentTextColor); assertNotEquals(number(view, 12).currentTextColor, number(view, 6).currentTextColor)
    }
    @Test fun aDarkCalendarColourGetsARimInTheList() {
        val today = LocalDate.now()
        fun stripe(color: Long) = all(widget(listOf(event(1, "Nacht", today)), WidgetSettings(layout = WidgetLayout.AGENDA), false, UserCalendar.defaults().map { it.copy(color = color) }).apply { measure(View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1500, View.MeasureSpec.EXACTLY)); layout(0, 0, 1000, 1500) }).first { it.id == R.id.widget_calendar_color && it.visibility == View.VISIBLE }
        assertNotNull(stripe(0xFF1E2030).background); assertNull(stripe(0xFF9DCBEA).background)
    }
}

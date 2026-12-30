package de.luma.calendar

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import de.luma.calendar.model.*
import de.luma.calendar.widget.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.YearMonth

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = CalendarApplication::class, qualifiers = "de-rDE-w411dp-h891dp-night-420dpi")
class WidgetTitlesTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val feb = LocalDate.of(2027, 2, 1)
    private fun all(v: View): List<View> = listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { all(v.getChildAt(it)) } else emptyList()
    private fun day(id: Long, title: String, day: Int, days: Long = 1, category: Category = Category.PERSONAL) = Event(id = id, title = title, start = feb.withDayOfMonth(day).atStartOfDay().toString(), end = feb.withDayOfMonth(day).plusDays(days).atStartOfDay().toString(), allDay = true, category = category)
    private fun render(options: WidgetSettings, events: List<Event>, size: Pair<Int, Int> = 376 to 692): View {
        val view = CalendarWidgets.render(context, 80, true, AppSettings(theme = ThemeMode.DARK), events, UserCalendar.defaults(), emptyList(), emptyList(), false, options = options, size = size, shown = YearMonth.from(feb), week = feb).apply(context, FrameLayout(context))
        val density = context.resources.displayMetrics.density
        view.measure(View.MeasureSpec.makeMeasureSpec((size.first * density).toInt(), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec((size.second * density).toInt(), View.MeasureSpec.EXACTLY)); view.layout(0, 0, view.measuredWidth, view.measuredHeight)
        return view
    }
    private fun chips(view: View) = all(view).filterIsInstance<TextView>().filter { it.id == R.id.widget_chip_text && it.text.isNotEmpty() }
    private val month = WidgetSettings(layout = WidgetLayout.MONTH)

    @Test fun longTitlesAreNeverHiddenInAnInvisibleSecondLine() {
        val titles = listOf("Miete (650€)", "Versicherung (80€)", "Laden🔋", "Physiotherapie", "🎈 Johanna (38)", "Anlernen neue Kollegin", "Donaudampfschifffahrtsgesellschaft")
        WidgetTitles.entries.forEach { mode ->
            val shown = chips(render(month.copy(titles = mode), titles.mapIndexed { i, title -> day(i + 1L, title, 2 + i) }))
            assertEquals(titles.size, shown.size)
            shown.forEach { chip ->
                assertTrue("$mode ${chip.text}", chip.lineCount <= if (mode == WidgetTitles.ONE) 1 else 2)
                assertTrue("$mode ${chip.text}", chip.layout.getLineEnd(chip.lineCount - 1) == chip.text.length)
                if (chip.lineCount == 2) assertTrue("$mode ${chip.text}: ${chip.height}", chip.layout.height <= chip.height)
            }
        }
        val shown = chips(render(month, titles.mapIndexed { i, title -> day(i + 1L, title, 2 + i) })).map { it.text.toString() }
        assertTrue("$shown", shown.containsAll(listOf("Physiotherapie", "Johanna", "Anlernen neue…"))); assertTrue("$shown", shown.any { it.startsWith("Versicherung") })
    }
    @Test fun boldSystemTextIsMeasuredBold() {
        assertEquals(300, ChipTitles.bold(android.content.res.Configuration().apply { fontWeightAdjustment = 300 })); assertEquals(0, ChipTitles.bold(android.content.res.Configuration()))
    }
    @Test fun aRunningEventIsOneBarWithItsTitleOncePerWeek() {
        val events = listOf(day(1, "Semesterferien", 11, 6), day(2, "Zahnarzt", 12), day(3, "Friseur", 16))
        val view = render(month, events); val shown = chips(view)
        val bars = shown.filter { it.text.toString() == "Semesterferien" }; assertEquals(2, bars.size)
        fun left(v: View) = v.let { val r = android.graphics.Rect(); (view as ViewGroup).offsetDescendantRectToMyCoords(v, r); r }
        val number = all(view).filterIsInstance<TextView>().filter { it.id == R.id.widget_day_number }.associateBy { it.text.toString() }
        val cell = (number.getValue("11").parent.parent.parent as View).width
        assertTrue(kotlin.math.abs(bars[0].width - cell * 4) < cell / 6); assertTrue(kotlin.math.abs(bars[1].width - cell * 2) < cell / 6)
        val dentist = shown.single { it.text.startsWith("Zahn") }; assertTrue("${left(dentist).top} ${left(bars[0]).top}", left(dentist).top >= left(bars[0]).top + bars[0].height)
        assertFalse((bars[0].parent as View).isClickable)
        assertEquals(7, chips(render(month.copy(chips = WidgetChips.TEXT), listOf(day(1, "Kur", 1, 28), day(2, "Post", 3), day(3, "Bank", 4), day(4, "Amt", 5)))).size)
    }
    @Test fun aCrowdedDayStillCountsWhatItHides() {
        val events = (1..9).map { day(it.toLong(), "T$it", 10) } + day(20, "Urlaub", 9, 3)
        WidgetTitles.entries.forEach { mode ->
            val shown = chips(render(month.copy(titles = mode), events)).map { it.text.toString() }
            val hidden = shown.single { it.startsWith("+") }.drop(1).toInt(); assertEquals("$mode $shown", 9, shown.count { it.startsWith("T") } + hidden)
        }
    }
    @Test fun chipsTakeTwoLinesOnlyWhereTheyFit() {
        fun plan(count: Int, taken: Set<Int>, fit: Int, always: Boolean = false) = planChips((1..count).toList(), taken, fit, (1..count).toSet(), always).let { it.chips.map { chip -> chip.second to chip.third } to it.hidden }
        assertEquals(listOf(0 to 2, 2 to 1) to 0, plan(2, emptySet(), 3)); assertEquals(listOf(0 to 1, 1 to 1, 2 to 1) to 0, plan(3, emptySet(), 3)); assertEquals(listOf(0 to 1, 1 to 1) to 2, plan(4, emptySet(), 3))
        assertEquals(listOf(2 to 2) to 0, plan(1, setOf(1), 4)); assertEquals(listOf(0 to 1) to 0, plan(1, setOf(1), 2)); assertEquals(listOf(0 to 2, 2 to 1) to 1, plan(3, emptySet(), 4, true)); assertEquals(emptyList<Pair<Int, Int>>() to 1, plan(1, setOf(0), 1))
    }
    @Test fun barsShareTheRowsAndGiveWayWhereADayIsFull() {
        val shift = { value: String -> value.startsWith("S") }
        fun bars(days: List<List<String>?>, fit: Int) = planBars(days, fit, shift).map { listOf(it.value, it.from, it.days, it.lane) }
        assertEquals(listOf(listOf("A", 0, 3, 0), listOf("B", 1, 2, 1), listOf("C", 3, 2, 0)), bars(listOf(listOf("A"), listOf("A", "B"), listOf("A", "B"), listOf("C"), listOf("C"), emptyList(), null), 3))
        assertEquals(listOf(listOf("A", 0, 2, 1)), bars(listOf(listOf("S1", "A"), listOf("A"), null, null, null, null, null), 3))
        assertTrue(bars(listOf(listOf("S1", "A"), listOf("A"), emptyList()), 1).isEmpty())
    }
    @Test fun aTitleLosesItsSuffixBeforeItsSymbol() {
        assertEquals(listOf("🎈 Alex (37)", "🎈 Alex", "Alex"), ChipTitles.forms("🎈 Alex (37)")); assertEquals(listOf("Laden🔋", "Laden"), ChipTitles.forms("Laden🔋"))
        assertEquals(listOf("(intern)"), ChipTitles.forms("(intern)")); assertEquals(listOf("🎂"), ChipTitles.forms("🎂")); assertEquals(listOf("#1 Team"), ChipTitles.forms("#1 Team"))
    }
    @Test fun theChosenTitleStyleIsKept() {
        val store = WidgetSettingsStore(context); assertEquals(WidgetTitles.AUTO, store.read(871).titles)
        store.write(871, WidgetSettings(titles = WidgetTitles.TWO)); assertEquals(WidgetTitles.TWO, store.read(871).titles)
    }
}

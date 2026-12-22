package de.luma.calendar

import android.app.Application
import android.appwidget.AppWidgetManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.test.core.app.ApplicationProvider
import de.luma.calendar.i18n.Formats
import de.luma.calendar.model.*
import de.luma.calendar.widget.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate
import java.time.YearMonth

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "de-rDE-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WidgetDesignTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val store get() = WidgetSettingsStore(context)
    @Before fun clear() { context.getSharedPreferences("widget-settings", 0).edit().clear().commit() }

    private fun render(id: Int, options: WidgetSettings, events: List<Event> = emptyList(), calendars: List<UserCalendar> = UserCalendar.defaults(), size: Pair<Int, Int> = 340 to 420, shown: YearMonth = YearMonth.now()) =
        CalendarWidgets.render(context, id, true, AppSettings(theme = ThemeMode.DARK), events, calendars, emptyList(), emptyList(), false, emptyList(), options, size, shown).apply(context, FrameLayout(context))
    private fun texts(view: View, id: Int): List<String> = when {
        view.id == id && view is TextView -> listOf(view.text.toString())
        view is ViewGroup -> (0 until view.childCount).flatMap { texts(view.getChildAt(it), id) }
        else -> emptyList()
    }

    @Test fun oldSettingsKeepHiddenControlsAndNewOptionsRoundTrip() {
        val preferences = context.getSharedPreferences("widget-settings", 0)
        preferences.edit().putString("7", "{\"calendars\":null,\"actions\":false,\"layout\":\"MONTH\"}").putString("8", "{\"chips\":\"UNKNOWN\",\"opacity\":50}").commit()
        val old = store.read(7)
        assertFalse(old.add); assertFalse(old.configure); assertTrue(old.header && old.arrows && old.title && old.weekNumbers && old.shifts)
        assertEquals(WidgetLayout.MONTH, old.layout); assertEquals(WidgetChips.FILLED, old.chips)
        assertEquals(50, store.read(8).opacity); assertEquals(WidgetChips.FILLED, store.read(8).chips)
        val value = WidgetSettings(add = false, arrows = false, title = false, weekNumbers = false, weekdays = false, weekend = false, chips = WidgetChips.TEXT, chipTimes = true, shifts = false, shiftStyle = WidgetShiftStyle.CODE)
        store.write(9, value)
        assertEquals(value, store.read(9))
        assertEquals(WidgetShiftStyle.APP, old.shiftStyle)
        preferences.edit().putString("10", "{\"layout\":\"FUTURE\",\"palette\":\"NEON\",\"opacity\":30,\"tasks\":true,\"shiftStyle\":\"STRIPES\"}").commit()
        val future = store.read(10)
        assertEquals(WidgetLayout.DEFAULT, future.layout); assertEquals(WidgetPalette.SYSTEM, future.palette); assertEquals(WidgetShiftStyle.APP, future.shiftStyle)
        assertEquals(30, future.opacity); assertTrue(future.tasks)
    }

    @Test fun monthNavigationIsPerWidgetAndReturnsToTheCurrentMonthNextDay() {
        val today = LocalDate.of(2026, 12, 16)
        store.move(1, 1, today); store.move(1, 1, today); store.move(2, -1, today)
        assertEquals(YearMonth.of(2027, 2), store.month(1, today))
        assertEquals(YearMonth.of(2026, 11), store.month(2, today))
        assertEquals(YearMonth.of(2026, 12), store.month(1, today.plusDays(1)))
        store.move(1, 0, today); assertEquals(YearMonth.of(2026, 12), store.month(1, today))
        store.move(2, 200, today); assertEquals(YearMonth.of(2026, 12), store.month(2, today))
        store.move(2, -1, today); store.remove(2); assertEquals(YearMonth.of(2026, 12), store.month(2, today))
    }

    @Test fun headerNavigatesMonthsAndEveryControlCanBeHidden() {
        val next = YearMonth.now().plusMonths(1)
        val view = render(3, WidgetSettings(layout = WidgetLayout.MONTH), shown = next)
        assertEquals(next.atDay(1).format(Formats.monthTitle(context.resources.configuration.locales[0])), view.findViewById<TextView>(R.id.widget_title).text.toString())
        val application = Shadows.shadowOf(context as Application)
        assertTrue(view.findViewById<View>(R.id.widget_next).performClick())
        val forward = application.broadcastIntents.last()
        assertEquals(CalendarWidgets.MONTH, forward.action); assertEquals(1, forward.getIntExtra("months", 0)); assertEquals(3, forward.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0))
        assertTrue(view.findViewById<View>(R.id.widget_title).performClick())
        assertEquals(0, application.broadcastIntents.last().getIntExtra("months", 9))
        assertTrue(view.findViewById<View>(R.id.widget_add).performClick())
        val add = application.nextStartedActivity
        assertTrue(add.getBooleanExtra("add", false)); assertEquals(next.atDay(1).toString(), add.getStringExtra("date"))
        val hidden = render(4, WidgetSettings(layout = WidgetLayout.MONTH, arrows = false, add = false, configure = false, weekNumbers = false, weekdays = false))
        listOf(R.id.widget_prev, R.id.widget_next, R.id.widget_add, R.id.widget_configure).forEach { assertEquals(View.GONE, hidden.findViewById<View>(it).visibility) }
        assertTrue(texts(hidden, R.id.widget_week_number).isEmpty())
        assertTrue(hidden.findViewById<LinearLayout>(R.id.widget_days).childCount in 4..6)
        assertTrue(texts(render(5, WidgetSettings(layout = WidgetLayout.MONTH)), R.id.widget_week_number).size >= 5)
    }

    @Test fun shiftsAppearAsChipsButNotAsListRows() {
        val first = LocalDate.now().withDayOfMonth(1)
        val plan = ShiftPresets.plan(1, ShiftPresets.models.first(), first, { it })
        val events = ShiftEngine.events(listOf(plan), first.minusDays(7), first.plusMonths(1).plusDays(14))
        val calendars = UserCalendar.defaults() + ShiftEngine.calendars(listOf(plan))
        val view = render(5, WidgetSettings(layout = WidgetLayout.MONTH_AGENDA), events, calendars, 360 to 700)
        val chips = texts(view.findViewById(R.id.widget_days), R.id.widget_chip_text)
        assertTrue(chips.contains("Früh") && chips.contains("Nacht"))
        val nights = events.filter { it.title == "Nacht" }
        val grid = render(12, WidgetSettings(layout = WidgetLayout.MONTH), nights, calendars, 360 to 900)
        val gridStart = first.minusDays(first.dayOfWeek.value - 1L)
        val gridEnd = gridStart.plusDays(7L * (grid.findViewById<LinearLayout>(R.id.widget_days).childCount - 1))
        assertEquals(nights.count { ShiftEngine.dateOf(it) >= gridStart && ShiftEngine.dateOf(it) < gridEnd }, texts(grid, R.id.widget_chip_text).count { it == "Nacht" })
        assertFalse(texts(view.findViewById(R.id.widget_items), R.id.widget_event_title).any { it == "Früh" || it == "Frei" })
        val timed = render(6, WidgetSettings(layout = WidgetLayout.MONTH, chipTimes = true), events, calendars, 360 to 700)
        assertTrue(texts(timed, R.id.widget_chip_text).any { it.startsWith("06:00 Früh") })
        assertTrue(texts(render(7, WidgetSettings(layout = WidgetLayout.MONTH, shifts = false), events, calendars, 360 to 700), R.id.widget_chip_text).isEmpty())
        val dots = render(8, WidgetSettings(layout = WidgetLayout.MONTH, chips = WidgetChips.DOTS), events, calendars, 360 to 700)
        assertTrue(texts(dots, R.id.widget_chip_text).isEmpty()); assertTrue(texts(dots, R.id.widget_day_dots).any { it.isNotEmpty() })
    }

    @Test fun flatMonthGridsNeverCutOffTheirDayNumbers() {
        fun numbers(view: View): List<TextView> = when {
            view.id == R.id.widget_day_number && view is TextView -> listOf(view)
            view is ViewGroup -> (0 until view.childCount).flatMap { numbers(view.getChildAt(it)) }
            else -> emptyList()
        }
        (90..220 step 10).forEach { height ->
            listOf(WidgetChips.DOTS, WidgetChips.FILLED).forEach { style ->
                numbers(render(20 + height, WidgetSettings(layout = WidgetLayout.MONTH, chips = style), size = 340 to height)).filter { it.text.isNotEmpty() }
                    .forEach { assertTrue("$height $style ${it.maxHeight} < ${it.textSize}", it.maxHeight >= it.textSize) }
            }
        }
    }

    @Test fun everyDayCellFitsItsHeightAndSmallWeeksStayVisible() {
        fun cells(view: View): List<LinearLayout> = when {
            view.id == R.id.widget_day_column && view is LinearLayout -> listOf(view)
            view is ViewGroup -> (0 until view.childCount).flatMap { cells(view.getChildAt(it)) }
            else -> emptyList()
        }
        val day = LocalDate.now().withDayOfMonth(12)
        val events = listOf(Event(id = 1, title = "Arzt", start = day.atTime(9, 0).toString(), end = day.atTime(10, 0).toString()))
        (90..260 step 10).forEach { height ->
            listOf(WidgetLayout.MONTH, WidgetLayout.MONTH_AGENDA, WidgetLayout.WEEK).forEach { layout ->
                listOf(WidgetChips.DOTS, WidgetChips.FILLED).forEach { style ->
                    val view = render(40 + height, WidgetSettings(layout = layout, chips = style), events, UserCalendar.defaults(), 340 to height)
                    cells(view).filter { it.minimumHeight > 0 }.forEach { cell ->
                        cell.measure(View.MeasureSpec.makeMeasureSpec(140, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
                        assertTrue("$layout $style $height: ${cell.measuredHeight} > ${cell.minimumHeight}", cell.measuredHeight <= cell.minimumHeight)
                    }
                    if (layout == WidgetLayout.WEEK && height >= 90) assertFalse("$style $height", texts(view, R.id.widget_event_title).any { it.contains("höher") })
                }
            }
        }
    }

    @Test fun monthWithEventsNeverGrowsBeyondTheWidget() {
        val day = LocalDate.of(2026, 12, 22)
        val events = listOf(Event(id = 1, title = "Arzt", start = day.atTime(9, 0).toString(), end = day.atTime(10, 0).toString()))
        (100..420 step 10).forEach { height ->
            listOf(WidgetLayout.MONTH, WidgetLayout.MONTH_AGENDA, WidgetLayout.WEEK).forEach { layout ->
                listOf(YearMonth.of(2026, 12), YearMonth.of(2026, 8)).forEach { month ->
                    val view = render(600 + height, WidgetSettings(layout = layout), events, UserCalendar.defaults(), 340 to height, month)
                    val density = context.resources.displayMetrics.density
                    fun px(value: Int) = (value * density).toInt()
                    view.measure(View.MeasureSpec.makeMeasureSpec(px(340), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(px(height), View.MeasureSpec.EXACTLY))
                    val column = view.findViewById<ViewGroup>(R.id.widget_column_a)
                    val needed = (0 until column.childCount).sumOf { index ->
                        val child = column.getChildAt(index)
                        child.measure(View.MeasureSpec.makeMeasureSpec(px(320), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)); child.measuredHeight
                    }
                    assertTrue("$layout $height $month: $needed", needed <= px(height))
                }
            }
        }
    }

    @Test fun hugeMonthWidgetsKeepChipsShortAndAtMostSixPerDay() {
        val day = LocalDate.now().withDayOfMonth(10)
        val events = (1..12).map { Event(id = it.toLong(), title = "T$it " + "x".repeat(190), start = day.atTime(8 + it % 10, 0).toString(), end = day.atTime(9 + it % 10, 0).toString()) }
        val chips = texts(render(9, WidgetSettings(layout = WidgetLayout.MONTH), events, UserCalendar.defaults(), 900 to 900), R.id.widget_chip_text).filter { it.startsWith("T") }
        assertTrue(chips.size in 1..6)
        assertTrue(chips.all { it.length <= 40 })
    }

    private fun visible(view: View, id: Int): Int = when {
        view.id == id -> if (view.visibility == View.VISIBLE) 1 else 0
        view is ViewGroup -> (0 until view.childCount).sumOf { visible(view.getChildAt(it), id) }
        else -> 0
    }
    private fun cell(view: View, number: String): View? = (view.findViewById<LinearLayout>(R.id.widget_days)).let { grid ->
        (1 until grid.childCount).flatMap { row -> (grid.getChildAt(row) as LinearLayout).let { week -> (0 until week.childCount).map { week.getChildAt(it) } } }
            .firstOrNull { it.findViewById<TextView>(R.id.widget_day_number)?.text?.toString() == number }
    }

    @Test fun shiftsFollowTheChosenStyleAndHolidaysAreHighlighted() {
        val first = LocalDate.now().withDayOfMonth(1)
        val plan = ShiftPresets.plan(1, ShiftPresets.models.first(), first, { it })
        val events = ShiftEngine.events(listOf(plan), first.minusDays(7), first.plusMonths(1).plusDays(14))
        val calendars = UserCalendar.defaults() + ShiftEngine.calendars(listOf(plan))
        fun grid(style: WidgetShiftStyle, app: ShiftStyle = ShiftStyle.CHIP, extra: List<Event> = emptyList()) = CalendarWidgets.render(context, 30, true, AppSettings(theme = ThemeMode.DARK, shiftStyle = app),
            events + extra, calendars, emptyList(), emptyList(), false, emptyList(), WidgetSettings(layout = WidgetLayout.MONTH, shiftStyle = style), 360 to 700, YearMonth.now(), plans = listOf(plan)).apply(context, FrameLayout(context))
        val code = grid(WidgetShiftStyle.CODE)
        assertTrue(texts(code, R.id.widget_chip_text).none { it == "Früh" || it == "Nacht" })
        assertTrue(texts(code, R.id.widget_day_code_text).containsAll(listOf("F", "S", "N", "–")))
        assertTrue(visible(code, R.id.widget_day_code) >= 28)
        val tint = grid(WidgetShiftStyle.TINT)
        assertTrue(texts(tint, R.id.widget_chip_text).isEmpty())
        assertTrue(visible(tint, R.id.widget_day_tint) >= 28)
        assertEquals(0, visible(tint, R.id.widget_day_code))
        assertTrue(texts(grid(WidgetShiftStyle.APP, ShiftStyle.CODE), R.id.widget_day_code_text).contains("F"))
        assertTrue(texts(grid(WidgetShiftStyle.APP, ShiftStyle.CHIP), R.id.widget_chip_text).contains("Früh"))
        val weekday = (10..16).map { first.withDayOfMonth(it) }.first { it.dayOfWeek.value in 1..4 && it != LocalDate.now() }
        val plain = (10..20).map { first.withDayOfMonth(it) }.first { it.dayOfWeek.value in 1..4 && it != LocalDate.now() && it != weekday }
        val holiday = Event(id = -9, title = "Feiertag", start = weekday.atStartOfDay().toString(), end = weekday.plusDays(1).atStartOfDay().toString(), allDay = true, category = Category.HOLIDAY)
        val marked = grid(WidgetShiftStyle.CODE, extra = listOf(holiday))
        assertEquals(android.graphics.Color.rgb(255, 154, 92), cell(marked, weekday.dayOfMonth.toString())!!.findViewById<TextView>(R.id.widget_day_number).currentTextColor)
        assertEquals(android.graphics.Color.rgb(244, 244, 250), cell(marked, plain.dayOfMonth.toString())!!.findViewById<TextView>(R.id.widget_day_number).currentTextColor)
        val description = cell(marked, weekday.dayOfMonth.toString())!!.contentDescription.toString()
        assertTrue(description, listOf("Früh", "Spät", "Nacht", "Frei").any { description.contains(", $it, ") })
    }

    @Test fun crowdedDaysShowHowManyEntriesAreHidden() {
        val day = LocalDate.now().withDayOfMonth(12)
        val events = (1..3).map { Event(id = it.toLong(), title = "T$it", start = day.atTime(8 + it, 0).toString(), end = day.atTime(9 + it, 0).toString(), calendarId = 1) }
        val wide = render(31, WidgetSettings(layout = WidgetLayout.MONTH_AGENDA), events, size = 640 to 300)
        val crowded = cell(wide, "12")!!
        assertEquals(View.VISIBLE, crowded.findViewById<View>(R.id.widget_day_more).visibility)
        assertTrue(crowded.findViewById<TextView>(R.id.widget_day_more).text.toString().startsWith("+"))
        assertEquals(View.GONE, cell(wide, "13")!!.findViewById<View>(R.id.widget_day_more).visibility)
    }

    @Test fun runningMultiDayEventsShowNoStaleStartTime() {
        val today = LocalDate.now()
        val events = listOf(Event(id = 1, title = "Tagung", start = today.minusDays(1).atTime(9, 0).toString(), end = today.plusDays(1).atTime(17, 0).toString(), calendarId = 1),
            Event(id = 2, title = "Nachtdienst", start = today.minusDays(1).atTime(22, 0).toString(), end = today.atTime(23, 59).toString(), calendarId = 1))
        val view = CalendarWidgets.render(context, 33, false, AppSettings(theme = ThemeMode.DARK), events, UserCalendar.defaults(), emptyList(), emptyList(), false,
            options = WidgetSettings(layout = WidgetLayout.AGENDA, calendarNames = false), size = 340 to 420).apply(context, FrameLayout(context))
        assertEquals(setOf("Heute · ganztägig", "Heute · bis 23:59"), texts(view, R.id.widget_event_time).toSet())
    }

    @Test fun agendaShowsTheDateAsTitleAndRelativeDays() {
        val today = LocalDate.now()
        val locale = context.resources.configuration.locales[0]
        val events = listOf(Event(id = 1, title = "Seit gestern", start = today.minusDays(1).atStartOfDay().toString(), end = today.plusDays(1).atStartOfDay().toString(), allDay = true, calendarId = 1),
            Event(id = 2, title = "Arzt", start = today.plusDays(1).atTime(15, 0).toString(), end = today.plusDays(1).atTime(16, 0).toString(), calendarId = 1),
            Event(id = 3, title = "Später", start = today.plusDays(4).atTime(9, 0).toString(), end = today.plusDays(4).atTime(10, 0).toString(), calendarId = 1))
        val view = CalendarWidgets.render(context, 32, false, AppSettings(theme = ThemeMode.DARK), events, UserCalendar.defaults(), emptyList(), emptyList(), false,
            options = WidgetSettings(layout = WidgetLayout.AGENDA, calendarNames = false), size = 340 to 420).apply(context, FrameLayout(context))
        assertEquals(today.format(Formats.pattern(locale, "MMMMEEEd")), view.findViewById<TextView>(R.id.widget_title).text.toString())
        assertEquals(View.GONE, view.findViewById<View>(R.id.widget_subtitle).visibility)
        assertEquals(listOf("Heute · ganztägig", "Morgen · 15:00", today.plusDays(4).format(Formats.pattern(locale, "EEEddMM")) + " · 09:00"), texts(view, R.id.widget_event_time))
        assertEquals(View.GONE, view.findViewById<View>(R.id.widget_event_check).visibility)
    }

    @Test fun wideWidgetsPlaceListBesideTheMonthAndSmallSizesStillRender() {
        val wide = render(9, WidgetSettings(layout = WidgetLayout.MONTH_AGENDA), size = 640 to 300)
        assertSame(wide.findViewById<View>(R.id.widget_column_a), wide.findViewById<View>(R.id.widget_days).parent)
        assertSame(wide.findViewById<View>(R.id.widget_column_b), wide.findViewById<View>(R.id.widget_items).parent.parent)
        assertEquals(LinearLayout.HORIZONTAL, (wide.findViewById<View>(R.id.widget_column_a).parent as LinearLayout).orientation)
        val tall = render(10, WidgetSettings(layout = WidgetLayout.MONTH_AGENDA), size = 340 to 520)
        assertNull(tall.findViewById<View>(R.id.widget_column_b))
        assertSame(tall.findViewById<View>(R.id.widget_column_a), tall.findViewById<View>(R.id.widget_items).parent.parent)
        listOf(160 to 220, 120 to 100, 900 to 900).forEach { size -> WidgetLayout.entries.forEach { layout -> WidgetShiftStyle.entries.forEach { style -> render(11, WidgetSettings(layout = layout, shiftStyle = style, tasks = true), size = size) } } }
    }

    @Test fun pickerPreviewsInflateAndAreSavedAsImages() = previews("de")
    @Config(qualifiers = "en-rGB-xhdpi") @Test fun englishPickerPreviews() = previews("en")
    private fun previews(language: String) {
        val first = LocalDate.now().withDayOfMonth(1)
        val plan = ShiftPresets.plan(1, ShiftPresets.models.first(), first, { it })
        val events = ShiftEngine.events(listOf(plan), first.minusDays(7), first.plusMonths(1).plusDays(14)) + Event(id = 5, title = "Team", start = first.plusDays(9).atTime(9, 30).toString(), end = first.plusDays(9).atTime(10, 30).toString(), calendarId = 2) +
            Event(id = 6, title = "Arzt", start = LocalDate.now().plusDays(1).atTime(15, 0).toString(), end = LocalDate.now().plusDays(1).atTime(16, 0).toString(), calendarId = 1)
        val calendars = UserCalendar.defaults() + ShiftEngine.calendars(listOf(plan))
        listOf("live_month" to (WidgetSettings(layout = WidgetLayout.MONTH, opacity = 80) to (320 to 360)), "live_both" to (WidgetSettings(opacity = 80) to (320 to 520)), "live_wide" to (WidgetSettings(opacity = 80) to (640 to 300))).forEach { (name, setup) ->
            val view = render(20, setup.first, events, calendars, setup.second)
            save(view, setup.second, language, name)
        }
        val tasks = listOf(CalendarTask(id = 1, title = "Müll rausbringen", due = LocalDate.now().toString(), calendarId = 1), CalendarTask(id = 2, title = "Geschenk besorgen", due = LocalDate.now().plusDays(2).toString(), calendarId = 2))
        listOf(Triple("live_code", WidgetSettings(opacity = 80, shiftStyle = WidgetShiftStyle.CODE), AppSettings(theme = ThemeMode.DARK)) to (320 to 520),
            Triple("live_tint_light", WidgetSettings(layout = WidgetLayout.MONTH, shiftStyle = WidgetShiftStyle.TINT), AppSettings(theme = ThemeMode.LIGHT)) to (320 to 360),
            Triple("live_agenda", WidgetSettings(layout = WidgetLayout.AGENDA, tasks = true, opacity = 90), AppSettings(theme = ThemeMode.DARK)) to (320 to 300),
            Triple("live_week_light", WidgetSettings(layout = WidgetLayout.WEEK, tasks = true, shiftStyle = WidgetShiftStyle.CODE), AppSettings(theme = ThemeMode.LIGHT)) to (360 to 300),
            Triple("live_glass", WidgetSettings(opacity = 25, palette = WidgetPalette.DARK, ink = WidgetInk.LIGHT, corners = 28, shiftStyle = WidgetShiftStyle.TINT), AppSettings(theme = ThemeMode.DARK)) to (640 to 300)).forEach { (setup, size) ->
            val view = CalendarWidgets.render(context, 21, true, setup.third, events, calendars, emptyList(), tasks, false, emptyList(), setup.second, size, YearMonth.now(), plans = listOf(plan)).apply(context, FrameLayout(context))
            save(view, size, language, setup.first)
        }
        listOf(Triple("month", R.layout.widget_preview_month, 300 to 320), Triple("agenda", R.layout.widget_preview_agenda, 300 to 250), Triple("next", R.layout.widget_preview_next, 250 to 64), Triple("countdown", R.layout.widget_preview_countdown, 200 to 120)).forEach { (name, layout, size) ->
            assertTrue(save(RemoteViews(context.packageName, layout).apply(context, FrameLayout(context)), size, language, "widget_preview_$name"))
        }
    }
    private fun save(view: View, size: Pair<Int, Int>, language: String, name: String): Boolean {
        val density = context.resources.displayMetrics.density
        val width = (size.first * density).toInt(); val height = (size.second * density).toInt()
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
        view.layout(0, 0, width, height)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        File("build/widget-previews/$language").apply { mkdirs() }.resolve("$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return android.graphics.Color.alpha(bitmap.getPixel(width / 2, height / 2)) > 150
    }
}

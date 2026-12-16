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
        val value = WidgetSettings(add = false, arrows = false, title = false, weekNumbers = false, weekdays = false, weekend = false, chips = WidgetChips.TEXT, chipTimes = true, shifts = false)
        store.write(9, value)
        assertEquals(value, store.read(9))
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

    @Test fun wideWidgetsPlaceListBesideTheMonthAndSmallSizesStillRender() {
        val wide = render(9, WidgetSettings(layout = WidgetLayout.MONTH_AGENDA), size = 640 to 300)
        val days = wide.findViewById<View>(R.id.widget_days)
        assertSame(days.parent, wide.findViewById<View>(R.id.widget_items).parent)
        assertEquals(LinearLayout.HORIZONTAL, (days.parent as LinearLayout).orientation)
        val tall = render(10, WidgetSettings(layout = WidgetLayout.MONTH_AGENDA), size = 340 to 520)
        assertEquals(LinearLayout.VERTICAL, (tall.findViewById<View>(R.id.widget_days).parent as LinearLayout).orientation)
        listOf(160 to 220, 120 to 100, 900 to 900).forEach { size -> WidgetLayout.entries.forEach { layout -> render(11, WidgetSettings(layout = layout), size = size) } }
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

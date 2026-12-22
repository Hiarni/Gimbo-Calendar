package de.luma.calendar

import android.app.Application
import android.appwidget.AppWidgetManager
import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.test.core.app.ApplicationProvider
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
import java.time.LocalDate
import java.time.YearMonth

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "de-rDE-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WidgetWeekCountdownTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val store get() = WidgetSettingsStore(context)
    @Before fun clear() { context.getSharedPreferences("widget-settings", 0).edit().clear().commit() }
    private fun texts(view: View, id: Int): List<String> = when {
        view.id == id && view is TextView -> listOf(view.text.toString())
        view is ViewGroup -> (0 until view.childCount).flatMap { texts(view.getChildAt(it), id) }
        else -> emptyList()
    }

    @Test fun weekPagingIsPerWidgetBoundedAndResetsNextDay() {
        val today = LocalDate.of(2026, 12, 17)
        store.moveWeek(1, 1, today); store.moveWeek(1, 1, today); store.moveWeek(2, -1, today)
        assertEquals(today.plusWeeks(2), store.week(1, today))
        assertEquals(today.minusWeeks(1), store.week(2, today))
        assertEquals(today.plusDays(1), store.week(1, today.plusDays(1)))
        store.moveWeek(1, 0, today); assertEquals(today, store.week(1, today))
        store.moveWeek(2, 54, today); assertEquals(today, store.week(2, today))
        store.moveWeek(2, 52, today); assertEquals(today.plusWeeks(52), store.week(2, today))
        store.moveWeek(2, 0, today)
        store.moveWeek(2, -52, today); assertEquals(today.minusWeeks(52), store.week(2, today))
        store.moveWeek(2, -1, today); assertEquals(today, store.week(2, today))
        store.moveWeek(3, 1, today); store.move(3, 1, today); store.remove(3)
        assertEquals(today, store.week(3, today)); assertEquals(YearMonth.from(today), store.month(3, today))
    }

    @Test fun weekHeaderPagesByWeekAndTitleReturnsToCurrentWeek() {
        val shown = LocalDate.now().plusWeeks(1)
        val view = CalendarWidgets.render(context, 4, false, AppSettings(theme = ThemeMode.DARK), emptyList(), UserCalendar.defaults(), emptyList(), emptyList(), false,
            options = WidgetSettings(layout = WidgetLayout.WEEK), size = 340 to 420, week = shown).apply(context, FrameLayout(context))
        val start = shown.minusDays(shown.dayOfWeek.value - 1L)
        assertTrue(view.findViewById<TextView>(R.id.widget_title).text.toString().startsWith("KW "))
        assertEquals((0L..6L).map { start.plusDays(it).dayOfMonth.toString() }, texts(view.findViewById(R.id.widget_days), R.id.widget_day_number).takeLast(7))
        listOf(R.id.widget_prev, R.id.widget_next).forEach { assertEquals(View.VISIBLE, view.findViewById<View>(it).visibility) }
        val application = Shadows.shadowOf(context as Application)
        assertTrue(view.findViewById<View>(R.id.widget_next).performClick())
        val forward = application.broadcastIntents.last()
        assertEquals(CalendarWidgets.WEEK, forward.action); assertEquals(1, forward.getIntExtra("weeks", 0)); assertEquals(4, forward.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0))
        assertTrue(view.findViewById<View>(R.id.widget_title).performClick())
        assertEquals(0, application.broadcastIntents.last().getIntExtra("weeks", 9))
        assertTrue(view.findViewById<View>(R.id.widget_add).performClick())
        assertEquals(start.toString(), application.nextStartedActivity.getStringExtra("date"))
        val current = CalendarWidgets.render(context, 5, false, AppSettings(), emptyList(), UserCalendar.defaults(), emptyList(), emptyList(), false,
            options = WidgetSettings(layout = WidgetLayout.WEEK), size = 640 to 200, week = LocalDate.now()).apply(context, FrameLayout(context))
        assertTrue(current.findViewById<View>(R.id.widget_title).performClick())
        assertEquals(LocalDate.now().toString(), application.nextStartedActivity.getStringExtra("date"))
    }

    @Test fun countdownCountsDaysAndRollsYearlyEventsOver() {
        val today = LocalDate.of(2026, 12, 17)
        val birthday = Event(id = 5, title = "Anna", start = "2000-03-10T00:00", end = "2000-03-11T00:00", allDay = true, category = Category.BIRTHDAY, repeat = Repeat.YEARLY, birthYear = 2000)
        val yesterday = Event(id = 6, title = "Jahrestag", start = "2020-12-16T00:00", end = "2020-12-17T00:00", allDay = true, repeat = Repeat.YEARLY)
        val linked = listOf(2027, 2028).map { Event(id = -100L - it, title = "Feier", start = "$it-01-05T18:00", end = "$it-01-05T20:00", calendarId = -7) }
        val events = listOf(birthday, yesterday) + linked
        fun target(options: WidgetSettings, day: LocalDate = today) = CalendarWidgets.countdownTarget(options, events, emptyList(), day)
        assertEquals("🎈 Anna (27)" to LocalDate.of(2027, 3, 10), target(WidgetSettings(countdownEvent = 5)))
        assertEquals(LocalDate.of(2027, 12, 16), target(WidgetSettings(countdownEvent = 6))?.second)
        assertEquals(LocalDate.of(2026, 12, 16), target(WidgetSettings(countdownEvent = 6), LocalDate.of(2026, 12, 16))?.second)
        assertEquals(LocalDate.of(2028, 1, 5), target(WidgetSettings(countdownEvent = -2027, countdownCalendar = -7, countdownTitle = "Feier"), LocalDate.of(2027, 1, 6))?.second)
        assertEquals("Weg" to LocalDate.of(2027, 1, 1), target(WidgetSettings(countdownEvent = 99, countdownTitle = "Weg", countdownDate = "2027-01-01")))
        assertEquals("Urlaub" to LocalDate.of(2026, 12, 29), target(WidgetSettings(countdownTitle = "Urlaub", countdownDate = "2026-12-29")))
        assertNull(target(WidgetSettings()))
        val election = Event(id = 7, title = "Wahl", start = "2026-03-12T00:00", end = "2026-03-13T00:00", allDay = true, repeat = Repeat.YEARLY, interval = 2)
        assertEquals(LocalDate.of(2028, 3, 12), CalendarWidgets.countdownTarget(WidgetSettings(countdownEvent = 7, countdownTitle = "Wahl", countdownDate = "2026-03-12"), listOf(election), emptyList(), LocalDate.of(2026, 3, 13))?.second)
        assertEquals("Heute!", CalendarWidgets.countdownLabel(context, 0))
        assertEquals("Morgen", CalendarWidgets.countdownLabel(context, 1))
        assertEquals("Vorbei", CalendarWidgets.countdownLabel(context, -3))
        val value = WidgetSettings(countdownEvent = -2027, countdownCalendar = -7, countdownTitle = "Feier", countdownDate = "2027-01-05", opacity = 40)
        store.write(8, value); assertEquals(value, store.read(8))
        store.write(9, WidgetSettings()); assertNull(store.read(9).countdownEvent); assertNull(store.read(9).countdownDate)
    }

    @Test fun countdownWidgetRendersAllSizesAndOpensTheTargetDate() {
        val tomorrow = LocalDate.now().plusDays(1)
        val options = WidgetSettings(countdownTitle = "Ausflug", countdownDate = tomorrow.toString())
        val application = Shadows.shadowOf(context as Application)
        listOf(250 to 160, 320 to 60, 640 to 120, 120 to 100).forEach { size ->
            val view = CalendarWidgets.renderCountdown(context, 6, AppSettings(), emptyList(), emptyList(), options, size).apply(context, FrameLayout(context))
            assertEquals("Morgen", view.findViewById<TextView>(R.id.countdown_value).text.toString())
            assertTrue(view.findViewById<TextView>(R.id.countdown_title).text.toString().startsWith("Ausflug"))
            assertTrue(view.findViewById<View>(R.id.widget_root).performClick())
            assertEquals(tomorrow.toString(), application.nextStartedActivity.getStringExtra("date"))
        }
        val empty = CalendarWidgets.renderCountdown(context, 7, AppSettings(), emptyList(), emptyList(), WidgetSettings(), 250 to 160).apply(context, FrameLayout(context))
        assertEquals("Tippen, um ein Ziel zu wählen", empty.findViewById<TextView>(R.id.countdown_title).text.toString())
        assertTrue(empty.findViewById<View>(R.id.widget_root).performClick())
        assertEquals(WidgetConfigurationActivity::class.java.name, application.nextStartedActivity.component?.className)
    }
}

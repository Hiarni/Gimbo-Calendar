package de.luma.calendar

import android.content.Context
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.test.core.app.ApplicationProvider
import de.luma.calendar.model.*
import de.luma.calendar.widget.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.YearMonth

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "de-rDE-xhdpi")
class WidgetControlTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val today = LocalDate.now()

    private fun render(options: WidgetSettings, size: Pair<Int, Int>, tasks: List<CalendarTask> = emptyList(), notes: List<CalendarNote> = emptyList(), events: List<Event> = emptyList(), shown: YearMonth = YearMonth.from(today)) =
        CalendarWidgets.render(context, 70, true, AppSettings(theme = ThemeMode.DARK), events, UserCalendar.defaults(), emptyList(), tasks, false, options = options, size = size, shown = shown, week = today, notes = notes)
            .apply(context, FrameLayout(context))

    private fun titles(root: View, container: Int): List<String> = (root.findViewById<ViewGroup>(container) ?: return emptyList()).let { group ->
        (0 until group.childCount).mapNotNull { group.getChildAt(it).findViewById<TextView>(R.id.widget_event_title)?.text?.toString() }
    }

    @Test fun newSettingsSurviveSavingAndOldScalesCarryOver() {
        val store = WidgetSettingsStore(context)
        val value = WidgetSettings(left = listOf(WidgetPart.MONTH, WidgetPart.EVENTS), right = listOf(WidgetPart.NOTES, WidgetPart.TASKS), ratio = 40, split = 70,
            textScale = 90, headerScale = 150, listScale = 120, background = 0xFF112233, foregroundColor = 0xFFFFEEDD, accentColor = 0xFF00AA88, weekendColor = 0xFFFF0000,
            sectionTitles = false, endTimes = true, dayHeaders = true, titleLines = 3, outsideDays = false, taskDueOnly = true, notesPinnedOnly = true, titleAlign = WidgetTitleAlign.CENTER)
        store.write(71, value)
        assertEquals(value, store.read(71))
        context.getSharedPreferences("widget-settings", Context.MODE_PRIVATE).edit().putString("72", """{"textScale":130,"opacity":60}""").commit()
        assertEquals(listOf(130, 130, 130), store.read(72).let { listOf(it.textScale, it.headerScale, it.listScale) })
        assertNull(store.read(72).left)
        assertTrue(runCatching { store.write(73, WidgetSettings(left = listOf(WidgetPart.MONTH), right = listOf(WidgetPart.WEEK))) }.isFailure)
        assertTrue(runCatching { store.write(73, WidgetSettings(left = emptyList())) }.isFailure)
        assertTrue(runCatching { store.write(73, WidgetSettings(background = 0x112233)) }.isFailure)
    }

    @Test fun customBackgroundIsUsedAndInkFollowsIt() {
        val dark = render(WidgetSettings(left = listOf(WidgetPart.EVENTS), background = 0xFF0A3D2E, opacity = 80), 340 to 300,
            events = listOf(Event(id = 1, title = "Termin", start = today.plusDays(1).atTime(9, 0).toString(), end = today.plusDays(1).atTime(10, 0).toString(), calendarId = 1)))
        assertEquals(PorterDuffColorFilter(0xFF0A3D2E.toInt(), PorterDuff.Mode.SRC_ATOP), dark.findViewById<ImageView>(R.id.widget_surface).colorFilter)
        assertEquals(80 * 255 / 100, dark.findViewById<ImageView>(R.id.widget_surface).imageAlpha)
        assertTrue(android.graphics.Color.luminance(dark.findViewById<TextView>(R.id.widget_event_title).currentTextColor) > .5f)
        val light = render(WidgetSettings(left = listOf(WidgetPart.EVENTS), background = 0xFFFFF4D6, foregroundColor = 0xFF5A1E00), 340 to 300)
        assertEquals(0xFF5A1E00.toInt(), light.findViewById<TextView>(R.id.widget_event_title).currentTextColor)
    }

    @Test fun plannerCombinesCalendarEventsTasksAndNotesInTwoColumns() {
        val tasks = listOf(CalendarTask(id = 1, title = "Einkaufen", due = today.toString()), CalendarTask(id = 2, title = "Erledigt", completed = true))
        val notes = listOf(CalendarNote(id = 5, title = "Ideen", body = "Garten"), CalendarNote(id = 6, title = "Alt", archived = true),
            CalendarNote(id = 7, kind = NoteKind.CHECKLIST, title = "Liste", items = listOf(NoteItem(text = "a", checked = true), NoteItem(text = "b")), pinned = true))
        val view = render(WidgetSettings(left = listOf(WidgetPart.MONTH, WidgetPart.EVENTS), right = listOf(WidgetPart.TASKS, WidgetPart.NOTES), ratio = 60), 640 to 420, tasks, notes)
        val right = view.findViewById<ViewGroup>(R.id.widget_column_b)
        assertNotNull(right.findViewById<View>(R.id.widget_tasks))
        assertNotNull(right.findViewById<View>(R.id.widget_notes))
        assertNotNull(view.findViewById<ViewGroup>(R.id.widget_column_a).findViewById<View>(R.id.widget_days))
        assertEquals(listOf("Einkaufen"), titles(view, R.id.widget_tasks))
        assertEquals(listOf("Liste", "Ideen"), titles(view, R.id.widget_notes).sortedBy { it != "Liste" })
        assertEquals(View.VISIBLE, view.findViewById<View>(R.id.widget_section_title).visibility)
        val narrow = render(WidgetSettings(left = listOf(WidgetPart.EVENTS), right = listOf(WidgetPart.TASKS)), 200 to 400, tasks)
        assertNull(narrow.findViewById<View>(R.id.widget_column_b))
        assertEquals(listOf("Einkaufen"), titles(narrow, R.id.widget_tasks))
        val cramped = render(WidgetSettings(left = listOf(WidgetPart.MONTH), right = listOf(WidgetPart.TASKS), ratio = 60), 340 to 420, tasks)
        assertNull(cramped.findViewById<View>(R.id.widget_column_b))
        val pinned = render(WidgetSettings(left = listOf(WidgetPart.NOTES), notesPinnedOnly = true), 340 to 400, notes = notes)
        assertEquals(listOf("Liste"), titles(pinned, R.id.widget_notes))
    }

    @Test fun noteTapOpensThatNote() {
        val intent = Shadows.shadowOf(CalendarWidgets.open(context, today, page = "tasks", noteId = 42)).savedIntent
        assertEquals(42L, intent.getLongExtra("noteId", -1))
        assertFalse(Shadows.shadowOf(CalendarWidgets.open(context, today)).savedIntent.hasExtra("noteId"))
    }

    @Test fun separateTextSizesAndListOptionsApply() {
        val event = Event(id = 1, title = "Lang", start = today.plusDays(1).atTime(9, 0).toString(), end = today.plusDays(1).atTime(10, 30).toString(), calendarId = 1)
        val big = render(WidgetSettings(left = listOf(WidgetPart.EVENTS), listScale = 150, headerScale = 70, endTimes = true, dayHeaders = true, titleLines = 2), 340 to 420, events = listOf(event))
        val small = render(WidgetSettings(left = listOf(WidgetPart.EVENTS)), 340 to 420, events = listOf(event))
        val title = { v: View -> v.findViewById<TextView>(R.id.widget_event_title) }
        assertEquals(1.5f, title(big).textSize / title(small).textSize, .01f)
        assertTrue(big.findViewById<TextView>(R.id.widget_title).textSize < small.findViewById<TextView>(R.id.widget_title).textSize)
        assertEquals(2, title(big).maxLines)
        assertTrue(big.findViewById<TextView>(R.id.widget_event_time).text.contains("09:00–10:30"))
        assertNotNull(big.findViewById<View>(R.id.widget_list_day))
        assertNull(small.findViewById<View>(R.id.widget_list_day))
    }

    @Test fun outsideDaysCanBeHidden() {
        val month = (0L..11L).map { YearMonth.from(today).plusMonths(it) }.first { it.atDay(1).dayOfWeek != java.time.DayOfWeek.MONDAY }
        fun firstCell(outside: Boolean) = render(WidgetSettings(left = listOf(WidgetPart.MONTH), outsideDays = outside, weekdays = false), 340 to 420, shown = month)
            .findViewById<ViewGroup>(R.id.widget_days).getChildAt(0).findViewById<TextView>(R.id.widget_day_number).text.toString()
        assertEquals("", firstCell(false))
        assertNotEquals("", firstCell(true))
    }
}

package de.luma.calendar

import android.app.Application
import de.luma.calendar.data.CalendarFiles
import de.luma.calendar.integrations.TaskExchange
import de.luma.calendar.model.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.*
import java.util.Locale
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class TaskPlanningTest {
    private val today = LocalDate.of(2026, 12, 17)

    @Test fun quickTaskReadsDateTimeAndImportanceButKeepsPlainTasksUndated() {
        val full = TaskQuickAdd.parse("Steuer morgen 9 Uhr !", today, Locale.GERMAN, 2)!!
        assertEquals("Steuer", full.title); assertEquals("2026-12-18", full.due); assertEquals("09:00", full.reminderTime); assertTrue(full.important); assertEquals(2L, full.calendarId)
        val plain = TaskQuickAdd.parse("Milch kaufen", today, Locale.GERMAN, 1)!!
        assertNull(plain.due); assertNull(plain.reminderTime); assertFalse(plain.important)
        val timed = TaskQuickAdd.parse("Call Anna at 3pm", today, Locale.ENGLISH, 1)!!
        assertEquals(today.toString(), timed.due); assertEquals("15:00", timed.reminderTime)
        assertNull(TaskQuickAdd.parse("  !  ", today, Locale.GERMAN, 1))
        full.checked(); plain.checked(); timed.checked()
    }

    @Test fun tasksAreGroupedByDueDayWithImportantFirst() {
        val tasks = listOf(
            CalendarTask(1, "Later", "2026-12-30"), CalendarTask(2, "Old", "2026-12-10"), CalendarTask(3, "Today", today.toString()),
            CalendarTask(4, "Star today", today.toString(), important = true), CalendarTask(5, "Tomorrow", "2026-12-18"), CalendarTask(6, "Free"), CalendarTask(7, "Done", completed = true))
        val groups = TaskGroups.group(tasks, today)
        assertEquals(listOf(TaskSection.OVERDUE, TaskSection.TODAY, TaskSection.TOMORROW, TaskSection.LATER, TaskSection.UNDATED, TaskSection.DONE), groups.keys.toList())
        assertEquals(listOf(4L, 3L), groups[TaskSection.TODAY]!!.map { it.id })
        assertEquals(listOf(2L), groups[TaskSection.OVERDUE]!!.map { it.id })
    }

    @Test fun postponingMovesOnlySingleOpenTasks() {
        val task = CalendarTask(1, "Bills", "2026-12-10", reminderTime = "08:00")
        val moved = task.postponed(today.plusDays(1))
        assertEquals("2026-12-18", moved.due); assertEquals("2026-12-18", moved.anchor); assertEquals("08:00", moved.reminderTime)
        assertThrows(IllegalArgumentException::class.java) { CalendarTask(2, "Plants", "2026-12-17", repeat = Repeat.WEEKLY).postponed(today.plusDays(1)) }
        assertThrows(IllegalArgumentException::class.java) { CalendarTask(3, "Done", completed = true).postponed(today) }
        assertThrows(IllegalArgumentException::class.java) { CalendarTask(4, "Long", notes = "x".repeat(CalendarTask.MAX_NOTES + 1)).checked() }
    }

    @Test fun freeSlotSkipsBusyTimesAndRoundsToQuarterHours() {
        fun at(time: String) = today.atTime(LocalTime.parse(time))
        val busy = listOf(at("09:00") to at("10:00"), at("10:30") to at("11:10"))
        assertEquals(LocalTime.of(10, 0), DayPlan.freeSlot(busy, today, at("08:50"), 30))
        assertEquals(LocalTime.of(11, 15), DayPlan.freeSlot(busy, today, at("08:50"), 60))
        assertEquals(LocalTime.of(8, 0), DayPlan.freeSlot(busy, today.plusDays(1), at("08:50"), 60))
        assertEquals(LocalTime.of(14, 15), DayPlan.freeSlot(emptyList(), today, at("14:01"), 60))
        assertEquals(LocalTime.of(22, 45), DayPlan.freeSlot(emptyList(), today, at("22:40"), 60))
        assertEquals(at("09:15"), DayPlan.roundUp(at("09:15")))
        assertEquals(at("10:00"), DayPlan.roundUp(at("09:45").plusSeconds(1)))
    }

    @Test fun notesConvertBetweenTextAndChecklistKeepingCheckedState() {
        val items = NoteConvert.toChecklist("☑ Milch\n- Brot\n\n[ ] Kaffee", emptyList())
        assertEquals(listOf("Milch" to true, "Brot" to false, "Kaffee" to false), items.map { it.text to it.checked })
        val text = NoteConvert.toText("Einkauf", items)
        assertEquals("Einkauf\n☑ Milch\n☐ Brot\n☐ Kaffee", text)
        assertEquals(listOf("Brot", "Kaffee", "Milch"), NoteConvert.checkedLast(items).map { it.text })
        assertEquals(listOf("Brot", "Kaffee"), NoteConvert.withoutChecked(items).map { it.text })
        assertEquals(200, NoteConvert.toChecklist(List(250) { "x$it" }.joinToString("\n"), emptyList()).size)
    }

    @Test fun backupAndTaskFilesCarryImportanceAndNotesAndOldFilesStillRead() {
        val task = CalendarTask(title = "Steuer", due = "2026-12-18", important = true, notes = "Belege; Ordner, blau\nZweite Zeile").checked()
        val text = CalendarFiles.backup(emptyList(), UserCalendar.defaults(), tasks = listOf(task))
        assertEquals(task, CalendarFiles.readCalendarBackup(text).tasks.single())
        val old = JSONObject(text).apply { getJSONArray("tasks").getJSONObject(0).apply { remove("important"); remove("notes") } }
        val legacy = CalendarFiles.readCalendarBackup(old.toString()).tasks.single()
        assertFalse(legacy.important); assertEquals("", legacy.notes)
        val ics = TaskExchange.write(listOf(task.copy(id = 3)), emptyList(), UUID.randomUUID().toString())
        assertTrue(ics.contains("PRIORITY:1"))
        assertEquals(task, TaskExchange.scan(ics, 1).first.single().task)
    }

    @Test fun conversionThatWouldCutTextIsRefused() {
        assertTrue(NoteConvert.fitsChecklist("Brot\nMilch", emptyList()))
        assertFalse(NoteConvert.fitsChecklist("x".repeat(501), emptyList()))
        assertFalse(NoteConvert.fitsChecklist((1..201).joinToString("\n") { "P$it" }, emptyList()))
        assertFalse(NoteConvert.fitsText("", List(60) { NoteItem(text = "y".repeat(400)) }))
        assertTrue(NoteConvert.fitsText("", List(10) { NoteItem(text = "y".repeat(400)) }))
    }

    @Test fun onlyNoteOrImportanceChangesAreSeenByTheTaskFingerprint() {
        val plain = CalendarTask(id = 1, title = "Steuer", calendarId = 1)
        assertEquals(TaskExchange.fingerprint(plain), TaskExchange.fingerprint(plain.copy()))
        assertFalse(JSONObject(TaskExchange.fingerprint(plain)).has("notes"))
        assertNotEquals(TaskExchange.fingerprint(plain), TaskExchange.fingerprint(plain.copy(notes = "Belege")))
        assertNotEquals(TaskExchange.fingerprint(plain), TaskExchange.fingerprint(plain.copy(important = true)))
    }
}

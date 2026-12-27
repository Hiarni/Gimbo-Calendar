package de.luma.calendar

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import de.luma.calendar.data.*
import de.luma.calendar.integrations.*
import de.luma.calendar.model.*
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class AuditFixesTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private fun d(v: String) = LocalDate.parse(v)
    private fun plan(breaks: List<ShiftBreak> = emptyList(), overrides: Map<String, String> = emptyMap()) =
        ShiftPresets.plan(1, ShiftPresets.models.first(), d("2026-01-01"), { it }).let { it.copy(types = it.types + ShiftPresets.types.getValue("R"), breaks = breaks, overrides = overrides) }.checked()
    private fun codes(p: ShiftPlan, from: String, days: Int) = p.days(d(from), d(from).plusDays(days.toLong())).joinToString("") { it.type?.id ?: "." }

    @Test fun savingAnOldDraftKeepsDayChangesMadeOutsideTheEditor() {
        val initial = plan()
        val stored = initial.withDays(d("2026-12-24"), d("2026-12-24"), "U")
        val edited = initial.copy(name = "Neu").withDays(d("2026-12-01"), d("2026-12-01"), "K")
        val saved = edited.mergedDays(initial, stored).checked()
        assertEquals("Neu", saved.name)
        assertEquals("U", saved.overrides["2026-12-24"]); assertEquals("K", saved.overrides["2026-12-01"])
        val cleared = initial.copy(overrides = mapOf("2026-12-24" to "U")).let { base -> base.copy(overrides = emptyMap()).mergedDays(base, base.withDays(d("2026-12-31"), d("2026-12-31"), "U")) }
        assertNull(cleared.overrides["2026-12-24"]); assertEquals("U", cleared.overrides["2026-12-31"])
    }

    @Test fun choosingTheStartAfterTheSecondSpecialPhaseKeepsEarlierMonths() {
        val regie = ShiftBreak("Regie", "2026-03-02", 3, ShiftEvery.MONTHS, 21, listOf("R"), position = 3)
        val p = plan(listOf(regie))
        val changed = p.withPositionAt(d("2026-07-10"), 0)
        assertEquals(0, changed.positionAt(d("2026-07-10")))
        assertEquals(codes(p, "2026-01-01", 150), codes(changed, "2026-01-01", 150))
        assertEquals(2, changed.breaks.size)
        assertEquals(3, changed.breaks.first().position)
        assertEquals(1, changed.withPositionAt(d("2026-07-10"), 1).positionAt(d("2026-07-10")))
        assertEquals(2, changed.withPositionAt(d("2026-07-10"), 1).breaks.size)
        val monthEnd = plan(listOf(regie.copy(first = "2026-01-31", every = 1, days = 7)))
        val moved = monthEnd.withPositionAt(d("2026-03-20"), 0)
        assertEquals(2, moved.breaks.size)
        assertEquals(0, moved.positionAt(d("2026-03-20")))
        assertEquals(codes(monthEnd, "2026-01-01", 58), codes(moved, "2026-01-01", 58))
        assertEquals(codes(monthEnd, "2026-03-28", 120).filter { it == 'R' }.length, codes(moved, "2026-03-28", 120).filter { it == 'R' }.length)
        val reread = ShiftCodec.read(ShiftCodec.json(changed))
        assertEquals(codes(changed, "2026-01-01", 400), codes(reread, "2026-01-01", 400))
    }

    @Test fun unreadableShiftPlansSurviveTheNextSave() {
        val file = java.io.File(context.filesDir, "shifts.json")
        val good = ShiftCodec.json(listOf(plan()))
        file.writeText(good.put(org.json.JSONObject().put("id", 7).put("name", "kaputt")).toString())
        val store = ShiftStore(context)
        assertEquals(1, store.read().size)
        store.write(store.read() + plan().copy(id = 2, name = "Zwei"))
        val stored = JSONArray(file.readText())
        assertEquals(3, stored.length()); assertEquals("kaputt", stored.getJSONObject(2).getString("name"))
        assertEquals(2, store.read().size)
        assertTrue(context.filesDir.listFiles().orEmpty().any { it.name.startsWith("shifts-unreadable-") })
        file.delete(); context.filesDir.listFiles().orEmpty().filter { it.name.startsWith("shifts-unreadable-") }.forEach { it.delete() }
    }

    @Test fun icsKeepsBirthdaysAndTheirCalendar() {
        val calendars = UserCalendar.defaults()
        val birthday = Event(id = 9, title = "Anna", start = "2026-05-04T00:00", end = "2026-05-05T00:00", allDay = true, category = Category.BIRTHDAY, calendarId = 4, birthYear = 1990, repeat = Repeat.YEARLY)
        val back = IcsFiles.read(IcsFiles.write(listOf(birthday), calendars, emptyList()))
        assertEquals(Category.BIRTHDAY, back.events.single().category)
        assertEquals(1990, back.events.single().birthYear)
        assertEquals(Category.BIRTHDAY, back.calendars.single().defaultCategory)
        val db = CalendarDatabase.memoryBuilder(context).build()
        runBlocking {
            if (db.calendars().all().isEmpty()) UserCalendar.defaults().forEach { db.calendars().insert(it) }
            val recoloured = db.calendars().all().single { it.defaultCategory == Category.BIRTHDAY }.copy(color = 0xFF112233)
            db.calendars().update(recoloured)
            CalendarRepository(db).import(back, translate = { it })
            assertEquals(db.calendars().all().size, UserCalendar.defaults().size)
            assertEquals(recoloured.id, db.events().all().single().calendarId)
        }
        db.close()
    }

    @Test fun oneVeryLongDescriptionDoesNotStopTheImport() {
        val long = "x".repeat(30000)
        val text = listOf("BEGIN:VCALENDAR", "VERSION:2.0", "BEGIN:VEVENT", "UID:a", "DTSTART:20261006T090000Z", "DTEND:20261006T100000Z", "SUMMARY:Lang", "DESCRIPTION:$long", "X-ALT-DESC;FMTTYPE=text/html:$long", "END:VEVENT",
            "BEGIN:VEVENT", "UID:b", "DTSTART:20261007T090000Z", "DTEND:20261007T100000Z", "SUMMARY:Kurz", "END:VEVENT", "END:VCALENDAR").joinToString("\r\n")
        val events = IcsFiles.read(text).events
        assertEquals(listOf("Lang", "Kurz"), events.map { it.title })
        assertEquals(10000, events.first().notes.length)
        assertThrows(IllegalArgumentException::class.java) { IcsFiles.read(text.replace("UID:b", "UID:b\r\nRRULE:FREQ=DAILY;X=" + long)) }
    }

    @Test fun reimportingAMergedTaskDoesNotReportAnUpdateForever() = runBlocking {
        val db = CalendarDatabase.memoryBuilder(context).build()
        if (db.calendars().all().isEmpty()) UserCalendar.defaults().forEach { db.calendars().insert(it) }
        val remote = ExchangedTask("x@example.test", CalendarTask(title = "Steuer", due = "2030-10-01"))
        TaskExchange.apply(db, TaskExchange.preview(db, listOf(remote)))
        val local = db.tasks().all().single(); db.tasks().update(local.copy(important = true))
        val changed = remote.copy(task = remote.task.copy(title = "Steuer 2"))
        TaskExchange.apply(db, TaskExchange.preview(db, listOf(changed)))
        assertTrue(db.tasks().all().single().important)
        assertNotEquals(TaskChange.UPDATE, TaskExchange.preview(db, listOf(changed)).single().change)
        val replace = TaskExchange.preview(db, listOf(changed))
        TaskExchange.apply(db, replace, replace.map { it.incoming.uid }.toSet())
        assertFalse(db.tasks().all().single().important)
        assertEquals("Ohne Titel", TaskExchange.scan(listOf("BEGIN:VCALENDAR", "VERSION:2.0", "BEGIN:VTODO", "UID:t", "SUMMARY:", "END:VTODO", "END:VCALENDAR").joinToString("\r\n"), 1).first.single().task.title)
        db.close()
    }

    @Test fun importedYearlyHolidaysAreRecalculatedEachYear() {
        val store = HolidayStore(context) { error("offline") }
        val ics = listOf("BEGIN:VCALENDAR", "VERSION:2.0", "BEGIN:VEVENT", "UID:h", "DTSTART;VALUE=DATE:20200501", "DTEND;VALUE=DATE:20200502", "SUMMARY:Feiertag", "RRULE:FREQ=YEARLY", "END:VEVENT", "END:VCALENDAR").joinToString("\r\n")
        store.importCalendarIcs(ics, d("2025-01-01"))
        assertTrue(store.read().holidays.any { it.date == d("2025-05-01") })
        assertFalse(store.read().holidays.any { it.date == d("2034-05-01") })
        store.refreshImport(today = d("2033-06-01"))
        assertTrue(store.read().holidays.any { it.date == d("2034-05-01") })
        assertTrue(store.read().holidays.any { it.date == d("2032-05-01") })
        store.removeImport()
        assertTrue(store.read().holidays.none { it.imported })
    }

    @Test fun smallRulesHold() {
        assertEquals(d("2028-02-29"), QuickAdd.parse("Geburtstag Tom 29.2.", d("2026-12-20"))?.date)
        val busy = listOf(d("2026-12-20").atTime(7, 0) to d("2026-12-21").atTime(7, 0))
        assertNull(DayPlan.freeSlot(busy, d("2026-12-20"), d("2026-12-20").atTime(6, 0), 60))
        val vienna = ZoneId.of("Europe/Vienna")
        assertEquals(Duration.ofHours(22).plusSeconds(1).toMillis(), de.luma.calendar.ui.millisUntilNextDay(LocalDateTime.parse("2026-03-29T01:00"), vienna))
        assertTrue(Updater.isValidUpdate("dev.hiarni.gimbo.calendar", 22, "dev.hiarni.gimbo.calendar", 21))
        assertFalse(Updater.isValidUpdate("dev.hiarni.gimbo.calendar", 21, "dev.hiarni.gimbo.calendar", 21))
        assertFalse(Updater.isValidUpdate("com.example", 99, "dev.hiarni.gimbo.calendar", 21))
        assertFalse(Updater.isValidUpdate(null, null, "dev.hiarni.gimbo.calendar", 21))
    }

    @Test fun reimportedTasksKeepTheirPlace(): Unit = runBlocking {
        val db = CalendarDatabase.memoryBuilder(context).build()
        if (db.calendars().all().isEmpty()) UserCalendar.defaults().forEach { db.calendars().insert(it) }
        val remote = ExchangedTask("p@example.test", CalendarTask(title = "Steuer"))
        TaskExchange.apply(db, TaskExchange.preview(db, listOf(remote)))
        db.tasks().update(db.tasks().all().single().copy(position = -3))
        val plan = TaskExchange.preview(db, listOf(remote.copy(task = remote.task.copy(title = "Steuer 2030"))))
        TaskExchange.apply(db, plan, plan.map { it.incoming.uid }.toSet())
        assertEquals("Steuer 2030" to -3L, db.tasks().all().single().let { it.title to it.position }); db.close()
    }
}

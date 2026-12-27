package de.luma.calendar

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import de.luma.calendar.data.*
import de.luma.calendar.integrations.TaskExchange
import de.luma.calendar.model.*
import de.luma.calendar.ui.*
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = CalendarApplication::class, qualifiers = "de-rAT-w412dp-h1600dp")
class RecurrenceTest {
    @get:Rule val compose = createComposeRule()
    private val zone = ZoneId.of("Europe/Vienna")
    private fun series(start: String, repeat: Repeat, interval: Int = 1, on: String = "", until: String? = null) =
        Event(id = 1, title = "Serie", start = start, end = LocalDateTime.parse(start).plusHours(1).toString(), zone = zone.id, repeat = repeat, interval = interval, until = until, repeatOn = on).checked()
    private fun dates(event: Event, from: String, to: String, exceptions: List<EventException> = emptyList()) =
        EventEngine.occurrences(listOf(event), LocalDate.parse(from), LocalDate.parse(to), zone, exceptions).map { it.start.toLocalDate().toString() }
    private fun ics(rule: String, start: String = "20260105T090000") = "BEGIN:VCALENDAR\r\nVERSION:2.0\r\nBEGIN:VEVENT\r\nUID:a\r\nSUMMARY:Serie\r\nDTSTART;TZID=Europe/Vienna:$start\r\nDURATION:PT1H\r\nRRULE:$rule\r\nEND:VEVENT\r\nEND:VCALENDAR\r\n"

    @Test fun everyNumberOfDaysUpToThreeDigitsWorksFarFromTheStart() {
        assertEquals(listOf("2026-01-01", "2026-01-04", "2026-01-07"), dates(series("2026-01-01T09:00", Repeat.DAILY, 3), "2026-01-01", "2026-01-10"))
        val long = series("2026-01-01T09:00", Repeat.DAILY, 120)
        assertEquals(listOf("2026-05-01", "2026-08-29", "2026-12-27"), dates(long, "2026-01-02", "2027-01-01"))
        assertEquals(LocalDate.parse("2026-01-01").plusDays(120L * 30).toString(), dates(long, "2035-10-01", "2036-01-20").first { it >= "2035-11-01" })
        assertThrows(IllegalArgumentException::class.java) { series("2026-01-01T09:00", Repeat.DAILY, 1000) }
        assertThrows(IllegalArgumentException::class.java) { series("2026-01-01T09:00", Repeat.DAILY, 0) }
    }

    @Test fun severalWeekdaysKeepTheirTwoWeekRhythm() {
        val event = series("2026-01-07T09:00", Repeat.WEEKLY, 2, "MO,WE,FR")
        assertEquals(listOf("2026-01-07", "2026-01-09", "2026-01-19", "2026-01-21", "2026-01-23", "2026-02-02"), dates(event, "2026-01-01", "2026-02-03"))
        assertTrue(EventEngine.isOccurrence(event, LocalDateTime.parse("2026-01-19T09:00")))
        assertFalse(EventEngine.isOccurrence(event, LocalDateTime.parse("2026-01-05T09:00")))
        assertFalse(EventEngine.isOccurrence(event, LocalDateTime.parse("2026-01-12T09:00")))
        val skipped = EventException(1, "2026-01-19T09:00").checked(event)
        assertFalse("2026-01-19" in dates(event, "2026-01-01", "2026-02-03", listOf(skipped)))
        assertEquals(dates(event, "2026-01-19", "2026-03-10"), dates(event.futureDraft("2026-01-19T09:00").checked(), "2026-01-19", "2026-03-10"))
    }

    @Test fun monthlyRulesFindOrdinalLastAndMissingDays() {
        assertEquals(listOf("2026-01-13", "2026-02-10", "2026-03-10"), dates(series("2026-01-13T09:00", Repeat.MONTHLY, on = "2TU"), "2026-01-01", "2026-04-01"))
        assertEquals(listOf("2026-01-30", "2026-02-27", "2026-03-27"), dates(series("2026-01-30T09:00", Repeat.MONTHLY, on = "-1FR"), "2026-01-01", "2026-04-01"))
        assertEquals(listOf("2026-02-28", "2026-03-31", "2026-04-30"), dates(series("2026-02-28T09:00", Repeat.MONTHLY, on = "LAST"), "2026-02-01", "2026-05-01"))
        assertEquals(listOf("2026-01-31", "2026-03-31"), dates(series("2026-01-31T09:00", Repeat.MONTHLY), "2026-01-01", "2026-05-01"))
        assertEquals(listOf("2026-01-30", "2026-02-28", "2026-03-30"), dates(series("2026-01-30T09:00", Repeat.MONTHLY, on = "FIT30"), "2026-01-01", "2026-04-01"))
        assertEquals(listOf("2026-05-29", "2026-06-30", "2026-07-31"), dates(series("2026-05-29T09:00", Repeat.MONTHLY, on = "-1WD"), "2026-05-01", "2026-08-01"))
        assertEquals(listOf("2026-05-01", "2026-06-01", "2026-07-01", "2026-08-03"), dates(series("2026-05-01T09:00", Repeat.MONTHLY, on = "1WD"), "2026-05-01", "2026-09-01"))
        assertEquals(listOf("2026-02-28", "2026-03-31", "2026-04-30"), dates(series("2026-01-31T09:00", Repeat.MONTHLY, on = "FIT31").futureDraft("2026-02-28T09:00").checked(), "2026-02-01", "2026-05-01"))
    }

    @Test fun yearlyRulesCoverMothersDayAndLeapDays() {
        assertEquals(listOf("2026-05-10", "2027-05-09", "2028-05-14"), dates(series("2026-05-10T09:00", Repeat.YEARLY, on = "2SU"), "2026-01-01", "2029-01-01"))
        assertEquals(listOf("2024-02-29", "2025-02-28", "2026-02-28"), dates(series("2024-02-29T09:00", Repeat.YEARLY, on = "FIT29"), "2024-01-01", "2027-01-01"))
        assertEquals(listOf("2024-02-29", "2028-02-29"), dates(series("2024-02-29T09:00", Repeat.YEARLY), "2024-01-01", "2029-01-01"))
    }

    @Test fun aStartOutsideTheRuleIsRefusedAndAlignedByTheEditor() {
        assertThrows(IllegalArgumentException::class.java) { series("2026-01-06T09:00", Repeat.WEEKLY, on = "MO,WE") }
        assertEquals("2026-01-07T09:00", RepeatChoice(Repeat.WEEKLY, on = "MO,WE").begin(LocalDateTime.parse("2026-01-06T09:00")).toString())
        assertEquals("2026-02-10T09:00", RepeatChoice(Repeat.MONTHLY, on = "2TU").begin(LocalDateTime.parse("2026-01-20T09:00")).toString())
        assertEquals("2027-05-09T09:00", RepeatChoice(Repeat.YEARLY, on = "2SU").begin(LocalDateTime.parse("2026-05-20T09:00")).toString())
        assertEquals("3WE", Recurrence.retarget(Repeat.MONTHLY, "2TU", LocalDate.parse("2026-01-13"), LocalDate.parse("2026-01-21")))
        assertEquals("-1FR", Recurrence.retarget(Repeat.MONTHLY, "2TU", LocalDate.parse("2026-01-13"), LocalDate.parse("2026-01-30")))
        assertEquals("", Recurrence.retarget(Repeat.MONTHLY, "FIT31", LocalDate.parse("2026-01-31"), LocalDate.parse("2026-02-10")))
    }

    @Test fun theCountEndsTheSeriesAfterExactlyThatManyEvents() {
        val start = LocalDateTime.parse("2026-01-31T09:00")
        assertEquals("2026-07-31", RepeatChoice(Repeat.MONTHLY, count = "4").end(start))
        val end = RepeatChoice(Repeat.WEEKLY, "2", "MO,WE,FR", count = "5").end(LocalDateTime.parse("2026-01-07T09:00"))
        assertEquals("2026-01-23", end)
        assertEquals(5, dates(series("2026-01-07T09:00", Repeat.WEEKLY, 2, "MO,WE,FR", end), "2026-01-01", "2027-01-01").size)
        assertThrows(IllegalArgumentException::class.java) { RepeatChoice(Repeat.DAILY, count = "").end(start) }
    }

    @Test fun calendarFilesKeepEveryRuleInBothDirections() {
        val all = listOf(series("2026-01-07T09:00", Repeat.WEEKLY, 2, "MO,WE,FR"), series("2026-01-13T09:00", Repeat.MONTHLY, on = "2TU"), series("2026-01-30T09:00", Repeat.MONTHLY, 3, "-1FR"),
            series("2026-02-28T09:00", Repeat.MONTHLY, on = "LAST"), series("2026-01-30T09:00", Repeat.MONTHLY, on = "FIT30"), series("2026-02-28T09:00", Repeat.MONTHLY, on = "FIT31"),
            series("2026-05-29T09:00", Repeat.MONTHLY, on = "-1WD"), series("2026-05-01T09:00", Repeat.MONTHLY, on = "1WD"), series("2026-05-10T09:00", Repeat.YEARLY, on = "2SU"),
            series("2024-02-29T09:00", Repeat.YEARLY, on = "FIT29"), series("2026-01-01T09:00", Repeat.DAILY, 120, until = "2030-01-01")).mapIndexed { i, e -> e.copy(id = i + 1L) }
        val text = IcsFiles.write(all, UserCalendar.defaults(), emptyList())
        val read = IcsFiles.read(text)
        assertEquals(all.map { listOf(it.start, it.repeat, it.interval, it.repeatOn, it.until) }, read.events.map { listOf(it.start, it.repeat, it.interval, it.repeatOn, it.until) })
        val restored = CalendarFiles.readCalendarBackup(CalendarFiles.backup(all))
        assertEquals(all.map { it.repeatOn to it.interval }, restored.events.map { it.repeatOn to it.interval })
    }

    @Test fun foreignCalendarRulesAreReadInsteadOfRefused() {
        fun read(rule: String, start: String = "20260105T090000") = IcsFiles.read(ics(rule, start)).events.single()
        assertEquals("MO,TU,WE,TH,FR", read("FREQ=DAILY;BYDAY=MO,TU,WE,TH,FR").repeatOn)
        assertEquals("", read("FREQ=WEEKLY;BYDAY=MO;WKST=SU;INTERVAL=2").repeatOn)
        assertEquals("1MO", read("FREQ=MONTHLY;BYDAY=+1MO").repeatOn)
        assertEquals("1MO", read("FREQ=MONTHLY;BYDAY=MO;BYSETPOS=1").repeatOn)
        assertEquals("LAST", read("FREQ=MONTHLY;BYMONTHDAY=-1", "20260131T090000").repeatOn)
        assertEquals("2026-01-06T09:00", read("FREQ=WEEKLY;BYDAY=TU,TH").start)
        assertEquals("2026-01-14", read("FREQ=WEEKLY;BYDAY=MO,WE;COUNT=4").until)
        for (rule in listOf("FREQ=HOURLY", "FREQ=WEEKLY;BYDAY=2MO", "FREQ=MONTHLY;BYDAY=5MO", "FREQ=WEEKLY;INTERVAL=2;BYDAY=MO,SU;WKST=SU", "FREQ=YEARLY;BYDAY=1MO", "FREQ=DAILY;INTERVAL=0", "FREQ=MONTHLY;BYMONTHDAY=5,20"))
            assertThrows(rule, Exception::class.java) { IcsFiles.read(ics(rule)) }
    }

    @Test fun repeatingTasksUseTheSameRulesEndAndCanCountFromCompletion() {
        val today = LocalDate.parse("2026-01-20")
        val base = CalendarTask(title = "Blumen", due = "2026-01-07", repeat = Repeat.WEEKLY, repeatOn = "MO,WE")
        assertEquals("2026-01-21", base.checked().finish(today).due)
        val done = CalendarTask(title = "Filter", due = "2026-01-07", repeat = Repeat.DAILY, interval = 90, fromDone = true).checked().finish(today)
        assertEquals("2026-04-20", done.due); assertEquals("2026-04-20", done.anchor)
        assertEquals("2026-02-28", CalendarTask(title = "Miete", due = "2026-01-31", repeat = Repeat.MONTHLY, fromDone = true).checked().finish(LocalDate.parse("2026-01-31")).due)
        val last = CalendarTask(title = "Kur", due = "2026-01-19", repeat = Repeat.DAILY, interval = 2, until = "2026-01-20").checked().finish(today)
        assertTrue(last.completed); assertEquals(Repeat.NONE, last.repeat); assertEquals("2026-01-19", last.due)
        assertThrows(IllegalArgumentException::class.java) { base.copy(until = "2026-01-01").checked() }
        val tasks = listOf(base.copy(id = 1, until = "2026-12-30"), base.copy(id = 2, repeat = Repeat.DAILY, interval = 30, repeatOn = "", fromDone = true)).map { it.checked() }
        val (read, skipped) = TaskExchange.scan(TaskExchange.write(tasks, emptyList(), "00000000-0000-4000-8000-000000000000"), 1)
        assertEquals(0, skipped); assertEquals(tasks.map { it.copy(id = 0) }, read.map { it.task })
        assertEquals(tasks.map { it.copy(id = 0) }, CalendarFiles.readCalendarBackup(CalendarFiles.backup(emptyList(), tasks = tasks)).tasks)
    }

    @Test fun schemaTenGainsTheNewColumnsWithoutLosingData(): Unit = runBlocking {
        val context = ApplicationProvider.getApplicationContext<CalendarApplication>()
        val name = "schema-ten"; context.deleteDatabase(name)
        val schema = javaClass.classLoader!!.getResourceAsStream("de.luma.calendar.data.CalendarDatabase/10.json")!!.use { JSONObject(it.bufferedReader().readText()).getJSONObject("database") }
        val old = android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(name), null)
        val entities = schema.getJSONArray("entities")
        for (i in 0 until entities.length()) { val entity = entities.getJSONObject(i); val table = entity.getString("tableName")
            old.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", table))
            val indices = entity.optJSONArray("indices"); for (j in 0 until (indices?.length() ?: 0)) old.execSQL(indices!!.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", table)) }
        old.execSQL("INSERT INTO calendars (id,name,color,defaultCategory) VALUES(1,'Keep',4288539626,NULL)")
        old.execSQL("INSERT INTO events (id,title,start,end,zone,allDay,category,location,notes,repeat,interval,until,reminderMinutes,calendarId) VALUES(9,'Keep','2030-10-07T09:00','2030-10-07T10:00','Europe/Vienna',0,'PERSONAL','','','WEEKLY',2,NULL,15,1)")
        old.execSQL("INSERT INTO tasks (id,title,due,completed,repeat,interval,anchor,calendarId) VALUES(4,'Keep task','2030-10-05',0,'DAILY',3,'2030-10-05',1)")
        old.execSQL("INSERT INTO notes (id,title,body,kind,items,labels,color,pinned,archived,calendarId,createdAt,updatedAt) VALUES(5,'Note','','TEXT','[]','[]',4290357247,1,0,1,5,6)")
        old.version = 10; old.close()
        val db = CalendarDatabase.builder(context, name).build()
        try {
            val event = db.events().find(9)!!; assertEquals("", event.repeatOn); assertEquals(event, event.checked())
            val task = db.tasks().find(4)!!; assertEquals(task, task.checked()); assertFalse(task.fromDone); assertNull(task.until)
            val note = db.notes().find(5)!!; assertEquals(0L, note.position); assertNull(note.reminder)
            assertEquals(11, db.openHelper.readableDatabase.version)
        } finally { db.close(); context.deleteDatabase(name) }
    }

    @Test fun theEditorOffersEveryThirdDayAndSavesTheChosenWeekdays() {
        var saved: Event? = null
        val draft = Event(title = "Gießen", start = "2026-01-06T09:00", end = "2026-01-06T10:00", zone = zone.id)
        compose.setContent { androidx.compose.runtime.CompositionLocalProvider(LocalCalendars provides UserCalendar.defaults()) { EventEditor(draft, false, {}) { saved = it } } }
        fun click(tag: String) { compose.onNodeWithTag("event-editor-list").performScrollToNode(hasTestTag("repeat-DAILY")); compose.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick) { it() }; compose.waitForIdle() }
        fun save() { compose.onNodeWithText("Speichern").performSemanticsAction(SemanticsActions.OnClick) { it() }; compose.waitForIdle() }
        click("repeat-DAILY"); click("repeat-more"); click("repeat-more")
        compose.onNodeWithTag("repeat-summary").assertTextEquals("Alle 3 Tage")
        save(); assertEquals(Repeat.DAILY to 3, saved!!.repeat to saved!!.interval)
        click("repeat-WEEKLY"); click("repeat-less"); click("repeat-less"); click("repeat-day-MONDAY"); click("repeat-day-THURSDAY"); click("repeat-day-TUESDAY")
        click("repeat-count")
        save()
        assertEquals("MO,TH", saved!!.repeatOn); assertEquals("2026-01-08T09:00", saved!!.start); assertEquals("2026-01-08T10:00", saved!!.end); assertEquals("2026-02-09", saved!!.until)
    }

    @Test fun importedIntervalsCountFromTheWeekOrMonthOfTheirStart() {
        fun read(rule: String, start: String) = IcsFiles.read(ics(rule, start)).events.single()
        assertEquals("2026-01-19T09:00", read("FREQ=WEEKLY;INTERVAL=2;BYDAY=MO", "20260109T090000").start)
        assertEquals("2026-04-14T09:00", read("FREQ=MONTHLY;INTERVAL=3;BYDAY=2TU", "20260120T090000").start)
        assertEquals("MO,WE", read("FREQ=WEEKLY;INTERVAL=2;BYDAY=MO,WE;WKST=SU", "20260105T090000").repeatOn)
        assertTrue(runCatching { IcsFiles.read(ics("FREQ=WEEKLY;INTERVAL=2;BYDAY=MO,SU;WKST=SU", "20260105T090000")).events }.getOrDefault(emptyList()).isEmpty())
    }
    @Test fun aSingleWeekdayIsStoredTheSameWayHoweverItWasChosen() {
        val task = CalendarTask(id = 5, title = "Müll", due = "2026-01-07", anchor = "2026-01-07", repeat = Repeat.WEEKLY, repeatOn = "WE", calendarId = 1).checked()
        assertEquals("", task.repeatOn)
        assertEquals("", series("2026-01-07T09:00", Repeat.WEEKLY, on = "WE").checked().repeatOn); assertEquals("WE,FR", series("2026-01-07T09:00", Repeat.WEEKLY, on = "WE,FR").checked().repeatOn)
        assertEquals("", Recurrence.retarget(Repeat.WEEKLY, task.repeatOn, LocalDate.parse("2026-01-07"), LocalDate.parse("2026-01-08")))
    }
    @Test fun templatesKeepTheirNumberOfAppointments() {
        fun template(start: String, repeat: Repeat, on: String, until: String) = EventTemplate(name = "v", event = series(start, repeat, on = on, until = until).copy(id = 0))
        val monthly = template("2026-01-13T09:00", Repeat.MONTHLY, "2TU", "2026-04-14").draft(LocalDate.parse("2026-01-20")).checked()
        assertEquals("2026-02-10T09:00" to "2026-05-12", monthly.start to monthly.until)
        assertEquals("2026-01-14", template("2026-01-05T09:00", Repeat.WEEKLY, "MO,WE", "2026-01-07").draft(LocalDate.parse("2026-01-08")).checked().until)
    }

    @Test fun weeksStartingOnSundayAreNeverPutIntoTheWrongWeek() {
        fun starts(rule: String, start: String) = runCatching { IcsFiles.read(ics(rule, start)).events.map { it.start } }.getOrDefault(emptyList())
        assertFalse("2026-01-12T09:00" in starts("FREQ=WEEKLY;INTERVAL=2;BYDAY=MO;WKST=SU", "20260104T090000"))
        assertFalse("2026-01-11T09:00" in starts("FREQ=WEEKLY;INTERVAL=2;BYDAY=SU;WKST=SU", "20260109T090000"))
        assertEquals(listOf("2026-01-05T09:00"), starts("FREQ=WEEKLY;INTERVAL=2;BYDAY=MO;WKST=SU", "20260105T090000"))
    }

    @Test fun aStoredSingleWeekdayIsNotAChangeOfTheSeries() {
        val stored = series("2026-01-07T09:00", Repeat.WEEKLY, on = "WE")
        assertFalse(stored.recurrenceChanged(stored.copy(title = "Neu").checked()))
        assertTrue(stored.recurrenceChanged(stored.copy(repeatOn = "WE,FR").checked()))
    }
}

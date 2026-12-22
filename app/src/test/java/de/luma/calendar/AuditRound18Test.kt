package de.luma.calendar

import android.Manifest
import android.app.*
import android.content.Context
import android.view.*
import android.widget.*
import androidx.test.core.app.ApplicationProvider
import de.luma.calendar.data.*
import de.luma.calendar.integrations.TaskExchange
import de.luma.calendar.model.*
import de.luma.calendar.reminders.*
import de.luma.calendar.widget.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*
import java.time.*
import java.util.Locale

class AuditRound18QuickAddTest {
    private val today = LocalDate.of(2026, 12, 22)
    private fun day(year: Int, month: Int, day: Int) = LocalDate.of(year, month, day)
    private fun de(text: String) = QuickAdd.parse(text, today, Locale.GERMANY)!!
    private fun us(text: String) = QuickAdd.parse(text, today, Locale.US)!!
    private fun uk(text: String) = QuickAdd.parse(text, today, Locale.UK)!!

    @Test fun wordsEndingInUmOrAtDoNotBlockTheDate() {
        assertEquals(QuickAdd.Parsed("Kündigung", day(2027, 10, 1), null), de("Kündigung zum 1. Oktober"))
        assertEquals(QuickAdd.Parsed("Kündigung", day(2027, 10, 1), null), de("Kündigung zum 1.10."))
        assertEquals(QuickAdd.Parsed("Konzert im Zentrum", day(2027, 5, 5), LocalTime.of(20, 0)), de("Konzert im Zentrum 5. Mai 20 Uhr"))
        assertEquals(QuickAdd.Parsed("Praktikum", day(2027, 10, 5), null, null, day(2027, 10, 16)), de("Praktikum 5. bis 16. Oktober"))
        assertEquals(QuickAdd.Parsed("Dinner with Pat", day(2027, 10, 5), null), us("Dinner with Pat Oct 5"))
        assertEquals(LocalTime.of(9, 5), de("Treffen um 9.05").time)
    }

    @Test fun anExplicitDayBeatsADateInTheSubject() {
        assertEquals(QuickAdd.Parsed("Tisch für 31. Dezember reservieren", today.plusDays(1), null), de("Morgen Tisch für 31. Dezember reservieren"))
        assertEquals(QuickAdd.Parsed("Rechnung vom 5. Dezember bezahlen", today.plusDays(1), null), de("Rechnung vom 5. Dezember morgen bezahlen"))
        assertEquals(QuickAdd.Parsed("Karten für 5. Mai kaufen", day(2026, 12, 25), null), de("Freitag Karten für 5. Mai kaufen"))
        assertEquals(QuickAdd.Parsed("Grade 7/8 meeting", today.plusDays(1), LocalTime.of(15, 0)), us("Grade 7/8 meeting tomorrow 3pm"))
        assertEquals(QuickAdd.Parsed("Kirche", day(2026, 12, 25), null), de("Freitag, 25. Dezember Kirche"))
        assertEquals(day(2026, 12, 25), de("Freitag Abend Essen 25. Dezember").date)
        assertEquals(day(2026, 12, 24), de("Guten Morgen Frühstück 24. Dezember").date)
        assertEquals(day(2027, 5, 5), de("5. Mai am Morgen wandern").date)
        assertEquals(day(2027, 11, 27), us("Black Friday Sale Nov 27").date)
    }

    @Test fun aDateStaysTheDateWhenAnotherWeekdayIsNamed() {
        assertEquals(QuickAdd.Parsed("Zahnarzt", day(2026, 12, 28), LocalTime.of(8, 0)), de("Zahnarzt Montag Morgen 28. Dezember 8 Uhr"))
        assertEquals(day(2027, 1, 12), de("Frau Morgen anrufen 12. Januar").date)
        assertEquals(day(2027, 1, 11), de("Montag 11. Januar Abfahrt, Mittwoch 13. Januar Rückfahrt").date)
        assertEquals(day(2027, 1, 4), de("Abfahrt Mo 4. Januar, Rückfahrt Fr 8. Januar").date)
        assertEquals(day(2027, 1, 11), de("Hinflug 11. Januar, Rückflug Mittwoch").date)
        assertEquals(day(2026, 12, 28), de("Urlaub vom 28. Dezember bis Freitag").date)
        assertEquals(day(2027, 1, 8), us("Flight Fri Jan 8, back Sun Jan 10").date)
        assertEquals(day(2027, 1, 11), us("Leave Mon 1/11, return Wed 1/13").date)
        assertEquals(QuickAdd.Parsed("Sunday school picnic", day(2027, 5, 8), null), us("Sunday school picnic May 8"))
        assertEquals(day(2027, 1, 5), us("USA Today interview Jan 5 10am").date)
        assertEquals(QuickAdd.Parsed("Concert", day(2027, 6, 5), LocalTime.of(19, 30)), us("Concert June 5 - 19:30"))
        assertEquals(day(2027, 3, 3), de("Messe 29. - 3. März 2027").date)
        assertEquals(QuickAdd.Parsed("Messe", day(2028, 2, 29), null, null, day(2028, 3, 2)), de("Messe 29. bis 2. März 2028"))
    }

    @Test fun pairsOfWeekdayAbbreviationsStayInTheTitle() {
        assertEquals(QuickAdd.Parsed("Büro Mo-Fr", today, LocalTime.of(9, 0), LocalTime.of(17, 0)), de("Büro Mo-Fr 9-17 Uhr"))
        assertEquals(QuickAdd.Parsed("Sa/So Flohmarkt", today, LocalTime.of(10, 0)), de("Sa/So 10 Uhr Flohmarkt"))
        assertEquals("Workshop Do und Fr", de("Workshop Do und Fr 9-17 Uhr").title)
        assertEquals("Mon, Wed gym", us("Mon, Wed 9am gym").title)
        assertEquals(day(2026, 12, 25), de("also, Fr 9 Uhr Sport").date)
    }

    @Test fun englishNamesAndCountsAreNoDates() {
        assertEquals(QuickAdd.Parsed("Lunch with June", today, LocalTime.of(13, 0), LocalTime.of(14, 0)), us("Lunch with June 1-2pm"))
        assertEquals(QuickAdd.Parsed("Call Aug", today, LocalTime.of(15, 0), LocalTime.of(16, 30)), us("Call Aug 3-4:30pm"))
        assertEquals(QuickAdd.Parsed("Dinner for 4", day(2027, 5, 5), LocalTime.of(19, 0)), us("Dinner for 4 May 5 7pm"))
        assertEquals(QuickAdd.Parsed("Table for 2", day(2027, 2, 14), LocalTime.of(19, 0)), us("Table for 2 Feb 14 7pm"))
        assertEquals(QuickAdd.Parsed("Dinner", day(2027, 5, 4), LocalTime.of(19, 0)), uk("Dinner 4 May 7pm"))
        assertEquals(QuickAdd.Parsed("Concert", day(2028, 5, 5), LocalTime.of(20, 0)), us("Concert May 5, 2028 - 8pm"))
    }

    @Test fun rangesKeepBothEnds() {
        fun range(title: String, from: LocalDate, to: LocalDate) = QuickAdd.Parsed(title, from, null, null, to)
        assertEquals(range("Urlaub", day(2026, 12, 28), day(2027, 1, 3)), de("Urlaub 28.-3. Januar"))
        assertEquals(range("Urlaub", day(2027, 12, 28), day(2028, 1, 3)), de("Urlaub 28.-3. Januar 2028"))
        assertEquals(range("Urlaub", day(2027, 4, 1), day(2027, 4, 5)), de("Urlaub vom 1.4. bis zum 5.4."))
        assertEquals(range("Urlaub", day(2026, 12, 28), day(2027, 1, 1)), de("Urlaub Mo 28.12. - Fr 1.1."))
        assertEquals(range("Urlaub", day(2026, 12, 28), day(2027, 1, 1)), de("Urlaub vom Montag, den 28.12. bis Freitag, den 1.1."))
        assertEquals(range("Trip", day(2027, 2, 28), day(2027, 3, 1)), uk("Trip 28/2 - 1/3"))
        assertEquals("Add 1/2 - 3/4 cup", us("Add 1/2 - 3/4 cup").title)
        assertEquals(QuickAdd.Parsed("Raum 12", day(2027, 5, 3), null), de("Raum 12 - 3. Mai"))
    }

    @Test fun numericRangesShareTheMonth() {
        fun range(title: String, from: LocalDate, to: LocalDate) = QuickAdd.Parsed(title, from, null, null, to)
        assertEquals(range("Umzug", day(2026, 12, 28), day(2026, 12, 30)), de("Umzug vom 28. bis zum 30.12."))
        assertEquals(range("Grillen", day(2027, 6, 20), day(2027, 6, 22)), de("Grillen 20.-22.6."))
        assertEquals(range("Urlaub", day(2027, 12, 28), day(2028, 1, 3)), de("Urlaub 28.-3.1.2028"))
        assertEquals(QuickAdd.Parsed("Seminar", day(2027, 6, 20), LocalTime.of(9, 0), LocalTime.of(17, 0), day(2027, 6, 22)), de("Seminar 20.-22.6. 9-17 Uhr"))
        assertEquals(QuickAdd.Parsed("Meeting", today, LocalTime.of(9, 30), LocalTime.of(10, 30)), de("Meeting 9.30-10.30 Uhr"))
        assertEquals(LocalTime.of(15, 10), de("Meeting 14.-15.10 Uhr").time)
    }

    @Test fun slashRangesWithWeekdaysOrFromAreDates() {
        fun range(title: String, from: LocalDate, to: LocalDate) = QuickAdd.Parsed(title, from, null, null, to)
        assertEquals(range("Trip", day(2026, 12, 28), day(2027, 1, 3)), us("Trip Mon 12/28 - Sun 1/3"))
        assertEquals(range("Trip", day(2027, 1, 2), day(2027, 1, 4)), us("Trip from 1/2 to 1/4"))
        assertEquals(range("training", day(2027, 1, 4), day(2027, 1, 8)), us("Mon 1/4 - Fri 1/8 training"))
        assertEquals(range("Trip", day(2027, 1, 2), day(2027, 1, 4)), us("Trip from Mon 1/2 to 1/4"))
        assertEquals(QuickAdd.Parsed("Add 1/2 to 3/4 cup", today, null), us("Add 1/2 to 3/4 cup"))
        assertEquals("Sat 1/2 marathon", us("Sat 1/2 marathon").title)
        assertEquals(QuickAdd.Parsed("1/2 of the report", day(2026, 12, 25), null), us("By Friday 1/2 of the report"))
    }

    @Test fun leadingWordsLeaveTheTitle() {
        assertEquals(QuickAdd.Parsed("Brunch", day(2026, 12, 26), null), us("Brunch this Sat"))
        assertEquals(QuickAdd.Parsed("Kirche", day(2026, 12, 25), LocalTime.of(10, 0)), de("Freitag, den 25. Dezember um 10 Uhr Kirche"))
        assertEquals("Zug", de("Zug ab dem 3. Mai").title)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "de-rDE-xhdpi")
class AuditRound18Test {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val db get() = CalendarDatabase.get(context)
    private val manager get() = context.getSystemService(NotificationManager::class.java)
    private fun shown(tag: String) = manager.activeNotifications.singleOrNull { it.tag == tag }
    private val today = LocalDate.now()

    @Before fun ready() = runBlocking { clear(); Shadows.shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS) }
    @After fun clear() = runBlocking {
        db.events().all().forEach { db.events().delete(it.id) }; db.tasks().all().forEach { db.tasks().delete(it.id) }
        TaskSnoozes.retain(context, emptySet()); manager.cancelAll()
    }

    private fun shifts(plans: List<ShiftPlan>) { listOf("shifts.json", "shifts.json.bak", "shifts.json.new").forEach { java.io.File(context.filesDir, it).delete() }; ShiftStore(context).write(plans) }

    @Test fun theShiftReminderFollowsChangesOfTheShift() = runBlocking {
        val now = ZonedDateTime.now().withSecond(0).withNano(0); val time = now.toLocalTime().toString().take(5)
        val early = ShiftType("F", "Früh", "F", 0xFF112233, "06:00", "14:00"); val late = ShiftType("S", "Spät", "S", 0xFF112244, "14:00", "22:00"); val free = ShiftType("X", "Frei", "X", 0xFF112255, off = true)
        val plan = ShiftPlan(1, "Werk", listOf(early, late, free), listOf("F"), today.minusDays(3).toString(), remind = true, remindAt = time)
        val tomorrow = now.toLocalDate().plusDays(1); val tag = "luma://shift/1"
        fun title() = shown(tag)!!.notification.extras.getCharSequence(Notification.EXTRA_TITLE).toString()
        shifts(listOf(plan)); ShiftReminders.notify(context, now.toInstant().toEpochMilli())
        assertTrue(title().contains("Früh")); assertTrue(title().contains(tomorrow.dayOfMonth.toString())); assertFalse(title().contains("Morgen"))
        ShiftReminders.rebuild(context); assertTrue(title().contains("Früh"))
        shifts(listOf(plan.copy(overrides = mapOf(tomorrow.toString() to "S")))); ShiftReminders.rebuild(context)
        assertTrue(title().contains("Spät"))
        shifts(listOf(plan.copy(overrides = mapOf(tomorrow.toString() to "X")))); ShiftReminders.rebuild(context)
        assertNull(shown(tag))
        shifts(emptyList())
    }

    @Test fun finishingARepeatingTaskClosesItsOldReminder() = runBlocking {
        val task = CalendarTask(title = "Tabletten", due = today.toString(), anchor = today.toString(), reminderTime = "00:00", repeat = Repeat.DAILY)
        val id = db.tasks().insert(task); val tag = ExtraReminderScheduler.identity("task", id)
        ExtraReminderScheduler.notify(context, "task", id, ExtraReminderScheduler.taskTime(task)!!, null)
        assertNotNull(shown(tag)); ExtraReminderScheduler.rebuild(context); assertNotNull(shown(tag))
        db.tasks().update(task.copy(id = id, due = today.minusDays(1).toString(), anchor = today.minusDays(1).toString()))
        ExtraReminderScheduler.rebuild(context)
        assertNull(shown(tag))
    }

    @Test fun undoKeepsASnoozedTaskReminder() = runBlocking {
        val task = CalendarTask(title = "Müll", due = today.toString(), reminderTime = "00:00")
        val id = db.tasks().insert(task); val fire = Instant.now().plusSeconds(3600)
        assertTrue(ExtraReminderScheduler.snoozeTask(context, id, task.due, ExtraReminderScheduler.taskTime(task)!!, fire))
        db.tasks().update(task.copy(id = id, completed = true)); ExtraReminderScheduler.rebuild(context)
        db.tasks().update(task.copy(id = id)); ExtraReminderScheduler.rebuild(context)
        assertEquals(fire.toEpochMilli(), TaskSnoozes.get(context, id)?.fireAt)
        TaskSnoozes.put(context, TaskSnoozes.get(context, id)!!.copy(fireAt = 1)); ExtraReminderScheduler.rebuild(context)
        assertNull(TaskSnoozes.get(context, id))
    }

    private fun ics(vararg lines: String) = (listOf("BEGIN:VCALENDAR", "VERSION:2.0") + lines + "END:VCALENDAR").joinToString("\r\n")

    @Test fun calendarHeadersDoNotRejectTheFile() {
        val task = arrayOf("BEGIN:VTODO", "UID:a", "SUMMARY:Einkaufen", "END:VTODO")
        assertEquals("Einkaufen", TaskExchange.scan(ics("NAME:Aufgaben", "REFRESH-INTERVAL;VALUE=DURATION:PT4H", "COLOR:red", *task), 1).first.single().task.title)
        assertThrows(IllegalArgumentException::class.java) { TaskExchange.scan(ics("METHOD:CANCEL", *task), 1) }
        val event = arrayOf("BEGIN:VEVENT", "UID:e", "DTSTART;VALUE=DATE:20270105", "SUMMARY:Turnier", "END:VEVENT")
        assertEquals("Turnier", IcsFiles.read(ics("X-WR-CALDESC:Verein", "zweite Zeile ohne Doppelpunkt", *event), ZoneId.of("Europe/Berlin")).events.single().title)
    }

    @Test fun restoringKeepsDepartureRemindersOfAnAlreadySubscribedCalendar() = runBlocking {
        val url = "https://example.invalid/verein.ics"
        val event = Event(title = "Turnier", start = today.plusDays(3).atTime(9, 0).toString(), end = today.plusDays(3).atTime(10, 0).toString())
        val calendar = db.calendars().insert(UserCalendar(name = "Verein", color = 0xFF336699))
        try {
            db.subscriptions().insert(CalendarSubscription(calendar, url))
            val local = db.events().insert(event.copy(calendarId = calendar)); db.subscriptions().link(listOf(SubscriptionEvent(calendar, "u1", local)))
            val backup = CalendarBackup(listOf(UserCalendar(id = 50, name = "Verein", color = 0xFF336699)), listOf(event.copy(id = 90, calendarId = 50), event.copy(id = 91, calendarId = 50)), travel = listOf(TravelPlan(90, 30, 5), TravelPlan(91, 10, 0)),
                subscriptions = mapOf(50L to url), subscriptionLinks = listOf(SubscriptionEvent(50, "u1", 90), SubscriptionEvent(50, "weg", 91)))
            CalendarRepository(db).import(backup)
            assertEquals(listOf(TravelPlan(local, 30, 5)), db.integrations().travel())
            db.integrations().travel(TravelPlan(local, 45, 0)); CalendarRepository(db).import(backup)
            assertEquals(listOf(TravelPlan(local, 45, 0)), db.integrations().travel())
        } finally { db.events().all().forEach { db.events().delete(it.id) }; db.calendars().all().firstOrNull { it.id == calendar }?.let { db.calendars().delete(it.id) } }
    }

    private fun widget(options: WidgetSettings, size: Pair<Int, Int>, events: List<Event>, tasks: List<CalendarTask> = emptyList(), notes: List<CalendarNote> = emptyList()): View =
        CalendarWidgets.render(context, 90, false, AppSettings(), events, UserCalendar.defaults(), emptyList(), tasks, false, options = options, size = size, shown = YearMonth.from(today), week = today, notes = notes).apply(context, FrameLayout(context))
    private fun rows(root: View, container: Int) = root.findViewById<ViewGroup>(container)?.let { group -> (0 until group.childCount).count { group.getChildAt(it).findViewById<View>(R.id.widget_event_title) != null } } ?: 0
    private fun events(count: Int, location: String = "") = (1..count).map { Event(id = it.toLong(), title = "Termin $it", start = today.plusDays(1).atTime(8 + it, 0).toString(), end = today.plusDays(1).atTime(9 + it, 0).toString(), calendarId = 1, location = location) }

    @Test fun listsThatDoNotFitLeaveTheirRoomToTheOthers() {
        val options = WidgetSettings(left = listOf(WidgetPart.EVENTS, WidgetPart.TASKS, WidgetPart.NOTES))
        val tasks = (1..4).map { CalendarTask(id = it.toLong(), title = "Aufgabe $it", calendarId = 1) }
        val low = widget(options, 320 to 220, events(6), tasks)
        assertTrue("${rows(low, R.id.widget_items)} ${rows(low, R.id.widget_tasks)}", rows(low, R.id.widget_items) + rows(low, R.id.widget_tasks) >= 2)
        val high = widget(options, 320 to 420, events(6), tasks)
        assertTrue(rows(high, R.id.widget_items) > 0 && rows(high, R.id.widget_tasks) > 0 && rows(high, R.id.widget_notes) > 0)
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) fun dayHeadingsAndLongDetailsCountTowardsTheHeight() {
        fun squeezed(options: WidgetSettings, size: Pair<Int, Int>, events: List<Event>): String? {
            val root = widget(options, size, events); val density = context.resources.displayMetrics.density
            root.measure(View.MeasureSpec.makeMeasureSpec((size.first * density).toInt(), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec((size.second * density).toInt(), View.MeasureSpec.EXACTLY))
            root.layout(0, 0, root.measuredWidth, root.measuredHeight)
            val list = root.findViewById<ViewGroup>(R.id.widget_items)
            return (0 until list.childCount).map(list::getChildAt).firstNotNullOfOrNull { row ->
                val height = row.height; row.measure(View.MeasureSpec.makeMeasureSpec(row.width, View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED)
                if (height < row.measuredHeight) "$height < ${row.measuredHeight}" else null
            }
        }
        val place = "Mehrzweckhalle Nord, Eingang B, Obergeschoss, Raum 4711 beim Haupteingang"
        val problems = mutableListOf<String>()
        for (height in 90..330 step 12) for (options in listOf(WidgetSettings(dayHeaders = true), WidgetSettings(density = WidgetDensity.COMPACT, locations = true, entries = 10))) for (where in listOf(place, "Halle 1\nBerlin")) {
            squeezed(options, 300 to height, events(6, where))?.let { problems += "$height ${options.density}: $it" }
        }
        assertEquals(emptyList<String>(), problems)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = CalendarApplication::class)
class AuditRound18ActivityTest {
    @Test fun sharedTextSurvivesRotationWhileLoading() {
        val intent = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, "Einladung zum Grillen")
        val first = Robolectric.buildActivity(MainActivity::class.java, intent).create(); val saved = android.os.Bundle(); first.saveInstanceState(saved); first.destroy()
        val second = Robolectric.buildActivity(MainActivity::class.java, intent).create(saved); val again = android.os.Bundle(); second.saveInstanceState(again); second.destroy()
        assertTrue(again.getBoolean("shareOpen")); assertEquals("Einladung zum Grillen", again.getString("sharedNotes"))
    }
}

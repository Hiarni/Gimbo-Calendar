package de.luma.calendar

import android.Manifest
import android.app.*
import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.test.core.app.ApplicationProvider
import de.luma.calendar.data.*
import de.luma.calendar.i18n.text
import de.luma.calendar.model.*
import de.luma.calendar.reminders.*
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.Config
import java.time.*
import java.time.temporal.ChronoUnit
import java.util.Locale

class AuditRound17QuickAddTest {
    private val today = LocalDate.of(2026, 12, 22)
    private fun de(text: String) = QuickAdd.parse(text, today, Locale.GERMAN)!!
    private fun en(text: String, locale: Locale = Locale.US) = QuickAdd.parse(text, today, locale)!!

    @Test fun connectingWordsAndCommasLeaveTheTitle() {
        assertEquals(QuickAdd.Parsed("Urlaub", LocalDate.of(2027, 10, 18), null, null, LocalDate.of(2027, 10, 20)), de("Urlaub vom 18.10. bis 20.10."))
        assertEquals(QuickAdd.Parsed("Rechnung bezahlen", LocalDate.of(2026, 12, 25), null), de("Rechnung bezahlen bis Freitag"))
        assertEquals(QuickAdd.Parsed("Party", LocalDate.of(2026, 12, 26), LocalTime.of(20, 0)), de("Party Samstag ab 20 Uhr"))
        assertEquals(QuickAdd.Parsed("Essen", today, LocalTime.of(19, 0)), de("Essen gegen 19 Uhr"))
        assertEquals(QuickAdd.Parsed("Pay rent", LocalDate.of(2026, 12, 25), null), en("Pay rent by Friday"))
        assertEquals(QuickAdd.Parsed("Zahnarzt", today.plusDays(1), LocalTime.of(10, 0)), de("Zahnarzt, morgen, 10 Uhr"))
        assertEquals("Zahnarzt, mit Anna", de("Zahnarzt, morgen, mit Anna").title)
        assertEquals("Spiel gegen Bayern", de("Spiel gegen Bayern Samstag").title)
        assertEquals("Mittagessen am Markt", de("Mittagessen um 12 am Markt").title)
    }

    @Test fun monthNamesAreDates() {
        assertEquals(QuickAdd.Parsed("Konzert", LocalDate.of(2027, 5, 5), LocalTime.of(20, 0)), de("Konzert am 5. Mai 20 Uhr"))
        assertEquals(QuickAdd.Parsed("Messe", LocalDate.of(2028, 1, 3), null), de("Messe 3. Jänner 2028"))
        assertEquals(QuickAdd.Parsed("Urlaub", LocalDate.of(2027, 8, 5), null, null, LocalDate.of(2027, 8, 7)), de("Urlaub 5.-7. August"))
        assertEquals(QuickAdd.Parsed("Urlaub", LocalDate.of(2027, 8, 30), null, null, LocalDate.of(2027, 9, 2)), de("Urlaub vom 30. August bis 2. September"))
        assertEquals(QuickAdd.Parsed("Dinner", LocalDate.of(2027, 5, 5), LocalTime.of(19, 0)), en("Dinner May 5 7pm"))
        assertEquals(QuickAdd.Parsed("Dinner", LocalDate.of(2028, 5, 5), LocalTime.of(19, 0)), en("Dinner on May 5th, 2028 at 7pm"))
        assertEquals(QuickAdd.Parsed("Trip", LocalDate.of(2027, 5, 5), null, null, LocalDate.of(2027, 5, 7)), en("Trip May 5-7"))
        assertEquals(QuickAdd.Parsed("Exam", LocalDate.of(2027, 6, 12), null), en("Exam 12th of June", Locale.UK))
        assertEquals(QuickAdd.Parsed("Jan abholen", today, LocalTime.of(10, 0)), de("um 10 Jan abholen"))
        assertEquals(QuickAdd.Parsed("31. Februar", today, null), de("31. Februar"))
        assertEquals(QuickAdd.Parsed("Meeting May", today, LocalTime.of(17, 0)), en("Meeting May 5pm"))
    }

    @Test fun weekdayAbbreviationsNeedATimeOrALeadingWord() {
        assertEquals(QuickAdd.Parsed("Elternabend", LocalDate.of(2026, 12, 24), LocalTime.of(19, 30)), de("Elternabend Do 19:30"))
        assertEquals(QuickAdd.Parsed("Sport", LocalDate.of(2026, 12, 23), LocalTime.of(18, 0), LocalTime.of(19, 0)), de("Sport Mi. 18-19 Uhr"))
        assertEquals(QuickAdd.Parsed("Brunch", LocalDate.of(2026, 12, 27), LocalTime.of(10, 0)), de("Brunch So 10 Uhr"))
        assertEquals(QuickAdd.Parsed("Rechnung", LocalDate.of(2026, 12, 25), null), de("Rechnung bis Fr"))
        assertEquals(QuickAdd.Parsed("Feier", LocalDate.of(2027, 1, 2), null), de("Feier Sa 2.1."))
        assertEquals(QuickAdd.Parsed("Call", LocalDate.of(2026, 12, 25), LocalTime.of(15, 0)), en("Call Fri 3pm"))
        assertEquals(QuickAdd.Parsed("Termin Fr. Müller", today, LocalTime.of(10, 0)), de("Termin Fr. Müller 10 Uhr"))
        assertEquals(QuickAdd.Parsed("So 3 Kisten holen", today, null), de("So 3 Kisten holen"))
        assertEquals(QuickAdd.Parsed("Do 3 pushups", today, null), en("Do 3 pushups"))
    }

    @Test fun englishSlashDatesFollowTheRegion() {
        assertEquals(LocalDate.of(2027, 5, 12), en("Dentist 5/12").date)
        assertEquals(LocalDate.of(2027, 12, 5), en("Dentist 5/12", Locale.UK).date)
        assertEquals(QuickAdd.Parsed("Trip", LocalDate.of(2027, 5, 12), null, null, LocalDate.of(2027, 5, 14)), en("Trip 5/12-5/14"))
        assertEquals(LocalDate.of(2028, 5, 12), en("Dentist 5/12/28").date)
        assertEquals("Add 1/2 cup", en("Add 1/2 cup").title)
        assertEquals("Support 24/7", en("Support 24/7", Locale.UK).title)
        assertEquals("Seite 5/12 lesen", de("Seite 5/12 lesen").title)
    }

    @Test fun weekdayShiftPresetsStartOnMondayAndTheRestToday() {
        val tuesday = today
        ShiftPresets.models.forEach { model ->
            val plan = ShiftPresets.plan(1, model, tuesday, { it })
            assertEquals(tuesday.toString(), plan.from)
            assertEquals(model.name, if (model.weekdays) 1 else 0, plan.positionAt(tuesday))
        }
        listOf("Normalschicht Mo–Fr", "Wechselschicht 2 Wochen", "Wechselschicht 3 Wochen").forEach { name ->
            val plan = ShiftPresets.plan(1, ShiftPresets.models.single { it.name == name }, tuesday, { it })
            plan.days(tuesday, tuesday.plusDays(42)).forEach { assertEquals("$name ${it.date}", it.date.dayOfWeek >= DayOfWeek.SATURDAY, plan.cycle[it.position!!] == "X") }
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29, 35], application = Application::class)
class AuditRound17Test {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val db get() = CalendarDatabase.get(context)
    private val manager get() = context.getSystemService(NotificationManager::class.java)
    private fun shown(tag: String) = manager.activeNotifications.singleOrNull { it.tag == tag }

    @Before fun clear() = runBlocking {
        db.events().all().forEach { db.events().delete(it.id) }; db.tasks().all().forEach { db.tasks().delete(it.id) }
        ReminderScheduler.rebuild(context); ExtraReminderScheduler.rebuild(context)
        Shadows.shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    }
    @After fun finish() = clear()

    @Test fun remindersOfMovedOrRemovedEventsClose() = runBlocking {
        val start = ZonedDateTime.now().plusMinutes(10).truncatedTo(ChronoUnit.MINUTES)
        fun event(at: ZonedDateTime) = Event(title = "Probe", start = at.toLocalDateTime().toString(), end = at.plusHours(1).toLocalDateTime().toString(), zone = at.zone.id, reminderMinutes = 15)
        val id = db.events().insert(event(start)); val travel = ExtraReminderScheduler.identity("travel", id)
        db.integrations().travel(TravelPlan(id, 15, 5))
        suspend fun show(at: ZonedDateTime) {
            ReminderScheduler.notify(context, id, at.toInstant().toEpochMilli()); ExtraReminderScheduler.notify(context, "travel", id, at.toInstant(), null)
            assertNotNull(shown(id.toString())); assertNotNull(shown(travel))
        }
        suspend fun rebuild() { ReminderScheduler.rebuild(context); ExtraReminderScheduler.rebuild(context) }
        show(start); rebuild()
        assertNotNull(shown(id.toString())); assertNotNull(shown(travel))
        db.events().update(event(start.plusMinutes(2)).copy(id = id)); rebuild()
        assertNull(shown(id.toString())); assertNull(shown(travel))
        show(start.plusMinutes(2)); db.events().delete(id); rebuild()
        assertNull(shown(id.toString())); assertNull(shown(travel))
    }

    @Test fun aTaskSnoozedPastMidnightIsOverdue() = runBlocking {
        val yesterday = LocalDate.now().minusDays(1)
        val task = CalendarTask(title = "Müll", due = yesterday.toString(), reminderTime = "23:30")
        val id = db.tasks().insert(task); val start = ExtraReminderScheduler.taskTime(task)!!
        TaskSnoozes.put(context, TaskSnoozes.Entry(id, task.due!!, start.toEpochMilli(), Instant.now().minusSeconds(1).toEpochMilli(), "23:30"))
        ExtraReminderScheduler.notify(context, "task", id, start, ExtraReminderScheduler.SNOOZED)
        assertEquals(context.text("Überfällig"), shown(ExtraReminderScheduler.identity("task", id))!!.notification.extras.getString(Notification.EXTRA_TEXT))
    }

    @Test fun aNewBackupFolderReturnsAccessToTheOldOne() {
        runCatching { androidx.work.WorkManager.initialize(context, androidx.work.Configuration.Builder().build()) }
        val old = Uri.parse("content://docs/tree/old"); val new = Uri.parse("content://docs/tree/new")
        AutoBackup.enable(context, old); AutoBackup.enable(context, new); AutoBackup.enable(context, new)
        assertEquals(listOf(new), context.contentResolver.persistedUriPermissions.map { it.uri })
        AutoBackup.disable(context)
        assertTrue(context.contentResolver.persistedUriPermissions.isEmpty())
    }

    @Test fun anInterruptedHolidayImportKeepsTheYearlyRenewal() {
        val store = HolidayStore(context) { error("offline") }
        fun ics(name: String) = listOf("BEGIN:VCALENDAR", "VERSION:2.0", "BEGIN:VEVENT", "UID:h", "DTSTART;VALUE=DATE:20200501", "DTEND;VALUE=DATE:20200502", "SUMMARY:$name", "RRULE:FREQ=YEARLY", "END:VEVENT", "END:VCALENDAR").joinToString("\r\n")
        store.importCalendarIcs(ics("Alt"), LocalDate.of(2025, 1, 1))
        val directory = context.filesDir.walkTopDown().first { it.name == "import.ics" }.parentFile!!
        val block = java.io.File(directory, "import.ics.new").apply { mkdirs() }; java.io.File(block, "x").writeText("x")
        runCatching { store.importCalendarIcs(ics("Neu"), LocalDate.of(2026, 1, 1)) }
        block.deleteRecursively()
        assertTrue(java.io.File(directory, "import.ics").readText().contains("RRULE:FREQ=YEARLY"))
        store.removeImport()
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = CalendarApplication::class)
class AuditRound17ActivityTest {
    @Test fun thePermissionSetupSurvivesRotation() {
        val saved = Bundle().apply { putStringArrayList("setupItems", arrayListOf("notifications")) }
        val controller = Robolectric.buildActivity(MainActivity::class.java).create(saved)
        val out = Bundle(); controller.saveInstanceState(out)
        assertEquals(listOf("notifications"), out.getStringArrayList("setupItems"))
        controller.destroy()
    }
}

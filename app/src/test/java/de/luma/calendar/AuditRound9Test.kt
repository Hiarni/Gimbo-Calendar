package de.luma.calendar

import de.luma.calendar.data.CalendarDatabase
import de.luma.calendar.integrations.*
import de.luma.calendar.model.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class AuditRound9Test {
    private fun d(v: String) = LocalDate.parse(v)
    private fun codes(p: ShiftPlan, from: String, days: Int) = p.days(d(from), d(from).plusDays(days.toLong())).joinToString("") { it.type?.id ?: "." }
    private fun regiePlan() = ShiftPresets.plan(1, ShiftPresets.models.first(), d("2026-01-01"), { it }).let {
        it.copy(types = it.types + ShiftPresets.types.getValue("R"), breaks = listOf(ShiftBreak("Regie", "2026-03-02", 3, ShiftEvery.MONTHS, 21, listOf("R", "R", "R", "R", "R", "X", "X"), byWeekday = true, position = 3)))
    }.checked()

    @Test fun movingValidFromKeepsTheRotationAfterThatDate() {
        val plan = regiePlan()
        val before = codes(plan, "2026-04-01", 70)
        assertNotEquals(before, codes(plan.copy(from = "2026-04-01"), "2026-04-01", 70))
        assertEquals(before, codes(plan.withFrom(d("2026-04-01"), d("2026-03-30")).checked(), "2026-04-01", 70))
        assertEquals(before, codes(plan.withFrom(d("2026-04-01"), d("2026-05-10")).checked(), "2026-04-01", 70))
        assertEquals(before, codes(plan.withFrom(d("2026-04-01"), d("2026-07-01")).checked(), "2026-04-01", 70))
        val earlier = plan.withFrom(d("2025-12-01"), d("2026-03-30")).checked()
        assertEquals(codes(plan, "2026-03-30", 60), codes(earlier, "2026-03-30", 60))
    }

    @Test fun reimportingATaskWithClearedNotesAndStarClearsThem() = runBlocking {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = CalendarDatabase.memoryBuilder(context).build()
        if (db.calendars().all().isEmpty()) UserCalendar.defaults().forEach { db.calendars().insert(it) }
        val first = ExchangedTask("steuer@example.test", CalendarTask(title = "Steuer", due = "2030-10-01", notes = "Belege", important = true))
        TaskExchange.apply(db, TaskExchange.preview(db, listOf(first)))
        val cleared = first.copy(task = first.task.copy(notes = "", important = false))
        val plan = TaskExchange.preview(db, listOf(cleared))
        assertEquals(TaskChange.UPDATE, plan.single().change)
        TaskExchange.apply(db, plan)
        val task = db.tasks().all().single()
        assertEquals("", task.notes); assertFalse(task.important)
        assertEquals(TaskChange.UNCHANGED, TaskExchange.preview(db, listOf(cleared)).single().change)
        db.close()
    }

    @Test fun aFailedStateWriteKeepsTaskAlarms() = runBlocking {
        val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
        val db = CalendarDatabase.get(app)
        db.tasks().insert(CalendarTask(title = "Arzt", due = LocalDate.now().plusDays(1).toString(), reminderTime = "08:00"))
        val failing = failingPrefs(app, "extra-reminders")
        de.luma.calendar.reminders.ExtraReminderScheduler.rebuild(failing)
        assertTrue(org.robolectric.Shadows.shadowOf(app.getSystemService(android.app.AlarmManager::class.java)).scheduledAlarms.isNotEmpty())
    }

    @Test fun aFailedSnoozeWriteKeepsEventAlarms() = runBlocking {
        val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
        val start = java.time.LocalDateTime.now().plusDays(1).withHour(9).withMinute(0).withSecond(0).withNano(0)
        CalendarDatabase.get(app).events().insert(Event(title = "Zahnarzt", start = start.toString(), end = start.plusHours(1).toString(), reminderMinutes = 30))
        de.luma.calendar.reminders.ReminderScheduler.rebuild(failingPrefs(app, "event-alarm-state"))
        assertTrue(org.robolectric.Shadows.shadowOf(app.getSystemService(android.app.AlarmManager::class.java)).scheduledAlarms.isNotEmpty())
    }

    @Test fun aBrokenLineInsideAnEventKeepsTheRestOfTheFile() {
        val text = listOf("BEGIN:VCALENDAR", "VERSION:2.0", "BEGIN:VEVENT", "UID:a", "DTSTART:20270110T090000Z", "DTEND:20270110T100000Z", "SUMMARY:Training",
            "DESCRIPTION:Bitte mitbringen", "Turnschuhe", "END:VEVENT", "BEGIN:VEVENT", "UID:b", "DTSTART:20270111T090000Z", "DTEND:20270111T100000Z", "SUMMARY:Spiel", "END:VEVENT", "END:VCALENDAR").joinToString("\r\n")
        val backup = de.luma.calendar.data.IcsFiles.read(text, java.time.ZoneId.of("Europe/Vienna"))
        assertEquals(listOf("Training", "Spiel"), backup.events.map { it.title })
    }

    @Test fun theWidgetJobWatchesCalendarChangesToo() {
        val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
        de.luma.calendar.widget.CalendarWidgets.watchSources(app, true, renew = true)
        val job = app.getSystemService(android.app.job.JobScheduler::class.java).allPendingJobs.single()
        assertEquals(android.provider.CalendarContract.CONTENT_URI, job.triggerContentUris!!.single().uri)
    }

    @Test fun aSpecialPhaseIsCheckedWithoutTheRestOfThePlan() {
        val plan = regiePlan().copy(name = "")
        assertTrue(runCatching { plan.checked() }.isFailure)
        val ids = plan.types.map { it.id }.toSet()
        assertSame(plan.breaks.single(), plan.breaks.single().checked(ids, plan.cycle.size))
        assertTrue(runCatching { plan.breaks.single().copy(days = 200).checked(ids, plan.cycle.size) }.isFailure)
        assertTrue(runCatching { plan.breaks.single().copy(first = "1800-01-01").checked(ids, plan.cycle.size) }.isFailure)
    }

    @Test fun quickAddInsideTheSpringGapGetsASavableTime() {
        val (start, end) = de.luma.calendar.ui.quickTimes(d("2027-03-28"), java.time.LocalTime.of(2, 30), java.time.ZoneId.of("Europe/Berlin"))
        assertEquals(java.time.LocalDateTime.parse("2027-03-28T03:30"), start)
        assertEquals(java.time.LocalDateTime.parse("2027-03-28T04:30"), end)
        assertEquals(java.time.LocalDateTime.parse("2027-03-28T03:30"), de.luma.calendar.ui.quickTimes(d("2027-03-28"), java.time.LocalTime.of(1, 30), java.time.ZoneId.of("Europe/Berlin")).second)
        assertEquals(java.time.LocalDateTime.parse("2027-03-28T10:00") to java.time.LocalDateTime.parse("2027-03-28T11:00"), de.luma.calendar.ui.quickTimes(d("2027-03-28"), java.time.LocalTime.of(10, 0), java.time.ZoneId.of("Europe/Berlin")))
    }

    @Test fun aDateTimeRecurrenceIdOnAnAllDaySeriesCancelsThatDay() {
        val text = listOf("BEGIN:VCALENDAR", "VERSION:2.0",
            "BEGIN:VEVENT", "UID:week", "SUMMARY:Sport", "DTSTART;VALUE=DATE:20270104", "DTEND;VALUE=DATE:20270105", "RRULE:FREQ=WEEKLY;COUNT=4", "END:VEVENT",
            "BEGIN:VEVENT", "UID:week", "RECURRENCE-ID:20270111T000000", "STATUS:CANCELLED", "SUMMARY:Sport", "DTSTART;VALUE=DATE:20270111", "DTEND;VALUE=DATE:20270112", "END:VEVENT",
            "END:VCALENDAR").joinToString("\r\n")
        val backup = de.luma.calendar.data.IcsFiles.read(text, java.time.ZoneId.of("Europe/Vienna"))
        assertEquals(listOf("2027-01-11T00:00"), backup.exceptions.map { it.originalStart })
        assertEquals(0, backup.skipped)
    }

    private fun failingPrefs(app: android.app.Application, failing: String) = object : android.content.ContextWrapper(app) {
        override fun getSharedPreferences(name: String?, mode: Int): android.content.SharedPreferences {
            val real = super.getSharedPreferences(name, mode)
            if (name != failing) return real
            return java.lang.reflect.Proxy.newProxyInstance(javaClass.classLoader, arrayOf(android.content.SharedPreferences::class.java)) { _, m, args ->
                if (m.name != "edit") m.invoke(real, *(args ?: emptyArray())) else {
                    val editor = real.edit()
                    java.lang.reflect.Proxy.newProxyInstance(javaClass.classLoader, arrayOf(android.content.SharedPreferences.Editor::class.java)) { proxy, e, values ->
                        if (e.name == "commit") { editor.apply(); false } else e.invoke(editor, *(values ?: emptyArray())).let { if (it === editor) proxy else it }
                    }
                }
            } as android.content.SharedPreferences
        }
    }
}

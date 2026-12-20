package de.luma.calendar

import de.luma.calendar.model.*
import de.luma.calendar.reminders.ExtraReminderScheduler
import de.luma.calendar.reminders.ReminderLedger
import de.luma.calendar.reminders.ReminderScheduler
import de.luma.calendar.ui.weekStart
import de.luma.calendar.ui.weekViewStart
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.*
import java.time.temporal.WeekFields
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class AuditRound3Test {
    private fun d(v: String) = LocalDate.parse(v)

    @Test fun quickAddPrefersTheExplicitDateOverATimeWithADot() {
        val today = d("2026-12-20")
        assertEquals(QuickAdd.Parsed("Treffen", d("2026-12-24"), LocalTime.of(18, 30)), QuickAdd.parse("Treffen 18.30 am 24.12.", today, Locale.GERMAN))
        assertEquals(QuickAdd.Parsed("Treffen", d("2026-12-24"), LocalTime.of(18, 10)), QuickAdd.parse("Treffen 18.10 am 24.12.", today, Locale.GERMAN))
        assertNull(QuickAdd.parse("morgen 10 Uhr", today, Locale.GERMAN))
        assertEquals(QuickAdd.Parsed("", today.plusDays(1), LocalTime.of(10, 0)), QuickAdd.parse("morgen 10 Uhr", today, Locale.GERMAN, allowEmpty = true))
        assertNull(QuickAdd.parse("   ", today, Locale.GERMAN, allowEmpty = true))
    }

    @Test fun weekTitleUsesTheWeekThatIsShown() {
        val sunday = d("2026-12-20")
        assertEquals(d("2026-12-14"), weekViewStart(sunday, 5, mondayFirst = false))
        assertEquals(51, weekViewStart(sunday, 5, false).get(WeekFields.ISO.weekOfWeekBasedYear()))
        assertEquals(sunday, weekViewStart(sunday, 7, false))
        assertEquals(d("2026-12-14"), weekViewStart(sunday, 7, true))
        assertEquals(sunday, weekViewStart(sunday, 3, true))
        assertEquals(d("2026-11-30"), weekStart(d("2026-12-01"), true))
        assertEquals(d("2026-11-29"), weekStart(d("2026-12-01"), false))
    }

    @Test fun allDayAndTaskReminderKeysSurviveATimeZoneChange() {
        val birthday = Event(id = 7, title = "Geburtstag", start = "2026-12-24T00:00", end = "2026-12-25T00:00", allDay = true, reminderMinutes = 0, allDayReminderTime = "09:00")
        fun key(zone: String) = EventEngine.occurrences(listOf(birthday), d("2026-12-23"), d("2026-12-26"), ZoneId.of(zone)).single().let { ReminderScheduler.deliveryKey(it, 0, birthday.reminderAt(it, 0)) }
        val vienna = key("Europe/Vienna"); val london = key("Europe/London")
        assertNotEquals(vienna, london)
        assertTrue(ReminderLedger.has(setOf(vienna), london))
        assertFalse(ReminderLedger.has(setOf(vienna), key("Europe/London").replace("2026-12-24", "2026-12-25")))
        val later = birthday.copy(allDayReminderTime = "17:00")
        val moved = EventEngine.occurrences(listOf(later), d("2026-12-23"), d("2026-12-26"), ZoneId.of("Europe/Vienna")).single().let { ReminderScheduler.deliveryKey(it, 0, later.reminderAt(it, 0)) }
        assertFalse(ReminderLedger.has(setOf(vienna), moved))
        val timed = ReminderLedger.key("event", 7, Instant.ofEpochSecond(3600), "0|7/x")
        assertFalse(ReminderLedger.has(setOf(ReminderLedger.key("event", 7, Instant.ofEpochSecond(7200), "0|7/x")), timed))
        val task = CalendarTask(id = 3, title = "Müll", due = "2026-12-24", calendarId = 1, reminderTime = "09:00")
        assertFalse(ReminderLedger.has(setOf(ExtraReminderScheduler.taskKey(task, Instant.ofEpochSecond(100))), ExtraReminderScheduler.taskKey(task.copy(reminderTime = "17:00"), Instant.ofEpochSecond(100))))
        assertTrue(ReminderLedger.has(setOf(ExtraReminderScheduler.taskKey(task, Instant.ofEpochSecond(100))), ExtraReminderScheduler.taskKey(task, Instant.ofEpochSecond(3700))))
        assertFalse(ReminderLedger.has(setOf(ExtraReminderScheduler.taskKey(task, Instant.ofEpochSecond(100))), ExtraReminderScheduler.taskKey(task.copy(due = "2026-12-25"), Instant.ofEpochSecond(100))))
    }

    @Test fun catchUpRemindersWaitAMinuteSoTheyDoNotCascade() {
        val now = Instant.parse("2026-12-20T09:00:00Z")
        assertEquals(now.plusSeconds(60), ReminderLedger.due(now.minusSeconds(1), now.plusSeconds(3600), now, false))
    }

    @Test fun dayChangesOutsideThePlanAreNotStored() {
        val plan = ShiftPresets.plan(1, ShiftPresets.models.first(), d("2026-01-05"), { it }).copy(end = "2026-01-31").checked()
        val changed = plan.withDays(d("2026-01-01"), d("2026-02-05"), "U")
        assertTrue(changed.overrides.isNotEmpty())
        assertTrue(changed.overrides.keys.all { it >= "2026-01-05" && it <= "2026-01-31" })
    }

    @Test fun balanceCountsEveryMonthSinceThePlanStarted() {
        val plan = ShiftPresets.plan(1, ShiftPresets.models.first(), d("2012-01-01"), { it }).copy(target = 100 * 60).checked()
        val month = YearMonth.of(2026, 12)
        val before = generateSequence(YearMonth.of(2012, 1)) { it.plusMonths(1) }.takeWhile { it < month }.sumOf { m -> ShiftWork.month(plan, m, emptySet()).let { it.total - (it.target ?: 0) } }
        val account = ShiftWork.account(plan, month, emptySet())
        assertEquals(before + account.total - account.target!!, account.balance)
    }

    @Test fun lateEveningOffersNoSlotInThePast() {
        assertNull(DayPlan.freeSlot(emptyList(), d("2026-12-20"), d("2026-12-20").atTime(23, 50), 30))
    }

    @Test fun taskSnoozeSurvivesATimeZoneChange() {
        val task = CalendarTask(id = 4, title = "Anrufen", due = "2026-12-24", calendarId = 1, reminderTime = "09:00")
        val berlin = ExtraReminderScheduler.taskTime(task, ZoneId.of("Europe/Berlin"))!!
        val entry = de.luma.calendar.reminders.TaskSnoozes.Entry(4, "2026-12-24", berlin.toEpochMilli(), berlin.plusSeconds(3600).toEpochMilli(), "09:00")
        assertTrue(de.luma.calendar.reminders.TaskSnoozes.valid(entry, task))
        assertFalse(de.luma.calendar.reminders.TaskSnoozes.valid(entry, task.copy(reminderTime = "10:00")))
    }
}

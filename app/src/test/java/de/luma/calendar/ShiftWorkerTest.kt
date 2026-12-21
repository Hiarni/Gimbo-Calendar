package de.luma.calendar

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import de.luma.calendar.data.IcsFiles
import de.luma.calendar.data.ShiftStore
import de.luma.calendar.model.*
import de.luma.calendar.reminders.ShiftReminders
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.time.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class ShiftWorkerTest {
    private val berlin = ZoneId.of("Europe/Berlin")
    private fun d(v: String) = LocalDate.parse(v)
    private val early = ShiftType("F", "Früh", "F", 0xFFF2B33D, "06:00", "14:00")
    private val night = ShiftType("N", "Nacht", "N", 0xFF6A6FD8, "22:00", "06:00")
    private val free = ShiftType("X", "Frei", "–", 0xFF4CAF50, off = true)
    private val regie = ShiftType("R", "Regie", "R", 0xFF9B6BCF, "07:00", "15:30")
    private fun plan(id: Long, types: List<ShiftType>, cycle: String, anchor: String, vararg overrides: Pair<String, String>) =
        ShiftPlan(id, "Plan $id", types, cycle.map { it.toString() }, anchor, overrides = overrides.toMap()).checked()

    @Test fun eveningReminderSkipsFreeDaysAndNamesPhase() {
        val phase = ShiftBreak("Regie", "2026-01-12", 4, ShiftEvery.WEEKS, 7, listOf("R", "R", "R", "R", "R", "X", "X"), byWeekday = true)
        val p = plan(1, listOf(early, free, regie), "FX", "2026-01-05").copy(breaks = listOf(phase), remind = true).checked()
        assertNull(ShiftWork.nextEvening(listOf(p.copy(remind = false)), ZonedDateTime.of(2026, 1, 5, 19, 0, 0, 0, berlin)))
        assertEquals(ZonedDateTime.of(2026, 1, 6, 20, 0, 0, 0, berlin), ShiftWork.nextEvening(listOf(p), ZonedDateTime.of(2026, 1, 5, 19, 0, 0, 0, berlin)))
        assertEquals(ZonedDateTime.of(2026, 1, 8, 20, 0, 0, 0, berlin), ShiftWork.nextEvening(listOf(p), ZonedDateTime.of(2026, 1, 6, 20, 0, 1, 0, berlin)))
        assertNull(ShiftWork.nextEvening(listOf(p.copy(enabled = false)), ZonedDateTime.of(2026, 1, 5, 19, 0, 0, 0, berlin)))
        assertTrue(ShiftWork.eveningDue(listOf(p.copy(enabled = false)), ZonedDateTime.of(2026, 1, 6, 20, 0, 0, 0, berlin)).isEmpty())
        assertEquals(ZonedDateTime.of(2026, 1, 6, 20, 0, 0, 0, berlin), ShiftWork.nextEvening(listOf(p), ZonedDateTime.of(2026, 1, 6, 0, 0, 0, 0, berlin)))
        assertEquals(ZonedDateTime.of(2026, 1, 8, 20, 0, 0, 0, berlin), ShiftWork.nextEvening(listOf(p), ZonedDateTime.of(2026, 1, 6, 0, 0, 0, 0, berlin)) { _, at -> at.dayOfMonth == 6 })
        assertTrue(ShiftWork.eveningDue(listOf(p), ZonedDateTime.of(2026, 1, 5, 20, 0, 0, 0, berlin)).isEmpty())
        val due = ShiftWork.eveningDue(listOf(p), ZonedDateTime.of(2026, 1, 6, 20, 0, 0, 0, berlin)).single()
        assertEquals("Früh 06:00–14:00", ShiftWork.line(due.second) { it.toString() })
        assertTrue(ShiftWork.eveningDue(listOf(p), ZonedDateTime.of(2026, 1, 6, 20, 1, 0, 0, berlin)).isEmpty())
        val regieDay = ShiftWork.eveningDue(listOf(p), ZonedDateTime.of(2026, 1, 11, 20, 0, 0, 0, berlin)).single().second
        assertEquals("Regie", regieDay.phase?.name)
        assertEquals("Regie 07:00–15:30", ShiftWork.line(regieDay) { it.toString() })
        assertEquals(ZonedDateTime.of(2026, 1, 10, 20, 0, 0, 0, berlin), ShiftWork.nextEvening(listOf(p), ZonedDateTime.of(2026, 1, 9, 21, 0, 0, 0, berlin)))
        assertEquals(ZonedDateTime.of(2026, 1, 11, 20, 0, 0, 0, berlin), ShiftWork.nextEvening(listOf(p), ZonedDateTime.of(2026, 1, 10, 20, 30, 0, 0, berlin)))
    }

    @Test fun hoursAccountCountsNightAcrossMidnightAndDstSundayAndHolidays() {
        val p = plan(1, listOf(night, free), "NX", "2026-03-02").copy(target = 40 * 60, weekly = true).checked()
        val holidays = setOf(d("2026-03-04"), d("2026-03-15"))
        val march = ShiftWork.account(p, YearMonth.of(2026, 3), holidays, berlin)
        assertEquals(14 * 480 + 420, march.planned)
        assertEquals(march.planned, march.night)
        assertEquals((6 + 2 + 2 + 5) * 60, march.sunday)
        assertEquals((2 + 6) * 60, march.holiday)
        assertEquals(1, march.holidayShifts)
        assertEquals(10286, march.target)
        assertEquals(7140 - 10286, march.balance)
        val april = ShiftWork.account(p, YearMonth.of(2026, 4), holidays, berlin)
        assertEquals(15 * 480, april.planned)
        assertEquals(7140 - 10286 + 7200 - 10286, april.balance)
        assertEquals(9290, ShiftWork.target(p.copy(target = 160 * 60, weekly = false), YearMonth.of(2026, 3)))
        assertNull(ShiftWork.account(p.copy(target = 0), YearMonth.of(2026, 3), holidays, berlin).balance)
        assertEquals(0, ShiftWork.target(p.copy(end = "2026-02-28"), YearMonth.of(2026, 3)))
    }

    @Test fun dayShiftsHaveNoNightHoursAndTwentyFourHourServiceSpansMidnight() {
        val service = ShiftType("D", "Dienst 24 h", "D", 0xFFD9534F, "07:00", "07:00")
        val p = plan(1, listOf(early, service, free), "FDX", "2026-06-01")
        val june = ShiftWork.month(p, YearMonth.of(2026, 6), emptySet(), berlin)
        assertEquals(10 * 480 + 10 * 1440, june.planned)
        assertEquals(10 * 480, june.night)
        assertTrue(june.sunday > 0)
        assertEquals(0, june.holiday)
    }

    @Test fun freeDaysTogetherNeedAllPlansWithoutWorkShift() {
        val a = plan(1, listOf(early, free), "FFFFFXX", "2026-01-05")
        val b = plan(2, listOf(early, free), "FFFFFXX", "2026-01-05", "2026-01-10" to "F", "2026-01-14" to "X")
        val c = plan(3, listOf(early, free), "FFFFFXX", "2026-01-05", "2026-01-14" to "")
        assertEquals(listOf(d("2026-01-11") to d("2026-01-11"), d("2026-01-17") to d("2026-01-18")), ShiftWork.freeTogether(listOf(a, b), d("2026-01-05"), d("2026-01-19")))
        assertEquals(listOf(d("2026-01-14") to d("2026-01-14")), ShiftWork.freeTogether(listOf(a.copy(overrides = mapOf("2026-01-14" to "X")), b, c), d("2026-01-12"), d("2026-01-17")))
    }

    @Test fun sharedIcsHasTimedShiftsAndAllDayFreeDays() {
        val p = plan(1, listOf(early, night, free), "FNX", "2026-01-01").copy(enabled = false)
        val text = ShiftStore.ics(p, d("2026-01-01"), d("2026-02-01"), berlin)
        assertEquals(31, Regex("BEGIN:VEVENT").findAll(text).count())
        assertTrue(text.contains("DTSTART;TZID=Europe/Berlin:20260101T060000"))
        assertTrue(text.contains("DTEND;TZID=Europe/Berlin:20260101T140000"))
        assertTrue(text.contains("DTSTART;TZID=Europe/Berlin:20260102T220000"))
        assertTrue(text.contains("DTEND;TZID=Europe/Berlin:20260103T060000"))
        assertTrue(text.contains("DTSTART;VALUE=DATE:20260103"))
        assertTrue(text.contains("SUMMARY:Früh"))
        val read = IcsFiles.read(text, berlin)
        assertEquals(31, read.events.size)
        assertEquals(10, read.events.count { it.allDay })
    }

    @Test fun oldPlansWithoutNewFieldsStillReadAndNewFieldsRoundTrip() {
        val p = plan(1, listOf(early, free), "FX", "2026-01-05").copy(remind = true, remindAt = "19:30", target = 38 * 60 + 30, weekly = true).checked()
        assertEquals(listOf(p), ShiftCodec.read(JSONArray(ShiftCodec.json(listOf(p)).toString())))
        val old = ShiftCodec.json(p).apply { listOf("remind", "remindAt", "target", "weekly").forEach { remove(it) } }
        val read = ShiftCodec.read(old)
        assertFalse(read.remind); assertEquals("20:00", read.remindAt); assertEquals(0, read.target); assertFalse(read.weekly)
        assertThrows(IllegalArgumentException::class.java) { p.copy(remindAt = "25:00").checked() }
        assertThrows(IllegalArgumentException::class.java) { p.copy(target = 169 * 60).checked() }
    }

    @Test fun reminderIsScheduledAndShownOnceWithNotificationPermission() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        Shadows.shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val now = ZonedDateTime.now().withSecond(0).withNano(0)
        val time = now.toLocalTime().toString().take(5)
        ShiftStore(context).write(listOf(plan(1, listOf(early, free), "F", now.toLocalDate().minusDays(3).toString()).copy(remind = true, remindAt = time)))
        ShiftReminders.rebuild(context)
        val alarms = Shadows.shadowOf(context.getSystemService(AlarmManager::class.java)).scheduledAlarms
        val at = now.toLocalDate().atTime(LocalTime.parse(time)).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        @Suppress("DEPRECATION") assertEquals(at, alarms.single().triggerAtTime)
        ShiftReminders.notify(context, at)
        ShiftReminders.notify(context, at)
        ShiftReminders.rebuild(context)
        @Suppress("DEPRECATION") assertEquals(now.toLocalDate().plusDays(1).atTime(LocalTime.parse(time)).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
            Shadows.shadowOf(context.getSystemService(AlarmManager::class.java)).scheduledAlarms.single().triggerAtTime)
        val shown = Shadows.shadowOf(context.getSystemService(NotificationManager::class.java)).allNotifications.filter { it.channelId == ShiftReminders.CHANNEL }
        assertEquals(1, shown.size)
        assertTrue(shown.single().extras.getCharSequence("android.title").toString().contains("Früh"))
    }

    private fun store(context: Application, plans: List<ShiftPlan>) { listOf("shifts.json", "shifts.json.bak", "shifts.json.new").forEach { java.io.File(context.filesDir, it).delete() }; ShiftStore(context).write(plans) }

    @Test fun reminderWakesUpAgainAfterALongBreakWithoutShifts() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val today = LocalDate.now()
        store(context, listOf(plan(1, listOf(early, free), "F", today.plusDays(90).toString()).copy(from = today.plusDays(90).toString(), remind = true)))
        ShiftReminders.rebuild(context)
        @Suppress("DEPRECATION") val at = Shadows.shadowOf(context.getSystemService(AlarmManager::class.java)).scheduledAlarms.single().triggerAtTime
        assertTrue(at > System.currentTimeMillis() + 50L * 24 * 3600 * 1000 && at < System.currentTimeMillis() + 61L * 24 * 3600 * 1000)
        store(context, listOf(plan(1, listOf(early, free), "F", today.plusDays(90).toString()).copy(from = today.plusDays(90).toString(), remind = false)))
        ShiftReminders.rebuild(context)
        assertTrue(Shadows.shadowOf(context.getSystemService(AlarmManager::class.java)).scheduledAlarms.isEmpty())
    }

    @Test fun shiftRemindersCountAsWaitingForTheLateReminderWarning() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val notices = context.getSharedPreferences("notices", 0)
        de.luma.calendar.reminders.Notices.reminders(context, false)
        store(context, listOf(plan(1, listOf(early, free), "F", LocalDate.now().minusDays(3).toString()).copy(remind = true)))
        ShiftReminders.rebuild(context)
        assertTrue(notices.getBoolean("reminders-waiting", false))
        store(context, emptyList())
        ShiftReminders.rebuild(context)
        assertFalse(notices.getBoolean("reminders-waiting", false))
    }
}

package de.luma.calendar

import android.Manifest
import android.app.*
import android.content.Context
import android.graphics.drawable.BitmapDrawable
import android.widget.*
import androidx.test.core.app.ApplicationProvider
import de.luma.calendar.data.*
import de.luma.calendar.model.*
import de.luma.calendar.reminders.*
import de.luma.calendar.widget.*
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*
import java.time.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29, 35], application = CalendarApplication::class, qualifiers = "en-rGB")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GimboWidgetReminderTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val db get() = CalendarDatabase.get(context)
    @Before fun clear() = runBlocking {
        org.robolectric.shadows.ShadowAlarmManager.setCanScheduleExactAlarms(true)
        (context.applicationContext as CalendarApplication).scope.cancel()
        (context.applicationContext as CalendarApplication).deviceConnections.close()
        db.events().all().forEach { db.events().delete(it.id) }; db.tasks().all().forEach { db.tasks().delete(it.id) }
        ReminderScheduler.rebuild(context); ExtraReminderScheduler.rebuild(context)
        context.getSharedPreferences("widget-settings", 0).edit().clear().commit()
        context.getSharedPreferences("device-calendar-links", 0).edit().clear().commit()
        Shadows.shadowOf(context.applicationContext as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    }
    @After fun finish() = runBlocking {
        db.events().all().forEach { db.events().delete(it.id) }; db.tasks().all().forEach { db.tasks().delete(it.id) }
        ReminderScheduler.rebuild(context); ExtraReminderScheduler.rebuild(context)
    }
    private fun render(id: Int, events: List<Event> = emptyList(), tasks: List<CalendarTask> = emptyList()) = CalendarWidgets.render(context, id, false, AppSettings(theme = ThemeMode.LIGHT), events, UserCalendar.defaults(), emptyList(), tasks, false).apply(context, android.appwidget.AppWidgetHostView(context))
    @Test fun perInstanceStylesPreserveRoundedAlphaAndExplicitInkAndOldSettingsDefaults() {
        assertTrue(context.getDrawable(R.mipmap.ic_launcher) is android.graphics.drawable.AdaptiveIconDrawable)
        if (android.os.Build.VERSION.SDK_INT >= 33) assertNotNull((context.getDrawable(R.mipmap.ic_launcher) as android.graphics.drawable.AdaptiveIconDrawable).monochrome)
        val store = WidgetSettingsStore(context)
        store.write(1, WidgetSettings(opacity = 25, ink = WidgetInk.LIGHT, textScale = 140, corners = 32))
        store.write(2, WidgetSettings(opacity = 100, ink = WidgetInk.DARK, corners = 0))
        val first = render(1); val second = render(2)
        val surface = first.findViewById<ImageView>(R.id.widget_surface)
        assertEquals(63, surface.imageAlpha)
        assertEquals(32f * context.resources.displayMetrics.density, (surface.drawable as android.graphics.drawable.GradientDrawable).cornerRadius, .5f)
        assertEquals(0f, (second.findViewById<ImageView>(R.id.widget_surface).drawable as android.graphics.drawable.GradientDrawable).cornerRadius, .01f)
        assertEquals(0xFFF4F4FA.toInt(), first.findViewById<TextView>(R.id.widget_title).currentTextColor)
        assertEquals(0xFF14181F.toInt(), second.findViewById<TextView>(R.id.widget_title).currentTextColor)
        assertTrue(first.findViewById<TextView>(R.id.widget_title).textSize > second.findViewById<TextView>(R.id.widget_title).textSize)
        context.getSharedPreferences("widget-settings", 0).edit().putString("3", "{\"calendars\":null,\"holidays\":true,\"opacity\":40,\"entries\":7}").commit()
        assertEquals(40, store.read(3).opacity); assertEquals(WidgetLayout.DEFAULT, store.read(3).layout); assertEquals(100, store.read(3).textScale)
        assertTrue(runCatching { store.write(4, WidgetSettings(textScale = 200)) }.isFailure)
    }
    @Test fun realMonthCellsOpenTheirOwnDateAndHiddenControlsCanBeConfiguredAgain() {
        WidgetSettingsStore(context).write(1, WidgetSettings(layout = WidgetLayout.MONTH, header = false, add = false, configure = false))
        val view = render(1)
        assertEquals(if (android.os.Build.VERSION.SDK_INT >= 31) android.view.View.GONE else android.view.View.VISIBLE, view.findViewById<LinearLayout>(R.id.widget_header).visibility)
        val grid = view.findViewById<LinearLayout>(R.id.widget_days)
        assertTrue(grid.childCount in 5..7)
        val target = LocalDate.now().withDayOfMonth(15)
        var clicked = false
        for (row in 1 until grid.childCount) {
            val week = grid.getChildAt(row) as LinearLayout
            for (column in 0 until week.childCount) {
                val cell = week.getChildAt(column)
                if (cell.findViewById<TextView>(R.id.widget_day_number)?.text?.toString() == "15") { assertTrue(cell.performClick()); clicked = true }
            }
        }
        assertTrue(clicked)
        val launch = Shadows.shadowOf(context.applicationContext as Application).nextStartedActivity
        assertEquals(target.toString(), launch.getStringExtra("date"))
        assertEquals(-1L, launch.getLongExtra("eventId", 0))
    }
    @Test fun taskRowsRespectCalendarCompletionAndHorizonAndOpenTasksWithoutCompletingThem() {
        val today = LocalDate.now()
        WidgetSettingsStore(context).write(1, WidgetSettings(calendars = setOf(2), tasks = true, horizon = 7, entries = 15, header = false))
        val tasks = listOf(CalendarTask(id = 1, title = "Overdue task", calendarId = 2, due = today.minusDays(1).toString()), CalendarTask(id = 2, title = "Wrong calendar", calendarId = 1),
            CalendarTask(id = 3, title = "Completed", calendarId = 2, completed = true), CalendarTask(id = 4, title = "Later", calendarId = 2, due = today.plusDays(10).toString()))
        val view = render(1, tasks = tasks)
        val rows = view.lists().single()
        val live = if (android.os.Build.VERSION.SDK_INT >= 31) CalendarWidgets.render(context, 1, false, AppSettings(theme = ThemeMode.LIGHT), emptyList(), UserCalendar.defaults(), emptyList(), tasks, false).views.apply(context, android.appwidget.AppWidgetHostView(context)).lists().single() else null
        assertEquals(1, rows.rows().size)
        assertTrue(rows.rows().first().findViewById<TextView>(R.id.widget_event_title).text.contains("Overdue task"))
        live?.let { it.tap(0); assertEquals("tasks", Shadows.shadowOf(context.applicationContext as Application).nextStartedActivity.getStringExtra("page")) }
        assertFalse(tasks.first().completed)
        val check = rows.rows().first().findViewById<android.view.View>(R.id.widget_event_check)
        assertEquals(android.view.View.VISIBLE, check.visibility)
        assertTrue(check.contentDescription.toString().endsWith("Overdue task"))
        assertTrue(rows.rows().first().findViewById<TextView>(R.id.widget_event_time).text.startsWith("Overdue · "))
        if (live == null) return
        live.tap(0, R.id.widget_event_check)
        val tapped = Shadows.shadowOf(context.applicationContext as Application).nextStartedActivity
        assertEquals(WidgetTapActivity::class.java.name, tapped.component?.className)
        org.robolectric.Robolectric.buildActivity(WidgetTapActivity::class.java, tapped).create()
        val broadcast = Shadows.shadowOf(context.applicationContext as Application).broadcastIntents.last()
        assertEquals(CalendarWidgets.TASK, broadcast.action); assertEquals(1L, broadcast.getLongExtra("task", 0)); assertEquals(tasks.first().due, broadcast.getStringExtra("due"))
    }
    @Test fun schedulerCreatesIndependentOffsetsAndCancelsRemovedOffsetsAndDeletedEvents() = runBlocking {
        val start = LocalDateTime.now().plusDays(2).withSecond(0).withNano(0)
        val id = db.events().insert(Event(title = "Offsets", start = start.toString(), end = start.plusHours(1).toString(), reminderMinutes = 15, additionalReminders = listOf(0, 60)))
        ReminderScheduler.rebuild(context)
        val alarms = Shadows.shadowOf(context.getSystemService(AlarmManager::class.java))
        val offsets = alarms.scheduledAlarms.map { Shadows.shadowOf(it.operation).savedIntent.getIntExtra("minutes", -1) }.toSet()
        assertEquals(setOf(0, 15, 60), offsets)
        db.events().update(db.events().find(id)!!.copy(additionalReminders = emptyList()))
        ReminderScheduler.rebuild(context)
        assertEquals(1, alarms.scheduledAlarms.size)
        db.events().delete(id); ReminderScheduler.rebuild(context)
        assertTrue(alarms.scheduledAlarms.isEmpty())
    }
    @Test fun aSnoozeFollowsTheSeriesThatIsSplit() = runBlocking {
        val start = Instant.now().plusSeconds(120).atZone(ZoneId.systemDefault()).toLocalDateTime().withNano(0); val first = start.minusDays(3)
        val id = db.events().insert(Event(title = "Dienst", start = first.toString(), end = first.plusHours(2).toString(), repeat = Repeat.DAILY, reminderMinutes = 15)); val event = db.events().find(id)!!
        val occurrence = EventEngine.occurrences(listOf(event), start.toLocalDate(), start.toLocalDate().plusDays(1)).single { it.start.toLocalDateTime() == start }
        ReminderScheduler.notify(context, id, occurrence.start.toInstant().toEpochMilli(), occurrence.key, 15)
        ReminderScheduler.snooze(context, Shadows.shadowOf(Shadows.shadowOf(context.getSystemService(NotificationManager::class.java)).getNotification(id.toString(), 1).actions.first().actionIntent).savedIntent)
        val alarms = Shadows.shadowOf(context.getSystemService(AlarmManager::class.java)); val planned = alarms.scheduledAlarms.minOf { it.triggerAtTime }
        val next = EventRepository(db).saveFuture(event, occurrence.originalStart!!, event.futureDraft(occurrence.originalStart!!).copy(location = "Halle 2")); assertNotEquals(id, next)
        ReminderScheduler.moveSnoozes(context, id, next, occurrence.originalStart!!); ReminderScheduler.rebuild(context)
        assertEquals(1, alarms.scheduledAlarms.count { it.triggerAtTime == planned })
        Shadows.shadowOf(context.getSystemService(NotificationManager::class.java)).let { shown -> assertNull(shown.getNotification(next.toString(), 1)) }
    }
    @Test fun aSnoozeSurvivesTurningTheRestIntoASingleEvent() = runBlocking {
        val start = Instant.now().plusSeconds(120).atZone(ZoneId.systemDefault()).toLocalDateTime().withNano(0); val first = start.minusDays(3)
        val id = db.events().insert(Event(title = "Dienst", start = first.toString(), end = first.plusHours(2).toString(), repeat = Repeat.DAILY, reminderMinutes = 15)); val event = db.events().find(id)!!
        val occurrence = EventEngine.occurrences(listOf(event), start.toLocalDate(), start.toLocalDate().plusDays(1)).single { it.start.toLocalDateTime() == start }
        ReminderScheduler.notify(context, id, occurrence.start.toInstant().toEpochMilli(), occurrence.key, 15)
        ReminderScheduler.snooze(context, Shadows.shadowOf(Shadows.shadowOf(context.getSystemService(NotificationManager::class.java)).getNotification(id.toString(), 1).actions.first().actionIntent).savedIntent)
        val alarms = Shadows.shadowOf(context.getSystemService(AlarmManager::class.java)); val planned = alarms.scheduledAlarms.minOf { it.triggerAtTime }
        val next = EventRepository(db).saveFuture(event, occurrence.originalStart!!, event.futureDraft(occurrence.originalStart!!).copy(repeat = Repeat.NONE)); assertNotEquals(id, next)
        ReminderScheduler.moveSnoozes(context, id, next, occurrence.originalStart!!); ReminderScheduler.rebuild(context)
        assertEquals(1, alarms.scheduledAlarms.count { it.triggerAtTime == planned })
        Shadows.shadowOf(context.getSystemService(NotificationManager::class.java)).let { shown -> assertNull(shown.getNotification(next.toString(), 1)) }
    }
    @Test fun bothRemindersOfASeriesAreRememberedForCatchingUp(): Unit = runBlocking {
        val base = LocalDateTime.now().withNano(0).withSecond(0).plusHours(2); val first = base.minusDays(1)
        val id = db.events().insert(Event(title = "Kurs", start = first.toString(), end = first.plusHours(3).toString(), repeat = Repeat.DAILY, reminderMinutes = 0)); val event = db.events().find(id)!!
        db.exceptions().save(EventException(id, first.toString(), event.copy(start = base.plusHours(1).toString(), end = base.plusHours(4).toString(), repeat = Repeat.NONE)))
        db.integrations().travel(TravelPlan(id, 10, 0))
        ReminderScheduler.rebuild(context); ExtraReminderScheduler.rebuild(context)
        val armed = context.getSharedPreferences("reminder-delivery", 0).getStringSet("armed", emptySet())!!
        for ((kind, shift) in listOf("event" to 0L, "travel" to 10L)) for (time in listOf(base, base.plusHours(1))) {
            val stamp = time.minusMinutes(shift).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli().toString().padStart(15, '0')
            assertTrue("$kind $time $armed", armed.any { it.startsWith("$stamp|$kind|$id|") })
        }
        db.exceptions().delete(id, first.toString())
    }
    @Test fun aWrongClockDoesNotSilenceTheRealReminder() = runBlocking {
        val now = Instant.now()
        fun key(id: Long, at: Instant) = "${at.toEpochMilli().toString().padStart(15, '0')}|task|$id|"
        val prefs = context.getSharedPreferences("reminder-delivery", 0); val early = key(1, now.plusSeconds(36_000)); val near = key(2, now.plusSeconds(300)); val past = key(3, now.minusSeconds(300))
        prefs.edit().putStringSet("delivered", setOf(early, near, past)).commit()
        ReminderLedger.forgetFuture(context, now)
        assertEquals(setOf(near, past), prefs.getStringSet("delivered", emptySet()))
    }
    @Test fun undoKeepsASnoozedEventReminder() = runBlocking {
        val start = Instant.now().plusSeconds(120).atZone(ZoneId.systemDefault()).toLocalDateTime().withNano(0)
        val id = db.events().insert(Event(title = "Arzt", start = start.toString(), end = start.plusHours(2).toString(), reminderMinutes = 15)); val event = db.events().find(id)!!
        val occurrence = EventEngine.occurrences(listOf(event), start.toLocalDate(), start.toLocalDate().plusDays(1)).single()
        ReminderScheduler.notify(context, id, occurrence.start.toInstant().toEpochMilli(), occurrence.key, 15)
        ReminderScheduler.snooze(context, Shadows.shadowOf(Shadows.shadowOf(context.getSystemService(NotificationManager::class.java)).getNotification(id.toString(), 1).actions.first().actionIntent).savedIntent)
        val alarms = Shadows.shadowOf(context.getSystemService(AlarmManager::class.java)); val planned = alarms.scheduledAlarms.single().triggerAtTime
        val trash = TrashRepository(db); trash.event(id); ReminderScheduler.cancel(context, event); ReminderScheduler.rebuild(context); assertTrue(alarms.scheduledAlarms.isEmpty())
        trash.undoAll(listOf(TrashKind.EVENT to id)); ReminderScheduler.rebuild(context); assertEquals(planned, alarms.scheduledAlarms.single().triggerAtTime)
    }
    @Test fun snoozeSurvivesRebuildAndEditedOrDeletedEventsCannotSendStaleNotifications() = runBlocking {
        val start = Instant.now().plusSeconds(120).atZone(ZoneId.systemDefault()).toLocalDateTime().withNano(0)
        val id = db.events().insert(Event(title = "Snooze", start = start.toString(), end = start.plusHours(1).toString(), reminderMinutes = 15))
        val event = db.events().find(id)!!
        val occurrence = EventEngine.occurrences(listOf(event), start.toLocalDate(), start.toLocalDate().plusDays(1)).single()
        ReminderScheduler.notify(context, id, occurrence.start.toInstant().toEpochMilli(), occurrence.key, 15)
        val notifications = Shadows.shadowOf(context.getSystemService(NotificationManager::class.java))
        val notification = notifications.getNotification(id.toString(), 1)
        assertNotNull(notification)
        val intent = Shadows.shadowOf(notification.actions.first().actionIntent).savedIntent
        assertEquals(ReminderScheduler.SNOOZE, intent.action)
        ReminderScheduler.snooze(context, intent)
        val alarms = Shadows.shadowOf(context.getSystemService(AlarmManager::class.java))
        assertEquals(1, alarms.scheduledAlarms.size)
        val delivery = Shadows.shadowOf(alarms.scheduledAlarms.single().operation).savedIntent
        val planned = delivery.getLongExtra("snoozedAt", -1)
        ReminderScheduler.rebuild(context)
        assertEquals(planned, alarms.scheduledAlarms.single().triggerAtTime)
        assertTrue(notifications.allNotifications.isEmpty())
        db.events().update(event.copy(start = start.plusHours(2).toString(), end = start.plusHours(3).toString()))
        ReminderScheduler.notify(context, id, occurrence.start.toInstant().toEpochMilli(), occurrence.key, 15, planned)
        assertTrue(notifications.allNotifications.isEmpty())
        db.events().delete(id); ReminderScheduler.rebuild(context)
        assertTrue(alarms.scheduledAlarms.isEmpty())
    }
}

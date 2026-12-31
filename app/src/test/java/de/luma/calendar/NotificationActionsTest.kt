package de.luma.calendar

import android.Manifest
import android.app.*
import android.content.Context
import android.content.Intent
import android.service.quicksettings.TileService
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29, 35], application = CalendarApplication::class)
class NotificationActionsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val db get() = CalendarDatabase.get(context)
    private val notifications get() = Shadows.shadowOf(context.getSystemService(NotificationManager::class.java))
    private val alarms get() = Shadows.shadowOf(context.getSystemService(AlarmManager::class.java))
    @Before fun clear() = runBlocking {
        (context.applicationContext as CalendarApplication).scope.cancel()
        (context.applicationContext as CalendarApplication).deviceConnections.close()
        db.events().all().forEach { db.events().delete(it.id) }; db.tasks().all().forEach { db.tasks().delete(it.id) }
        context.getSharedPreferences("task-snoozes", 0).edit().clear().commit()
        ReminderScheduler.rebuild(context); ExtraReminderScheduler.rebuild(context)
        Shadows.shadowOf(context.applicationContext as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    }
    @After fun finish() = runBlocking {
        db.events().all().forEach { db.events().delete(it.id) }; db.tasks().all().forEach { db.tasks().delete(it.id) }
        ReminderScheduler.rebuild(context); ExtraReminderScheduler.rebuild(context)
    }
    private fun immutable(intent: PendingIntent) = Shadows.shadowOf(intent).flags and PendingIntent.FLAG_IMMUTABLE != 0
    private suspend fun remindedTask(repeat: Repeat = Repeat.NONE): Pair<CalendarTask, Notification> {
        val now = LocalDateTime.now().withSecond(0).withNano(0)
        val id = db.tasks().insert(CalendarTask(title = "Müll", due = now.toLocalDate().toString(), reminderTime = "%02d:%02d".format(now.hour, now.minute), repeat = repeat))
        val task = db.tasks().find(id)!!
        ExtraReminderScheduler.notify(context, "task", id, ExtraReminderScheduler.taskTime(task)!!, null)
        return task to notifications.getNotification(ExtraReminderScheduler.identity("task", id), 1)!!
    }
    private fun action(notification: Notification, name: String) = notification.actions.single { Shadows.shadowOf(it.actionIntent).savedIntent.action == name }

    @Test fun doneCompletesTheTaskOnceEvenWhenTappedTwice() = runBlocking {
        val (task, notification) = remindedTask()
        assertEquals(2, notification.actions.size)
        assertTrue(notification.actions.all { immutable(it.actionIntent) })
        assertEquals(2, notification.actions.map { Shadows.shadowOf(it.actionIntent).savedIntent.data }.distinct().size)
        val done = Shadows.shadowOf(action(notification, TaskActions.DONE).actionIntent).savedIntent
        assertTrue(TaskActions.handle(context, done))
        assertFalse(TaskActions.handle(context, done))
        assertTrue(db.tasks().find(task.id)!!.completed)
        assertNull(notifications.getNotification(ExtraReminderScheduler.identity("task", task.id), 1))
    }

    @Test fun doneClosesTheReminderBeforeTheTaskMovesOn() = runBlocking {
        val (task, notification) = remindedTask(Repeat.DAILY); val tag = ExtraReminderScheduler.identity("task", task.id)
        val done = Shadows.shadowOf(action(notification, TaskActions.DONE).actionIntent).savedIntent
        val free = java.util.concurrent.CountDownLatch(1); val held = java.util.concurrent.CountDownLatch(1)
        val writer = launch(Dispatchers.IO) { db.runInTransaction { held.countDown(); free.await(20, java.util.concurrent.TimeUnit.SECONDS) } }
        try {
            withContext(Dispatchers.IO) { held.await() }
            val handled = async(Dispatchers.IO) { TaskActions.handle(context, done) }
            withTimeout(10_000) { while (notifications.getNotification(tag, 1) != null) delay(10) }
            assertEquals(task.due, db.tasks().find(task.id)!!.due); free.countDown(); assertTrue(handled.await())
        } finally { free.countDown(); writer.join() }
        assertNotEquals(task.due, db.tasks().find(task.id)!!.due)
    }

    @Test fun doneOnARepeatingTaskMovesExactlyOneStep() = runBlocking {
        val (task, notification) = remindedTask(Repeat.DAILY)
        val done = Shadows.shadowOf(action(notification, TaskActions.DONE).actionIntent).savedIntent
        TaskActions.handle(context, done); TaskActions.handle(context, done)
        val after = db.tasks().find(task.id)!!
        assertFalse(after.completed)
        assertEquals(LocalDate.parse(task.due).plusDays(1).toString(), after.due)
    }

    @Test fun laterSnoozesOneHourOnceAndRemindsAgainOnce() = runBlocking {
        val (task, notification) = remindedTask()
        val later = Shadows.shadowOf(action(notification, TaskActions.LATER).actionIntent).savedIntent
        val now = Instant.now()
        assertTrue(TaskActions.handle(context, later, now))
        assertTrue(TaskActions.handle(context, later, now))
        assertNull(notifications.getNotification(ExtraReminderScheduler.identity("task", task.id), 1))
        val planned = alarms.scheduledAlarms.filter { Shadows.shadowOf(it.operation).savedIntent.getStringExtra("key") == ExtraReminderScheduler.SNOOZED }
        assertEquals(1, planned.size)
        assertEquals(now.plusSeconds(3600).toEpochMilli(), planned.single().triggerAtTime)
        val start = Instant.ofEpochMilli(Shadows.shadowOf(planned.single().operation).savedIntent.getLongExtra("start", 0))
        ExtraReminderScheduler.notify(context, "task", task.id, start, ExtraReminderScheduler.SNOOZED)
        assertNull(notifications.getNotification(ExtraReminderScheduler.identity("task", task.id), 1))
        context.getSharedPreferences("task-snoozes", 0).edit().putString(task.id.toString(), "${task.due}|${start.toEpochMilli()}|${now.minusSeconds(5).toEpochMilli()}").commit()
        ExtraReminderScheduler.notify(context, "task", task.id, start, ExtraReminderScheduler.SNOOZED)
        assertNotNull(notifications.getNotification(ExtraReminderScheduler.identity("task", task.id), 1))
        context.getSystemService(NotificationManager::class.java).cancelAll()
        ExtraReminderScheduler.notify(context, "task", task.id, start, ExtraReminderScheduler.SNOOZED)
        assertNull(notifications.getNotification(ExtraReminderScheduler.identity("task", task.id), 1))
    }

    @Test fun laterIsIgnoredWhenTheTaskChangedMeanwhile() = runBlocking {
        val (task, notification) = remindedTask()
        val later = Shadows.shadowOf(action(notification, TaskActions.LATER).actionIntent).savedIntent
        db.tasks().update(task.copy(reminderTime = null))
        assertFalse(TaskActions.handle(context, later))
        assertTrue(context.getSharedPreferences("task-snoozes", 0).all.isEmpty())
    }

    @Test fun eventReminderOffersTenMinutesAndOneHourAndDoubleSnoozeCountsOnce() = runBlocking {
        val start = Instant.now().plusSeconds(120).atZone(ZoneId.systemDefault()).toLocalDateTime().withNano(0)
        val id = db.events().insert(Event(title = "Arzt", start = start.toString(), end = start.plusHours(2).toString(), reminderMinutes = 15))
        val occurrence = EventEngine.occurrences(listOf(db.events().find(id)!!), start.toLocalDate(), start.toLocalDate().plusDays(1)).single()
        ReminderScheduler.notify(context, id, occurrence.start.toInstant().toEpochMilli(), occurrence.key, 15)
        val notification = notifications.getNotification(id.toString(), 1)!!
        val intents = notification.actions.map { Shadows.shadowOf(it.actionIntent).savedIntent }
        assertEquals(listOf(10, 60), intents.map { it.getIntExtra("delay", -1) })
        assertTrue(notification.actions.all { immutable(it.actionIntent) })
        assertEquals(2, intents.map { it.data }.distinct().size)
        val before = Instant.now()
        ReminderScheduler.snooze(context, intents[1]); ReminderScheduler.snooze(context, intents[1])
        assertNull(notifications.getNotification(id.toString(), 1))
        val snoozed = alarms.scheduledAlarms.filter { Shadows.shadowOf(it.operation).savedIntent.getLongExtra("snoozedAt", -1) >= 0 }
        assertEquals(1, snoozed.size)
        assertTrue(snoozed.single().triggerAtTime - before.toEpochMilli() in 3_600_000L..3_610_000L)
        ReminderScheduler.rebuild(context)
        assertEquals(1, alarms.scheduledAlarms.count { Shadows.shadowOf(it.operation).savedIntent.getLongExtra("snoozedAt", -1) >= 0 })
    }

    @Test fun oneHourLaterNearTheEndRemindsBeforeTheEndInsteadOfDropping() = runBlocking {
        val start = Instant.now().plusSeconds(120).atZone(ZoneId.systemDefault()).toLocalDateTime().withNano(0)
        val id = db.events().insert(Event(title = "Arzt", start = start.toString(), end = start.plusHours(2).toString(), reminderMinutes = 15))
        val occurrence = EventEngine.occurrences(listOf(db.events().find(id)!!), start.toLocalDate(), start.toLocalDate().plusDays(1)).single()
        ReminderScheduler.notify(context, id, occurrence.start.toInstant().toEpochMilli(), occurrence.key, 15)
        val later = Shadows.shadowOf(notifications.getNotification(id.toString(), 1)!!.actions[1].actionIntent).savedIntent
        db.events().update(db.events().find(id)!!.copy(end = start.plusMinutes(30).toString()))
        ReminderScheduler.snooze(context, later)
        val snoozed = alarms.scheduledAlarms.filter { Shadows.shadowOf(it.operation).savedIntent.getLongExtra("snoozedAt", -1) >= 0 }
        assertEquals(1, snoozed.size)
        assertEquals(start.plusMinutes(29).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), snoozed.single().triggerAtTime)
    }

    @Test fun shortEventOnlyOffersTenMinutes() = runBlocking {
        val start = Instant.now().plusSeconds(60).atZone(ZoneId.systemDefault()).toLocalDateTime().withNano(0)
        val id = db.events().insert(Event(title = "Kurz", start = start.toString(), end = start.plusMinutes(30).toString(), reminderMinutes = 5))
        val occurrence = EventEngine.occurrences(listOf(db.events().find(id)!!), start.toLocalDate(), start.toLocalDate().plusDays(1)).single()
        ReminderScheduler.notify(context, id, occurrence.start.toInstant().toEpochMilli(), occurrence.key, 5)
        assertEquals(listOf(10), notifications.getNotification(id.toString(), 1)!!.actions.map { Shadows.shadowOf(it.actionIntent).savedIntent.getIntExtra("delay", -1) })
    }

    @Config(sdk = [29]) @Test fun quickSettingsTileOpensTheEventEditor() {
        val resolved = context.packageManager.queryIntentServices(Intent(TileService.ACTION_QS_TILE).setPackage(context.packageName), 0)
        assertEquals(NewEventTileService::class.java.name, resolved.single().serviceInfo.name)
        assertEquals(Manifest.permission.BIND_QUICK_SETTINGS_TILE, resolved.single().serviceInfo.permission)
        val service = Robolectric.buildService(NewEventTileService::class.java).create().get()
        service.onStartListening()
        assertEquals(de.luma.calendar.i18n.AppLocale.wrap(context).text("Neuer Termin"), service.qsTile.label)
        service.onClick()
        val started = Shadows.shadowOf(context.applicationContext as Application).nextStartedActivity
        assertEquals(MainActivity::class.java.name, started.component?.className)
        assertTrue(started.getBooleanExtra("add", false))
    }
}

package de.luma.calendar

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import de.luma.calendar.data.CalendarDatabase
import de.luma.calendar.model.CalendarSubscription
import de.luma.calendar.model.CalendarTask
import de.luma.calendar.reminders.ExtraReminderScheduler
import de.luma.calendar.reminders.Notices
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager
import java.time.LocalDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = CalendarApplication::class)
class NoticesTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val db get() = CalendarDatabase.get(context)
    private val manager get() = context.getSystemService(NotificationManager::class.java)
    private val notifications get() = Shadows.shadowOf(manager)
    private fun notice(kind: Notices.Kind): Notification? = notifications.getNotification("luma://notice/${kind.key}", 1)

    @Before fun setUp() = runBlocking {
        (context.applicationContext as CalendarApplication).scope.cancel()
        (context.applicationContext as CalendarApplication).deviceConnections.close()
        Shadows.shadowOf(context.applicationContext as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        listOf("notices", "auto-backup").forEach { context.getSharedPreferences(it, 0).edit().clear().commit() }
        db.tasks().all().forEach { db.tasks().delete(it.id) }
        manager.cancelAll()
    }
    @After fun tearDown() = runBlocking {
        db.tasks().all().forEach { db.tasks().delete(it.id) }
        listOf("notices", "auto-backup").forEach { context.getSharedPreferences(it, 0).edit().clear().commit() }
        Notices.refresh(context); Unit
    }

    @Test fun allChannelsExistFromTheStartAndNoticesStayQuiet() {
        Notices.channels(context)
        val ids = manager.notificationChannels.map { it.id }.toSet()
        assertTrue(ids.containsAll(setOf("calendar-reminders", "calendar-tasks", "calendar-departures", "shift-reminders", Notices.CHANNEL)))
        assertEquals(NotificationManager.IMPORTANCE_LOW, manager.getNotificationChannel(Notices.CHANNEL).importance)
    }

    @Test fun remindersUseTheAccentColourACategoryAndShowTheNotes() = runBlocking {
        val now = LocalDateTime.now().withSecond(0).withNano(0)
        val id = db.tasks().insert(CalendarTask(title = "Müll", due = now.toLocalDate().toString(), reminderTime = "%02d:%02d".format(now.hour, now.minute), notes = "Gelbe Tonne an die Straße"))
        ExtraReminderScheduler.notify(context, "task", id, ExtraReminderScheduler.taskTime(db.tasks().find(id)!!)!!, null)
        val shown = notifications.getNotification(ExtraReminderScheduler.identity("task", id), 1)!!
        assertEquals(Notices.accent(context), shown.color)
        assertEquals(NotificationCompat.CATEGORY_REMINDER, shown.category)
        assertTrue(shown.extras.getCharSequence(NotificationCompat.EXTRA_BIG_TEXT).toString().contains("Gelbe Tonne"))
    }

    @Test fun aNoticeComesOncePerVersionFollowsItsSwitchAndOpensItsSection() {
        Notices.post(context, Notices.Kind.UPDATE, "9.9.9", "Gimbo Kalender 9.9.9", "Neu")
        val first = notice(Notices.Kind.UPDATE)!!
        assertEquals(Notices.CHANNEL, first.channelId)
        val open = Shadows.shadowOf(first.contentIntent).savedIntent
        assertEquals("settings", open.getStringExtra("page"))
        assertEquals("about", open.getStringExtra("section"))
        manager.cancelAll()
        Notices.post(context, Notices.Kind.UPDATE, "9.9.9", "Gimbo Kalender 9.9.9", "Neu")
        assertNull(notice(Notices.Kind.UPDATE))
        Notices.post(context, Notices.Kind.UPDATE, "9.9.10", "Gimbo Kalender 9.9.10", "Neu")
        assertNotNull(notice(Notices.Kind.UPDATE))
        Notices.enabled(context, Notices.Kind.UPDATE, false)
        assertNull(notice(Notices.Kind.UPDATE))
        Notices.post(context, Notices.Kind.UPDATE, "9.9.11", "Gimbo Kalender 9.9.11", "Neu")
        assertNull(notice(Notices.Kind.UPDATE))
    }

    @Test fun noNoticeIsMarkedAsSentWhileNotificationsAreBlocked() {
        Shadows.shadowOf(context.applicationContext as Application).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        Notices.backup(context, true)
        assertNull(notice(Notices.Kind.BACKUP))
        Shadows.shadowOf(context.applicationContext as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        Notices.backup(context, true)
        assertNotNull(notice(Notices.Kind.BACKUP))
    }

    @Test fun aMissingBackupKeyAsksForTheBackupPasswordInsteadOfTheFolder() {
        de.luma.calendar.data.AutoBackup.markFailed(context, keyMissing = true)
        Notices.backup(context, true)
        val key = notice(Notices.Kind.BACKUP)!!.extras.getCharSequence(NotificationCompat.EXTRA_TEXT).toString()
        Notices.backup(context, false)
        de.luma.calendar.data.AutoBackup.markFailed(context)
        Notices.backup(context, true)
        val folder = notice(Notices.Kind.BACKUP)!!.extras.getCharSequence(NotificationCompat.EXTRA_TEXT).toString()
        assertTrue(key, key.contains("password", true) || key.contains("Passwort"))
        assertTrue(folder, !folder.contains("password", true) && !folder.contains("Passwort"))
    }

    @Test fun aFailedBackupMarksItsGroupAndASuccessfulOneClearsIt() {
        context.getSharedPreferences("auto-backup", 0).edit().putString("folder", "content://com.android.externalstorage.documents/tree/primary%3ABackup").putBoolean("failed", true).commit()
        Notices.backup(context, true)
        assertTrue("backup" in Notices.problems)
        assertNotNull(notice(Notices.Kind.BACKUP))
        context.getSharedPreferences("auto-backup", 0).edit().putBoolean("failed", false).commit()
        Notices.backup(context, false)
        assertFalse("backup" in Notices.problems)
        assertNull(notice(Notices.Kind.BACKUP))
    }

    @Test fun aSubscriptionWarnsOnlyAfterADayWithoutUpdates() = runBlocking {
        val now = System.currentTimeMillis()
        val failing = CalendarSubscription(calendarId = 999, url = "https://example.org/feed.ics", updatedAt = now - 2 * 3_600_000L, error = "HTTP 500")
        Notices.subscriptions(context, listOf(failing), now)
        assertFalse("connect" in Notices.problems)
        Notices.subscriptions(context, listOf(failing.copy(updatedAt = now - Notices.BADGE_MILLIS - 60_000)), now)
        assertTrue("connect" in Notices.problems)
        assertNull(notice(Notices.Kind.SUBSCRIPTION))
        Notices.subscriptions(context, listOf(failing.copy(updatedAt = now - Notices.STALE_MILLIS - 60_000)), now)
        assertTrue(notice(Notices.Kind.SUBSCRIPTION)!!.extras.getCharSequence(NotificationCompat.EXTRA_TEXT).toString().contains("example.org"))
        manager.cancelAll()
        val second = failing.copy(calendarId = 1000, url = "https://example.net/feed.ics", updatedAt = now - Notices.STALE_MILLIS - 60_000)
        Notices.subscriptions(context, listOf(failing.copy(updatedAt = now - Notices.STALE_MILLIS - 60_000), second), now)
        assertNotNull(notice(Notices.Kind.SUBSCRIPTION))
        manager.cancelAll()
        Notices.subscriptions(context, listOf(second), now)
        assertNull(notice(Notices.Kind.SUBSCRIPTION))
        Notices.subscriptions(context, listOf(failing.copy(error = null, updatedAt = now)), now)
        assertFalse("connect" in Notices.problems)
        assertNull(notice(Notices.Kind.SUBSCRIPTION))
    }

    @Test fun aSwitchedOffNoticeAlsoHidesItsBadge() {
        context.getSharedPreferences("auto-backup", 0).edit().putString("folder", "content://com.android.externalstorage.documents/tree/primary%3ABackup").putBoolean("failed", true).commit()
        assertTrue("backup" in Notices.refresh(context))
        Notices.enabled(context, Notices.Kind.BACKUP, false)
        assertFalse("backup" in Notices.problems)
    }

    @Test fun anInstalledUpdateRemovesItsNotice() {
        Notices.post(context, Notices.Kind.UPDATE, BuildConfig.VERSION_NAME, "Gimbo Kalender", "Neu")
        assertNotNull(notice(Notices.Kind.UPDATE))
        Notices.settle(context)
        assertNull(notice(Notices.Kind.UPDATE))
    }

    @Test fun blockedExactAlarmsWarnOnlyWhenSomethingIsPlanned() {
        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        Notices.reminders(context, false)
        assertFalse("reminders" in Notices.problems)
        assertNull(notice(Notices.Kind.REMINDERS))
        Notices.reminders(context, true)
        assertTrue("reminders" in Notices.problems)
        assertEquals("reminders", Shadows.shadowOf(notice(Notices.Kind.REMINDERS)!!.contentIntent).savedIntent.getStringExtra("section"))
        Notices.reminders(context, false)
        assertNull(notice(Notices.Kind.REMINDERS))
        Notices.reminders(context, true)
        assertNull(notice(Notices.Kind.REMINDERS))
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        Notices.reminders(context, true)
        assertFalse("reminders" in Notices.problems)
        assertNull(notice(Notices.Kind.REMINDERS))
    }
}

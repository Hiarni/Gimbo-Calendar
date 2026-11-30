package de.luma.calendar

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import android.content.*
import android.content.pm.ActivityInfo
import androidx.test.core.app.ApplicationProvider
import de.luma.calendar.data.*
import de.luma.calendar.integrations.*
import de.luma.calendar.model.*
import de.luma.calendar.reminders.*
import de.luma.calendar.widget.WidgetConfigurationActivity
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.json.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.*
import java.security.MessageDigest
import java.time.*
import java.time.temporal.ChronoUnit
import java.util.UUID
import java.util.zip.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = CalendarApplication::class, qualifiers = "de-rDE")
class Round2RemindersTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val alarms get() = Shadows.shadowOf(context.getSystemService(AlarmManager::class.java))
    @Suppress("DEPRECATION") private fun host(alarm: org.robolectric.shadows.ShadowAlarmManager.ScheduledAlarm) = Shadows.shadowOf(alarm.operation).savedIntent.data?.host

    @Before fun prepare() {
        (context.applicationContext as CalendarApplication).scope.cancel(); (context.applicationContext as CalendarApplication).deviceConnections.close()
        context.getSharedPreferences("reminder-delivery", 0).edit().clear().putBoolean("ready-events", true).putBoolean("ready-extras", true).commit()
    }
    private suspend fun clear() {
        val db = CalendarDatabase.get(context)
        db.events().all().forEach { db.events().delete(it.id) }; db.tasks().all().forEach { db.tasks().delete(it.id) }
        ReminderScheduler.rebuild(context); ExtraReminderScheduler.rebuild(context)
    }

    @Test fun armedKeysKeepTheNearestTriggersAndOnlyChangedSetsAreWritten() {
        val now = Instant.now()
        val keys = (1..2500).map { ReminderLedger.key("event", it.toLong(), now.plusSeconds(it * 60L)) }
        ReminderLedger.arm(context, keys, now)
        val armed = ReminderLedger.armed(context)
        assertEquals(2000, armed.size); assertTrue(keys.first() in armed); assertFalse(keys.last() in armed)
        val old = ReminderLedger.key("task", 1, now.minusMillis(3 * ReminderLedger.GRACE_MILLIS))
        ReminderLedger.arm(context, listOf(old), now); assertFalse(old in ReminderLedger.armed(context))
    }

    @Test fun eventsLeaveAFloorForTaskAndTravelAlarms() {
        val events = (1L..600L).toList()
        val own = AlarmBudget.quota(events, emptyList(), 0, reserve = AlarmBudget.EXTRAS_FLOOR)
        assertEquals(AlarmBudget.LIMIT - AlarmBudget.EXTRAS_FLOOR, own)
        assertEquals(3, AlarmBudget.quota(listOf(0L, 1L, 2L), events, own))
        assertEquals(AlarmBudget.LIMIT, AlarmBudget.quota(events, emptyList(), 0))
    }

    @Test fun neverArmedPastRemindersAreNotCaughtUpButArmedOnesAreOnce() = runBlocking {
        clear()
        Shadows.shadowOf(context.applicationContext as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val db = CalendarDatabase.get(context)
        val start = LocalDateTime.now().truncatedTo(ChronoUnit.MINUTES).plusMinutes(30)
        val id = db.events().insert(Event(title = "Importiert", start = start.toString(), end = start.plusHours(1).toString(), reminderMinutes = 60))
        ReminderScheduler.rebuild(context)
        assertTrue(alarms.scheduledAlarms.none { host(it) == "reminder" })
        val reminder = EventEngine.nextReminders(db.events().find(id)!!, Instant.now().minusSeconds(7200)).single { it.minutes == 60 }
        ReminderLedger.arm(context, listOf(ReminderLedger.key("event", id, reminder.trigger, "60|${reminder.occurrence.key}")))
        ReminderScheduler.rebuild(context)
        assertEquals(1, alarms.scheduledAlarms.count { host(it) == "reminder" })
        val startMillis = reminder.occurrence.start.toInstant().toEpochMilli()
        ReminderScheduler.notify(context, id, startMillis, reminder.occurrence.key, 60)
        val notifications = Shadows.shadowOf(context.getSystemService(NotificationManager::class.java))
        assertNotNull(notifications.getNotification(id.toString(), 1))
        context.getSystemService(NotificationManager::class.java).cancelAll()
        ReminderScheduler.notify(context, id, startMillis, reminder.occurrence.key, 60)
        assertTrue(notifications.allNotifications.isEmpty())
        val time = ZonedDateTime.now().truncatedTo(ChronoUnit.MINUTES).minusMinutes(1)
        if (time.toLocalDate() == LocalDate.now()) {
            db.tasks().insert(CalendarTask(title = "Neu", due = time.toLocalDate().toString(), reminderTime = time.toLocalTime().toString()))
            ExtraReminderScheduler.rebuild(context)
            assertTrue(alarms.scheduledAlarms.none { host(it) == "extras" })
        }
        clear()
    }

    @Test fun departureIsNotCaughtUpOrShownAfterTheEventStarted() = runBlocking {
        clear()
        Shadows.shadowOf(context.applicationContext as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val db = CalendarDatabase.get(context)
        val start = ZonedDateTime.now().truncatedTo(ChronoUnit.MINUTES).minusMinutes(5)
        val id = db.events().insert(Event(title = "Läuft", start = start.toLocalDateTime().toString(), end = start.plusHours(2).toLocalDateTime().toString(), zone = start.zone.id))
        db.integrations().travel(TravelPlan(id, 30, 0))
        val departure = start.minusMinutes(30).toInstant()
        val occurrence = EventEngine.occurrences(listOf(db.events().find(id)!!), start.toLocalDate().minusDays(1), start.toLocalDate().plusDays(1)).single()
        ReminderLedger.arm(context, listOf(ReminderLedger.key("travel", id, departure, occurrence.key)))
        ExtraReminderScheduler.rebuild(context)
        assertTrue(alarms.scheduledAlarms.none { host(it) == "extras" })
        ExtraReminderScheduler.notify(context, "travel", id, start.toInstant(), null)
        assertTrue(Shadows.shadowOf(context.getSystemService(NotificationManager::class.java)).allNotifications.isEmpty())
        clear()
    }

    @Test fun sharedAttachmentNamesAreSafeAndCarryTheirExtension() {
        assertEquals("Rechnung.pdf", AttachmentProvider.displayName("Rechnung", "application/pdf"))
        assertEquals("Foto.JPEG", AttachmentProvider.displayName("Foto.JPEG", "image/jpeg"))
        assertEquals("etcpasswd.txt", AttachmentProvider.displayName("../etc/passwd", "text/plain"))
        assertEquals("Attachment.png", AttachmentProvider.displayName("\u0000..", "image/png"))
        assertTrue(AttachmentProvider.displayName("x".repeat(300), "image/gif").length <= 124)
    }

    @Test fun manifestUsesTheNamingProviderAndAStandaloneWidgetConfigurationTask() {
        @Suppress("DEPRECATION") val provider = context.packageManager.resolveContentProvider("${context.packageName}.attachments", 0)
        assertEquals(AttachmentProvider::class.java.name, provider?.name)
        @Suppress("DEPRECATION") val activity = context.packageManager.getActivityInfo(ComponentName(context, WidgetConfigurationActivity::class.java), 0)
        assertTrue(activity.flags and ActivityInfo.FLAG_EXCLUDE_FROM_RECENTS != 0)
        assertTrue(activity.taskAffinity.isNullOrEmpty())
    }

    private fun archive(content: ByteArray, sha: String): ByteArray {
        val id = UUID.randomUUID().toString()
        val json = CalendarFiles.backup(listOf(Event(id = 1, title = "Mit Anhang", start = "2030-01-01T10:00", end = "2030-01-01T11:00")))
        val manifest = JSONObject().put("format", "luma-calendar-archive").put("version", 1).put("attachments", JSONArray().put(JSONObject().put("id", id).put("eventId", 1).put("name", "a.txt").put("mime", "text/plain").put("bytes", content.size).put("sha256", sha)))
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip -> listOf("calendar.json" to json.toByteArray(), "attachments/$id" to content, "manifest.json" to manifest.toString().toByteArray()).forEach { (name, bytes) -> zip.putNextEntry(ZipEntry(name)); zip.write(bytes); zip.closeEntry() } }
        return out.toByteArray()
    }

    @Test fun zipRestoreStreamsAttachmentsToATemporaryFolderAndCleansUp() {
        val content = "Anhang äöü".toByteArray()
        val sha = MessageDigest.getInstance("SHA-256").digest(content).joinToString("") { "%02x".format(it.toInt() and 255) }
        val directory = File(context.cacheDir, "restore-${UUID.randomUUID()}")
        val read = AttachmentArchive.read(ByteArrayInputStream(archive(content, sha)), directory)
        val (attachment, file) = read.attachments.single()
        assertEquals(directory, file.parentFile); assertEquals(attachment.fileId, file.name); assertArrayEquals(content, file.readBytes())
        assertTrue(AttachmentArchive.isOpen(directory))
        read.discard()
        assertFalse(directory.exists()); assertFalse(AttachmentArchive.isOpen(directory))
        val broken = File(context.cacheDir, "restore-${UUID.randomUUID()}")
        assertThrows(IllegalArgumentException::class.java) { AttachmentArchive.read(ByteArrayInputStream(archive(content, "0".repeat(64))), broken) }
        assertFalse(broken.exists()); assertFalse(AttachmentArchive.isOpen(broken))
    }
}

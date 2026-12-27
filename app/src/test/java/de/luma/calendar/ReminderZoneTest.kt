package de.luma.calendar

import android.app.*
import android.content.*
import androidx.compose.material3.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.test.core.app.ApplicationProvider
import de.luma.calendar.data.*
import de.luma.calendar.integrations.*
import de.luma.calendar.model.*
import de.luma.calendar.reminders.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.Config
import java.time.*
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "de-rDE")
class ReminderZoneTest {
    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    private val before = TimeZone.getDefault()
    private val db get() = CalendarDatabase.get(context)
    private val alarms get() = Shadows.shadowOf(context.getSystemService(AlarmManager::class.java)).scheduledAlarms
    private fun zone(id: String) = TimeZone.setDefault(TimeZone.getTimeZone(id))
    private fun notes() = alarms.filter { Shadows.shadowOf(it.operation).savedIntent.getStringExtra("kind") == "note" }
    private fun shown(kind: String, id: Long) = Shadows.shadowOf(context.getSystemService(NotificationManager::class.java)).getNotification(ExtraReminderScheduler.identity(kind, id), 1)
    @Before fun prepare() { Shadows.shadowOf(context).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS) }
    @After fun reset() { TimeZone.setDefault(before) }

    @Test fun aNoteSkippedByTravellingEastIsCaughtUp(): Unit = runBlocking {
        zone("Europe/London")
        db.notes().insert(CalendarNote(title = "Anrufen", reminder = LocalDateTime.now().plusMinutes(30).withSecond(0).withNano(0).toString()))
        ExtraReminderScheduler.rebuild(context); assertEquals(1, notes().size)
        zone("Europe/Berlin"); ExtraReminderScheduler.rebuild(context)
        assertTrue(notes().single().triggerAtTime - System.currentTimeMillis() in 0..90_000)
    }

    @Test fun aDeliveredNoteStaysAndDoesNotRingAgainAfterTravellingWest(): Unit = runBlocking {
        zone("Europe/Berlin"); ExtraReminderScheduler.rebuild(context)
        val time = LocalDateTime.now().minusMinutes(1).withSecond(0).withNano(0)
        val id = db.notes().insert(CalendarNote(title = "Anrufen", reminder = time.toString()))
        ExtraReminderScheduler.notify(context, "note", id, time.atZone(ZoneId.systemDefault()).toInstant(), null); assertNotNull(shown("note", id))
        zone("America/New_York"); ExtraReminderScheduler.rebuild(context)
        assertNotNull(shown("note", id))
        context.getSystemService(NotificationManager::class.java).cancel(ExtraReminderScheduler.identity("note", id), 1)
        zone("Asia/Tokyo")
        ExtraReminderScheduler.notify(context, "note", id, time.atZone(ZoneId.systemDefault()).toInstant(), null)
        assertNull(shown("note", id))
    }

    @Test fun laterStillWorksAfterTravelling(): Unit = runBlocking {
        zone("Europe/Berlin")
        val time = LocalDateTime.now().withSecond(0).withNano(0)
        val task = CalendarTask(title = "Müll", due = time.toLocalDate().toString(), reminderTime = time.toLocalTime().toString()).checked().let { it.copy(id = db.tasks().insert(it)) }
        val intent = Shadows.shadowOf(TaskActions.intent(context, TaskActions.LATER, task, time.atZone(ZoneId.systemDefault()).toInstant())).savedIntent
        zone("Europe/London")
        assertTrue(TaskActions.handle(context, intent)); assertNotNull(TaskSnoozes.get(context, task.id))
        db.tasks().update(task.copy(reminderTime = time.toLocalTime().plusHours(1).toString()))
        assertFalse(TaskActions.handle(context, intent))
    }

    @Test fun grantingExactAlarmsAgainSetsEveryEventAlarm(): Unit = runBlocking {
        val start = LocalDateTime.now().plusDays(1).withSecond(0).withNano(0)
        db.events().insert(Event(title = "Arzt", start = start.toString(), end = start.plusHours(1).toString(), reminderMinutes = 10).checked())
        ReminderScheduler.rebuild(context)
        val manager = context.getSystemService(AlarmManager::class.java); val count = alarms.size
        assertTrue(count > 0)
        alarms.toList().forEach { alarm -> manager.cancel(alarm.operation!!) }; assertEquals(0, alarms.size)
        ReminderScheduler.forgetArmed(context); ReminderScheduler.rebuild(context)
        assertEquals(count, alarms.size)
    }
}

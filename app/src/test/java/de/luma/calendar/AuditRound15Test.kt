package de.luma.calendar

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import de.luma.calendar.data.CalendarDatabase
import de.luma.calendar.model.Event
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = CalendarApplication::class)
class AuditRound15Test {
    private val context get() = ApplicationProvider.getApplicationContext<Application>()

    @Test fun savingAnEventQueuesARebuildThatSurvivesTheProcess(): Unit = runBlocking {
        listOf("sDelegatedInstance", "sDefaultInstance").forEach { name -> androidx.work.impl.WorkManagerImpl::class.java.getDeclaredField(name).apply { isAccessible = true }.set(null, null) }
        androidx.work.WorkManager.initialize(context, androidx.work.Configuration.Builder().build())
        val work = androidx.work.WorkManager.getInstance(context)
        fun queued() = work.getWorkInfosForUniqueWork(de.luma.calendar.reminders.ReminderRepair.SOON).get().any { !it.state.isFinished }
        assertFalse(queued())
        val day = LocalDate.now().plusDays(1)
        kotlinx.coroutines.withTimeout(15000) {
            var round = 0
            while (!queued()) {
                if (round++ % 50 == 0) CalendarDatabase.get(context).events().insert(Event(title = "Zahnarzt", start = day.atTime(10, 0).toString(), end = day.atTime(11, 0).toString(), reminderMinutes = 30))
                Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); kotlinx.coroutines.delay(20)
            }
        }
        kotlinx.coroutines.withTimeout(15000) { while (queued()) { Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); kotlinx.coroutines.delay(20) } }
        (context as CalendarApplication).scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
    }

    @Test fun aLargerSystemFontRedrawsTheWidgets(): Unit = runBlocking {
        val app = context as CalendarApplication
        val widgets = Shadows.shadowOf(android.appwidget.AppWidgetManager.getInstance(context))
        val id = widgets.createWidget(de.luma.calendar.widget.AgendaWidget::class.java, R.layout.calendar_widget)
        fun sizes(view: android.view.View): List<Float> = when (view) {
            is android.widget.TextView -> listOf(view.textSize)
            is android.view.ViewGroup -> (0 until view.childCount).flatMap { sizes(view.getChildAt(it)) }
            else -> emptyList()
        }
        app.onConfigurationChanged(context.resources.configuration)
        de.luma.calendar.widget.CalendarWidgets.update(context)
        val before = sizes(widgets.getViewFor(id))
        org.robolectric.RuntimeEnvironment.setFontScale(1.3f)
        app.onConfigurationChanged(context.resources.configuration)
        kotlinx.coroutines.withTimeout(10000) { while (sizes(widgets.getViewFor(id)) == before) { Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); kotlinx.coroutines.delay(20) } }
        app.scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
    }

    @Test fun theWidgetDayChangeIsExactWhenExactAlarmsAreAllowed(): Unit = runBlocking {
        org.robolectric.shadows.ShadowAlarmManager.setCanScheduleExactAlarms(true)
        val widgets = Shadows.shadowOf(android.appwidget.AppWidgetManager.getInstance(context))
        widgets.createWidget(de.luma.calendar.widget.AgendaWidget::class.java, R.layout.calendar_widget)
        de.luma.calendar.widget.CalendarWidgets.update(context)
        val midnight = LocalDate.now().plusDays(1).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        val alarm = Shadows.shadowOf(context.getSystemService(android.app.AlarmManager::class.java)).scheduledAlarms.single { it.type == android.app.AlarmManager.RTC }
        assertTrue(alarm.triggerAtMs <= midnight)
        assertEquals(0L, alarm.windowLengthMs)
        (context as CalendarApplication).scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
    }

    @Test fun changingTheClockForgetsRemindersThatAreStillToCome(): Unit = runBlocking {
        val prefs = context.getSharedPreferences("reminder-delivery", 0); val key = "${(System.currentTimeMillis() + 36_000_000).toString().padStart(15, '0')}|task|1|"
        prefs.edit().putStringSet("delivered", setOf(key)).commit()
        kotlinx.coroutines.withTimeout(10000) { while (!context.getSharedPreferences("maintenance", 0).contains("attachments-cleaned")) { Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); kotlinx.coroutines.delay(20) } }
        val db = de.luma.calendar.data.CalendarDatabase.get(context); val now = System.currentTimeMillis(); val month = 30 * 86_400_000L
        val id = db.trash().insert(de.luma.calendar.model.TrashItem(kind = de.luma.calendar.model.TrashKind.NOTE, itemId = 1, title = "Alt", payload = ByteArray(1), files = "", bytes = 0, deletedAt = now - month - 5_000))
        de.luma.calendar.data.TrashClock(context).remember(now - month)
        de.luma.calendar.reminders.RescheduleReceiver().onReceive(context, android.content.Intent(android.content.Intent.ACTION_TIME_CHANGED))
        kotlinx.coroutines.withTimeout(10000) { while (db.trash().find(id)!!.deletedAt < now - 3_600_000) { Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); kotlinx.coroutines.delay(20) } }
        db.trash().delete(id)
        kotlinx.coroutines.withTimeout(10000) { while (key in prefs.getStringSet("delivered", emptySet())!!) { Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); kotlinx.coroutines.delay(20) } }
        (context as CalendarApplication).scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
    }
    @Test fun theSelfUpdateBroadcastRemovesTheUpdateNotice(): Unit = runBlocking {
        Shadows.shadowOf(context).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val manager = Shadows.shadowOf(context.getSystemService(android.app.NotificationManager::class.java))
        fun shown() = manager.getNotification("luma://notice/update", 1) != null
        de.luma.calendar.reminders.Notices.post(context, de.luma.calendar.reminders.Notices.Kind.UPDATE, BuildConfig.VERSION_NAME, "Gimbo Kalender", "Neu")
        assertTrue(shown())
        de.luma.calendar.reminders.RescheduleReceiver().onReceive(context, android.content.Intent(android.content.Intent.ACTION_MY_PACKAGE_REPLACED))
        kotlinx.coroutines.withTimeout(10000) { while (shown()) { Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); kotlinx.coroutines.delay(20) } }
        (context as CalendarApplication).scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
    }
}

class BirthdayAgeHintTest {
    @Test fun importedBirthdaysShowTheAgeAtTheNextBirthday() {
        val today = LocalDate.parse("2026-12-22")
        assertEquals(37, de.luma.calendar.ui.nextAge(LocalDate.parse("1990-05-12"), 1990, today))
        assertEquals(36, de.luma.calendar.ui.nextAge(LocalDate.parse("1990-12-30"), 1990, today))
        assertEquals(31, de.luma.calendar.ui.nextAge(LocalDate.parse("2030-03-01"), 1999, today))
        assertNull(de.luma.calendar.ui.nextAge(LocalDate.parse("2026-12-30"), 2027, today))
        assertNull(de.luma.calendar.ui.nextAge(LocalDate.parse("2026-12-30"), 1800, today))
    }
}

class ShiftTargetHoursTest {
    @Test fun targetHoursAcceptOneSeparatorAndAtMostTwoDecimals() {
        assertEquals(0, de.luma.calendar.ui.targetMinutes(""))
        assertEquals(2310, de.luma.calendar.ui.targetMinutes("38,5"))
        assertEquals(2310, de.luma.calendar.ui.targetMinutes("38.50"))
        assertEquals(2400, de.luma.calendar.ui.targetMinutes("40,"))
        assertEquals(0, de.luma.calendar.ui.targetMinutes(","))
        assertNull(de.luma.calendar.ui.targetMinutes("1.234,5"))
        assertNull(de.luma.calendar.ui.targetMinutes("1.600"))
        assertNull(de.luma.calendar.ui.targetMinutes("1600"))
        assertNull(de.luma.calendar.ui.targetMinutes("4a"))
    }
}

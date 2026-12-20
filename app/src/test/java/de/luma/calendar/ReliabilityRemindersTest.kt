package de.luma.calendar

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import android.appwidget.AppWidgetManager
import android.content.*
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.test.core.app.ApplicationProvider
import de.luma.calendar.data.CalendarDatabase
import de.luma.calendar.model.*
import de.luma.calendar.reminders.*
import de.luma.calendar.widget.*
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.xmlpull.v1.XmlPullParser
import java.time.*
import java.time.temporal.ChronoUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = CalendarApplication::class, qualifiers = "de-rDE")
class ReliabilityRemindersTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val alarms get() = Shadows.shadowOf(context.getSystemService(AlarmManager::class.java))
    @Suppress("DEPRECATION") private fun host(alarm: org.robolectric.shadows.ShadowAlarmManager.ScheduledAlarm) = Shadows.shadowOf(alarm.operation).savedIntent.data?.host

    @Before fun prepare() { (context.applicationContext as CalendarApplication).scope.cancel(); (context.applicationContext as CalendarApplication).deviceConnections.close() }
    private suspend fun clear() {
        val db = CalendarDatabase.get(context)
        db.events().all().forEach { db.events().delete(it.id) }; db.tasks().all().forEach { db.tasks().delete(it.id) }
        ReminderScheduler.rebuild(context); ExtraReminderScheduler.rebuild(context)
    }

    @Test fun missedReminderInsideGraceWindowIsDueNowOnlyUntilDeliveredOrEnded() {
        val now = Instant.parse("2026-11-30T12:00:00Z")
        val end = now.plusSeconds(3600)
        assertEquals(now.plusSeconds(60), ReminderLedger.due(now.plusSeconds(60), end, now, false))
        assertEquals(now.plusSeconds(60), ReminderLedger.due(now.plusSeconds(60), end, now, true))
        assertEquals(now.plusSeconds(ReminderLedger.CATCH_UP_SECONDS), ReminderLedger.due(now.minusSeconds(1800), end, now, false))
        assertNull(ReminderLedger.due(now.minusSeconds(1800), end, now, true))
        assertNull(ReminderLedger.due(now.minusSeconds(1800), now, now, false))
        assertNull(ReminderLedger.due(now.minusMillis(ReminderLedger.GRACE_MILLIS), end, now, false))
        assertEquals(now.plusSeconds(ReminderLedger.CATCH_UP_SECONDS), ReminderLedger.due(now.minusMillis(ReminderLedger.GRACE_MILLIS - 1000), end, now, false))
    }

    @Test fun deliveredKeysAreOrderedByTriggerAndPrunedAfterTwiceTheGraceWindow() {
        val now = Instant.parse("2026-11-30T12:00:00Z")
        val recent = ReminderLedger.key("event", 7, now.minusSeconds(60), "15|7/2026-11-30T12:00")
        val old = ReminderLedger.key("event", 7, now.minusMillis(3 * ReminderLedger.GRACE_MILLIS), "15|7/2026-11-29T12:00")
        assertNotEquals(recent, ReminderLedger.key("event", 7, now.minusSeconds(60), "30|7/2026-11-30T12:00"))
        assertNotEquals(ReminderLedger.key("task", 7, now), ReminderLedger.key("travel", 7, now))
        assertEquals(setOf(recent), ReminderLedger.prune(listOf(recent, old, "garbage"), now))
        val many = (1..2500).map { ReminderLedger.key("task", it.toLong(), now.minusSeconds(it.toLong())) }
        val kept = ReminderLedger.prune(many, now)
        assertEquals(2000, kept.size)
        assertTrue(many.first() in kept); assertFalse(many.last() in kept)
    }

    @Test fun sharedAlarmBudgetPrefersNearestAlarmsAndNeverExceedsTheLimit() {
        assertEquals(3, AlarmBudget.quota(listOf(1, 2, 3), listOf(4, 5), 2, limit = 5))
        assertEquals(2, AlarmBudget.quota(listOf(1, 5, 6), listOf(2, 3, 4), 0, limit = 5))
        assertEquals(1, AlarmBudget.quota(listOf(1, 2, 3), emptyList(), 4, limit = 5))
        assertEquals(0, AlarmBudget.quota(listOf(1, 2, 3), emptyList(), 9, limit = 5))
        val events = (0L until 600L).map { it * 2 }; val extras = (0L until 100L).map { it * 2 + 1 }
        val own = AlarmBudget.quota(events, extras, 0); val other = AlarmBudget.quota(extras, events, own)
        assertTrue(own + other <= AlarmBudget.LIMIT)
        assertEquals(AlarmBudget.LIMIT, own + other)
        assertEquals(100, other)
    }

    @Test fun widgetSizeUsesPortraitOrLandscapeBoundsAndSurfaceIsSharpButBounded() {
        val options = Bundle().apply {
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 300); putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 520)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 180); putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 410)
        }
        assertEquals(300 to 410, CalendarWidgets.size(options, landscape = false, monthProvider = false))
        assertEquals(520 to 180, CalendarWidgets.size(options, landscape = true, monthProvider = false))
        assertEquals(320 to 220, CalendarWidgets.size(Bundle(), landscape = false, monthProvider = false))
        assertEquals(320 to 350, CalendarWidgets.size(Bundle(), landscape = true, monthProvider = true))
        assertEquals(250 to 300, CalendarWidgets.size(Bundle().apply { putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250); putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 300) }, landscape = false, monthProvider = false))
        assertEquals(R.drawable.widget_surface_0, CalendarWidgets.surfaceResource(0))
        assertEquals(R.drawable.widget_surface_24, CalendarWidgets.surfaceResource(24))
        assertEquals(R.drawable.widget_surface_28, CalendarWidgets.surfaceResource(26))
        assertEquals(R.drawable.widget_surface_32, CalendarWidgets.surfaceResource(40))
    }

    @Test fun widgetRefreshWaitsForTheNextEventEndOrMidnightButNeverPolls() {
        val berlin = ZoneId.of("Europe/Berlin")
        val now = ZonedDateTime.of(2026, 12, 20, 10, 0, 0, 0, berlin)
        val midnight = ZonedDateTime.of(2026, 12, 21, 0, 0, 0, 0, berlin).toInstant()
        assertEquals(midnight, CalendarWidgets.nextRefresh(now, emptyList()))
        assertEquals(now.plusHours(1).toInstant(), CalendarWidgets.nextRefresh(now, listOf(now.minusHours(1).toInstant(), now.plusHours(3).toInstant(), now.plusHours(1).toInstant())))
        assertEquals(midnight, CalendarWidgets.nextRefresh(now, listOf(now.plusDays(1).plusHours(2).toInstant(), now.toInstant())))
        listOf("agenda_widget", "month_widget", "next_widget", "countdown_widget").forEach { name ->
            val parser = context.resources.getXml(context.resources.getIdentifier(name, "xml", context.packageName))
            while (parser.next() != org.xmlpull.v1.XmlPullParser.START_TAG) Unit
            assertEquals(name, "0", parser.getAttributeValue("http://schemas.android.com/apk/res/android", "updatePeriodMillis"))
        }
    }

    @Test fun widgetClockTargetsTheNextLocalMidnightAcrossDaylightSavingChanges() {
        val berlin = ZoneId.of("Europe/Berlin")
        assertEquals(ZonedDateTime.of(2026, 3, 29, 0, 0, 0, 0, berlin).toInstant(), CalendarWidgets.nextMidnight(ZonedDateTime.of(2026, 3, 28, 23, 30, 0, 0, berlin)))
        assertEquals(ZonedDateTime.of(2026, 10, 26, 0, 0, 0, 0, berlin).toInstant(), CalendarWidgets.nextMidnight(ZonedDateTime.of(2026, 10, 25, 0, 0, 0, 0, berlin)))
    }

    @Test fun manifestAllowsExactAlarmsReusesTheOpenActivityAndRefreshesWidgetsOnLocaleChange() {
        val packages = context.packageManager
        @Suppress("DEPRECATION") val requested = packages.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty().toList()
        assertTrue(Manifest.permission.USE_EXACT_ALARM in requested)
        @Suppress("DEPRECATION") val activity = packages.getActivityInfo(ComponentName(context, MainActivity::class.java), 0)
        assertEquals(ActivityInfo.LAUNCH_SINGLE_TOP, activity.launchMode)
        @Suppress("DEPRECATION") val receivers = packages.queryBroadcastReceivers(Intent(Intent.ACTION_LOCALE_CHANGED).setPackage(context.packageName), 0)
        assertTrue(receivers.any { it.activityInfo.name == WidgetClockReceiver::class.java.name })
    }

    @Test fun androidTwelveWidgetProvidersKeepConfigurationAndSmallResizeBounds() {
        listOf(R.xml.agenda_widget, R.xml.month_widget).forEach { resource ->
            val parser = context.resources.getXml(resource)
            while (parser.eventType != XmlPullParser.START_TAG) parser.next()
            fun attribute(name: String) = parser.getAttributeValue("http://schemas.android.com/apk/res/android", name)
            assertNotNull(attribute("targetCellWidth"))
            assertEquals("de.luma.calendar.widget.WidgetConfigurationActivity", attribute("configure"))
            assertNotNull(attribute("widgetFeatures"))
            assertNotNull(attribute("minResizeWidth")); assertNotNull(attribute("minResizeHeight"))
        }
    }

    @Test fun lateEventReminderIsCaughtUpOnceAndUpgradeDoesNotRepeatOldReminders() = runBlocking {
        clear()
        Shadows.shadowOf(context.applicationContext as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val db = CalendarDatabase.get(context)
        val start = LocalDateTime.now().truncatedTo(ChronoUnit.MINUTES).plusMinutes(30)
        val id = db.events().insert(Event(title = "Verpasst", start = start.toString(), end = start.plusHours(1).toString(), reminderMinutes = 60))
        val before = Instant.now()
        val armed = EventEngine.nextReminders(db.events().find(id)!!, before.minusSeconds(7200)).single { it.minutes == 60 }
        ReminderLedger.arm(context, listOf(ReminderLedger.key("event", id, armed.trigger, "60|${armed.occurrence.key}")))
        ReminderScheduler.rebuild(context)
        val alarm = alarms.scheduledAlarms.single { host(it) == "reminder" }
        assertTrue(alarm.triggerAtTime <= Instant.now().plusSeconds(ReminderLedger.CATCH_UP_SECONDS + 1).toEpochMilli() && alarm.triggerAtTime >= before.toEpochMilli() - 1000)
        @Suppress("DEPRECATION") val intent = Shadows.shadowOf(alarm.operation).savedIntent
        assertEquals(60, intent.getIntExtra("minutes", -1))
        ReminderScheduler.notify(context, id, intent.getLongExtra("start", 0), intent.getStringExtra("occurrenceKey"), 60)
        val notifications = Shadows.shadowOf(context.getSystemService(NotificationManager::class.java))
        assertNotNull(notifications.getNotification(id.toString(), 1))
        ReminderScheduler.rebuild(context)
        assertTrue(alarms.scheduledAlarms.none { host(it) == "reminder" })
        context.getSharedPreferences("reminder-delivery", 0).edit().clear().commit()
        ReminderScheduler.rebuild(context)
        assertTrue(alarms.scheduledAlarms.none { host(it) == "reminder" })
        clear()
    }

    @Test fun missedTaskReminderIsCaughtUpWhileTheDayLastsAndWidgetsArmTheMidnightRefresh() = runBlocking {
        clear()
        Shadows.shadowOf(context.applicationContext as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val now = ZonedDateTime.now().truncatedTo(ChronoUnit.MINUTES)
        val time = now.minusMinutes(5)
        assumeTrue(time.toLocalDate() == now.toLocalDate())
        val db = CalendarDatabase.get(context)
        val id = db.tasks().insert(CalendarTask(title = "Spät", due = time.toLocalDate().toString(), reminderTime = time.toLocalTime().toString()))
        ReminderLedger.arm(context, listOf(ExtraReminderScheduler.taskKey(db.tasks().find(id)!!, time.toInstant())))
        ExtraReminderScheduler.rebuild(context)
        val alarm = alarms.scheduledAlarms.single { host(it) == "extras" }
        assertTrue(alarm.triggerAtTime >= time.toInstant().toEpochMilli())
        ExtraReminderScheduler.notify(context, "task", id, time.toInstant(), null)
        assertNotNull(Shadows.shadowOf(context.getSystemService(NotificationManager::class.java)).getNotification(ExtraReminderScheduler.identity("task", id), 1))
        ExtraReminderScheduler.rebuild(context)
        assertTrue(alarms.scheduledAlarms.none { host(it) == "extras" })
        val widgets = Shadows.shadowOf(AppWidgetManager.getInstance(context))
        widgets.createWidget(AgendaWidget::class.java, R.layout.calendar_widget)
        CalendarWidgets.update(context)
        val clock = alarms.scheduledAlarms.single { host(it) == "widget-clock" }.triggerAtTime
        val hourly = System.currentTimeMillis() + 3_600_000
        assertTrue(clock <= CalendarWidgets.nextMidnight(ZonedDateTime.now()).toEpochMilli() && clock in hourly - 120_000..hourly + 1_000 || clock == CalendarWidgets.nextMidnight(ZonedDateTime.now()).toEpochMilli())
        clear()
    }
}

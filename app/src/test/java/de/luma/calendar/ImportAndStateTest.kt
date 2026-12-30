package de.luma.calendar

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkManager
import de.luma.calendar.data.*
import de.luma.calendar.integrations.*
import de.luma.calendar.model.*
import de.luma.calendar.widget.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*
import java.io.File
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "de-rDE")
class BackupVersionTest {
    private val monday = Event(id = 1, title = "Sport", start = "2026-12-28T09:00", end = "2026-12-28T10:00", zone = "Europe/Vienna", repeat = Repeat.WEEKLY)
    private fun version(events: List<Event> = emptyList(), tasks: List<CalendarTask> = emptyList(), templates: List<EventTemplate> = emptyList(), exceptions: List<EventException> = emptyList()) =
        CalendarFiles.backup(events, exceptions = exceptions, tasks = tasks, templates = templates).let { CalendarFiles.readCalendarBackup(it); JSONObject(it).getInt("version") }

    @Test fun onlyNewRepeatRulesRaiseTheVersion() {
        val task = CalendarTask(title = "Müll", due = "2026-12-28", repeat = Repeat.WEEKLY)
        assertEquals(7, version()); assertEquals(7, version(listOf(monday), listOf(task, CalendarTask(title = "Einmal"))))
        assertEquals(8, version(listOf(monday.copy(repeatOn = "MO,WE,FR"))))
        assertEquals(8, version(listOf(monday.copy(repeat = Repeat.DAILY, interval = 100))))
        assertEquals(8, version(tasks = listOf(task.copy(repeatOn = "MO,WE"))))
        assertEquals(8, version(tasks = listOf(task.copy(until = "2027-02-01"))))
        assertEquals(8, version(tasks = listOf(task.copy(fromDone = true))))
        assertEquals(8, version(templates = listOf(EventTemplate(name = "Sport", calendarId = 1, event = monday.copy(id = 0, repeatOn = "MO,FR")))))
    }

    @Test fun rulesSurviveAndNewerFilesAreNamedAsSuch() {
        val text = CalendarFiles.backup(listOf(monday.copy(repeatOn = "MO,WE,FR")))
        assertEquals("MO,WE,FR", CalendarFiles.readCalendarBackup(text).events.single().repeatOn)
        assertEquals("MO,WE,FR", CalendarFiles.readCalendarBackup(JSONObject(text).put("version", 7).toString()).events.single().repeatOn)
        fun message(version: Int) = assertThrows(IllegalArgumentException::class.java) { CalendarFiles.readCalendarBackup(JSONObject(text).put("version", version).toString()) }.message
        assertEquals("Diese Sicherung stammt aus einer neueren App-Version.", message(11))
        assertEquals("Keine unterstützte Gimbo-Kalender-Sicherung.", message(0))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = CalendarApplication::class, qualifiers = "de-rDE")
class ImportLimitsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test fun skippedSubscriptionsDoNotCountTowardsTheLimit() = runBlocking {
        val db = CalendarDatabase.memoryBuilder(context).build()
        try {
            val series = Event(title = "Abo", start = "2000-01-01T09:00", end = "2000-01-01T10:00", zone = "Europe/Vienna", repeat = Repeat.DAILY)
            val calendar = db.calendars().insert(UserCalendar(name = "Abo", color = 0xFF112233))
            db.subscriptions().insert(CalendarSubscription(calendar, "https://example.org/a.ics"))
            val id = db.events().insert(series.copy(calendarId = calendar))
            db.subscriptions().link(listOf(SubscriptionEvent(calendar, "a", id)))
            val gone = (0L until 5001).map { EventException(id, LocalDate.of(2000, 1, 1).plusDays(it).atTime(9, 0).toString(), null) }
            db.withTransaction { gone.forEach { db.exceptions().save(it) } }
            val text = db.backupJson(db.events().all(), emptyList())
            CalendarRepository(db).import(CalendarFiles.readCalendarBackup(text)) { it }
            assertEquals(1, db.events().all().size); assertEquals(5001, db.exceptions().count())
        } finally { db.close() }
    }

    @Test fun picturesWithoutTheZipAreNotCounted() = runBlocking {
        (context as CalendarApplication).scope.cancel(); context.deviceConnections.close()
        val note = CalendarNote(id = 1, images = listOf(NoteImage(java.util.UUID.randomUUID().toString(), "image/png", 10, 4, 4)))
        val db = CalendarDatabase.get(context); val file = File(context.cacheDir, "bilder.json")
        db.notes().insert(note); db.notes().insert(CalendarNote(id = 2, title = "Text")); file.writeText(db.backupJson(emptyList(), emptyList()))
        db.notes().all().forEach { db.notes().delete(it.id) }
        try {
            val model = CalendarViewModel(context)
            model.prepareImport(Uri.fromFile(file)); withTimeout(30_000) { model.state.first { it.pendingImport != null && !it.busy } }
            assertEquals(2, model.state.value.pendingImport!!.notes.size)
            val message = async(Dispatchers.Default, CoroutineStart.UNDISPATCHED) { withTimeout(30_000) { model.messages.first() } }
            model.confirmImport()
            assertTrue(message.await(), message.getCompleted().contains("Notizen: 1")); assertEquals(listOf("Text"), db.notes().all().map { it.title })
        } finally { file.delete() }
    }

    @Test fun missingShiftPlansAreNamedAfterTheImport() = runBlocking {
        (context as CalendarApplication).scope.cancel(); context.deviceConnections.close()
        val plan = ShiftPlan(id = 1, name = "Dienst", types = listOf(ShiftType("f", "Früh", "F", 0xFF336699, "06:00", "14:00")), cycle = listOf("f"), anchor = "2026-12-28")
        val file = File(context.cacheDir, "sicherung.json").apply { writeText(CalendarFiles.backup(listOf(Event(id = 1, title = "Kino", start = "2026-12-27T20:00", end = "2026-12-27T22:00")), shifts = listOf(plan))) }
        val block = File(context.filesDir, "shifts.json.new/x").apply { mkdirs() }
        try {
            val model = CalendarViewModel(context)
            model.prepareImport(Uri.fromFile(file))
            withTimeout(30_000) { model.state.first { it.pendingImport != null && !it.busy } }
            val message = async(Dispatchers.Default, CoroutineStart.UNDISPATCHED) { withTimeout(30_000) { model.messages.first() } }
            model.confirmImport()
            assertTrue(message.await(), message.getCompleted().contains("Schichtpläne nicht übernommen"))
            assertEquals(listOf("Kino"), CalendarDatabase.get(context).events().all().map { it.title })
        } finally { block.parentFile!!.deleteRecursively(); file.delete() }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = CalendarApplication::class, qualifiers = "de-rDE")
class BackupNowTest {
    @Before fun ownWorkManager() {
        ApplicationProvider.getApplicationContext<CalendarApplication>().run { scope.cancel(); deviceConnections.close() }
        forget()
        WorkManager.initialize(ApplicationProvider.getApplicationContext(), androidx.work.Configuration.Builder().build())
    }
    private fun forget() = listOf("sDelegatedInstance", "sDefaultInstance").forEach { name -> androidx.work.impl.WorkManagerImpl::class.java.getDeclaredField(name).apply { isAccessible = true }.set(null, null) }
    @After fun stopWork() {
        WorkManager.getInstance(ApplicationProvider.getApplicationContext()).cancelAllWork().result.get(20, java.util.concurrent.TimeUnit.SECONDS)
        forget()
    }
    private suspend fun reported(context: Context, ready: () -> Boolean = { true }) = coroutineScope {
        val report = async(Dispatchers.Default) { AutoBackup.finished(context).first { ready() } }
        withTimeout(30_000) { while (!report.isCompleted) { Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); delay(20) } }
    }
    @Test fun aManualBackupReportsSuccessAndTheFirstFailure() = runBlocking {
        val context: Context = ApplicationProvider.getApplicationContext()
        AutoBackup.now(context); reported(context)
        assertFalse(AutoBackup.failed(context))
        context.getSharedPreferences("auto-backup", 0).edit().putString("folder", "content://nicht.da/tree/x").commit()
        AutoBackup.now(context); reported(context) { AutoBackup.failed(context) }
        assertTrue(AutoBackup.failed(context))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = CalendarApplication::class, qualifiers = "de-rDE")
@LooperMode(LooperMode.Mode.PAUSED)
class WeatherMessageUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    @Test fun storedWeatherReplacesTheOldError() {
        val context = compose.activity
        val event = Event(id = 5, title = "Ausflug", start = "2026-10-11T08:00", end = "2026-10-11T18:00", zone = "Europe/Vienna")
        val point = WeatherPoint(48.2082, 16.3738)
        context.getSharedPreferences("weather-inputs", 0).edit().putString("5", point.key).commit()
        val model = CalendarViewModel(context.application)
        compose.setContent { MaterialTheme { androidx.compose.foundation.lazy.LazyColumn { item { androidx.compose.foundation.layout.Column { de.luma.calendar.ui.TravelWeather(event, CalendarState(), model) {} } } } } }
        fun shown(text: String) = compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
        fun await(test: () -> Boolean) = compose.waitUntil(15_000) { Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); compose.waitForIdle(); test() }
        compose.onNodeWithText("Route, Abfahrt & Wetter").performClick()
        compose.onNodeWithText("Gespeichertes Wetter anzeigen").performScrollTo().performClick()
        await { shown("Keine gespeicherte Wettervorhersage.") }
        WeatherStore(context) { _: String, _: String? -> HttpResult(200, """{"properties":{"timeseries":[{"time":"2026-10-11T06:00:00Z","data":{"instant":{"details":{"air_temperature":12.5}}}}]}}""", null, null) }.fetch(point, LocalDate.parse("2026-10-11"), "Europe/Vienna")
        compose.onNodeWithText("Gespeichertes Wetter anzeigen").performScrollTo().performClick()
        await { shown("Vorhersage verfügbarer Stunden") }
        assertFalse(shown("Keine gespeicherte Wettervorhersage."))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = CalendarApplication::class, qualifiers = "de-rDE-w411dp-h891dp")
@LooperMode(LooperMode.Mode.PAUSED)
class WidgetPresetUiTest {
    @get:Rule val compose = createEmptyComposeRule()
    @Test fun anOldDayWidgetMarksOnlyToday() {
        val context: Context = ApplicationProvider.getApplicationContext()
        WidgetSettingsStore(context).write(41, WidgetSettings(layout = WidgetLayout.DAY))
        val controller = Robolectric.buildActivity(WidgetConfigurationActivity::class.java, android.content.Intent(context, WidgetConfigurationActivity::class.java).putExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_ID, 41))
        Shadows.shadowOf(android.appwidget.AppWidgetManager.getInstance(controller.get())).addBoundWidget(41, android.appwidget.AppWidgetProviderInfo().apply { provider = android.content.ComponentName(context, AgendaWidget::class.java) })
        controller.setup()
        try {
            compose.waitUntil(15_000) { Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); compose.onAllNodesWithText("Nur heute", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
            fun selected(label: String) = compose.onAllNodes(hasText(label) and SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.Selected, true)).fetchSemanticsNodes().isNotEmpty()
            assertTrue(selected("Nur heute")); assertFalse(selected("Nur Termine"))
        } finally { controller.pause().stop().destroy() }
    }
}

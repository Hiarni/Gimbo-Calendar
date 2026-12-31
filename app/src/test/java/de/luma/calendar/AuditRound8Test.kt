package de.luma.calendar

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import de.luma.calendar.data.*
import de.luma.calendar.model.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class BackupMissingAttachmentTest {
    private lateinit var db: CalendarDatabase
    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    @Before fun setup() { db = CalendarDatabase.memoryBuilder(context).build() }
    @After fun close() { db.close() }

    @Test fun aMissingAttachmentFileIsLeftOutInsteadOfStoppingTheBackup() = runBlocking {
        val id = db.events().insert(Event(title = "Arzt", start = "2027-01-12T09:00", end = "2027-01-12T10:00"))
        db.integrations().attach(EventAttachment(java.util.UUID.randomUUID().toString(), id, "gone.pdf", "application/pdf", 6))
        val out = ByteArrayOutputStream()
        assertEquals(1, AttachmentArchive.write(context, out, db))
        val read = AttachmentArchive.read(ByteArrayInputStream(out.toByteArray()), java.io.File(System.getProperty("java.io.tmpdir"), "restore-${java.util.UUID.randomUUID()}"))
        try { assertEquals(0, read.attachments.size) } finally { read.discard() }
    }

    @Test fun aMissingEmptyAttachmentIsLeftOutToo() = runBlocking {
        val id = db.events().insert(Event(title = "Notiz", start = "2027-01-12T09:00", end = "2027-01-12T10:00"))
        db.integrations().attach(EventAttachment(java.util.UUID.randomUUID().toString(), id, "leer.txt", "text/plain", 0))
        assertEquals(1, AttachmentArchive.write(context, ByteArrayOutputStream(), db))
    }
}

class ShiftTypeUseTest {
    @Test fun aTypeUsedOnlyInDayChangesCountsAsUsed() {
        val early = ShiftType("F", "Früh", "F", 0xFF4C8BF5, "06:00", "14:00"); val leave = ShiftType("U", "Urlaub", "U", 0xFF7BC67B, null, null, off = true)
        val plan = ShiftPlan(1, "Plan", listOf(early, leave), listOf("F"), "2027-01-04", overrides = mapOf("2027-01-05" to "U", "2027-01-06" to "U"))
        assertEquals(2, de.luma.calendar.ui.shiftTypeDays(plan, "U"))
        assertEquals(0, de.luma.calendar.ui.shiftTypeDays(plan, "F"))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class AlarmBudgetStarvedTest {
    @Test fun eventsLeftWithoutSlotsAreNoticedOnceTasksFreeThem() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val now = java.time.Instant.now(); val budget = de.luma.calendar.reminders.AlarmBudget
        budget.plan(context, "extras", List(460) { now.plusSeconds(3600L * (it + 1)) }) { it }
        assertEquals(0, budget.plan(context, "events", listOf(now.plusSeconds(3600L * 600))) { it }.size)
        assertFalse(budget.starved(context, "events", now))
        budget.plan(context, "extras", List(440) { now.plusSeconds(3600L * (it + 1)) }) { it }
        assertTrue(budget.starved(context, "events", now))
    }
}

class SourceReloadTest {
    @Test fun deviceCalendarsAreReadAgainOnlyWhileTheAppIsShown() {
        val day = java.time.LocalDate.of(2027, 1, 12)
        assertTrue(sourceReloadNeeded(null, null, 1L, day, false))
        assertFalse(sourceReloadNeeded(day, 1L, 2L, day, false))
        assertTrue(sourceReloadNeeded(day, 1L, 2L, day, true))
        assertFalse(sourceReloadNeeded(day, 2L, 2L, day.plusMonths(1), true))
        assertTrue(sourceReloadNeeded(day, 2L, 2L, day.plusMonths(3), true))
    }
}

open class FolderProvider : android.provider.DocumentsProvider() {
    val files = linkedMapOf<String, java.io.File>()
    var renames = true
    var broken = false
    var late = false
    lateinit var dir: java.io.File
    override fun onCreate() = true
    private fun row(c: android.database.MatrixCursor, id: String, name: String) { c.addRow(arrayOf<Any?>(id, name, if (id == "root") android.provider.DocumentsContract.Document.MIME_TYPE_DIR else "application/octet-stream", 0)) }
    private val columns = arrayOf(android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID, android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME, android.provider.DocumentsContract.Document.COLUMN_MIME_TYPE, android.provider.DocumentsContract.Document.COLUMN_FLAGS)
    override fun queryRoots(projection: Array<out String>?) = android.database.MatrixCursor(arrayOf(android.provider.DocumentsContract.Root.COLUMN_ROOT_ID, android.provider.DocumentsContract.Root.COLUMN_DOCUMENT_ID)).apply { addRow(arrayOf<Any?>("root", "root")) }
    override fun queryDocument(documentId: String, projection: Array<out String>?) = android.database.MatrixCursor(columns + android.provider.DocumentsContract.Document.COLUMN_SIZE).apply { addRow(arrayOf<Any?>(documentId, documentId, if (documentId == "root") android.provider.DocumentsContract.Document.MIME_TYPE_DIR else "application/octet-stream", 0, files[documentId]?.length())) }
    override fun queryChildDocuments(parentDocumentId: String, projection: Array<out String>?, sortOrder: String?) = android.database.MatrixCursor(columns).apply { files.keys.filter { !late || it != files.keys.last() }.forEach { row(this, it, it) } }
    override fun openDocument(documentId: String, mode: String, signal: android.os.CancellationSignal?): android.os.ParcelFileDescriptor {
        if (broken && !documentId.endsWith(".part")) throw java.io.FileNotFoundException("weg")
        return android.os.ParcelFileDescriptor.open(files.getValue(documentId), android.os.ParcelFileDescriptor.parseMode(mode))
    }
    override fun isChildDocument(parentDocumentId: String, documentId: String) = true
    override fun createDocument(parentDocumentId: String, mimeType: String, displayName: String): String { files[displayName] = java.io.File(dir, displayName).apply { writeText("") }; return displayName }
    override fun renameDocument(documentId: String, displayName: String): String? {
        if (!renames) throw UnsupportedOperationException()
        val file = files.remove(documentId)!!; files[displayName] = java.io.File(dir, displayName).also { file.renameTo(it) }; return displayName
    }
    override fun deleteDocument(documentId: String) { files.remove(documentId)?.delete() }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class AutoBackupPartTest {
    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    private fun provider(): FolderProvider {
        val folder = java.io.File(context.cacheDir, "folder-${System.nanoTime()}").apply { mkdirs() }
        val provider = FolderProvider().apply { dir = folder }
        provider.attachInfo(context, android.content.pm.ProviderInfo().apply { authority = "test.folder"; exported = true; grantUriPermissions = true; readPermission = android.Manifest.permission.MANAGE_DOCUMENTS; writePermission = android.Manifest.permission.MANAGE_DOCUMENTS })
        org.robolectric.shadows.ShadowContentResolver.registerProviderInternal("test.folder", provider)
        context.getSharedPreferences("auto-backup", 0).edit().putString("folder", android.provider.DocumentsContract.buildTreeDocumentUri("test.folder", "root").toString()).commit()
        return provider
    }

    @Test fun backupIsWrittenUnderATemporaryNameAndLeftoversAreRemoved() = runBlocking {
        val provider = provider()
        provider.createDocument("root", "application/octet-stream", "Gimbo-Kalender-auto-2026-01-01.zip.part")
        AutoBackup.run(context)
        val names = provider.files.keys.toList()
        assertEquals(listOf("Gimbo-Kalender-auto-${java.time.LocalDate.now()}.zip"), names)
        assertTrue(provider.files.values.single().length() > 0)
    }

    @Test fun aSecondBackupOnTheSameDayKeepsItsOwnFile() = runBlocking {
        val provider = provider()
        AutoBackup.run(context); AutoBackup.run(context)
        assertEquals(listOf("Gimbo-Kalender-auto-${java.time.LocalDate.now()}.zip"), provider.files.keys.toList())
        provider().apply { renames = false }.let { other -> AutoBackup.run(context); AutoBackup.run(context); assertEquals(1, other.files.size) }
    }

    @Test fun aBackupOfAnotherInstallationFromTheSameDayIsKept() = runBlocking {
        val provider = provider(); val today = "Gimbo-Kalender-auto-${java.time.LocalDate.now()}"
        context.getSharedPreferences("auto-backup", 0).edit().remove("written").commit()
        val foreign = provider.createDocument("root", "application/octet-stream", "$today (1).zip"); provider.files.getValue(foreign).writeText("voll")
        AutoBackup.run(context); AutoBackup.run(context)
        assertEquals(setOf(foreign, "$today.zip"), provider.files.keys.toSet()); assertEquals("voll", provider.files.getValue(foreign).readText())
        assertTrue(AutoBackup.stale(listOf("2026-12-29", "2026-12-22", "2026-12-15", "2026-12-08").map { "Gimbo-Kalender-auto-$it.zip" } + "Gimbo-Kalender-auto-2026-12-29 (1).zip").isEmpty())
    }

    @Test fun oldBackupsOfAnotherInstallationAreNeverCleanedUp() = runBlocking {
        val provider = provider(); val day = java.time.LocalDate.now(); val prefs = context.getSharedPreferences("auto-backup", 0)
        fun name(weeks: Long) = "Gimbo-Kalender-auto-${day.minusWeeks(weeks)}.zip"
        for (week in 1L..6L) provider.createDocument("root", "application/zip", name(week))
        AutoBackup.run(context); assertEquals(7, provider.files.size)
        prefs.edit().putStringSet("mine", (1L..4L).map(::name).toSet()).commit(); AutoBackup.run(context)
        assertEquals(setOf("Gimbo-Kalender-auto-$day.zip") + listOf(1L, 2L, 3L, 5L, 6L).map(::name), provider.files.keys.toSet())
        prefs.edit().remove("mine").commit(); AutoBackup.run(context)
        assertEquals(setOf("Gimbo-Kalender-auto-$day.zip") + (1L..3L).map(::name), provider.files.keys.toSet())
    }

    @Test fun aLateListingDoesNotForgetTheOwnBackup() = runBlocking {
        val provider = provider().apply { late = true }; AutoBackup.run(context)
        assertEquals(provider.files.keys.toSet(), context.getSharedPreferences("auto-backup", 0).getStringSet("mine", null))
    }

    @Test fun aFailedWriteLeavesNoTrace() = runBlocking {
        val provider = provider().apply { renames = false; broken = true }; assertTrue(runCatching { AutoBackup.run(context) }.isFailure); assertTrue(provider.files.isEmpty())
        assertNull(context.getSharedPreferences("auto-backup", 0).getString("writing", null))
    }

    @Test fun aBackupCutOffWhileWritingIsReplaced() = runBlocking {
        val provider = provider().apply { renames = false }; val half = "Gimbo-Kalender-auto-${java.time.LocalDate.now().minusDays(1)}.zip"
        provider.createDocument("root", "application/zip", half); context.getSharedPreferences("auto-backup", 0).edit().putString("writing", half).commit()
        AutoBackup.run(context)
        assertEquals(listOf("Gimbo-Kalender-auto-${java.time.LocalDate.now()}.zip"), provider.files.keys.toList()); assertNull(context.getSharedPreferences("auto-backup", 0).getString("writing", null))
    }

    @Test fun switchingTheAutomaticBackupOffAndOnKeepsItEncrypted() = runBlocking {
        val provider = provider(); val tree = AutoBackup.folder(context)!!; val before = de.luma.calendar.data.AutoBackupKey.wrappingKey
        runCatching { androidx.work.WorkManager.initialize(context, androidx.work.Configuration.Builder().build()) }
        try {
            de.luma.calendar.data.AutoBackupKey.wrappingKey = { javax.crypto.spec.SecretKeySpec(ByteArray(32) { 7 }, "AES") }
            de.luma.calendar.data.AutoBackupKey.set(context, "geheim-genug".toCharArray())
            AutoBackup.disable(context); assertNull(AutoBackup.folder(context)); AutoBackup.enable(context, tree); AutoBackup.run(context)
            assertTrue(provider.files.keys.toString(), provider.files.keys.single().endsWith(de.luma.calendar.data.BackupCrypto.EXTENSION))
        } finally { de.luma.calendar.data.AutoBackupKey.clear(context); de.luma.calendar.data.AutoBackupKey.wrappingKey = before }
    }

    @Test fun providersWithoutRenameStillGetTheBackup() = runBlocking {
        val provider = provider().apply { renames = false }
        AutoBackup.run(context)
        assertEquals(listOf("Gimbo-Kalender-auto-${java.time.LocalDate.now()}.zip"), provider.files.keys.toList())
    }
}

class SubscriptionRedirectTest {
    private val http = de.luma.calendar.integrations.SubscriptionHttp
    @Test fun redirectsStayOnHttpsAndResolveRelativeLocations() {
        assertEquals("https://cal.example.test/feed.ics", http.nextLocation("https://cal.example.test/old/x.ics", "/feed.ics"))
        assertEquals("https://other.example.test/a.ics", http.nextLocation("https://cal.example.test/x.ics", "webcal://other.example.test/a.ics"))
        assertEquals("https://cal.example.test/cal/webcal.ics", http.nextLocation("https://cal.example.test/cal/x.ics", "webcal.ics"))
        assertThrows(IllegalArgumentException::class.java) { http.nextLocation("https://cal.example.test/x.ics", "http://cal.example.test/x.ics") }
        assertEquals(http.DENIED, http.failure(403)); assertEquals(http.MISSING, http.failure(410)); assertEquals(http.SERVER, http.failure(503)); assertEquals(http.UNREACHABLE, http.failure(204))
    }
}

class IcsExclusionTest {
    private fun ics(vararg events: String) = (listOf("BEGIN:VCALENDAR", "VERSION:2.0") + events.flatMap { it.lines() } + "END:VCALENDAR").joinToString("\r\n")
    private val weekly = "BEGIN:VEVENT\nUID:weekly\nSUMMARY:Jour fixe\nDTSTART;TZID=Europe/Vienna:20270104T090000\nDTEND;TZID=Europe/Vienna:20270104T100000\nRRULE:FREQ=WEEKLY;COUNT=5"
    private val single = "BEGIN:VEVENT\nUID:single\nSUMMARY:Arzt\nDTSTART;TZID=Europe/Vienna:20270105T090000\nDTEND;TZID=Europe/Vienna:20270105T100000\nEND:VEVENT"

    @Test fun aDateOnlyExclusionCancelsTheTimedOccurrenceOfThatDay() {
        val backup = IcsFiles.read(ics("$weekly\nEXDATE;VALUE=DATE:20270111\nEND:VEVENT"), java.time.ZoneId.of("Europe/Vienna"))
        assertEquals(listOf("2027-01-11T09:00"), backup.exceptions.map { it.originalStart })
    }

    @Test fun exclusionsOnAllDaySeriesAndEmptyValuesAreHandled() {
        val daily = "BEGIN:VEVENT\nUID:allday\nSUMMARY:Urlaub\nDTSTART;VALUE=DATE:20270104\nDTEND;VALUE=DATE:20270105\nRRULE:FREQ=DAILY;COUNT=5\nEXDATE:20270105T000000,\nEND:VEVENT"
        val backup = IcsFiles.read(ics(daily), java.time.ZoneId.of("Europe/Vienna"))
        assertEquals(listOf("2027-01-05T00:00"), backup.exceptions.map { it.originalStart })
        assertEquals(0, backup.skipped)
    }

    @Test fun anOverlongExclusionLineSkipsOnlyThatSeries() {
        val dates = (0 until 1500).joinToString(",") { java.time.LocalDate.of(2027, 1, 4).plusWeeks(it.toLong()).format(java.time.format.DateTimeFormatter.BASIC_ISO_DATE) + "T090000" }
        val backup = IcsFiles.read(ics("$weekly\nEXDATE;TZID=Europe/Vienna:$dates\nEND:VEVENT", single), java.time.ZoneId.of("Europe/Vienna"))
        assertEquals(listOf("Arzt"), backup.events.map { it.title })
        assertEquals(1, backup.skipped)
    }
}

class QuickAddYearTest {
    @Test fun twoDigitYearsPickTheNearestCenturyAndThreeDigitsAreNotAYear() {
        val today = java.time.LocalDate.of(2026, 12, 22)
        assertEquals(java.time.LocalDate.of(1985, 3, 4), QuickAdd.parse("Geburtstag Anna 4.3.85", today, java.util.Locale.GERMAN)!!.date)
        assertEquals(java.time.LocalDate.of(2027, 3, 4), QuickAdd.parse("Termin 4.3.27", today, java.util.Locale.GERMAN)!!.date)
        assertNotEquals(java.time.LocalDate.of(2123, 3, 4), QuickAdd.parse("Termin 4.3.123", today, java.util.Locale.GERMAN)?.date)
    }
}

class LedgerTravelTest {
    @Test fun dayRemindersAreRememberedLongEnoughForATripAcrossTimeZones() {
        val sent = java.time.Instant.parse("2027-03-01T08:00:00Z")
        val key = de.luma.calendar.reminders.ReminderLedger.key("event", 5, sent, "day:2027-03-01")
        val later = sent.plus(java.time.Duration.ofHours(20))
        val kept = de.luma.calendar.reminders.ReminderLedger.prune(listOf(key, de.luma.calendar.reminders.ReminderLedger.key("event", 6, sent)), later)
        assertEquals(setOf(key), kept)
        assertTrue(de.luma.calendar.reminders.ReminderLedger.has(kept, de.luma.calendar.reminders.ReminderLedger.key("event", 5, sent.plus(java.time.Duration.ofHours(11)), "day:2027-03-01")))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class OverdueTaskAlarmTest {
    @Test fun overdueTasksAreNotRememberedAsScheduledAlarms() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val db = CalendarDatabase.get(context)
        val past = java.time.LocalDate.now().minusDays(3)
        repeat(5) { db.tasks().insert(CalendarTask(title = "Alt $it", due = past.toString(), reminderTime = "08:00")) }
        de.luma.calendar.reminders.ExtraReminderScheduler.rebuild(context)
        assertTrue(context.getSharedPreferences("extra-reminders", 0).getStringSet("alarms", emptySet()).orEmpty().isEmpty())
    }

    @Test fun aShownTaskReminderStaysAfterTheNextRebuild() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        org.robolectric.Shadows.shadowOf(context).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val id = CalendarDatabase.get(context).tasks().insert(CalendarTask(title = "Einkaufen", due = java.time.LocalDate.now().minusDays(3).toString(), reminderTime = "08:00"))
        de.luma.calendar.reminders.ExtraReminderScheduler.rebuild(context)
        val manager = context.getSystemService(android.app.NotificationManager::class.java)
        manager.createNotificationChannel(android.app.NotificationChannel("test", "test", android.app.NotificationManager.IMPORTANCE_DEFAULT))
        val tag = de.luma.calendar.reminders.ExtraReminderScheduler.identity("task", id)
        manager.notify(tag, 1, androidx.core.app.NotificationCompat.Builder(context, "test").setSmallIcon(android.R.drawable.ic_dialog_info).build())
        context.getSharedPreferences("extra-reminders", 0).edit().putStringSet("scheduled", setOf(tag)).commit()
        de.luma.calendar.reminders.ExtraReminderScheduler.rebuild(context)
        assertTrue(manager.activeNotifications.any { it.tag == tag })
    }

    @Test fun aDeliveredTaskReminderStaysWhenATimeZoneChangeMovesItIntoTheFuture() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        org.robolectric.Shadows.shadowOf(context).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val later = java.time.LocalDateTime.now().plusHours(2)
        val task = CalendarTask(title = "Anrufen", due = later.toLocalDate().toString(), reminderTime = "%02d:%02d".format(later.hour, later.minute))
        val id = CalendarDatabase.get(context).tasks().insert(task)
        val saved = task.copy(id = id)
        de.luma.calendar.reminders.ReminderLedger.mark(context, listOf(de.luma.calendar.reminders.ExtraReminderScheduler.taskKey(saved, de.luma.calendar.reminders.ExtraReminderScheduler.taskTime(saved)!!.minusSeconds(3 * 3600))))
        val manager = context.getSystemService(android.app.NotificationManager::class.java)
        manager.createNotificationChannel(android.app.NotificationChannel("test", "test", android.app.NotificationManager.IMPORTANCE_DEFAULT))
        val tag = de.luma.calendar.reminders.ExtraReminderScheduler.identity("task", id)
        manager.notify(tag, 1, androidx.core.app.NotificationCompat.Builder(context, "test").setSmallIcon(android.R.drawable.ic_dialog_info).build())
        de.luma.calendar.reminders.ExtraReminderScheduler.rebuild(context)
        assertTrue(manager.activeNotifications.any { it.tag == tag })
    }

    @Test fun aShownReminderOfADailyTaskTickedOffInTheAppIsClosed() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        org.robolectric.Shadows.shadowOf(context).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val tasks = CalendarDatabase.get(context).tasks()
        val today = java.time.LocalDate.now()
        val id = tasks.insert(CalendarTask(title = "Tabletten", due = today.minusDays(1).toString(), reminderTime = "08:00", repeat = de.luma.calendar.model.Repeat.DAILY))
        de.luma.calendar.reminders.ExtraReminderScheduler.rebuild(context)
        val manager = context.getSystemService(android.app.NotificationManager::class.java)
        manager.createNotificationChannel(android.app.NotificationChannel("test", "test", android.app.NotificationManager.IMPORTANCE_DEFAULT))
        val tag = de.luma.calendar.reminders.ExtraReminderScheduler.identity("task", id)
        manager.notify(tag, 1, androidx.core.app.NotificationCompat.Builder(context, "test").setSmallIcon(android.R.drawable.ic_dialog_info).build())
        tasks.update(tasks.find(id)!!.copy(due = today.plusDays(1).toString()))
        de.luma.calendar.reminders.ExtraReminderScheduler.rebuild(context)
        assertFalse(manager.activeNotifications.any { it.tag == tag })
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class WidgetHeightTest {
    @Test fun oneRowWidgetsKeepTheirRealHeight() {
        val options = android.os.Bundle().apply { putInt(android.appwidget.AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250); putInt(android.appwidget.AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 48); putInt(android.appwidget.AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 56) }
        assertEquals(250 to 56, de.luma.calendar.widget.CalendarWidgets.size(options, landscape = false, monthProvider = false))
    }
}

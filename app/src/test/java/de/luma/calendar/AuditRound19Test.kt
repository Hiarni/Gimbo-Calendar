package de.luma.calendar

import android.app.*
import android.content.Context
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import de.luma.calendar.data.*
import de.luma.calendar.integrations.*
import de.luma.calendar.model.*
import de.luma.calendar.reminders.*
import de.luma.calendar.ui.RepeatChoice
import kotlinx.coroutines.*
import org.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.Config
import java.io.File
import java.time.*

class AuditRound19SeriesTest {
    private val berlin = ZoneId.of("Europe/Berlin")
    private fun ics(vararg lines: String) = (listOf("BEGIN:VCALENDAR", "VERSION:2.0", "BEGIN:VEVENT") + lines + listOf("END:VEVENT", "END:VCALENDAR")).joinToString("\r\n")
    private fun days(backup: CalendarBackup, from: String, until: String, zone: ZoneId) =
        EventEngine.occurrences(backup.events, LocalDate.parse(from), LocalDate.parse(until), zone, backup.exceptions).map { it.start.toLocalDate().toString() }

    @Test fun unselectingAWeekdayKeepsTheRhythmOfEverySecondWeek() {
        val event = Event(title = "Müll", start = "2026-01-22T09:00", end = "2026-01-22T10:00", repeat = Repeat.WEEKLY, interval = 2, repeatOn = "MO,TH")
        val start = LocalDateTime.parse(event.start)
        assertEquals("2026-02-02T09:00", RepeatChoice.of(event).copy(on = "MO").begin(start).toString())
        assertEquals("2026-01-26T09:00", RepeatChoice.of(event).copy(on = "MO", interval = "1").begin(start).toString())
        assertEquals("2026-01-26T09:00", RepeatChoice(Repeat.WEEKLY, "2", "MO").begin(start).toString())
    }

    @Test fun aBirthdaySeriesMovedToAnotherCalendarCarriesItsYear() {
        val old = Event(id = 1, title = "Anna", start = "2026-05-04T00:00", end = "2026-05-05T00:00", allDay = true, repeat = Repeat.YEARLY)
        val next = old.copy(calendarId = 4, category = Category.BIRTHDAY, birthYear = 1990)
        val change = EventException(1, "2027-05-04T00:00", old.copy(title = "Anna feiert", repeat = Repeat.NONE), 1)
        val carried = change.carriedTo(old, next)!!.replacement!!
        assertEquals(4L, carried.calendarId); assertEquals(Category.BIRTHDAY, carried.category); assertEquals(1990, carried.birthYear)
    }

    @Test fun anExceptionWithoutABirthYearStaysWithoutAfterExportAndImport() {
        val series = Event(id = 9, title = "Anna", start = "2026-05-04T00:00", end = "2026-05-05T00:00", allDay = true, category = Category.BIRTHDAY, calendarId = 4, birthYear = 1990, repeat = Repeat.YEARLY)
        val change = EventException(9, "2027-05-04T00:00", series.copy(title = "Ausflug", repeat = Repeat.NONE, birthYear = null, category = Category.PERSONAL), 4)
        val back = IcsFiles.read(IcsFiles.write(listOf(series), UserCalendar.defaults(), listOf(change)))
        assertEquals(1990, back.events.single().birthYear); assertNull(back.exceptions.single().replacement!!.birthYear)
    }

    @Test fun wholeDaySeriesReadUtcExclusionsAndEndsInTheirZone() {
        val excluded = IcsFiles.read(ics("UID:a", "SUMMARY:Kur", "DTSTART;VALUE=DATE:20270104", "DTEND;VALUE=DATE:20270105", "RRULE:FREQ=DAILY;COUNT=3", "EXDATE:20270104T230000Z"), berlin)
        assertEquals(listOf("2027-01-04", "2027-01-06"), days(excluded, "2027-01-01", "2027-01-20", berlin))
        val late = IcsFiles.read(ics("UID:c", "SUMMARY:Kur", "DTSTART;VALUE=DATE:20261228", "DTEND;VALUE=DATE:20261229", "RRULE:FREQ=DAILY;UNTIL=20261231T235959Z"), berlin)
        assertEquals("2026-12-31", days(late, "2026-12-01", "2027-01-20", berlin).last())
        val york = ZoneId.of("America/New_York")
        val ended = IcsFiles.read(ics("UID:b", "SUMMARY:Kur", "DTSTART;VALUE=DATE:20261228", "DTEND;VALUE=DATE:20261229", "RRULE:FREQ=DAILY;UNTIL=20261230T000000Z"), york)
        assertEquals(listOf("2026-12-28", "2026-12-29", "2026-12-30"), days(ended, "2026-12-01", "2027-01-20", york))
    }
}

class AuditRound19ShiftTest {
    private fun d(text: String) = LocalDate.parse(text)
    private val early = ShiftType("F", "Früh", "F", 0xFFF2B33D, "06:00", "14:00")
    private val late = ShiftType("S", "Spät", "S", 0xFFF2B344, "14:00", "22:00")
    private val free = ShiftType("X", "Frei", "–", 0xFF4CAF50, off = true)
    private val plan = ShiftPlan(1, "Werk", listOf(early, late, free), listOf("F", "F", "F", "S", "S", "S", "X", "X", "X"), "2026-11-01", target = 9600)

    @Test fun theOldPartnerPlanIsSwitchedOffAndNeverBecomesTheOwnPlan() {
        val anna = plan.copy(id = 2, name = "Anna", partner = true); val copy = anna.copy(id = 3, name = "Anna (Kopie)")
        val stored = ShiftPartner.saved(listOf(plan, anna), copy)
        assertEquals(listOf(1L), ShiftEngine.own(stored).map { it.id }); assertEquals(3L, ShiftPartner.plan(stored)!!.id)
        assertEquals(listOf(true, false, true), stored.map { it.enabled })
        assertEquals(listOf(plan, anna, copy.copy(enabled = false)), ShiftPartner.saved(listOf(plan, anna), copy.copy(enabled = false)))
    }

    @Test fun aPlanSharedTwiceKeepsItsIdentifiers() {
        fun uids(plan: ShiftPlan) = ShiftStore.ics(plan, d("2026-12-01"), d("2027-01-01"), namespace = "eigen").lines().filter { it.startsWith("UID:") }
        val first = uids(plan); assertTrue(first.isNotEmpty())
        assertEquals(first, uids(plan.withDays(d("2026-12-24"), d("2026-12-24"), "S")))
        assertEquals(first.size, first.toSet().size)
    }

    @Test fun anEarlierBeginKeepsTheRhythmBehindASpecialPhase() {
        val phase = ShiftBreak("Regie", "2027-01-04", 12, ShiftEvery.MONTHS, 21, List(7) { "X" }, position = 0)
        val coming = plan.copy(anchor = "2027-02-01", from = "2027-02-01", breaks = listOf(phase))
        val before = (0L..40L).map { coming.day(d("2027-02-01").plusDays(it)).type?.id }
        val moved = coming.withFrom(d("2027-01-01"), d("2026-12-31"))
        assertEquals("2027-01-01", moved.from); assertEquals(before, (0L..40L).map { moved.day(d("2027-02-01").plusDays(it)).type?.id })
    }

    @Test fun onlyChangesThatRewritePastMonthsAreMentioned() {
        val today = d("2026-12-31"); val paid = plan.copy(pay = ShiftPay(wage = 2000))
        assertTrue(plan.copy(target = 7200).rewritesPast(plan, today)); assertTrue(plan.copy(cycle = listOf("F")).rewritesPast(plan, today))
        assertTrue(plan.copy(types = listOf(early.copy(end = "15:00"), late, free)).rewritesPast(plan, today)); assertTrue(paid.copy(pay = ShiftPay(wage = 2200)).rewritesPast(paid, today))
        assertFalse(paid.rewritesPast(plan, today)); assertFalse(plan.copy(name = "Neu", remind = true).rewritesPast(plan, today))
        assertFalse(plan.copy(types = plan.types.map { it.copy(name = it.name + "!", color = 0xFF000000) } + early.copy(id = "N")).rewritesPast(plan, today))
        assertFalse(paid.copy(pay = paid.pay.copy(raises = listOf(ShiftRaise("2027-01-01", 2200)))).rewritesPast(paid, today))
        val phase = ShiftBreak("Regie", "2027-01-04", 3, ShiftEvery.MONTHS, 21, List(7) { "X" }); val past = phase.copy(first = "2026-11-30")
        assertFalse(plan.copy(breaks = listOf(phase)).rewritesPast(plan, today)); assertTrue(plan.copy(breaks = listOf(past)).rewritesPast(plan, today))
        assertFalse(plan.copy(breaks = listOf(past.copy(name = "Neu"))).rewritesPast(plan.copy(breaks = listOf(past)), today)); assertFalse(plan.rewritesPast(plan.copy(types = plan.types + early.copy(id = "N")), today))
        val raised = paid.copy(pay = paid.pay.copy(raises = listOf(ShiftRaise("2026-03-01", 2200))))
        assertTrue(paid.rewritesPast(raised, today)); assertTrue(raised.rewritesPast(paid, today)); assertFalse(paid.copy(pay = paid.pay.copy(banked = true)).rewritesPast(paid, today))
        assertFalse(plan.copy(target = 7200, from = "2026-12-28").rewritesPast(plan.copy(from = "2026-12-28"), today))
        assertFalse(plan.copy(target = 7200, from = "2027-01-01").rewritesPast(plan.copy(from = "2027-01-01"), today))
    }

    @Test fun missingHolidaysAreNoticedPerYear() {
        val paid = plan.copy(pay = ShiftPay(wage = 2000, holiday = 10000)); val known = setOf(d("2026-12-25"))
        assertTrue(ShiftWork.holidayGap(paid, d("2026-12-01"), d("2026-12-31"), emptySet())); assertFalse(ShiftWork.holidayGap(paid, d("2026-12-01"), d("2026-12-31"), known))
        assertTrue(ShiftWork.holidayGap(paid, d("2026-12-15"), d("2027-01-14"), known)); assertFalse(ShiftWork.holidayGap(paid, d("2026-01-01"), d("2026-10-31"), emptySet()))
        val night = paid.copy(types = listOf(early.copy(start = "22:00", end = "06:00")), cycle = listOf("F")); assertTrue(ShiftWork.holidayGap(night, d("2026-12-01"), d("2026-12-31"), known)); assertFalse(ShiftWork.holidayGap(night, d("2026-12-01"), d("2026-12-30"), known))
        val long = paid.copy(cycle = listOf("S")); assertFalse(ShiftWork.holidayGap(long, d("2026-12-01"), d("2026-12-31"), known)); assertTrue(ShiftWork.holidayGap(long.withRecord(d("2026-12-31"), ShiftRecord("14:00", "02:00", 0)), d("2026-12-01"), d("2026-12-31"), known))
        assertFalse(ShiftWork.holidayGap(night.withRecord(d("2026-12-31"), ShiftRecord("22:00", "23:30", 0)), d("2026-12-01"), d("2026-12-31"), known))
        assertFalse(ShiftWork.holidayGap(paid.copy(end = "2026-12-31"), d("2026-12-15"), d("2027-01-14"), known)); assertFalse(ShiftWork.holidayGap(plan, d("2026-12-01"), d("2026-12-31"), emptySet()))
    }

    @Test fun overtimePaidOutInEarlierMonthsIsExplainedLater() {
        val worked = plan.copy(cycle = listOf("F")).withRecord(d("2026-11-10"), ShiftRecord("06:00", "18:00", 0)); val month = YearMonth.of(2026, 12)
        val open = ShiftWork.account(worked, month, emptySet()); val paid = ShiftWork.account(worked.copy(pay = ShiftPay(wage = 2000)), month, emptySet())
        assertFalse(open.paidOut); assertTrue(paid.paidOut); assertTrue(open.balance!! > paid.balance!!)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class AuditRound19TrashTest {
    private lateinit var db: CalendarDatabase
    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    private val start = Instant.parse("2026-12-31T10:00:00Z").toEpochMilli()
    @Before fun setup() { db = CalendarDatabase.memoryBuilder(context).build() }
    @After fun close() { db.close(); context.getSharedPreferences("trash-clock", 0).edit().clear().commit() }
    private fun count() = runBlocking { db.trash().all().size }

    private var up = 1_000L; private var boot = 1; private var days = 30
    private val clocked get() = TrashRepository(db, { days }, TrashClock(context, { up }, { boot }))
    private suspend fun drop(at: Long) = clocked.note(db.notes().insert(CalendarNote(title = "Bilder")), at)

    @Test fun aClockSetForwardAgesNothing() = runBlocking {
        clocked.purge(start); drop(start)
        up += 60_000; assertEquals(0, clocked.expiring(7, start + 46 * Trash.DAY)); days = 60; clocked.purge(start + 46 * Trash.DAY); days = 30; assertEquals(1, count())
        up += 60_000; drop(start + 46 * Trash.DAY); up += 5 * Trash.DAY; clocked.purge(start + 51 * Trash.DAY); assertEquals(2, count())
        clocked.purge(start + 5 * Trash.DAY); assertEquals(2, count()); assertTrue(db.trash().all().all { it.deletedAt in start - 180_000..start + 180_000 })
        up += 24 * Trash.DAY; clocked.purge(start + 29 * Trash.DAY); assertEquals(2, count()); up += 2 * Trash.DAY; clocked.purge(start + 31 * Trash.DAY); assertEquals(0, count())
    }

    @Test fun deletingWithAClockSetBackKeepsTheFullTime() = runBlocking {
        clocked.purge(start); up = 5_000; boot = 2; drop(start - 60 * Trash.DAY); assertEquals(1, count())
        up += 60_000; clocked.purge(start); up += 25 * 3_600_000L; clocked.purge(start + 25 * 3_600_000L); assertEquals(1, count())
        up += 29 * Trash.DAY; clocked.purge(start + 30 * Trash.DAY + 7_200_000L); assertEquals(0, count())
    }

    @Test fun aFailedDeleteAfterAClockJumpLosesNothing() = runBlocking {
        clocked.purge(start); drop(start); up += 60_000; val later = start + 46 * Trash.DAY
        val huge = db.events().insert(Event(title = "Groß", start = "2027-01-12T09:00", end = "2027-01-12T10:00"))
        assertTrue(runCatching { db.withTransaction { clocked.event(huge, later); error("Abbruch") } }.isFailure); assertEquals(1, count()); assertNotNull(db.events().find(huge))
        clocked.purge(later); assertEquals(1, count())
        up += 60_000; db.withTransaction { clocked.purge(later + 60 * Trash.DAY) }; assertEquals(1, count())
        clocked.align(later + 60 * Trash.DAY); clocked.purge(later + 60 * Trash.DAY); assertEquals(1, count())
        up += 31 * Trash.DAY; clocked.purge(later + 91 * Trash.DAY); assertEquals(0, count())
    }

    @Test fun aPhoneSwitchedOffStillEmptiesTheTrash() = runBlocking {
        up = 3_600_000; clocked.purge(start); drop(start); boot = 2; up = 3_660_000; clocked.purge(start + 40 * Trash.DAY); assertEquals(0, count())
    }

    @Test fun entriesFromTheFutureExpireNormally() = runBlocking {
        val trash = TrashRepository(db, { days })
        trash.note(db.notes().insert(CalendarNote(title = "Zukunft")), start + 3650 * Trash.DAY)
        assertEquals(1, trash.expiring(0, start)); trash.purge(start); assertEquals(1, count())
        trash.purge(start + 30 * Trash.DAY); assertEquals(0, count())
        trash.note(db.notes().insert(CalendarNote(title = "Zukunft")), start + 3650 * Trash.DAY); days = 0; trash.purge(start); assertEquals(0, count())
    }

    @Test fun deletingACalendarMovesItsTrashToo() = runBlocking {
        db.calendars().all().ifEmpty { UserCalendar.defaults().forEach { db.calendars().insert(it) } }
        val event = Event(title = "Schicht", start = "2027-01-12T09:00", end = "2027-01-12T10:00", repeat = Repeat.WEEKLY, calendarId = 2)
        val id = db.events().insert(event); db.exceptions().save(EventException(id, "2027-01-19T09:00", event.copy(id = id, title = "Später", repeat = Repeat.NONE), 2))
        val note = db.notes().insert(CalendarNote(title = "Notiz", calendarId = 2)); val task = db.tasks().insert(CalendarTask(title = "Aufgabe", calendarId = 2)); val other = db.tasks().insert(CalendarTask(title = "Privat", calendarId = 1))
        val trash = TrashRepository(db); trash.all(listOf(TrashKind.EVENT to id, TrashKind.NOTE to note, TrashKind.TASK to task, TrashKind.TASK to other))
        CalendarRepository(db).removeAndMove(2, 3); trash.restoreAll(db.trash().all().map { it.id })
        assertEquals(3L, db.events().all().single().calendarId); assertEquals(3L, db.exceptions().all().single().replacement!!.calendarId)
        assertEquals(3L, db.notes().all().single().calendarId); assertEquals(mapOf("Aufgabe" to 3L, "Privat" to 1L), db.tasks().all().associate { it.title to it.calendarId })
    }

    @Test fun entriesPushedOutByTheSizeLimitAreCounted() = runBlocking {
        val trash = TrashRepository(db, { Trash.FOREVER }); val mb = 1024L * 1024
        suspend fun put(title: String, bytes: Long, at: Long): Int { val id = db.events().insert(Event(title = title, start = "2027-01-12T09:00", end = "2027-01-12T10:00")); db.integrations().attach(EventAttachment(java.util.UUID.randomUUID().toString(), id, "a.pdf", "application/pdf", bytes)); return trash.event(id, at) }
        assertEquals(0, put("A", 60 * mb, start)); assertEquals(1, put("B", 50 * mb, start + 1)); assertEquals("B", db.trash().all().single().title)
    }

    @Test fun anEntryTooLargeForTheTrashIsNotDeletedSilently() = runBlocking {
        val random = java.util.Random(4); fun text() = String(CharArray(10_000) { (0x4E00 + random.nextInt(20_000)).toChar() })
        val event = Event(title = "Riesig", start = "2020-01-01T09:00", end = "2020-01-01T10:00", repeat = Repeat.DAILY); val id = db.events().insert(event)
        (0L until 90).forEach { db.exceptions().save(EventException(id, LocalDateTime.parse("2020-01-01T09:00").plusDays(it).toString(), event.copy(id = id, repeat = Repeat.NONE, notes = text()))) }
        val problem = runCatching { TrashRepository(db).event(id) }.exceptionOrNull()
        assertTrue("$problem", problem is IllegalArgumentException && problem.message!!.contains("zu groß")); assertNotNull(db.events().find(id)); assertEquals(0, count())
        TrashRepository(db, { 0 }).event(id); assertNull(db.events().find(id))
    }

    @Test fun undoAfterACategoryWasCreatedAgainUsesTheNewOne() = runBlocking {
        val repository = CategoryRepository(db); repository.save(EventCategory(name = "Sport", color = 0xFF00AA00)); val old = db.categories().all().single().id
        val id = db.events().insert(Event(title = "Lauf", start = "2027-01-12T09:00", end = "2027-01-12T10:00", categoryId = old))
        val removed = repository.remove(old)!!; assertNull(db.events().find(id)!!.categoryId)
        repository.save(EventCategory(name = "sport", color = 0xFF0000AA)); repository.bringBack(removed)
        assertEquals(db.categories().all().single().id, db.events().find(id)!!.categoryId)
    }

    @Test fun restoringKeepsTheColourOfAnUnusedDefaultCalendar() = runBlocking {
        db.calendars().all().ifEmpty { UserCalendar.defaults().forEach { db.calendars().insert(it) } }
        val mine = db.calendars().all().first { it.defaultCategory != null }; val backup = CalendarBackup(listOf(mine.copy(color = 0xFF123456)), emptyList())
        CalendarRepository(db).import(backup); assertEquals(0xFF123456, db.calendars().find(mine.id)!!.color)
        CalendarRepository(db).import(backup.copy(calendars = listOf(mine.copy(color = 0xFF654321)))); assertEquals(0xFF123456, db.calendars().find(mine.id)!!.color)
    }

    @Test fun aTaskFileOfTheRestoredBackupIsRecognised() {
        val task = CalendarTask(id = 5, title = "Reifen"); val known = TaskOrigin("fremd", 7, "x")
        assertEquals(listOf(known, TaskOrigin("alt-5@luma.calendar", 5, "")), TaskExchange.origins(listOf(task, task.copy(id = 7)), listOf(known), "alt"))
        assertEquals(listOf(known), TaskExchange.origins(listOf(task), listOf(known), null))
    }

    @Test fun attachmentsThatNoLongerFitAreReportedWhenASeriesIsSplit() = runBlocking {
        val store = AttachmentStore(context, db); val event = Event(title = "Yoga", start = "2026-10-01T09:00", end = "2026-10-01T10:00", repeat = Repeat.WEEKLY).let { it.copy(id = EventRepository(db).save(it)) }
        val file = java.util.UUID.randomUUID().toString(); store.file(file).writeText("agenda"); db.integrations().attach(EventAttachment(file, event.id, "agenda.txt", "text/plain", 6))
        val other = db.events().insert(event.copy(id = 0)); db.integrations().attach(EventAttachment(java.util.UUID.randomUUID().toString(), other, "voll.pdf", "application/pdf", AttachmentStore.MAX_TOTAL - 8))
        var skipped = 0; val id = store.saveFuture(event, "2026-10-08T09:00", event.futureDraft("2026-10-08T09:00").copy(title = "Neu")) { skipped = it }
        assertEquals(1, skipped); assertEquals(0, db.integrations().attachments().count { it.eventId == id })
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class AuditRound19BackupTest {
    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    private val prefs get() = context.getSharedPreferences("auto-backup", 0)
    private fun provider(kind: () -> FolderProvider = ::FolderProvider): FolderProvider {
        val folder = File(context.cacheDir, "folder-${System.nanoTime()}").apply { mkdirs() }; val provider = kind().apply { dir = folder }
        provider.attachInfo(context, android.content.pm.ProviderInfo().apply { authority = "test.folder"; exported = true; grantUriPermissions = true; readPermission = android.Manifest.permission.MANAGE_DOCUMENTS; writePermission = android.Manifest.permission.MANAGE_DOCUMENTS })
        org.robolectric.shadows.ShadowContentResolver.registerProviderInternal("test.folder", provider)
        prefs.edit().putString("folder", android.provider.DocumentsContract.buildTreeDocumentUri("test.folder", "root").toString()).commit()
        return provider
    }

    @Test fun holidaysAreLoadedFromTheYearThePlanBegins() {
        val folder = File(context.filesDir, "holidays"); folder.deleteRecursively()
        try {
            val store = HolidayStore(context) { url -> """[{"date":"${url.substringAfter("Holidays/AT/").take(4)}-01-01","name":"New Year's Day","countryCode":"AT","nationalHoliday":true,"subdivisionCodes":null,"holidayTypes":["Public"]}]""" }
            assertEquals(listOf(2026, 2027), store.due("AT", 2026)); assertEquals(listOf(2023, 2024, 2025, 2026, 2027), store.due("AT", 2026, since = 2023))
            store.fetch("AT", 2024); store.fetch("AT", 2026); assertEquals(listOf(2023, 2025, 2027), store.due("AT", 2026, since = 2023))
            assertEquals(listOf(2023, 2025, 2026, 2027), store.due("AT", 2026, System.currentTimeMillis() + 400L * 86_400_000, since = 2023))
        } finally { folder.deleteRecursively() }
    }

    @Test fun anIncompleteBackupNeverReplacesTheLastCompleteOne() = runBlocking {
        val provider = provider(); val db = CalendarDatabase.get(context)
        AutoBackup.run(context); assertFalse(AutoBackup.incomplete(context)); val today = provider.files.keys.single(); val whole = "Gimbo-Kalender-auto-${LocalDate.now().minusDays(7)}.zip"
        provider.renameDocument(today, whole); prefs.edit().putString("written", whole).putString("whole", whole).putStringSet("mine", setOf(whole)).commit()
        val id = db.events().insert(Event(title = "Plan", start = "2027-01-12T09:00", end = "2027-01-12T10:00")); db.integrations().attach(EventAttachment(java.util.UUID.randomUUID().toString(), id, "weg.pdf", "application/pdf", 6))
        try {
            AutoBackup.run(context); AutoBackup.run(context)
            assertTrue(AutoBackup.incomplete(context)); assertTrue(whole in provider.files.keys); assertEquals(2, provider.files.size)
        } finally { db.events().delete(id) }
        AutoBackup.run(context); assertFalse(AutoBackup.incomplete(context)); assertEquals(today, prefs.getString("whole", null))
    }

    @Test fun twoBackupsAtTheSameTimeLeaveOneFile() = runBlocking {
        val provider = provider { object : FolderProvider() {
            override fun createDocument(parentDocumentId: String, mimeType: String, displayName: String): String = synchronized(this) {
                super.createDocument(parentDocumentId, mimeType, generateSequence(0) { it + 1 }.map { if (it == 0) displayName else displayName.replace(".", " ($it).") }.first { it !in files }).also { Thread.sleep(200) }
            }
        } }
        List(2) { launch(Dispatchers.IO) { AutoBackup.run(context) } }.joinAll()
        assertEquals(1, provider.files.size); assertEquals(provider.files.keys.toSet(), prefs.getStringSet("mine", null))
    }

    @Test fun aFirstIncompleteBackupPromisesNoCompleteOne() = runBlocking {
        val provider = provider(); val db = CalendarDatabase.get(context)
        val id = db.events().insert(Event(title = "Plan", start = "2027-01-12T09:00", end = "2027-01-12T10:00")); db.integrations().attach(EventAttachment(java.util.UUID.randomUUID().toString(), id, "weg.pdf", "application/pdf", 6))
        try {
            AutoBackup.run(context); assertTrue(AutoBackup.incomplete(context)); assertFalse(AutoBackup.guarded(context)); AutoBackup.run(context); assertFalse(AutoBackup.guarded(context))
            prefs.edit().putString("whole", "geloescht.zip").commit(); AutoBackup.run(context); assertFalse(AutoBackup.guarded(context)); assertEquals(1, provider.files.size)
        } finally { db.events().delete(id) }
    }

    @Test fun aFailureNamesTheRightReason() {
        provider(); assertTrue(AutoBackup.reachable(context))
        AutoBackup.markFailed(context, folderLost = false); assertTrue(AutoBackup.problem(context).contains("Platz"))
        AutoBackup.markFailed(context); assertTrue(AutoBackup.problem(context).contains("Ordner neu"))
        prefs.edit().putString("folder", android.provider.DocumentsContract.buildTreeDocumentUri("test.gone", "root").toString()).commit(); assertFalse(AutoBackup.reachable(context))
    }

    @Test fun aFailedManualSaveRemovesOnlyItsOwnEmptyFile() {
        val provider = provider(); val resolver = context.contentResolver; val tree = AutoBackup.folder(context)!!
        fun uri(name: String) = android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, provider.createDocument("root", "application/zip", name))
        val fresh = uri("neu.zip"); val problem = runCatching { resolver.saving(fresh) { throw java.io.IOException("ENOSPC") } }.exceptionOrNull()
        assertEquals(SAVE_FAILED, problem!!.message); assertTrue(provider.files.isEmpty())
        val old = uri("alt.zip"); provider.files.getValue("alt.zip").writeText("voll")
        assertTrue(runCatching { resolver.saving(old) { error("x") } }.isFailure); assertEquals("voll", provider.files.getValue("alt.zip").readText())
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class AuditRound19ReminderTest {
    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    private val db get() = CalendarDatabase.get(context)
    private val zone = java.util.TimeZone.getDefault()
    private val manager get() = context.getSystemService(NotificationManager::class.java)
    private val alarms get() = Shadows.shadowOf(context.getSystemService(AlarmManager::class.java)).scheduledAlarms
    private fun allow(on: Boolean) = Shadows.shadowOf(context).let { if (on) it.grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS) else it.denyPermissions(android.Manifest.permission.POST_NOTIFICATIONS) }
    @Before fun prepare() { clean(); allow(true) }
    @After fun clean() = runBlocking {
        java.util.TimeZone.setDefault(zone); db.events().all().forEach { db.events().delete(it.id) }; db.tasks().all().forEach { db.tasks().delete(it.id) }
        TaskSnoozes.retain(context, emptySet()); manager.cancelAll(); context.getSharedPreferences("event-alarm-state", Context.MODE_PRIVATE).edit().remove("snoozes").commit(); Unit
    }
    private fun event(start: LocalDateTime, repeat: Repeat = Repeat.NONE) = runBlocking { Event(title = "Arzt", start = start.toString(), end = start.plusHours(1).toString(), reminderMinutes = 10, repeat = repeat).checked().let { it.copy(id = db.events().insert(it)) } }
    private val now get() = LocalDateTime.now().withSecond(0).withNano(0)

    @Test fun aDailySeriesIsRememberedForSeveralDays() = runBlocking {
        val event = event(now.minusDays(1).plusHours(1), Repeat.DAILY); ReminderScheduler.rebuild(context)
        val latest = ReminderLedger.armed(context).filter { "|event|${event.id}|" in it }.maxOf { it.substringBefore('|').toLong() }
        assertTrue(latest > System.currentTimeMillis() + 3 * 86_400_000L)
    }

    @Test fun aNewProcessSetsEveryAlarmAgain() = runBlocking {
        event(now.plusDays(1)); ReminderScheduler.rebuild(context); val count = alarms.size; assertTrue(count > 0)
        alarms.toList().forEach { context.getSystemService(AlarmManager::class.java).cancel(it.operation!!) }; assertEquals(0, alarms.size)
        ReminderScheduler.settled = false; ReminderScheduler.rebuild(context); assertEquals(count, alarms.size)
    }

    @Test fun snoozesSurviveAClockSetForwardForADay() = runBlocking {
        val event = event(now.plusHours(3)); val start = LocalDateTime.parse(event.start).atZone(ZoneId.systemDefault()).toInstant(); val prefs = context.getSharedPreferences("event-alarm-state", Context.MODE_PRIVATE)
        fun store(fire: Long) = prefs.edit().putString("snoozes", JSONArray().put(JSONObject().put("id", event.id).put("minutes", 10).put("start", start.toEpochMilli()).put("key", "x").put("original", start.minusSeconds(600).toEpochMilli()).put("fireAt", fire).put("day", "")).toString()).commit()
        fun stored() = JSONArray(prefs.getString("snoozes", "[]")).length()
        store(System.currentTimeMillis() - 86_400_000L); ReminderScheduler.rebuild(context); assertEquals(1, stored())
        store(System.currentTimeMillis() - 5 * 86_400_000L); ReminderScheduler.rebuild(context); assertEquals(0, stored())
        val task = CalendarTask(title = "Müll", due = LocalDate.now().toString(), reminderTime = "00:00").let { it.copy(id = db.tasks().insert(it)) }
        val fire = System.currentTimeMillis() - 86_400_000L; TaskSnoozes.put(context, TaskSnoozes.Entry(task.id, task.due!!, 0, fire, "00:00")); ExtraReminderScheduler.rebuild(context)
        assertEquals(fire, TaskSnoozes.get(context, task.id)?.fireAt)
    }

    @Test fun aReminderWithBlockedNotificationsIsNotUsedUp() = runBlocking {
        val event = event(now.plusMinutes(5)); val start = LocalDateTime.parse(event.start).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val task = CalendarTask(title = "Müll", due = LocalDate.now().toString(), reminderTime = "00:00").let { it.copy(id = db.tasks().insert(it)) }
        suspend fun ring() { ReminderScheduler.notify(context, event.id, start, offset = 10); ExtraReminderScheduler.notify(context, "task", task.id, ExtraReminderScheduler.taskTime(task)!!, null) }
        allow(false); ring(); assertEquals(0, manager.activeNotifications.size); assertTrue(ReminderLedger.delivered(context).none { "|event|${event.id}|" in it || "|task|${task.id}|" in it })
        allow(true); ring(); assertEquals(setOf(event.id.toString(), ExtraReminderScheduler.identity("task", task.id)), manager.activeNotifications.map { it.tag }.toSet())
    }

    @Test fun aTaskReminderJustBeforeMidnightStillComesAfterIt() = runBlocking {
        val minute = Instant.now().atZone(ZoneOffset.UTC).toLocalTime().toSecondOfDay() / 60; val offset = Math.floorMod(10 - minute, 1440).let { if (it > 840) it - 1440 else it }
        java.util.TimeZone.setDefault(java.util.SimpleTimeZone(offset * 60_000, "GMT" + (if (offset < 0) "-" else "+") + "%02d:%02d".format(kotlin.math.abs(offset) / 60, kotlin.math.abs(offset) % 60)))
        val task = CalendarTask(title = "Müll", due = LocalDate.now().minusDays(1).toString(), reminderTime = "23:55").let { it.copy(id = db.tasks().insert(it)) }
        ExtraReminderScheduler.notify(context, "task", task.id, ExtraReminderScheduler.taskTime(task)!!, null)
        assertEquals(ExtraReminderScheduler.identity("task", task.id), manager.activeNotifications.single().tag)
    }
}

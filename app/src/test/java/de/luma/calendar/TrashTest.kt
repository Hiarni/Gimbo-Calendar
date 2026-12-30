package de.luma.calendar

import android.app.Application
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import de.luma.calendar.data.*
import de.luma.calendar.integrations.*
import de.luma.calendar.model.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class TrashTest {
    private lateinit var db: CalendarDatabase
    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    private val trash get() = TrashRepository(db)
    private val folder get() = File(context.filesDir, "attachments").apply { mkdirs() }
    @Before fun setup() { db = CalendarDatabase.memoryBuilder(context).build() }
    @After fun close() { db.close(); folder.deleteRecursively(); NoteImages.staging(context).deleteRecursively() }

    private fun picture(width: Int = 40, height: Int = 20) = NoteImages.stage(context, Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { setHasAlpha(false) })
    private fun entry() = runBlocking { db.trash().all().single() }

    @Test fun anEventComesBackWithSeriesChangesTravelAndAttachments() = runBlocking {
        val event = Event(title = "Müll", start = "2027-01-12T09:00", end = "2027-01-12T10:00", repeat = Repeat.WEEKLY, reminderMinutes = 10)
        val id = db.events().insert(event)
        db.exceptions().save(EventException(id, "2027-01-19T09:00", null))
        db.exceptions().save(EventException(id, "2027-01-26T09:00", event.copy(id = id, title = "Papier", repeat = Repeat.NONE)))
        db.integrations().travel(TravelPlan(id, 20, 5))
        val file = java.util.UUID.randomUUID().toString(); File(folder, file).writeBytes(ByteArray(6))
        db.integrations().attach(EventAttachment(file, id, "plan.pdf", "application/pdf", 6))
        val before = db.exceptions().forEvent(id)
        trash.event(id)
        assertNull(db.events().find(id)); assertEquals("Müll", entry().title); assertEquals(6L, entry().bytes)
        AttachmentStore(context, db).collectGarbage()
        assertTrue("files of trashed events stay", File(folder, file).isFile)
        trash.restore(entry().id)
        assertEquals(event.copy(id = id), db.events().find(id)); assertEquals(before.toSet(), db.exceptions().forEvent(id).toSet())
        assertEquals(TravelPlan(id, 20, 5), db.integrations().travel().single()); assertEquals(file, db.integrations().attachments().single().fileId)
        assertTrue(db.trash().all().isEmpty())
    }

    @Test fun aTakenNumberAndAMissingCalendarStillRestore() = runBlocking {
        val calendar = db.calendars().insert(UserCalendar(name = "Verein", color = 0xFF4C8BF5))
        val note = db.notes().insert(CalendarNote(title = "Alt", calendarId = calendar)); trash.note(note)
        db.calendars().delete(calendar)
        db.notes().insert(CalendarNote(id = note, title = "Neu"))
        trash.restore(entry().id)
        assertEquals(setOf("Alt", "Neu"), db.notes().all().map { it.title }.toSet())
        assertTrue(db.notes().all().all { db.calendars().find(it.calendarId) != null })
    }

    @Test fun aTaskKeepsItsOriginSoAnImportDoesNotDoubleIt() = runBlocking {
        val id = db.tasks().insert(CalendarTask(title = "Reifen", steps = listOf(NoteItem("a", "Termin", true), NoteItem("b", "Zahlen"))))
        db.integrations().origin(TaskOrigin("uid-1", id, "base"))
        val task = db.tasks().find(id)
        trash.task(id); assertNull(db.integrations().origin("uid-1"))
        trash.undo(TrashKind.TASK, id)
        assertEquals(task, db.tasks().find(id)); assertEquals(id, db.integrations().origin("uid-1")!!.taskId); assertTrue(db.trash().all().isEmpty())
    }

    @Test fun entriesLeaveAfterThirtyDaysAndTheirFilesWithThem() = runBlocking {
        val image = picture(); val store = AttachmentStore(context, db)
        val id = store.saveNote(CalendarNote(title = "Bild", images = listOf(image)))
        assertTrue(File(folder, image.id).isFile); assertFalse(File(NoteImages.staging(context), image.id).exists())
        val start = 1_800_000_000_000L
        trash.note(id, start)
        assertEquals(30, entry().daysLeft(now = start)); assertEquals(1, entry().daysLeft(now = start + 30 * Trash.DAY - 1))
        trash.purge(start + 30 * Trash.DAY - 1); assertEquals(1, db.trash().all().size)
        trash.purge(start + 30 * Trash.DAY); assertTrue(db.trash().all().isEmpty())
        store.collectGarbage(); assertFalse(File(folder, image.id).exists())
    }

    @Test fun theChosenTimeDecidesHowLongThingsStay() = runBlocking {
        var days = 7; val own = TrashRepository(db, { days }); val start = 1_800_000_000_000L
        suspend fun task(title: String) = db.tasks().insert(CalendarTask(title = title))
        own.task(task("Woche"), start)
        assertEquals(7, entry().daysLeft(7, start)); assertNull(entry().daysLeft(Trash.FOREVER, start))
        own.purge(start + 7 * Trash.DAY - 1); assertEquals(1, db.trash().all().size)
        assertEquals(0, own.expiring(7, start + 6 * Trash.DAY)); assertEquals(1, own.expiring(3, start + 6 * Trash.DAY)); assertEquals(1, own.expiring(0, start))
        days = Trash.FOREVER; own.purge(start + 4000 * Trash.DAY); assertEquals(1, db.trash().all().size)
        days = 0; val gone = task("Sofort"); own.task(gone, start)
        assertNull(db.tasks().find(gone)); assertTrue(db.trash().all().isEmpty())
        assertTrue(runCatching { own.undo(TrashKind.TASK, gone) }.isFailure)
    }
    @Test fun moreThanTwoThousandTasksComeBackCompletely() = runBlocking {
        val ids = (1..2100).map { db.tasks().insert(CalendarTask(title = "T$it", completed = true)) }.map { TrashKind.TASK to it }
        trash.all(ids); assertEquals(0, db.tasks().count()); assertEquals(2100, db.trash().all().size); trash.undoAll(ids); assertEquals(2100, db.tasks().count())
    }
    @Test fun manyAtOnceGoAndComeBackTogether() = runBlocking {
        val tasks = (1..5).map { db.tasks().insert(CalendarTask(title = "Aufgabe $it")) }; val note = db.notes().insert(CalendarNote(title = "Notiz", size = NoteSize.WIDE))
        val before = db.tasks().all(); val items = tasks.map { TrashKind.TASK to it } + (TrashKind.NOTE to note)
        trash.all(items); assertTrue(db.tasks().all().isEmpty()); assertEquals(6, db.trash().all().size)
        trash.undoAll(items); assertEquals(before, db.tasks().all()); assertEquals(NoteSize.WIDE, db.notes().find(note)!!.size); assertTrue(db.trash().all().isEmpty())
        trash.all(items); trash.remove(db.trash().all().filter { it.kind == TrashKind.TASK }.map { it.id }); assertEquals("Notiz", entry().title)
        trash.restoreAll(listOf(entry().id)); assertEquals(1, db.notes().all().size)
    }
    @Test fun noteSizesSurviveBackupsAndOldOnesReadAsMedium() = runBlocking {
        val note = CalendarNote(id = 3, title = "Groß", size = NoteSize.LARGE)
        assertEquals(note, NoteCodec.read(NoteCodec.json(note)))
        assertEquals(NoteSize.MEDIUM, NoteCodec.read(NoteCodec.json(note).apply { remove("size") }).size)
        assertEquals(NoteSize.MEDIUM, NoteCodec.read(NoteCodec.json(note).put("size", "RIESIG")).size)
        val id = db.notes().insert(note.copy(id = 0)); val first = db.notes().find(id)!!
        val notes = NoteRepository(db); notes.change(listOf(id)) { it.copy(size = NoteSize.SMALL, pinned = true) }.also { changed -> assertEquals(listOf(first to first.copy(size = NoteSize.SMALL, pinned = true)), changed) }
        assertEquals(first.copy(size = NoteSize.SMALL, pinned = true), db.notes().find(id))
        notes.save(first.copy(title = "Neu"), first); assertEquals(NoteSize.SMALL, db.notes().find(id)!!.size)
        notes.revert(listOf(first to first.copy(size = NoteSize.SMALL, pinned = true))); assertEquals(NoteSize.LARGE, db.notes().find(id)!!.size); assertEquals("Neu", db.notes().find(id)!!.title)
        val coloured = notes.change(listOf(id)) { it.copy(color = 0xFF112233) }; val pinned = db.notes().find(id)!!.pinned; notes.pin(id); notes.revert(coloured)
        assertEquals(coloured.single().first.color, db.notes().find(id)!!.color); assertEquals(!pinned, db.notes().find(id)!!.pinned)
    }
    @Test fun onlyEntriesWithFilesLeaveForSpace() = runBlocking {
        val mb = 1024L * 1024; val start = 1_800_000_000_000L
        suspend fun put(title: String, bytes: Long, at: Long) { trash.note(db.notes().insert(CalendarNote(title = title, images = if (bytes == 0L) emptyList() else listOf(NoteImage(java.util.UUID.randomUUID().toString(), "image/png", bytes, 4, 4)))), at) }
        put("Text", 0, start); put("Klein", 30 * mb, start + 1); put("Mittel", 50 * mb, start + 2); put("Neu", 60 * mb, start + 3)
        trash.purge(start + 4)
        assertEquals(setOf("Text", "Klein", "Neu"), db.trash().all().map { it.title }.toSet())
        put("Voll", 10 * mb, start + 5); trash.purge(start + 6)
        assertEquals(setOf("Text", "Klein", "Neu", "Voll"), db.trash().all().map { it.title }.toSet())
    }

    @Test fun aLockedNoteShowsOnlyItsTitleInTheTrash() = runBlocking {
        val id = db.notes().insert(CalendarNote(body = "geheime PIN", locked = true)); trash.note(id)
        assertEquals("", entry().title)
        trash.restore(entry().id); assertEquals("geheime PIN", db.notes().find(id)!!.body)
    }

    @Test fun tooManyPicturesInTotalAreRefusedAndLeaveNothingBehind() = runBlocking {
        val event = db.events().insert(Event(title = "Voll", start = "2027-01-12T09:00", end = "2027-01-12T10:00"))
        db.integrations().attach(EventAttachment(java.util.UUID.randomUUID().toString(), event, "a.pdf", "application/pdf", AttachmentStore.MAX_TOTAL))
        val image = picture()
        assertTrue(runCatching { AttachmentStore(context, db).saveNote(CalendarNote(title = "x", images = listOf(image))) }.isFailure)
        assertFalse(File(folder, image.id).exists()); assertTrue(File(NoteImages.staging(context), image.id).isFile); assertTrue(db.notes().all().isEmpty())
    }

    @Test fun zipBackupsCarryNotePicturesAndJsonBackupsLeaveThemOut() = runBlocking {
        val image = picture(); val store = AttachmentStore(context, db)
        store.saveNote(CalendarNote(title = "Rezept", locked = true, images = listOf(image)))
        db.tasks().insert(CalendarTask(title = "Umzug", steps = listOf(NoteItem("a", "Kisten"))))
        val out = ByteArrayOutputStream(); assertEquals(0, AttachmentArchive.write(context, out, db))
        val target = File(context.cacheDir, "restore-${java.util.UUID.randomUUID()}")
        val read = AttachmentArchive.read(ByteArrayInputStream(out.toByteArray()), target)
        assertEquals(1, read.images.size)
        val bytes = File(folder, image.id).readBytes()
        db.notes().clearAll(); db.tasks().all().forEach { db.tasks().delete(it.id) }
        try { assertEquals(0, store.restore(read).second) } finally { read.discard() }
        val note = db.notes().all().single()
        assertTrue(note.locked); assertNotEquals(image.id, note.images.single().id); assertArrayEquals(bytes, File(folder, note.images.single().id).readBytes())
        assertEquals("Kisten", db.tasks().all().single().steps.single().text)
        val json = CalendarFiles.readCalendarBackup(db.withJson())
        CalendarRepository(db).import(json)
        assertEquals(listOf(0, 1), db.notes().all().map { it.images.size }.sorted())
    }

    @Test fun picturesAreScaledToFit() {
        assertEquals(1600 to 800, NoteImages.scaled(4000, 2000, 1600)); assertEquals(300 to 200, NoteImages.scaled(300, 200, 1600)); assertEquals(1600 to 1, NoteImages.scaled(100000, 10, 1600))
    }

    private suspend fun NoteDao.clearAll() = all().forEach { delete(it.id) }
    private suspend fun CalendarDatabase.withJson(): String = backupJson(events().all(), emptyList())
}

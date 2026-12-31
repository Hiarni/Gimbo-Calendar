package de.luma.calendar.data

import androidx.room.*
import kotlinx.coroutines.sync.withLock
import de.luma.calendar.model.*
import org.json.JSONObject

@Dao
interface TrashDao {
    @Query("SELECT id, kind, itemId, title, files, bytes, deletedAt FROM trash ORDER BY deletedAt DESC, id DESC") suspend fun all(): List<TrashEntry>
    @Query("SELECT id, kind, itemId, title, files, bytes, deletedAt FROM trash ORDER BY deletedAt DESC, id DESC") fun observe(): kotlinx.coroutines.flow.Flow<List<TrashEntry>>
    @Query("SELECT * FROM trash WHERE id = :id") suspend fun find(id: Long): TrashItem?
    @Query("SELECT id FROM trash WHERE kind = :kind AND itemId = :item ORDER BY deletedAt DESC, id DESC LIMIT 1") suspend fun latest(kind: TrashKind, item: Long): Long?
    @Insert suspend fun insert(value: TrashItem): Long
    @Query("SELECT id FROM trash WHERE kind = :kind") suspend fun ids(kind: TrashKind): List<Long>
    @Query("UPDATE trash SET payload = :payload WHERE id = :id") suspend fun rewrite(id: Long, payload: ByteArray)
    @Query("UPDATE trash SET deletedAt = deletedAt + :by") suspend fun shift(by: Long)
    @Query("UPDATE trash SET deletedAt = :now WHERE deletedAt > :now") suspend fun settle(now: Long)
    @Query("DELETE FROM trash WHERE id = :id") suspend fun delete(id: Long): Int
    @Query("DELETE FROM trash") suspend fun clear(): Int
}

class TrashClock(context: android.content.Context, private val elapsed: () -> Long = android.os.SystemClock::elapsedRealtime,
    private val boots: () -> Int = { android.provider.Settings.Global.getInt(context.contentResolver, android.provider.Settings.Global.BOOT_COUNT, 0) }) {
    private val prefs = context.applicationContext.getSharedPreferences("trash-clock", android.content.Context.MODE_PRIVATE)
    fun jump(now: Long): Long = synchronized(LOCK) {
        val wall = prefs.getLong("wall", 0); val up = prefs.getLong("up", 0); val current = elapsed(); val boot = boots()
        val passed = if (boot == prefs.getInt("boot", 0) && current >= up) current - up else (now - wall).coerceAtLeast(0)
        if (wall == 0L) 0 else (now - wall - passed).takeIf { kotlin.math.abs(it) > TOLERANCE } ?: 0
    }
    fun remember(now: Long) { synchronized(LOCK) { prefs.edit().putLong("wall", now).putLong("up", elapsed()).putInt("boot", boots()).commit() } }
    companion object { private const val TOLERANCE = 3_600_000L; private val LOCK = Any(); internal val turn = kotlinx.coroutines.sync.Mutex() }
}

class TrashRepository(private val db: CalendarDatabase, private val days: () -> Int = { Trash.DAYS }, private val clock: TrashClock? = null) {
    suspend fun align(now: Long = System.currentTimeMillis()) {
        if (db.inTransaction()) return
        TrashClock.turn.withLock {
            val by = clock?.jump(now) ?: 0
            if (by < 0) clock?.remember(now)
            db.withTransaction { if (by != 0L) db.trash().shift(by); db.trash().settle(now) }
            if (by >= 0) clock?.remember(now)
        }
    }
    private suspend fun keep(kind: TrashKind, id: Long, title: String, value: JSONObject, files: List<Pair<String, Long>>, now: Long) {
        if (days() == 0) return
        val payload = Trash.pack(value)
        require(payload.size <= Trash.MAX_PAYLOAD) { "Dieser Eintrag ist zu groß für den Papierkorb. Zum Löschen dort bitte „Sofort löschen“ wählen." }
        db.trash().insert(TrashItem(kind = kind, itemId = id, title = title.take(200), payload = payload, files = files.joinToString(",") { it.first }, bytes = files.sumOf { it.second }, deletedAt = now))
    }
    suspend fun all(items: List<Pair<TrashKind, Long>>, now: Long = System.currentTimeMillis()): Int { align(now); return db.withTransaction {
        items.forEach { (kind, id) -> when (kind) { TrashKind.EVENT -> moveEvent(id, now); TrashKind.NOTE -> moveNote(id, now); TrashKind.TASK -> moveTask(id, now) } }
        purge(now)
    } }
    suspend fun event(id: Long, now: Long = System.currentTimeMillis()) = all(listOf(TrashKind.EVENT to id), now)
    suspend fun note(id: Long, now: Long = System.currentTimeMillis()) = all(listOf(TrashKind.NOTE to id), now)
    suspend fun task(id: Long, now: Long = System.currentTimeMillis()) = all(listOf(TrashKind.TASK to id), now)
    private suspend fun moveEvent(id: Long, now: Long) {
        val event = db.events().find(id) ?: return
        val attachments = db.integrations().attachments().filter { it.eventId == id }
        val value = TrashedEvent(event, db.exceptions().forEvent(id), db.integrations().travel().firstOrNull { it.eventId == id }, attachments)
        keep(TrashKind.EVENT, id, event.title, Trash.event(value), attachments.map { it.fileId to it.bytes }, now)
        db.events().delete(id)
    }
    private suspend fun moveNote(id: Long, now: Long) {
        val note = db.notes().find(id) ?: return
        keep(TrashKind.NOTE, id, note.preview().first, Trash.note(note), note.images.map { it.id to it.bytes }, now)
        db.notes().delete(id)
    }
    private suspend fun moveTask(id: Long, now: Long) {
        val task = db.tasks().find(id) ?: return
        keep(TrashKind.TASK, id, task.title, Trash.task(TrashedTask(task, db.integrations().originOf(id))), emptyList(), now)
        db.tasks().delete(id)
    }

    suspend fun calendar(id: Long): Long = if (db.calendars().find(id) != null && !db.subscriptions().subscribed(id)) id
        else db.calendars().all().firstOrNull { !db.subscriptions().subscribed(it.id) }?.id ?: error("Bitte einen vorhandenen Kalender wählen.")
    suspend fun usable(event: Event) = event.copy(calendarId = calendar(event.calendarId), categoryId = event.categoryId?.takeIf { db.categories().find(it) != null })

    suspend fun restore(id: Long): Unit = db.withTransaction {
        val item = db.trash().find(id) ?: error("Dieser Eintrag ist nicht mehr im Papierkorb.")
        when (item.kind) {
            TrashKind.EVENT -> {
                val value = Trash.readEvent(item.payload)
                db.requireRoom(value.attachments.map { it.bytes })
                val event = usable(value.event).let { if (db.events().find(it.id) == null) it else it.copy(id = 0) }
                val target = db.events().insert(event)
                require(db.exceptions().count() + value.exceptions.size <= 10000) { "Maximal 10.000 Serienausnahmen." }
                value.exceptions.forEach { change -> val replacement = change.replacement?.let { usable(it).copy(id = target) }
                    db.exceptions().save(EventException(target, change.originalStart, replacement)) }
                value.travel?.takeIf { !event.allDay }?.let { db.integrations().travel(it.copy(eventId = target)) }
                value.attachments.forEach { db.integrations().attach(it.copy(eventId = target)) }
            }
            TrashKind.NOTE -> {
                val note = Trash.readNote(item.payload)
                require(db.notes().count() < CalendarNote.MAX_COUNT) { "Maximal 2.000 Notizen." }
                db.requireRoom(note.images.map { it.bytes })
                db.notes().insert(note.copy(id = if (db.notes().find(note.id) == null) note.id else 0, calendarId = calendar(note.calendarId)))
            }
            TrashKind.TASK -> {
                val (task, origin) = Trash.readTask(item.payload)
                require(db.tasks().count() < 10000) { "Maximal 10.000 Aufgaben." }
                val target = db.tasks().insert(task.copy(id = if (db.tasks().find(task.id) == null) task.id else 0, calendarId = calendar(task.calendarId)))
                if (origin != null && db.integrations().origin(origin.uid) == null) db.integrations().origin(origin.copy(taskId = target))
            }
        }
        db.trash().delete(id); Unit
    }
    suspend fun undo(kind: TrashKind, item: Long) { restore(db.trash().latest(kind, item) ?: error("Dieser Eintrag ist nicht mehr im Papierkorb.")) }
    suspend fun undoAll(items: List<Pair<TrashKind, Long>>): Unit = db.withTransaction {
        val found = items.mapNotNull { (kind, id) -> db.trash().latest(kind, id) }
        require(found.isNotEmpty() || items.isEmpty()) { "Dieser Eintrag ist nicht mehr im Papierkorb." }
        found.forEach { restore(it) }
    }
    suspend fun restoreAll(ids: List<Long>): Unit = db.withTransaction { ids.forEach { restore(it) } }
    suspend fun remove(ids: List<Long>): Unit = db.withTransaction { ids.forEach { db.trash().delete(it) } }
    suspend fun remove(id: Long) = remove(listOf(id))
    suspend fun expiring(days: Int, now: Long = System.currentTimeMillis()): Int { align(now); return db.trash().all().count { expired(it, days, now) } }
    private fun expired(item: TrashEntry, days: Int, now: Long) = days == 0 || days < Trash.FOREVER && now - item.deletedAt >= days * Trash.DAY
    suspend fun purge(now: Long = System.currentTimeMillis()): Int { align(now); return db.withTransaction {
        var bytes = 0L; var kept = 0; var displaced = 0; val days = days(); val steady = (clock?.jump(now) ?: 0) == 0L
        db.trash().all().forEachIndexed { index, item ->
            val full = index > 0 && item.bytes > 0 && bytes + item.bytes > MAX_FILES
            val gone = (steady || days == 0) && expired(item, days, now)
            if (gone || kept >= Trash.MAX_COUNT || full) { db.trash().delete(item.id); if (!gone) displaced++ } else { bytes += item.bytes; kept++ }
        }
        displaced
    } }
    companion object {
        const val MAX_FILES = 100L * 1024 * 1024
        fun of(context: android.content.Context) = TrashRepository(CalendarDatabase.get(context), { SettingsStore(context).trashDays() }, TrashClock(context))
    }
}

internal suspend fun CalendarDatabase.storedFiles(): List<Pair<String, Long>> = integrations().attachments().map { it.fileId to it.bytes } + notes().images().flatMap { NotePayloadConverter().readImages(it) }.map { it.id to it.bytes }
internal suspend fun CalendarDatabase.requireRoom(added: List<Long>) {
    if (added.isEmpty()) return
    val stored = storedFiles()
    require(stored.sumOf { it.second } + added.sum() <= de.luma.calendar.integrations.AttachmentStore.MAX_TOTAL && stored.size + added.size <= 10000) { "Anhänge und Bilder: insgesamt höchstens 100 MB." }
}

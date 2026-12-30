package de.luma.calendar.integrations

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import androidx.room.withTransaction
import de.luma.calendar.data.CalendarDatabase
import de.luma.calendar.data.requireRoom
import de.luma.calendar.data.storedFiles
import de.luma.calendar.model.EventAttachment
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.io.InputStream
import java.util.UUID

class AttachmentStore(private val context: Context, private val database: CalendarDatabase = CalendarDatabase.get(context)) {
    val directory = File(context.filesDir, "attachments").apply { mkdirs() }
    suspend fun add(eventId: Long, uri: Uri): EventAttachment = mutex.withLock {
        require(uri.scheme == "content") { "Bitte eine Datei über die Dateiauswahl öffnen." }
        val event = database.events().find(eventId) ?: error("Dieser Termin wurde bereits entfernt.")
        require(!database.subscriptions().subscribed(event.calendarId)) { SUBSCRIBED }
        val resolver = context.contentResolver
        val mime = resolver.getType(uri)?.lowercase(java.util.Locale.ROOT) ?: error("Nicht unterstützter Dateityp.")
        require(mime in TYPES) { "Nur Bilder, PDF und Textdateien sind erlaubt." }
        val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }.orEmpty().take(200).ifBlank { "Attachment" }
        val input = resolver.openInputStream(uri) ?: error("Datei kann nicht geöffnet werden.")
        val bytes = input.use { bounded(it, MAX_FILE) }
        val value = EventAttachment(UUID.randomUUID().toString(), eventId, name, mime, bytes.size.toLong())
        saveCopies(listOf(value to bytes))
        value
    }
    suspend fun createFromShare(event: de.luma.calendar.model.Event, uri: Uri): Long = mutex.withLock {
        require(event.id == 0L && uri.scheme == "content")
        val mime = context.contentResolver.getType(uri)?.lowercase(java.util.Locale.ROOT) ?: error("Nicht unterstützter Dateityp."); require(mime in TYPES) { "Nur Bilder, PDF und Textdateien sind erlaubt." }
        val bytes = (context.contentResolver.openInputStream(uri) ?: error("Datei kann nicht geöffnet werden.")).use { bounded(it, MAX_FILE) }
        val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }.orEmpty().take(200).ifBlank { "Attachment" }
        val fileId = UUID.randomUUID().toString()
        try { database.withTransaction {
            val id = de.luma.calendar.data.EventRepository(database).save(event)
            saveCopies(listOf(EventAttachment(fileId, id, name, mime, bytes.size.toLong()) to bytes)); id
        } } catch (error: Exception) { file(fileId).delete(); throw error }
    }
    private suspend fun saveCopies(values: List<Pair<EventAttachment, ByteArray>>) = saveSources(values, { it.size.toLong() }) { bytes, file -> file.outputStream().use { it.write(bytes) } }
    private suspend fun <T> saveSources(values: List<Pair<EventAttachment, T>>, size: (T) -> Long, write: (T, File) -> Unit) {
        val created = mutableListOf<File>()
        try { database.withTransaction {
            val existing = database.integrations().attachments()
            database.requireRoom(values.map { size(it.second) })
            require((existing + values.map { it.first }).groupBy { it.eventId }.values.all { it.size <= 20 }) { "Maximal 20 Anhänge pro Termin." }
            values.forEach { (value, source) ->
                require(database.events().find(value.eventId) != null) { "Dieser Termin wurde bereits entfernt." }
                require(value.fileId.matches(ID) && value.mime in TYPES && value.bytes == size(source) && value.bytes <= MAX_FILE && value.name.isNotBlank() && value.name.length <= 200)
                val file = file(value.fileId); check(!file.exists()); created += file
                write(source, file)
                database.integrations().attach(value)
            }
        } } catch (error: Exception) { created.forEach { it.delete() }; throw error }
    }
    suspend fun <T> locked(block: suspend () -> T): T = mutex.withLock { block() }
    suspend fun saveFuture(parent: de.luma.calendar.model.Event, originalStart: String, event: de.luma.calendar.model.Event, onSkipped: (Int) -> Unit = {}): Long = mutex.withLock {
        database.withTransaction {
            val id = de.luma.calendar.data.EventRepository(database).saveFuture(parent, originalStart, event)
            if (id != parent.id) {
                val all = database.integrations().attachments()
                val copies = all.filter { it.eventId == parent.id && file(it.fileId).length() == it.bytes }.map { it.copy(fileId = UUID.randomUUID().toString(), eventId = id) to file(it.fileId) }
                if (database.storedFiles().sumOf { it.second } + copies.sumOf { it.first.bytes } <= MAX_TOTAL) saveSources(copies, { it.length() }) { source, file -> source.copyTo(file) } else onSkipped(copies.size)
            }
            id
        }
    }
    suspend fun saveNote(note: de.luma.calendar.model.CalendarNote, initial: de.luma.calendar.model.CalendarNote? = null): Long = mutex.withLock {
        val created = mutableListOf<File>()
        val staged = NoteImages.staging(context)
        val gone = note.images.filter { NoteImages.file(context, it.id) == null }
        val known = if (gone.isEmpty() || note.id == 0L) emptySet() else database.notes().find(note.id)?.images.orEmpty().map { it.id }.toSet()
        require(gone.all { it.id in known }) { "Ein neues Bild ist nicht mehr vorhanden. Bitte entfernen und noch einmal hinzufügen." }
        val value = note.copy(images = note.images - gone.toSet())
        try { database.withTransaction {
            val fresh = value.images.filter { !file(it.id).isFile }
            database.requireRoom(fresh.map { it.bytes })
            fresh.forEach { image -> val target = file(image.id); created += target; File(staged, image.id).copyTo(target, overwrite = true) }
            de.luma.calendar.data.NoteRepository(database).save(value, initial)
        } } catch (error: Exception) { created.forEach { it.delete() }; throw error }
            .also { created.forEach { File(staged, it.name).delete() } }
    }
    suspend fun restore(archive: de.luma.calendar.data.AttachmentArchive.Read, translate: (String) -> String = { it }): Pair<Int, Int> = mutex.withLock {
        val created = mutableListOf<EventAttachment>(); val pictures = mutableMapOf<String, String>(); var skipped = 0
        try { database.withTransaction {
            var free = MAX_TOTAL - database.storedFiles().sumOf { it.second }
            archive.images.forEach { (image, source) ->
                if (source.length() > free) { skipped++; return@forEach }
                free -= source.length()
                val id = UUID.randomUUID().toString(); pictures[image.id] = id
                file(id).let { if (!source.renameTo(it)) source.copyTo(it) }
            }
            de.luma.calendar.data.CalendarRepository(database).import(archive.backup, translate = translate, namespace = TaskExchange.namespace(context), images = pictures, onEvents = { eventIds ->
                val all = archive.attachments.mapNotNull { (a, source) -> eventIds[a.eventId]?.let { a.copy(fileId = UUID.randomUUID().toString(), eventId = it) to source } }
                var room = free
                val values = all.filter { (_, source) -> source.length().let { size -> size <= room && run { room -= size; true } } }
                skipped += all.size - values.size
                created += values.map { it.first }; saveSources(values, File::length) { source, file -> if (!source.renameTo(file)) source.copyTo(file) }
            }) to skipped
        } } catch (error: Exception) { created.forEach { file(it.fileId).delete() }; pictures.values.forEach { file(it).delete() }; throw error }
    }
    suspend fun remove(id: String) = mutex.withLock { database.integrations().removeAttachment(id); file(id).delete(); Unit }
    suspend fun collectGarbage() = mutex.withLock { sweep() }
    suspend fun collectGarbageIfIdle() { if (mutex.tryLock()) try { sweep() } finally { mutex.unlock() } }
    private suspend fun sweep() {
        val active = database.withTransaction { (database.storedFiles().map { it.first } + database.trash().all().flatMap { it.files.split(',') }).toSet() }
        directory.listFiles().orEmpty().filter { it.name.matches(ID) && it.name !in active }.forEach { it.delete() }
        context.cacheDir?.listFiles().orEmpty().filter { it.name.startsWith("restore-") && !de.luma.calendar.data.AttachmentArchive.isOpen(it) }.forEach { it.deleteRecursively() }
    }
    fun file(id: String): File { require(id.matches(ID)); return File(directory, id) }
    fun uri(id: String): Uri = FileProvider.getUriForFile(context, "${context.packageName}.attachments", file(id))
    companion object {
        private val mutex = Mutex()
        fun dropDeadTemps(context: Context) = context.cacheDir?.listFiles().orEmpty().filter { it.name.startsWith("unlock") && it.name.endsWith(".bin") || it.name.startsWith("backup") && it.name.endsWith(".zip") || it.name.startsWith("auto-backup") && it.name.endsWith(".tmp") || it.name.startsWith("restore-") && !de.luma.calendar.data.AttachmentArchive.isOpen(it) }.forEach { it.deleteRecursively() }
        val ID = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
        val TYPES = setOf("image/jpeg", "image/png", "image/webp", "image/gif", "image/heic", "image/heif", "application/pdf", "text/plain")
        const val MAX_FILE = 10 * 1024 * 1024
        const val MAX_TOTAL = 100L * 1024 * 1024
        const val SUBSCRIBED = "Termine aus Kalender-Abos können keine Anhänge haben, weil sie beim Abgleich ersetzt werden."
        fun bounded(input: InputStream, limit: Int, tooLarge: String = "Die Datei ist zu groß."): ByteArray {
            val out = java.io.ByteArrayOutputStream(); val buffer = ByteArray(8192)
            while (true) { val count = input.read(buffer); if (count < 0) break
                require(out.size() + count <= limit) { tooLarge }; out.write(buffer, 0, count) }
            return out.toByteArray()
        }
        fun bounded(input: InputStream, output: java.io.OutputStream, limit: Int): Long {
            val buffer = ByteArray(8192); var total = 0L
            while (true) { val count = input.read(buffer); if (count < 0) break
                total += count; require(total <= limit) { "Die Datei ist zu groß." }; output.write(buffer, 0, count) }
            return total
        }
    }
}

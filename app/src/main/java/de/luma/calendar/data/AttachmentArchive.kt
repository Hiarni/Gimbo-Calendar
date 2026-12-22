package de.luma.calendar.data

import android.content.Context
import androidx.room.withTransaction
import de.luma.calendar.integrations.AttachmentStore
import de.luma.calendar.model.*
import org.json.*
import java.io.*
import java.security.DigestOutputStream
import java.security.MessageDigest
import java.util.zip.*

object AttachmentArchive {
    data class Read(val backup: CalendarBackup, val attachments: List<Pair<EventAttachment, File>>, val directory: File? = null) {
        fun discard() { directory?.let { open.remove(it.absolutePath); it.deleteRecursively() } }
    }
    private val open: MutableSet<String> = java.util.Collections.synchronizedSet(mutableSetOf())
    fun isOpen(directory: File) = directory.absolutePath in open
    suspend fun write(context: Context, output: OutputStream, db: CalendarDatabase = CalendarDatabase.get(context)): Int {
        val store = AttachmentStore(context, db)
        val shifts = ShiftStore(context).read()
        return store.locked { writeLocked(db, store, output, shifts) }
    }
    private suspend fun writeLocked(db: CalendarDatabase, store: AttachmentStore, output: OutputStream, shifts: List<de.luma.calendar.model.ShiftPlan>): Int {
        val (json, listed) = db.withTransaction {
            val events = db.events().all(); val ids = events.mapIndexed { i, e -> e.id to i + 1L }.toMap()
            val attachments = db.integrations().attachments().map { it.copy(eventId = ids[it.eventId] ?: error("Ungültiger Anhang.")) }
            db.backupJson(events, shifts) to attachments
        }
        val attachments = listed.filter { store.file(it.fileId).let { file -> file.isFile && file.length() == it.bytes } }
        require(attachments.size <= 10000 && attachments.sumOf { it.bytes } <= AttachmentStore.MAX_TOTAL)
        val hashes = mutableMapOf<String, String>()
        ZipOutputStream(output).use { zip ->
            fun entry(name: String, bytes: ByteArray) { zip.putNextEntry(ZipEntry(name)); zip.write(bytes); zip.closeEntry() }
            entry("calendar.json", json.toByteArray(Charsets.UTF_8))
            attachments.forEach { a ->
                val digest = MessageDigest.getInstance("SHA-256"); zip.putNextEntry(ZipEntry("attachments/${a.fileId}"))
                val size = store.file(a.fileId).inputStream().use { AttachmentStore.bounded(it, DigestOutputStream(zip, digest), AttachmentStore.MAX_FILE) }
                zip.closeEntry(); require(size == a.bytes); hashes[a.fileId] = de.luma.calendar.model.hex(digest.digest())
            }
            val manifest = JSONObject().put("format", "luma-calendar-archive").put("version", 1)
                .put("attachments", JSONArray().also { array -> attachments.forEach { a -> array.put(JSONObject().put("id", a.fileId).put("eventId", a.eventId).put("name", a.name).put("mime", a.mime).put("bytes", a.bytes).put("sha256", hashes[a.fileId])) } })
            val bytes = manifest.toString().toByteArray(Charsets.UTF_8); require(bytes.size <= HolidayStore.MAX_BYTES)
            entry("manifest.json", bytes)
        }
        return listed.size - attachments.size
    }
    fun read(input: InputStream, directory: File): Read {
        open += directory.absolutePath
        if (directory.exists() || !directory.mkdirs()) { open.remove(directory.absolutePath); throw IllegalStateException("Cannot create $directory") }
        try { return readInto(input, directory) } catch (error: Throwable) { open.remove(directory.absolutePath); directory.deleteRecursively(); throw error }
    }
    private fun readInto(input: InputStream, directory: File): Read {
        val files = mutableMapOf<String, ByteArray>(); val stored = mutableMapOf<String, Pair<Long, String>>(); var total = 0L
        ZipInputStream(input).use { zip -> while (true) {
            val entry = zip.nextEntry ?: break
            val name = entry.name
            require(!entry.isDirectory && (name in listOf("calendar.json", "manifest.json") || name.startsWith("attachments/") && name.removePrefix("attachments/").matches(AttachmentStore.ID))) { "Keine unterstützte Gimbo-ZIP-Sicherung." }
            require(name !in files && name !in stored && files.size + stored.size < 10002) { "Keine unterstützte Gimbo-ZIP-Sicherung." }
            if (name.startsWith("attachments/")) {
                val digest = MessageDigest.getInstance("SHA-256")
                val size = File(directory, name.removePrefix("attachments/")).outputStream().use { AttachmentStore.bounded(zip, DigestOutputStream(it, digest), AttachmentStore.MAX_FILE) }
                stored[name] = size to de.luma.calendar.model.hex(digest.digest()); total += size
            } else {
                val bytes = AttachmentStore.bounded(zip, when (name) { "manifest.json" -> HolidayStore.MAX_BYTES; "calendar.json" -> CalendarFiles.MAX_BYTES; else -> AttachmentStore.MAX_FILE })
                files[name] = bytes; total += bytes.size
            }
            require(total <= AttachmentStore.MAX_TOTAL + CalendarFiles.MAX_BYTES + HolidayStore.MAX_BYTES) { "Die Datei ist zu groß." }
            zip.closeEntry()
        } }
        fun text(name: String) = IcsFiles.utf8(files[name] ?: error("Keine unterstützte Gimbo-ZIP-Sicherung."))
        val backup = CalendarFiles.readCalendarBackup(text("calendar.json"))
        val manifest = try { JSONObject(text("manifest.json")) } catch (error: StackOverflowError) { throw IllegalArgumentException("Keine unterstützte Gimbo-ZIP-Sicherung.", error) }; require(manifest.getString("format") == "luma-calendar-archive" && manifest.getInt("version") == 1)
        val eventIds = backup.events.map { it.id }.toSet()
        val array = manifest.getJSONArray("attachments"); require(array.length() <= 10000)
        val values = (0 until array.length()).map { i -> val a = array.getJSONObject(i)
            val value = EventAttachment(a.getString("id"), a.getLong("eventId"), a.getString("name"), a.getString("mime"), a.getLong("bytes"))
            require(value.fileId.matches(AttachmentStore.ID) && value.eventId in eventIds && value.mime in AttachmentStore.TYPES && value.name.isNotBlank() && value.name.length <= 200)
            val (size, sha) = stored["attachments/${value.fileId}"] ?: error("Ungültiger Anhang.")
            require(value.bytes == size && a.getString("sha256") == sha) { "Ungültiger Anhang." }
            value to File(directory, value.fileId)
        }
        require(values.map { it.first.fileId }.distinct().size == values.size && values.groupBy { it.first.eventId }.values.all { it.size <= 20 } && values.sumOf { it.first.bytes } <= AttachmentStore.MAX_TOTAL)
        require(files.keys == setOf("calendar.json", "manifest.json") && stored.keys == values.map { "attachments/${it.first.fileId}" }.toSet())
        return Read(backup, values, directory)
    }
}

internal suspend fun CalendarDatabase.backupJson(events: List<Event>, shifts: List<de.luma.calendar.model.ShiftPlan>) =
    CalendarFiles.backup(events, calendars().all(), exceptions().all(), tasks().all(), templates().all(), integrations().travel(), categories().all(), notes().all(), integrations().origins(), shifts, subscriptions().all(), subscriptions().links())

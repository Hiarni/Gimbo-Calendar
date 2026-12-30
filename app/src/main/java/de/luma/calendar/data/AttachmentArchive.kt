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
    data class Read(val backup: CalendarBackup, val attachments: List<Pair<EventAttachment, File>>, val directory: File? = null, val images: List<Pair<NoteImage, File>> = emptyList()) {
        fun discard() { directory?.let { open.remove(it.absolutePath); it.deleteRecursively() } }
    }
    private val open: MutableSet<String> = java.util.Collections.synchronizedSet(mutableSetOf())
    fun isOpen(directory: File) = directory.absolutePath in open
    suspend fun write(context: Context, output: OutputStream, db: CalendarDatabase = CalendarDatabase.get(context)): Int {
        val store = AttachmentStore(context, db)
        val shifts = ShiftStore(context).read(); val patterns = ShiftStore.templates(context).read()
        return store.locked { writeLocked(db, store, output, shifts, patterns, de.luma.calendar.integrations.TaskExchange.namespace(context)) }
    }
    private suspend fun writeLocked(db: CalendarDatabase, store: AttachmentStore, output: OutputStream, shifts: List<de.luma.calendar.model.ShiftPlan>, patterns: List<de.luma.calendar.model.ShiftPlan>, namespace: String?): Int {
        val (json, listed, pictures) = db.withTransaction {
            val events = db.events().all(); val ids = events.mapIndexed { i, e -> e.id to i + 1L }.toMap()
            val attachments = db.integrations().attachments().map { it.copy(eventId = ids[it.eventId] ?: error("Ungültiger Anhang.")) }
            Triple(db.backupJson(events, shifts, patterns, namespace), attachments, db.notes().images().flatMap { NotePayloadConverter().readImages(it) })
        }
        val attachments = listed.filter { store.file(it.fileId).let { file -> file.isFile && file.length() == it.bytes } }
        val images = pictures.distinctBy { it.id }.filter { store.file(it.id).let { file -> file.isFile && file.length() == it.bytes } }
        require(attachments.size + images.size <= 10000 && attachments.sumOf { it.bytes } + images.sumOf { it.bytes } <= AttachmentStore.MAX_TOTAL)
        val hashes = mutableMapOf<String, String>()
        ZipOutputStream(output).use { zip ->
            fun entry(name: String, bytes: ByteArray) { zip.putNextEntry(ZipEntry(name)); zip.write(bytes); zip.closeEntry() }
            entry("calendar.json", json.toByteArray(Charsets.UTF_8))
            (attachments.map { it.fileId to it.bytes } + images.map { it.id to it.bytes }).forEach { (id, bytes) ->
                val digest = MessageDigest.getInstance("SHA-256"); zip.putNextEntry(ZipEntry("attachments/$id"))
                val size = store.file(id).inputStream().use { AttachmentStore.bounded(it, DigestOutputStream(zip, digest), AttachmentStore.MAX_FILE) }
                zip.closeEntry(); require(size == bytes); hashes[id] = de.luma.calendar.model.hex(digest.digest())
            }
            val manifest = JSONObject().put("format", "luma-calendar-archive").put("version", 1)
                .put("attachments", JSONArray().also { array -> attachments.forEach { a -> array.put(JSONObject().put("id", a.fileId).put("eventId", a.eventId).put("name", a.name).put("mime", a.mime).put("bytes", a.bytes).put("sha256", hashes[a.fileId])) } })
            if (images.isNotEmpty()) manifest.put("noteImages", JSONArray().also { array -> images.forEach { array.put(JSONObject().put("id", it.id).put("bytes", it.bytes).put("sha256", hashes[it.id])) } })
            val bytes = manifest.toString().toByteArray(Charsets.UTF_8); require(bytes.size <= HolidayStore.MAX_BYTES)
            entry("manifest.json", bytes)
        }
        return listed.size - attachments.size + pictures.size - images.size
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
        val known = backup.notes.flatMap { it.images }.associateBy { it.id }
        val images = manifest.optJSONArray("noteImages")?.let { a -> require(a.length() + values.size <= 10000); (0 until a.length()).map(a::getJSONObject) }.orEmpty().map { a ->
            val image = known[a.getString("id")] ?: error("Ungültiger Anhang.")
            val (size, sha) = stored["attachments/${image.id}"] ?: error("Ungültiger Anhang.")
            require(image.bytes == size && a.getLong("bytes") == size && a.getString("sha256") == sha) { "Ungültiger Anhang." }
            image to File(directory, image.id)
        }
        val names = values.map { "attachments/${it.first.fileId}" } + images.map { "attachments/${it.first.id}" }
        require(names.distinct().size == names.size && values.sumOf { it.first.bytes } + images.sumOf { it.first.bytes } <= AttachmentStore.MAX_TOTAL)
        require(files.keys == setOf("calendar.json", "manifest.json") && stored.keys == names.toSet())
        return Read(backup, values, directory, images)
    }
}

internal suspend fun CalendarDatabase.backupJson(events: List<Event>, shifts: List<de.luma.calendar.model.ShiftPlan>, shiftTemplates: List<de.luma.calendar.model.ShiftPlan> = emptyList(), namespace: String? = null) =
    CalendarFiles.backup(events, calendars().all(), exceptions().all(), tasks().all(), templates().all(), integrations().travel(), categories().all(), notes().all(), de.luma.calendar.integrations.TaskExchange.origins(tasks().all(), integrations().origins(), namespace), shifts, subscriptions().all(), subscriptions().links(), shiftTemplates)

package de.luma.calendar.model

import androidx.room.*
import org.json.*
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

enum class TrashKind(val label: String) { EVENT("Termin"), NOTE("Notiz"), TASK("Aufgabe") }

@Entity(tableName = "trash")
class TrashItem(@PrimaryKey(autoGenerate = true) val id: Long = 0, val kind: TrashKind, val itemId: Long, val title: String, val payload: ByteArray, val files: String, val bytes: Long, val deletedAt: Long)
data class TrashEntry(val id: Long, val kind: TrashKind, val itemId: Long, val title: String, val files: String, val bytes: Long, val deletedAt: Long) {
    fun daysLeft(days: Int = Trash.DAYS, now: Long = System.currentTimeMillis()): Int? = if (days >= Trash.FOREVER) null else ((deletedAt + days * Trash.DAY - now + Trash.DAY - 1) / Trash.DAY).toInt().coerceIn(1, maxOf(1, days))
}

data class TrashedEvent(val event: Event, val exceptions: List<EventException>, val travel: TravelPlan?, val attachments: List<EventAttachment>)
data class TrashedTask(val task: CalendarTask, val origin: TaskOrigin?)

val TrashKind.deleted: String get() = when (this) { TrashKind.EVENT -> "Termin gelöscht"; TrashKind.NOTE -> "Notiz gelöscht"; TrashKind.TASK -> "Aufgabe gelöscht" }

object Trash {
    const val DAYS = 30
    const val DAY = 86_400_000L
    const val FOREVER = 36500
    val CHOICES = listOf(0, 1, 3, 7, 14, 30, 60, 90, 180, 365, FOREVER)
    const val MAX_COUNT = 10_000
    const val MAX_PAYLOAD = 1_500_000

    fun pack(value: JSONObject): ByteArray = ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(value.toString().toByteArray(Charsets.UTF_8)) } }.toByteArray()
    private fun unpack(value: ByteArray) = JSONObject(GZIPInputStream(value.inputStream()).use { it.readBytes() }.toString(Charsets.UTF_8))

    fun event(value: TrashedEvent): JSONObject = JSONObject().put("event", EventCodec.json(value.event))
        .put("exceptions", JSONArray().also { a -> value.exceptions.forEach { a.put(JSONObject().put("start", it.originalStart).put("replacement", it.replacement?.let(EventCodec::json) ?: JSONObject.NULL)) } })
        .put("travel", value.travel?.let { JSONObject().put("minutes", it.minutes).put("buffer", it.buffer) } ?: JSONObject.NULL)
        .put("attachments", JSONArray().also { a -> value.attachments.forEach { a.put(JSONObject().put("id", it.fileId).put("name", it.name).put("mime", it.mime).put("bytes", it.bytes)) } })
    fun readEvent(payload: ByteArray): TrashedEvent {
        val root = unpack(payload)
        val event = EventCodec.read(root.getJSONObject("event"), validate = false)
        val exceptions = root.getJSONArray("exceptions").let { a -> (0 until a.length()).map(a::getJSONObject) }.map { EventException(event.id, it.getString("start"), if (it.isNull("replacement")) null else EventCodec.read(it.getJSONObject("replacement"), idOverride = event.id, validate = false)) }
        val travel = if (root.isNull("travel")) null else root.getJSONObject("travel").let { TravelPlan(event.id, it.getInt("minutes"), it.getInt("buffer")) }
        val attachments = root.getJSONArray("attachments").let { a -> (0 until a.length()).map(a::getJSONObject) }.map { EventAttachment(it.getString("id"), event.id, it.getString("name"), it.getString("mime"), it.getLong("bytes")) }
        return TrashedEvent(event, exceptions, travel, attachments)
    }
    fun note(value: CalendarNote): JSONObject = NoteCodec.json(value)
    fun readNote(payload: ByteArray): CalendarNote = NoteCodec.read(unpack(payload))
    fun task(value: TrashedTask): JSONObject = TaskCodec.json(value.task).put("origin", value.origin?.let { JSONObject().put("uid", it.uid).put("baseline", it.baseline) } ?: JSONObject.NULL)
    fun readTask(payload: ByteArray): TrashedTask {
        val root = unpack(payload); val task = TaskCodec.read(root)
        return TrashedTask(task, if (root.isNull("origin")) null else root.getJSONObject("origin").let { TaskOrigin(it.getString("uid"), task.id, it.getString("baseline")) })
    }
}

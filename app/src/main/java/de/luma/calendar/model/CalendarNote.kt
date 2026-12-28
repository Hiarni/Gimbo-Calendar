package de.luma.calendar.model

import androidx.room.*
import org.json.*
import java.util.Locale
import java.util.UUID

enum class NoteKind { TEXT, CHECKLIST }
enum class NoteSort(val label: String) { MANUAL("Eigene Reihenfolge"), CHANGED("Zuletzt geändert"), CREATED("Zuletzt erstellt"), TITLE("Titel A–Z"), COLOR("Nach Farbe") }
enum class NoteSize(val label: String) { SMALL("Klein"), MEDIUM("Mittel"), LARGE("Groß"), WIDE("Breit") }
data class NoteImage(val id: String, val mime: String, val bytes: Long, val width: Int, val height: Int) : java.io.Serializable
data class NoteItem(val id: String = UUID.randomUUID().toString(), val text: String, val checked: Boolean = false) : java.io.Serializable

@Entity(tableName = "notes", foreignKeys = [ForeignKey(entity = UserCalendar::class, parentColumns = ["id"], childColumns = ["calendarId"], onDelete = ForeignKey.RESTRICT)], indices = [Index("calendarId")])
@TypeConverters(NotePayloadConverter::class)
data class CalendarNote(@PrimaryKey(autoGenerate = true) val id: Long = 0, val title: String = "", val body: String = "", val kind: NoteKind = NoteKind.TEXT,
    val items: List<NoteItem> = emptyList(), val labels: List<String> = emptyList(), val color: Long = 0xFFB9A7FF, val pinned: Boolean = false, val archived: Boolean = false,
    val calendarId: Long = 1, val createdAt: Long = System.currentTimeMillis(), val updatedAt: Long = createdAt,
    @ColumnInfo(defaultValue = "0") val position: Long = 0, @ColumnInfo(defaultValue = "NULL") val reminder: String? = null,
    @ColumnInfo(defaultValue = "0") val locked: Boolean = false, @ColumnInfo(defaultValue = "'[]'") val images: List<NoteImage> = emptyList(),
    @ColumnInfo(defaultValue = "'MEDIUM'") val size: NoteSize = NoteSize.MEDIUM) : java.io.Serializable {
    fun checked(): CalendarNote {
        require(id >= 0 && calendarId > 0 && createdAt >= 0 && updatedAt >= createdAt) { "Bitte Eingaben prüfen." }
        require(title.isNotBlank() || body.isNotBlank() || images.isNotEmpty() || items.any { it.text.isNotBlank() }) { "Bitte Notizinhalt eingeben." }
        require(title.length <= 200 && body.length <= 20000) { "Notiz ist zu groß." }
        require(reminder == null || runCatching { java.time.LocalDateTime.parse(reminder) }.getOrNull()?.let { it.toString() == reminder && it.year in 1900..2100 } == true) { "Ungültige Erinnerung." }
        require(color in 0xFF000000L..0xFFFFFFFFL) { "Ungültige Notizfarbe." }
        require(items.size <= 200 && items.map { it.id }.distinct().size == items.size && items.all { it.id.length in 1..64 && it.text.isNotBlank() && it.text.length <= 500 } && (kind != NoteKind.TEXT || items.isEmpty())) { "Ungültige Checkliste." }
        require(images.size <= MAX_IMAGES && images.map { it.id }.distinct().size == images.size && images.all { it.id.matches(IMAGE_ID) && it.mime in IMAGE_TYPES && it.bytes > 0 && it.width > 0 && it.height > 0 }) { "Höchstens 10 Bilder je Notiz." }
        require(labels.size <= 10 && labels.all { it.isNotBlank() && it.length <= 40 }) { "Ungültige Notizetiketten." }
        return copy(title = title.trim(), items = items.map { it.copy(text = it.text.trim()) }, labels = labels.map(String::trim).distinctBy { it.lowercase(Locale.ROOT) })
    }
    fun mergedWith(initial: CalendarNote, current: CalendarNote): CalendarNote = copy(items = items.map { item ->
        val before = initial.items.firstOrNull { it.id == item.id }; val now = current.items.firstOrNull { it.id == item.id }
        if (before != null && now != null && before.checked == item.checked) item.copy(checked = now.checked) else item
    })
    val untitled: String get() = if (locked) "Gesperrte Notiz" else if (kind == NoteKind.CHECKLIST) "Checkliste" else if (images.isNotEmpty()) "Bild" else "Textnotiz"
    fun preview(): Pair<String, String> {
        if (locked) return title to ""
        val lines = body.lines().map(String::trim).filter(String::isNotEmpty)
        val points = items.sortedBy { it.checked }.map { (if (it.checked) "☑ " else "☐ ") + it.text }
        return if (title.isNotBlank()) title to (lines + points).joinToString("\n") else (lines + points).let { it.firstOrNull().orEmpty() to it.drop(1).joinToString("\n") }
    }
    companion object {
        const val MAX_COUNT = 2000
        const val MAX_IMAGES = 10
        val IMAGE_TYPES = setOf("image/jpeg", "image/png")
        private val IMAGE_ID = Regex("[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}")
    }
}

class NotePayloadConverter {
    @TypeConverter fun items(value: List<NoteItem>): String = JSONArray().also { a -> value.forEach { a.put(JSONObject().put("id", it.id).put("text", it.text).put("checked", it.checked)) } }.toString()
    @TypeConverter fun readItems(value: String): List<NoteItem> = JSONArray(value).let { a -> require(a.length() <= 200) { "Ungültige Checkliste." }; (0 until a.length()).map { i -> val item = a.getJSONObject(i); NoteItem(item.getString("id"), item.getString("text"), item.getBoolean("checked")) } }
    @TypeConverter fun images(value: List<NoteImage>): String = JSONArray().also { a -> value.forEach { a.put(JSONObject().put("id", it.id).put("mime", it.mime).put("bytes", it.bytes).put("width", it.width).put("height", it.height)) } }.toString()
    @TypeConverter fun readImages(value: String): List<NoteImage> = JSONArray(value).let { a -> require(a.length() <= CalendarNote.MAX_IMAGES) { "Höchstens 10 Bilder je Notiz." }; (0 until a.length()).map { i -> val image = a.getJSONObject(i); NoteImage(image.getString("id"), image.getString("mime"), image.getLong("bytes"), image.getInt("width"), image.getInt("height")) } }
    @TypeConverter fun labels(value: List<String>): String = JSONArray(value).toString()
    @TypeConverter fun readLabels(value: String): List<String> = JSONArray(value).let { a -> require(a.length() <= 10) { "Ungültige Notizetiketten." }; (0 until a.length()).map(a::getString) }
}

object NoteCodec {
    fun json(note: CalendarNote): JSONObject = JSONObject().put("id", note.id).put("title", note.title).put("body", note.body).put("kind", note.kind.name)
        .put("items", JSONArray(NotePayloadConverter().items(note.items))).put("labels", JSONArray(note.labels)).put("color", note.color)
        .put("pinned", note.pinned).put("archived", note.archived).put("calendarId", note.calendarId).put("createdAt", note.createdAt).put("updatedAt", note.updatedAt)
        .put("position", note.position).put("reminder", note.reminder ?: JSONObject.NULL)
        .apply { if (note.locked) put("locked", true); if (note.images.isNotEmpty()) put("images", JSONArray(NotePayloadConverter().images(note.images))); if (note.size != NoteSize.MEDIUM) put("size", note.size.name) }
    fun read(note: JSONObject): CalendarNote = CalendarNote(note.getLong("id"), note.getString("title"), note.getString("body"), NoteKind.valueOf(note.getString("kind")),
        NotePayloadConverter().readItems(note.getJSONArray("items").toString()), NotePayloadConverter().readLabels(note.getJSONArray("labels").toString()), note.getLong("color"),
        note.getBoolean("pinned"), note.getBoolean("archived"), note.getLong("calendarId"), note.getLong("createdAt"), note.getLong("updatedAt"),
        note.optLong("position", 0), if (note.isNull("reminder")) null else note.getString("reminder"), note.optBoolean("locked", false),
        note.optJSONArray("images")?.let { NotePayloadConverter().readImages(it.toString()) }.orEmpty(), NoteSize.entries.firstOrNull { it.name == note.optString("size") } ?: NoteSize.MEDIUM).checked()
}

object NoteConvert {
    private val marker = Regex("""^\s*(☑|☐|•|\[[xX ]\]|[-*](?=\s|$))\s*""")
    fun fitsChecklist(body: String, items: List<NoteItem>): Boolean = body.lines().all { it.trim().length <= 500 } && items.size + body.lines().count { it.isNotBlank() } <= 200
    fun fitsText(body: String, items: List<NoteItem>): Boolean = toTextRaw(body, items).length <= 20000
    private fun toTextRaw(body: String, items: List<NoteItem>) = (listOf(body.trimEnd()) + items.map { (if (it.checked) "☑ " else "☐ ") + it.text }).filter(String::isNotBlank).joinToString("\n")
    fun toChecklist(body: String, items: List<NoteItem>): List<NoteItem> = (items + body.lines().mapNotNull { line ->
        val match = marker.find(line)
        val text = (if (match != null) line.substring(match.range.last + 1) else line).trim().take(500)
        if (text.isEmpty()) null else NoteItem(text = text, checked = match?.groupValues?.get(1)?.let { it == "☑" || it.equals("[x]", true) } == true)
    }).take(200)
    fun toText(body: String, items: List<NoteItem>): String =
        toTextRaw(body, items).take(20000)
    fun withoutChecked(items: List<NoteItem>): List<NoteItem> = items.filterNot { it.checked }
    fun checkedLast(items: List<NoteItem>): List<NoteItem> = items.filterNot { it.checked } + items.filter { it.checked }
}

object NoteOrder {
    private fun hue(color: Long) = FloatArray(3).also { android.graphics.Color.colorToHSV(color.toInt(), it) }.let { (if (it[1] < .12f) 400f else it[0]) }
    fun sort(notes: List<CalendarNote>, sort: NoteSort): List<CalendarNote> = notes.sortedWith(compareByDescending<CalendarNote> { it.pinned }.then(when (sort) {
        NoteSort.MANUAL -> compareBy<CalendarNote> { it.position }.thenByDescending { it.updatedAt }
        NoteSort.CHANGED -> compareByDescending { it.updatedAt }
        NoteSort.CREATED -> compareByDescending { it.createdAt }
        NoteSort.TITLE -> compareBy(java.text.Collator.getInstance(Locale.getDefault())) { it.preview().first }
        NoteSort.COLOR -> compareBy<CalendarNote> { hue(it.color) }.thenBy { it.color }.thenByDescending { it.updatedAt }
    }).thenByDescending { it.id })
    fun <T> arrange(all: List<T>, visible: List<T>): List<T> {
        val shown = visible.toSet(); val next = visible.filter { it in all }.iterator()
        return all.map { if (it in shown && next.hasNext()) next.next() else it }
    }
    fun <T> move(list: List<T>, from: T, to: T): List<T> {
        val target = list.indexOf(to)
        return if (from == to || target < 0 || from !in list) list else (list - from).toMutableList().also { it.add(target, from) }
    }
}

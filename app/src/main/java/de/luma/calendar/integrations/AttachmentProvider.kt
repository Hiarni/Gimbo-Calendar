package de.luma.calendar.integrations

import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import de.luma.calendar.data.CalendarDatabase
import de.luma.calendar.model.EventAttachment
import de.luma.calendar.model.NotePayloadConverter
import kotlinx.coroutines.runBlocking

class AttachmentProvider : FileProvider() {
    private fun stored(uri: Uri): EventAttachment? {
        val id = uri.lastPathSegment?.takeIf { it.matches(AttachmentStore.ID) } ?: return null
        val context = context ?: return null
        return runCatching { runBlocking {
            val db = CalendarDatabase.get(context)
            db.integrations().attachments().firstOrNull { it.fileId == id } ?: db.notes().images().flatMap { NotePayloadConverter().readImages(it) }.firstOrNull { it.id == id }?.let { EventAttachment(id, 0, "Bild", it.mime, it.bytes) }
        } }.getOrNull()
    }
    override fun getType(uri: Uri): String? = stored(uri)?.mime?.takeIf { it in AttachmentStore.TYPES } ?: super.getType(uri)
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
        val cursor = super.query(uri, projection, selection, selectionArgs, sortOrder)
        val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (index < 0) return cursor
        val value = stored(uri) ?: return cursor
        return cursor.use { source -> MatrixCursor(source.columnNames, source.count).apply {
            while (source.moveToNext()) addRow(source.columnNames.indices.map { i -> when {
                i == index -> displayName(value.name, value.mime)
                source.getType(i) == Cursor.FIELD_TYPE_NULL -> null
                source.getType(i) == Cursor.FIELD_TYPE_INTEGER -> source.getLong(i)
                else -> source.getString(i)
            } })
        } }
    }
    companion object {
        private val EXTENSIONS = mapOf("image/jpeg" to listOf("jpg", "jpeg"), "image/png" to listOf("png"), "image/webp" to listOf("webp"), "image/gif" to listOf("gif"),
            "image/heic" to listOf("heic"), "image/heif" to listOf("heif", "heic"), "application/pdf" to listOf("pdf"), "text/plain" to listOf("txt", "text"))
        fun displayName(name: String, mime: String): String {
            val clean = name.filterNot { it.isISOControl() || it == '/' || it == '\\' }.trim().trimStart('.').trim().take(120).ifBlank { "Attachment" }
            val extensions = EXTENSIONS[mime] ?: return clean
            return if (clean.substringAfterLast('.', "").lowercase(java.util.Locale.ROOT) in extensions) clean else "$clean.${extensions.first()}"
        }
    }
}

package de.luma.calendar.data

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import java.io.OutputStream

fun ContentResolver.openWritable(uri: Uri): OutputStream =
    (try { openOutputStream(uri, "wt") } catch (_: IllegalArgumentException) { null } catch (_: java.io.FileNotFoundException) { null } ?: openOutputStream(uri, "w")) ?: error("Datei kann nicht geöffnet werden.")

internal fun ContentResolver.isFresh(uri: Uri): Boolean = runCatching {
    query(uri, arrayOf(OpenableColumns.SIZE), null, null)?.use { val size = it.getColumnIndex(OpenableColumns.SIZE); size >= 0 && it.moveToFirst() && !it.isNull(size) && it.getLong(size) == 0L }
}.getOrNull() == true

internal fun ContentResolver.discard(uri: Uri) { runCatching { DocumentsContract.deleteDocument(this, uri) } }

internal inline fun <T> ContentResolver.saving(uri: Uri, block: () -> T): T {
    val fresh = isFresh(uri)
    try { return block() } catch (error: Throwable) {
        if (fresh) discard(uri)
        throw if (error is java.io.IOException && error !is java.io.FileNotFoundException) IllegalStateException(SAVE_FAILED, error) else error
    }
}

internal const val SAVE_FAILED = "Speichern fehlgeschlagen. Bitte prüfen, ob genug Platz frei ist."

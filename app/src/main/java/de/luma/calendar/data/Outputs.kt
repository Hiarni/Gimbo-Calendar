package de.luma.calendar.data

import android.content.ContentResolver
import android.net.Uri
import java.io.OutputStream

fun ContentResolver.openWritable(uri: Uri): OutputStream =
    (try { openOutputStream(uri, "wt") } catch (_: IllegalArgumentException) { null } catch (_: java.io.FileNotFoundException) { null } ?: openOutputStream(uri, "w")) ?: error("Datei kann nicht geöffnet werden.")

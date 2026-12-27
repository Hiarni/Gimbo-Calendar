package de.luma.calendar.integrations

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.LruCache
import de.luma.calendar.model.CalendarNote
import de.luma.calendar.model.NoteImage
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.*
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

object NoteImages {
    const val MAX_SIDE = 1600
    private const val DAY = 86_400_000L
    private val cache = object : LruCache<String, Bitmap>(24 * 1024 * 1024) { override fun sizeOf(key: String, value: Bitmap) = value.byteCount }

    fun staging(context: Context) = File(context.cacheDir, "note-images")
    fun file(context: Context, id: String): File? = listOf(File(context.filesDir, "attachments"), staging(context)).map { File(it, id) }.firstOrNull { id.matches(AttachmentStore.ID) && it.isFile }

    fun scaled(width: Int, height: Int, side: Int): Pair<Int, Int> {
        val longest = maxOf(width, height)
        return if (longest <= side) width to height else maxOf(1, (width.toLong() * side / longest).toInt()) to maxOf(1, (height.toLong() * side / longest).toInt())
    }

    internal var open: (Context, Uri) -> Bitmap = { context, uri ->
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            val (width, height) = scaled(info.size.width, info.size.height, MAX_SIDE)
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetSize(width, height)
        }
    }

    fun take(context: Context, uri: Uri): NoteImage {
        require(uri.scheme == "content") { "Bitte eine Datei über die Dateiauswahl öffnen." }
        val bitmap = try { open(context, uri) }
        catch (error: java.io.IOException) { throw IllegalArgumentException("Dieses Bild kann nicht gelesen werden.", error) }
        catch (error: SecurityException) { throw IllegalArgumentException("Dieses Bild kann nicht gelesen werden.", error) }
        return stage(context, bitmap).also { bitmap.recycle() }
    }

    fun stage(context: Context, bitmap: Bitmap): NoteImage {
        val png = bitmap.hasAlpha()
        val bytes = ByteArrayOutputStream().also { check(bitmap.compress(if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 85, it)) }.toByteArray()
        require(bytes.size <= AttachmentStore.MAX_FILE) { "Die Datei ist zu groß." }
        val image = NoteImage(UUID.randomUUID().toString(), if (png) "image/png" else "image/jpeg", bytes.size.toLong(), bitmap.width, bitmap.height)
        File(staging(context).apply { mkdirs() }, image.id).writeBytes(bytes)
        return image
    }

    fun dropOld(context: Context, now: Long = System.currentTimeMillis()) {
        staging(context).listFiles().orEmpty().filter { now - it.lastModified() > DAY }.forEach { it.delete() }
    }

    fun cached(id: String, side: Int): Bitmap? = cache["$id/$side"]
    fun load(context: Context, id: String, side: Int): Bitmap? = cached(id, side) ?: decode(context, id, side)?.also { cache.put("$id/$side", it) }

    private fun decode(context: Context, id: String, side: Int): Bitmap? {
        val file = file(context, id) ?: return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val bytes = runCatching { file.readBytes() }.getOrNull() ?: return null
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = generateSequence(1) { it * 2 }.first { maxOf(bounds.outWidth, bounds.outHeight) / (it * 2) < side } }) ?: return null
        val (width, height) = scaled(bitmap.width, bitmap.height, side)
        return if (width == bitmap.width && height == bitmap.height) bitmap else Bitmap.createScaledBitmap(bitmap, width, height, true)
    }

    fun thumbnail(context: Context, note: CalendarNote, side: Int): Bitmap? {
        if (note.locked) return null
        return note.images.firstNotNullOfOrNull { image ->
            val key = "${image.id}/square$side"
            cache[key] ?: decode(context, image.id, side * 2)?.let { source ->
                val edge = minOf(source.width, source.height)
                val square = Bitmap.createBitmap(source, (source.width - edge) / 2, (source.height - edge) / 2, edge, edge)
                Bitmap.createScaledBitmap(square, side, side, true).copy(Bitmap.Config.RGB_565, false)
            }?.also { cache.put(key, it) }
        }
    }
}

class PictureIntake(private val scope: CoroutineScope, internal var read: (Uri) -> NoteImage) {
    class Result(val images: List<NoteImage>, val problem: String?)
    var busy by mutableStateOf(false)
        private set
    var result by mutableStateOf<Result?>(null)
        private set
    private var job: Job? = null

    fun take(uris: List<Uri>, room: Int) {
        if (uris.isEmpty()) return
        clear(); busy = true
        job = scope.launch {
            val taken = withContext(Dispatchers.IO) { uris.take(room).map { uri -> runCatching { read(uri) } } }
            val failure = taken.firstNotNullOfOrNull { it.exceptionOrNull() }
            result = Result(taken.mapNotNull { it.getOrNull() }, if (failure != null) (failure as? IllegalArgumentException)?.message ?: "Dieses Bild kann nicht gelesen werden." else if (uris.size > room) "Höchstens 10 Bilder je Notiz." else null)
            busy = false
        }
    }
    fun clear() { job?.cancel(); job = null; busy = false; result = null }
}

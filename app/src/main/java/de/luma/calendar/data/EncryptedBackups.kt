package de.luma.calendar.data

import android.content.Context
import android.net.Uri
import de.luma.calendar.integrations.AttachmentStore
import de.luma.calendar.model.CalendarBackup
import java.io.File
import java.io.InputStream
import java.io.OutputStream

object EncryptedBackups {
    const val ARCHIVE_LIMIT = AttachmentStore.MAX_TOTAL + CalendarFiles.MAX_BYTES + 32L * 1024 * 1024
    sealed interface Opened { val backup: CalendarBackup }
    class Json(override val backup: CalendarBackup) : Opened
    class Archive(val read: AttachmentArchive.Read) : Opened { override val backup get() = read.backup }

    fun limit(kind: Int): Long = if (kind == BackupCrypto.KIND_JSON) CalendarFiles.MAX_BYTES.toLong() else ARCHIVE_LIMIT

    fun isEncrypted(context: Context, uri: Uri): Boolean = (context.contentResolver.openInputStream(uri) ?: error("Datei kann nicht geöffnet werden.")).use { BackupCrypto.isEncrypted(it) }

    fun writeJson(output: OutputStream, text: String, password: CharArray) {
        require(password.size >= BackupCrypto.MIN_PASSWORD) { "Das Passwort braucht mindestens 8 Zeichen." }
        val bytes = text.toByteArray(Charsets.UTF_8)
        require(bytes.size <= CalendarFiles.MAX_BYTES) { "Die Sicherung ist zu groß (maximal 64 MB)." }
        val secret = BackupCrypto.derive(password)
        try { BackupCrypto.encrypt(output, secret, BackupCrypto.KIND_JSON).use { it.write(bytes) } } finally { secret.wipe() }
    }

    fun open(input: InputStream, password: CharArray, cache: File): Opened {
        val temp = File.createTempFile("unlock", ".bin", cache)
        try {
            val kind = temp.outputStream().buffered().use { BackupCrypto.decrypt(input, it, password, ::limit) }
            return if (kind == BackupCrypto.KIND_JSON) {
                val text = Charsets.UTF_8.newDecoder().onMalformedInput(java.nio.charset.CodingErrorAction.REPORT).decode(java.nio.ByteBuffer.wrap(temp.readBytes())).toString()
                Json(CalendarFiles.readCalendarBackup(text))
            } else Archive(temp.inputStream().buffered().use { AttachmentArchive.read(it, File(cache, "restore-${java.util.UUID.randomUUID()}")) })
        } catch (error: java.nio.charset.CharacterCodingException) { throw IllegalArgumentException("Keine unterstützte Gimbo-Kalender-Sicherung.", error) }
        finally { temp.delete() }
    }

    fun open(context: Context, uri: Uri, password: CharArray): Opened =
        (context.contentResolver.openInputStream(uri) ?: error("Datei kann nicht geöffnet werden.")).use { open(it.buffered(), password, context.cacheDir) }
}

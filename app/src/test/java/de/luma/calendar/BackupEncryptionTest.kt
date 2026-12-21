package de.luma.calendar

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import de.luma.calendar.data.*
import de.luma.calendar.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = CalendarApplication::class)
class BackupEncryptionTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val password = "richtig-geheim".toCharArray()
    private val fast get() = BackupCrypto.derive(password.copyOf(), iterations = 100_000)
    private fun seal(plain: ByteArray, kind: Int = BackupCrypto.KIND_JSON) = java.io.ByteArrayOutputStream().also { out -> BackupCrypto.encrypt(out, fast, kind).use { it.write(plain) } }.toByteArray()
    private fun open(sealed: ByteArray, secret: CharArray = password.copyOf(), limit: Long = Long.MAX_VALUE): Pair<Int, ByteArray> {
        val out = ByteArrayOutputStream()
        val kind = BackupCrypto.decrypt(ByteArrayInputStream(sealed), out, secret) { limit }
        return kind to out.toByteArray()
    }
    private fun message(block: () -> Unit): String = try { block(); fail("expected failure"); "" } catch (error: IllegalArgumentException) { error.message.orEmpty() }

    @Before fun clear() = runBlocking {
        (context.applicationContext as CalendarApplication).scope.cancel()
        (context.applicationContext as CalendarApplication).deviceConnections.close()
        AutoBackupKey.wrappingKey = { javax.crypto.spec.SecretKeySpec(ByteArray(32) { 7 }, "AES") }
        context.getSharedPreferences("auto-backup-key", 0).edit().clear().commit()
        Unit
    }

    @Test fun roundTripKeepsEveryByteAcrossChunkBoundaries() {
        val random = java.util.Random(4)
        for (size in listOf(0, 1, BackupCrypto.CHUNK - 1, BackupCrypto.CHUNK, BackupCrypto.CHUNK + 1, 3 * BackupCrypto.CHUNK + 123)) {
            val plain = ByteArray(size).also(random::nextBytes)
            val sealed = seal(plain, BackupCrypto.KIND_ZIP)
            assertTrue(BackupCrypto.isEncrypted(sealed))
            assertEquals(53 + size + (size / BackupCrypto.CHUNK + 1) * 16 - (if (size > 0 && size % BackupCrypto.CHUNK == 0) 16 else 0), sealed.size)
            val (kind, back) = open(sealed)
            assertEquals(BackupCrypto.KIND_ZIP, kind)
            assertArrayEquals("size $size", plain, back)
        }
        val text = "{\"format\":\"luma-calendar\"}".toByteArray()
        assertNotEquals(seal(text).toList(), seal(text).toList())
    }

    @Test fun wrongPasswordIsReportedClearlyWithoutWritingAnything() {
        val sealed = seal("geheime Termine".toByteArray())
        val out = ByteArrayOutputStream()
        try { BackupCrypto.decrypt(ByteArrayInputStream(sealed), out, "falsch-falsch".toCharArray()) { Long.MAX_VALUE }; fail() }
        catch (error: WrongBackupPassword) { assertEquals("Falsches Passwort.", error.message) }
        assertEquals(0, out.size())
    }

    @Test fun damagedOrTruncatedFilesFailWithAClearMessage() {
        val plain = ByteArray(2 * BackupCrypto.CHUNK + 50) { it.toByte() }
        val sealed = seal(plain)
        val broken = "Die verschlüsselte Sicherung ist beschädigt."
        assertEquals(broken, message { open(sealed.copyOf().also { it[it.size - 30] = (it[it.size - 30] + 1).toByte() }) })
        assertEquals(broken, message { open(sealed.copyOf().also { it[80] = (it[80] + 1).toByte() }) })
        assertEquals(broken, message { open(sealed.copyOf(sealed.size - 1)) })
        val header = sealed.size - (2 * (BackupCrypto.CHUNK + 16) + 50 + 16)
        assertEquals(broken, message { open(sealed.copyOf(header + 2 * (BackupCrypto.CHUNK + 16))) })
        assertEquals(broken, message { open(sealed.copyOf(header)) })
        assertEquals(broken, message { open(sealed.copyOf(20)) })
        assertEquals("Diese Sicherung stammt aus einer neueren App-Version.", message { open(sealed.copyOf().also { it[8] = 9 }) })
        assertEquals(broken, message { open(sealed.copyOf().also { it[9] = 7 }) })
        assertEquals("Die Datei ist zu groß.", message { open(sealed, limit = BackupCrypto.CHUNK.toLong()) })
        assertEquals("Keine unterstützte Gimbo-Kalender-Sicherung.", message { open("{\"format\":\"luma-calendar\",\"version\":7}".toByteArray() + ByteArray(80)) })
    }

    @Test fun encryptedJsonBackupRestoresAndOldPlainBackupsStayReadable() {
        val events = listOf(Event(id = 3, title = "Zahnarzt", start = "2026-12-21T09:00", end = "2026-12-21T10:00"))
        val text = CalendarFiles.backup(events, tasks = listOf(CalendarTask(id = 5, title = "Steuer", due = "2026-12-22")))
        assertFalse(BackupCrypto.isEncrypted(text.toByteArray()))
        assertEquals("Zahnarzt", CalendarFiles.readCalendarBackup(text).events.single().title)
        val sealed = ByteArrayOutputStream().also { EncryptedBackups.writeJson(it, text, password.copyOf()) }.toByteArray()
        assertFalse(String(sealed, Charsets.ISO_8859_1).contains("Zahnarzt"))
        val opened = EncryptedBackups.open(ByteArrayInputStream(sealed), password.copyOf(), context.cacheDir)
        assertTrue(opened is EncryptedBackups.Json)
        assertEquals("Zahnarzt", opened.backup.events.single().title)
        assertEquals("Steuer", opened.backup.tasks.single().title)
        assertEquals("Das Passwort braucht mindestens 8 Zeichen.", message { EncryptedBackups.writeJson(ByteArrayOutputStream(), text, "kurz".toCharArray()) })
        assertTrue(runCatching { EncryptedBackups.open(ByteArrayInputStream(sealed), "falsch-falsch".toCharArray(), context.cacheDir) }.exceptionOrNull() is WrongBackupPassword)
        assertTrue(context.cacheDir.listFiles().orEmpty().none { it.name.startsWith("unlock") })
    }

    @Test fun automaticBackupKeyIsWrappedAndProducesAnArchiveThePasswordOpens() = runBlocking {
        val db = CalendarDatabase.get(context)
        db.events().all().forEach { db.events().delete(it.id) }
        db.events().insert(Event(title = "Urlaub", start = "2026-12-24T00:00", end = "2026-12-25T00:00", allDay = true))
        assertNull(AutoBackupKey.secret(context))
        AutoBackupKey.set(context, password.copyOf())
        assertTrue(AutoBackupKey.enabled(context))
        val stored = context.getSharedPreferences("auto-backup-key", 0).all.values.joinToString()
        assertFalse(stored.contains(String(password)))
        val secret = AutoBackupKey.secret(context)!!
        val sealed = ByteArrayOutputStream().also { out -> BackupCrypto.encrypt(out, secret, BackupCrypto.KIND_ZIP).use { AttachmentArchive.write(context, it) } }.toByteArray()
        secret.wipe()
        val opened = EncryptedBackups.open(ByteArrayInputStream(sealed), password.copyOf(), context.cacheDir)
        assertTrue(opened is EncryptedBackups.Archive)
        assertEquals("Urlaub", opened.backup.events.single().title)
        (opened as EncryptedBackups.Archive).read.discard()
        assertTrue(runCatching { EncryptedBackups.open(ByteArrayInputStream(sealed), "anderes-pw".toCharArray(), context.cacheDir) }.exceptionOrNull() is WrongBackupPassword)
        AutoBackupKey.wrappingKey = { javax.crypto.spec.SecretKeySpec(ByteArray(32) { 9 }, "AES") }
        assertTrue(runCatching { AutoBackupKey.secret(context) }.exceptionOrNull() is IllegalStateException)
        AutoBackupKey.clear(context)
        assertFalse(AutoBackupKey.enabled(context)); assertNull(AutoBackupKey.secret(context))
        assertEquals("Das Passwort braucht mindestens 8 Zeichen.", runCatching { AutoBackupKey.set(context, "kurz".toCharArray()) }.exceptionOrNull()?.message)
        db.events().all().forEach { db.events().delete(it.id) }
    }

    @Test fun importAsksForThePasswordAndKeepsAskingAfterAWrongOne() = runBlocking {
        val file = File(context.cacheDir, "probe${BackupCrypto.EXTENSION}")
        file.outputStream().use { EncryptedBackups.writeJson(it, CalendarFiles.backup(listOf(Event(id = 1, title = "Kino", start = "2026-12-27T20:00", end = "2026-12-27T22:00"))), password.copyOf()) }
        val model = CalendarViewModel(context.applicationContext as android.app.Application)
        model.prepareImport(android.net.Uri.fromFile(file))
        withTimeout(30_000) { model.state.first { it.unlockBackup && !it.busy } }
        assertNull(model.state.value.pendingImport)
        model.unlockImport("falsch-falsch".toCharArray())
        withTimeout(30_000) { model.state.first { it.unlockError != null && !it.busy } }
        assertTrue(model.state.value.unlockBackup); assertNull(model.state.value.pendingImport)
        model.unlockImport(password.copyOf())
        val state = withTimeout(30_000) { model.state.first { it.pendingImport != null && !it.busy } }
        assertFalse(state.unlockBackup); assertNull(state.unlockError)
        assertEquals("Kino", state.pendingImport!!.events.single().title)
        model.dismissImport(); file.delete()
        Unit
    }

    @Test fun rotationKeepsEncryptedAndPlainAutoBackupsTogether() {
        val names = listOf("2026-12-01.zip", "2026-12-08.gimbo", "2026-12-15.zip", "2026-12-22.gimbo", "2026-12-29.gimbo").map { "Gimbo-Kalender-auto-$it" } + "Urlaub.gimbo"
        assertEquals(listOf("Gimbo-Kalender-auto-2026-12-01.zip"), AutoBackup.stale(names))
        assertEquals(listOf(null, "Das Passwort braucht mindestens 8 Zeichen.", "Die Passwörter stimmen nicht überein."), listOf(de.luma.calendar.ui.passwordProblem("12345678", "12345678"), de.luma.calendar.ui.passwordProblem("1234567", "1234567"), de.luma.calendar.ui.passwordProblem("12345678", "12345679")))
    }
}

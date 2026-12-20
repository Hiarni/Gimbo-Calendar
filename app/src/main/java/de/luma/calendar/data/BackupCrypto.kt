package de.luma.calendar.data

import java.io.*
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

class WrongBackupPassword : IllegalArgumentException("Falsches Passwort.")

object BackupCrypto {
    const val KIND_JSON = 1
    const val KIND_ZIP = 2
    const val ITERATIONS = 600_000
    const val MIN_PASSWORD = 8
    const val EXTENSION = ".gimbo"
    internal const val CHUNK = 1 shl 18
    private const val VERSION = 1
    private const val TAG = 16
    private const val NONCE = 7
    private val MAGIC = "GIMBOENC".toByteArray(Charsets.US_ASCII)
    private val ITERATION_RANGE = 100_000..10_000_000
    private const val CORRUPT = "Die verschlüsselte Sicherung ist beschädigt."
    private val random by lazy { SecureRandom() }

    class Secret internal constructor(val salt: ByteArray, val iterations: Int, internal val master: ByteArray) {
        internal fun key(): SecretKeySpec = SecretKeySpec(hmac(master, "gimbo-backup-key"), "AES")
        internal fun check(): ByteArray = hmac(master, "gimbo-backup-check").copyOf(16)
        fun wipe() = master.fill(0)
    }

    fun derive(password: CharArray, salt: ByteArray = ByteArray(16).also(random::nextBytes), iterations: Int = ITERATIONS): Secret {
        require(password.isNotEmpty()) { "Bitte ein Passwort eingeben." }
        require(salt.size == 16 && iterations in ITERATION_RANGE) { CORRUPT }
        val spec = PBEKeySpec(password, salt, iterations, 256)
        try { return Secret(salt.copyOf(), iterations, SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded) } finally { spec.clearPassword() }
    }
    internal fun restore(salt: ByteArray, iterations: Int, master: ByteArray) = Secret(salt.copyOf(), iterations, master.copyOf())

    fun isEncrypted(head: ByteArray): Boolean = head.size >= MAGIC.size && MessageDigest.isEqual(head.copyOf(MAGIC.size), MAGIC)
    fun isEncrypted(input: InputStream): Boolean {
        val head = ByteArray(MAGIC.size); var read = 0
        while (read < head.size) { val n = input.read(head, read, head.size - read); if (n < 0) break; read += n }
        return read == head.size && isEncrypted(head)
    }

    fun encrypt(output: OutputStream, secret: Secret, kind: Int): OutputStream = Sealing(output, secret, kind)
    fun encrypt(plain: ByteArray, secret: Secret, kind: Int): ByteArray = ByteArrayOutputStream(plain.size + plain.size / CHUNK * TAG + 128).also { out -> encrypt(out, secret, kind).use { it.write(plain) } }.toByteArray()

    class Header internal constructor(val kind: Int, val iterations: Int, val salt: ByteArray, internal val nonce: ByteArray, internal val check: ByteArray, internal val bytes: ByteArray)
    fun header(input: InputStream): Header {
        val data = DataInputStream(input)
        val bytes = ByteArray(MAGIC.size + 2 + 4 + 16 + NONCE + 16)
        try { data.readFully(bytes) } catch (_: EOFException) { throw IllegalArgumentException(CORRUPT) }
        require(isEncrypted(bytes)) { "Keine unterstützte Gimbo-Kalender-Sicherung." }
        val view = DataInputStream(ByteArrayInputStream(bytes, MAGIC.size, bytes.size - MAGIC.size))
        val version = view.readUnsignedByte()
        require(version <= VERSION) { "Diese Sicherung stammt aus einer neueren App-Version." }
        require(version == VERSION) { CORRUPT }
        val kind = view.readUnsignedByte(); val iterations = view.readInt()
        require(kind == KIND_JSON || kind == KIND_ZIP) { CORRUPT }
        require(iterations in ITERATION_RANGE) { CORRUPT }
        val salt = ByteArray(16).also(view::readFully); val nonce = ByteArray(NONCE).also(view::readFully); val check = ByteArray(16).also(view::readFully)
        return Header(kind, iterations, salt, nonce, check, bytes)
    }

    fun decrypt(input: InputStream, output: OutputStream, password: CharArray, limit: (Int) -> Long): Int {
        val head = header(input)
        val secret = derive(password, head.salt, head.iterations)
        try { return decrypt(input, output, head, secret, limit(head.kind)) } finally { secret.wipe() }
    }
    fun decrypt(input: InputStream, output: OutputStream, head: Header, secret: Secret, limit: Long): Int {
        if (!MessageDigest.isEqual(secret.check(), head.check) || !secret.salt.contentEquals(head.salt) || secret.iterations != head.iterations) throw WrongBackupPassword()
        val key = secret.key()
        val source = PushbackInputStream(input, 1)
        val buffer = ByteArray(CHUNK + TAG); var index = 0L; var total = 0L
        while (true) {
            var filled = 0
            while (filled < buffer.size) { val n = source.read(buffer, filled, buffer.size - filled); if (n < 0) break; filled += n }
            val last = filled < buffer.size || source.read().let { next -> if (next >= 0) source.unread(next); next < 0 }
            require(filled >= TAG && index <= 0xFFFFFFFFL) { CORRUPT }
            val plain = try { cipher(Cipher.DECRYPT_MODE, key, head, index, last).doFinal(buffer, 0, filled) } catch (_: AEADBadTagException) { throw IllegalArgumentException(CORRUPT) }
            total += plain.size
            require(total <= limit) { "Die Datei ist zu groß." }
            output.write(plain)
            if (last) return head.kind
            index++
        }
    }

    private fun cipher(mode: Int, key: SecretKeySpec, head: Header, index: Long, last: Boolean): Cipher {
        val iv = ByteArray(12); head.nonce.copyInto(iv)
        iv[7] = (index ushr 24).toByte(); iv[8] = (index ushr 16).toByte(); iv[9] = (index ushr 8).toByte(); iv[10] = index.toByte(); iv[11] = if (last) 1 else 0
        return Cipher.getInstance("AES/GCM/NoPadding").apply { init(mode, key, GCMParameterSpec(TAG * 8, iv)); updateAAD(head.bytes) }
    }
    private fun hmac(key: ByteArray, label: String): ByteArray = Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(key, "HmacSHA256")); doFinal(label.toByteArray(Charsets.US_ASCII)) }

    private class Sealing(private val out: OutputStream, secret: Secret, kind: Int) : OutputStream() {
        private val head: Header
        private val key = secret.key()
        private val buffer = ByteArray(CHUNK)
        private var filled = 0
        private var index = 0L
        private var closed = false
        init {
            require(kind == KIND_JSON || kind == KIND_ZIP)
            val nonce = ByteArray(NONCE).also(random::nextBytes); val check = secret.check()
            val bytes = ByteArrayOutputStream().also { b -> DataOutputStream(b).run { write(MAGIC); writeByte(VERSION); writeByte(kind); writeInt(secret.iterations); write(secret.salt); write(nonce); write(check); flush() } }.toByteArray()
            head = Header(kind, secret.iterations, secret.salt, nonce, check, bytes)
            out.write(bytes)
        }
        private fun seal(last: Boolean) {
            check(index <= 0xFFFFFFFFL) { "Die Datei ist zu groß." }
            out.write(cipher(Cipher.ENCRYPT_MODE, key, head, index++, last).doFinal(buffer, 0, filled)); filled = 0
        }
        override fun write(b: Int) { write(byteArrayOf(b.toByte()), 0, 1) }
        override fun write(b: ByteArray, off: Int, len: Int) {
            check(!closed) { "Datei kann nicht geöffnet werden." }
            var offset = off; var remaining = len
            while (remaining > 0) {
                if (filled == buffer.size) seal(false)
                val n = minOf(remaining, buffer.size - filled)
                System.arraycopy(b, offset, buffer, filled, n); filled += n; offset += n; remaining -= n
            }
        }
        override fun flush() = out.flush()
        override fun close() {
            if (closed) return
            closed = true
            try { seal(true); out.flush() } finally { buffer.fill(0); out.close() }
        }
    }
}

package de.luma.calendar.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

object AutoBackupKey {
    const val MISSING = "Der Schlüssel der verschlüsselten Sicherung fehlt. Bitte das Passwort neu setzen."
    private const val ALIAS = "gimbo-auto-backup"
    private const val STORE = "AndroidKeyStore"
    internal var wrappingKey: (create: Boolean) -> SecretKey? = ::keystoreKey
    private fun prefs(context: Context) = context.getSharedPreferences("auto-backup-key", Context.MODE_PRIVATE)

    fun enabled(context: Context): Boolean = prefs(context).contains("wrapped")

    @Synchronized fun set(context: Context, password: CharArray) {
        require(password.size >= BackupCrypto.MIN_PASSWORD) { "Das Passwort braucht mindestens 8 Zeichen." }
        val secret = BackupCrypto.derive(password)
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, wrappingKey(true) ?: error("Der Android-Schlüsselspeicher ist nicht verfügbar.")) }
            val wrapped = cipher.iv + cipher.doFinal(secret.master)
            check(prefs(context).edit().putString("wrapped", encode(wrapped)).putString("salt", encode(secret.salt)).putInt("iterations", secret.iterations).commit())
        } finally { secret.wipe() }
    }

    @Synchronized fun clear(context: Context) {
        prefs(context).edit().clear().commit()
        runCatching { KeyStore.getInstance(STORE).apply { load(null) }.deleteEntry(ALIAS) }
    }

    @Synchronized fun secret(context: Context): BackupCrypto.Secret? {
        val prefs = prefs(context)
        val wrapped = prefs.getString("wrapped", null) ?: return null
        return try {
            val bytes = decode(wrapped); val salt = decode(prefs.getString("salt", null)!!)
            require(bytes.size > 12)
            val key = wrappingKey(false) ?: throw IllegalStateException()
            val master = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, bytes, 0, 12)) }.doFinal(bytes, 12, bytes.size - 12)
            try { BackupCrypto.restore(salt, prefs.getInt("iterations", BackupCrypto.ITERATIONS), master) } finally { master.fill(0) }
        } catch (error: Exception) { throw IllegalStateException(MISSING, error) }
    }

    private fun encode(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.NO_WRAP)
    private fun decode(text: String) = Base64.decode(text, Base64.NO_WRAP)

    private fun keystoreKey(create: Boolean): SecretKey? {
        val store = KeyStore.getInstance(STORE).apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        if (!create) return null
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE).apply {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
        }.generateKey()
    }
}

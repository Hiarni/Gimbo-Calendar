package de.luma.calendar.model

internal fun sha256(text: String): ByteArray = java.security.MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
internal fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it.toInt() and 255) }
internal fun hashLong(text: String): Long = java.nio.ByteBuffer.wrap(sha256(text)).long

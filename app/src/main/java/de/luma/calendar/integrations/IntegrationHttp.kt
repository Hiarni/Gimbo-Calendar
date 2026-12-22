package de.luma.calendar.integrations

import de.luma.calendar.data.HolidayStore
import java.net.URL
import javax.net.ssl.HttpsURLConnection

object IntegrationHttp {
    val AGENT = "Gimbo-Kalender/${de.luma.calendar.BuildConfig.VERSION_NAME} (+https://github.com/Hiarni/Gimbo-Calendar)"
    fun download(url: String, error: String = "Daten konnten nicht geladen werden. Bereits gespeicherte Daten bleiben erhalten.", missing: String? = null): String = fetch(url, error, missing).body!!
    fun fetch(url: String, error: String, missing: String? = null, modifiedSince: String? = null): HttpResult {
        val connection = URL(url).openConnection() as HttpsURLConnection
        connection.connectTimeout = 15000; connection.readTimeout = 15000; connection.instanceFollowRedirects = false
        connection.setRequestProperty("User-Agent", AGENT); connection.setRequestProperty("Accept", "application/json")
        modifiedSince?.let { connection.setRequestProperty("If-Modified-Since", it) }
        try {
            val code = connection.responseCode
            if (missing != null) check(code != 400 && code != 404) { missing }
            val expires = connection.getHeaderFieldDate("Expires", 0L).takeIf { it > 0L }?.let(java.time.Instant::ofEpochMilli); val modified = connection.getHeaderField("Last-Modified")
            if (code == 304 && modifiedSince != null) return HttpResult(code, null, expires, modified)
            check(code == 200 || code == 203) { error }
            return HttpResult(code, connection.inputStream.use { String(AttachmentStore.bounded(it, HolidayStore.MAX_BYTES, error), Charsets.UTF_8) }, expires, modified)
        } catch (e: java.io.IOException) { throw IllegalStateException(error, e) } finally { connection.disconnect() }
    }
}

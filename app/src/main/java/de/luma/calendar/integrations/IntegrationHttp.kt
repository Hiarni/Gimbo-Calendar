package de.luma.calendar.integrations

import de.luma.calendar.data.HolidayStore
import java.net.URL
import javax.net.ssl.HttpsURLConnection

object IntegrationHttp {
    val AGENT = "Gimbo-Kalender/${de.luma.calendar.BuildConfig.VERSION_NAME} (+https://github.com/Hiarni/Gimbo-Calendar)"
    fun download(url: String, error: String = "Daten konnten nicht geladen werden. Bereits gespeicherte Daten bleiben erhalten.", missing: String? = null): String {
        val connection = URL(url).openConnection() as HttpsURLConnection
        connection.connectTimeout = 15000; connection.readTimeout = 15000; connection.instanceFollowRedirects = false
        connection.setRequestProperty("User-Agent", AGENT); connection.setRequestProperty("Accept", "application/json")
        try {
            if (missing != null) check(connection.responseCode != 400 && connection.responseCode != 404) { missing }
            check(connection.responseCode == 200) { error }
            return connection.inputStream.use { HolidayStore.boundedText(it) }
        } catch (e: java.io.IOException) { throw IllegalStateException(error, e) } finally { connection.disconnect() }
    }
}

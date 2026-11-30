package de.luma.calendar.integrations

import android.content.Context
import android.location.*
import android.os.*
import android.util.AtomicFile
import de.luma.calendar.data.HolidayStore
import kotlinx.coroutines.*
import org.json.*
import java.io.File
import java.time.*
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class WeatherPoint(val latitude: Double, val longitude: Double) {
    fun checked() = also { require(latitude.isFinite() && longitude.isFinite() && latitude in -90.0..90.0 && longitude in -180.0..180.0) { "Breitengrad: −90 bis 90; Längengrad: −180 bis 180." } }
    val key get() = String.format(Locale.US, "%.4f,%.4f", latitude, longitude)
}
data class HttpResult(val code: Int, val body: String?, val expires: Instant?, val lastModified: String?)
data class WeatherForecast(val point: WeatherPoint, val date: LocalDate, val zone: String, val minimum: Double, val maximum: Double, val rain: Double?, val from: Instant, val until: Instant, val fetched: Instant)

class WeatherStore(context: Context, private val request: (String, String?) -> HttpResult) {
    constructor(context: Context) : this(context, { url: String, since: String? -> httpRequest(url, since) })
    constructor(context: Context, download: (String) -> String) : this(context, { url: String, _: String? -> HttpResult(200, download(url), null, null) })
    private val directory = File(context.filesDir, "weather").apply { mkdirs() }
    private fun file(point: WeatherPoint, date: LocalDate, zone: String) = AtomicFile(File(directory, java.util.UUID.nameUUIDFromBytes("${point.key}/$date/$zone".toByteArray()).toString() + ".json"))
    fun read(point: WeatherPoint, date: LocalDate, zone: String): WeatherForecast? = synchronized(lock) { runCatching {
        val root = JSONObject(file(point.checked(), date, zone).openRead().use { HolidayStore.boundedText(it) })
        parse(root.getJSONObject("data").toString(), point, date, zone, Instant.parse(root.getString("fetched")))
    }.getOrNull() }
    fun fetch(point: WeatherPoint, date: LocalDate, zone: String): WeatherForecast {
        point.checked(); ZoneId.of(zone); require(date.year in 1900..2100)
        val cached = synchronized(lock) { runCatching { JSONObject(file(point, date, zone).openRead().use { HolidayStore.boundedText(it) }) }.getOrNull() }
        val now = Instant.now(); val expires = cached?.optString("expires").orEmpty().let { runCatching { Instant.parse(it) }.getOrNull() }
        val modified = cached?.optString("lastModified").orEmpty().takeIf { it.isNotEmpty() }
        if (cached != null && expires != null && now < expires) runCatching { return parse(cached.getJSONObject("data").toString(), point, date, zone, Instant.parse(cached.getString("fetched"))) }
        val coords = point.key.split(','); val result = request("https://api.met.no/weatherapi/locationforecast/2.0/compact?lat=${coords[0]}&lon=${coords[1]}", modified)
        val text = if (result.code == 304 && cached != null) cached.getJSONObject("data").toString() else result.body ?: error("Wetter konnte nicht geladen werden. Gespeicherte Daten bleiben erhalten.")
        val forecast = parse(text, point, date, zone, now)
        val wrapper = JSONObject().put("fetched", now.toString()).put("data", JSONObject(text)); result.expires?.let { wrapper.put("expires", it.toString()) }; (result.lastModified ?: modified)?.let { wrapper.put("lastModified", it) }
        val bytes = wrapper.toString().toByteArray(); require(bytes.size <= HolidayStore.MAX_BYTES)
        synchronized(lock) { val cache = file(point, date, zone); val out = cache.startWrite(); try { out.write(bytes); cache.finishWrite(out) } catch (e: Exception) { cache.failWrite(out); throw e }
            directory.listFiles().orEmpty().filter { it.extension == "json" }.sortedByDescending { it.lastModified() }.drop(8).forEach { AtomicFile(it).delete() }
        }
        return forecast
    }
    fun clear() = synchronized(lock) { directory.listFiles().orEmpty().forEach { it.delete() } }
    companion object {
        private val lock = Any()
        fun parse(text: String, point: WeatherPoint, date: LocalDate, zone: String, fetched: Instant): WeatherForecast {
            point.checked(); val timeZone = ZoneId.of(zone); require(text.toByteArray().size <= HolidayStore.MAX_BYTES)
            val array = JSONObject(text).getJSONObject("properties").getJSONArray("timeseries"); require(array.length() in 1..1000)
            val rows = (0 until array.length()).map { array.getJSONObject(it) }.filter { Instant.parse(it.getString("time")).atZone(timeZone).toLocalDate() == date }.sortedBy { it.getString("time") }
            require(rows.isNotEmpty()) { "Für dieses Datum ist noch keine Wettervorhersage verfügbar." }
            val temperatures = rows.map { it.getJSONObject("data").getJSONObject("instant").getJSONObject("details").getDouble("air_temperature").also { value -> require(value.isFinite() && value in -100.0..70.0) } }

            var next = Instant.MIN; var rain = 0.0; var rainKnown = false
            rows.forEach { r -> val time = Instant.parse(r.getString("time")); if (time >= next) {
                val data = r.getJSONObject("data"); val hours = listOf(1, 6).firstOrNull { data.optJSONObject("next_${it}_hours") != null }
                if (hours != null) { val details = data.getJSONObject("next_${hours}_hours").getJSONObject("details"); val end = time.plusSeconds(hours * 3600L)
                    if (details.has("precipitation_amount") && end <= date.plusDays(1).atStartOfDay(timeZone).toInstant()) { val amount = details.getDouble("precipitation_amount"); require(amount.isFinite() && amount in 0.0..1000.0); rain += amount; rainKnown = true; next = end } }
            } }
            return WeatherForecast(point, date, zone, temperatures.min(), temperatures.max(), rain.takeIf { rainKnown }, Instant.parse(rows.first().getString("time")), Instant.parse(rows.last().getString("time")), fetched)
        }
        private fun httpRequest(url: String, modifiedSince: String?): HttpResult {
            val connection = java.net.URL(url).openConnection() as javax.net.ssl.HttpsURLConnection
            connection.connectTimeout = 15000; connection.readTimeout = 15000; connection.instanceFollowRedirects = false
            connection.setRequestProperty("User-Agent", "Gimbo-Kalender/${de.luma.calendar.BuildConfig.VERSION_NAME} (+https://github.com/Hiarni/Gimbo-Calendar)")
            connection.setRequestProperty("Accept", "application/json"); modifiedSince?.let { connection.setRequestProperty("If-Modified-Since", it) }
            try {
                val code = connection.responseCode; val expires = connection.getHeaderFieldDate("Expires", 0L).takeIf { it > 0L }?.let(Instant::ofEpochMilli); val modified = connection.getHeaderField("Last-Modified")
                if (code == 304 && modifiedSince != null) return HttpResult(code, null, expires, modified)
                check(code in setOf(200, 203)) { "Wetter konnte nicht geladen werden. Gespeicherte Daten bleiben erhalten." }; return HttpResult(code, connection.inputStream.use { HolidayStore.boundedText(it) }, expires, modified)
            }
            catch (e: java.io.IOException) { throw IllegalStateException("Wetter konnte nicht geladen werden. Gespeicherte Daten bleiben erhalten.", e) } finally { connection.disconnect() }
        }
        fun providers(sdk: Int, fine: Boolean): List<String> = listOfNotNull(LocationManager.NETWORK_PROVIDER, if (sdk >= 31) "fused" else null, if (sdk >= 31 || fine) LocationManager.GPS_PROVIDER else null)
        suspend fun location(context: Context): WeatherPoint = withTimeout(12000) {
            if (androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.ACCESS_COARSE_LOCATION) != android.content.pm.PackageManager.PERMISSION_GRANTED) throw SecurityException("Standortfreigabe erforderlich.")
            val manager = context.getSystemService(LocationManager::class.java)
            val fine = androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED
            val provider = requireNotNull(providers(Build.VERSION.SDK_INT, fine).firstOrNull { runCatching { manager.isProviderEnabled(it) }.getOrDefault(false) }) { "Kein Standort verfügbar. Koordinaten bitte eingeben." }
            suspendCancellableCoroutine { continuation ->
                fun result(location: Location?) { if (continuation.isActive) { if (location == null) continuation.resumeWithException(IllegalStateException("Kein Standort verfügbar. Koordinaten bitte eingeben.")) else continuation.resume(WeatherPoint(location.latitude, location.longitude).checked()) } }
                if (Build.VERSION.SDK_INT >= 30) {
                    val signal = CancellationSignal(); continuation.invokeOnCancellation { signal.cancel() }
                    try { manager.getCurrentLocation(provider, signal, context.mainExecutor, ::result) } catch (e: Exception) { if (continuation.isActive) continuation.resumeWithException(e) }
                } else {
                    val listener = object : LocationListener { override fun onLocationChanged(location: Location) { manager.removeUpdates(this); result(location) }; @Deprecated("Legacy API") override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {} }
                    continuation.invokeOnCancellation { manager.removeUpdates(listener) }
                    try { @Suppress("DEPRECATION") manager.requestSingleUpdate(provider, listener, Looper.getMainLooper()) } catch (e: Exception) { if (continuation.isActive) continuation.resumeWithException(e) }
                }
            }
        }
    }
}

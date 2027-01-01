package de.luma.calendar.integrations

import android.content.Context
import androidx.work.*
import de.luma.calendar.data.*
import de.luma.calendar.i18n.*
import de.luma.calendar.model.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.net.URL
import java.util.concurrent.TimeUnit
import javax.net.ssl.HttpsURLConnection

class Fetched(val body: ByteArray?, val etag: String? = null, val modified: String? = null)
fun interface SubscriptionFetcher { fun fetch(url: String, etag: String?, modified: String?): Fetched }

object SubscriptionHttp : SubscriptionFetcher {
    const val MAX_BYTES = 5 * 1024 * 1024
    const val TOO_LARGE = "Die Abo-Datei ist zu groß (maximal 5 MB)."
    const val UNREACHABLE = "Der Abo-Link ist gerade nicht erreichbar. Der bisherige Stand bleibt erhalten."
    const val DENIED = "Der Server verweigert den Zugriff auf dieses Abo."
    const val MISSING = "Unter diesem Link gibt es keinen Kalender."
    const val SERVER = "Der Server meldet einen Fehler. Später erneut versuchen."
    const val TIMEOUT = "Der Abruf hat zu lange gedauert. Später erneut versuchen."
    private const val DEADLINE = 60_000L
    internal fun nextLocation(current: String, location: String): String {
        val next = if (location.startsWith("webcal://", ignoreCase = true) || location.startsWith("webcals://", ignoreCase = true)) location else URL(URL(current), location).toString()
        require(!next.startsWith("http:", ignoreCase = true)) { SubscriptionLinks.HTTPS_ONLY }
        return SubscriptionLinks.normalize(next)
    }
    internal fun failure(code: Int) = when (code) { 401, 403 -> DENIED; 404, 410 -> MISSING; in 400..599 -> SERVER; else -> UNREACHABLE }
    override fun fetch(url: String, etag: String?, modified: String?): Fetched {
        var current = SubscriptionLinks.normalize(url)
        val started = System.nanoTime()
        repeat(6) {
            val connection = URL(current).openConnection() as? HttpsURLConnection ?: throw IllegalArgumentException(SubscriptionLinks.HTTPS_ONLY)
            connection.connectTimeout = 15000; connection.readTimeout = 20000; connection.instanceFollowRedirects = false; connection.useCaches = false
            connection.setRequestProperty("User-Agent", IntegrationHttp.AGENT)
            connection.setRequestProperty("Accept", "text/calendar, text/plain;q=0.8, */*;q=0.5")
            etag?.let { connection.setRequestProperty("If-None-Match", it) }; modified?.let { connection.setRequestProperty("If-Modified-Since", it) }
            try {
                when (val code = connection.responseCode) {
                    200 -> {
                        require(connection.contentLengthLong <= MAX_BYTES) { TOO_LARGE }
                        val body = connection.inputStream.use { input ->
                            val output = java.io.ByteArrayOutputStream(); val buffer = ByteArray(16384)
                            while (true) {
                                val count = input.read(buffer); if (count < 0) break
                                require(output.size() + count <= MAX_BYTES) { TOO_LARGE }
                                check(System.nanoTime() - started <= DEADLINE * 1_000_000) { TIMEOUT }
                                output.write(buffer, 0, count)
                            }
                            output.toByteArray()
                        }
                        return Fetched(body, connection.getHeaderField("ETag")?.take(512), connection.getHeaderField("Last-Modified")?.take(128))
                    }
                    304 -> return Fetched(null, etag, modified)
                    301, 302, 303, 307, 308 -> {
                        current = nextLocation(current, connection.getHeaderField("Location") ?: error(SERVER))
                    }
                    else -> error(failure(code))
                }
            } catch (error: java.net.SocketTimeoutException) { throw IllegalStateException(TIMEOUT, error) }
            catch (error: java.io.IOException) { throw IllegalStateException(UNREACHABLE, error) }
            finally { connection.disconnect() }
        }
        error(SERVER)
    }
}

class SubscriptionSync(private val context: Context, private val database: CalendarDatabase = CalendarDatabase.get(context),
    private val fetcher: SubscriptionFetcher = SubscriptionHttp, private val clock: () -> Long = System::currentTimeMillis) {
    private val repository = SubscriptionRepository(database)
    private fun t(source: String) = AppLocale.wrap(context).text(source)
    private fun parse(body: ByteArray): Pair<String, CalendarBackup> {
        require(body.size <= SubscriptionHttp.MAX_BYTES) { SubscriptionHttp.TOO_LARGE }
        val text = IcsFiles.decode(body)
        return text to IcsFiles.read(text, untitled = t("Ohne Titel"))
    }

    suspend fun add(link: String, name: String, color: Long): Long = lock.withLock {
        val url = SubscriptionLinks.normalize(link)
        require(database.subscriptions().all().none { it.url == url }) { SubscriptionLinks.DUPLICATE }
        require(database.calendars().all().size < UserCalendar.MAX_COUNT) { "Maximal 100 Kalender." }
        val fetched = withContext(Dispatchers.IO) { fetcher.fetch(url, null, null) }
        val (text, feed) = parse(fetched.body ?: error(SubscriptionHttp.SERVER))
        val translate: (String) -> String = { t(it) }
        val wanted = name.trim().take(60).trim()
        val title = wanted.ifEmpty {
            val base = (SubscriptionLinks.calendarName(text) ?: java.net.URI(url).host.removePrefix("www.")).take(50).trim()
            val taken = database.calendars().all().map { it.displayName(translate).lowercase() }.toSet()
            (sequenceOf(base) + generateSequence(2) { it + 1 }.map { "$base ($it)" }).first { it.lowercase() !in taken }
        }
        val now = clock()
        repository.create(UserCalendar(name = title, color = color), url, feed, now, fetched.etag, fetched.modified, translate)
    }

    suspend fun refresh(calendarId: Long): SubscriptionRepository.Changes = lock.withLock { refreshLocked(calendarId) }

    suspend fun refreshAll(onlyNew: Boolean = false): Int = database.subscriptions().all().count { (calendarId) -> lock.withLock {
        val current = database.subscriptions().find(calendarId)
        if (current == null || onlyNew && current.checkedAt != 0L) false
        else try { refreshLocked(calendarId); false }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { true }
    } }

    suspend fun remove(calendarId: Long, preferred: Long): Long = lock.withLock {
        val fallback = repository.fallback(preferred) ?: error("Mindestens ein Kalender muss erhalten bleiben.")
        repository.remove(calendarId, fallback)
        fallback
    }

    private suspend fun refreshLocked(calendarId: Long): SubscriptionRepository.Changes {
        val subscription = database.subscriptions().find(calendarId) ?: error(SubscriptionRepository.REMOVED)
        val now = clock()
        try {
            val complete = subscription.error != SubscriptionRepository.PARTIAL
            val fetched = withContext(Dispatchers.IO) { fetcher.fetch(subscription.url, subscription.etag.takeIf { complete }, subscription.modified.takeIf { complete }) }
            val body = fetched.body ?: return SubscriptionRepository.Changes().also { repository.checked(calendarId, now, subscription.error?.takeIf { it == SubscriptionRepository.PARTIAL }) }
            val (_, feed) = parse(body)
            if (feed.events.isEmpty() && database.subscriptions().events(calendarId).isNotEmpty()) {
                if (subscription.error != SubscriptionRepository.EMPTY || now < subscription.checkedAt) return SubscriptionRepository.Changes(empty = true).also { repository.checked(calendarId, now, SubscriptionRepository.EMPTY) }
                if (now - subscription.checkedAt < 3_600_000L) return SubscriptionRepository.Changes(empty = true)
            }
            return repository.replace(calendarId, feed) { it.copy(etag = fetched.etag, modified = fetched.modified, updatedAt = now, checkedAt = now, error = SubscriptionRepository.PARTIAL.takeIf { feed.skipped > 0 }) }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (error: Exception) {
            val message = message(error)
            try { repository.checked(calendarId, now, message) } catch (cancelled: CancellationException) { throw cancelled } catch (_: Exception) { }
            throw IllegalStateException(message, error)
        }
    }

    companion object {
        private val lock = Mutex()
        const val FAILED = "Das Abo konnte nicht aktualisiert werden. Der bisherige Stand bleibt erhalten."
        private val own = setOf(SubscriptionHttp.TOO_LARGE, SubscriptionHttp.UNREACHABLE, SubscriptionHttp.DENIED, SubscriptionHttp.MISSING, SubscriptionHttp.SERVER, SubscriptionHttp.TIMEOUT,
            SubscriptionLinks.HTTPS_ONLY, SubscriptionLinks.INVALID, SubscriptionLinks.DUPLICATE, SubscriptionRepository.REMOVED)
        fun message(error: Throwable): String = error.message?.takeIf { it in own || it in LocalizedText.resources } ?: FAILED
    }
}

object SubscriptionSchedule {
    const val WORK = "calendar-subscriptions"
    private const val NOW = "calendar-subscriptions-now"
    fun configure(context: Context, subscriptions: List<CalendarSubscription>) {
        val work = try { WorkManager.getInstance(context) } catch (_: IllegalStateException) { return }
        if (subscriptions.isEmpty()) { work.cancelUniqueWork(WORK); work.cancelUniqueWork(NOW); return }
        val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED)
        work.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<SubscriptionWorker>(6, TimeUnit.HOURS, 2, TimeUnit.HOURS).setConstraints(network.setRequiresBatteryNotLow(true).build()).build())
        if (subscriptions.any { it.checkedAt == 0L }) work.enqueueUniqueWork(NOW, ExistingWorkPolicy.APPEND_OR_REPLACE,
            OneTimeWorkRequestBuilder<SubscriptionWorker>().setInputData(androidx.work.workDataOf(SubscriptionWorker.ONLY_NEW to true)).setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build())
    }
}

internal suspend fun synced(context: Context) {
    runCatching { de.luma.calendar.reminders.rebuildAll(context); de.luma.calendar.widget.CalendarWidgets.update(context) }
        .onFailure { if (it is CancellationException) throw it; android.util.Log.e("GimboCalendar", "Cannot refresh reminders after subscription sync", it) }
    de.luma.calendar.reminders.Notices.subscriptions(context, CalendarDatabase.get(context).subscriptions().all())
}

class SubscriptionWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result = try {
        val onlyNew = inputData.getBoolean(ONLY_NEW, false)
        if (!onlyNew || CalendarDatabase.get(applicationContext).subscriptions().all().any { it.checkedAt == 0L }) {
            SubscriptionSync(applicationContext).refreshAll(onlyNew)
            synced(applicationContext)
        }
        Result.success()
    } catch (cancelled: CancellationException) { throw cancelled }
    catch (_: Exception) { Result.success() }
    companion object { const val ONLY_NEW = "only-new" }
}

package de.luma.calendar.data

import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import de.luma.calendar.model.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.Locale

@Dao
interface SubscriptionDao {
    @Query("SELECT * FROM calendar_subscriptions ORDER BY calendarId") suspend fun all(): List<CalendarSubscription>
    @Query("SELECT * FROM calendar_subscriptions ORDER BY calendarId") fun observe(): Flow<List<CalendarSubscription>>
    @Query("SELECT * FROM calendar_subscriptions WHERE calendarId = :id") suspend fun find(id: Long): CalendarSubscription?
    @Query("SELECT EXISTS(SELECT 1 FROM calendar_subscriptions WHERE calendarId = :id)") suspend fun subscribed(id: Long): Boolean
    @Insert suspend fun insert(value: CalendarSubscription)
    @Update suspend fun update(value: CalendarSubscription): Int
    @Query("SELECT * FROM subscription_events WHERE calendarId = :id") suspend fun links(id: Long): List<SubscriptionEvent>
    @Insert suspend fun link(values: List<SubscriptionEvent>)
    @Query("SELECT * FROM subscription_events") suspend fun links(): List<SubscriptionEvent>
    @Query("DELETE FROM subscription_events WHERE calendarId = :id") suspend fun unlink(id: Long)
    @Query("SELECT * FROM events WHERE calendarId = :id") suspend fun events(id: Long): List<Event>
    @Query("SELECT * FROM event_exceptions WHERE eventId IN (SELECT id FROM events WHERE calendarId = :id)") suspend fun exceptions(id: Long): List<EventException>
    @Query("DELETE FROM events WHERE calendarId = :id") suspend fun deleteAllEvents(id: Long): Int
    @Query("DELETE FROM events WHERE id IN (:ids)") suspend fun deleteEvents(ids: List<Long>): Int
}

object SubscribedCalendars {
    val ids = MutableStateFlow<Set<Long>>(emptySet())
}

object SubscriptionLinks {
    const val INVALID = "Bitte einen gültigen Kalender-Link eingeben."
    const val HTTPS_ONLY = "Nur verschlüsselte Links (https) sind erlaubt."
    const val DUPLICATE = "Dieser Link ist bereits abonniert."
    val pending = MutableStateFlow<String?>(null)
    fun normalize(input: String): String {
        val text = input.trim()
        require(text.isNotEmpty() && text.length <= 2048 && text.none { it.isWhitespace() || it.isISOControl() }) { INVALID }
        val scheme = if ("://" in text) text.substringBefore("://").lowercase(Locale.ROOT) else ""
        val typed = if ("://" in text) text.substringAfter("://") else text
        val authority = typed.takeWhile { it != '/' && it != '?' && it != '#' }
        val rest = if (authority.all { it.code < 128 }) typed else try { java.net.IDN.toASCII(authority) + typed.drop(authority.length) } catch (error: IllegalArgumentException) { throw IllegalArgumentException(INVALID, error) }
        val secure = when (scheme) {
            "https", "webcal", "webcals" -> "https://$rest"
            "" -> if (rest.substringBefore('/').contains('.') && ':' !in rest.substringBefore('/')) "https://$rest" else throw IllegalArgumentException(INVALID)
            "http" -> throw IllegalArgumentException(HTTPS_ONLY)
            else -> throw IllegalArgumentException(INVALID)
        }.substringBefore('#')
        val uri = try { java.net.URI(secure) } catch (error: java.net.URISyntaxException) { throw IllegalArgumentException(INVALID, error) }
        val host = uri.host?.lowercase(Locale.ROOT)
        require(host != null && uri.rawUserInfo == null && (uri.port == -1 || uri.port in 1..65535)) { INVALID }
        require(host.trim('.').contains('.') || host.startsWith('[')) { INVALID }
        return "https://" + host + (if (uri.port == -1 || uri.port == 443) "" else ":${uri.port}") + uri.rawPath.orEmpty().ifEmpty { "/" } + (uri.rawQuery?.let { "?$it" } ?: "")
    }
    fun calendarName(text: String): String? = Regex("(?m)^X-WR-CALNAME(?:;[^:\\r\\n]*)?:([^\\r\\n]*)").find(text)?.groupValues?.get(1)
        ?.let { IcsFiles.unescape(it).replace('\n', ' ') }?.trim()?.take(60)?.trim()?.takeIf { it.isNotEmpty() }
    fun keys(feed: CalendarBackup): Map<Long, String> {
        val used = HashSet<String>()
        return feed.events.associate { event ->
            val base = feed.uids[event.id]?.let(::compact) ?: "~" + compact("${event.start}|${event.title}")
            var key = base; var suffix = 2
            while (!used.add(key)) key = "$base#${suffix++}"
            event.id to key
        }
    }
    private fun compact(value: String): String = if (value.length <= 200) value
        else "#" + de.luma.calendar.model.hex(de.luma.calendar.model.sha256(value))
}

private fun Event.keepingZone(before: Event?) = if (allDay && before != null) copy(zone = before.zone) else this

class SubscriptionRepository(private val database: CalendarDatabase) {
    data class Changes(val added: Int = 0, val changed: Int = 0, val removed: Int = 0, val total: Int = 0, val empty: Boolean = false)
    private val dao get() = database.subscriptions()

    suspend fun create(calendar: UserCalendar, url: String, feed: CalendarBackup, now: Long, etag: String? = null, modified: String? = null, translate: (String) -> String = { it }): Long = database.withTransaction {
        require(dao.all().none { it.url == url }) { SubscriptionLinks.DUPLICATE }
        val id = CalendarRepository(database).save(calendar.copy(id = 0, defaultCategory = null), translate)
        dao.insert(CalendarSubscription(id, url, etag, modified, now, now, error = PARTIAL.takeIf { feed.skipped > 0 }))
        replace(id, feed) { it }
        id
    }

    suspend fun replace(calendarId: Long, feed: CalendarBackup, update: (CalendarSubscription) -> CalendarSubscription): Changes = database.withTransaction {
        val subscription = dao.find(calendarId) ?: error(REMOVED)
        val existing = dao.events(calendarId).associateBy { it.id }
        val previous = dao.exceptions(calendarId).groupBy { it.eventId }
        val links = dao.links(calendarId)
        val known = links.filter { it.eventId in existing }.associate { it.uid to it.eventId }
        require(database.exceptions().count() - previous.values.sumOf { it.size } + feed.exceptions.size <= 10000) { "Maximal 10.000 Serienausnahmen." }
        val keys = SubscriptionLinks.keys(feed)
        val wantedKeys = keys.values.toHashSet(); val linkOf = links.associate { it.eventId to it.uid }
        val unlinked = existing.values.filter { linkOf[it.id]?.let { uid -> uid !in wantedKeys } ?: true }.groupBy { Triple(it.start, it.end, it.title) }.mapValues { (_, events) -> events.map { it.id } }
        val incoming = feed.exceptions.groupBy { it.eventId }
        val next = ArrayList<SubscriptionEvent>(feed.events.size)
        val kept = HashSet<Long>(feed.events.size * 2)
        var added = 0; var changed = 0
        feed.events.forEach { parsed ->
            val uid = keys.getValue(parsed.id)
            val fresh = parsed.copy(id = 0, calendarId = calendarId, categoryId = null).checked()
            val target = known[uid]?.takeIf { it !in kept } ?: unlinked[Triple(fresh.start, fresh.end, fresh.title)]?.firstOrNull { it !in kept }
            val value = fresh.copy(id = target ?: 0).keepingZone(existing[target])
            val id = if (target == null) { added++; database.events().insert(value) } else target
            var different = false
            if (target != null && existing[target] != value) { check(database.events().update(value) == 1); different = true }
            if (target != null && value.allDay) database.integrations().removeTravel(id)
            val parent = value.copy(id = id)
            val current = previous[id].orEmpty()
            val wanted = incoming[parsed.id].orEmpty().map { change ->
                val before = current.firstOrNull { it.originalStart == change.originalStart }?.replacement
                EventException(id, change.originalStart, change.replacement?.copy(id = id, calendarId = calendarId, categoryId = null)?.keepingZone(before)).checked(parent)
            }
            if (wanted.toSet() != current.toSet()) {
                if (current.isNotEmpty()) database.exceptions().deleteForEvent(id)
                wanted.forEach { database.exceptions().save(it) }
                if (target != null) different = true
            }
            if (different) changed++
            kept += id; next += SubscriptionEvent(calendarId, uid, id)
        }
        val stale = existing.keys.filter { it !in kept }
        stale.chunked(500).forEach { dao.deleteEvents(it) }
        if (links.toSet() != next.toSet()) { dao.unlink(calendarId); next.chunked(500).forEach { dao.link(it) } }
        val updated = update(subscription)
        if (updated != subscription) check(dao.update(updated) == 1)
        Changes(added, changed, stale.size, feed.events.size)
    }

    suspend fun checked(calendarId: Long, now: Long, error: String?) = database.withTransaction {
        val subscription = dao.find(calendarId) ?: return@withTransaction
        dao.update(if (error == null || error == PARTIAL) subscription.copy(checkedAt = now, updatedAt = now, error = error) else if (subscription.error == PARTIAL) subscription.copy(checkedAt = now, error = error, etag = null, modified = null) else subscription.copy(checkedAt = now, error = error))
    }

    suspend fun remove(calendarId: Long, fallback: Long): Int = database.withTransaction {
        require(dao.find(calendarId) != null) { REMOVED }
        require(fallback != calendarId && database.calendars().find(fallback) != null && !dao.subscribed(fallback)) { "Bitte einen vorhandenen Kalender wählen." }
        val removed = database.moveContent(calendarId, fallback) { dao.deleteAllEvents(calendarId) }
        check(database.calendars().delete(calendarId) == 1) { REMOVED }
        removed
    }

    suspend fun fallback(preferred: Long): Long? {
        val subscribed = dao.all().map { it.calendarId }.toSet()
        val calendars = database.calendars().all().filter { it.id !in subscribed }
        return calendars.firstOrNull { it.id == preferred }?.id ?: calendars.firstOrNull()?.id
    }

    companion object {
        const val REMOVED = "Dieses Abo wurde bereits entfernt."
        const val PARTIAL = "Einige Termine dieses Abos kann die App nicht lesen. Sie fehlen hier."
        const val EMPTY = "Das Abo kam leer zurück. Die bisherigen Termine bleiben, bis es auch nach über einer Stunde noch leer ist."
        const val READ_ONLY = "Termine aus Kalender-Abos sind schreibgeschützt. Zum Ändern als eigenen Termin kopieren."
        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `calendar_subscriptions` (`calendarId` INTEGER NOT NULL, `url` TEXT NOT NULL, `etag` TEXT, `modified` TEXT, `updatedAt` INTEGER NOT NULL, `checkedAt` INTEGER NOT NULL, `error` TEXT, PRIMARY KEY(`calendarId`), FOREIGN KEY(`calendarId`) REFERENCES `calendars`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
                db.execSQL("CREATE TABLE IF NOT EXISTS `subscription_events` (`calendarId` INTEGER NOT NULL, `uid` TEXT NOT NULL, `eventId` INTEGER NOT NULL, PRIMARY KEY(`calendarId`, `uid`), FOREIGN KEY(`calendarId`) REFERENCES `calendar_subscriptions`(`calendarId`) ON UPDATE NO ACTION ON DELETE CASCADE , FOREIGN KEY(`eventId`) REFERENCES `events`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_subscription_events_eventId` ON `subscription_events` (`eventId`)")
            }
        }
    }
}

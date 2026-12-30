package de.luma.calendar.reminders

import android.content.Context
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant

internal object ReminderLedger {
    const val GRACE_MILLIS = 6 * 3_600_000L
    const val CATCH_UP_SECONDS = 60L
    private const val KEEP_MILLIS = 2 * GRACE_MILLIS
    private const val AHEAD_MILLIS = 15 * 60_000L
    const val FOLLOWING_SECONDS = 4 * 86_400L
    const val SNOOZE_KEEP_MILLIS = 3 * 86_400_000L
    private const val DAY_KEEP_MILLIS = 26 * 3_600_000L + GRACE_MILLIS
    private fun preferences(context: Context) = context.getSharedPreferences("reminder-delivery", Context.MODE_PRIVATE)
    fun key(kind: String, id: Long, trigger: Instant, detail: String = ""): String = "${trigger.toEpochMilli().toString().padStart(15, '0')}|$kind|$id|$detail"
    fun has(keys: Set<String>, key: String): Boolean = key in keys || ("|day:" in key && key.substringAfter('|').let { stable -> keys.any { it.substringAfter('|') == stable } })
    fun due(trigger: Instant, end: Instant, now: Instant, skip: Boolean): Instant? = when {
        trigger > now -> trigger
        skip || end <= now || trigger.toEpochMilli() <= now.toEpochMilli() - GRACE_MILLIS -> null
        else -> now.plusSeconds(CATCH_UP_SECONDS)
    }
    fun prune(keys: Collection<String>, now: Instant, nearest: Boolean = false): Set<String> = keys.filter { (it.substringBefore('|').toLongOrNull() ?: 0) > now.toEpochMilli() - if ("|day:" in it) DAY_KEEP_MILLIS else KEEP_MILLIS }.let { if (nearest) it.sorted() else it.sortedDescending() }.take(2000).toSet()
    @Synchronized fun ready(context: Context, scope: String): Boolean = preferences(context).getBoolean("ready-$scope", false)
    @Synchronized fun delivered(context: Context): Set<String> = preferences(context).getStringSet("delivered", emptySet()).orEmpty().toSet()
    @Synchronized fun armed(context: Context): Set<String> = preferences(context).getStringSet("armed", emptySet()).orEmpty().toSet()
    @Synchronized fun arm(context: Context, keys: Collection<String>, now: Instant = Instant.now()) {
        val current = armed(context); val next = prune(current + keys, now, nearest = true)
        if (next != current) preferences(context).edit().putStringSet("armed", next).commit()
    }
    @Synchronized fun forget(context: Context, kind: String, id: Long): Set<String> {
        val current = delivered(context); val gone = current.filter { it.substringAfter('|').startsWith("$kind|$id|") }.toSet()
        if (gone.isNotEmpty()) preferences(context).edit().putStringSet("delivered", current - gone).commit()
        return gone
    }
    @Synchronized fun forgetFuture(context: Context, now: Instant = Instant.now()) {
        val current = delivered(context); val kept = current.filter { (it.substringBefore('|').toLongOrNull() ?: 0) <= now.toEpochMilli() + AHEAD_MILLIS }.toSet()
        if (kept.size != current.size) preferences(context).edit().putStringSet("delivered", kept).commit()
    }
    @Synchronized fun mark(context: Context, keys: Collection<String>, scope: String? = null, now: Instant = Instant.now()) {
        val editor = preferences(context).edit().putStringSet("delivered", prune(delivered(context) + keys, now))
        if (scope != null) editor.putBoolean("ready-$scope", true)
        editor.commit()
    }
}

internal object AlarmBudget {
    const val LIMIT = 450
    const val EXTRAS_FLOOR = 50
    private val lock = Mutex()
    private val owners = listOf("events", "extras")
    private fun preferences(context: Context) = context.getSharedPreferences("alarm-budget", Context.MODE_PRIVATE)
    fun quota(own: List<Long>, others: List<Long>, othersScheduled: Int, limit: Int = LIMIT, reserve: Int = 0): Int =
        minOf((own.map { it to 0 } + others.map { it to 1 }).sortedWith(compareBy({ it.first }, { it.second })).take(limit).count { it.second == 0 }, (limit - othersScheduled).coerceAtLeast(0), (limit - reserve).coerceAtLeast(0))
    suspend fun <T> plan(context: Context, owner: String, items: List<T>, trigger: (T) -> Instant): List<T> = lock.withLock {
        require(owner in owners)
        val sorted = items.sortedBy(trigger)
        val prefs = preferences(context)
        val others = owners.filter { it != owner }
        val otherTriggers = others.flatMap { name -> prefs.getString("$name-triggers", "").orEmpty().split(',').mapNotNull { it.toLongOrNull() } }
        val count = quota(sorted.map { trigger(it).toEpochMilli() }, otherTriggers, others.sumOf { prefs.getInt("$it-scheduled", 0) }, reserve = if (owner == "events") EXTRAS_FLOOR else 0)
        prefs.edit().putInt("$owner-scheduled", count).putString("$owner-triggers", sorted.take(LIMIT).joinToString(",") { trigger(it).toEpochMilli().toString() }).commit()
        sorted.take(count)
    }
    suspend fun starved(context: Context, owner: String, now: Instant = Instant.now()): Boolean = lock.withLock {
        val prefs = preferences(context)
        fun triggers(name: String) = prefs.getString("$name-triggers", "").orEmpty().split(',').mapNotNull { it.toLongOrNull() }.filter { it > now.toEpochMilli() }
        val others = owners.filter { it != owner }
        val own = triggers(owner); val scheduled = prefs.getInt("$owner-scheduled", 0)
        own.size > scheduled && quota(own, others.flatMap(::triggers), others.sumOf { prefs.getInt("$it-scheduled", 0) }, reserve = if (owner == "events") EXTRAS_FLOOR else 0) > scheduled
    }
    suspend fun add(context: Context, owner: String) = lock.withLock {
        val prefs = preferences(context)
        prefs.edit().putInt("$owner-scheduled", prefs.getInt("$owner-scheduled", 0) + 1).commit()
    }
}

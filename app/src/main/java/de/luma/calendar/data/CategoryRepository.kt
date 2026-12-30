package de.luma.calendar.data

import androidx.room.withTransaction
import de.luma.calendar.model.*

class CategoryRepository(private val database: CalendarDatabase) {
    suspend fun save(category: EventCategory): Long = database.withTransaction {
        val value = category.checked()
        val existing = database.categories().all()
        require(existing.none { it.id != value.id && it.name.equals(value.name, true) }) { "Diese Kategorie gibt es bereits." }
        if (value.id == 0L) {
            require(existing.size < 100) { "Maximal 100 Kategorien." }
            database.categories().insert(value)
        } else {
            check(database.categories().update(value) == 1) { "Diese Kategorie wurde entfernt." }
            value.id
        }
    }
    class Removed(val category: EventCategory, val events: List<Long>, val changes: List<Pair<Long, String>>, val templates: List<Long>, val trashed: List<Pair<Long, ByteArray>> = emptyList())
    suspend fun remove(id: Long): Removed? = database.withTransaction {
        val category = database.categories().find(id) ?: return@withTransaction null
        val changes = database.exceptions().all().filter { it.replacement?.categoryId == id }
        val templates = database.templates().all().filter { it.event.categoryId == id }
        val removed = Removed(category, database.events().all().filter { it.categoryId == id }.map { it.id }, changes.map { it.eventId to it.originalStart }, templates.map { it.id })
        changes.forEach { database.exceptions().save(it.copy(replacement = it.replacement!!.copy(categoryId = null))) }
        templates.forEach { database.templates().update(it.copy(event = it.event.copy(categoryId = null))) }
        database.categories().delete(id)
        removed
    }
    suspend fun merge(source: Long, target: Long): Removed? = database.withTransaction {
        require(source != target && database.categories().find(target) != null) { "Diese Kategorie wurde entfernt." }
        val removed = remove(source) ?: return@withTransaction null
        assign(removed, null, target)
        Removed(removed.category, removed.events, removed.changes, removed.templates, retag(source, target))
    }
    private suspend fun retag(from: Long, to: Long): List<Pair<Long, ByteArray>> = database.trash().ids(TrashKind.EVENT).mapNotNull { id ->
        val payload = database.trash().find(id)?.payload ?: return@mapNotNull null
        val value = runCatching { Trash.readEvent(payload) }.getOrNull() ?: return@mapNotNull null
        fun Event.moved() = if (categoryId == from) copy(categoryId = to) else this
        val next = value.copy(event = value.event.moved(), exceptions = value.exceptions.map { it.copy(replacement = it.replacement?.moved()) })
        if (next == value) null else { database.trash().rewrite(id, Trash.pack(Trash.event(next))); id to payload }
    }
    private suspend fun assign(removed: Removed, from: Long?, to: Long) {
        removed.events.mapNotNull { database.events().find(it) }.filter { it.categoryId == from }.forEach { database.events().update(it.copy(categoryId = to)) }
        removed.changes.groupBy({ it.first }, { it.second }).forEach { (event, starts) -> database.exceptions().forEvent(event).filter { it.originalStart in starts && it.replacement != null && it.replacement.categoryId == from }.forEach { database.exceptions().save(it.copy(replacement = it.replacement!!.copy(categoryId = to))) } }
        database.templates().all().filter { it.id in removed.templates && it.event.categoryId == from }.forEach { database.templates().update(it.copy(event = it.event.copy(categoryId = to))) }
    }
    suspend fun bringBack(removed: Removed, from: Long? = null) = database.withTransaction {
        val current = database.categories().all(); val value = removed.category
        if (current.any { it.id == value.id }) return@withTransaction
        current.firstOrNull { it.name.equals(value.name, true) }?.let { same -> assign(removed, from, same.id); return@withTransaction }
        database.categories().insert(value)
        assign(removed, from, value.id)
        removed.trashed.forEach { (id, payload) -> database.trash().rewrite(id, payload) }
    }
}

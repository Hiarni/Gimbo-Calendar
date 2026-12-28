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
    class Removed(val category: EventCategory, val events: List<Long>, val changes: List<Pair<Long, String>>, val templates: List<Long>)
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
    suspend fun bringBack(removed: Removed) = database.withTransaction {
        val current = database.categories().all(); val value = removed.category
        if (current.any { it.id == value.id || it.name.equals(value.name, true) }) return@withTransaction
        database.categories().insert(value)
        removed.events.mapNotNull { database.events().find(it) }.filter { it.categoryId == null }.forEach { database.events().update(it.copy(categoryId = value.id)) }
        removed.changes.groupBy({ it.first }, { it.second }).forEach { (event, starts) -> database.exceptions().forEvent(event).filter { it.originalStart in starts && it.replacement != null && it.replacement.categoryId == null }.forEach { database.exceptions().save(it.copy(replacement = it.replacement!!.copy(categoryId = value.id))) } }
        database.templates().all().filter { it.id in removed.templates && it.event.categoryId == null }.forEach { database.templates().update(it.copy(event = it.event.copy(categoryId = value.id))) }
    }
}

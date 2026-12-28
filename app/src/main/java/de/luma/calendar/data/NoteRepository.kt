package de.luma.calendar.data

import androidx.room.withTransaction
import de.luma.calendar.model.*

class NoteRepository(private val db: CalendarDatabase) {
    suspend fun save(note: CalendarNote, initial: CalendarNote? = null): Long = db.withTransaction {
        val value = note.copy(updatedAt = maxOf(System.currentTimeMillis(), note.createdAt)).checked()
        require(db.calendars().find(value.calendarId) != null) { "Bitte einen vorhandenen Kalender wählen." }
        if (value.id == 0L) {
            require(db.notes().count() < CalendarNote.MAX_COUNT) { "Maximal 2.000 Notizen." }
            db.notes().insert(value)
        } else {
            val current = db.notes().find(value.id) ?: error("Diese Notiz wurde bereits entfernt.")
            check(db.notes().update((if (initial == null) value else value.mergedWith(initial, current)).copy(position = current.position, size = if (initial == null) value.size else current.size)) == 1) { "Diese Notiz wurde bereits entfernt." }
            value.id
        }
    }
    suspend fun toggleItem(id: Long, itemId: String): Unit = db.withTransaction {
        val note = db.notes().find(id) ?: error("Diese Notiz wurde bereits entfernt.")
        require(note.items.any { it.id == itemId }) { "Ungültige Checkliste." }
        save(note.copy(items = note.items.map { if (it.id == itemId) it.copy(checked = !it.checked) else it }))
        Unit
    }
    suspend fun checkItem(id: Long, itemId: String, checked: Boolean): Boolean = db.withTransaction {
        val note = db.notes().find(id)?.takeIf { !it.locked && !it.archived && it.items.any { item -> item.id == itemId && item.checked != checked } } ?: return@withTransaction false
        save(note.copy(items = note.items.map { if (it.id == itemId) it.copy(checked = checked) else it })); true
    }
    suspend fun pin(id: Long): Unit = db.withTransaction { val note = db.notes().find(id) ?: error("Diese Notiz wurde bereits entfernt."); save(note.copy(pinned = !note.pinned)); Unit }
    suspend fun archive(id: Long): Unit = db.withTransaction { val note = db.notes().find(id) ?: error("Diese Notiz wurde bereits entfernt."); save(note.copy(archived = !note.archived)); Unit }
    suspend fun change(ids: List<Long>, action: (CalendarNote) -> CalendarNote): List<Pair<CalendarNote, CalendarNote>> = db.withTransaction { ids.mapNotNull { id -> db.notes().find(id)?.let { note -> action(note).takeIf { it != note }?.checked()?.let { next -> db.notes().update(next); note to next } } } }
    suspend fun revert(changed: List<Pair<CalendarNote, CalendarNote>>): Unit = db.withTransaction { changed.forEach { (old, made) -> db.notes().find(old.id)?.let { now ->
        fun <T> back(value: (CalendarNote) -> T): T = if (value(now) == value(made)) value(old) else value(now)
        db.notes().update(now.copy(pinned = back { it.pinned }, archived = back { it.archived }, color = back { it.color }, size = back { it.size }))
    } } }
    suspend fun order(ids: List<Long>): Unit = db.withTransaction { ids.distinct().forEachIndexed { index, id -> db.notes().place(id, index + 1L) } }
    suspend fun remove(id: Long) { db.notes().delete(id) }
}

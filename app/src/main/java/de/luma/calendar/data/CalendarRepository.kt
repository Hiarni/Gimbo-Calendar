package de.luma.calendar.data

import androidx.room.withTransaction
import de.luma.calendar.model.*

class CalendarRepository(private val database: CalendarDatabase) {
    suspend fun save(calendar: UserCalendar, translate: (String) -> String = { it }): Long = database.withTransaction {
        val checked = calendar.checked()
        val existing = database.calendars().all()
        require(existing.none { it.id != checked.id && it.displayName(translate).equals(checked.displayName(translate), true) }) { "Dieser Kalendername wird bereits verwendet." }
        if (checked.id == 0L) {
            require(existing.size < UserCalendar.MAX_COUNT) { "Maximal 100 Kalender." }
            database.calendars().insert(checked)
        } else {
            check(database.calendars().update(checked) == 1) { "Dieser Kalender wurde bereits entfernt." }
            checked.id
        }
    }
    suspend fun removeAndMove(source: Long, target: Long): Int = database.withTransaction {
        require(source != target && database.calendars().find(source) != null && database.calendars().find(target) != null) { "Bitte einen vorhandenen Kalender wählen." }
        require(!database.subscriptions().subscribed(target)) { SubscriptionRepository.READ_ONLY }
        require(database.calendars().all().size > 1) { "Mindestens ein Kalender muss erhalten bleiben." }
        val subscribed = database.subscriptions().subscribed(source)
        val moved = database.moveContent(source, target) { if (subscribed) database.subscriptions().deleteAllEvents(source) else database.events().moveCalendar(source, target) }
        check(database.calendars().delete(source) == 1) { "Dieser Kalender wurde bereits entfernt." }
        moved
    }
    suspend fun import(backup: CalendarBackup, onEvents: suspend (Map<Long, Long>) -> Unit = {}, images: Map<String, String> = emptyMap(), namespace: String? = null, translate: (String) -> String = { it }): Int = database.withTransaction {
        val existing = database.calendars().all().toMutableList()
        val ids = mutableMapOf<Long, Long>()
        val created = mutableSetOf<Long>()
        val local = database.subscriptions().all()
        val localCalendars = local.map { it.calendarId }.toMutableSet()
        val feeds = local.associate { it.url to it.calendarId }
        val skip = backup.subscriptions.mapNotNull { (source, url) -> feeds[url]?.let { source to it } }.toMap()
        ids += skip
        backup.calendars.forEach { original ->
            if (original.id in skip) return@forEach
            val source = original.checked()
            val match = existing.firstOrNull { original.id !in backup.subscriptions && it.id !in localCalendars &&
                (if (source.defaultCategory != null) it.defaultCategory == source.defaultCategory
                else it.defaultCategory == null && it.color == source.color && it.name.equals(source.name, true))
            }
            if (match != null) {
                ids[source.id] = match.id
                val factory = match.defaultCategory?.color
                if (factory != null && match.color == factory && source.color != factory && database.events().all().none { it.calendarId == match.id }) {
                    database.calendars().update(match.copy(color = source.color)); existing[existing.indexOf(match)] = match.copy(color = source.color)
                }
            } else {
                var candidate = source.copy(id = 0)
                var suffix = 2
                var reused: UserCalendar? = null
                while (true) {
                    val conflict = existing.firstOrNull { it.displayName(translate).equals(candidate.displayName(translate), true) } ?: break
                    if (original.id !in backup.subscriptions && conflict.id !in localCalendars && conflict.color == candidate.color && conflict.defaultCategory == candidate.defaultCategory) {
                        reused = conflict; break
                    }
                    candidate = source.copy(id = 0, name = source.displayName(translate).take(45) + " (Import ${suffix++})", defaultCategory = null)
                }
                if (reused != null) ids[source.id] = reused.id else {
                    require(existing.size < UserCalendar.MAX_COUNT) { "Maximal 100 Kalender." }
                    val id = database.calendars().insert(candidate.checked())
                    existing += candidate.copy(id = id); ids[source.id] = id; created += id
                    if (original.id in backup.subscriptions) localCalendars += id
                }
            }
        }
        val subscribed = database.subscriptions().all().map { it.url }.toMutableSet()
        val restored = mutableSetOf<Long>()
        backup.subscriptions.forEach { (source, url) -> val id = ids[source]
            if (id != null && id in created && subscribed.add(url)) { database.subscriptions().insert(CalendarSubscription(id, url)); restored += source }
        }
        val categoryIds = mutableMapOf<Long, Long>()
        val categories = database.categories().all().toMutableList()
        backup.categories.forEach { source ->
            var name = source.name
            var suffix = 2
            while (categories.any { it.name.equals(name, true) && it.color != source.color }) name = source.name.take(26) + " (Import ${suffix++})"
            val match = categories.firstOrNull { it.name.equals(name, true) && it.color == source.color }
            val id = if (match != null) match.id else {
                require(categories.size < 100) { "Maximal 100 Kategorien." }
                val value = source.copy(id = 0, name = name).checked()
                database.categories().insert(value).also { categories += value.copy(id = it) }
            }
            categoryIds[source.id] = id
        }
        fun category(event: Event) = event.copy(categoryId = event.categoryId?.let { categoryIds[it] ?: error("Ungültige Kategoriezuordnung.") })
        val eventIds = mutableMapOf<Long, Long>()
        val skipped = backup.events.filter { it.calendarId in skip }.map { it.id }.toSet()
        backup.events.forEach { event ->
            if (event.id in skipped) return@forEach
            val target = ids[event.calendarId] ?: error("Bitte einen vorhandenen Kalender wählen.")
            val id = database.events().insert(category(event).copy(id = 0, calendarId = target).checked())
            eventIds[event.id] = id
        }
        require(database.exceptions().count() + backup.exceptions.count { it.eventId !in skipped } <= 10000) { "Maximal 10.000 Serienausnahmen." }
        val parents = HashMap<Long, Event>()
        backup.exceptions.forEach { change ->
            if (change.eventId in skipped) return@forEach
            val id = eventIds[change.eventId] ?: error("Ungültige Serienausnahme.")
            val replacement = change.replacement?.let { category(it).copy(id = id, calendarId = ids[it.calendarId] ?: error("Ungültige Serienausnahme.")) }
            val parent = parents.getOrPut(id) { database.events().find(id) ?: error("Ungültige Serienausnahme.") }
            database.exceptions().save(EventException(id, change.originalStart, replacement).checked(parent))
        }
        require(database.tasks().count() + backup.tasks.size <= 10000) { "Maximal 10.000 Aufgaben." }
        val taskIds = backup.tasks.map { task -> database.tasks().insert(task.copy(id = 0, calendarId = ids[task.calendarId] ?: error("Bitte einen vorhandenen Kalender wählen.")).checked()) }
        backup.taskOrigins.forEach { origin -> if (de.luma.calendar.integrations.TaskExchange.ownTaskId(origin.uid, namespace) == null && database.integrations().origin(origin.uid) == null) database.integrations().origin(origin.copy(taskId = taskIds.getOrNull(origin.taskId.toInt() - 1) ?: error("Bitte Eingaben prüfen."))) }
        require(database.templates().count() + backup.templates.size <= 1000) { "Maximal 1.000 Vorlagen." }
        backup.templates.forEach { template -> val id = ids[template.calendarId] ?: error("Bitte einen vorhandenen Kalender wählen.")
            database.templates().insert(template.copy(id = 0, calendarId = id, event = category(template.event).copy(id = 0, calendarId = id)).checked()) }
        backup.subscriptionLinks.filter { it.calendarId in restored }.chunked(500).forEach { chunk ->
            database.subscriptions().link(chunk.map { SubscriptionEvent(ids.getValue(it.calendarId), it.uid, eventIds.getValue(it.eventId)) }) }
        val planned = database.integrations().travel().map { it.eventId }.toMutableSet()
        val subscribedIds = skip.values.distinct().flatMap { database.subscriptions().links(it) }.associate { (it.calendarId to it.uid) to it.eventId }
        val present = backup.subscriptionLinks.filter { it.calendarId in skip }.mapNotNull { link -> subscribedIds[skip.getValue(link.calendarId) to link.uid]?.let { link.eventId to it } }.toMap()
        backup.travel.forEach { plan ->
            val id = if (plan.eventId in skipped) present[plan.eventId]?.takeIf { database.events().find(it)?.allDay == false && planned.add(it) } else eventIds[plan.eventId] ?: error("Ungültige Abfahrtserinnerung.")
            if (id != null) database.integrations().travel(plan.copy(eventId = id).checked())
        }
        require(database.notes().count() + backup.notes.size <= CalendarNote.MAX_COUNT) { "Maximal 2.000 Notizen." }
        backup.notes.forEach { note ->
            val pictures = note.images.mapNotNull { image -> images[image.id]?.let { image.copy(id = it) } }
            if (note.images.isNotEmpty() && pictures.isEmpty() && note.title.isBlank() && note.body.isBlank() && note.items.isEmpty()) return@forEach
            database.notes().insert(note.copy(id = 0, images = pictures, calendarId = ids[note.calendarId] ?: error("Bitte einen vorhandenen Kalender wählen.")).checked()) }
        onEvents(eventIds)
        eventIds.size
    }
}

internal suspend fun CalendarDatabase.moveContent(source: Long, target: Long, events: suspend () -> Int): Int {
    templates().all().filter { it.calendarId == source }.forEach { template -> templates().update(template.copy(calendarId = target, event = template.event.copy(calendarId = target))) }
    tasks().moveCalendar(source, target)
    notes().moveCalendar(source, target)
    val count = events()
    exceptions().forCalendar(source).forEach { change -> exceptions().save(change.copy(calendarId = target, replacement = change.replacement!!.copy(calendarId = target))) }
    fun Event.moved() = if (calendarId == source) copy(calendarId = target) else this
    trash().all().forEach { entry -> val payload = trash().find(entry.id)?.payload ?: return@forEach
        val next = runCatching { when (entry.kind) {
            TrashKind.EVENT -> Trash.readEvent(payload).let { old -> old.copy(event = old.event.moved(), exceptions = old.exceptions.map { it.copy(replacement = it.replacement?.moved()) }).takeIf { it != old }?.let(Trash::event) }
            TrashKind.NOTE -> Trash.readNote(payload).takeIf { it.calendarId == source }?.let { Trash.note(it.copy(calendarId = target)) }
            TrashKind.TASK -> Trash.readTask(payload).takeIf { it.task.calendarId == source }?.let { Trash.task(it.copy(task = it.task.copy(calendarId = target))) }
        } }.getOrNull()
        if (next != null) trash().rewrite(entry.id, Trash.pack(next))
    }
    return count
}

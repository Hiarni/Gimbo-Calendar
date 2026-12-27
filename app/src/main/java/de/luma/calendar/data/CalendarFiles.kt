package de.luma.calendar.data

import de.luma.calendar.model.*
import org.json.*
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.UUID

object CalendarFiles {
    const val MAX_BYTES = 64 * 1024 * 1024
    const val VERSION = 8
    private const val PLAIN_REPEATS = 7
    private fun Event.newRepeat() = repeat != Repeat.NONE && (repeatOn.isNotEmpty() || interval > 99)
    private fun CalendarTask.newRepeat() = repeat != Repeat.NONE && (repeatOn.isNotEmpty() || interval > 99 || until != null || fromDone)
    fun backup(events: List<Event>, calendars: List<UserCalendar> = UserCalendar.defaults(), exceptions: List<EventException> = emptyList(), tasks: List<CalendarTask> = emptyList(), templates: List<EventTemplate> = emptyList(), travel: List<TravelPlan> = emptyList(), categories: List<EventCategory> = emptyList(), notes: List<CalendarNote> = emptyList(), origins: List<TaskOrigin> = emptyList(), shifts: List<ShiftPlan> = emptyList(), subscriptions: List<CalendarSubscription> = emptyList(), subscriptionLinks: List<SubscriptionEvent> = emptyList()): String {
        val eventIds = events.mapIndexed { index, event -> event.id to index + 1L }.toMap()
        val taskIds = tasks.mapIndexed { index, task -> task.id to index + 1L }.filter { it.first > 0 }.toMap()
        val newRepeats = events.any { it.newRepeat() } || exceptions.any { it.replacement?.newRepeat() == true } || templates.any { it.event.newRepeat() } || tasks.any { it.newRepeat() }
        return JSONObject().put("format", "luma-calendar").put("version", if (newRepeats) VERSION else PLAIN_REPEATS).put("shifts", ShiftCodec.json(shifts))
            .put("notes", JSONArray().also { a -> notes.forEach { a.put(NoteCodec.json(it)) } })
            .put("categories", JSONArray().also { a -> categories.forEach { c -> a.put(JSONObject().put("id", c.id).put("name", c.name).put("color", c.color)) } })
            .put("calendars", JSONArray().also { array -> calendars.forEach { c ->
                array.put(JSONObject().put("id", c.id).put("name", c.name).put("color", c.color)
                    .put("defaultCategory", c.defaultCategory?.name ?: JSONObject.NULL))
            } })
            .put("subscriptions", JSONArray().also { a -> subscriptions.filter { s -> calendars.any { it.id == s.calendarId } }.forEach { s -> a.put(JSONObject().put("calendarId", s.calendarId).put("url", s.url)
                .put("links", JSONArray().also { l -> subscriptionLinks.filter { it.calendarId == s.calendarId }.forEach { link -> eventIds[link.eventId]?.let { l.put(JSONObject().put("uid", link.uid).put("event", it)) } } })) } })
            .put("templates", JSONArray().also { array -> templates.forEach { template -> array.put(JSONObject().put("name", template.name).put("event", EventCodec.json(template.event))) } })
            .put("tasks", JSONArray().also { array -> tasks.forEachIndexed { index, task -> array.put(JSONObject().put("id", index + 1L).put("title", task.title).put("due", task.due ?: JSONObject.NULL)
                .put("reminderTime", task.reminderTime ?: JSONObject.NULL).put("completed", task.completed).put("repeat", task.repeat.name).put("interval", task.interval).put("anchor", task.anchor ?: JSONObject.NULL).put("calendarId", task.calendarId).put("important", task.important).put("notes", task.notes)
                .put("repeatOn", task.repeatOn).put("until", task.until ?: JSONObject.NULL).put("fromDone", task.fromDone).put("position", task.position)) } })
            .put("taskOrigins", JSONArray().also { a -> origins.forEach { o -> taskIds[o.taskId]?.let { id -> a.put(JSONObject().put("uid", o.uid).put("task", id).put("baseline", o.baseline)) } } })
            .put("travel", JSONArray().also { a -> travel.forEach { p -> a.put(JSONObject().put("eventId", eventIds[p.eventId] ?: error("Ungültige Abfahrtserinnerung.")).put("minutes", p.minutes).put("buffer", p.buffer)) } })
            .put("events", JSONArray().also { array -> events.forEachIndexed { index, event -> array.put(EventCodec.json(event.copy(id = index + 1L))) } })
            .put("exceptions", JSONArray().also { array -> exceptions.forEach { change ->
                val id = eventIds[change.eventId] ?: error("Ungültige Serienausnahme.")
                array.put(JSONObject().put("eventId", id).put("originalStart", change.originalStart)
                    .put("replacement", change.replacement?.let { EventCodec.json(it.copy(id = id)) } ?: JSONObject.NULL))
            } }).toString().also { require(it.toByteArray(Charsets.UTF_8).size <= MAX_BYTES) { "Die Sicherung ist zu groß (maximal 64 MB)." } }
    }

    fun readCalendarBackup(text: String): CalendarBackup {
        require(text.toByteArray(Charsets.UTF_8).size <= MAX_BYTES) { "Die Sicherung ist zu groß (maximal 64 MB)." }
        val root = try { JSONObject(text) } catch (error: StackOverflowError) { throw IllegalArgumentException("Keine unterstützte Gimbo-Kalender-Sicherung.", error) }
        val version = root.getInt("version")
        require(root.getString("format") == "luma-calendar" && version >= 1) { "Keine unterstützte Gimbo-Kalender-Sicherung." }
        require(version <= VERSION) { "Diese Sicherung stammt aus einer neueren App-Version." }
        val categories = if (version < 6) emptyList() else root.getJSONArray("categories").let { a ->
            require(a.length() <= 100) { "Maximal 100 Kategorien." }
            (0 until a.length()).map { i -> val c = a.getJSONObject(i); EventCategory(c.getLong("id"), c.getString("name"), c.getLong("color")).checked() }
        }
        val categoryIds = categories.map { it.id }.toSet()
        require(categories.all { it.id > 0 } && categoryIds.size == categories.size && categories.map { it.name.lowercase(java.util.Locale.ROOT) }.distinct().size == categories.size) { "Ungültige Kategoriezuordnung." }
        val array = root.getJSONArray("events")
        val events = (0 until array.length()).map { index ->
            val e = array.getJSONObject(index)
            EventCodec.read(e, legacy = version == 1, idOverride = if (version < 3) index + 1L else e.getLong("id"))
        }
        require(events.all { it.id > 0 } && events.map { it.id }.distinct().size == events.size) { "Ungültige Serienausnahme." }
        val calendars = if (version == 1) UserCalendar.defaults().filter { c -> events.any { it.calendarId == c.id } } else {
            val values = root.getJSONArray("calendars")
            require(values.length() <= UserCalendar.MAX_COUNT) { "Maximal 100 Kalender." }
            (0 until values.length()).map { index -> val c = values.getJSONObject(index)
                UserCalendar(c.getLong("id"), c.getString("name"), c.getLong("color"),
                    if (c.isNull("defaultCategory")) null else Category.valueOf(c.getString("defaultCategory"))).checked()
            }
        }
        val calendarIds = calendars.map { it.id }.toSet()
        require(calendars.all { it.id > 0 } && calendarIds.size == calendars.size && events.all { it.calendarId in calendarIds }) { "Ungültige Kalenderzuordnung in der Sicherung." }
        val parents = events.associateBy { it.id }
        val changes = if (version < 3) emptyList() else {
            val values = root.getJSONArray("exceptions")
            require(values.length() <= 10000) { "Maximal 10.000 Serienausnahmen." }
            (0 until values.length()).map { index ->
                val change = values.getJSONObject(index)
                val id = change.getLong("eventId")
                val replacement = if (change.isNull("replacement")) null else EventCodec.read(change.getJSONObject("replacement"), idOverride = id)
                require(replacement == null || replacement.calendarId in calendarIds) { "Ungültige Kalenderzuordnung in der Sicherung." }
                EventException(id, change.getString("originalStart"), replacement).checked(parents[id] ?: error("Ungültige Serienausnahme."))
            }
        }
        require(changes.map { it.eventId to it.originalStart }.distinct().size == changes.size) { "Ungültige Serienausnahme." }
        val tasks = if (version < 4) emptyList() else root.getJSONArray("tasks").let { values ->
            require(values.length() <= 10000) { "Maximal 10.000 Aufgaben." }
            (0 until values.length()).map { i -> val task = values.getJSONObject(i)
                CalendarTask(title = task.getString("title"), due = if (task.isNull("due")) null else task.getString("due"), completed = task.getBoolean("completed"), reminderTime = if (version < 5 || task.isNull("reminderTime")) null else task.getString("reminderTime"),
                    repeat = Repeat.valueOf(task.getString("repeat")), interval = task.getInt("interval"), anchor = if (task.isNull("anchor")) null else task.getString("anchor"), calendarId = task.getLong("calendarId"),
                    important = task.optBoolean("important", false), notes = task.optString("notes", ""),
                    repeatOn = task.optString("repeatOn", ""), until = if (task.isNull("until")) null else task.getString("until"), fromDone = task.optBoolean("fromDone", false), position = task.optLong("position", 0)).checked().also {
                    require(it.calendarId in calendarIds) { "Ungültige Kalenderzuordnung in der Sicherung." }
                }
            }
        }
        val templates = if (version < 4) emptyList() else root.getJSONArray("templates").let { values ->
            require(values.length() <= 1000) { "Maximal 1.000 Vorlagen." }
            (0 until values.length()).map { i -> val item = values.getJSONObject(i); val event = EventCodec.read(item.getJSONObject("event"), idOverride = 0)
                require(event.calendarId in calendarIds) { "Ungültige Kalenderzuordnung in der Sicherung." }; EventTemplate(name = item.getString("name"), event = event).checked() }
        }
        val travel = if (version < 5) emptyList() else root.getJSONArray("travel").let { a -> require(a.length() <= events.size); (0 until a.length()).map { i -> val p = a.getJSONObject(i); TravelPlan(p.getLong("eventId"), p.getInt("minutes"), p.getInt("buffer")).checked().also { require(it.eventId in parents) } }.filter { !parents.getValue(it.eventId).allDay } }
        require(travel.map { it.eventId }.distinct().size == travel.size)
        require((events + changes.mapNotNull { it.replacement } + templates.map { it.event }).all { it.categoryId == null || it.categoryId in categoryIds }) { "Ungültige Kategoriezuordnung." }
        val notes = if (version < 7) emptyList() else root.getJSONArray("notes").let { a ->
            require(a.length() <= CalendarNote.MAX_COUNT) { "Maximal 2.000 Notizen." }
            (0 until a.length()).map { NoteCodec.read(a.getJSONObject(it)).also { note -> require(note.calendarId in calendarIds) { "Ungültige Kalenderzuordnung in der Sicherung." } } }
        }
        require(notes.all { it.id > 0 } && notes.map { it.id }.distinct().size == notes.size) { "Bitte Eingaben prüfen." }
        val origins = root.optJSONArray("taskOrigins")?.let { a ->
            require(a.length() <= tasks.size) { "Bitte Eingaben prüfen." }
            (0 until a.length()).map { i -> val o = a.getJSONObject(i); TaskOrigin(o.getString("uid"), o.getLong("task"), o.getString("baseline")) }
        }.orEmpty()
        require(origins.all { o -> o.uid.isNotBlank() && o.uid.length <= 512 && o.uid.none { it.isISOControl() } && o.taskId in 1..tasks.size && o.baseline.length <= 4096 } &&
            origins.map { it.uid }.distinct().size == origins.size && origins.map { it.taskId }.distinct().size == origins.size) { "Bitte Eingaben prüfen." }
        val shifts = root.optJSONArray("shifts")?.let { ShiftCodec.read(it) }.orEmpty()
        val links = mutableListOf<SubscriptionEvent>()
        val subscriptions = root.optJSONArray("subscriptions")?.let { a ->
            require(a.length() <= UserCalendar.MAX_COUNT) { "Maximal 100 Kalender." }
            (0 until a.length()).associate { i -> val s = a.getJSONObject(i)
                val calendarId = s.getLong("calendarId").also { require(it in calendarIds) { "Ungültige Kalenderzuordnung in der Sicherung." } }
                s.optJSONArray("links")?.let { l -> (0 until l.length()).forEach { j -> val o = l.getJSONObject(j)
                    links += SubscriptionEvent(calendarId, o.getString("uid"), o.getLong("event")) } }
                calendarId to SubscriptionLinks.normalize(s.getString("url")) }
        }.orEmpty()
        require(links.size <= events.size && events.associateBy { it.id }.let { byId -> links.all { link -> link.uid.isNotBlank() && link.uid.length <= 512 && byId[link.eventId]?.calendarId == link.calendarId } } &&
            links.map { it.eventId }.distinct().size == links.size && links.map { it.calendarId to it.uid }.distinct().size == links.size) { "Bitte Eingaben prüfen." }
        return CalendarBackup(calendars, events, changes, tasks, templates, travel, categories, notes, origins, shifts = shifts, subscriptions = subscriptions, subscriptionLinks = links)
    }
}

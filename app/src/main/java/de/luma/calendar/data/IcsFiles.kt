package de.luma.calendar.data

import de.luma.calendar.model.*
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.UUID

object IcsFiles {
    private const val TOO_LONG = "X-GIMBO-TOO-LONG"
    fun utf8(bytes: ByteArray): String = Charsets.UTF_8.newDecoder().onMalformedInput(java.nio.charset.CodingErrorAction.REPORT).decode(java.nio.ByteBuffer.wrap(bytes)).toString()
    private val basic = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")
    private val utc = basic.withZone(ZoneOffset.UTC)
    private data class Property(val name: String, val params: Map<String, String>, val value: String)
    private data class Component(val props: MutableList<Property> = mutableListOf(), val alarms: MutableList<List<Property>> = mutableListOf()) {
        fun one(name: String): Property? = props.filter { it.name == name }.also { require(it.size <= 1) { "Ungültige ICS-Datei." } }.firstOrNull()
        fun text(name: String, fallback: String = "") = one(name)?.value?.let(::unescape) ?: fallback
    }
    private data class TimeZoneBlock(val props: MutableList<Property> = mutableListOf(), val rules: MutableList<Pair<Boolean, MutableList<Property>>> = mutableListOf())
    fun decode(bytes: ByteArray): String {
        val out = java.io.ByteArrayOutputStream(bytes.size); var i = 0
        fun at(index: Int, char: Char) = index < bytes.size && bytes[index] == char.code.toByte()
        while (i < bytes.size) {
            val newline = if (at(i, '\r') && at(i + 1, '\n')) 2 else if (at(i, '\r') || at(i, '\n')) 1 else 0
            if (newline > 0 && (at(i + newline, ' ') || at(i + newline, '\t'))) { i += newline + 1; continue }
            out.write(bytes[i].toInt()); i++
        }
        val unfolded = out.toByteArray()
        return try { utf8(unfolded) }
        catch (error: java.nio.charset.CharacterCodingException) {
            if (Regex("[\u00C2\u00C3][\u0080-\u00BF]|[\u00E2-\u00EF][\u0080-\u00BF]{2}").containsMatchIn(String(unfolded, Charsets.ISO_8859_1))) throw error
            String(unfolded, charset("windows-1252"))
        }
    }
    fun read(text: String, deviceZone: ZoneId = ZoneId.systemDefault(), untitled: String = "Ohne Titel"): CalendarBackup {
        require(text.toByteArray(Charsets.UTF_8).size <= CalendarFiles.MAX_BYTES) { "Die Sicherung ist zu groß (maximal 64 MB)." }
        val lines = mutableListOf<String>()
        var dropping = false
        text.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n').split('\n').forEach { line ->
            if (line.startsWith(' ') || line.startsWith('\t')) {
                require(lines.isNotEmpty() || dropping) { "Ungültige ICS-Datei." }
                if (!dropping) lines[lines.lastIndex] += line.drop(1)
            } else { dropping = false; if (line.isNotEmpty()) lines += line }
            if (!dropping && lines.isNotEmpty() && lines.last().length > 20000) {
                val name = lines.last().substringBefore(':').substringBefore(';').uppercase()
                require(name !in setOf("BEGIN", "END", "DTSTART", "DTEND", "DURATION", "RRULE", "RECURRENCE-ID", "UID", "TZID")) { "Ungültige ICS-Datei." }
                if (name in setOf("SUMMARY", "LOCATION", "DESCRIPTION")) lines[lines.lastIndex] = lines.last().take(20000).trimEnd('\\')
                else if (name in setOf("EXDATE", "RDATE")) lines[lines.lastIndex] = "$TOO_LONG:$name" else lines.removeAt(lines.lastIndex)
                dropping = true
            }
        }
        require(lines.firstOrNull() == "BEGIN:VCALENDAR" && lines.lastOrNull() == "END:VCALENDAR") { "Ungültige ICS-Datei." }
        val stack = mutableListOf<String>()
        val entries = mutableListOf<Component>()
        var entry: Component? = null
        var alarm: MutableList<Property>? = null
        var version = false
        val calendarZones = mutableSetOf<ZoneId?>()
        var objects = 0
        var skipped = 0
        val zones = mutableListOf<TimeZoneBlock>()
        lines.forEach { line ->
            if (skipped > 0) { when (line.substringBefore(':').uppercase()) { "BEGIN" -> skipped++; "END" -> skipped-- }; return@forEach }
            val p = runCatching { property(line) }.getOrElse { if (stack.lastOrNull() in setOf("VCALENDAR", "VEVENT", "VALARM")) return@forEach else throw it }
            when (p.name) {
                "BEGIN" -> {
                    val type = p.value.uppercase()
                    if (type !in setOf("VCALENDAR", "VEVENT", "VALARM", "VTIMEZONE", "STANDARD", "DAYLIGHT")) { require(stack.isNotEmpty()) { "Ungültige ICS-Datei." }; skipped = 1; return@forEach }
                    require(when (type) { "VCALENDAR" -> stack.isEmpty(); "VEVENT", "VTIMEZONE" -> stack.lastOrNull() == "VCALENDAR"; "VALARM" -> stack.lastOrNull() == "VEVENT"; else -> stack.lastOrNull() == "VTIMEZONE" }) { "Ungültige ICS-Datei." }
                    stack += type
                    if (type == "VCALENDAR") { version = false; objects++ }
                    if (type == "VEVENT") entry = Component()
                    if (type == "VALARM") alarm = mutableListOf()
                    if (type == "VTIMEZONE") zones += TimeZoneBlock()
                    if (type == "STANDARD" || type == "DAYLIGHT") zones.last().rules += (type == "DAYLIGHT") to mutableListOf()
                }
                "END" -> {
                    require(stack.lastOrNull() == p.value.uppercase()) { "Ungültige ICS-Datei." }
                    if (p.value.uppercase() == "VCALENDAR") require(version) { "Ungültige ICS-Datei." }
                    if (p.value.uppercase() == "VALARM") { entry!!.alarms += alarm!!; alarm = null }
                    if (p.value.uppercase() == "VEVENT") { entries += entry!!; entry = null; require(entries.size <= 20000) { "Maximal 10.000 Termine pro Import." } }
                    stack.removeAt(stack.lastIndex)
                }
                else -> when (stack.lastOrNull()) {
                    "VCALENDAR" -> if (p.name == "VERSION") { require(!version && p.value == "2.0") { "Ungültige ICS-Datei." }; version = true }
                        else if (p.name == "X-WR-TIMEZONE") calendarZones += runCatching { zoneOf(p.value.trim()) }.getOrNull()
                    "VEVENT" -> entry!!.props += p
                    "VALARM" -> alarm!! += p
                    "VTIMEZONE" -> zones.last().props += p
                    "STANDARD", "DAYLIGHT" -> zones.last().rules.last().second += p
                }
            }
        }
        require(stack.isEmpty() && skipped == 0 && objects > 0) { "Ungültige ICS-Datei." }
        val floatingZone = calendarZones.singleOrNull()?.takeIf { objects == 1 } ?: deviceZone
        val resolved = mutableMapOf<String, String?>()
        fun resolve(name: String) = resolved.getOrPut(name) { if (runCatching { zoneOf(name) }.isSuccess) null else zones.lastOrNull { z -> z.props.any { it.name == "TZID" && it.value == name } }?.let { customZone(it, name, floatingZone).id } }
        entries.forEach { c -> c.props.replaceAll { p -> p.params["TZID"]?.let(::resolve)?.let { p.copy(params = p.params + ("TZID" to it)) } ?: p } }
        val calendars = linkedMapOf<String, UserCalendar>()
        fun calendar(c: Component): Long {
            val key = c.one("X-LUMA-CALENDAR-ID")?.value ?: "import"
            val name = c.text("X-LUMA-CALENDAR-NAME", "ICS").take(60)
            val color = c.one("X-LUMA-CALENDAR-COLOR")?.value?.toLongOrNull() ?: Category.PERSONAL.color
            val kind = c.one("X-GIMBO-CALENDAR-KIND")?.value?.let { v -> Category.entries.firstOrNull { it.name == v && it != Category.HOLIDAY } }
            val value = calendars.getOrPut(key) { UserCalendar(calendars.size + 1L, name, color, kind).checked() }
            require(calendars.size <= UserCalendar.MAX_COUNT) { "Maximal 100 Kalender." }
            return value.id
        }
        val categories = linkedMapOf<String, EventCategory>()
        fun category(c: Component, fallback: Long? = null): Long? {
            val property = c.props.firstOrNull { it.name == "CATEGORIES" } ?: return fallback
            val name = property.value.split(Regex("(?<!\\\\),")).map { unescape(it).trim() }.firstOrNull(String::isNotEmpty)?.take(40)?.trim() ?: return fallback
            val key = name.lowercase(java.util.Locale.ROOT)
            if (key !in categories && categories.size >= 100) return fallback
            return categories.getOrPut(key) {
                EventCategory(categories.size + 1L, name, c.one("X-GIMBO-CATEGORY-COLOR")?.value?.toLongOrNull() ?: 0xFF9DCBEA).checked()
            }.id
        }
        val events = mutableListOf<Event>()
        val changes = mutableListOf<EventException>()
        var failure: RuntimeException? = null
        var unreadable = 0
        fun attempt(count: Int, block: () -> Unit) {
            val calendarKeys = calendars.keys.toSet(); val categoryKeys = categories.keys.toSet(); val before = unreadable
            try { block() } catch (error: RuntimeException) { calendars.keys.retainAll(calendarKeys); categories.keys.retainAll(categoryKeys); failure = failure ?: error; unreadable = before + count }
        }
        val grouped = entries.withIndex().groupBy({ (index, c) -> c.props.firstOrNull { it.name == "UID" }?.value?.takeIf(String::isNotBlank) ?: "\u0000$index" }, { it.value })
        val uids = HashMap<Long, String>()
        grouped.forEach { (key, group) -> attempt(group.size) {
            require(group.none { c -> c.props.any { it.name == TOO_LONG } }) { "Ungültige ICS-Datei." }
            val roots = group.filter { it.one("RECURRENCE-ID") == null }
            if (roots.isEmpty()) {
                group.forEach { c -> attempt(1) {
                    if (c.one("STATUS")?.value.equals("CANCELLED", true)) return@attempt
                    val single = readEvent(c, events.size + 1L, calendar(c), floatingZone, untitled).copy(categoryId = category(c))
                    events += single
                    if (!key.startsWith('\u0000')) uids[single.id] = key + "#" + c.one("RECURRENCE-ID")!!.value
                } }
                return@attempt
            }
            if (roots.size > 1 && roots.size == group.size) {
                val taken = mutableSetOf<Triple<String, String, String>>()
                roots.forEach { c -> attempt(1) {
                    if (c.one("STATUS")?.value.equals("CANCELLED", true)) return@attempt
                    val single = readEvent(c, events.size + 1L, calendar(c), floatingZone, untitled).copy(categoryId = category(c))
                    if (!taken.add(Triple(single.start, single.end, single.title))) return@attempt
                    events += single; changes += excluded(c, single)
                    if (!key.startsWith('\u0000')) uids[single.id] = key + "@" + single.start
                } }
                return@attempt
            }
            val unique = roots.distinctBy { c -> c.props.filter { it.name in setOf("DTSTART", "DTEND", "DURATION", "RRULE", "SUMMARY") }.toSet() }
            require(unique.size == 1) { "ICS enthält doppelte oder fehlende Serienursprünge." }
            val root = unique.single()
            if (root.one("STATUS")?.value.equals("CANCELLED", true)) return@attempt
            val event = readEvent(root, events.size + 1L, calendar(root), floatingZone, untitled).copy(categoryId = category(root))
            val own = excluded(root, event).toMutableList()
            val seen = mutableSetOf<String>()
            group.filter { it.one("RECURRENCE-ID") != null }.forEach { c -> attempt(1) {
                val rec = c.one("RECURRENCE-ID")!!
                require("RANGE" !in rec.params) { "Diese ICS-Funktion wird noch nicht unterstützt." }
                val original = exclusion(rec, event)
                if (original in seen && roots.size > 1) return@attempt
                require(original !in seen) { "Ungültige Serienausnahme." }
                val replacement = if (c.one("STATUS")?.value.equals("CANCELLED", true)) null else readEvent(c, event.id,
                    if (c.one("X-LUMA-CALENDAR-ID") == null) event.calendarId else calendar(c), ZoneId.of(event.zone), untitled, event).copy(categoryId = category(c, if (c.one("X-GIMBO-KIND") != null) null else event.categoryId))
                val change = EventException(event.id, original, replacement).checked(event)
                seen += original; own.removeAll { it.originalStart == original }; own += change
            } }
            events += event; changes += own
            if (!key.startsWith('\u0000')) uids[event.id] = key
        } }
        if (events.isEmpty()) failure?.let { throw it }
        require(events.size <= 10000) { "Maximal 10.000 Termine pro Import." }
        require(changes.size <= 10000 && changes.map { it.eventId to it.originalStart }.distinct().size == changes.size) { "Maximal 10.000 Serienausnahmen." }
        return CalendarBackup(calendars.values.toList(), events, changes, categories = categories.values.toList(), skipped = unreadable, uids = uids)
    }
    private fun customZone(block: TimeZoneBlock, name: String, floatingZone: ZoneId): ZoneId {
        block.props.firstOrNull { it.name == "X-LIC-LOCATION" }?.let { runCatching { ZoneId.of(it.value.trim()) }.getOrNull() }?.let { return it }
        data class Rule(val daylight: Boolean, val start: String, val offset: ZoneOffset, val month: Int, val repeating: Boolean)
        val rules = block.rules.mapNotNull { (daylight, props) -> runCatching {
            val start = props.first { it.name == "DTSTART" }.value.trim(); val rule = props.firstOrNull { it.name == "RRULE" }?.value?.uppercase()
            Rule(daylight, start, ZoneOffset.of(props.first { it.name == "TZOFFSETTO" }.value.trim()), rule?.let { Regex("BYMONTH=([0-9]{1,2})").find(it)?.groupValues?.get(1)?.toInt() } ?: start.substring(4, 6).toInt(), rule != null)
        }.getOrNull() }
        val standard = rules.filter { !it.daylight }.maxWithOrNull(compareBy<Rule> { it.repeating }.thenBy { it.start }) ?: return floatingZone
        val daylight = rules.filter { it.daylight && it.repeating }.maxByOrNull { it.start }?.takeIf { standard.repeating }
        val from = LocalDate.of(LocalDate.now(floatingZone).year, 1, 1).atStartOfDay(ZoneOffset.UTC).toInstant(); val to = from.plus(Duration.ofDays(365))
        fun transitions(zone: ZoneId) = generateSequence(zone.rules.nextTransition(from)) { zone.rules.nextTransition(it.instant) }.takeWhile { it.instant < to }.map { it.dateTimeBefore.monthValue to it.offsetAfter }.toSet()
        val wanted = daylight?.let { setOf(it.month to it.offset, standard.month to standard.offset) } ?: emptySet()
        val candidates = (listOf(ZoneId.systemDefault(), floatingZone) + ZoneId.getAvailableZoneIds().filter { '/' in it && !it.startsWith("Etc/") && !it.startsWith("SystemV/") }.sorted().map(ZoneId::of)).distinct()
        val matches = candidates.filter { zone -> transitions(zone) == wanted && (daylight != null || zone.rules.getOffset(from) == standard.offset) }
        fun city(zone: ZoneId) = zone.id.substringAfterLast('/').replace('_', ' ').let { name.indexOf(it, ignoreCase = true) }
        return matches.filter { city(it) >= 0 }.minByOrNull(::city) ?: matches.firstOrNull()
            ?: candidates.firstOrNull { zone -> transitions(zone).map { it.second }.toSet() == wanted.map { it.second }.toSet() && wanted.isNotEmpty() } ?: standard.offset
    }
    private fun readEvent(c: Component, id: Long, calendarId: Long, defaultZone: ZoneId, untitled: String, parent: Event? = null): Event {
        require(c.props.none { it.name in setOf("RDATE", "EXRULE") }) { "Diese ICS-Funktion wird noch nicht unterstützt." }
        val startProperty = c.one("DTSTART") ?: error("Ungültige ICS-Datei.")
        val day = startProperty.params["VALUE"] == "DATE"
        val start = date(startProperty, defaultZone)
        val zone = start.zone
        val nominal = local(startProperty, zone)
        val endProperty = c.one("DTEND"); val length = c.one("DURATION")
        require(endProperty == null || length == null) { "Ungültige ICS-Datei." }
        require(endProperty == null || (endProperty.params["VALUE"] == "DATE") == day) { "Ungültige ICS-Datei." }
        val end = (endProperty?.let { local(it, zone) } ?: length?.let { duration(it.value).let { (days, seconds) -> if (day) nominal.plusDays(days).plusSeconds(seconds) else nominal.atZone(zone).plusDays(days).plusSeconds(seconds).withZoneSameInstant(zone).toLocalDateTime() } } ?: nominal)
            .let { if (it == nominal) if (day) nominal.plusDays(1) else nominal.plusMinutes(1) else it }
        val reminders = reminders(c, day, parent)
        var event = Event(id = id, title = c.text("SUMMARY").trim().ifBlank { parent?.title ?: untitled }.take(200), start = nominal.toString(), end = end.toString(), zone = zone.id,
            allDay = day, calendarId = calendarId, location = c.text("LOCATION", parent?.location ?: "").trim().take(1000), notes = c.text("DESCRIPTION", parent?.notes ?: "").trim().take(10000),
            reminderMinutes = reminders.second.firstOrNull() ?: -1, additionalReminders = reminders.second.drop(1), allDayReminderTime = reminders.first,
            birthYear = c.one("X-GIMBO-BIRTH-YEAR")?.value?.toIntOrNull()?.takeIf { it in 1900..2100 } ?: parent?.birthYear,
            category = c.one("X-GIMBO-KIND")?.value?.let { v -> Category.entries.firstOrNull { it.name == v && it != Category.HOLIDAY } }
                ?: parent?.category ?: if (c.one("X-GIMBO-BIRTH-YEAR") != null) Category.BIRTHDAY else Category.PERSONAL)
        c.one("RRULE")?.let { rule ->
            require(parent == null) { "Diese ICS-Funktion wird noch nicht unterstützt." }
            val fields = rule.value.uppercase().split(';').map { part -> part.split('=', limit = 2).also { require(it.size == 2) { "Ungültige ICS-Datei." } } }
            val r = fields.associate { it[0] to it[1] }
            require(r.size == fields.size && r.keys.all { it in setOf("FREQ", "INTERVAL", "UNTIL", "COUNT", "BYDAY", "BYMONTHDAY", "BYMONTH", "WKST") }) { "Diese ICS-Wiederholung wird noch nicht unterstützt." }
            val repeat = Repeat.entries.firstOrNull { it != Repeat.NONE && it.name == r["FREQ"] } ?: error("Diese ICS-Wiederholung wird noch nicht unterstützt.")
            require(r["BYDAY"] == null || (repeat == Repeat.WEEKLY && r["BYDAY"] == listOf("MO", "TU", "WE", "TH", "FR", "SA", "SU")[start.dayOfWeek.value - 1])) { "Diese ICS-Wiederholung wird noch nicht unterstützt." }
            require(r["BYMONTHDAY"] == null || (repeat in listOf(Repeat.MONTHLY, Repeat.YEARLY) && r["BYMONTHDAY"] == start.dayOfMonth.toString())) { "Diese ICS-Wiederholung wird noch nicht unterstützt." }
            require(r["BYMONTH"] == null || (repeat == Repeat.YEARLY && r["BYMONTH"] == start.monthValue.toString())) { "Diese ICS-Wiederholung wird noch nicht unterstützt." }
            val interval = r["INTERVAL"]?.toIntOrNull() ?: if ("INTERVAL" in r) 0 else 1
            require(interval in 1..99 && !("UNTIL" in r && "COUNT" in r)) { "Diese ICS-Wiederholung wird noch nicht unterstützt." }
            var until: LocalDate? = r["UNTIL"]?.let { value ->
                if (value.length == 8) LocalDate.parse(value, DateTimeFormatter.BASIC_ISO_DATE) else {
                    val finish = date(Property("UNTIL", emptyMap(), value), zone).withZoneSameInstant(zone).toLocalDateTime()
                    finish.toLocalDate().minusDays(if (finish.toLocalTime() < nominal.toLocalTime()) 1 else 0)
                }
            }?.let { minOf(it, LocalDate.of(2100, 12, 31)) }
            r["COUNT"]?.let { value ->
                val count = value.toIntOrNull() ?: 0
                require(count in 1..10000) { "Diese ICS-Wiederholung wird noch nicht unterstützt." }
                var found = 0; var index = 0L
                while (found < count) {
                    require(index * interval <= 240000) { "Serienende: maximal 2100." }
                    val candidate = EventEngine.candidate(nominal, repeat, index++ * interval) ?: continue
                    if (candidate.year > 2100) break
                    found++; until = candidate.toLocalDate()
                }
            }
            event = event.copy(repeat = repeat, interval = interval, until = until?.toString())
        }
        return event.checked()
    }
    private fun reminders(c: Component, allDay: Boolean, parent: Event?): Pair<String, List<Int>> {
        val triggers = c.alarms.mapNotNull { properties -> runCatching {
            val alarm = Component(properties.toMutableList())
            require(alarm.one("ACTION")?.value.equals("DISPLAY", true))
            val trigger = alarm.one("TRIGGER") ?: error("Ungültige ICS-Datei.")
            require(trigger.params["VALUE"] in listOf(null, "DURATION") && trigger.params["RELATED"] in listOf(null, "START"))
            val seconds = duration(trigger.value).let { (days, seconds) -> days * 86400 + seconds }
            require(seconds % 60 == 0L && seconds in -40320L * 60..1439L * 60 && (allDay || seconds <= 0))
            seconds / 60
        }.getOrNull() }.distinct().take(5)
        val clock = c.one("X-GIMBO-ALLDAY-REMINDER-TIME")?.value ?: if (triggers.any { it > 0 }) LocalTime.MIDNIGHT.plusMinutes(triggers.max()).toString() else parent?.allDayReminderTime ?: "00:00"
        val base = if (allDay) LocalTime.parse(clock).toSecondOfDay() / 60 else 0
        val values = if (triggers.isNotEmpty()) triggers.map { (base - it).toInt() }.distinct().filter { it in 0..40320 } else c.one("X-LUMA-REMINDER")?.value?.toInt()?.let { if (it < 0) emptyList() else listOf(it) } ?: parent?.reminderOffsets.orEmpty()
        require(values.all { it in 0..40320 }) { "Diese ICS-Erinnerung wird noch nicht unterstützt." }
        return clock to values
    }
    private fun excluded(root: Component, event: Event): List<EventException> {
        val own = mutableListOf<EventException>()
        root.props.filter { it.name == "EXDATE" }.forEach { p ->
            p.value.split(',').forEach { date ->
                val original = date.trim().takeIf(String::isNotEmpty)?.let { runCatching { exclusion(p.copy(value = it), event) }.getOrNull() }
                if (original != null) runCatching { EventException(event.id, original).checked(event) }.getOrNull()?.let { change -> if (own.none { it.originalStart == change.originalStart }) own += change }
            }
        }
        return own
    }

    private fun exclusion(p: Property, parent: Event): String =
        if (p.params["VALUE"] == "DATE" && !parent.allDay) LocalDate.parse(p.value.take(8), java.time.format.DateTimeFormatter.BASIC_ISO_DATE).atTime(LocalDateTime.parse(parent.start).toLocalTime()).toString()
        else if (p.params["VALUE"] != "DATE" && parent.allDay) LocalDate.parse(p.value.take(8), java.time.format.DateTimeFormatter.BASIC_ISO_DATE).atStartOfDay().toString()
        else originalDate(p, parent)
    private fun originalDate(p: Property, parent: Event): String {
        require((p.params["VALUE"] == "DATE") == parent.allDay) { "Ungültige Serienausnahme." }
        return local(p, ZoneId.of(parent.zone)).toString()
    }
    private fun duration(value: String): Pair<Long, Long> {
        val match = Regex("([+-]?)P(?:([0-9]{1,6})W)?(?:([0-9]{1,6})D)?(?:T(?:([0-9]{1,7})H)?(?:([0-9]{1,9})M)?(?:([0-9]{1,10})S)?)?").matchEntire(value.trim().uppercase())
        require(match != null && match.groupValues.drop(2).any(String::isNotEmpty)) { "Ungültige ICS-Datei." }
        val n = match.groupValues.map { it.toLongOrNull() ?: 0L }; val sign = if (match.groupValues[1] == "-") -1 else 1
        return sign * (n[2] * 7 + n[3]) to sign * (n[4] * 3600 + n[5] * 60 + n[6])
    }
    private fun zoneOf(name: String): ZoneId = runCatching { ZoneId.of(name, ZoneId.SHORT_IDS) }.recoverCatching {
        val parts = name.split('/').filter(String::isNotBlank)
        if (name.startsWith("/")) parts.indices.drop(1).firstNotNullOfOrNull { i -> runCatching { ZoneId.of(parts.drop(i).joinToString("/")) }.getOrNull() }!!
        else ZoneId.of(android.icu.util.TimeZone.getIDForWindowsID(name, "001")!!)
    }.getOrElse { error("Diese ICS-Zeitzone wird noch nicht unterstützt.") }
    private fun local(p: Property, zone: ZoneId): LocalDateTime = when {
        p.params["VALUE"] == "DATE" -> LocalDate.parse(p.value, DateTimeFormatter.BASIC_ISO_DATE).atStartOfDay()
        !p.value.endsWith('Z') && p.params["TZID"].let { it == null || zoneOf(it) == zone } -> LocalDateTime.parse(p.value, basic)
        else -> date(p, zone).withZoneSameInstant(zone).toLocalDateTime()
    }
    private fun date(p: Property, defaultZone: ZoneId): ZonedDateTime {
        require(p.params["VALUE"] in listOf(null, "DATE", "DATE-TIME")) { "Diese ICS-Funktion wird noch nicht unterstützt." }
        val zone = p.params["TZID"]?.let(::zoneOf) ?: defaultZone
        return if (p.params["VALUE"] == "DATE") LocalDate.parse(p.value, DateTimeFormatter.BASIC_ISO_DATE).atStartOfDay(zone)
        else if (p.value.endsWith('Z')) LocalDateTime.parse(p.value.dropLast(1), basic).atZone(ZoneOffset.UTC)
        else LocalDateTime.parse(p.value, basic).atZone(zone)
    }
    private fun property(line: String): Property {
        var quoted = false
        val colon = line.indexOfFirst { char -> if (char == '"') quoted = !quoted; char == ':' && !quoted }
        require(colon > 0) { "Ungültige ICS-Datei." }
        val head = mutableListOf(StringBuilder()); quoted = false
        line.substring(0, colon).forEach { char -> if (char == '"') quoted = !quoted; if (char == ';' && !quoted) head += StringBuilder() else head.last().append(char) }
        val params = head.drop(1).associate { val pair = it.split('=', limit = 2); require(pair.size == 2) { "Ungültige ICS-Datei." }
            val key = pair[0].uppercase(); key to pair[1].trim('"').let { value -> if (key in setOf("VALUE", "RELATED")) value.uppercase() else value } }
        require(params.size == head.size - 1) { "Ungültige ICS-Datei." }
        return Property(head.first().toString().uppercase(), params, line.substring(colon + 1))
    }
    internal fun unescape(s: String): String {
        val out = StringBuilder(); var i = 0
        while (i < s.length) { val c = s[i++]; if (c == '\\' && i < s.length) { val next = s[i++]; out.append(if (next in "nN") '\n' else next) } else out.append(c) }
        return out.toString()
    }
    internal fun escape(s: String) = s.replace("\\", "\\\\").replace("\r\n", "\n").replace("\r", "\n").replace("\n", "\\n").replace(";", "\\;").replace(",", "\\,")
    internal fun fold(line: String): String {
        val out = StringBuilder(); var bytes = 0
        line.codePoints().forEach { cp -> val s = String(Character.toChars(cp)); val length = s.toByteArray(Charsets.UTF_8).size
            if (bytes + length > 75) { out.append("\r\n "); bytes = 1 }; out.append(s); bytes += length }
        return out.toString()
    }
    private fun tzid(zone: String) = if (zone == "Z") "UTC" else zone
    private fun tzParam(zone: String) = tzid(zone).let { if (it.any { c -> c in ":;," }) "\"$it\"" else it }
    fun write(events: List<Event>, calendars: List<UserCalendar>, exceptions: List<EventException>, categories: List<EventCategory> = emptyList(), namespace: String = UUID.randomUUID().toString()): String {
        val lines = mutableListOf("BEGIN:VCALENDAR", "VERSION:2.0", "PRODID:-//Gimbo//Gimbo Kalender//EN", "CALSCALE:GREGORIAN")
        (events.map { tzid(it.zone) } + exceptions.mapNotNull { it.replacement?.zone?.let(::tzid) }).distinct().forEach { zone -> lines += timezone(ZoneId.of(zone)) }
        fun dates(event: Event): List<String> {
            fun dateLine(name: String, value: String) = if (event.allDay) "$name;VALUE=DATE:${LocalDateTime.parse(value).toLocalDate().format(DateTimeFormatter.BASIC_ISO_DATE)}"
                else "$name;TZID=${tzParam(event.zone)}:${LocalDateTime.parse(value).format(basic)}"
            return listOf(dateLine("DTSTART", event.start), dateLine("DTEND", event.end))
        }
        fun fields(e: Event) = listOf("SUMMARY:${escape(e.title)}", "LOCATION:${escape(e.location)}", "DESCRIPTION:${escape(e.notes)}",
            "X-LUMA-REMINDER:${e.reminderMinutes}", "X-LUMA-CALENDAR-ID:${e.calendarId}", "X-LUMA-CALENDAR-NAME:${escape(calendars.firstOrNull { it.id == e.calendarId }?.name ?: "ICS")}", "X-LUMA-CALENDAR-COLOR:${e.calendarColor(calendars)}", "X-GIMBO-ALLDAY-REMINDER-TIME:${e.allDayReminderTime}", "X-GIMBO-KIND:${e.category.name}") + listOfNotNull(calendars.firstOrNull { it.id == e.calendarId }?.defaultCategory?.let { "X-GIMBO-CALENDAR-KIND:${it.name}" }) + listOfNotNull(e.birthYear?.let { "X-GIMBO-BIRTH-YEAR:$it" }) + (categories.firstOrNull { it.id == e.categoryId }?.let { listOf("CATEGORIES:${escape(it.name)}", "X-GIMBO-CATEGORY-COLOR:${it.color}") } ?: emptyList())
        fun alarm(e: Event) = e.reminderOffsets.flatMap { minutes ->
            val offset = (if (e.allDay) LocalTime.parse(e.allDayReminderTime).toSecondOfDay() / 60 else 0) - minutes
            listOf("BEGIN:VALARM", "ACTION:DISPLAY", "TRIGGER:${if (offset < 0) "-" else ""}PT${kotlin.math.abs(offset)}M", "DESCRIPTION:${escape(e.title)}", "END:VALARM")
        }
        val stamp = "DTSTAMP:${utc.format(Instant.now())}Z"
        val byEvent = exceptions.groupBy { it.eventId }
        events.forEach { e ->
            val uid = "UID:$namespace-event-${e.id}@luma.calendar"
            lines += listOf("BEGIN:VEVENT", uid, stamp) + dates(e) + fields(e)
            if (e.repeat != Repeat.NONE) {
                val until = e.until?.let { day -> if (e.allDay) LocalDate.parse(day).format(DateTimeFormatter.BASIC_ISO_DATE)
                    else utc.format(LocalDate.parse(day).atTime(LocalTime.MAX).atZone(ZoneId.of(e.zone)).toInstant()) + "Z" }
                lines += "RRULE:FREQ=${e.repeat.name};INTERVAL=${e.interval}" + (until?.let { ";UNTIL=$it" } ?: "")
            }
            lines += alarm(e); lines += "END:VEVENT"
            byEvent[e.id].orEmpty().forEach { change ->
                val replacement = change.replacement ?: e.futureDraft(change.originalStart).copy(repeat = Repeat.NONE, interval = 1, until = null, reminderMinutes = -1)
                lines += listOf("BEGIN:VEVENT", uid, stamp) + dates(replacement)
                lines += if (e.allDay) "RECURRENCE-ID;VALUE=DATE:${LocalDateTime.parse(change.originalStart).toLocalDate().format(DateTimeFormatter.BASIC_ISO_DATE)}"
                    else "RECURRENCE-ID;TZID=${tzParam(e.zone)}:${LocalDateTime.parse(change.originalStart).format(basic)}"
                if (change.replacement == null) lines += "STATUS:CANCELLED" else { lines += fields(replacement); lines += alarm(replacement) }
                lines += "END:VEVENT"
            }
        }
        lines += "END:VCALENDAR"
        return lines.joinToString("\r\n", postfix = "\r\n", transform = ::fold)
    }
    private fun timezone(zone: ZoneId): List<String> {
        val rules = zone.rules
        val out = mutableListOf("BEGIN:VTIMEZONE", "TZID:${zone.id}")
        if (rules.isFixedOffset) {
            val offset = offset(rules.getOffset(Instant.EPOCH))
            out += listOf("BEGIN:STANDARD", "DTSTART:19700101T000000", "TZOFFSETFROM:$offset", "TZOFFSETTO:$offset", "END:STANDARD")
        } else {
            val transitions = mutableListOf<java.time.zone.ZoneOffsetTransition>()
            var cursor = LocalDate.of(1899, 12, 31).atStartOfDay(ZoneOffset.UTC).toInstant()
            val end = LocalDate.of(2102, 1, 1).atStartOfDay(ZoneOffset.UTC).toInstant()
            while (true) { val transition = rules.nextTransition(cursor) ?: break; if (transition.instant >= end) break; transitions += transition; cursor = transition.instant.plusSeconds(1) }
            transitions.groupBy { Triple(it.offsetBefore, it.offsetAfter, rules.isDaylightSavings(it.instant)) }.forEach { (key, group) ->
                val type = if (key.third) "DAYLIGHT" else "STANDARD"
                out += listOf("BEGIN:$type", "DTSTART:${group.first().dateTimeBefore.format(basic)}", "TZOFFSETFROM:${offset(key.first)}", "TZOFFSETTO:${offset(key.second)}")
                if (group.size > 1) out += "RDATE:" + group.drop(1).joinToString(",") { it.dateTimeBefore.format(basic) }
                out += "END:$type"
            }
        }
        out += "END:VTIMEZONE"; return out
    }
    private fun offset(value: ZoneOffset): String = (if (value.totalSeconds < 0) "-" else "+") + kotlin.math.abs(value.totalSeconds).let { seconds -> "%02d%02d".format(java.util.Locale.ROOT, seconds / 3600, seconds % 3600 / 60) + if (seconds % 60 != 0) "%02d".format(java.util.Locale.ROOT, seconds % 60) else "" }
}

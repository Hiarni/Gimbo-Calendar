package de.luma.calendar.model

import org.json.JSONArray
import org.json.JSONObject
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZonedDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

enum class ShiftResume(val label: String) { POSITION("An fester Stelle im Zyklus"), PAUSE("Dort, wo unterbrochen wurde"), CONTINUE("Als ob nichts gewesen wäre") }
enum class ShiftEvery(val label: String) { WEEKS("Wochen"), MONTHS("Monate") }

data class ShiftType(val id: String, val name: String, val short: String, val color: Long, val start: String? = null, val end: String? = null,
    val off: Boolean = false, val shown: Boolean = true, val credit: Boolean = false, val pause: Int = 0, val pauseAt: String? = null, val bonus: Int = 0) : java.io.Serializable {
    val minutes: Int get() = if (start == null || end == null || off) 0 else shiftLength(start, end)
    val rest: Int get() = pause.coerceIn(0, minutes)
    val breakAt: String? get() = pauseAt?.takeIf { rest > 0 && shiftLength(start!!, it) % 1440 + rest <= minutes }
    val paid: Int get() = minutes - rest
    val extended: Boolean get() = pause > 0 || bonus > 0
    fun checked(): ShiftType {
        require(id.isNotBlank() && id.length <= 12 && name.trim().length in 1..30 && short.trim().length in 1..4) { "Schichtname: 1 bis 30 Zeichen, Kürzel 1 bis 4 Zeichen." }
        require(color in 0xFF000000..0xFFFFFFFF) { "Ungültige Schichtfarbe." }
        require((start == null) == (end == null) && listOfNotNull(start, end).all { runCatching { LocalTime.parse(it) }.isSuccess && it.length == 5 }) { "Bitte Beginn und Ende der Schicht prüfen." }
        require(pause in 0..720 && (pause == 0 || minutes == 0 || pause < minutes) && bonus in 0..ShiftPay.MAX_WAGE && (pauseAt == null || pauseAt.length == 5 && runCatching { LocalTime.parse(pauseAt) }.isSuccess)) { "Die Pause muss kürzer sein als die Schicht." }
        val timed = minutes > 0
        return copy(name = name.trim(), short = short.trim(), credit = credit && off, pause = if (timed) pause else 0, pauseAt = breakAt, bonus = if (off) 0 else bonus)
    }
}

private fun shiftMinute(time: String): Long = LocalTime.parse(time).toSecondOfDay() / 60L

internal fun shiftLength(start: String, end: String): Int = Duration.between(LocalTime.parse(start), LocalTime.parse(end)).toMinutes().toInt().let { if (it <= 0) it + 1440 else it }

data class ShiftRecord(val start: String? = null, val end: String? = null, val pause: Int? = null, val note: String = "", val offset: Boolean = false) : java.io.Serializable {
    val empty: Boolean get() = start == null && pause == null && note.isBlank() && !offset
    fun checked(): ShiftRecord {
        require((start == null) == (end == null) && listOfNotNull(start, end).all { it.length == 5 && runCatching { LocalTime.parse(it) }.isSuccess }) { "Bitte Beginn und Ende der Schicht prüfen." }
        require((pause ?: 0) in 0..720 && (pause ?: 0).let { it == 0 || start == null || end == null || it < shiftLength(start, end) }) { "Die Pause muss kürzer sein als die Schicht." }
        require(note.length <= MAX_NOTE) { "Bitte Eingaben prüfen." }
        return copy(note = note.trim())
    }
    companion object { const val MAX_NOTE = 200 }
}

data class ShiftBreak(val name: String, val first: String, val every: Int, val unit: ShiftEvery, val days: Int, val pattern: List<String>,
    val byWeekday: Boolean = false, val resume: ShiftResume = ShiftResume.POSITION, val position: Int = 0, val until: String? = null, val since: String? = null) : java.io.Serializable {
    fun checked(ids: Set<String>, cycleSize: Int): ShiftBreak {
        require(listOfNotNull(first, until, since).all { d -> runCatching { LocalDate.parse(d).year in 1900..2100 }.getOrDefault(false) }) { "Bitte Eingaben prüfen." }
        require(name.trim().length in 1..30 && every in 1..120 && days in 1..366 && pattern.all { it in ids } && (if (byWeekday) pattern.size == 7 else pattern.size in 1..366) && position in 0 until cycleSize &&
            (unit == ShiftEvery.MONTHS && every * 28 >= days || unit == ShiftEvery.WEEKS && every * 7 >= days)) { "Bitte die Sonderphasen prüfen: Sie dürfen nicht länger als ihr Abstand sein." }
        return this
    }
    fun starts(through: LocalDate): Sequence<LocalDate> {
        val begin = LocalDate.parse(first); val last = until?.let(LocalDate::parse); val lower = since?.let(LocalDate::parse)
        return generateSequence(0L) { it + 1 }.map { k -> if (unit == ShiftEvery.MONTHS) begin.plusMonths(k * every) else begin.plusWeeks(k * every) }
            .takeWhile { it <= through && (last == null || it <= last) }.filter { lower == null || it >= lower }
    }
    fun startingAt(date: LocalDate): ShiftBreak {
        fun at(begin: LocalDate, k: Long) = if (unit == ShiftEvery.MONTHS) begin.plusMonths(k * every) else begin.plusWeeks(k * every)
        val lower = since?.let(LocalDate::parse) ?: return copy(first = date.toString())
        if (date >= lower) return copy(first = date.toString())
        val begin = LocalDate.parse(first)
        return copy(first = date.toString(), since = at(date, generateSequence(0L) { it + 1 }.first { at(begin, it) >= lower }).toString())
    }
    fun typeAt(start: LocalDate, date: LocalDate): String =
        if (byWeekday) pattern[date.dayOfWeek.value - 1] else pattern[Math.floorMod(ChronoUnit.DAYS.between(start, date), pattern.size.toLong()).toInt()]
}

data class ShiftDay(val date: LocalDate, val type: ShiftType?, val position: Int?, val phase: ShiftBreak?, val changed: Boolean, val record: ShiftRecord? = null, val free: Boolean = false) {
    private val worked: ShiftType? get() = type?.takeIf { !it.off }
    val start: String? get() = worked?.let { record?.start ?: it.start }
    val end: String? get() = worked?.let { record?.end ?: it.end }
    val shift: Long get() {
        val planned = worked?.takeIf { it.minutes > 0 } ?: return 0
        if (record?.start == null || length == 0) return 0
        val begin = shiftMinute(planned.start!!); val actual = shiftMinute(record.start)
        fun shared(days: Long) = (actual + days * 1440).let { minOf(it + length, begin + planned.minutes) - maxOf(it, begin) }
        val best = longArrayOf(0, 1, -1).maxBy { shared(it).coerceAtLeast(0) }
        if (shared(best) > 0) return best
        val near = if (actual < 360) 1L else if (actual + length <= 1440 || begin < 360) -1L else 0L
        return if (shared(near) >= -240 && shared(near) > shared(0)) near else 0
    }
    val length: Int get() { val from = start; val to = end; return if (from == null || to == null) 0 else shiftLength(from, to) }
    val rest: Int get() = (record?.pause ?: type?.pause ?: 0).coerceIn(0, length)
    val paid: Int get() = length - rest
    val extra: String? get() = if (!free || worked == null) null else if (record?.offset == true) "Ersatzruhe" else "Mehrarbeit"
    val additional: Boolean get() = extra != null && record?.offset != true
    val overtime: Int get() = if (additional) paid else if (record?.start == null && record?.pause == null || (worked?.minutes ?: 0) == 0) 0 else (paid - type!!.paid).coerceAtLeast(0)
    val timed: Boolean get() = record?.let { it.start != null || it.pause != null } == true
}

data class ShiftPlan(val id: Long, val name: String, val types: List<ShiftType>, val cycle: List<String>, val anchor: String, val from: String = anchor,
    val end: String? = null, val breaks: List<ShiftBreak> = emptyList(), val overrides: Map<String, String> = emptyMap(), val enabled: Boolean = true,
    val remind: Boolean = false, val remindAt: String = "20:00", val target: Int = 0, val weekly: Boolean = false, val partner: Boolean = false,
    val pay: ShiftPay = ShiftPay(), val records: Map<String, ShiftRecord> = emptyMap()) : java.io.Serializable {
    val extended: Boolean get() = records.isNotEmpty() || pay.extended || types.any { it.extended }
    val modern: Boolean get() = pay.modern || types.any { it.bonus > ShiftPay.OLD_WAGE }
    fun landed(device: PayLand): ShiftPlan = pay.landed(device).let { if (it === pay) this else copy(pay = it) }

    fun checked(): ShiftPlan {
        require(id in 1..999 && name.trim().length in 1..40) { "Name des Schichtplans: 1 bis 40 Zeichen." }
        require(types.size in 1..20 && types.map { it.id }.distinct().size == types.size) { "Ein Schichtplan braucht 1 bis 20 Schichtarten." }
        val ids = types.map { it.id }.toSet()
        require(cycle.size in 1..366 && cycle.all { it in ids }) { "Der Zyklus braucht 1 bis 366 Tage mit vorhandenen Schichten." }
        val dates = listOfNotNull(anchor, from, end) + overrides.keys + records.keys
        require(dates.all { d -> runCatching { LocalDate.parse(d).year in 1900..2100 }.getOrDefault(false) }) { "Bitte Eingaben prüfen." }
        require(end == null || LocalDate.parse(end) >= LocalDate.parse(from)) { "Das Ende liegt vor dem Beginn." }
        require(breaks.size <= MAX_BREAKS) { "Bitte die Sonderphasen prüfen: Sie dürfen nicht länger als ihr Abstand sein." }
        breaks.forEach { it.checked(ids, cycle.size) }
        require(overrides.size <= 5000 && overrides.values.all { it.isEmpty() || it in ids }) { "Ungültige Tagesänderung." }
        require(remindAt.length == 5 && runCatching { LocalTime.parse(remindAt) }.isSuccess && target in 0..(if (weekly) 168 else 744) * 60) { "Bitte Eingaben prüfen." }
        require(records.size <= 5000) { "Ungültige Tagesänderung." }
        return copy(name = name.trim(), types = types.map { it.checked() }, breaks = breaks.map { it.copy(name = it.name.trim()) }, pay = pay.checked().fitting(types.map { it.id }), records = records.mapValues { it.value.checked() }.filterValues { !it.empty })
    }

    fun type(id: String) = types.firstOrNull { it.id == id }
    companion object { const val MAX_BREAKS = 20 }

    fun mergedDays(initial: ShiftPlan?, stored: ShiftPlan?): ShiftPlan {
        if (initial == null || stored == null || stored.overrides == initial.overrides && stored.records == initial.records) return this
        val kept = stored.records.toMutableMap()
        (records.keys + initial.records.keys).filter { records[it] != initial.records[it] }.forEach { key -> records[key]?.let { kept[key] = it } ?: kept.remove(key) }
        val days = stored.overrides.toMutableMap()
        (overrides.keys + initial.overrides.keys).filter { overrides[it] != initial.overrides[it] }.forEach { key -> overrides[key]?.let { days[key] = it } ?: days.remove(key) }
        val missing = days.values.filter { it.isNotEmpty() && type(it) == null }.distinct().mapNotNull(stored::type)
        return copy(types = types + missing, overrides = days, records = kept)
    }

    fun rewritesPast(before: ShiftPlan, today: LocalDate): Boolean {
        val current = ShiftPayroll.range(ShiftPayroll.month(today, before.pay.cut), before.pay.cut).first
        if (LocalDate.parse(before.from) >= current) return false
        val shared = before.types.map { it.id }.filter { type(it) != null }
        fun kinds(plan: ShiftPlan) = shared.map { id -> plan.type(id)!!.copy(name = "", short = "", color = 0, shown = true) }
        fun rates(plan: ShiftPlan) = plan.pay.copy(items = emptyList(), slips = emptyMap(), settled = emptyList(), flipped = emptyList(), banked = false, raises = plan.pay.raises.filter { LocalDate.parse(it.from) < current }.sortedBy { it.from })
        fun special(plan: ShiftPlan) = plan.breaks.filter { LocalDate.parse(it.first) < current }.map { rule -> rule.copy(name = "", until = rule.until?.takeIf { LocalDate.parse(it) < current }) }
        return kinds(this) != kinds(before) || cycle != before.cycle || anchor != before.anchor || special(this) != special(before) || before.target > 0 && (target != before.target || weekly != before.weekly) || before.pay.active && rates(this) != rates(before)
    }

    fun withRecord(date: LocalDate, record: ShiftRecord?): ShiftPlan = copy(records = if (record == null || record.empty) records - date.toString() else records + (date.toString() to record.checked()))

    fun asTemplate(id: Long, name: String): ShiftPlan = copy(id = id, name = name.trim().take(40), end = null, overrides = emptyMap(), records = emptyMap(), enabled = true, partner = false, pay = pay.recurring())

    fun started(id: Long, name: String, from: LocalDate): ShiftPlan = asTemplate(id, name).copy(from = from.toString())

    private data class Phase(val start: LocalDate, val end: LocalDate, val rule: ShiftBreak)

    private fun phases(through: LocalDate): List<Phase> {
        val begin = LocalDate.parse(from)
        val all = breaks.flatMap { rule -> rule.starts(through).map { Phase(it, it.plusDays(rule.days.toLong()), rule) }.filter { it.end > begin } }.sortedBy { it.start }
        val out = ArrayList<Phase>()
        for (phase in all) if (out.isEmpty() || phase.start >= out.last().end) out += phase
        return out
    }

    fun day(date: LocalDate): ShiftDay = days(date, date.plusDays(1)).single()

    fun planned(date: LocalDate): ShiftType? = copy(overrides = emptyMap()).day(date).type

    fun positionAt(date: LocalDate): Int? = if (date < LocalDate.parse(from)) null else copy(end = null, overrides = emptyMap()).day(date).position

    fun referenceDate(today: LocalDate): LocalDate? {
        val start = maxOf(today, LocalDate.parse(from))
        val open = copy(end = null, overrides = emptyMap())
        return open.days(start, start.plusDays(400)).firstOrNull { it.position != null }?.date
    }

    fun withPositionAt(date: LocalDate, index: Int): ShiftPlan {
        val current = positionAt(date) ?: return this
        val n = cycle.size
        val delta = Math.floorMod(index - current, n)
        if (delta == 0) return this
        val reset = phases(date).lastOrNull { it.end <= date && it.rule.resume == ShiftResume.POSITION }
        if (reset == null) return copy(anchor = LocalDate.parse(anchor).minusDays(delta.toLong()).toString())
        val i = breaks.indexOf(reset.rule)
        val moved = reset.rule.copy(position = Math.floorMod(reset.rule.position + delta, n))
        if (reset.rule.starts(reset.start).first() == reset.start || breaks.size >= MAX_BREAKS) return copy(breaks = breaks.mapIndexed { k, b -> if (k == i) moved else b })
        val earlier = reset.rule.copy(until = reset.start.minusDays(1).toString())
        return copy(breaks = breaks.take(i) + earlier + moved.copy(since = reset.start.toString()) + breaks.drop(i + 1))
    }

    fun withCycle(days: List<String>, today: LocalDate): ShiftPlan {
        val next = copy(cycle = days, breaks = breaks.map { it.copy(position = it.position.coerceAtMost(days.size - 1)) })
        return runCatching {
            referenceDate(today)?.takeIf { r -> phases(r).none { it.end <= r && it.rule.resume == ShiftResume.POSITION } }?.let { r -> positionAt(r)?.let { next.withPositionAt(r, it.coerceAtMost(days.size - 1)) } }
        }.getOrNull() ?: next
    }

    fun periodOf(shown: YearMonth, today: LocalDate): YearMonth {
        val near = shown.plusMonths(ChronoUnit.MONTHS.between(YearMonth.from(today), ShiftPayroll.month(today, pay.cut)))
        val begin = LocalDate.parse(from); val finish = end?.let(LocalDate::parse)
        val first = if (shown == YearMonth.from(begin)) maxOf(near, ShiftPayroll.month(begin, pay.cut)) else near
        return if (finish != null && shown == YearMonth.from(finish)) minOf(first, ShiftPayroll.month(finish, pay.cut)) else first
    }

    fun withFrom(date: LocalDate, today: LocalDate): ShiftPlan {
        val moved = copy(from = date.toString())
        val begin = LocalDate.parse(from)
        val at = if (date > begin) date else maxOf(today, begin)
        return runCatching { moved.referenceDate(at)?.let { r -> positionAt(r)?.let { moved.withPositionAt(r, it) } } }.getOrNull() ?: moved
    }

    fun withType(id: String, translate: (String) -> String): ShiftPlan =
        if (id.isEmpty() || types.any { it.id == id }) this else ShiftPresets.types[id]?.let { copy(types = types + it.copy(name = translate(it.name))) } ?: this

    fun withDays(first: LocalDate, last: LocalDate, id: String?, translate: (String) -> String = { it }): ShiftPlan {
        require(last >= first && ChronoUnit.DAYS.between(first, last) < 366) { "Bitte Eingaben prüfen." }
        val plan = if (id == null) this else withType(id, translate)
        val type = id?.let { plan.type(it) }
        val onlyWork = first != last && type != null && type.off && (type.credit || id == "ZA")
        val base = copy(overrides = emptyMap()).days(first, last.plusDays(1))
        val changed = overrides.toMutableMap()
        days(first, last.plusDays(1)).zip(base).forEach { (day, planned) ->
            val key = day.date.toString()
            when {
                id == null -> changed.remove(key)
                day.date < LocalDate.parse(from) || end != null && day.date > LocalDate.parse(end) -> Unit
                onlyWork && day.type.let { it == null || it.off && (!it.credit || id != "K") } -> Unit
                planned.type != null && planned.type.id == id -> changed.remove(key)
                else -> changed[key] = id
            }
        }
        val next = plan.copy(overrides = changed)
        val changedDays = days(first, last.plusDays(1)).zip(next.days(first, last.plusDays(1))).filter { (old, new) -> old.type?.id != new.type?.id }.associate { (_, new) -> new.date.toString() to (new.extra != null) }
        return if (records.keys.none { it in changedDays }) next else next.copy(records = records.mapValues { (date, record) -> changedDays[date]?.let { extra -> ShiftRecord(note = record.note, offset = record.offset && extra) } ?: record }.filterValues { !it.empty })
    }

    fun repaired(): ShiftPlan {
        val ids = types.map { it.id }.toSet()
        val fixedBreaks = breaks.filter { b -> b.pattern.isNotEmpty() && b.pattern.all { it in ids } }.map { it.copy(position = it.position.coerceIn(0, (cycle.size - 1).coerceAtLeast(0))) }
        val fixedOverrides = overrides.filter { (date, id) -> (id.isEmpty() || id in ids) && runCatching { LocalDate.parse(date).year in 1900..2100 }.getOrDefault(false) }
        val fixedRecords = records.filter { (date, record) -> runCatching { record.checked(); LocalDate.parse(date).year in 1900..2100 }.getOrDefault(false) }
        return copy(breaks = fixedBreaks, overrides = fixedOverrides, records = fixedRecords)
    }

    fun days(from: LocalDate, until: LocalDate): List<ShiftDay> {
        require(until > from && ChronoUnit.DAYS.between(from, until) <= 3660)
        val begin = LocalDate.parse(this.from); val last = end?.let(LocalDate::parse)
        val phases = phases(until)
        val n = cycle.size.toLong()
        var basePos = Math.floorMod(ChronoUnit.DAYS.between(LocalDate.parse(anchor), begin), n)
        var baseDate = begin
        var next = 0
        val out = ArrayList<ShiftDay>()
        var date = from
        while (date < until) {
            val override = overrides[date.toString()]
            if (date < begin || (last != null && date > last)) { out += ShiftDay(date, null, null, null, false); date = date.plusDays(1); continue }
            while (next < phases.size && phases[next].end <= date) {
                val p = phases[next]
                basePos = when (p.rule.resume) {
                    ShiftResume.POSITION -> p.rule.position.toLong()
                    ShiftResume.PAUSE -> Math.floorMod(basePos + ChronoUnit.DAYS.between(baseDate, p.start), n)
                    ShiftResume.CONTINUE -> Math.floorMod(basePos + ChronoUnit.DAYS.between(baseDate, p.end), n)
                }
                baseDate = p.end
                next++
            }
            val phase = phases.getOrNull(next)?.takeIf { it.start <= date }
            val position = if (phase == null) Math.floorMod(basePos + ChronoUnit.DAYS.between(baseDate, date), n).toInt() else null
            val planned = if (phase != null) phase.rule.typeAt(phase.start, date) else cycle[position!!]
            val id = override ?: planned
            out += ShiftDay(date, if (id.isEmpty()) null else type(id), position, phase?.rule, override != null, records[date.toString()], override != null && (planned.isEmpty() || type(planned)?.off != false))
            date = date.plusDays(1)
        }
        return out
    }
}

object ShiftEngine {
    const val CALENDAR_BASE = -4_000_000_000L
    private const val EVENT_BASE = -5_000_000_000L

    fun isShift(event: Event) = isShiftCalendar(event.calendarId)
    fun isShiftCalendar(id: Long) = id <= CALENDAR_BASE && id > CALENDAR_BASE - 100_000L
    fun planOf(event: Event) = (CALENDAR_BASE - event.calendarId) / 100
    fun dateOf(event: Event): LocalDate {
        val shown = LocalDate.parse(event.start.take(10)); val day = EVENT_BASE - planOf(event) * 100_000 - event.id
        return if (day - shown.toEpochDay() in -1..1) LocalDate.ofEpochDay(day) else shown
    }

    fun lag(event: Event): Long = LocalDate.parse(event.start.take(10)).toEpochDay() - dateOf(event).toEpochDay()

    fun moved(events: List<Event>, from: LocalDate, until: LocalDate, zone: ZoneId = ZoneId.systemDefault()): List<Occurrence> = events.filter { event ->
        isShift(event) && lag(event) != 0L && dateOf(event).let { it >= from && it < until }
    }.flatMap { event -> dateOf(event).let { EventEngine.occurrences(listOf(event), it.minusDays(1), it.plusDays(3), zone) } }

    fun own(plans: List<ShiftPlan>): List<ShiftPlan> = plans.filter { it.enabled && !it.partner }

    fun calendars(plans: List<ShiftPlan>): List<UserCalendar> = own(plans).let { visible -> visible.flatMap { plan ->
        plan.types.mapIndexed { index, type -> UserCalendar(CALENDAR_BASE - plan.id * 100 - index, if (visible.size > 1) "${type.name} · ${plan.name}" else type.name, type.color) }
    } }

    fun events(plans: List<ShiftPlan>, from: LocalDate, until: LocalDate, zone: ZoneId = ZoneId.systemDefault()): List<Event> {
        val visible = own(plans)
        return visible.flatMap { plan ->
            plan.days(from, until).mapNotNull { day ->
                val type = day.type?.takeIf { it.shown } ?: return@mapNotNull null
                val index = plan.types.indexOf(type)
                val title = if (visible.size > 1) "${type.name} · ${plan.name}" else type.name
                val calendar = CALENDAR_BASE - plan.id * 100 - index
                val id = EVENT_BASE - plan.id * 100_000 - day.date.toEpochDay()
                if (day.length > 0) {
                    val start = day.date.plusDays(day.shift).atTime(LocalTime.parse(day.start))
                    Event(id = id, title = title, start = start.toString(), end = start.plusMinutes(day.length.toLong()).toString(), zone = zone.id, calendarId = calendar)
                } else Event(id = id, title = title, start = day.date.atStartOfDay().toString(), end = day.date.plusDays(1).atStartOfDay().toString(), zone = zone.id, allDay = true, calendarId = calendar)
            }
        }
    }
}

object ShiftCodec {
    fun json(plans: List<ShiftPlan>): JSONArray = JSONArray().also { a -> plans.forEach { a.put(json(it)) } }
    fun json(p: ShiftPlan): JSONObject = JSONObject().put("id", p.id).put("name", p.name).put("anchor", p.anchor).put("from", p.from).put("end", p.end ?: JSONObject.NULL)
        .put("enabled", p.enabled).put("cycle", JSONArray(p.cycle))
        .put("types", JSONArray().also { a -> p.types.forEach { t -> a.put(JSONObject().put("id", t.id).put("name", t.name).put("short", t.short).put("color", t.color)
            .put("start", t.start ?: JSONObject.NULL).put("end", t.end ?: JSONObject.NULL).put("off", t.off).put("shown", t.shown).put("credit", t.credit)
            .also { o -> if (t.pause > 0) o.put("pause", t.pause); t.pauseAt?.let { o.put("pauseAt", it) }; if (t.bonus > 0) o.put("bonus", t.bonus) }) } })
        .put("breaks", JSONArray().also { a -> p.breaks.forEach { b -> a.put(JSONObject().put("name", b.name).put("first", b.first).put("every", b.every).put("unit", b.unit.name)
            .put("days", b.days).put("pattern", JSONArray(b.pattern)).put("byWeekday", b.byWeekday).put("resume", b.resume.name).put("position", b.position).put("until", b.until ?: JSONObject.NULL).put("since", b.since ?: JSONObject.NULL)) } })
        .put("overrides", JSONObject().also { o -> p.overrides.toSortedMap().forEach { (k, v) -> o.put(k, v) } })
        .put("remind", p.remind).put("remindAt", p.remindAt).put("target", p.target).put("weekly", p.weekly).put("partner", p.partner)
        .also { o -> if (p.pay != ShiftPay()) o.put("pay", JSONObject().put("wage", p.pay.wage).put("night", p.pay.night).put("sunday", p.pay.sunday).put("holiday", p.pay.holiday).put("nightFrom", p.pay.nightFrom).put("nightTo", p.pay.nightTo)
            .also { if (p.pay.extended) it.put("saturday", p.pay.saturday).put("deep", p.pay.deep).put("deepFrom", p.pay.deepFrom).put("deepTo", p.pay.deepTo).put("overtime", p.pay.overtime).put("salary", p.pay.salary)
                .put("deduct", p.pay.deduct).put("cut", p.pay.cut).put("raises", JSONArray().also { a -> p.pay.raises.forEach { r -> a.put(JSONObject().put("from", r.from).put("amount", r.amount)) } })
                .also { all -> if (p.pay.allowances.isNotEmpty()) all.put("allowances", JSONArray().also { a -> p.pay.allowances.forEach { v -> a.put(JSONObject().put("name", v.name).put("amount", v.amount).put("unit", v.unit.name).put("types", JSONArray(v.types)).also { o -> if (v.tax != AllowanceTax.NORMAL) o.put("tax", v.tax.name) }) } }) } }.also { writeModern(it, p.pay) }) }
        .also { o -> if (p.records.isNotEmpty()) o.put("records", JSONObject().also { all -> p.records.toSortedMap().forEach { (day, r) ->
            all.put(day, JSONObject().also { v -> r.start?.let { v.put("start", it) }; r.end?.let { v.put("end", it) }; r.pause?.let { v.put("pause", it) }; if (r.note.isNotEmpty()) v.put("note", r.note); if (r.offset) v.put("offset", true) }) } }) }

    private fun writeModern(o: JSONObject, pay: ShiftPay) {
        val tax = pay.tax; val plain = PayTax()
        if (tax != plain) o.put("tax", JSONObject().also { t ->
            tax.land?.let { t.put("land", it.name) }
            listOf(Triple("kids", tax.kids, plain.kids), Triple("grown", tax.grown, plain.grown), Triple("km", tax.km, plain.km), Triple("exempt", tax.exempt, plain.exempt), Triple("grade", tax.grade, plain.grade), Triple("church", tax.church, plain.church), Triple("extra", tax.extra, plain.extra),
                Triple("halves", tax.halves, plain.halves), Triple("private", tax.private, plain.private), Triple("source", tax.source, plain.source), Triple("accident", tax.accident, plain.accident), Triple("fund", tax.fund, plain.fund), Triple("bonus", tax.bonus, plain.bonus)).forEach { (key, value, usual) -> if (value != usual) t.put(key, value) }
            listOf(Triple("single", tax.single, plain.single), Triple("transit", tax.transit, plain.transit), Triple("vienna", tax.vienna, plain.vienna), Triple("fresh", tax.fresh, plain.fresh), Triple("saxony", tax.saxony, plain.saxony), Triple("young", tax.young, plain.young),
                Triple("waived", tax.waived, plain.waived)).forEach { (key, value, usual) -> if (value != usual) t.put(key, value) }
            if (tax.job != plain.job) t.put("job", tax.job.name)
        })
        if (pay.items.isNotEmpty()) o.put("items", JSONArray().also { a -> pay.items.forEach { i -> a.put(JSONObject().put("id", i.id).put("kind", i.kind.name).put("month", i.month).put("every", i.every.name)
            .also { v -> if (i.amount > 0) v.put("amount", i.amount); if (i.minutes > 0) v.put("minutes", i.minutes); if (i.name.isNotEmpty()) v.put("name", i.name); i.until?.let { v.put("until", it) }; if (i.skip.isNotEmpty()) v.put("skip", JSONArray(i.skip)); if (i.of > 0) v.put("of", i.of) }) } })
        if (pay.slips.isNotEmpty()) o.put("slips", JSONObject().also { all -> pay.slips.toSortedMap().forEach { (month, s) -> all.put(month, JSONObject().also { v -> s.minutes?.let { v.put("minutes", it) }; s.gross?.let { v.put("gross", it) }; s.social?.let { v.put("social", it) }; s.tax?.let { v.put("tax", it) }; s.net?.let { v.put("net", it) } }) } })
        if (pay.average) o.put("average", true)
        if (pay.banked) o.put("banked", true)
        if (pay.flipped.isNotEmpty()) o.put("flipped", JSONArray(pay.flipped))
        if (pay.settled.isNotEmpty()) o.put("settled", JSONArray(pay.settled))
    }

    private fun JSONObject.count(key: String): Int? = if (isNull(key)) null else getInt(key)

    private fun readModern(o: JSONObject, pay: ShiftPay): ShiftPay = pay.copy(
        tax = o.optJSONObject("tax")?.let { t -> val plain = PayTax()
            PayTax(t.text("land")?.let { PayLand.valueOf(it) }, PayJob.valueOf(t.optString("job", plain.job.name)), t.optInt("kids"), t.optInt("grown"), t.optInt("bonus", plain.bonus), t.optBoolean("single"), t.optInt("km"), t.optBoolean("transit", true), t.optBoolean("vienna"), t.optBoolean("fresh"), t.optInt("exempt"),
                t.optInt("grade", plain.grade), t.optInt("church"), t.optInt("extra", plain.extra), t.optBoolean("saxony"), t.optBoolean("young"), t.optInt("halves"), t.optBoolean("waived"), t.optInt("private"), t.optInt("source"), t.optInt("accident"), t.optInt("fund")) } ?: PayTax(),
        items = o.optJSONArray("items")?.let { a -> require(a.length() <= ShiftPay.MAX_ITEMS); (0 until a.length()).map { i -> a.getJSONObject(i).let { v -> PayItem(v.getInt("id"), PayKind.valueOf(v.getString("kind")), v.getString("month"), v.optInt("amount"), PayEvery.valueOf(v.getString("every")), v.optInt("minutes"), v.optString("name"), v.text("until"), v.optJSONArray("skip")?.let { s -> require(s.length() <= ShiftPay.MAX_ITEMS); (0 until s.length()).map(s::getString) }.orEmpty(), v.optInt("of")) } } }.orEmpty(),
        slips = o.optJSONObject("slips")?.let { m -> require(m.length() <= ShiftPay.MAX_ITEMS); m.keys().asSequence().associateWith { month -> m.getJSONObject(month).let { v -> PaySheet(v.count("minutes"), v.count("gross"), v.count("social"), v.count("tax"), v.count("net")) } } }.orEmpty(),
        average = o.optBoolean("average"), banked = o.optBoolean("banked"), flipped = o.optJSONArray("flipped")?.let(::strings).orEmpty(), settled = o.optJSONArray("settled")?.let(::strings).orEmpty())

    fun read(array: JSONArray): List<ShiftPlan> {
        require(array.length() <= 20) { "Höchstens 20 Schichtpläne." }
        return (0 until array.length()).map { read(array.getJSONObject(it)) }.also { plans -> require(plans.map { it.id }.distinct().size == plans.size) { "Bitte Eingaben prüfen." } }
    }

    fun readTolerant(array: JSONArray): Pair<List<ShiftPlan>, Int> {
        val plans = (0 until array.length()).mapNotNull { i -> runCatching { read(array.getJSONObject(i)) }.getOrNull() }.distinctBy { it.id }.take(20)
        return plans to array.length() - plans.size
    }

    private fun strings(a: JSONArray) = (0 until a.length()).map { a.getString(it) }
    private fun JSONObject.text(key: String): String? = if (isNull(key)) null else getString(key)

    private fun ShiftType.unifiedLate() = if (id == "M" && short == "M" && name in setOf("Mittag", "Afternoon")) copy(name = if (name == "Mittag") "Spät" else "Late", short = "S") else this

    fun read(o: JSONObject): ShiftPlan {
        val types = o.getJSONArray("types").let { a -> require(a.length() <= 20); (0 until a.length()).map { i -> val t = a.getJSONObject(i)
            ShiftType(t.getString("id"), t.getString("name"), t.getString("short"), t.getLong("color"), t.text("start"), t.text("end"), t.optBoolean("off"), t.optBoolean("shown", true),
                t.optBoolean("credit", t.optBoolean("off") && t.getString("id") in setOf("U", "K")), t.optInt("pause"), t.text("pauseAt"), t.optInt("bonus")).unifiedLate() } }
        val breaks = o.optJSONArray("breaks")?.let { a -> require(a.length() <= ShiftPlan.MAX_BREAKS); (0 until a.length()).map { i -> val b = a.getJSONObject(i)
            ShiftBreak(b.getString("name"), b.getString("first"), b.getInt("every"), ShiftEvery.valueOf(b.getString("unit")), b.getInt("days"), strings(b.getJSONArray("pattern")),
                b.optBoolean("byWeekday"), ShiftResume.valueOf(b.optString("resume", "POSITION")), b.optInt("position"), b.text("until"), b.text("since")) } }.orEmpty()
        val overrides = o.optJSONObject("overrides")?.let { m -> require(m.length() <= 5000); m.keys().asSequence().associateWith { m.getString(it) } }.orEmpty()
        return ShiftPlan(o.getLong("id"), o.getString("name"), types, strings(o.getJSONArray("cycle")), o.getString("anchor"), o.optString("from", o.getString("anchor")),
            o.text("end"), breaks, overrides, o.optBoolean("enabled", true), o.optBoolean("remind"), o.optString("remindAt", "20:00"), o.optInt("target"), o.optBoolean("weekly"), o.optBoolean("partner"),
            o.optJSONObject("pay")?.let { ShiftPay(it.optInt("wage"), it.optInt("night"), it.optInt("sunday"), it.optInt("holiday"), it.optString("nightFrom", "22:00"), it.optString("nightTo", "06:00"),
                it.optInt("saturday"), it.optInt("deep"), it.optString("deepFrom", "00:00"), it.optString("deepTo", "04:00"), it.optInt("overtime"), it.optInt("salary"), it.optInt("deduct"), it.optInt("cut", 1),
                it.optJSONArray("raises")?.let { a -> require(a.length() <= ShiftPay.MAX_RAISES); (0 until a.length()).map { i -> a.getJSONObject(i).let { r -> ShiftRaise(r.getString("from"), r.getInt("amount")) } } }.orEmpty(),
                it.optJSONArray("allowances")?.let { a -> require(a.length() <= ShiftPay.MAX_ALLOWANCES); (0 until a.length()).map { i -> a.getJSONObject(i).let { v -> ShiftAllowance(v.getString("name"), v.getInt("amount"), AllowanceUnit.valueOf(v.getString("unit")), v.optJSONArray("types")?.let { ids -> (0 until ids.length()).map(ids::getString) }.orEmpty(), AllowanceTax.valueOf(v.optString("tax", "NORMAL"))) } } }.orEmpty()).let { pay -> readModern(it, pay) } } ?: ShiftPay(),
            o.optJSONObject("records")?.let { m -> require(m.length() <= 5000); m.keys().asSequence().associateWith { day -> m.getJSONObject(day).let { r -> ShiftRecord(r.text("start"), r.text("end"), if (r.isNull("pause")) null else r.getInt("pause"), r.optString("note"), r.optBoolean("offset")) } } }.orEmpty()).repaired().checked()
    }
}

object ShiftPresets {
    data class Model(val name: String, val hint: String, val types: List<String>, val cycle: String, val weekdays: Boolean = false)

    val types: Map<String, ShiftType> = listOf(
        ShiftType("F", "Früh", "F", 0xFFF2B33D, "06:00", "14:00"),
        ShiftType("S", "Spät", "S", 0xFFE8743B, "14:00", "22:00"),
        ShiftType("N", "Nacht", "N", 0xFF6A6FD8, "22:00", "06:00"),
        ShiftType("T", "Tag", "T", 0xFF3FA7D6, "06:00", "18:00"),
        ShiftType("TN", "Nacht 12 h", "N", 0xFF6A6FD8, "18:00", "06:00"),
        ShiftType("D", "Dienst 24 h", "D", 0xFFD9534F, "07:00", "07:00"),
        ShiftType("A", "Normalschicht", "A", 0xFF3FA7D6, "07:30", "16:00"),
        ShiftType("R", "Regie", "R", 0xFF9B6BCF, "07:00", "15:30"),
        ShiftType("B", "Bereitschaft", "B", 0xFF8D99AE),
        ShiftType("U", "Urlaub", "U", 0xFF2BB673, off = true, credit = true),
        ShiftType("K", "Krank", "K", 0xFFB0B0B0, off = true, credit = true),
        ShiftType("ZA", "Zeitausgleich", "Z", 0xFF26A69A, off = true),
        ShiftType("X", "Frei", "–", 0xFF4CAF50, off = true),
    ).associateBy { it.id }

    val models = listOf(
        Model("3 × 3 Tage: Früh, Spät, Nacht, Frei", "12-Tage-Zyklus, auch mit Regie-Phasen", listOf("F", "S", "N", "X"), "FFFSSSNNNXXX"),
        Model("Vollkonti 2-2-2-4", "Je 2 Früh, Spät, Nacht, dann 4 frei (10 Tage)", listOf("F", "S", "N", "X"), "FFSSNNXXXX"),
        Model("Vollkonti 2-2-2-2", "Je 2 Früh, Spät, Nacht, dann 2 frei (8 Tage)", listOf("F", "S", "N", "X"), "FFSSNNXX"),
        Model("Vollkonti 3-3-3-3 rückwärts", "Nacht, Spät, Früh, Frei (12 Tage)", listOf("F", "S", "N", "X"), "NNNSSSFFFXXX"),
        Model("Wechselschicht 2 Wochen", "Woche Früh, Woche Spät, Wochenende frei", listOf("F", "S", "X"), "FFFFFXXSSSSSXX", weekdays = true),
        Model("Wechselschicht 3 Wochen", "Woche Früh, Spät, Nacht, Wochenende frei", listOf("F", "S", "N", "X"), "FFFFFXXSSSSSXXNNNNNXX", weekdays = true),
        Model("12 Stunden 2-2-3 (Pitman)", "Tag/Frei im 14-Tage-Wechsel", listOf("T", "X"), "TTXXTTTXXTTXXX"),
        Model("12 Stunden 4 auf 4 ab", "2 Tag, 2 Nacht, 4 frei", listOf("T", "TN", "X"), "TTQQXXXX"),
        Model("24/48 (Feuerwehr, Rettung)", "24 Stunden Dienst, 2 Tage frei", listOf("D", "X"), "DXX"),
        Model("Dauernacht 5/2", "5 Nächte, 2 frei", listOf("N", "X"), "NNNNNXX"),
        Model("Normalschicht Mo–Fr", "Tagdienst, Wochenende frei", listOf("A", "X"), "AAAAAXX", weekdays = true),
        Model("Eigener Zyklus", "Selbst zusammenstellen", listOf("F", "S", "N", "X"), "FX"),
    )

    fun cycle(model: Model): List<String> = model.cycle.map { if (it == 'Q') "TN" else it.toString() }

    fun plan(id: Long, model: Model, from: LocalDate, translate: (String) -> String, name: String = translate("Mein Schichtplan")): ShiftPlan {
        val used = model.types.map { types.getValue(it) }.map { it.copy(name = translate(it.name)) }
        val anchor = if (model.weekdays) from.with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY)) else from
        return ShiftPlan(id, name, used, cycle(model), anchor.toString(), from.toString()).checked()
    }
}

data class ShiftMinutes(val worked: Int = 0, val night: Int = 0, val sunday: Int = 0, val holiday: Int = 0, val both: Int = 0, val saturday: Int = 0, val saturdayBoth: Int = 0,
    val deep: Int = 0, val deepNight: Int = 0, val overtime: Int = 0)

data class ShiftDayHours(val day: ShiftDay, val start: ZonedDateTime?, val end: ZonedDateTime?, val minutes: ShiftMinutes, val credited: Int, val holiday: Boolean, val taken: Int = 0, val shield: Long = 0, val dark: Int = 0) {
    val total: Int get() = minutes.worked + credited
}

data class ShiftPeriod(val first: LocalDate, val last: LocalDate, val days: List<ShiftDayHours>, val target: Int?) {
    val worked: Int get() = days.sumOf { it.minutes.worked }
    val credited: Int get() = days.sumOf { it.credited }
    val total: Int get() = worked + credited
    val night: Int get() = days.sumOf { it.minutes.night }
    val sunday: Int get() = days.sumOf { it.minutes.sunday }
    val holiday: Int get() = days.sumOf { it.minutes.holiday }
    val both: Int get() = days.sumOf { it.minutes.both }
    val holidayShifts: Int get() = days.count { it.holiday && ShiftWork.works(it.day) }
    val difference: Int? get() = target?.let { total - it }
}

data class ShiftHours(val month: YearMonth, val planned: Int, val target: Int?, val balance: Int?, val night: Int, val sunday: Int, val holiday: Int, val holidayShifts: Int,
    val credited: Int = 0, val counts: Map<ShiftType, Int> = emptyMap(), val both: Int = 0, val period: ShiftPeriod? = null, val payout: ShiftPayout? = null, val slip: PaySlip? = null, val pending: Boolean = false, val stale: Boolean = false, val paidOut: Boolean = false) {
    val total: Int get() = planned + credited
    val shifts: Int get() = counts.filterKeys { !it.off }.values.sum()
}

object ShiftWork {
    private const val BALANCE_MONTHS = 600L
    private const val CHUNK = 3650L
    fun works(day: ShiftDay) = day.type?.off == false

    fun span(day: ShiftDay, zone: ZoneId): Pair<ZonedDateTime, ZonedDateTime>? {
        if (day.length == 0) return null
        val from = LocalTime.parse(day.start); val to = LocalTime.parse(day.end)
        val date = day.date.plusDays(day.shift)
        return date.atTime(from).atZone(zone) to (if (to <= from) date.plusDays(1) else date).atTime(to).atZone(zone)
    }

    private fun overlap(span: Pair<ZonedDateTime, ZonedDateTime>, from: ZonedDateTime, to: ZonedDateTime): Int =
        Duration.between(maxOf(span.first, from), minOf(span.second, to)).toMinutes().toInt().coerceAtLeast(0)

    private fun dates(span: Pair<ZonedDateTime, ZonedDateTime>) = generateSequence(span.first.toLocalDate()) { it.plusDays(1) }.takeWhile { it <= span.second.toLocalDate() }

    private fun whole(date: LocalDate, zone: ZoneId) = date.atStartOfDay(zone) to date.plusDays(1).atStartOfDay(zone)

    private fun rest(day: ShiftDay, span: Pair<ZonedDateTime, ZonedDateTime>, zone: ZoneId): Pair<ZonedDateTime, ZonedDateTime>? {
        val pause = day.rest
        if (pause == 0) return null
        val length = Duration.between(span.first, span.second).toMinutes()
        val wished = day.type?.pauseAt?.let(LocalTime::parse)?.let { time -> (if (time < span.first.toLocalTime()) span.first.toLocalDate().plusDays(1) else span.first.toLocalDate()).atTime(time).atZone(zone) }
            ?.takeIf { it >= span.first && it.plusMinutes(pause.toLong()) <= span.second }
        val begin = wished ?: span.first.plusMinutes(((length - pause) / 2).coerceAtLeast(0))
        return begin to minOf(begin.plusMinutes(pause.toLong()), span.second)
    }

    private fun windows(span: Pair<ZonedDateTime, ZonedDateTime>, from: String, to: String, zone: ZoneId): List<Pair<ZonedDateTime, ZonedDateTime>> {
        val dusk = LocalTime.parse(from); val dawn = LocalTime.parse(to)
        return (listOf(span.first.toLocalDate().minusDays(1)) + dates(span)).map { d -> d.atTime(dusk).atZone(zone) to (if (dawn <= dusk) d.plusDays(1) else d).atTime(dawn).atZone(zone) }
    }

    fun minutes(day: ShiftDay, holidays: Set<LocalDate>, zone: ZoneId, pay: ShiftPay = ShiftPay()): ShiftMinutes {
        val span = span(day, zone) ?: return ShiftMinutes()
        val rest = rest(day, span, zone)
        fun part(from: ZonedDateTime, to: ZonedDateTime) = if (to <= from) 0 else overlap(span, from, to) - (rest?.let { overlap(it, from, to) } ?: 0)
        val dark = windows(span, pay.nightFrom, pay.nightTo, zone)
        val deep = if (pay.deep > 0) windows(span, pay.deepFrom, pay.deepTo, zone) else emptyList()
        var saturday = 0; var sunday = 0; var holiday = 0; var both = 0; var saturdayBoth = 0
        dates(span).forEach { d ->
            val free = d in holidays; val sun = d.dayOfWeek == java.time.DayOfWeek.SUNDAY; val sat = pay.saturday > 0 && d.dayOfWeek == java.time.DayOfWeek.SATURDAY
            if (!free && !sun && !sat) return@forEach
            val count = whole(d, zone).let { part(it.first, it.second) }
            if (sun) sunday += count
            if (sat) saturday += count
            if (free) holiday += count
            if (free && sun) both += count
            if (free && sat) saturdayBoth += count
        }
        val worked = part(span.first, span.second)
        return ShiftMinutes(worked, dark.sumOf { part(it.first, it.second) }, sunday, holiday, both, saturday, saturdayBoth,
            deep.sumOf { part(it.first, it.second) }, deep.sumOf { d -> dark.sumOf { part(maxOf(it.first, d.first), minOf(it.second, d.second)) } }, if (day.additional) worked else day.overtime)
    }

    private fun length(day: ShiftDay, zone: ZoneId): Int = span(day, zone)?.let { (Duration.between(it.first, it.second).toMinutes().toInt() - day.rest).coerceAtLeast(0) } ?: 0

    fun credit(day: ShiftDay, planned: ShiftDay?, zone: ZoneId): Int = if (!day.changed || day.type?.credit != true || planned == null) 0 else length(planned, zone)

    private fun within(time: LocalTime, from: String, to: String): Boolean { val a = LocalTime.parse(from); val b = LocalTime.parse(to); return if (a < b) time >= a && time < b else time >= a || time < b }

    private fun shield(day: ShiftDay, span: Pair<ZonedDateTime, ZonedDateTime>, holidays: Set<LocalDate>, zone: ZoneId, pay: ShiftPay): Pair<Long, Int> {
        val rest = rest(day, span, zone); val german = pay.tax.land == PayLand.DE
        val marks = (listOf("00:00", "04:00", "06:00", "07:00", "14:00", "19:00", "20:00", pay.nightFrom, pay.nightTo, pay.deepFrom, pay.deepTo)).map(LocalTime::parse).distinct()
        val points = (dates(span).toList().flatMap { d -> marks.map { d.atTime(it).atZone(zone) } } + listOfNotNull(span.first, span.second, rest?.first, rest?.second)).filter { it >= span.first && it <= span.second }.distinctBy { it.toInstant() }.sortedBy { it.toInstant() }
        var night = 0L; var other = 0L; var dark = 0
        points.zipWithNext().forEach { (a, b) ->
            if (rest != null && a >= rest.first && b <= rest.second) return@forEach
            val length = Duration.between(a, b).toMinutes(); val date = a.toLocalDate(); val time = a.toLocalTime()
            if (time.hour >= 19 || time.hour < 7) dark += length.toInt()
            val paidNight = if (pay.deep > 0 && within(time, pay.deepFrom, pay.deepTo)) pay.deep else if (within(time, pay.nightFrom, pay.nightTo)) pay.night else 0
            val free = date in holidays; val sunday = date.dayOfWeek == java.time.DayOfWeek.SUNDAY; val saturday = date.dayOfWeek == java.time.DayOfWeek.SATURDAY
            val paidDay = if (free && sunday) maxOf(pay.holiday, pay.sunday) else if (free) (if (saturday && pay.saturday > pay.holiday) 0 else pay.holiday) else if (sunday) pay.sunday else 0
            val nightLimit = if (!german) Int.MAX_VALUE else if (time.hour < 4 && span.first.toLocalDate() < date) 4_000 else if (time.hour >= 20 || time.hour < 6) 2_500 else 0
            val dayLimit = if (!german) Int.MAX_VALUE else when {
                date.monthValue == 5 && date.dayOfMonth == 1 || date.monthValue == 12 && (date.dayOfMonth in 25..26 || date.dayOfMonth == 24 && time.hour >= 14) -> 15_000
                free || date.monthValue == 12 && date.dayOfMonth == 31 && time.hour >= 14 -> 12_500
                else -> 5_000
            }
            night += length * minOf(paidNight, nightLimit); other += length * minOf(paidDay, dayLimit)
        }
        return (other + if (german || dark >= 180) night else 0) to dark
    }

    private fun original(plan: ShiftPlan) = plan.copy(overrides = emptyMap(), records = emptyMap())

    fun period(plan: ShiftPlan, first: LocalDate, last: LocalDate, holidays: Set<LocalDate>, zone: ZoneId = ZoneId.systemDefault()): ShiftPeriod {
        require(last >= first)
        val all = plan.days(first, last.plusDays(1))
        val base = if (all.none { it.changed && it.type?.credit == true }) null else original(plan).days(first, last.plusDays(1))
        val rows = all.mapIndexed { i, day ->
            val span = span(day, zone)
            val taken = if (day.changed && day.type?.id == "ZA" && day.type.off && !day.type.credit) length(original(plan).day(day.date), zone) else 0
            val (shield, dark) = if (span == null || !plan.pay.paid || plan.pay.tax.land.let { it != PayLand.AT && it != PayLand.DE }) 0L to 0 else shield(day, span, holidays, zone, plan.pay)
            ShiftDayHours(day, span?.first, span?.second, minutes(day, holidays, zone, plan.pay), credit(day, base?.get(i), zone), day.date in holidays, taken, shield, dark)
        }
        return ShiftPeriod(first, last, rows, target(plan, first, last))
    }

    private fun months(plan: ShiftPlan, first: LocalDate, last: LocalDate): Sequence<YearMonth> {
        val end = ShiftPayroll.month(last, plan.pay.cut)
        return generateSequence(ShiftPayroll.month(first, plan.pay.cut)) { it.plusMonths(1) }.takeWhile { it <= end }
    }

    fun target(plan: ShiftPlan, month: YearMonth): Int? = ShiftPayroll.range(month, plan.pay.cut).let { (first, last) -> target(plan, first, last) }

    fun target(plan: ShiftPlan, first: LocalDate, last: LocalDate): Int? {
        if (plan.target <= 0) return null
        val begin = LocalDate.parse(plan.from); val end = plan.end?.let(LocalDate::parse)
        return months(plan, first, last).sumOf { m ->
            val (a, b) = ShiftPayroll.range(m, plan.pay.cut)
            val from = maxOf(a, first, begin); val to = minOf(minOf(b, last), end ?: last)
            val active = if (to < from) 0L else ChronoUnit.DAYS.between(from, to) + 1
            Math.round(plan.target * active / if (plan.weekly) 7.0 else ShiftPayroll.length(m, plan.pay.cut).toDouble()).toInt()
        }
    }

    fun average(plan: ShiftPlan, holidays: Set<LocalDate>, zone: ZoneId): (LocalDate) -> PayAverage? = { date ->
        val month = ShiftPayroll.month(date, plan.pay.cut); val start = ShiftPayroll.month(LocalDate.parse(plan.from), plan.pay.cut)
        (1L..3L).map(month::minusMonths).filter { it >= start }.mapNotNull { m ->
            val period = ShiftPayroll.range(m, plan.pay.cut).let { (first, last) -> period(plan, first, last, holidays, zone) }
            ShiftPayroll.payout(plan, period)?.let { p -> PayAverage(p.relief.favored - p.allowances.filter { it.allowance.unit == AllowanceUnit.MONTH && it.allowance.tax == AllowanceTax.FAVORED }.sumOf { it.value }, p.extras.sumOf { it.value } + p.bonuses.sumOf { it.value } + p.allowances.filter { it.allowance.unit != AllowanceUnit.MONTH && it.allowance.tax != AllowanceTax.FREE }.sumOf { it.value }, period.worked) }
        }.takeIf { it.isNotEmpty() }?.let { all -> PayAverage(all.sumOf { it.favored }, all.sumOf { it.total }, all.sumOf { it.minutes }) }
    }

    private fun plain(plan: ShiftPlan, month: YearMonth, holidays: Set<LocalDate>, zone: ZoneId): ShiftHours {
        val (first, last) = ShiftPayroll.range(month, plan.pay.cut)
        val period = period(plan, first, last, holidays, zone)
        return ShiftHours(month, period.worked, period.target, null, period.night, period.sunday, period.holiday, period.holidayShifts, period.credited,
            period.days.mapNotNull { it.day.type }.groupingBy { it }.eachCount(), period.both, period, ShiftPayroll.payout(plan, period, average(plan, holidays, zone)))
    }

    fun month(plan: ShiftPlan, month: YearMonth, holidays: Set<LocalDate>, zone: ZoneId = ZoneId.systemDefault(), scale: Int = 100): ShiftHours {
        val hours = plain(plan, month, holidays, zone)
        if (!covers(plan, month)) return hours
        val earlier = if (!looksBack(plan, month)) began(plan, month.year) else running(plan, month.year, holidays, zone, month.monthValue - 1, scale).mapNotNull { it.slip }.fold(began(plan, month.year)) { sum, slip -> sum.with(slip) }
        return hours.copy(slip = PaySlips.build(plan, month, hours.payout, earlier, scale))
    }

    fun quick(plan: ShiftPlan, month: YearMonth, holidays: Set<LocalDate>, zone: ZoneId = ZoneId.systemDefault()): ShiftHours =
        if (plan.pay.paid && covers(plan, month) && looksBack(plan, month)) plain(plan, month, holidays, zone).copy(pending = true) else month(plan, month, holidays, zone)

    private fun began(plan: ShiftPlan, year: Int) = PayEarlier(missing = ShiftPayroll.month(LocalDate.parse(plan.from), plan.pay.cut).let { if (it.year == year) it.monthValue - 1 else 0 })

    private fun looksBack(plan: ShiftPlan, month: YearMonth) = month.monthValue > 1 && (plan.pay.tax.land == PayLand.CH || plan.pay.items.any { it.kind.special && it.at(month) })

    private fun covers(plan: ShiftPlan, month: YearMonth) = ShiftPayroll.range(month, plan.pay.cut).let { (first, last) -> last >= LocalDate.parse(plan.from) && (plan.end == null || first <= LocalDate.parse(plan.end)) }

    private fun running(plan: ShiftPlan, year: Int, holidays: Set<LocalDate>, zone: ZoneId, last: Int = 12, scale: Int = 100): List<ShiftHours> {
        var earlier = began(plan, year)
        return (1..last).map { YearMonth.of(year, it) }.filter { covers(plan, it) }.map { month ->
            val hours = plain(plan, month, holidays, zone)
            val slip = PaySlips.build(plan, month, hours.payout, earlier, scale)
            slip?.let { earlier = earlier.with(it) }
            hours.copy(slip = slip)
        }
    }

    private fun clockChanges(zone: ZoneId, first: LocalDate, last: LocalDate): Set<LocalDate> {
        val until = last.plusDays(2).atStartOfDay(zone).toInstant()
        return generateSequence(zone.rules.nextTransition(first.minusDays(1).atStartOfDay(zone).toInstant())) { zone.rules.nextTransition(it.instant) }.takeWhile { it.instant < until }
            .flatMap { sequenceOf(it.dateTimeBefore.toLocalDate(), it.dateTimeAfter.toLocalDate()) }.flatMap { date -> (-2L..1L).asSequence().map(date::plusDays) }.toSet()
    }

    internal fun total(plan: ShiftPlan, first: LocalDate, last: LocalDate, zone: ZoneId): Int {
        if (last < first) return 0
        val changes = clockChanges(zone, first, last)
        fun length(day: ShiftDay) = if (day.date in changes) length(day, zone) else day.paid
        return generateSequence(first) { it.plusDays(CHUNK) }.takeWhile { it <= last }.sumOf { start ->
            val stop = minOf(start.plusDays(CHUNK), last.plusDays(1))
            val days = plan.days(start, stop)
            val base = if (days.none { it.changed && it.type?.credit == true }) null else original(plan).days(start, stop)
            days.withIndex().sumOf { (i, day) -> length(day) + if (base != null && day.changed && day.type?.credit == true) length(base[i]) else 0 }
        }
    }

    fun account(plan: ShiftPlan, month: YearMonth, holidays: Set<LocalDate>, zone: ZoneId = ZoneId.systemDefault()): ShiftHours {
        val current = month(plan, month, holidays, zone)
        return if (current.target == null) current else ShiftPayroll.range(month, plan.pay.cut).second.let { last -> current.copy(balance = balance(plan, last, zone), paidOut = paidOut(plan, balanceStart(plan, month), month, last, zone) > 0) }
    }

    fun balance(plan: ShiftPlan, last: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Int? {
        if (plan.target <= 0) return null
        val month = ShiftPayroll.month(last, plan.pay.cut)
        val start = balanceStart(plan, month)
        if (start > month) return 0
        val first = ShiftPayroll.range(start, plan.pay.cut).first
        return total(plan, first, last, zone) - (target(plan, first, last) ?: 0) - paidOut(plan, start, month, last, zone)
    }

    private fun balanceStart(plan: ShiftPlan, month: YearMonth) = maxOf(ShiftPayroll.month(LocalDate.parse(plan.from), plan.pay.cut), month.minusMonths(BALANCE_MONTHS))

    fun holidayGap(plan: ShiftPlan, first: LocalDate, last: LocalDate, holidays: Set<LocalDate>): Boolean {
        val begin = maxOf(first, LocalDate.parse(plan.from)); val finish = plan.end?.let { minOf(last, LocalDate.parse(it)) } ?: last
        if (plan.pay.holiday <= 0 || begin > finish) return false
        val over = plan.days(finish, finish.plusDays(1)).any { day -> day.type?.let { it.minutes > 0 && it.end!! <= it.start!! && it.end > "00:00" } == true }
        return (begin.year..(if (over) finish.plusDays(1) else finish).year).any { year -> holidays.none { it.year == year } }
    }

    private fun paidOut(plan: ShiftPlan, start: YearMonth, month: YearMonth, last: LocalDate, zone: ZoneId): Int {
        val until = plan.end?.let { minOf(ShiftPayroll.month(LocalDate.parse(it), plan.pay.cut), month) } ?: month
        val worked = if (!plan.pay.paid) 0 else (plan.records.keys + plan.overrides.keys).map(LocalDate::parse).filter { date -> date <= last && ShiftPayroll.month(date, plan.pay.cut).let { it in start..until && !plan.pay.banks(it) } }
            .sumOf { date -> plan.day(date).let { if (it.additional) length(it, zone) else it.overtime } }
        return worked + plan.pay.items.filter { it.kind == PayKind.OVERTIME }.sumOf { it.minutes * it.times(start, until) }
    }

    fun year(plan: ShiftPlan, year: Int, holidays: Set<LocalDate>, zone: ZoneId = ZoneId.systemDefault()): List<ShiftHours> = running(plan, year, holidays, zone)

    fun freeTogether(plans: List<ShiftPlan>, from: LocalDate, until: LocalDate): List<Pair<LocalDate, LocalDate>> {
        val busy = plans.flatMap { plan -> plan.days(from, until).filter(::works).map { it.date } }.toSet()
        val runs = ArrayList<Pair<LocalDate, LocalDate>>()
        generateSequence(from) { it.plusDays(1) }.takeWhile { it < until }.filter { it !in busy }.forEach { d ->
            runs += if (runs.lastOrNull()?.second == d.minusDays(1)) runs.removeAt(runs.lastIndex).first to d else d to d
        }
        return runs
    }

    fun eveningTrigger(plan: ShiftPlan, date: LocalDate, zone: ZoneId): ZonedDateTime = date.atTime(LocalTime.parse(plan.remindAt)).atZone(zone)

    fun nextEvening(plans: List<ShiftPlan>, now: ZonedDateTime, skip: (ShiftPlan, ZonedDateTime) -> Boolean = { _, _ -> false }): ZonedDateTime? = ShiftEngine.own(plans).filter { it.remind }.mapNotNull { plan ->
        plan.days(now.toLocalDate().plusDays(1), now.toLocalDate().plusDays(64)).filter(::works).map { eveningTrigger(plan, it.date.minusDays(1), now.zone) }.firstOrNull { it > now && !skip(plan, it) }
    }.minOrNull()

    fun eveningDue(plans: List<ShiftPlan>, at: ZonedDateTime): List<Pair<ShiftPlan, ShiftDay>> = ShiftEngine.own(plans).filter { it.remind }.mapNotNull { plan ->
        plan.day(at.toLocalDate().plusDays(1)).takeIf { works(it) && eveningTrigger(plan, at.toLocalDate(), at.zone).toInstant() == at.toInstant() }?.let { plan to it }
    }

    fun line(day: ShiftDay, time: (LocalTime) -> String): String {
        val type = day.type ?: return ""
        return if (day.length == 0) type.name else "${type.name} ${time(LocalTime.parse(day.start))}–${time(LocalTime.parse(day.end))}"
    }

    fun holidays(holidays: List<Holiday>, locale: java.util.Locale): Map<LocalDate, String> = holidays.flatMap { h ->
        generateSequence(h.date) { it.plusDays(1) }.takeWhile { it < h.end }.take(366).map { it to if (locale.language == "de") h.localName else h.name }.toList()
    }.toMap()
}

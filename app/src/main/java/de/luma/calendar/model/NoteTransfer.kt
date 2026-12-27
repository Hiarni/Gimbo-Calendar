package de.luma.calendar.model

import java.time.LocalDateTime

enum class NoteTarget(val label: String) { TASKS("Je offenem Punkt eine Aufgabe"), TASK("Eine Aufgabe"), EVENT("Termin") }

object NoteTransfer {
    private const val TITLE = 200
    private const val EVENT_NOTES = 10000
    fun open(note: CalendarNote): List<NoteItem> = note.items.filter { !it.checked && it.text.isNotBlank() }
    fun targets(note: CalendarNote): List<NoteTarget> = NoteTarget.entries.filter { it != NoteTarget.TASKS || open(note).isNotEmpty() }

    private fun heading(note: CalendarNote): Pair<String, String> {
        if (note.title.isNotBlank()) return note.title.trim() to note.body.trim()
        val lines = note.body.lines(); val first = lines.indexOfFirst(String::isNotBlank)
        if (first < 0) return "" to ""
        val line = lines[first].trim()
        return line to (if (line.length > TITLE) note.body.trim() else lines.drop(first + 1).joinToString("\n").trim())
    }

    private fun moment(note: CalendarNote, now: LocalDateTime) = note.reminder?.let(LocalDateTime::parse)?.takeIf { it > now }

    fun task(note: CalendarNote, untitled: String, now: LocalDateTime = LocalDateTime.now()): CalendarTask {
        val (title, body) = heading(note); val at = moment(note, now)
        return CalendarTask(title = title.ifBlank { untitled }.take(TITLE), notes = body.take(CalendarTask.MAX_NOTES), calendarId = note.calendarId, due = at?.toLocalDate()?.toString(), reminderTime = at?.toLocalTime()?.toString()?.take(5),
            steps = note.items.filter { it.text.isNotBlank() }.take(CalendarTask.MAX_STEPS).map { it.copy(text = it.text.trim().take(TITLE)) })
    }

    fun tasks(note: CalendarNote, now: LocalDateTime = LocalDateTime.now()): List<CalendarTask> {
        val at = moment(note, now)
        return open(note).map { CalendarTask(title = it.text.trim().take(TITLE), calendarId = note.calendarId, due = at?.toLocalDate()?.toString(), reminderTime = at?.toLocalTime()?.toString()?.take(5)) }
    }

    fun event(note: CalendarNote, draft: Event, now: LocalDateTime = LocalDateTime.now()): Event {
        val (title, body) = heading(note)
        val event = draft.copy(title = title.take(TITLE), notes = NoteConvert.toText(body, note.items).take(EVENT_NOTES), calendarId = note.calendarId)
        val at = moment(note, now) ?: return event
        return event.copy(allDay = false, start = at.toString(), end = at.plusHours(1).toString())
    }

    fun shortened(note: CalendarNote, target: NoteTarget): Boolean {
        val (title, body) = heading(note)
        return when (target) {
            NoteTarget.TASKS -> open(note).any { it.text.trim().length > TITLE }
            NoteTarget.TASK -> title.length > TITLE || body.length > CalendarTask.MAX_NOTES || note.items.count { it.text.isNotBlank() } > CalendarTask.MAX_STEPS || note.items.any { it.text.trim().length > TITLE }
            NoteTarget.EVENT -> title.length > TITLE || NoteConvert.toText(body, note.items).length > EVENT_NOTES
        }
    }
}

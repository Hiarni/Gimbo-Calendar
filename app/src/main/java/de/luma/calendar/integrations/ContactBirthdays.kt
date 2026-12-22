package de.luma.calendar.integrations

import android.content.ContentResolver
import android.provider.ContactsContract
import de.luma.calendar.model.*
import java.time.*
import java.time.format.DateTimeFormatter

object ContactBirthdays {
    fun date(value: String): LocalDate = when {
        value.matches(Regex("--[0-9]{2}-[0-9]{2}")) -> LocalDate.of(2024, value.substring(2, 4).toInt(), value.substring(5, 7).toInt())
        value.matches(Regex("--[0-9]{4}")) -> LocalDate.of(2024, value.substring(2, 4).toInt(), value.substring(4, 6).toInt())
        value.matches(Regex("[0-9]{8}")) -> LocalDate.parse(value, DateTimeFormatter.BASIC_ISO_DATE)
        value.matches(Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}[T ].*")) -> LocalDate.parse(value.take(10))
        else -> LocalDate.parse(value)
    }
    fun read(resolver: ContentResolver): CalendarBackup {
        val fields = arrayOf(ContactsContract.Data.CONTACT_ID, ContactsContract.Data.DISPLAY_NAME, ContactsContract.CommonDataKinds.Event.START_DATE)
        val selection = "${ContactsContract.Data.MIMETYPE} = ? AND ${ContactsContract.CommonDataKinds.Event.TYPE} = ?"
        var invalid = false; var skipped = 0
        val events = resolver.query(ContactsContract.Data.CONTENT_URI, fields, selection,
            arrayOf(ContactsContract.CommonDataKinds.Event.CONTENT_ITEM_TYPE, ContactsContract.CommonDataKinds.Event.TYPE_BIRTHDAY.toString()), ContactsContract.Data.DISPLAY_NAME)?.use { c ->
            val seen = mutableMapOf<String, Int>()
            buildList<Event> { while (c.moveToNext()) {
                val raw = c.getString(2).orEmpty().trim(); val name = c.getString(1).orEmpty().trim()
                val parsed = runCatching { date(raw) }.getOrNull()
                if (name.isEmpty()) continue
                if (parsed == null) { invalid = true; skipped++; continue }
                val known = !raw.startsWith("--") && parsed.year in 1900..2100
                val date = (if (known) parsed else LocalDate.of(2024, parsed.month, parsed.dayOfMonth)).let { if (it.monthValue == 2 && it.dayOfMonth == 29) it.minusDays(1) else it }
                val key = "${c.getLong(0)}/${date.monthValue}-${date.dayOfMonth}"
                val earlier = seen[key]
                if (earlier != null && (!known || this[earlier].birthYear != null)) continue
                if (earlier == null) require(size < 10000) { "Maximal 10.000 Termine pro Import." }
                val event = runCatching { Event(id = size + 1L, title = name.take(200), start = date.atStartOfDay().toString(), end = date.plusDays(1).atStartOfDay().toString(),
                    allDay = true, category = Category.BIRTHDAY, repeat = Repeat.YEARLY, birthYear = if (known) parsed.year else null).checked() }.getOrNull()
                if (event == null) { invalid = true; skipped++; continue }
                if (earlier != null) set(earlier, event.copy(id = this[earlier].id)) else { seen[key] = size; add(event) }
            } }
        } ?: error("Geburtstage konnten nicht gelesen werden.")
        require(events.isNotEmpty()) { if (invalid) "Ein Geburtstag hat ein nicht unterstütztes Datumsformat." else "Keine Geburtstage in den Kontakten gefunden." }
        return CalendarBackup(UserCalendar.defaults().filter { it.id == 4L }, events, skipped = skipped)
    }
}

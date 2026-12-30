package de.luma.calendar.integrations

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import de.luma.calendar.data.CalendarDatabase
import de.luma.calendar.data.SettingsStore
import de.luma.calendar.model.Event
import de.luma.calendar.model.EventEngine
import de.luma.calendar.model.EventException
import de.luma.calendar.model.Occurrence
import de.luma.calendar.model.ShiftEngine
import de.luma.calendar.ui.searchOrder
import kotlinx.coroutines.runBlocking
import java.text.Normalizer
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

class EventSearchProvider : ContentProvider() {
    override fun onCreate() = true

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
        val result = MatrixCursor(COLUMNS)
        val app = context ?: return result
        val text = uri.takeIf { it.path == "/events" }?.getQueryParameter("q")?.take(100) ?: return result
        try {
            val now = Instant.now()
            val zone = ZoneId.systemDefault()
            fun day(name: String, fallback: Long) = (uri.getQueryParameter(name)?.toLongOrNull()?.let(Instant::ofEpochMilli) ?: now.plus(fallback, ChronoUnit.DAYS)).atZone(zone).toLocalDate()
            val shifts = SettingsStore(app).read().shiftsInLists
            val database = CalendarDatabase.get(app)
            val found = runBlocking { find(database.events().all(), database.exceptions().all(), text, day("from", -180), day("to", 400), now, zone, shifts) }
            found.forEach { result.addRow(row(it)) }
        } catch (error: Exception) { android.util.Log.e("GimboCalendar", "Cannot search events", error) }
        return result
    }

    override fun getType(uri: Uri) = "vnd.android.cursor.dir/vnd.gimbo.event"
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0

    companion object {
        const val LIMIT = 50
        val COLUMNS = arrayOf("id", "title", "begin", "end", "allDay", "location", "key")

        internal fun plain(text: String) = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").replace("ß", "ss")

        internal fun find(events: List<Event>, exceptions: List<EventException>, text: String, from: LocalDate, to: LocalDate, now: Instant, zone: ZoneId, shifts: Boolean): List<Occurrence> {
            val words = plain(text).split(Regex("[\\s,]+")).filter(String::isNotBlank)
            val first = from.coerceIn(LocalDate.of(1900, 1, 1), LocalDate.of(2100, 1, 1))
            if (words.isEmpty() || to <= first) return emptyList()
            val last = minOf(to, first.plusDays(3650))
            val matches = { event: Event -> (shifts || !ShiftEngine.isShift(event)) && plain(event.title + " " + event.location).let { value -> words.all { it in value } } }
            return searchOrder(EventEngine.occurrences(events, first, last, zone, exceptions, filterEvent = matches), now).distinctBy { it.event.id }.take(LIMIT)
        }

        internal fun row(value: Occurrence): Array<Any> {
            fun time(at: java.time.ZonedDateTime) = if (value.event.allDay) at.toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() else at.toInstant().toEpochMilli()
            return arrayOf(value.event.id, value.title, time(value.start), time(value.end), if (value.event.allDay) 1 else 0, value.event.location, value.key)
        }
    }
}

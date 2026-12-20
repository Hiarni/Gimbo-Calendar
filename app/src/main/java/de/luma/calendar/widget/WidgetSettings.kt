package de.luma.calendar.widget

import android.content.Context
import de.luma.calendar.model.*
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

enum class WidgetLayout(val label: String) { DEFAULT("Automatisch"), AGENDA("Agenda"), MONTH("Monat"), MONTH_AGENDA("Monat und Agenda"), WEEK("Woche"), DAY("Tag") }
enum class WidgetPalette(val label: String) { SYSTEM("Wie die App"), LIGHT("Hell"), DARK("Dunkel") }
enum class WidgetInk(val label: String) { AUTO("Automatisch"), LIGHT("Helle Schrift"), DARK("Dunkle Schrift") }
enum class WidgetDensity(val label: String) { COMFORTABLE("Komfortabel"), COMPACT("Kompakt") }
enum class WidgetChips(val label: String) { FILLED("Farbige Kästchen"), TEXT("Farbige Schrift"), DOTS("Nur Punkte") }
enum class WidgetShiftStyle(val label: String) { APP("Wie in der App"), CHIP("Als Eintrag"), TINT("Als Tagesfarbe"), CODE("Als Kürzel") }

data class WidgetSettings(
    val calendars: Set<Long>? = null, val holidays: Boolean = true, val opacity: Int = 100, val entries: Int = 5,
    val layout: WidgetLayout = WidgetLayout.DEFAULT, val palette: WidgetPalette = WidgetPalette.SYSTEM,
    val ink: WidgetInk = WidgetInk.AUTO, val density: WidgetDensity = WidgetDensity.COMFORTABLE,
    val textScale: Int = 100, val corners: Int = 24, val horizon: Int = 90, val tasks: Boolean = false,
    val calendarNames: Boolean = true, val locations: Boolean = false, val header: Boolean = true,
    val add: Boolean = true, val configure: Boolean = true, val arrows: Boolean = true, val title: Boolean = true,
    val weekNumbers: Boolean = true, val weekdays: Boolean = true, val weekend: Boolean = true,
    val chips: WidgetChips = WidgetChips.FILLED, val chipTimes: Boolean = false, val shifts: Boolean = true,
    val shiftStyle: WidgetShiftStyle = WidgetShiftStyle.APP,
    val countdownEvent: Long? = null, val countdownCalendar: Long = 0, val countdownTitle: String = "", val countdownDate: String? = null,
) : java.io.Serializable {
    fun includesEvent(event: Event) = if (ShiftEngine.isShift(event)) shifts else if (event.category == Category.HOLIDAY) holidays else calendars == null || event.calendarId in calendars
    fun includes(occurrence: Occurrence) = includesEvent(occurrence.event)
    fun checked(): WidgetSettings {
        require(opacity in 0..100 && entries in 1..15 && textScale in 80..140 && corners in 0..32 && horizon in 1..90)
        require(calendars == null || calendars.size <= 110 && calendars.all { it != 0L })
        require(countdownTitle.length <= 200 && (countdownDate == null || runCatching { LocalDate.parse(countdownDate) }.isSuccess))
        return this
    }
}
private inline fun <reified T : Enum<T>> JSONObject.choice(key: String, default: T): T = enumValues<T>().firstOrNull { it.name == optString(key) } ?: default
class WidgetSettingsStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences("widget-settings", Context.MODE_PRIVATE)
    fun read(id: Int): WidgetSettings = runCatching {
        val r = JSONObject(preferences.getString(id.toString(), null) ?: return WidgetSettings())
        val array = if (r.isNull("calendars")) null else r.getJSONArray("calendars")
        val actions = r.optBoolean("actions", true)
        WidgetSettings(
            calendars = array?.let { (0 until it.length()).map(it::getLong).toSet() },
            holidays = r.optBoolean("holidays", true), opacity = r.optInt("opacity", 100), entries = r.optInt("entries", 5),
            layout = r.choice("layout", WidgetLayout.DEFAULT), palette = r.choice("palette", WidgetPalette.SYSTEM),
            ink = r.choice("ink", WidgetInk.AUTO), density = r.choice("density", WidgetDensity.COMFORTABLE),
            textScale = r.optInt("textScale", 100), corners = r.optInt("corners", 24), horizon = r.optInt("horizon", 90),
            tasks = r.optBoolean("tasks", false), calendarNames = r.optBoolean("calendarNames", true), locations = r.optBoolean("locations", false),
            header = r.optBoolean("header", true), add = r.optBoolean("add", actions), configure = r.optBoolean("configure", actions),
            arrows = r.optBoolean("arrows", true), title = r.optBoolean("title", true), weekNumbers = r.optBoolean("weekNumbers", true),
            weekdays = r.optBoolean("weekdays", true), weekend = r.optBoolean("weekend", true),
            chips = r.choice("chips", WidgetChips.FILLED),
            chipTimes = r.optBoolean("chipTimes", false), shifts = r.optBoolean("shifts", true),
            shiftStyle = r.choice("shiftStyle", WidgetShiftStyle.APP),
            countdownEvent = if (r.isNull("countdownEvent")) null else r.getLong("countdownEvent"), countdownCalendar = r.optLong("countdownCalendar", 0),
            countdownTitle = r.optString("countdownTitle", ""), countdownDate = if (r.isNull("countdownDate")) null else r.getString("countdownDate"),
        ).checked()
    }.getOrDefault(WidgetSettings())
    fun replaceCalendar(source: Long, target: Long) = preferences.all.keys.mapNotNull(String::toIntOrNull).filter { it > 0 }.forEach { id ->
        val value = read(id)
        if (value.calendars?.contains(source) == true || value.countdownCalendar == source)
            write(id, value.copy(calendars = value.calendars?.let { it - source + target }, countdownCalendar = if (value.countdownCalendar == source) target else value.countdownCalendar))
    }
    fun write(id: Int, value: WidgetSettings) {
        require(id > 0); value.checked()
        val json = JSONObject().put("calendars", value.calendars?.let { JSONArray(it.sorted()) } ?: JSONObject.NULL)
            .put("holidays", value.holidays).put("opacity", value.opacity).put("entries", value.entries)
            .put("layout", value.layout.name).put("palette", value.palette.name).put("ink", value.ink.name).put("density", value.density.name)
            .put("textScale", value.textScale).put("corners", value.corners).put("horizon", value.horizon).put("tasks", value.tasks)
            .put("calendarNames", value.calendarNames).put("locations", value.locations).put("header", value.header)
            .put("add", value.add).put("configure", value.configure).put("arrows", value.arrows).put("title", value.title)
            .put("weekNumbers", value.weekNumbers).put("weekdays", value.weekdays).put("weekend", value.weekend)
            .put("chips", value.chips.name).put("chipTimes", value.chipTimes).put("shifts", value.shifts).put("shiftStyle", value.shiftStyle.name)
            .put("countdownEvent", value.countdownEvent ?: JSONObject.NULL).put("countdownCalendar", value.countdownCalendar)
            .put("countdownTitle", value.countdownTitle).put("countdownDate", value.countdownDate ?: JSONObject.NULL)
        check(preferences.edit().putString(id.toString(), json.toString()).commit())
    }
    fun month(id: Int, today: LocalDate = LocalDate.now()): YearMonth = preferences.getString("month-$id", null)?.split('@')
        ?.takeIf { it.size == 2 && it[1] == today.toString() }?.let { runCatching { YearMonth.parse(it[0]) }.getOrNull() } ?: YearMonth.from(today)
    fun move(id: Int, months: Int, today: LocalDate = LocalDate.now()) {
        val next = if (months == 0) YearMonth.from(today) else month(id, today).plusMonths(months.toLong()).let { if (it < YearMonth.from(today).minusMonths(11) || it > YearMonth.from(today).plusMonths(11)) YearMonth.from(today) else it }
        preferences.edit().putString("month-$id", "$next@$today").apply()
    }
    fun week(id: Int, today: LocalDate = LocalDate.now()): LocalDate = preferences.getString("week-$id", null)?.split('@')
        ?.takeIf { it.size == 2 && it[1] == today.toString() }?.let { runCatching { LocalDate.parse(it[0]) }.getOrNull() } ?: today
    fun moveWeek(id: Int, weeks: Int, today: LocalDate = LocalDate.now()) {
        val next = week(id, today).plusWeeks(weeks.toLong()).takeIf { weeks != 0 && ChronoUnit.WEEKS.between(today, it) in -52..52 } ?: today
        preferences.edit().putString("week-$id", "$next@$today").apply()
    }
    fun remove(id: Int) { preferences.edit().remove(id.toString()).remove("month-$id").remove("week-$id").apply() }
}

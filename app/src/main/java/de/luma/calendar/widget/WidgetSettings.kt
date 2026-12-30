package de.luma.calendar.widget

import android.content.Context
import de.luma.calendar.R
import de.luma.calendar.model.*
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

enum class WidgetLayout(val label: String) { DEFAULT("Automatisch"), AGENDA("Agenda"), MONTH("Monat"), MONTH_AGENDA("Monat und Agenda"), WEEK("Woche"), DAY("Tag") }
enum class WidgetPalette { SYSTEM, LIGHT, DARK }
enum class WidgetInk { AUTO, LIGHT, DARK }
enum class WidgetDensity(val label: String) { COMFORTABLE("Komfortabel"), COMPACT("Kompakt") }
enum class WidgetChips(val label: String) { FILLED("Farbige Kästchen"), TEXT("Farbige Schrift"), DOTS("Nur Punkte") }
enum class WidgetTitles(val label: String) { AUTO("Automatisch"), ONE("Eine Zeile"), TWO("Zwei Zeilen") }
enum class WidgetShiftStyle(val label: String) { APP("Wie in der App"), CHIP("Als Eintrag"), TINT("Als Tagesfarbe"), CODE("Als Kürzel") }
enum class WidgetPart(val label: String) { MONTH("Monat"), WEEK("Woche"), EVENTS("Termine"), TASKS("Aufgaben"), NOTES("Notizen") }
internal val WidgetPart.calendar get() = this == WidgetPart.MONTH || this == WidgetPart.WEEK
enum class WidgetNotes(val label: String) { ALL("Alle"), PINNED("Angeheftete"), LABEL("Ein Etikett"), ONE("Eine Notiz") }
enum class WidgetTasks(val label: String) { ALL("Alle"), DUE("Fällige"), IMPORTANT("Wichtige") }
enum class WidgetTitleAlign(val label: String) { START("Links"), CENTER("Mitte") }
enum class WidgetNoteSize(val label: String) { APP("Wie in der App"), SMALL("Klein"), MEDIUM("Mittel"), LARGE("Groß") }
enum class WidgetButton(val label: String, val icon: Int, val creates: Boolean = false) {
    TODAY("Heute", R.drawable.ic_widget_today), CALENDAR("Kalender", R.drawable.ic_widget_calendar), NOTES("Notizen", R.drawable.ic_widget_notes), TASKS("Aufgaben", R.drawable.ic_widget_tasks),
    NEW_EVENT("Neuer Termin", R.drawable.ic_widget_new_event, true), NEW_NOTE("Neue Notiz", R.drawable.ic_widget_new_note, true),
    NEW_CHECKLIST("Neue Checkliste", R.drawable.ic_widget_new_checklist, true), NEW_TASK("Neue Aufgabe", R.drawable.ic_widget_new_task, true),
    SEARCH("Suche", R.drawable.ic_widget_search), SHIFTS("Schichtplan", R.drawable.ic_widget_shifts), SETTINGS("Einstellungen", R.drawable.ic_widget_settings)
}

data class WidgetSettings(
    val calendars: Set<Long>? = null, val holidays: Boolean = true, val opacity: Int = 100, val entries: Int = 30,
    val layout: WidgetLayout = WidgetLayout.DEFAULT, val palette: WidgetPalette = WidgetPalette.SYSTEM,
    val ink: WidgetInk = WidgetInk.AUTO, val density: WidgetDensity = WidgetDensity.COMFORTABLE,
    val textScale: Int = 100, val corners: Int = 24, val horizon: Int = 90, val tasks: Boolean = false,
    val calendarNames: Boolean = true, val locations: Boolean = false, val header: Boolean = true,
    val add: Boolean = true, val configure: Boolean = true, val arrows: Boolean = true, val title: Boolean = true,
    val weekNumbers: Boolean = true, val weekdays: Boolean = true, val weekend: Boolean = true,
    val chips: WidgetChips = WidgetChips.FILLED, val chipTimes: Boolean = false, val shifts: Boolean = true,
    val shiftStyle: WidgetShiftStyle = WidgetShiftStyle.APP,
    val countdownEvent: Long? = null, val countdownCalendar: Long = 0, val countdownTitle: String = "", val countdownDate: String? = null,
    val left: List<WidgetPart>? = null, val right: List<WidgetPart> = emptyList(), val ratio: Int = 60, val split: Int = 60,
    val headerScale: Int = textScale, val listScale: Int = textScale,
    val background: Long? = null, val foregroundColor: Long? = null, val accentColor: Long? = null, val weekendColor: Long? = null,
    val sectionTitles: Boolean = true, val endTimes: Boolean = false, val dayHeaders: Boolean = false, val titleLines: Int = 1,
    val outsideDays: Boolean = true, val taskMode: WidgetTasks = WidgetTasks.ALL, val noteMode: WidgetNotes = WidgetNotes.ALL, val noteLabel: String = "", val noteId: Long = 0, val titleAlign: WidgetTitleAlign = WidgetTitleAlign.START,
    val top: List<WidgetPart> = emptyList(), val side: List<WidgetPart> = emptyList(), val sideRatio: Int = 40, val noteLines: Int = 3, val inks: TextInks = TextInks(),
    val buttons: List<WidgetButton>? = null, val taskMenu: Boolean = true, val noteColumns: Int = 1, val noteSize: WidgetNoteSize = WidgetNoteSize.MEDIUM, val titles: WidgetTitles = WidgetTitles.AUTO,
) : java.io.Serializable {
    fun includesEvent(event: Event) = if (ShiftEngine.isShift(event)) shifts else if (event.category == Category.HOLIDAY) holidays else calendars == null || event.calendarId in calendars
    fun buttons(only: WidgetPart?): List<WidgetButton> = buttons ?: if (!add) emptyList() else listOf(when (only) { WidgetPart.NOTES -> WidgetButton.NEW_NOTE; WidgetPart.TASKS -> WidgetButton.NEW_TASK; else -> WidgetButton.NEW_EVENT })
    fun checked(): WidgetSettings {
        require(noteColumns in 1..3 && (buttons == null || buttons.distinct().size == buttons.size))
        require(opacity in 0..100 && entries in 1..30 && corners in 0..32 && horizon in 1..90 && listOf(textScale, headerScale, listScale).all { it in 70..160 })
        require(ratio in 30..70 && split in 30..85 && titleLines in 1..3)
        require(left == null || (top + left + right + side).let { it.isNotEmpty() && it.distinct().size == it.size && it.count { p -> p.calendar } <= 1 })
        require(noteLabel.length <= 40 && noteId >= 0)
        require(sideRatio in 30..50 && noteLines in 0..8); inks.checked()
        require(listOf(background, foregroundColor, accentColor, weekendColor).all { it == null || it in 0xFF000000L..0xFFFFFFFFL })
        require(calendars == null || calendars.size <= 110 && calendars.all { it != 0L })
        require(countdownTitle.length <= 200 && (countdownDate == null || runCatching { LocalDate.parse(countdownDate) }.isSuccess))
        return this
    }
}
private inline fun <reified T : Enum<T>> JSONObject.choice(key: String, default: T): T = enumValues<T>().firstOrNull { it.name == optString(key) } ?: default
private fun JSONObject.color(key: String): Long? = if (isNull(key) || !has(key)) null else optLong(key).takeIf { it in 0xFF000000L..0xFFFFFFFFL }
private fun JSONObject.parts(key: String): List<WidgetPart>? = optJSONArray(key)?.let { array -> (0 until array.length()).mapNotNull { i -> WidgetPart.entries.firstOrNull { it.name == array.optString(i) } }.distinct() }
class WidgetSettingsStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences("widget-settings", Context.MODE_PRIVATE)
    fun read(id: Int, fallback: WidgetSettings = WidgetSettings()): WidgetSettings = runCatching {
        val r = JSONObject(preferences.getString(id.toString(), null) ?: return fallback)
        val array = if (r.isNull("calendars")) null else r.getJSONArray("calendars")
        val actions = r.optBoolean("actions", true)
        WidgetSettings(
            calendars = array?.let { (0 until it.length()).map(it::getLong).toSet() },
            holidays = r.optBoolean("holidays", true), opacity = r.optInt("opacity", 100), entries = if (r.has("scroll")) r.optInt("entries", 30) else 30,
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
            left = r.parts("left"), top = r.parts("top").orEmpty(), side = r.parts("side").orEmpty(), sideRatio = r.optInt("sideRatio", 40), noteLines = r.optInt("noteLines", 3),
            inks = TextInks.read(r.optString("textColors"), r.optBoolean("textReadable", true)), right = r.parts("right").orEmpty(), ratio = r.optInt("ratio", 60), split = r.optInt("split", 60),
            headerScale = r.optInt("headerScale", r.optInt("textScale", 100)), listScale = r.optInt("listScale", r.optInt("textScale", 100)),
            background = r.color("background"), foregroundColor = r.color("foregroundColor"), accentColor = r.color("accentColor"), weekendColor = r.color("weekendColor"),
            sectionTitles = r.optBoolean("sectionTitles", true), endTimes = r.optBoolean("endTimes", false), dayHeaders = r.optBoolean("dayHeaders", false),
            titleLines = r.optInt("titleLines", 1), outsideDays = r.optBoolean("outsideDays", true), taskMode = r.choice("taskMode", if (r.optBoolean("taskDueOnly", false)) WidgetTasks.DUE else WidgetTasks.ALL),
            noteMode = r.choice("noteMode", if (r.optBoolean("notesPinnedOnly", false)) WidgetNotes.PINNED else WidgetNotes.ALL), noteLabel = r.optString("noteLabel", ""), noteId = r.optLong("noteId", 0), titleAlign = r.choice("titleAlign", WidgetTitleAlign.START),
            buttons = r.optJSONArray("buttons")?.let { list -> (0 until list.length()).mapNotNull { i -> WidgetButton.entries.firstOrNull { it.name == list.optString(i) } }.distinct() },
            taskMenu = r.optBoolean("taskMenu", true), noteColumns = r.optInt("noteColumns", 1), noteSize = r.choice("noteSize", WidgetNoteSize.MEDIUM), titles = r.choice("titles", WidgetTitles.AUTO),
        ).let { if (it.left == null || (it.top + it.left + it.right + it.side).isEmpty()) it.copy(left = null, top = emptyList(), right = emptyList(), side = emptyList())
            else it.copy(left = it.left - it.top.toSet(), right = it.right - (it.top + it.left).toSet(), side = it.side - (it.top + it.left + it.right).toSet()) }.checked()
    }.getOrDefault(fallback)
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
            .put("left", value.left?.let { JSONArray(it.map(WidgetPart::name)) } ?: JSONObject.NULL).put("right", JSONArray(value.right.map(WidgetPart::name)))
            .put("top", JSONArray(value.top.map(WidgetPart::name))).put("side", JSONArray(value.side.map(WidgetPart::name))).put("sideRatio", value.sideRatio).put("noteLines", value.noteLines)
            .put("textColors", value.inks.store()).put("textReadable", value.inks.readable).put("scroll", true).put("ratio", value.ratio).put("split", value.split).put("headerScale", value.headerScale).put("listScale", value.listScale)
            .put("background", value.background ?: JSONObject.NULL).put("foregroundColor", value.foregroundColor ?: JSONObject.NULL)
            .put("accentColor", value.accentColor ?: JSONObject.NULL).put("weekendColor", value.weekendColor ?: JSONObject.NULL)
            .put("sectionTitles", value.sectionTitles).put("endTimes", value.endTimes).put("dayHeaders", value.dayHeaders).put("titleLines", value.titleLines)
            .put("outsideDays", value.outsideDays).put("taskMode", value.taskMode.name).put("noteMode", value.noteMode.name).put("noteLabel", value.noteLabel).put("noteId", value.noteId).put("titleAlign", value.titleAlign.name)
            .put("buttons", value.buttons?.let { JSONArray(it.map(WidgetButton::name)) } ?: JSONObject.NULL).put("taskMenu", value.taskMenu).put("noteColumns", value.noteColumns).put("noteSize", value.noteSize.name).put("titles", value.titles.name)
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
    fun expanded(id: Int): Set<Long> = preferences.getString("open-$id", null)?.split(',')?.mapNotNull(String::toLongOrNull)?.toSet().orEmpty()
    fun expand(id: Int, task: Long) = synchronized(WidgetSettingsStore) {
        val open = expanded(id).toList()
        preferences.edit().putString("open-$id", (if (task in open) open - task else (open + task).takeLast(50)).joinToString(",")).apply()
    }
    private companion object
    fun others(id: Int): List<Pair<Int, WidgetSettings>> = preferences.all.keys.mapNotNull(String::toIntOrNull).filter { it > 0 && it != id }.sorted().map { it to read(it) }
    fun remove(id: Int) { preferences.edit().remove(id.toString()).remove("month-$id").remove("week-$id").remove("open-$id").apply() }
}

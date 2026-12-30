package de.luma.calendar.data

import android.content.Context
import de.luma.calendar.model.*
import de.luma.calendar.i18n.*

class SettingsStore(private val context: Context) {
    private val prefs = context.getSharedPreferences("calendar-settings", Context.MODE_PRIVATE)
    fun storedLanguage() = AppLanguage.entries.firstOrNull { it.name == prefs.getString("language", "SYSTEM") } ?: AppLanguage.SYSTEM
    fun trashDays() = prefs.getInt("trash-days", Trash.DAYS).takeIf { it in Trash.CHOICES } ?: Trash.DAYS
    fun read() = AppSettings(
        theme = ThemeMode.entries.firstOrNull { it.name == prefs.getString("theme", "SYSTEM") } ?: ThemeMode.SYSTEM,
        accent = prefs.getLong("accent", 0xFF40CCBE),
        dynamicColor = prefs.getBoolean("dynamic-color", false),
        startToday = prefs.getBoolean("start-today", false),
        monthStyle = MonthStyle.entries.firstOrNull { it.name == prefs.getString("month-style", "DETAILED") } ?: MonthStyle.DETAILED,
        highlightHolidays = prefs.getBoolean("highlight-holidays", true),
        highlightWeekends = prefs.getBoolean("highlight-weekends", true),
        eventCounts = prefs.getBoolean("event-counts", true),
        mondayFirst = if (prefs.contains("monday")) prefs.getBoolean("monday", true) else localMondayFirst(),
        weekNumbers = prefs.getBoolean("weeks", true),
        startView = CalendarView.entries.firstOrNull { it.name == prefs.getString("view", "MONTH") } ?: CalendarView.MONTH,
        language = AppLocale.language(context),
        schoolHolidays = prefs.getBoolean("school", false),
        schoolCountry = country("school-country"),
        schoolRegion = prefs.getString("school-region", "") ?: "",
        schoolGroup = prefs.getString("school-group", "") ?: "",
        holidays = prefs.getBoolean("holidays", false),
        holidayCountry = country("holiday-country"),
        holidayRegion = prefs.getString("holiday-region", "") ?: "",
        importedHolidays = prefs.getBoolean("holiday-import", true),
        defaultCalendarId = prefs.getLong("default-calendar", 1),
        monthList = prefs.getBoolean("month-list", true),
        shiftStyle = runCatching { ShiftStyle.valueOf(prefs.getString("shift-style", null) ?: "CHIP") }.getOrDefault(ShiftStyle.CHIP),
        shiftsInLists = prefs.getBoolean("shifts-in-lists", false),
        holidayAuto = prefs.getBoolean("holiday-auto", true),
        weekDays = prefs.getInt("week-days", 7).takeIf { it in WEEK_DAYS } ?: 7,
        dayStart = prefs.getInt("day-start", 7).coerceIn(0, 12),
        dayGrid = prefs.getBoolean("day-grid", false),
        monthEntries = prefs.getInt("month-entries", 2).coerceIn(2, 4),
        monthTimes = prefs.getBoolean("month-times", false),
        dimPast = prefs.getBoolean("dim-past", false),
        timelineZoom = prefs.getFloat("timeline-zoom", 1f).coerceIn(.5f, 2.5f),
        uiScale = prefs.getFloat("ui-scale", 1f).coerceIn(.85f, 1.2f),
        pureBlack = prefs.getBoolean("pure-black", false),
        swipePaging = prefs.getBoolean("swipe-paging", true),
        pinchZoom = prefs.getBoolean("pinch-zoom", true),
        yearLarge = prefs.getBoolean("year-large", false),
        dayTap = runCatching { DayGesture.valueOf(prefs.getString("day-tap", null) ?: "SELECT") }.getOrDefault(DayGesture.SELECT).takeIf { it != DayGesture.NONE } ?: DayGesture.SELECT,
        dayLongPress = runCatching { DayGesture.valueOf(prefs.getString("day-long-press", null) ?: "CREATE") }.getOrDefault(DayGesture.CREATE),
        dayDoubleTap = runCatching { DayGesture.valueOf(prefs.getString("day-double-tap", null) ?: "NONE") }.getOrDefault(DayGesture.NONE),
        taskSwipeRight = runCatching { TaskGesture.valueOf(prefs.getString("task-swipe-right", null) ?: "COMPLETE") }.getOrDefault(TaskGesture.COMPLETE),
        taskSwipeLeft = runCatching { TaskGesture.valueOf(prefs.getString("task-swipe-left", null) ?: "POSTPONE") }.getOrDefault(TaskGesture.POSTPONE),
        notesGrid = prefs.getBoolean("notes-grid", false),
        noteSort = NoteSort.entries.firstOrNull { it.name == prefs.getString("note-sort", null) } ?: NoteSort.MANUAL,
        noteColumns = prefs.getInt("note-columns", 0).takeIf { it in 0..3 } ?: 0,
        trashDays = trashDays(),
        inks = TextInks.read(prefs.getString("text-colors", null), prefs.getBoolean("text-readable", true)),
        pinnedTemplates = prefs.getStringSet("pinned-templates", emptySet()).orEmpty().mapNotNull { it.toLongOrNull() }.toSet(),
        shiftNav = prefs.getBoolean("shift-nav", false),
        shiftView = ShiftView(prefs.getBoolean("shift-two-weeks", false), ShiftCells.entries.firstOrNull { it.name == prefs.getString("shift-cells", null) } ?: ShiftCells.CODE, prefs.getBoolean("shift-week-numbers", false),
            prefs.getBoolean("shift-holidays", true), prefs.getBoolean("shift-legend", true), prefs.getBoolean("shift-hours", true), prefs.getBoolean("shift-dim-past", true)),
        currency = prefs.getString("currency", null)?.takeIf { runCatching { java.util.Currency.getInstance(it) }.isSuccess }.orEmpty(),
        templateOrder = order("template-order"),
        categoryOrder = order("category-order"),
    )
    fun write(settings: AppSettings) {
        prefs.edit().putString("month-style", settings.monthStyle.name).putBoolean("highlight-holidays", settings.highlightHolidays).putBoolean("highlight-weekends", settings.highlightWeekends).putBoolean("event-counts", settings.eventCounts).putBoolean("school", settings.schoolHolidays).putString("school-country", settings.schoolCountry).putString("school-region", settings.schoolRegion).putString("school-group", settings.schoolGroup).putString("theme", settings.theme.name).putLong("accent", settings.accent).putBoolean("dynamic-color", settings.dynamicColor).putBoolean("start-today", settings.startToday)
            .also { if (prefs.contains("monday") || settings.mondayFirst != localMondayFirst()) it.putBoolean("monday", settings.mondayFirst) }.putBoolean("weeks", settings.weekNumbers)
            .putString("view", settings.startView.name).putString("language", settings.language.name)
            .putBoolean("holidays", settings.holidays).putString("holiday-country", settings.holidayCountry)
            .putString("holiday-region", settings.holidayRegion).putBoolean("holiday-import", settings.importedHolidays).putLong("default-calendar", settings.defaultCalendarId).putBoolean("month-list", settings.monthList)
            .putString("shift-style", settings.shiftStyle.name).putBoolean("shifts-in-lists", settings.shiftsInLists).putBoolean("holiday-auto", settings.holidayAuto)
            .putStringSet("pinned-templates", settings.pinnedTemplates.map { it.toString() }.toSet()).putBoolean("shift-nav", settings.shiftNav)
            .putBoolean("shift-two-weeks", settings.shiftView.twoWeeks).putString("shift-cells", settings.shiftView.cells.name).putBoolean("shift-week-numbers", settings.shiftView.weekNumbers).putBoolean("shift-holidays", settings.shiftView.holidays)
            .putBoolean("shift-legend", settings.shiftView.legend).putBoolean("shift-hours", settings.shiftView.hours).putBoolean("shift-dim-past", settings.shiftView.dimPast).putString("currency", settings.currency)
            .putString("template-order", settings.templateOrder.joinToString(",")).putString("category-order", settings.categoryOrder.joinToString(","))
            .putInt("week-days", settings.weekDays.takeIf { it in WEEK_DAYS } ?: 7).putInt("day-start", settings.dayStart.coerceIn(0, 12))
            .putBoolean("day-grid", settings.dayGrid).putInt("month-entries", settings.monthEntries.coerceIn(2, 4)).putBoolean("month-times", settings.monthTimes)
            .putBoolean("dim-past", settings.dimPast).putFloat("timeline-zoom", settings.timelineZoom.coerceIn(.5f, 2.5f)).putFloat("ui-scale", settings.uiScale.coerceIn(.85f, 1.2f)).putBoolean("pure-black", settings.pureBlack)
            .putBoolean("swipe-paging", settings.swipePaging).putBoolean("pinch-zoom", settings.pinchZoom).putBoolean("year-large", settings.yearLarge).putString("day-tap", settings.dayTap.name).putString("day-long-press", settings.dayLongPress.name)
            .putString("day-double-tap", settings.dayDoubleTap.name).putString("task-swipe-right", settings.taskSwipeRight.name).putString("task-swipe-left", settings.taskSwipeLeft.name).putBoolean("notes-grid", settings.notesGrid).putString("note-sort", settings.noteSort.name).putInt("note-columns", settings.noteColumns).putInt("trash-days", settings.trashDays).putString("text-colors", settings.inks.store()).putBoolean("text-readable", settings.inks.readable).apply()
    }
    private fun order(key: String) = prefs.getString(key, null).orEmpty().split(',').mapNotNull { it.toLongOrNull() }
    private fun country(key: String) = prefs.getString(key, null) ?: DeviceCountry.find(context) ?: "DE"
    private fun localMondayFirst() = mondayFirstFor(AppLocale.locale(context), AppLocale.systemLocales(context).firstOrNull()?.country.orEmpty())
}
internal val WEEK_DAYS = setOf(3, 5, 7)
internal fun mondayFirstFor(locale: java.util.Locale, systemCountry: String): Boolean =
    java.time.temporal.WeekFields.of(runCatching { java.util.Locale.Builder().setLanguage(locale.language).setRegion(locale.country.ifEmpty { systemCountry }).build() }.getOrDefault(locale)).firstDayOfWeek != java.time.DayOfWeek.SUNDAY

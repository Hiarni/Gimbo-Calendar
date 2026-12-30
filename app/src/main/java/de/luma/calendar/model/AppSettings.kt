package de.luma.calendar.model

import de.luma.calendar.i18n.AppLanguage
import de.luma.calendar.i18n.AppLocale

enum class ThemeMode(val label: String) { SYSTEM("System"), LIGHT("Hell"), DARK("Dunkel") }
enum class CalendarView(val label: String) { MONTH("Monat"), WEEK("Woche"), DAY("Tag"), AGENDA("Agenda"), YEAR("Jahr") }
enum class ShiftStyle(val label: String) { CHIP("Als Eintrag"), TINT("Als Tagesfarbe"), CODE("Als Kürzel") }
enum class DayGesture(val label: String) { NONE("Nichts"), SELECT("Tag auswählen"), OPEN("Tagesansicht öffnen"), CREATE("Neuer Termin") }
enum class TaskGesture(val label: String) { NONE("Nichts"), COMPLETE("Erledigen"), POSTPONE("Einen Tag später"), IMPORTANT("Wichtig umschalten"), DELETE("Löschen") }
enum class MonthStyle(val label: String) { DETAILED("Titel und Farben"), COMPACT("Markierungen") }
enum class ShiftCells(val label: String) { CODE("Kürzel"), TIME("Mit Uhrzeit"), COLOR("Nur Farbe") }
data class ShiftView(val twoWeeks: Boolean = false, val cells: ShiftCells = ShiftCells.CODE, val weekNumbers: Boolean = false, val holidays: Boolean = true, val legend: Boolean = true, val hours: Boolean = true, val dimPast: Boolean = true)
data class AppSettings(
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val accent: Long = 0xFF40CCBE,
    val dynamicColor: Boolean = false,
    val startToday: Boolean = false,
    val monthStyle: MonthStyle = MonthStyle.DETAILED,
    val highlightHolidays: Boolean = true,
    val highlightWeekends: Boolean = true,
    val eventCounts: Boolean = true,
    val mondayFirst: Boolean = true,
    val weekNumbers: Boolean = true,
    val startView: CalendarView = CalendarView.MONTH,
    val language: AppLanguage = AppLanguage.SYSTEM,
    val schoolHolidays: Boolean = false,
    val schoolCountry: String = AppLocale.systemLocale().country.takeIf { it.length == 2 } ?: "DE",
    val schoolRegion: String = "",
    val schoolGroup: String = "",
    val holidays: Boolean = false,
    val holidayCountry: String = AppLocale.systemLocale().country.takeIf { it.length == 2 } ?: "DE",
    val holidayRegion: String = "",
    val importedHolidays: Boolean = true,
    val defaultCalendarId: Long = 1,
    val monthList: Boolean = true,
    val shiftStyle: ShiftStyle = ShiftStyle.CHIP,
    val shiftsInLists: Boolean = false,
    val holidayAuto: Boolean = true,
    val pinnedTemplates: Set<Long> = emptySet(),
    val shiftNav: Boolean = false,
    val templateOrder: List<Long> = emptyList(),
    val categoryOrder: List<Long> = emptyList(),
    val weekDays: Int = 7,
    val dayStart: Int = 7,
    val dayGrid: Boolean = false,
    val monthEntries: Int = 2,
    val monthTimes: Boolean = false,
    val dimPast: Boolean = false,
    val timelineZoom: Float = 1f,
    val uiScale: Float = 1f,
    val pureBlack: Boolean = false,
    val swipePaging: Boolean = true,
    val pinchZoom: Boolean = true,
    val yearLarge: Boolean = false,
    val dayTap: DayGesture = DayGesture.SELECT,
    val dayLongPress: DayGesture = DayGesture.CREATE,
    val dayDoubleTap: DayGesture = DayGesture.NONE,
    val taskSwipeRight: TaskGesture = TaskGesture.COMPLETE,
    val taskSwipeLeft: TaskGesture = TaskGesture.POSTPONE,
    val inks: TextInks = TextInks(),
    val notesGrid: Boolean = false,
    val noteSort: NoteSort = NoteSort.MANUAL,
    val noteColumns: Int = 0,
    val trashDays: Int = Trash.DAYS,
    val currency: String = "",
    val shiftView: ShiftView = ShiftView(),
) {
    fun withCountry(code: String) = copy(holidayCountry = code, holidayRegion = if (code == holidayCountry) holidayRegion else "", schoolCountry = code,
        schoolRegion = if (code == schoolCountry) schoolRegion else "", schoolGroup = if (code == schoolCountry) schoolGroup else "")
}

internal fun <T> arranged(items: List<T>, order: List<Long>, id: (T) -> Long): List<T> {
    if (order.isEmpty()) return items
    val places = order.withIndex().associate { it.value to it.index }
    return items.sortedBy { places[id(it)] ?: Int.MAX_VALUE }
}

internal fun <T> moved(items: List<T>, from: Int, to: Int): List<T> = if (from !in items.indices || to !in items.indices) items else items.toMutableList().apply { add(to, removeAt(from)) }

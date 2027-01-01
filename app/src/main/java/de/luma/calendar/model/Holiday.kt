package de.luma.calendar.model

import java.time.LocalDate
import java.util.Locale

const val SCHOOL_SOURCE = "OpenHolidays · ODbL 1.0"
private const val LONGEST_HOLIDAY = 4L
private const val IMPORTED = "Quelle: importierte ICS-Datei"
private val BREAK = Regex("ferien|vacances|vacaciones|vacanze|vakantie|vacation|(school|spring|easter|summer|fall|autumn|winter|christmas|mid[- ]?term) (holidays|break)|half[- ]term", RegexOption.IGNORE_CASE)

val Event.schoolBreak: Boolean get() = category == Category.HOLIDAY && (notes.endsWith(SCHOOL_SOURCE) || notes == IMPORTED && BREAK.containsMatchIn(title))
val Event.publicHoliday: Boolean get() = category == Category.HOLIDAY && !schoolBreak &&
    java.time.temporal.ChronoUnit.DAYS.between(LocalDate.parse(start.take(10)), LocalDate.parse(end.take(10))) <= LONGEST_HOLIDAY
val Event.holidayLabel: String get() = if (schoolBreak) "Schulferien" else if (publicHoliday) "Feiertag" else "Feiertage & Ferien"

data class Holiday(
    val uid: String,
    val date: LocalDate,
    val end: LocalDate = date.plusDays(1),
    val name: String,
    val localName: String = name,
    val country: String = "",
    val regions: Set<String> = emptySet(),
    val national: Boolean = true,
    val imported: Boolean = false,
) {
    val public: Boolean get() = !imported || !BREAK.containsMatchIn(localName) && java.time.temporal.ChronoUnit.DAYS.between(date, end) <= LONGEST_HOLIDAY
    fun event(locale: Locale): Event {
        val number = (hashLong(uid) and Long.MAX_VALUE) or 1L
        return Event(id = -maxOf(3L, number), title = if (locale.language == "de") localName else name,
            start = date.atStartOfDay().toString(), end = end.atStartOfDay().toString(), allDay = true,
            notes = if (imported) IMPORTED else "Quelle: Nager.Date",
            category = Category.HOLIDAY, reminderMinutes = -1)
    }
}
data class HolidaySnapshot(val holidays: List<Holiday> = emptyList()) {
    fun visible(settings: AppSettings) = holidays.filter {
        if (it.imported) settings.importedHolidays else settings.holidays && it.country == settings.holidayCountry &&
            (it.national || (settings.holidayRegion.isNotBlank() && settings.holidayRegion in it.regions))
    }
    fun events(settings: AppSettings, locale: Locale) = visible(settings).map { it.event(locale) }
    fun regions(country: String) = holidays.filter { !it.imported && it.country == country }.flatMap { it.regions }.distinct().sorted()
    fun years(country: String) = holidays.filter { !it.imported && it.country == country }.map { it.date.year }.distinct().sorted()
}

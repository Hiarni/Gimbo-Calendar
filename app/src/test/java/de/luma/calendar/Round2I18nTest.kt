package de.luma.calendar

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import de.luma.calendar.data.HolidayStore
import de.luma.calendar.i18n.*
import de.luma.calendar.integrations.*
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "en-rGB")
class Round2I18nTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private fun localized(tag: String): Context = context.createConfigurationContext(Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag(tag)) })

    @Test fun hebrewAndIndonesianResourcesAreFoundUnderTheLegacyFolders() {
        assertEquals("היום", localized("he").getString(R.string.text_heute_1ab33))
        assertEquals("Hari ini", localized("id").getString(R.string.text_heute_1ab33))
        assertEquals("היום", localized(AppLocale.resolve(AppLanguage.HEBREW, Locale.GERMANY).toLanguageTag()).text("Heute"))
    }

    @Test fun monthTitlesUseTheStandaloneMonthAndLocaleOrder() {
        val day = LocalDate.of(2026, 11, 30)
        val russian = day.format(Formats.monthTitle(Locale.forLanguageTag("ru")))
        assertTrue(russian, russian.contains("ноябрь") && !russian.contains("ноября"))
        assertTrue(day.format(Formats.monthTitle(Locale.forLanguageTag("pl"))).contains("listopad"))
        assertTrue(day.format(Formats.monthTitle(Locale.JAPANESE)).startsWith("2026"))
        assertEquals("Montag, 30. November", day.format(Formats.dayTitle(Locale.GERMAN)))
        assertEquals("30.11.", day.format(Formats.numericDay(Locale.GERMAN)))
    }

    @Test fun timesFollowTheDeviceClockSetting() {
        val resolver = context.contentResolver
        Settings.System.putString(resolver, Settings.System.TIME_12_24, "12")
        val twelve = LocalTime.of(13, 5).format(Formats.time(context, Locale.US))
        assertTrue(twelve, twelve.startsWith("1:05") && twelve.contains("PM"))
        assertFalse(Formats.is24Hour(context))
        Settings.System.putString(resolver, Settings.System.TIME_12_24, "24")
        assertEquals("13:05", LocalTime.of(13, 5).format(Formats.time(context, Locale.US)))
        assertEquals("09:00", Formats.timeText(context, Locale.GERMAN, "09:00"))
        assertEquals("kaputt", Formats.timeText(context, Locale.GERMAN, "kaputt"))
        assertEquals("h:mm a 'b'", Formats.supported("h:mm B 'b'"))
    }

    @Test fun countTextsUseTheLanguagePluralRules() {
        val german = localized("de")
        assertEquals("1 Termin", german.plural("%1\$s Termine", 1))
        assertEquals("2 Termine", german.plural("%1\$s Termine", 2))
        val russian = localized("ru")
        assertEquals(listOf("1 событие", "3 события", "5 событий", "21 событие"), listOf(1, 3, 5, 21).map { russian.plural("%1\$s Termine", it) })
        assertEquals("Reminder 1 day before", context.plural("Erinnerung %1\$s Tage vorher", 1))
        assertEquals("Add 2 events, 1 template?", context.text("%1\$s hinzufügen?", context.counts("%1\$s Termine" to 2, "%1\$s Aufgaben" to 0, "%1\$s Vorlagen" to 1)))
        assertEquals("0 events", context.counts("%1\$s Termine" to 0, "%1\$s Aufgaben" to 0))
        AppLanguage.entries.filter { it != AppLanguage.SYSTEM }.forEach { language ->
            val texts = localized(language.tag)
            LocalizedText.plurals.forEach { (source, _) -> listOf(0, 1, 2, 5, 11, 22, 100).forEach { count ->
                val text = texts.plural(source, count)
                assertTrue("${language.tag} $source $count: $text", text.contains(count.toString()) && !text.contains("%"))
            } }
        }
    }

    @Test fun holidayErrorsAndUntitledImportsAreLocalized() {
        assertEquals("The provider has no holidays for this year.", context.userError(HolidayStore.NO_YEAR))
        val ics = "BEGIN:VCALENDAR\r\nVERSION:2.0\r\nBEGIN:VEVENT\r\nUID:x@example\r\nDTSTART;VALUE=DATE:20261010\r\nDTEND;VALUE=DATE:20261011\r\nEND:VEVENT\r\nEND:VCALENDAR\r\n"
        val store = HolidayStore(context) { error("offline") }
        store.importCalendarIcs(ics, LocalDate.of(2026, 1, 1), untitled = "Untitled")
        assertEquals("Untitled", store.read().holidays.single().name)
        store.removeImport()
    }

    @Test fun schoolHolidayNamesFollowTheAppLanguage() {
        val names = """[{"language":"DE","text":"Herbstferien"},{"language":"EN","text":"Autumn break"},{"language":"FR","text":"Vacances d'automne"}]"""
        val choice = SchoolHolidays.choices("""[{"code":"FR-A","name":$names}]""").single()
        assertEquals("Vacances d'automne", choice.label(Locale.FRENCH))
        assertEquals("Herbstferien", choice.label(Locale.GERMAN))
        assertEquals("Autumn break", choice.label(Locale.ITALIAN))
        val rows = JSONArray().put(org.json.JSONObject().put("id", "8d3a7b6c-1d2e-4f50-9a1b-2c3d4e5f6a7b").put("type", "School").put("startDate", "2026-10-26").put("endDate", "2026-10-30").put("name", JSONArray(names)))
        val period = SchoolHolidays.parse(rows.toString(), "FR", "FR-A", "", 2026).single()
        assertEquals("Vacances d'automne", period.event(Locale.FRENCH).title)
        assertEquals("Herbstferien", period.event(Locale.GERMAN).title)
        assertEquals("Autumn break", period.event(Locale.ENGLISH).title)
    }

    @Test fun weatherHonoursExpiresAndRevalidatesWithIfModifiedSince() {
        val fixture = """{"properties":{"timeseries":[{"time":"2026-10-11T07:00:00Z","data":{"instant":{"details":{"air_temperature":18.0}}}}]}}"""
        val point = WeatherPoint(48.2, 16.37); val date = LocalDate.parse("2026-10-11")
        val calls = mutableListOf<String?>()
        var next = HttpResult(200, fixture, Instant.now().minusSeconds(1), "Sun, 11 Oct 2026 06:00:00 GMT")
        val store = WeatherStore(context) { _: String, since: String? -> calls += since; next }
        store.clear()
        assertEquals(18.0, store.fetch(point, date, "Europe/Vienna").maximum, 0.001)
        next = HttpResult(304, null, Instant.now().plusSeconds(3600), null)
        assertEquals(18.0, store.fetch(point, date, "Europe/Vienna").maximum, 0.001)
        assertEquals(18.0, store.fetch(point, date, "Europe/Vienna").maximum, 0.001)
        assertEquals(listOf(null, "Sun, 11 Oct 2026 06:00:00 GMT"), calls)
        store.clear()
    }
}

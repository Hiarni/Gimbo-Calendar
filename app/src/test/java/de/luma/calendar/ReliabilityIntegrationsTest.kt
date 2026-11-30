package de.luma.calendar

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import de.luma.calendar.data.*
import de.luma.calendar.i18n.*
import de.luma.calendar.integrations.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ReliabilityIntegrationsTest {
    private lateinit var context: Context
    @Before fun setup() { context = ApplicationProvider.getApplicationContext() }
    private val place = """[{"display_name":"Paris, France","lat":"48.8566","lon":"2.3522"}]"""
    @Test fun placeSearchAcceptsEveryAppLanguageAndKeepsLengthCheck() = runBlocking {
        val urls = mutableListOf<String>()
        for (language in listOf("fr", "ja", "iw", "in", "zh", "nb")) PlaceSearch(context) { url -> urls += url; place }.search("Paris $language", language)
        assertEquals(listOf("fr", "ja", "he", "id", "zh", "nb"), urls.map { it.substringAfter("accept-language=").substringBefore('&') })
        assertEquals("en", PlaceSearch.language("x y")); assertEquals("en", PlaceSearch.language("")); assertEquals("pt", PlaceSearch.language("pt-BR"))
        assertThrows(IllegalArgumentException::class.java) { runBlocking { PlaceSearch(context) { place }.search("x", "fr") } }; Unit
    }
    @Test fun corruptPlaceCacheIsDiscardedAndFetchedAgain() = runBlocking {
        File(context.filesDir, "places").mkdirs()
        File(context.filesDir, "places/" + UUID.nameUUIDFromBytes("de/Graz".toByteArray()) + ".json").writeText("{not json")
        var requests = 0
        val result = PlaceSearch(context) { requests++; place }.search("Graz", "de")
        assertEquals(1, requests); assertEquals("Paris, France", result.single().name)
        assertEquals(result, PlaceSearch(context) { error("must use repaired cache") }.search("Graz", "de"))
    }
    @Test fun hebrewIndonesianAndAllAppLanguagesAreRecognised() {
        assertEquals(AppLanguage.HEBREW, AppLanguage.fromTag("he")); assertEquals(AppLanguage.HEBREW, AppLanguage.fromTag("iw-IL"))
        assertEquals(AppLanguage.INDONESIAN, AppLanguage.fromTag("id-ID")); assertEquals(AppLanguage.INDONESIAN, AppLanguage.fromTag("in"))
        AppLanguage.entries.forEach { assertEquals(it, AppLanguage.fromTag(it.tag)) }
    }
    @Test fun systemRegionIsKeptWhenTheLanguageMatches() {
        assertEquals(Locale.forLanguageTag("de-AT"), AppLocale.resolve(AppLanguage.SYSTEM, Locale.forLanguageTag("de-AT")))
        assertEquals(Locale.forLanguageTag("en-GB"), AppLocale.resolve(AppLanguage.SYSTEM, Locale.forLanguageTag("en-GB")))
        assertEquals(Locale.forLanguageTag("de-CH"), AppLocale.resolve(AppLanguage.GERMAN, Locale.forLanguageTag("de-CH")))
        assertEquals(Locale.forLanguageTag("fr"), AppLocale.resolve(AppLanguage.FRENCH, Locale.forLanguageTag("de-AT")))
        assertEquals(Locale.ENGLISH, AppLocale.resolve(AppLanguage.SYSTEM, Locale.forLanguageTag("is-IS")))
        assertEquals(Locale.forLanguageTag("zh-Hant"), AppLocale.resolve(AppLanguage.SYSTEM, Locale.forLanguageTag("zh-TW")))
    }
    @Test @Config(qualifiers = "de-rAT") fun austrianSystemLocaleKeepsItsRegion() {
        assertEquals("AT", AppLocale.locale(context).country); assertEquals("Kalender", AppLocale.wrap(context).text("Kalender"))
    }
    @Test fun liveNagerNamesGetGermanNamesByCountryAndDate() {
        fun row(date: String, name: String, country: String) = """{"date":"$date","name":"$name","countryCode":"$country","nationalHoliday":true,"subdivisionCodes":null,"holidayTypes":["Public"]}"""
        val at = HolidayStore.parseApiV4("[" + listOf(row("2026-05-01", "National Holiday", "AT"), row("2026-10-26", "National Holiday", "AT"), row("2026-12-25", "Christmas Day", "AT"), row("2026-12-26", "St. Stephen's Day", "AT")).joinToString(",") + "]", "AT", 2026)
        assertEquals(listOf("Staatsfeiertag", "Nationalfeiertag", "Christtag", "Stefanitag"), at.map { it.localName })
        val de = HolidayStore.parseApiV4("[" + listOf(row("2026-03-08", "International Women's Day", "DE"), row("2026-09-20", "World Children's Day", "DE"), row("2026-11-18", "Repentance and Prayer Day", "DE"), row("2026-12-25", "Christmas Day", "DE"), row("2026-12-26", "St. Stephen's Day", "DE")).joinToString(",") + "]", "DE", 2026)
        assertEquals(listOf("Internationaler Frauentag", "Weltkindertag", "Buß- und Bettag", "1. Weihnachtsfeiertag", "2. Weihnachtsfeiertag"), de.map { it.localName })
    }
    @Test fun schoolHolidaysWithoutRegionAskForARegionInsteadOfMixingStates() {
        val period = """{"id":"00000000-0000-0000-0000-00000000000%s","type":"School","startDate":"2026-07-01","endDate":"2026-08-10","nationwide":%s,"name":[{"language":"DE","text":"Sommerferien"}]}"""
        val mixed = "[" + period.format(1, false) + "," + period.format(2, false) + "]"
        val error = assertThrows(IllegalArgumentException::class.java) { SchoolHolidays(context) { mixed }.fetch("DE", "", "", 2026) }
        assertEquals("Please choose a region. School holidays differ by region.", context.userError(error.message))
        SchoolHolidays(context) { "[" + period.format(3, true) + "]" }.fetch("LU", "", "", 2026)
        SchoolHolidays(context) { mixed }.fetch("DE", "DE-BY", "", 2026)
    }
    @Test fun transportErrorsBecomeTranslatedLoadErrors() {
        val error = assertThrows(IllegalStateException::class.java) { IntegrationHttp.download("https://gimbo-calendar.invalid/x") }
        assertNotEquals(context.userError("internal"), context.userError(error.message))
        assertTrue(LocalizedText.resources.containsKey("Region wählen"))
    }
    @Test fun locationFallsBackToFusedAndGpsProviders() {
        assertEquals(listOf("network"), WeatherStore.providers(29, false))
        assertEquals(listOf("network", "gps"), WeatherStore.providers(29, true))
        assertEquals(listOf("network", "fused", "gps"), WeatherStore.providers(31, false))
    }
}

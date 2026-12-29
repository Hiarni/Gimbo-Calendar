package de.luma.calendar

import android.app.Application
import android.telephony.TelephonyManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import de.luma.calendar.data.*
import de.luma.calendar.i18n.*
import de.luma.calendar.integrations.*
import de.luma.calendar.model.*
import de.luma.calendar.ui.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*
import java.time.LocalDate
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "de-rDE-w411dp-h1200dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DeviceCountryTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val context: Application = ApplicationProvider.getApplicationContext()
    private val phone get() = Shadows.shadowOf(context.getSystemService(TelephonyManager::class.java))
    private val zone = TimeZone.getDefault()
    private var state by mutableStateOf(CalendarState())
    private var loads = 0
    @Before fun neutral() { TimeZone.setDefault(TimeZone.getTimeZone("UTC")); phone.setSimCountryIso(""); phone.setNetworkCountryIso("") }
    @After fun restore() = TimeZone.setDefault(zone)

    @Test fun simBeatsNetworkZoneAndLanguageRegion() {
        assertEquals("DE", DeviceCountry.find(context))
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Vienna")); assertEquals("AT", DeviceCountry.find(context))
        phone.setNetworkCountryIso("it"); assertEquals("IT", DeviceCountry.find(context))
        phone.setSimCountryIso("ch"); assertEquals("CH", DeviceCountry.find(context))
        val fresh = SettingsStore(context).read(); assertEquals("CH", fresh.holidayCountry); assertEquals("CH", fresh.schoolCountry)
        SettingsStore(context).write(fresh.copy(holidayCountry = "AT")); assertEquals("AT", SettingsStore(context).read().holidayCountry)
        assertNull(DeviceCountry.first({ null }, { "" }, { "001" }, { "ZZ" }, { error("none") }))
    }
    @Test fun appLanguageWithoutRegionStillFindsTheSystemRegion() {
        context.getSystemService(android.app.LocaleManager::class.java).applicationLocales = android.os.LocaleList.forLanguageTags("de")
        assertEquals("DE", DeviceCountry.find(context))
    }
    @Test fun takingTheSameCountryKeepsRegionsAndANewOneClearsThem() {
        val before = AppSettings(holidayCountry = "DE", holidayRegion = "DE-BY", schoolCountry = "DE", schoolRegion = "DE-BY", schoolGroup = "X")
        assertEquals(before, before.withCountry("DE"))
        val after = before.withCountry("AT")
        assertEquals(listOf("AT", "", "AT", "", ""), listOf(after.holidayCountry, after.holidayRegion, after.schoolCountry, after.schoolRegion, after.schoolGroup))
    }
    @Test fun settingsTakeTheDeviceCountryShowProgressAndOfferRetry() {
        phone.setSimCountryIso("at")
        state = CalendarState(settings = AppSettings(holidayCountry = "DE", schoolCountry = "DE", holidayRegion = "DE-BY"))
        compose.setContent { GimboTheme(state.settings) { Column(Modifier.verticalScroll(rememberScrollState())) { HolidaySettings(state, { state = state.copy(settings = it) }, {}, {}, {}) { loads++ } } } }
        compose.onNodeWithTag("holiday-status").assertDoesNotExist(); compose.onNodeWithTag("holiday-on").performClick(); assertTrue(state.settings.holidays)
        compose.onNodeWithText("Geräteland übernehmen: Österreich").performClick()
        assertEquals("AT", state.settings.holidayCountry); assertEquals("AT", state.settings.schoolCountry); assertEquals("", state.settings.holidayRegion)
        compose.onNodeWithTag("holiday-device").assertDoesNotExist(); compose.onNodeWithText("Österreich").assertExists()
        state = state.copy(holidayLoad = SchoolLoad(busy = true)); compose.onNodeWithText("Feiertage werden geladen …").assertExists()
        state = state.copy(holidayLoad = SchoolLoad(problem = "Keine Verbindung")); compose.onNodeWithTag("holiday-retry").performClick(); assertEquals(1, loads)
        val day = LocalDate.now().plusDays(2)
        state = state.copy(holidayLoad = SchoolLoad(), holidays = HolidaySnapshot(listOf(Holiday("a", day, name = "Epiphany", localName = "Heilige Drei Könige", country = "AT"), Holiday("b", day, name = "Other", country = "DE"))))
        compose.onNodeWithText("Heilige Drei Könige").assertExists(); compose.onNodeWithText("Other").assertDoesNotExist()
        compose.onNodeWithTag("holiday-refresh").performClick(); assertEquals(2, loads)
        compose.onNodeWithTag("holiday-country").performClick(); compose.onNodeWithTag("choice-search").performTextInput("türk"); compose.onNodeWithTag("choice-TR").performClick()
        assertEquals("TR", state.settings.holidayCountry); assertEquals("AT", state.settings.schoolCountry)
    }
    private fun api(country: String, year: Int, name: String) = """[{"date":"$year-01-01","name":"$name","countryCode":"$country","nationalHoliday":true,"subdivisionCodes":null,"holidayTypes":["Public"]}]"""
    @Test fun oldHolidaysAreDueAgainAndUnknownCountriesSayWhy() {
        val store = HolidayStore(context) { api("TR", it.takeLast(4).toInt(), "Eid al-Fitr First Day (Tentative Date)") }
        assertEquals(listOf(2026, 2027), store.due("TR", 2026)); store.fetch("TR", 2026)
        assertEquals(listOf(2027), store.due("TR", 2026)); assertEquals("Zuckerfest, 1. Tag (voraussichtlich)", store.read().holidays.single().localName)
        store.fetch("TR", 2027); assertTrue(store.due("TR", 2026).isEmpty())
        assertEquals(listOf(2026, 2027), store.due("TR", 2026, System.currentTimeMillis() + 31L * 86_400_000))
        assertEquals(HolidayStore.NO_COUNTRY, assertThrows(IllegalArgumentException::class.java) { store.fetch("IN", 2026) }.message)
        assertEquals(205, HolidayStore.COUNTRIES.size); assertTrue(HolidayStore.COUNTRIES.all { it.matches(Regex("[A-Z]{2}")) })
    }
    @Test fun storedEnglishNamesTurnGermanWithoutLoadingAgain() {
        val stored = HolidayStore.encode(listOf(Holiday("a", LocalDate.of(2026, 7, 14), name = "Bastille Day", country = "FR"), Holiday("b", LocalDate.of(2026, 7, 15), name = "Bastille Day", imported = true)))
        assertEquals(listOf("Französischer Nationalfeiertag", "Bastille Day"), HolidayStore.decode(stored).map { it.localName })
        assertEquals("Staatsfeiertag", HolidayNames.german("National Holiday", "AT", "05-01")); assertEquals("Nationalfeiertag", HolidayNames.german("National Holiday", "AT", "10-26"))
        assertEquals("Allerheiligen", HolidayNames.german("All Saints’ Day", "SK", "11-01")); assertEquals("Local Fest", HolidayNames.german("Local Fest", "XX", "01-01"))
    }
    @Test fun countryWithOnlySchoolGroupsAsksForTheGroupAndThenLoads() {
        val name = """[{"language":"DE","text":"Belgien"}]"""; val asked = mutableListOf<String>()
        val school = SchoolHolidays(context) { url -> asked += url; when {
            "Countries" in url -> """[{"isoCode":"BE","name":$name}]"""; "Subdivisions" in url -> "[]"; "Groups" in url -> """[{"code":"BE-DE","name":$name}]"""
            else -> url.substringAfter("validFrom=").take(4).let { """[{"id":"${java.util.UUID.randomUUID()}","type":"School","startDate":"$it-07-01","endDate":"$it-08-31","nationwide":false,"name":$name}]""" }
        } }
        val settings = AppSettings(schoolHolidays = true, schoolCountry = "BE")
        assertEquals(SchoolResult.GROUP_NEEDED, school.ensure(settings, 2026)); assertTrue(school.read(settings).groupNeeded(settings)); assertTrue(asked.none { "SchoolHolidays" in it })
        val chosen = settings.copy(schoolGroup = "BE-DE")
        assertEquals(SchoolResult.READY, school.ensure(chosen, 2026)); assertEquals(2, school.read(chosen).events(chosen, java.util.Locale.GERMAN).size)
    }
}

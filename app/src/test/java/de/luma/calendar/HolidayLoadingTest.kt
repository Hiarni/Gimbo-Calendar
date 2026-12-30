package de.luma.calendar

import android.app.Application
import android.os.LocaleList
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import de.luma.calendar.data.HolidayStore
import de.luma.calendar.i18n.Texts
import de.luma.calendar.integrations.*
import de.luma.calendar.model.*
import de.luma.calendar.ui.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*
import org.robolectric.shadows.ShadowBuild
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = CalendarApplication::class, qualifiers = "de-rDE")
class HolidayLoadingTest {
    private val context: CalendarApplication = ApplicationProvider.getApplicationContext()

    @Test fun returningToACountryWhileItLoadsKeepsProgressAndTheError() = runBlocking {
        context.scope.cancel(); context.deviceConnections.close()
        val gate = CountDownLatch(1); val turkey = AtomicInteger()
        val model = CalendarViewModel(context)
        withTimeout(30_000) { model.state.first { it.holidaysLoaded } }
        CalendarViewModel::class.java.getDeclaredField("holidayStore").apply { isAccessible = true }.set(model, HolidayStore(context) { url ->
            val year = url.takeLast(4)
            if ("/TR/" in url) { turkey.incrementAndGet(); gate.await(30, TimeUnit.SECONDS); "<html>" }
            else """[{"date":"$year-01-01","name":"New Year's Day","countryCode":"AT","nationalHoliday":true,"subdivisionCodes":null,"holidayTypes":["Public"]}]"""
        })
        ShadowBuild.setFingerprint("phone")
        fun choose(country: String) = model.settings(model.state.value.settings.copy(holidays = true, holidayCountry = country))
        suspend fun requests(count: Int) = withTimeout(15_000) { while (turkey.get() < count) delay(10) }
        try {
            choose("TR"); requests(1); assertTrue(model.state.value.holidayLoad.busy)
            choose("AT"); withTimeout(15_000) { model.state.first { it.holidays.years("AT").size == 2 && !it.holidayLoad.busy } }
            choose("TR"); requests(2); assertTrue(model.state.value.holidayLoad.busy)
            gate.countDown()
            assertEquals(HolidayStore.FAILED, withTimeout(15_000) { model.state.first { it.holidayLoad.problem != null } }.holidayLoad.problem)
        } finally { gate.countDown() }
    }
}

@Implements(android.app.LocaleManager::class, minSdk = 33)
class SwissPhone { @Implementation fun getSystemLocales(): LocaleList = LocaleList.forLanguageTags("de-CH") }

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "de-rDE-w411dp-h1200dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HolidayDetailsTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val context: Application = ApplicationProvider.getApplicationContext()

    @Config(shadows = [SwissPhone::class]) @Test fun payUsesTheCurrencyOfTheSystemAndNotOfTheAppLanguage() {
        assertEquals("CHF", payCurrency(context).currencyCode); assertEquals("CHF", shiftExportLabels(Texts(context)).currency)
        assertEquals("EUR", shiftExportLabels(Texts(context, "EUR")).currency); assertEquals("CHF", payCurrency(Texts(context, "???")).currencyCode)
    }
    @Test fun aBrokenCurrencyFallsBackToAutomatic() {
        val store = de.luma.calendar.data.SettingsStore(context); val before = store.read(); assertEquals("", before.currency)
        store.write(before.copy(currency = "CHF")); assertEquals("CHF", store.read().currency); store.write(before.copy(currency = "???")); assertEquals("", store.read().currency); store.write(before)
    }
    @Test fun austriaIsSortedLikeAWordInTheSchoolCountries() {
        val name = HolidayChoice("AT", "", "")
        val state = CalendarState(settings = AppSettings(schoolHolidays = true, schoolCountry = "DE"), school = SchoolSnapshot(countries = listOf("PL", "HU", "AT", "NL").map { name.copy(code = it) }))
        compose.setContent { GimboTheme(state.settings) { Column(Modifier.verticalScroll(rememberScrollState())) { SchoolSettings(state, {}) {} } } }
        compose.onNodeWithTag("school-country").performClick()
        fun top(code: String) = compose.onNodeWithTag("choice-$code").getUnclippedBoundsInRoot().top
        assertTrue(top("NL") < top("AT")); assertTrue(top("AT") < top("PL")); assertTrue(top("PL") < top("HU"))
    }
    @Test fun regionsAreAlphabeticalAndKeepTheirPartsBelowThem() {
        val regions = listOf("DE-BB" to "Brandenburg", "DE-BE" to "Berlin", "DE-BY" to "Bayern", "DE-BY-AU" to "Augsburg", "DE-TH" to "Thüringen", "DE-XX" to "Österland", "DE-SN" to "Sachsen").map { (code, name) -> HolidayChoice(code, name, name) }
        assertEquals(listOf("Bayern", "Augsburg", "Berlin", "Brandenburg", "Österland", "Sachsen", "Thüringen"), schoolRegions(regions, java.util.Locale.GERMAN).map { it.de })
    }
    @Test fun automaticLoadingIsOnlyPromisedWhenItIsOn() {
        var state by mutableStateOf(CalendarState(settings = AppSettings(holidays = false, holidayAuto = false)))
        compose.setContent { GimboTheme(state.settings) { Column { HolidaySettings(state, {}, {}, {}, {}) {} } } }
        val hint = "Einschalten, die Feiertage lädt die App von selbst."
        compose.onNodeWithText(hint).assertDoesNotExist()
        state = state.copy(settings = state.settings.copy(holidayAuto = true)); compose.onNodeWithText(hint).assertExists()
    }
    @Test fun liechtensteinHasStephanstag() {
        assertEquals("Stephanstag", HolidayNames.german("St. Stephen's Day", "LI", "12-26")); assertEquals("Stefanitag", HolidayNames.german("St. Stephen's Day", "AT", "12-26"))
        assertEquals("2. Weihnachtsfeiertag", HolidayNames.german("St. Stephen's Day", "DE", "12-26"))
    }
}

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

    private fun loading(answer: (String) -> Unit): CalendarViewModel = runBlocking {
        context.scope.cancel(); context.deviceConnections.close()
        java.io.File(context.filesDir, "holidays").deleteRecursively()
        CalendarViewModel(context).also { model ->
            withTimeout(30_000) { model.state.first { it.holidaysLoaded } }
            CalendarViewModel::class.java.getDeclaredField("holidayStore").apply { isAccessible = true }.set(model, HolidayStore(context) { url ->
                val year = url.takeLast(4); answer(year)
                """[{"date":"$year-01-01","name":"New Year's Day","countryCode":"AT","nationalHoliday":true,"subdivisionCodes":null,"holidayTypes":["Public"]}]"""
            })
        }
    }

    @Test fun reloadingWorksAgainAfterAFailureAndAfterSuccess() = runBlocking {
        val asked = AtomicInteger(); var online = true
        val model = loading { asked.incrementAndGet(); if (!online) throw java.io.IOException("offline") }
        model.settings(model.state.value.settings.copy(holidays = true, holidayAuto = false, holidayCountry = "AT"))
        suspend fun reload(count: Int) { model.loadHolidays(); withTimeout(15_000) { while (asked.get() < count || model.state.value.holidayLoad.busy) delay(10) } }
        reload(2); assertNull(model.state.value.holidayLoad.problem)
        online = false; reload(4); withTimeout(15_000) { model.state.first { it.holidayLoad.problem != null } }
        online = true; reload(6); withTimeout(15_000) { model.state.first { it.holidayLoad.problem == null && !it.holidayLoad.busy } }
        assertEquals(6, asked.get())
    }

    @Test fun aPlanSavedWhileHolidaysLoadStillGetsItsEarlierYears() = runBlocking {
        val gate = CountDownLatch(1); val years = java.util.Collections.synchronizedList(mutableListOf<String>()); val now = java.time.LocalDate.now().year
        val model = loading { year -> years.add(year); if (year == "$now") gate.await(30, TimeUnit.SECONDS) }
        ShadowBuild.setFingerprint("phone")
        try {
            model.settings(model.state.value.settings.copy(holidays = true, holidayCountry = "AT")); withTimeout(15_000) { while (years.isEmpty()) delay(10) }
            model.saveShiftPlan(ShiftPlan(1, "Werk", listOf(ShiftType("F", "Früh", "F", 0xFFF2B33D, "06:00", "14:00")), listOf("F"), "${now - 2}-01-01", pay = ShiftPay(wage = 2000, holiday = 10000)), new = true)
            withTimeout(15_000) { model.state.first { it.shifts.isNotEmpty() && !it.busy } }; gate.countDown()
            withTimeout(15_000) { while (!model.state.value.holidays.years("AT").containsAll(listOf(now - 2, now - 1, now, now + 1))) { Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); delay(10) } }
            assertEquals(4, years.size)
        } finally { gate.countDown(); de.luma.calendar.data.ShiftStore(context).write(emptyList()) }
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

package de.luma.calendar

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import de.luma.calendar.integrations.*
import de.luma.calendar.model.*
import de.luma.calendar.ui.*
import de.luma.calendar.widget.*
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.cancel
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = CalendarApplication::class, qualifiers = "de-w411dp-h891dp")
class HolidayKindsTest {
    @get:Rule val compose = createComposeRule()
    private val day = LocalDate.of(2026, 10, 19)
    private fun imported(days: Long, name: String) = Holiday("import/$name", day, day.plusDays(days), name, imported = true)

    @Test fun importedSchoolBreaksNeverCountAsPaidHolidays() {
        fun paid(holiday: Holiday) = ShiftWork.holidays(listOf(holiday), Locale.GERMAN).size
        assertEquals(0, paid(imported(7, "Betriebsruhe"))); listOf("Herbstferien", "Easter break", "Vacances", "Krokusvakantie", "School holidays", "Easter holidays").forEach { assertEquals(it, 0, paid(imported(2, it))) }
        listOf("Zuckerfest", "Eid Break", "Easter holiday").forEach { assertEquals(it, 2, paid(imported(2, it))) }; assertEquals(4, paid(imported(4, "Opferfest")))
        assertEquals(1, paid(Holiday("DE/1", day, name = "Holiday", country = "DE")))
        listOf(imported(7, "Betriebsruhe"), imported(2, "Herbstferien"), imported(2, "Zuckerfest"), imported(4, "Opferfest")).forEach { assertEquals(it.name, it.public, it.event(Locale.GERMAN).publicHoliday) }
    }
    @Test fun aPublicHolidayCalledNeujahrsferienStaysAPublicHoliday() {
        val holiday = Holiday("api/x", day, name = "New Year Holiday", localName = "Neujahrsferien", country = "RU")
        listOf(Locale.GERMAN, Locale.ENGLISH).forEach { val event = holiday.event(it); assertTrue(holiday.public && event.publicHoliday); assertFalse(event.schoolBreak) }
    }
    @Test fun aRenamedDeviceEventKeepsItsOwnCountdown() {
        fun device(id: Long, date: LocalDate) = Event(id = id, title = "Training", start = "${date}T18:00", end = "${date}T19:00", calendarId = -7)
        val options = WidgetSettings(countdownEvent = -20, countdownCalendar = -7, countdownTitle = "Arzt", countdownDate = "2027-01-20")
        assertEquals(LocalDate.of(2027, 1, 20), CalendarWidgets.countdownTarget(options, listOf(device(-10, LocalDate.of(2027, 1, 2)), device(-20, LocalDate.of(2027, 1, 20))), emptyList(), LocalDate.of(2027, 1, 1))?.second)
    }
    @Test fun aSecondLinkWaitsUntilTheErrorOfTheFirstWasSeen() {
        val app = ApplicationProvider.getApplicationContext<CalendarApplication>(); val model = CalendarViewModel(app); val feeds = SubscriptionViewModel(app)
        val store = androidx.lifecycle.ViewModelStore()
        val factory = object : androidx.lifecycle.ViewModelProvider.Factory { @Suppress("UNCHECKED_CAST") override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T = feeds as T }
        val owner = object : androidx.lifecycle.ViewModelStoreOwner, androidx.lifecycle.HasDefaultViewModelProviderFactory { override val viewModelStore = store; override val defaultViewModelProviderFactory = factory }
        de.luma.calendar.data.SubscriptionLinks.pending.value = "https://example.org/a.ics"
        compose.setContent { androidx.compose.runtime.CompositionLocalProvider(androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner provides owner) { GimboTheme(AppSettings()) { SubscriptionManager(CalendarState(), model) {} } } }
        compose.onNodeWithTag("subscription-link").assertTextContains("https://example.org/a.ics")
        feeds.adding.value = true; compose.waitForIdle()
        de.luma.calendar.data.SubscriptionLinks.pending.value = "https://example.org/b.ics"; compose.waitForIdle()
        compose.onNodeWithTag("subscription-link").assertTextContains("https://example.org/a.ics")
        feeds.dialogError.value = "Fehler A"; feeds.adding.value = false; compose.waitForIdle()
        compose.onNodeWithText("Fehler A").assertExists(); compose.onNodeWithTag("subscription-link").assertTextContains("https://example.org/a.ics")
        feeds.clearDialog(); compose.waitForIdle()
        compose.onNodeWithTag("subscription-link").assertTextContains("https://example.org/b.ics")
        assertNull(de.luma.calendar.data.SubscriptionLinks.pending.value); model.viewModelScope.cancel(); app.scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
    }
    @Test fun schoolBreaksAreNamedAsSuch() {
        val school = SchoolPeriod("1", day, day.plusDays(7), "Herbst", "Autumn", "DE", "DE-BY", "").event(Locale.GERMAN)
        assertEquals("Schulferien", school.calendarLabel(emptyList()) { it })
        assertEquals("Feiertag", Holiday("DE/1", day, name = "Holiday", country = "DE").event(Locale.GERMAN).calendarLabel(emptyList()) { it })
    }
    @Test fun choosingTheSameCountryOrRegionAgainChangesNothing() {
        val settings = AppSettings(schoolHolidays = true, schoolCountry = "DE", schoolRegion = "DE-BY", schoolGroup = "DE-A"); var saved = 0
        val state = CalendarState(settings = settings, school = SchoolSnapshot(countries = listOf(HolidayChoice("DE", "Deutschland", "Germany"), HolidayChoice("AT", "Österreich", "Austria")), regions = listOf(HolidayChoice("DE-BY", "Bayern", "Bavaria"), HolidayChoice("DE-HE", "Hessen", "Hesse"))))
        compose.setContent { GimboTheme(settings) { androidx.compose.foundation.layout.Column { SchoolSettings(state, { saved++ }) {} } } }
        listOf("school-country" to "DE", "school-region" to "DE-BY").forEach { (field, code) ->
            compose.onNodeWithTag(field).performClick(); compose.onNodeWithTag("choice-$code").performClick(); compose.waitForIdle()
        }
        assertEquals(0, saved)
        compose.onNodeWithTag("school-region").performClick(); compose.onNodeWithTag("choice-DE-HE").performClick(); compose.waitForIdle()
        assertEquals(1, saved)
    }
    @Test fun theNewestFileDecidesAndAStoppedLoadAsksNoFurther() {
        val context = ApplicationProvider.getApplicationContext<CalendarApplication>(); var end = "2027-01-06"; val asked = mutableListOf<String>()
        fun period() = """[{"id":"11111111-2222-3333-4444-555555555555","startDate":"2026-12-23","endDate":"$end","name":[{"language":"DE","text":"Weihnachtsferien"}],"nationwide":false,"type":"School"}]"""
        val store = SchoolHolidays(context) { url -> asked += url; if ("SchoolHolidays" in url) period() else "[]" }
        listOf("DE-BY", "DE-HE", "DE-NW", "DE-BE").forEach { region ->
            val settings = AppSettings(schoolHolidays = true, schoolCountry = "DE", schoolRegion = region); val folder = File(context.filesDir, "school-holidays")
            end = "2027-01-06"; val before = folder.list().orEmpty().toSet(); store.fetch("DE", region, "", 2026)
            folder.listFiles()!!.filter { it.name !in before }.forEach { it.setLastModified(System.currentTimeMillis() - 86_400_000) }
            end = "2027-01-08"; store.fetch("DE", region, "", 2027)
            assertEquals(region, "2027-01-09T00:00", store.read(settings).events(settings, Locale.GERMAN).single().end)
        }
        asked.clear(); store.ensure(AppSettings(schoolHolidays = true, schoolCountry = "AT", schoolRegion = "AT-9"), 2027) { asked.none { "SchoolHolidays" in it } }
        assertEquals(1, asked.count { "SchoolHolidays" in it })
    }
    @Test fun aCountdownFollowsAHolidayIntoTheNextYearAfterALanguageChange() {
        fun christmas(year: Int) = Holiday("DE/$year", LocalDate.of(year, 12, 25), name = "Christmas Day", localName = "Weihnachten", country = "DE").event(Locale.ENGLISH)
        val events = listOf(christmas(2026), christmas(2027))
        val options = WidgetSettings(countdownEvent = events[0].id, countdownTitle = "Weihnachten", countdownDate = "2026-12-25")
        assertEquals("Christmas Day" to LocalDate.of(2027, 12, 25), CalendarWidgets.countdownTarget(options, events, emptyList(), LocalDate.of(2027, 1, 1)))
    }
}

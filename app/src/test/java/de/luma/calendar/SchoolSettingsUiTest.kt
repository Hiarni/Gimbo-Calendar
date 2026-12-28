package de.luma.calendar

import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import de.luma.calendar.integrations.*
import de.luma.calendar.model.AppSettings
import de.luma.calendar.ui.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "de-rDE-w411dp-h891dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SchoolSettingsUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private var state by mutableStateOf(CalendarState(settings = AppSettings(schoolCountry = "CH")))
    private var loads = 0

    @Test fun onlySwitchRegionAndDoneAreNeeded() {
        compose.setContent { GimboTheme(state.settings) { androidx.compose.foundation.layout.Column { SchoolSettings(state, { state = state.copy(settings = it) }) { loads++ } } } }
        compose.onNodeWithTag("school-country").assertDoesNotExist(); compose.onNodeWithTag("school-status").assertDoesNotExist()
        compose.onNodeWithTag("school-on").performClick(); assertTrue(state.settings.schoolHolidays)
        state = state.copy(schoolLoad = SchoolLoad(busy = true)); compose.onNodeWithText("Schulferien werden geladen …").assertExists(); compose.onNodeWithTag("school-refresh").assertDoesNotExist()
        val regions = (1..1989).map { HolidayChoice("CH-$it", "Ort $it", "Place $it") }
        state = state.copy(schoolLoad = SchoolLoad(), school = SchoolSnapshot(regions = regions))
        compose.onNodeWithText("Wähle dein Bundesland, dann erscheinen die Ferien.").assertExists(); compose.onNodeWithTag("school-group").assertDoesNotExist()
        compose.onNodeWithTag("school-region").performClick(); compose.onNodeWithTag("choice-search").performTextInput("ort 1777"); compose.onNodeWithTag("choice-CH-1777").performClick()
        assertEquals("CH-1777", state.settings.schoolRegion); compose.onNodeWithTag("choice-list").assertDoesNotExist(); compose.onNodeWithText("Ort 1777").assertExists()
        val day = LocalDate.now().plusDays(3)
        val periods = listOf(SchoolPeriod("a", day, day.plusDays(7), "Sportferien", "Sports break", "CH", "CH-1777", ""), SchoolPeriod("b", day.minusDays(60), day.minusDays(50), "Vorbei", "Over", "CH", "CH-1777", ""))
        state = state.copy(school = SchoolSnapshot(periods, regions = regions, loadedYears = listOf(2026, 2027)))
        compose.onNodeWithText("Geladen: 2026, 2027", substring = true).assertExists(); compose.onNodeWithText("Sportferien").assertExists(); compose.onNodeWithText("Vorbei").assertDoesNotExist()
        compose.onNodeWithTag("school-refresh").performClick(); assertEquals(1, loads)
        state = state.copy(schoolLoad = SchoolLoad(problem = "Keine Verbindung")); compose.onNodeWithText("Laden hat nicht geklappt: Keine Verbindung").assertExists()
        compose.onNodeWithText("Sportferien").assertExists(); compose.onNodeWithTag("school-retry").performClick(); assertEquals(2, loads)
    }
}

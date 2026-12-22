package de.luma.calendar

import android.app.Application
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import de.luma.calendar.model.*
import de.luma.calendar.ui.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*
import java.time.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "de-rDE")
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AuditRound11UiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun aDuplicatedBirthdayKeepsCategoryAndBirthYear() {
        val event = Event(id = 0, title = "Oma", start = "2026-03-12T00:00", end = "2026-03-13T00:00", allDay = true, zone = ZoneId.systemDefault().id,
            category = Category.BIRTHDAY, birthYear = 1940, calendarId = Category.FAMILY.defaultCalendarId)
        var saved: Event? = null
        compose.setContent { androidx.compose.runtime.CompositionLocalProvider(LocalCalendars provides UserCalendar.defaults()) { EventEditor(event, false, {}) { saved = it } } }
        compose.onNodeWithText("Speichern").performSemanticsAction(SemanticsActions.OnClick) { it() }
        compose.waitForIdle()
        assertEquals(Category.BIRTHDAY, saved!!.category)
        assertEquals(1940, saved!!.birthYear)
    }
}

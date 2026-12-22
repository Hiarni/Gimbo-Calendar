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
class AuditRound12UiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun aTimedBuiltInTemplateLeavesTheUtcZoneOfAnAllDayCopy() {
        val before = java.util.TimeZone.getDefault()
        java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("Europe/Berlin"))
        try {
            val event = Event(id = 0, title = "Kopie", start = "2026-03-12T00:00", end = "2026-03-13T00:00", allDay = true, zone = ZoneOffset.UTC.id, calendarId = 1)
            var saved: Event? = null
            compose.setContent { androidx.compose.runtime.CompositionLocalProvider(LocalCalendars provides UserCalendar.defaults()) { EventEditor(event, false, {}) { saved = it } } }
            compose.onNodeWithTag("editor-templates").performSemanticsAction(SemanticsActions.OnClick) { it() }
            compose.waitForIdle()
            compose.onNodeWithTag("builtin-template-Arzttermin").performSemanticsAction(SemanticsActions.OnClick) { it() }
            compose.waitForIdle()
            compose.onNodeWithText("Speichern").performSemanticsAction(SemanticsActions.OnClick) { it() }
            compose.waitForIdle()
            assertFalse(saved!!.allDay)
            assertEquals("Europe/Berlin", saved!!.zone)
            assertEquals("2026-03-12T09:00", saved!!.start)
        } finally { java.util.TimeZone.setDefault(before) }
    }
}

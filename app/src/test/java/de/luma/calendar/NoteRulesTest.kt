package de.luma.calendar

import android.app.*
import android.content.*
import androidx.compose.material3.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.test.core.app.ApplicationProvider
import de.luma.calendar.data.*
import de.luma.calendar.integrations.*
import de.luma.calendar.model.*
import de.luma.calendar.reminders.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.Config
import java.time.*
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "de-rDE")
class NoteRulesTest {
    @get:Rule val compose = androidx.compose.ui.test.junit4.createComposeRule()

    @Test fun onlyRealBulletsDisappearWhenANoteBecomesAChecklist() {
        val items = NoteConvert.toChecklist("-5 °C einstellen\n*wichtig*\n- Brot\n* Milch\n•Käse\n[x] Tee\n-", emptyList())
        assertEquals(listOf("-5 °C einstellen", "*wichtig*", "Brot", "Milch", "Käse", "Tee"), items.map { it.text })
        assertEquals(listOf("Tee"), items.filter { it.checked }.map { it.text })
    }

    @Test fun titlesAreSortedLikeInADictionary() {
        val notes = listOf("Zucker", "öl", "Äpfel", "Birne", "Orange").mapIndexed { i, title -> CalendarNote(id = i + 1L, title = title) }
        assertEquals(listOf("Äpfel", "Birne", "öl", "Orange", "Zucker"), NoteOrder.sort(notes, NoteSort.TITLE).map { it.title })
    }

    @Test fun dialogsInsideANoteStayReadable() {
        val seen = mutableListOf<ColorScheme>()
        compose.setContent {
            listOf(darkColorScheme() to 0xFFB9A7FF, lightColorScheme() to 0xFF1E2A44).forEach { (scheme, fill) ->
                MaterialTheme(colorScheme = scheme) { de.luma.calendar.ui.NoteColors(Color(fill)) { seen += MaterialTheme.colorScheme } }
            }
        }
        compose.waitForIdle()
        assertTrue(seen.size >= 2)
        seen.forEach { s -> listOf(s.onSurface, s.onSurfaceVariant, s.primary).forEach {
            assertTrue(androidx.core.graphics.ColorUtils.calculateContrast(it.toArgb(), s.surfaceContainerHigh.toArgb()) >= 4.5)
        } }
    }
}

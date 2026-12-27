package de.luma.calendar

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.core.graphics.ColorUtils
import androidx.test.core.app.ApplicationProvider
import de.luma.calendar.data.SettingsStore
import de.luma.calendar.model.*
import de.luma.calendar.ui.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "de-rDE")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TextInkTest {
    @get:Rule val compose = createComposeRule()
    private val opaque = 0xFF000000.toInt()

    @Test fun automaticTextIsReadableOnEveryPaletteColourEvenWhenFaded() {
        for (page in listOf(0xFF121216, 0xFF000000, 0xFFF8F7FA)) for (color in gimboPalette + listOf(0xFFFFFFFF, 0xFF000000, 0xFF808080, 0xFFE8A33D, 0xFFD32F2F)) for (alpha in listOf(.45f, .85f, .9f, 1f)) {
            val fill = ColorUtils.blendARGB(page.toInt(), color.toInt(), alpha) or opaque
            assertTrue("%08X".format(fill), ColorUtils.calculateContrast(textOnAccent(fill), fill) >= 4.5)
        }
    }
    @Test fun ownColoursStayReadableUnlessSwitchedOff() {
        val inks = TextInks().with(TextArea.ENTRIES, 0xFFFFFFFF)
        for (fill in gimboPalette.map { it.toInt() } + listOf(0xFF777777.toInt(), 0xFF8A8A8A.toInt())) assertTrue("%08X".format(fill), ColorUtils.calculateContrast(inks.on(TextArea.ENTRIES, fill)!!, fill) >= 4.5)
        assertEquals(0xFFFFFFFF.toInt(), inks.on(TextArea.ENTRIES, 0xFF202028.toInt()))
        assertEquals(0xFFFFFFFF.toInt(), inks.copy(readable = false).on(TextArea.ENTRIES, 0xFFFFD66A.toInt()))
        assertNull(inks.on(TextArea.NOTES, opaque))
    }
    @Test fun textColoursSurviveStoringAndIgnoreDamage() {
        val store = SettingsStore(ApplicationProvider.getApplicationContext())
        val inks = TextInks(mapOf(TextArea.DAYS to 0xFF112233, TextArea.NOTES to 0xFFFFFFFF), false)
        store.write(store.read().copy(inks = inks, notesGrid = true, noteSort = NoteSort.COLOR))
        assertEquals(inks, store.read().inks); assertTrue(store.read().notesGrid); assertEquals(NoteSort.COLOR, store.read().noteSort)
        assertEquals(TextInks(mapOf(TextArea.DAYS to 0xFF112233)), TextInks.read("DAYS=ff112233,NOPE=ff000000,NOTES=zz,TASKS=12,HEADER", true))
        store.write(AppSettings())
    }
    @Test fun everyAreaCanBeChangedAndReset() {
        var inks by mutableStateOf(TextInks())
        compose.setContent { MaterialTheme { androidx.compose.foundation.layout.Column { TextInkSettings(inks, TextArea.entries) { inks = it } } } }
        compose.onNodeWithTag("ink-ENTRIES").performClick()
        compose.onNodeWithContentDescription("Farbe #000000").performClick(); compose.waitForIdle()
        assertEquals(0xFF000000, inks[TextArea.ENTRIES])
        compose.onNodeWithTag("ink-all").performScrollTo().performClick(); compose.waitForIdle()
        assertEquals(TextArea.entries.toSet(), inks.colors.keys)
        compose.onNodeWithTag("ink-NOTES").performClick(); compose.onNodeWithTag("ink-auto").performClick(); compose.waitForIdle()
        assertNull(inks[TextArea.NOTES])
        compose.onNodeWithTag("ink-TASKS").performClick(); compose.onNodeWithTag("ink-custom").performScrollTo().performClick()
        compose.onNodeWithTag("colour-hex").performTextReplacement("123456"); compose.onNodeWithText("Übernehmen").performClick(); compose.waitForIdle()
        assertEquals(0xFF123456, inks[TextArea.TASKS])
        compose.onNodeWithTag("ink-reset").performClick(); compose.waitForIdle()
        assertEquals(TextInks(), inks)
    }
}

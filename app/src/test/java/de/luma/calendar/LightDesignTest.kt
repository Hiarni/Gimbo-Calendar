package de.luma.calendar

import androidx.compose.ui.graphics.*
import androidx.core.graphics.ColorUtils
import de.luma.calendar.model.*
import de.luma.calendar.ui.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class LightDesignTest {
    private fun contrast(ink: Color, fill: Color) = ColorUtils.calculateContrast(ink.toArgb(), fill.toArgb())

    @Test fun lightTextIsReadableForEveryAccent() {
        (gimboPalette + listOf(0xFFFFFFFF, 0xFF000000, 0xFF808080)).forEach { accent ->
            val scheme = lumaColorScheme(AppSettings(accent = accent), false)
            listOf(scheme.background, scheme.surfaceContainer, scheme.surfaceContainerHighest).forEach { fill ->
                assertTrue("%08X".format(accent), contrast(scheme.onSurface, fill) >= 7)
                assertTrue("%08X".format(accent), contrast(scheme.onSurfaceVariant, fill) >= 4.5)
            }
            assertTrue("%08X".format(accent), contrast(scheme.primary, scheme.background) >= 4.5)
            assertTrue("%08X".format(accent), contrast(scheme.onPrimary, scheme.primary) >= 4.5)
            assertTrue("%08X".format(accent), contrast(scheme.onPrimaryContainer, scheme.primaryContainer) >= 4.5)
            assertEquals(scheme.primary, scheme.secondary)
        }
    }
    @Test fun lightCardsStandOutFromTheGround() {
        val scheme = lumaColorScheme(AppSettings(), false)
        assertEquals(Color.White, scheme.surfaceContainer)
        assertTrue(contrast(scheme.surfaceContainer, scheme.background) >= 1.12)
        assertTrue(contrast(scheme.outlineVariant, scheme.surfaceContainer) >= 1.4)
    }
    @Test fun darkColoursStayAsTheyWere() {
        val scheme = lumaColorScheme(AppSettings(), true)
        assertEquals(Color(0xFF121216), scheme.background)
        assertEquals(Color(0xFFF4F4FA), scheme.onSurface)
        assertNotEquals(scheme.primary, scheme.secondary)
    }
}

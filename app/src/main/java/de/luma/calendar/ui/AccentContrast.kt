package de.luma.calendar.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import de.luma.calendar.model.TextArea
import de.luma.calendar.model.TextInks

val LocalTextInks = compositionLocalOf { TextInks() }

internal fun readableAccent(accent: Int, background: Int): Int {
    if (ColorUtils.calculateContrast(accent, background) >= 4.5) return accent
    val target = textOnAccent(background)
    for (step in 1..100) {
        val value = ColorUtils.blendARGB(accent, target, step / 100f) or 0xFF000000.toInt()
        if (ColorUtils.calculateContrast(value, background) >= 4.5) return value
    }
    return target
}
internal fun textOnAccent(accent: Int): Int = if (ColorUtils.calculateContrast(android.graphics.Color.BLACK, accent) >=
    ColorUtils.calculateContrast(android.graphics.Color.WHITE, accent)) android.graphics.Color.BLACK else android.graphics.Color.WHITE

internal fun TextInks.on(area: TextArea, background: Int): Int? = this[area]?.toInt()?.let { if (readable) readableAccent(it, background or 0xFF000000.toInt()) else it }

@Composable internal fun textInk(area: TextArea, background: Color): Color? = LocalTextInks.current.on(area, background.toArgb())?.let(::Color)

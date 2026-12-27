package de.luma.calendar.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import de.luma.calendar.i18n.*
import de.luma.calendar.widget.*

@Composable internal fun WidgetTiles(onWidget: (WidgetKind) -> Unit) {
    val t = texts()
    TileGrid(WidgetKind.entries) { kind, modifier ->
        Column(modifier.clip(RoundedCornerShape(18.dp)).clickable(role = Role.Button, onClickLabel = t("Widget hinzufügen")) { onWidget(kind) }.testTag("widget-add-${kind.name}").padding(6.dp)) {
            Box(Modifier.fillMaxWidth().height(132.dp).clip(RoundedCornerShape(14.dp)).background(Brush.linearGradient(listOf(Color(0xFF6F93AD), Color(0xFF3B4A63)))).padding(10.dp), Alignment.Center) {
                Image(painterResource(kind.preview), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            }
            Text(t(kind.label), Modifier.padding(top = 8.dp, start = 2.dp), style = MaterialTheme.typography.titleSmall)
            Text(t(kind.detail), Modifier.padding(start = 2.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable internal fun <T> TileGrid(values: List<T>, tile: @Composable (T, Modifier) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = (maxWidth / 150.dp).toInt().coerceIn(2, 4)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            values.chunked(columns).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { tile(it, Modifier.weight(1f)) }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable internal fun WidgetSketch(zones: WidgetZones, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val line = scheme.onSurfaceVariant.copy(alpha = .55f); val soft = scheme.onSurfaceVariant.copy(alpha = .28f); val accent = scheme.primary
    val cards = listOf(Color(0xFFF1B27A), Color(0xFF9FD3B4), Color(0xFF9CC7E8), Color(0xFFC3B2F5))
    Canvas(modifier) {
        val gap = 4.dp.toPx()
        fun bar(x: Float, y: Float, w: Float, h: Float, color: Color) = drawRoundRect(color, androidx.compose.ui.geometry.Offset(x, y), androidx.compose.ui.geometry.Size(w.coerceAtLeast(1f), h.coerceAtLeast(1f)), androidx.compose.ui.geometry.CornerRadius(minOf(w, h, gap) / 2))
        fun part(part: WidgetPart, x: Float, y: Float, w: Float, h: Float) {
            when (part) {
                WidgetPart.MONTH -> { val rows = 4; val cw = w / 7; val rh = h / rows; for (r in 0 until rows) for (c in 0..6) bar(x + c * cw + cw * .18f, y + r * rh + rh * .2f, cw * .64f, rh * .6f, if (r == 1 && c == 3) accent else if ((r * 7 + c) % 5 == 0) line else soft) }
                WidgetPart.WEEK -> { val cw = w / 7; for (c in 0..6) bar(x + c * cw + cw * .12f, y, cw * .76f, h, if (c == 2) accent else soft) }
                WidgetPart.NOTES -> { val count = (h / 13.dp.toPx()).toInt().coerceIn(1, 4); val rh = h / count; for (i in 0 until count) bar(x, y + i * rh, w, rh - gap * .7f, cards[i]) }
                else -> { val count = (h / 9.dp.toPx()).toInt().coerceIn(1, 6); val rh = h / count; val dot = minOf(rh * .55f, 6.dp.toPx()); for (i in 0 until count) {
                    val middle = y + i * rh + rh / 2
                    if (part == WidgetPart.TASKS) drawCircle(accent, dot / 2, androidx.compose.ui.geometry.Offset(x + dot / 2, middle), style = androidx.compose.ui.graphics.drawscope.Stroke(1.2.dp.toPx())) else bar(x, middle - rh * .35f, 2.dp.toPx(), rh * .7f, accent)
                    bar(x + dot + gap, middle - 1.5.dp.toPx(), (w - dot - gap) * (if (i % 2 == 0) .9f else .65f), 3.dp.toPx(), line)
                } }
            }
        }
        fun column(parts: List<WidgetPart>, x: Float, y: Float, w: Float, h: Float) {
            if (parts.isEmpty()) return
            val total = parts.sumOf { if (it == WidgetPart.MONTH) 1.4 else if (it == WidgetPart.WEEK) .7 else 1.0 }.toFloat(); var top = y
            parts.forEach { val share = h * (if (it == WidgetPart.MONTH) 1.4f else if (it == WidgetPart.WEEK) .7f else 1f) / total; part(it, x, top, w, share - gap); top += share }
        }
        val sideWidth = if (zones.side.isEmpty()) 0f else size.width * .36f
        val main = size.width - if (sideWidth > 0) sideWidth + gap * 2 else 0f
        val lower = zones.left.isNotEmpty() || zones.right.isNotEmpty()
        val upper = if (zones.top.isEmpty()) 0f else if (lower) size.height * .55f else size.height
        column(zones.top, 0f, 0f, main, upper)
        if (lower) { val half = if (zones.right.isEmpty() || zones.left.isEmpty()) main else (main - gap * 2) / 2; column(zones.left, 0f, upper + if (upper > 0) gap else 0f, half, size.height - upper - gap); column(zones.right, if (zones.left.isEmpty()) 0f else half + gap * 2, upper + if (upper > 0) gap else 0f, half, size.height - upper - gap) }
        column(zones.side, main + gap * 2, 0f, sideWidth, size.height)
    }
}

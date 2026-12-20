package de.luma.calendar.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.luma.calendar.i18n.Formats
import de.luma.calendar.i18n.Texts
import de.luma.calendar.i18n.texts
import de.luma.calendar.model.PartnerDay
import de.luma.calendar.model.PartnerView
import java.time.LocalDate

@Immutable class PartnerDraw(val view: PartnerView, val labels: Map<String, TextLayoutResult>, val ring: Color, val surface: Int)

@Composable fun rememberPartnerDraw(view: PartnerView?): PartnerDraw? {
    val measurer = rememberTextMeasurer(8)
    val ring = MaterialTheme.colorScheme.tertiary
    val surface = MaterialTheme.colorScheme.surface.toArgb()
    return remember(view, measurer, ring, surface) {
        view?.let { v ->
            val style = TextStyle(fontSize = 7.5.sp, lineHeight = 8.sp, fontWeight = FontWeight.Bold)
            PartnerDraw(v, v.plan.types.map { it.short }.distinct().associateWith { measurer.measure(it, style, maxLines = 1) }, ring, surface)
        }
    }
}

fun Modifier.partnerMark(draw: PartnerDraw?, day: LocalDate, faded: Boolean): Modifier {
    val mark = draw?.view?.get(day) ?: return this
    val alpha = if (faded) .45f else 1f
    return drawBehind {
        if (mark.together) {
            val stroke = 1.5.dp.toPx()
            drawRoundRect(draw.ring.copy(alpha = .9f * alpha), Offset(stroke / 2, stroke / 2), Size(size.width - stroke, size.height - stroke), CornerRadius(12.dp.toPx()), style = Stroke(stroke))
        }
        val type = mark.type ?: return@drawBehind
        val inset = 6.dp.toPx(); val thick = 2.5.dp.toPx()
        drawRoundRect(Color(type.color).copy(alpha = alpha), Offset(inset, size.height - thick - 1.dp.toPx()), Size((size.width - 2 * inset).coerceAtLeast(thick), thick), CornerRadius(thick / 2))
        val label = draw.labels[type.short] ?: return@drawBehind
        if (label.size.width <= (size.width - 28.dp.toPx()) / 2 - 3.dp.toPx()) drawText(label, Color(readableAccent(type.color.toInt(), draw.surface)).copy(alpha = alpha), Offset(3.dp.toPx(), 3.dp.toPx()))
    }
}

fun partnerText(t: Texts, view: PartnerView, mark: PartnerDay): String =
    listOfNotNull(mark.type?.let { "${view.plan.name}: ${it.name}" }, if (mark.together) t("Gemeinsam frei") else null).joinToString(" · ")

@Composable fun PartnerStrip(view: PartnerView?, day: LocalDate) {
    val mark = view?.get(day) ?: return
    val t = texts()
    val color = mark.type?.let { Color(it.color) } ?: MaterialTheme.colorScheme.tertiary.copy(alpha = .6f)
    Box(Modifier.fillMaxWidth().padding(horizontal = 3.dp, vertical = 1.5.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(color)
        .semantics { contentDescription = partnerText(t, view, mark) }.testTag("week-partner-$day"))
}

@Composable fun PartnerDayLine(view: PartnerView?, day: LocalDate, modifier: Modifier = Modifier) {
    val mark = view?.get(day) ?: return
    val t = texts()
    val color = mark.type?.let { Color(it.color) } ?: MaterialTheme.colorScheme.tertiary
    val type = mark.type
    val times = if (type?.start != null && type.end != null && !type.off) " " + Formats.timeText(t.context, t.locale, type.start) + "–" + Formats.timeText(t.context, t.locale, type.end) else ""
    val text = listOfNotNull(type?.let { "${view.plan.name}: ${it.name}$times" }, if (mark.together) t("Gemeinsam frei") else null).joinToString(" · ")
    Row(modifier.fillMaxWidth().padding(vertical = 6.dp).semantics(mergeDescendants = true) {}.testTag("day-partner-$day"), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(width = 4.dp, height = 18.dp).background(color, RoundedCornerShape(2.dp)))
        Text(text, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

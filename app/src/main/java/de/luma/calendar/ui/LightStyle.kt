package de.luma.calendar.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.*

@Composable internal fun lightTheme() = MaterialTheme.colorScheme.background.luminance() > .5f

@Composable internal fun cardBorder(): BorderStroke? = if (lightTheme()) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null

@Composable internal fun cardFill() = if (lightTheme()) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.surfaceVariant

internal fun Modifier.dayTile(fill: Color, line: Color, width: Dp, radius: Dp) = drawBehind {
    drawRoundRect(fill, cornerRadius = CornerRadius(radius.toPx()))
    val stroke = width.toPx()
    drawRoundRect(line, Offset(stroke / 2, stroke / 2), Size(size.width - stroke, size.height - stroke), CornerRadius(radius.toPx() - stroke / 2), Stroke(stroke))
}

internal fun Modifier.groupEdge(first: Boolean, last: Boolean, border: BorderStroke?) = if (border == null) this else drawWithContent {
    drawContent()
    val line = border.width.toPx(); val radius = 22.dp.toPx(); val over = radius * 2
    clipRect { drawRoundRect(border.brush, Offset(line / 2, if (first) line / 2 else -over), Size(size.width - line, size.height - (if (first) line / 2 else -over) + (if (last) -line / 2 else over)), CornerRadius(radius - line / 2), style = Stroke(line)) }
}

@Composable internal fun ChoiceChip(selected: Boolean, onClick: () -> Unit, label: @Composable () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, leadingIcon: @Composable (() -> Unit)? = null) {
    val scheme = MaterialTheme.colorScheme
    FilterChip(selected, onClick, label, modifier, enabled, leadingIcon, colors = if (lightTheme()) FilterChipDefaults.filterChipColors(containerColor = scheme.surfaceContainer, labelColor = scheme.onSurface,
        selectedContainerColor = scheme.primary, selectedLabelColor = scheme.onPrimary, selectedLeadingIconColor = scheme.onPrimary) else FilterChipDefaults.filterChipColors())
}

@Composable internal fun switchColors(): SegmentedButtonColors {
    val scheme = MaterialTheme.colorScheme
    return if (lightTheme()) SegmentedButtonDefaults.colors(activeContainerColor = scheme.primary, activeContentColor = scheme.onPrimary, activeBorderColor = scheme.outline, inactiveContainerColor = scheme.surfaceContainer, inactiveBorderColor = scheme.outline) else SegmentedButtonDefaults.colors()
}

@Composable internal fun pageField(): TextFieldColors {
    val scheme = MaterialTheme.colorScheme
    return if (lightTheme()) OutlinedTextFieldDefaults.colors(focusedContainerColor = scheme.surfaceContainer, unfocusedContainerColor = scheme.surfaceContainer) else OutlinedTextFieldDefaults.colors()
}

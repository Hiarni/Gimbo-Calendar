package de.luma.calendar.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.*

@Composable internal fun LimitText(most: Float, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    if (density.fontScale <= most) content()
    else CompositionLocalProvider(LocalDensity provides Density(density.density, most), content = content)
}

@Composable internal fun textRoom(scaled: Boolean = true): Float {
    val density = LocalDensity.current
    return with(density) { LocalWindowInfo.current.containerSize.width.toDp().value } / if (scaled) density.fontScale.coerceAtLeast(1f) else 1f
}

@Composable internal fun <T> SwitchRow(values: List<T>, selected: T, label: (T) -> String, modifier: Modifier = Modifier, tag: (T) -> String, onSelect: (T) -> Unit) {
    val colors = switchColors(); val shape = RoundedCornerShape(50); val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 0.sp)
    BoxWithConstraints(modifier.height(40.dp).clip(shape).background(colors.inactiveContainerColor).border(1.dp, colors.inactiveBorderColor, shape)) {
        val labels = values.map(label)
        val room = constraints.maxWidth / values.size - with(LocalDensity.current) { 8.dp.toPx() }
        val widest = remember(labels, style, LocalDensity.current) { labels.maxOf { measurer.measure(it, style, maxLines = 1, softWrap = false).size.width } }
        val size = style.fontSize * (room / widest).coerceIn(.6f, 1f)
        Row(Modifier.fillMaxSize().selectableGroup()) {
            values.forEachIndexed { index, value ->
                if (index > 0) Box(Modifier.width(1.dp).fillMaxHeight().background(colors.inactiveBorderColor))
                Box(Modifier.weight(1f).fillMaxHeight().background(if (value == selected) colors.activeContainerColor else Color.Transparent)
                    .selectable(value == selected, role = Role.RadioButton) { onSelect(value) }.testTag(tag(value)), Alignment.Center) {
                    Text(labels[index], style = style, fontSize = size, color = if (value == selected) colors.activeContentColor else colors.inactiveContentColor, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

@Composable internal fun RailEntry(selected: Boolean, label: String, tag: String, low: Boolean, hint: String? = null, onClick: () -> Unit, icon: @Composable () -> Unit) {
    val spoken = Modifier.testTag(tag).semantics { hint?.let { contentDescription = "$label · $it" } }
    if (!low) { NavigationRailItem(selected, onClick, icon, spoken, label = { Text(label, maxLines = 1, softWrap = false) }); return }
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().height(46.dp).selectable(selected, role = Role.Tab, onClick = onClick).then(spoken), Arrangement.Center, Alignment.CenterHorizontally) {
        CompositionLocalProvider(LocalContentColor provides if (selected) scheme.onSecondaryContainer else scheme.onSurfaceVariant) {
            Box(Modifier.size(48.dp, 26.dp).background(if (selected) scheme.secondaryContainer else Color.Transparent, RoundedCornerShape(50)), Alignment.Center) { Box(Modifier.size(20.dp).clearAndSetSemantics { }, propagateMinConstraints = true) { icon() } }
            Text(label, fontSize = 11.sp, lineHeight = 14.sp, maxLines = 1, softWrap = false)
        }
    }
}

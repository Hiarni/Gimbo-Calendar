package de.luma.calendar.widget

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import de.luma.calendar.i18n.*
import de.luma.calendar.model.NoteOrder
import de.luma.calendar.ui.*

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun WidgetButtons(buttons: List<WidgetButton>, scroll: suspend (Float) -> Float = { 0f }, change: (List<WidgetButton>) -> Unit) {
    val t = texts()
    val places = remember { mutableStateMapOf<Any, Rect>() }
    var top by remember { mutableFloatStateOf(0f) }
    var visible by remember { mutableStateOf(-1e9f..1e9f) }
    var local by remember { mutableStateOf<List<WidgetButton>?>(null) }
    val shown = local ?: buttons
    val fresh by rememberUpdatedState(shown); val apply by rememberUpdatedState(change); val move by rememberUpdatedState(scroll)
    val scope = rememberCoroutineScope(); val step = with(androidx.compose.ui.platform.LocalDensity.current) { 10.dp.toPx() }
    val order = remember { DragOrder(scope, true, step, { fresh.mapNotNull { key -> places[key]?.let { DragSlot(key, it.translate(0f, top)) } } }, { visible }, { move(it) }, { }) }
    order.onMove = { from, to -> local = NoteOrder.move(fresh, from as WidgetButton, to as WidgetButton) }
    order.onDrop = { local?.let { apply(it) }; local = null }
    fun shift(button: WidgetButton, by: Int): Boolean { val target = fresh.getOrNull(fresh.indexOf(button) + by) ?: return false; apply(NoteOrder.move(fresh, button, target)); return true }
    if (shown.isEmpty()) Text(t("Noch keine Knöpfe. Wähle unten, was in der Kopfzeile stehen soll."), style = MaterialTheme.typography.bodySmall)
    Column(Modifier.onGloballyPositioned {
        val start = it.positionInRoot().y; val seen = it.boundsInRoot()
        top = start
        visible = (if (seen.top <= start + 1f) -1e9f else seen.top)..(if (seen.bottom >= start + it.size.height - 1f) 1e9f else seen.bottom)
    }) {
        shown.forEach { button -> key(button) {
            Surface(Modifier.onPlaced { places[button] = Rect(it.positionInParent(), it.size.toSize()) }.dragged(order, button).padding(vertical = 3.dp).fillMaxWidth().testTag("button-${button.name}"), shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest) {
                Row(Modifier.dragOnHold(order, button).semantics(mergeDescendants = true) { customActions = listOf(CustomAccessibilityAction(t("Nach oben")) { shift(button, -1) }, CustomAccessibilityAction(t("Nach unten")) { shift(button, 1) }) }.heightIn(min = 50.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(48.dp).dragHandle(order, button).testTag("button-drag-${button.name}"), contentAlignment = Alignment.Center) { Icon(Icons.Drag, t("Verschieben"), Modifier.size(22.dp)) }
                    Icon(painterResource(button.icon), null, Modifier.size(22.dp))
                    Text(t(button.label), Modifier.weight(1f).padding(start = 12.dp), style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    IconButton({ change(buttons - button) }, Modifier.testTag("button-remove-${button.name}")) { Icon(Icons.Close, t("Entfernen") + ": " + t(button.label), Modifier.size(20.dp)) }
                }
            }
        } }
    }
    val rest = WidgetButton.entries - buttons.toSet()
    if (rest.isNotEmpty()) {
        Text(t("Weitere hinzufügen"), style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { rest.forEach { button ->
            AssistChip({ change(buttons + button) }, { Text(t(button.label)) }, Modifier.testTag("button-add-${button.name}"), leadingIcon = { Icon(painterResource(button.icon), null, Modifier.size(18.dp)) })
        } }
    }
    Text(t("Jeder Knopf öffnet direkt sein Ziel. Ist das Widget zu schmal für alle, entfallen die letzten."), style = MaterialTheme.typography.bodySmall)
}

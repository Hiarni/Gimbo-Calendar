package de.luma.calendar.widget

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import de.luma.calendar.i18n.*
import de.luma.calendar.model.NoteOrder
import de.luma.calendar.ui.*

internal enum class WidgetZone(val label: String) { TOP("Oben, volle Breite"), LEFT("Unten links"), RIGHT("Unten rechts"), SIDE("Rechte Seite, volle Höhe"), OFF("Ausgeblendet") }

internal object WidgetBoard {
    fun flat(zones: WidgetZones): List<String> = listOf(WidgetZone.TOP to zones.top, WidgetZone.LEFT to zones.left, WidgetZone.RIGHT to zones.right, WidgetZone.SIDE to zones.side, WidgetZone.OFF to WidgetPart.entries - zones.all.toSet())
        .flatMap { (zone, parts) -> listOf(zone.name) + parts.map { it.name } }
    fun zones(flat: List<String>, moved: WidgetPart?): WidgetZones? {
        val places = mutableMapOf<WidgetZone, MutableList<WidgetPart>>(); var zone = WidgetZone.TOP
        flat.forEach { key -> WidgetZone.entries.firstOrNull { it.name == key }?.let { zone = it } ?: places.getOrPut(zone) { mutableListOf() }.add(WidgetPart.valueOf(key)) }
        val shown = moved != null && places[WidgetZone.OFF]?.contains(moved) != true
        fun of(zone: WidgetZone) = places[zone].orEmpty().filter { !(shown && moved!!.calendar && it.calendar && it != moved) }
        return WidgetZones(of(WidgetZone.TOP), of(WidgetZone.LEFT), of(WidgetZone.RIGHT), of(WidgetZone.SIDE)).takeIf { it.all.isNotEmpty() }
    }
    fun place(zones: WidgetZones, part: WidgetPart, target: WidgetZone): WidgetZones? {
        val rest = flat(zones) - part.name
        val next = WidgetZone.entries.getOrNull(target.ordinal + 1)?.let { rest.indexOf(it.name) } ?: rest.size
        return zones(rest.take(next) + part.name + rest.drop(next), part)
    }
}

@Composable internal fun WidgetBoard(zones: WidgetZones, scroll: suspend (Float) -> Float = { 0f }, change: (WidgetZones) -> Unit) {
    val t = texts()
    val places = remember { mutableStateMapOf<Any, Rect>() }
    var top by remember { mutableFloatStateOf(0f) }
    var visible by remember { mutableStateOf(-1e9f..1e9f) }
    val move by rememberUpdatedState(scroll)
    var local by remember { mutableStateOf<List<String>?>(null) }
    val flat = local ?: WidgetBoard.flat(zones)
    val fresh by rememberUpdatedState(flat); val current by rememberUpdatedState(zones); val apply by rememberUpdatedState(change)
    val scope = rememberCoroutineScope(); val step = with(androidx.compose.ui.platform.LocalDensity.current) { 10.dp.toPx() }
    val order = remember { DragOrder(scope, true, step, { fresh.mapNotNull { key -> places[key]?.let { DragSlot(key, it.translate(0f, top)) } } }, { visible }, { move(it) }, { }) }
    var moving by remember { mutableStateOf<WidgetPart?>(null) }
    order.accepts = { _, target -> target != WidgetZone.TOP.name }
    order.onMove = { from, to -> moving = WidgetPart.valueOf(from as String); local = NoteOrder.move(fresh, from, to as String) }
    order.onDrop = { local?.let { WidgetBoard.zones(it, moving) }?.let { apply(it) }; local = null }
    fun shift(part: WidgetPart, by: Int): Boolean {
        val list = fresh; val target = list.getOrNull(list.indexOf(part.name) + by)?.takeIf { it != WidgetZone.TOP.name } ?: return false
        WidgetBoard.zones(NoteOrder.move(list, part.name, target), part)?.let { apply(it) }; return true
    }
    Column(Modifier.onGloballyPositioned {
        val start = it.positionInRoot().y; val shown = it.boundsInRoot()
        top = start
        visible = (if (shown.top <= start + 1f) -1e9f else shown.top)..(if (shown.bottom >= start + it.size.height - 1f) 1e9f else shown.bottom)
    }) {
        flat.forEach { key -> key(key) {
            val spot = Modifier.onPlaced { places[key] = Rect(it.positionInParent(), it.size.toSize()) }
            val zone = WidgetZone.entries.firstOrNull { it.name == key }
            if (zone != null) {
                val empty = flat.getOrNull(flat.indexOf(key) + 1).let { next -> next == null || WidgetZone.entries.any { it.name == next } }
                Row(spot.fillMaxWidth().padding(top = 10.dp, bottom = 4.dp).testTag("zone-$key"), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    Text(t(zone.label), Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(if (empty) t("Leer – hierher ziehen") else "", maxLines = 1, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                val part = WidgetPart.valueOf(key)
                var menu by remember { mutableStateOf(false) }
                Surface(spot.dragged(order, key).padding(vertical = 3.dp).fillMaxWidth().testTag("part-$key"), shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest) {
                    Row(Modifier.dragOnHold(order, key).clickable(role = Role.Button) { if (order.key == null) menu = true }.semantics {
                        customActions = listOf(CustomAccessibilityAction(t("Nach oben")) { shift(part, -1) }, CustomAccessibilityAction(t("Nach unten")) { shift(part, 1) })
                    }.heightIn(min = 50.dp).padding(end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(48.dp).dragHandle(order, key).testTag("part-drag-$key"), contentAlignment = Alignment.Center) { Icon(Icons.Drag, t("Verschieben"), Modifier.size(22.dp)) }
                        Text(t(part.label), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        Box {
                            Icon(Icons.Down, t("Bereich wählen"), Modifier.size(20.dp))
                            DropdownMenu(menu, { menu = false }) { WidgetZone.entries.forEach { target ->
                                DropdownMenuItem({ Text(t(target.label)) }, { menu = false; WidgetBoard.place(current, part, target)?.let { apply(it) } }, Modifier.testTag("part-$key-${target.name}"))
                            } }
                        }
                    }
                }
            }
        } }
    }
}

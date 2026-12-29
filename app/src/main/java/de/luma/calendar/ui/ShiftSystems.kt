package de.luma.calendar.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.luma.calendar.i18n.*
import de.luma.calendar.model.*
import java.time.LocalDate

@Composable internal fun ShiftSystemPage(templates: List<ShiftPlan>, today: LocalDate, busy: Boolean, onRename: (Long, String) -> Unit, onRemove: (Long) -> Unit, onBack: () -> Unit, onTemplate: (ShiftPlan) -> Unit, onPreset: (ShiftPresets.Model) -> Unit) {
    val t = texts()
    var naming by rememberSaveable { mutableStateOf<Long?>(null) }
    BackHandler { onBack() }
    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack) { Icon(Icons.Back, t("Zurück")) }
            Text(t("Schichtsystem wählen"), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        LazyColumn(Modifier.align(Alignment.CenterHorizontally).widthIn(max = 720.dp).weight(1f).testTag("shift-systems"), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (templates.isNotEmpty()) {
                item { Text(t("Meine Vorlagen"), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 4.dp)) }
                items(templates, key = { "own-${it.id}" }) { plan ->
                    SystemCard(plan.name, t.plural("%1\$s Tage", plan.cycle.size) + " · " + plan.types.joinToString(", ") { it.name }, plan, "shift-own-${plan.id}", { onTemplate(plan) }) {
                        MoreMenu(plan.name, "shift-own-more-${plan.id}") { run ->
                            MenuEntry(t("Umbenennen"), Icons.Edit, "shift-own-rename", enabled = !busy) { run { naming = plan.id } }
                            MenuLine()
                            MenuEntry(t("Löschen"), Icons.Delete, "shift-own-delete", danger = true, enabled = !busy) { run { onRemove(plan.id) } }
                        }
                    }
                }
                item { Text(t("Fertige Systeme"), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 10.dp)) }
            }
            itemsIndexed(ShiftPresets.models) { index, preset ->
                val sample = remember(preset) { ShiftPresets.plan(1, preset, today, { it }) }
                SystemCard(t(preset.name), t(preset.hint), sample, "shift-preset-$index", { onPreset(preset) })
            }
        }
    }
    templates.firstOrNull { it.id == naming }?.let { plan -> NameDialog(t("Umbenennen"), plan.name, 40, { naming = null }) { onRename(plan.id, it); naming = null } }
}

@Composable private fun SystemCard(name: String, note: String, plan: ShiftPlan, tag: String, onClick: () -> Unit, menu: @Composable () -> Unit = {}) {
    Surface(onClick = onClick, shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainer, border = cardBorder(), modifier = Modifier.fillMaxWidth().testTag(tag)) {
        Row(Modifier.padding(start = 12.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(name, style = MaterialTheme.typography.titleSmall)
                Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(3.dp)) { plan.cycle.take(42).forEach { ShiftCell(plan.type(it), size = 22) } }
            }
            menu()
        }
    }
}

@Composable internal fun NameDialog(title: String, initial: String, most: Int, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    val t = texts()
    var name by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(onDismiss, modifier = Modifier.fieldDialog(), properties = FieldDialog, title = { Text(title) }, text = { OutlinedTextField(name, { name = it.take(most) }, Modifier.fillMaxWidth().testTag("name-field"), label = { Text(t("Name")) }, singleLine = true) },
        confirmButton = { TextButton({ onSave(name.trim()) }, Modifier.testTag("name-save"), enabled = name.isNotBlank()) { Text(t("Speichern")) } }, dismissButton = { TextButton(onDismiss) { Text(t("Abbrechen")) } })
}

@Composable internal fun <T : Any> OrderDialog(items: List<Pair<T, String>>, onDismiss: () -> Unit, onSave: (List<T>) -> Unit) {
    val t = texts()
    var rows by remember { mutableStateOf(items) }
    val list = rememberLazyListState(); val order = rememberDragOrder(list)
    fun place(key: Any) = rows.indexOfFirst { it.first == key }
    order.onMove = { from, to -> rows = moved(rows, place(from), place(to)) }
    AlertDialog(onDismiss, title = { Text(t("Reihenfolge ändern")) }, text = {
        LazyColumn(state = list, verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.testTag("order-list")) {
            items(rows, key = { it.first }) { (key, name) ->
                val index = place(key)
                Surface(Modifier.animateItem(placementSpec = order.glide(key)).dragged(order, key).dragOnHold(order, key).testTag("order-$key").semantics(mergeDescendants = true) {
                    customActions = listOfNotNull(if (index > 0) CustomAccessibilityAction(t("Nach oben")) { rows = moved(rows, index, index - 1); true } else null, if (index < rows.lastIndex) CustomAccessibilityAction(t("Nach unten")) { rows = moved(rows, index, index + 1); true } else null)
                }, shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest) {
                    Row(Modifier.fillMaxWidth().padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Box(Modifier.size(48.dp).dragHandle(order, key), contentAlignment = Alignment.Center) { Icon(Icons.Drag, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
            }
        }
    }, confirmButton = { TextButton({ onSave(rows.map { it.first }) }, Modifier.testTag("order-save"), enabled = rows != items) { Text(t("Übernehmen")) } }, dismissButton = { TextButton(onDismiss) { Text(t("Abbrechen")) } })
}

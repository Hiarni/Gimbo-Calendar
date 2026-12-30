package de.luma.calendar.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlinx.coroutines.launch
import de.luma.calendar.*
import de.luma.calendar.i18n.*
import de.luma.calendar.model.*

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable fun TrashManager(state: CalendarState, model: CalendarViewModel, onBack: () -> Unit) {
    val t = texts()
    val entries by model.trash.collectAsState()
    val days = state.settings.trashDays
    val selection = rememberSelection<Long>()
    val scope = rememberCoroutineScope()
    var removing by rememberSaveable { mutableStateOf(emptyList<Long>()) }
    var choosing by rememberSaveable { mutableStateOf(false) }
    var shorter by rememberSaveable { mutableStateOf<Pair<Int, Int>?>(null) }
    val list = entries.orEmpty()
    fun name(entry: TrashEntry) = entry.title.ifBlank { t(if (entry.kind == TrashKind.NOTE) "Notiz ohne Titel" else "Ohne Titel") }
    fun keep(value: Int) = model.settings(model.state.value.settings.copy(trashDays = value))
    SelectionScope(selection, entries?.map { it.id })
    Column(Modifier.fillMaxSize()) {
        SelectionHead(selection, list.map { it.id }) { Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack) { Icon(Icons.Back, t("Zurück")) }
            Text(t("Papierkorb"), Modifier.weight(1f), fontSize = 24.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (list.isNotEmpty()) TextButton({ removing = list.map { it.id } }, Modifier.testTag("trash-clear"), enabled = !state.busy) { Text(t("Leeren")) }
        } }
        LazyColumn(Modifier.weight(1f).testTag("trash-list"), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item(key = "keep") { Surface({ choosing = true }, Modifier.fillMaxWidth().testTag("trash-days"), enabled = !selection.active, shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainer, border = cardBorder()) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(t("Gelöschtes aufbewahren"), style = MaterialTheme.typography.bodyLarge)
                        Text(trashName(t, days), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                    }
                    Icon(Icons.Down, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } }
            item(key = "hint") { Text((if (days == 0) t("Gelöschtes verschwindet sofort und lässt sich nicht zurückholen.") else trashText(t, days)) + " " + (if (days == 0) "" else t("Bilder und Anhänge darin dürfen zusammen 100 MB groß sein, danach weichen die ältesten.") + " ") + t("Sicherungen enthalten den Papierkorb nicht."), Modifier.padding(horizontal = 8.dp),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            if (entries != null && list.isEmpty()) item(key = "empty") { Text(t("Der Papierkorb ist leer."), Modifier.padding(8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(list, key = { it.id }) { entry ->
                val selected = entry.id in selection
                Surface(Modifier.animateItem(), shape = RoundedCornerShape(18.dp), color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer, border = cardBorder()) {
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).chosen(selected).selectOnHold(selection, entry.id).padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp).heightIn(min = 48.dp).testTag("trash-${entry.id}"), verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (selection.active) { if (selected) Icons.Select else Icons.Circle } else when (entry.kind) { TrashKind.EVENT -> Icons.Calendar; TrashKind.NOTE -> Icons.Notes; TrashKind.TASK -> Icons.TaskBox }, null, Modifier.size(22.dp), tint = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant)
                        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                            Text(name(entry), style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(listOfNotNull(t(entry.kind.label), entry.daysLeft(days)?.let { t.plural("noch %1\$s Tage", it) }).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (!selection.active) {
                            IconButton({ model.restoreTrash(listOf(entry.id)) }, Modifier.testTag("trash-restore-${entry.id}"), enabled = !state.busy) { Icon(Icons.Undo, t("Zurückholen") + ": " + name(entry)) }
                            IconButton({ removing = listOf(entry.id) }, Modifier.testTag("trash-remove-${entry.id}"), enabled = !state.busy) { Icon(Icons.Delete, t("Endgültig löschen") + ": " + name(entry)) }
                        }
                    }
                }
            }
        }
        if (selection.active) SelectionActions(!state.busy, listOf(
            BarAction(t("Zurückholen"), Icons.Undo, "restore") { model.restoreTrash(selection.chosen.toList()); selection.clear() },
            BarAction(t("Endgültig löschen"), Icons.Delete, "delete", danger = true) { removing = selection.chosen.toList() }))
    }
    if (removing.isNotEmpty()) AskDialog(t(if (removing.size == list.size && list.size > 1) "Papierkorb leeren?" else "Endgültig löschen?"), list.singleOrNull { removing.size == 1 && it.id == removing[0] }?.let(::name) ?: t.plural("%1\$s Einträge werden endgültig gelöscht.", removing.size),
        t("Endgültig löschen"), { removing = emptyList() }, !state.busy, "trash-confirm") { model.removeTrash(removing); selection.clear() }
    if (choosing) AlertDialog({ choosing = false }, title = { Text(t("Gelöschtes aufbewahren")) }, text = { Column(Modifier.verticalScroll(rememberScrollState()).selectableGroup()) { Trash.CHOICES.forEach { value ->
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).selectable(value == days, role = Role.RadioButton) { choosing = false; scope.launch { val lost = if (value < days) model.trashExpiring(value) else 0; if (lost > 0) shorter = value to lost else keep(value) } }.heightIn(min = 48.dp).padding(horizontal = 4.dp).testTag("trash-days-$value"), verticalAlignment = Alignment.CenterVertically) {
            RadioButton(value == days, null); Text(trashName(t, value), Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodyLarge)
        } } } }, confirmButton = { TextButton({ choosing = false }) { Text(t("Schließen")) } })
    shorter?.let { (value, lost) -> AskDialog(trashName(t, value) + "?", t.plural("%1\$s Einträge werden endgültig gelöscht.", lost), t("Endgültig löschen"), { shorter = null }, !state.busy, "trash-days-confirm") { keep(value) } }
}

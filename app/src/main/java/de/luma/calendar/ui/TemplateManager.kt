package de.luma.calendar.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.luma.calendar.*
import de.luma.calendar.i18n.*
import de.luma.calendar.model.*

@Composable fun TemplateManager(state: CalendarState, model: CalendarViewModel, onBack: () -> Unit) {
    val t = texts()
    val selection = rememberSelection<Long>(); val ids = state.templates.map { it.id }
    var asking by rememberSaveable { mutableStateOf(false) }
    var naming by rememberSaveable { mutableStateOf<Long?>(null) }
    SelectionScope(selection, if (state.loading) null else ids)
    LaunchedEffect(selection.active) { if (!selection.active) asking = false }
    Column(Modifier.fillMaxSize()) {
        SelectionHead(selection, ids) { Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack) { Icon(Icons.Back, t("Zurück")) }
            Text(t("Vorlagen"), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
        } }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (state.templates.isEmpty()) item { Text(t("Noch keine Vorlagen. Im Termindetail lassen sich Vorlagen speichern."), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(state.templates, key = { it.id }) { template ->
                val marked = template.id in selection
                Surface(Modifier.testTag("template-${template.id}").clip(RoundedCornerShape(18.dp)).selectOnHold(selection, template.id, onOpen = { naming = template.id }).chosen(marked), shape = RoundedCornerShape(18.dp), color = cardFill(), border = if (marked) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else cardBorder()) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(12.dp).background(Color(template.event.presentationColor()), CircleShape))
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(template.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            if (template.event.title != template.name) Text(template.event.title, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (selection.active) Icon(if (marked) Icons.Check else Icons.Circle, null, Modifier.padding(end = 12.dp).size(20.dp), tint = if (marked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                        else MoreMenu(template.name, "template-more-${template.id}") { run ->
                            MenuEntry(t("Umbenennen"), Icons.Edit, "template-rename", enabled = !state.busy) { run { naming = template.id } }
                            MenuEntry(t("Auswählen"), Icons.Select, "template-select") { run { selection.toggle(template.id) } }
                            MenuLine()
                            MenuEntry(t("Löschen"), Icons.Delete, "template-delete", danger = true, enabled = !state.busy) { run { model.deleteTemplates(listOf(template.id)) } }
                        }
                    }
                }
            }
        }
        if (selection.active) SelectionActions(!state.busy, listOf(BarAction(t("Löschen"), Icons.Delete, "delete", danger = true) { if (selection.chosen.size == 1) { model.deleteTemplates(selection.chosen.toList()); selection.clear() } else asking = true }))
    }
    if (asking && selection.active) AskDialog(t("%1\$s löschen?", t.plural("%1\$s Vorlagen", selection.chosen.size)), t("Termine aus diesen Vorlagen bleiben erhalten."), t("Löschen"), { asking = false }, !state.busy) { model.deleteTemplates(selection.chosen.toList()); selection.clear() }
    state.templates.firstOrNull { it.id == naming }?.let { template ->
        var name by rememberSaveable(template.id) { mutableStateOf(template.name) }
        var discard by rememberSaveable(template.id) { mutableStateOf(false) }
        fun leave() { if (name != template.name) discard = true else naming = null }
        AlertDialog(::leave, modifier = Modifier.fieldDialog(), properties = FieldDialog, title = { Text(t("Umbenennen")) }, text = { OutlinedTextField(name, { name = it.take(60) }, Modifier.fillMaxWidth().testTag("template-name"), label = { Text(t("Name")) }, singleLine = true) },
            confirmButton = { TextButton({ model.saveTemplate(template.copy(name = name)); naming = null }, enabled = !state.busy && name.isNotBlank()) { Text(t("Speichern")) } }, dismissButton = { TextButton(::leave) { Text(t("Abbrechen")) } })
        if (discard) DiscardChangesDialog({ discard = false; naming = null }, { discard = false })
    }
}

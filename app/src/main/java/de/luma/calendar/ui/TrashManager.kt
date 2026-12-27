package de.luma.calendar.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import de.luma.calendar.*
import de.luma.calendar.i18n.*
import de.luma.calendar.model.*

@Composable fun TrashManager(state: CalendarState, model: CalendarViewModel, onBack: () -> Unit) {
    val t = texts()
    val entries by model.trash.collectAsState()
    var clearing by rememberSaveable { mutableStateOf(false) }
    var removing by rememberSaveable { mutableStateOf<Long?>(null) }
    fun name(entry: TrashEntry) = entry.title.ifBlank { t(if (entry.kind == TrashKind.NOTE) "Notiz ohne Titel" else "Ohne Titel") }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack) { Icon(Icons.Back, t("Zurück")) }
            Text(t("Papierkorb"), Modifier.weight(1f), fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
            if (!entries.isNullOrEmpty()) TextButton({ clearing = true }, Modifier.testTag("trash-clear"), enabled = !state.busy) { Text(t("Leeren")) }
        }
        Text(t("Entfernte Termine, Notizen und Aufgaben bleiben 30 Tage hier und werden dann endgültig gelöscht. Sicherungen enthalten den Papierkorb nicht."), Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        LazyColumn(Modifier.weight(1f).testTag("trash-list"), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val list = entries.orEmpty()
            if (entries != null && list.isEmpty()) item { Text(t("Der Papierkorb ist leer."), Modifier.padding(8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(list, key = { it.id }) { entry ->
                Surface(Modifier.animateItem(), shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainer, border = cardBorder()) {
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp).testTag("trash-${entry.id}"), verticalAlignment = Alignment.CenterVertically) {
                        Icon(when (entry.kind) { TrashKind.EVENT -> Icons.Calendar; TrashKind.NOTE -> Icons.Notes; TrashKind.TASK -> Icons.Check }, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                            Text(name(entry), style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(t(entry.kind.label) + " · " + t.plural("noch %1\$s Tage", entry.daysLeft()), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton({ model.restoreTrash(entry.id) }, Modifier.testTag("trash-restore-${entry.id}"), enabled = !state.busy) { Icon(Icons.Undo, t("Wiederherstellen") + ": " + name(entry)) }
                        IconButton({ removing = entry.id }, Modifier.testTag("trash-remove-${entry.id}"), enabled = !state.busy) { Icon(Icons.Delete, t("Endgültig löschen") + ": " + name(entry)) }
                    }
                }
            }
        }
    }
    @Composable fun ask(title: String, text: String, dismiss: () -> Unit, confirm: () -> Unit) = AlertDialog(onDismissRequest = dismiss, title = { Text(title) }, text = { Text(text) },
        confirmButton = { TextButton({ confirm(); dismiss() }, Modifier.testTag("trash-confirm"), enabled = !state.busy) { Text(t("Endgültig löschen")) } }, dismissButton = { TextButton(dismiss) { Text(t("Abbrechen")) } })
    if (clearing) ask(t("Papierkorb leeren?"), t.plural("%1\$s Einträge werden endgültig gelöscht.", entries.orEmpty().size), { clearing = false }) { model.clearTrash() }
    entries?.firstOrNull { it.id == removing }?.let { entry -> ask(t("Endgültig löschen?"), name(entry), { removing = null }) { model.removeTrash(entry.id) } }
}

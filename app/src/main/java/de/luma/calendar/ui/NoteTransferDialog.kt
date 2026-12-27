package de.luma.calendar.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import de.luma.calendar.i18n.*
import de.luma.calendar.model.*

@Composable internal fun NoteTransferDialog(note: CalendarNote, busy: Boolean, onDismiss: () -> Unit, onTasks: (List<CalendarTask>, Boolean) -> Unit, onEvent: () -> Unit) {
    val t = texts()
    val targets = remember(note) { NoteTransfer.targets(note) }
    var target by rememberSaveable { mutableStateOf(targets.first()) }
    var archive by rememberSaveable { mutableStateOf(false) }
    val open = NoteTransfer.open(note).size
    AlertDialog(onDismissRequest = onDismiss, title = { Text(t("In Aufgabe oder Termin umwandeln")) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            targets.forEach { value ->
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(target == value, role = Role.RadioButton) { target = value }.testTag("transfer-${value.name}"), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(target == value, null)
                    Text(t(if (value == NoteTarget.TASK && note.items.isNotEmpty()) "Eine Aufgabe mit Unteraufgaben" else value.label) + if (value == NoteTarget.TASKS) " · $open" else "", Modifier.padding(start = 12.dp))
                }
            }
            if (target != NoteTarget.EVENT && !note.archived) Row(Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 48.dp).toggleable(archive, role = Role.Checkbox) { archive = it }.testTag("transfer-archive"), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(archive, null); Text(t("Notiz danach archivieren"), Modifier.padding(start = 12.dp))
            }
            Text(t(if (NoteTransfer.shortened(note, target)) "Der Text ist zu lang und wird gekürzt übernommen. Die Notiz bleibt vollständig erhalten." else "Die Notiz bleibt erhalten."), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }, confirmButton = { TextButton({
        when (target) {
            NoteTarget.TASKS -> onTasks(NoteTransfer.tasks(note), archive)
            NoteTarget.TASK -> onTasks(listOf(NoteTransfer.task(note, t(note.copy(locked = false).untitled))), archive)
            NoteTarget.EVENT -> onEvent()
        }
    }, Modifier.testTag("transfer-confirm"), enabled = !busy) { Text(t("Umwandeln")) } }, dismissButton = { TextButton(onDismiss) { Text(t("Abbrechen")) } })
}

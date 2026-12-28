package de.luma.calendar.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import de.luma.calendar.*
import de.luma.calendar.i18n.*
import de.luma.calendar.model.*
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

@Composable
fun SeriesManager(state: CalendarState, model: CalendarViewModel, onBack: () -> Unit, onEdit: (Event) -> Unit, onManage: (Event) -> Unit) {
    val t = texts()
    var deleting by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<Event?>(null) }
    CompletionEffect(state.editCompletion) { deleting = null }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            IconButton(onBack, enabled = !state.busy) { Icon(Icons.Back, t("Zurück")) }
            Text(t("Deine Serien."), fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
        }
        Text(t("Auch vollständig ausgelassene oder vergangene Serien bleiben hier erreichbar."), Modifier.padding(horizontal = 24.dp, vertical = 8.dp), style = MaterialTheme.typography.bodySmall)
        val subscribed by de.luma.calendar.data.SubscribedCalendars.ids.collectAsState()
        LazyColumn(Modifier.testTag("series-list"), contentPadding = PaddingValues(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val series = ownSeries(state.events, subscribed)
            if (series.isEmpty()) item { Text(t("Noch keine Serien angelegt.")) }
            items(series, key = { it.id }) { event ->
                Surface(shape = RoundedCornerShape(18.dp), color = cardFill(), border = cardBorder()) {
                    Row(Modifier.clickable(enabled = !state.busy, onClickLabel = t("Gesamte Serie bearbeiten")) { onEdit(event) }.testTag("edit-series-${event.id}").padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(event.title, fontWeight = FontWeight.SemiBold)
                            Text(event.calendarDisplayName() + " · " + t.repeatText(event) + (event.until?.let { " · " + t("Bis %1\$s", mediumDate(it, t.locale)) } ?: ""), style = MaterialTheme.typography.bodySmall)
                            Text(t.plural("%1\$s Einzeländerungen", state.exceptions.count { it.eventId == event.id }), style = MaterialTheme.typography.bodySmall)
                        }
                        MoreMenu(event.title, "series-more-${event.id}") { run ->
                            MenuEntry(t("Gesamte Serie bearbeiten"), Icons.Edit, enabled = !state.busy) { run { onEdit(event) } }
                            MenuEntry(t("Einzeländerungen ansehen"), Icons.Agenda, "series-exceptions-${event.id}", enabled = !state.busy) { run { onManage(event) } }
                            MenuLine()
                            MenuEntry(t("Löschen"), Icons.Delete, "series-delete-${event.id}", danger = true, enabled = !state.busy) { run { deleting = event } }
                        }
                    }
                }
            }
        }
    }
    deleting?.let { event -> AskDialog(t("Gesamte Serie löschen?"), "„" + event.title + "“: " + t("Auch alle vergangenen und zukünftigen Wiederholungen verschwinden.") + " " + trashText(t, state.settings.trashDays), t("Löschen"), { deleting = null }, !state.busy) { model.delete(event) } }
}

@Composable
fun SeriesExceptions(parent: Event, changes: List<EventException>, busy: Boolean, onDismiss: () -> Unit, onRestore: (String) -> Unit) {
    val t = texts()
    var restoring by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    val format = Formats.dateTime(t.context, t.locale)
    AlertDialog(onDismissRequest = { if (!busy) onDismiss() }, title = { Text(t("Einzeländerungen") + " · " + parent.title) }, text = {
        LazyColumn(Modifier.heightIn(max = 360.dp).testTag("exceptions-list"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (changes.isEmpty()) item { Text(t("Keine Einzeländerungen. Alle Vorkommen folgen der Serie.")) }
            items(changes, key = { it.originalStart }) { change ->
                Column {
                    Text(LocalDateTime.parse(change.originalStart).format(format), fontWeight = FontWeight.Medium)
                    Text(t(if (change.replacement == null) "Ausgelassen" else "Einzeln geändert"), style = MaterialTheme.typography.bodySmall)
                    change.replacement?.let { event -> Text(event.title + " · " + LocalDateTime.parse(event.start).format(format), style = MaterialTheme.typography.bodySmall) }
                    TextButton({ restoring = change.originalStart }, enabled = !busy, modifier = Modifier.testTag("restore-exception-${change.originalStart}")) { Text(t("Original wiederherstellen")) }
                }
            }
        }
    }, confirmButton = { TextButton(onDismiss, enabled = !busy) { Text(t("Schließen")) } })
    restoring?.let { start -> AlertDialog(onDismissRequest = { if (!busy) restoring = null }, title = { Text(t("Original wiederherstellen?")) },
        text = { Text(t("Die Einzeländerung wird entfernt. Das Vorkommen folgt wieder der ursprünglichen Serie.")) },
        confirmButton = { TextButton({ onRestore(start); restoring = null }, enabled = !busy) { Text(t("Wiederherstellen")) } },
        dismissButton = { TextButton({ restoring = null }, enabled = !busy) { Text(t("Abbrechen")) } }) }
}

internal fun ownSeries(events: List<Event>, subscribed: Set<Long>) = events.filter { it.repeat != Repeat.NONE && it.calendarId !in subscribed }

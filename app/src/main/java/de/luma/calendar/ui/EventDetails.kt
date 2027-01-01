package de.luma.calendar.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.luma.calendar.model.*
import de.luma.calendar.i18n.*
import android.content.Intent
import android.net.Uri
import android.provider.CalendarContract
import androidx.compose.ui.platform.LocalContext
import java.time.ZoneId

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EventDetails(occurrence: Occurrence, busy: Boolean, onDismiss: () -> Unit, onEdit: () -> Unit, onDuplicate: () -> Unit, onDelete: () -> Unit,
    onEditOccurrence: () -> Unit, onSkip: () -> Unit, onRestore: () -> Unit, onManage: () -> Unit, onEditFuture: () -> Unit = {}, onTemplate: (String) -> Unit = {}, sourceEventId: Long? = null, onEditSource: () -> Unit = {}, onDeleteSource: () -> Unit = {}, trashDays: Int = Trash.DAYS, extras: @Composable () -> Unit = {}) {
    val t = texts()
    val locale = t.locale
    val context = LocalContext.current
    var integrationError by remember { mutableStateOf(false) }
    fun open(intent: Intent) { try { context.startActivity(intent) } catch (_: android.content.ActivityNotFoundException) { integrationError = true } }
    var templateDialog by rememberSaveable(occurrence.key) { mutableStateOf(false) }
    var templateName by rememberSaveable(occurrence.key) { mutableStateOf(occurrence.event.title.take(60)) }
    var action by rememberSaveable(occurrence.key) { mutableStateOf<String?>(null) }
    val event = occurrence.event
    val linked = event.calendarId < 0
    val subscribed = event.calendarId in de.luma.calendar.data.SubscribedCalendars.ids.collectAsState().value
    val recurring = occurrence.originalStart != null
    val own = !linked && !subscribed && event.category != Category.HOLIDAY
    var more by rememberSaveable(occurrence.key) { mutableStateOf(false) }
    fun share() { if (!shareEvents(context, listOf(occurrence), t)) integrationError = true }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(event.calendarDisplayName().uppercase(locale), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            Text(occurrence.title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
            Text((if (event.allDay) occurrence.start else occurrence.start.withZoneSameInstant(ZoneId.systemDefault())).format(Formats.fullDate(locale)))
            Text(occurrence.timeLabel(t), color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (event.allDay && occurrence.end.toLocalDate().minusDays(1) > occurrence.start.toLocalDate()) Text(t("Bis %1\$s", occurrence.end.toLocalDate().minusDays(1).format(Formats.mediumDate(locale))))
            if (own) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                fun editing() = if (recurring) listOf(Triple(t("Dieses Vorkommen bearbeiten"), "event-edit-one", onEditOccurrence), Triple(t("Ab diesem Termin bearbeiten"), "event-edit-future", onEditFuture), Triple(t("Gesamte Serie bearbeiten"), "event-edit-all", onEdit)) else emptyList()
                fun deleting() = if (recurring) listOf(Triple(t("Nur diesen Termin löschen"), "event-delete-one", onSkip), Triple(t("Gesamte Serie löschen"), "event-delete-all") { action = "delete" }) else emptyList()
                EventButton(t("Bearbeiten"), Icons.Edit, "event-edit", !busy, choices = editing(), onClick = onEdit)
                EventButton(t("Duplizieren"), Icons.Copy, "event-copy", !busy, onClick = onDuplicate)
                EventButton(t("Teilen"), Icons.Share, "event-share", true) { share() }
                EventButton(t("Löschen"), Icons.Delete, "event-delete", !busy, danger = true, choices = deleting()) { if (trashDays == 0) action = "delete" else onDelete() }
            }
            if (!event.allDay) Text(t("Zeitzone: %1\$s", event.zone), style = MaterialTheme.typography.bodySmall)
            if (event.location.isNotBlank()) Text(t("Ort: %1\$s", event.location))
            de.luma.calendar.integrations.MeetingLinks.read(event.location, event.notes).forEach { link ->
                OutlinedButton({ open(Intent(Intent.ACTION_VIEW, Uri.parse(link))) }, Modifier.fillMaxWidth()) { Text(t("Link öffnen · %1\$s", de.luma.calendar.integrations.MeetingLinks.label(link))) }
            }
            if (event.notes.isNotBlank()) Text(if (event.category == Category.HOLIDAY) t(event.notes) else event.notes)
            if (event.repeat != Repeat.NONE) {
                Text(t.repeatText(event) + (event.until?.let { " · " + t("Bis %1\$s", mediumDate(it, locale)) } ?: ""), color = MaterialTheme.colorScheme.primary)
            }
            if (occurrence.changed) Text(t("Einzeländerung einer Serie"), color = MaterialTheme.colorScheme.primary)
            LocalCategories.current.firstOrNull { it.id == event.categoryId }?.let { Text(t("Kategorie: %1\$s", it.name), style = MaterialTheme.typography.labelLarge) }
            event.reminderOffsets.forEach { minutes -> Text(if (minutes == 0) t("Erinnerung zum Beginn") else if (minutes % 1440 == 0) t.plural("Erinnerung %1\$s Tage vorher", minutes / 1440) else if (minutes % 60 == 0) t.plural("Erinnerung %1\$s Stunden vorher", minutes / 60) else t.plural("Erinnerung %1\$s Minuten vorher", minutes), style = MaterialTheme.typography.bodySmall) }
            if (event.allDay && event.reminderOffsets.isNotEmpty()) Text(t("Ganztags-Erinnerung um %1\$s", Formats.timeText(t.context, locale, event.allDayReminderTime)), style = MaterialTheme.typography.bodySmall)
            if (event.category == Category.HOLIDAY) {
                Text(t(if (event.notes.endsWith("OpenHolidays · ODbL 1.0")) "Diese Schulferien sind schreibgeschützt. Land, Region und Schulgruppe unter „Einstellungen > Feiertage & Ferien“ ändern." else "Dieser Feiertag ist schreibgeschützt. Land und Region ändern oder Feiertage in den Einstellungen ausblenden."), style = MaterialTheme.typography.bodySmall)
                Text(t(if (event.publicHoliday) "Feiertagskalender" else event.holidayLabel), style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onDismiss, Modifier.fillMaxWidth()) { Text(t("Schließen")) }
            } else {
                if (linked) {
                    Text(t("Dieser Termin stammt aus einem verbundenen Gerätekalender. Erinnerungen und Kontosynchronisierung übernimmt der Android-Anbieter."), style = MaterialTheme.typography.bodySmall)
                    if (sourceEventId != null) OutlinedButton({ open(Intent(Intent.ACTION_VIEW, android.content.ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, sourceEventId))) }, Modifier.fillMaxWidth()) { Text(t("In Kalender-App öffnen")) }
                    OutlinedButton(onDuplicate, Modifier.fillMaxWidth(), enabled = !busy) { Text(t("Als lokalen Termin kopieren")) }
                    if (sourceEventId != null) {
                        Text(t("Mit zusätzlicher Schreibfreigabe lassen sich einfache Einzeltermine direkt im Gerätekalender ändern. Serien und Einladungen bleiben in der ursprünglichen App."), style = MaterialTheme.typography.bodySmall)
                        OutlinedButton(onEditSource, Modifier.fillMaxWidth(), enabled = !busy) { Text(t("Im Gerätekalender bearbeiten")) }
                        TextButton(onDeleteSource, enabled = !busy) { Text(t("Im Gerätekalender entfernen")) }
                    }
                } else if (subscribed) {
                    Text(t("Dieser Termin stammt aus einem Kalender-Abo und wird beim Aktualisieren überschrieben."), style = MaterialTheme.typography.bodySmall)
                    Button(onDuplicate, Modifier.fillMaxWidth(), enabled = !busy) { Text(t("Als eigenen Termin kopieren")) }
                }
                if (!own) OutlinedButton({ share() }, Modifier.fillMaxWidth()) { Text(t("Termin teilen")) }
                if (event.location.isNotBlank()) TextButton({ open(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(event.location)))) }, Modifier.fillMaxWidth()) { Text(t("Ort in Karten öffnen")) }
                extras()
                if (integrationError) Text(t("Keine passende App gefunden."), color = MaterialTheme.colorScheme.error)
                if (!linked) {
                    TextButton({ more = !more }, Modifier.fillMaxWidth().testTag("event-more")) { Text(t("Weitere Aktionen")); Spacer(Modifier.width(8.dp)); Icon(if (more) Icons.Up else Icons.Down, null, Modifier.size(18.dp)) }
                    if (more) {
                        if (own) TextButton({ templateDialog = true }, Modifier.fillMaxWidth()) { Text(t("Als Vorlage speichern")) }
                        if (own && recurring) TextButton(onManage, Modifier.fillMaxWidth(), enabled = !busy) { Text(t("Einzeländerungen ansehen")) }
                        if (own && occurrence.changed) TextButton({ action = "restore" }, Modifier.fillMaxWidth(), enabled = !busy) { Text(t("Original wiederherstellen")) }
                        TextButton({ open(Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
                            .putExtra(CalendarContract.Events.TITLE, event.title).putExtra(CalendarContract.Events.DESCRIPTION, event.notes)
                            .putExtra(CalendarContract.Events.EVENT_LOCATION, event.location).putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, event.allDay)
                            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, if (event.allDay) occurrence.start.toLocalDate().atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli() else occurrence.start.toInstant().toEpochMilli())
                            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, if (event.allDay) occurrence.end.toLocalDate().atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli() else occurrence.end.toInstant().toEpochMilli())) }, Modifier.fillMaxWidth()) { Text(t("In Android-Kalender übernehmen")) }
                    }
                }
            }
        }
    }
    if (templateDialog) InputDialog(properties = FieldDialog, onDismissRequest = { templateDialog = false }, title = { Text(t("Als Vorlage speichern")) }, text = { OutlinedTextField(templateName, { templateName = it.take(60) }, label = { Text(t("Name")) }) },
        confirmButton = { TextButton({ onTemplate(templateName); templateDialog = false }, enabled = !busy && templateName.isNotBlank()) { Text(t("Speichern")) } }, dismissButton = { TextButton({ templateDialog = false }) { Text(t("Abbrechen")) } })
    when (action) {
        "restore" -> AlertDialog(onDismissRequest = { if (!busy) action = null }, title = { Text(t("Original wiederherstellen?")) }, text = { Text(t("Die Einzeländerung wird entfernt. Das Vorkommen folgt wieder der ursprünglichen Serie.")) },
            confirmButton = { TextButton(onRestore, enabled = !busy) { Text(t("Wiederherstellen")) } }, dismissButton = { TextButton({ action = null }, enabled = !busy) { Text(t("Abbrechen")) } })
        "delete" -> AskDialog(t(if (recurring) "Gesamte Serie löschen?" else "Termin löschen?"), (if (recurring) t("Auch alle vergangenen und zukünftigen Wiederholungen verschwinden.") + " " else "") + trashText(t, trashDays), t("Löschen"), { action = null }, !busy, onConfirm = onDelete)
    }
}

@Composable private fun RowScope.EventButton(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, tag: String, enabled: Boolean, danger: Boolean = false, choices: List<Triple<String, String, () -> Unit>> = emptyList(), onClick: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val ink = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Box(Modifier.weight(1f)) {
        Surface({ if (choices.isEmpty()) onClick() else menu = true }, Modifier.fillMaxWidth().testTag(tag), enabled, androidx.compose.foundation.shape.RoundedCornerShape(16.dp), MaterialTheme.colorScheme.surfaceContainerHighest, ink) {
            LimitText(1.15f) { Column(Modifier.padding(horizontal = 4.dp, vertical = 12.dp), Arrangement.spacedBy(6.dp), androidx.compose.ui.Alignment.CenterHorizontally) {
                Icon(icon, null)
                Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            } }
        }
        DropdownMenu(menu, { menu = false }) { choices.forEach { (text, name, run) -> DropdownMenuItem({ Text(text) }, { menu = false; run() }, Modifier.testTag(name)) } }
    }
}

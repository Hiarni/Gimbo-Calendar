package de.luma.calendar.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import de.luma.calendar.*
import de.luma.calendar.i18n.*
import de.luma.calendar.integrations.*
import java.time.LocalDate

@Composable internal fun SchoolSettings(state: CalendarState, model: CalendarViewModel) {
    val t = texts(); val context = LocalContext.current; var picker by remember { mutableStateOf<String?>(null) }; var year by rememberSaveable { mutableStateOf(LocalDate.now().year.toString()) }
    val s = state.settings; val school = state.school
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HorizontalDivider(Modifier.padding(vertical = 4.dp))
        SettingHead(t("Schulferien"))
        SettingSwitch(t("Schulferien anzeigen"), s.schoolHolidays) { model.settings(s.copy(schoolHolidays = it)) }
        Text(t("OpenHolidays liefert regionale Ferien. Daten werden nur auf Abruf geladen; Abdeckung und Schulgruppen unterscheiden sich je Land."), style = MaterialTheme.typography.bodySmall)
        OutlinedButton({ picker = "country" }) { Text(t("Land: %1\$s", countryName(s.schoolCountry, t.locale))) }
        OutlinedButton(model::loadSchoolMetadata, enabled = !state.busy) { Text(t("Länder, Regionen und Gruppen laden")) }
        OutlinedButton({ picker = "region" }) { Text(t("Region: %1\$s", school.regions.firstOrNull { it.code == s.schoolRegion }?.label(t.locale) ?: s.schoolRegion.ifBlank { t("Alle Regionen") })) }
        OutlinedButton({ picker = "group" }) { Text(t("Schulgruppe: %1\$s", school.groups.firstOrNull { it.code == s.schoolGroup }?.label(t.locale) ?: s.schoolGroup.ifBlank { t("Alle Gruppen") })) }
        OutlinedTextField(year, { year = it.filter(Char::isDigit).take(4) }, label = { Text(t("Jahr")) })
        OutlinedButton({ model.fetchSchool(year.toInt()) }, enabled = !state.busy && year.toIntOrNull() in 1900..2100) { Text(t("Schulferien laden")) }
        Text(t("Geladene Jahre: %1\$s", school.loadedYears.joinToString().ifBlank { t("Keine") }), style = MaterialTheme.typography.bodySmall)
        if (school.loadedYears.isNotEmpty() && school.events(s.copy(schoolHolidays = true), t.locale).isEmpty()) Text(t("Für diese Auswahl meldet der Anbieter keine Ferien. Die Quelle deckt nicht jede Schule ab."))
        Text(t("Quelle: OpenHolidays · ODbL 1.0"), style = MaterialTheme.typography.bodySmall)
        TextButton({ runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://www.openholidaysapi.org/"))) } }) { Text(t("Quelle und Datenlizenz öffnen")) }
    }
    picker?.let { type ->
        val choices = when (type) { "country" -> school.countries.ifEmpty { listOf("DE", "AT", "CH").map { HolidayChoice(it, countryName(it, java.util.Locale.GERMAN), countryName(it, java.util.Locale.ENGLISH)) } }; "region" -> school.regions; else -> school.groups }
        AlertDialog(onDismissRequest = { picker = null }, title = { Text(t(if (type == "country") "Land wählen" else if (type == "region") "Region wählen" else "Schulgruppe wählen")) }, text = {
            LazyColumn(Modifier.heightIn(max = 320.dp)) {
                if (type != "country") item { TextButton({ model.settings(if (type == "region") s.copy(schoolRegion = "") else s.copy(schoolGroup = "")); picker = null }) { Text(t(if (type == "region") "Alle Regionen" else "Alle Gruppen")) } }
                items(choices, key = { it.code }) { c -> TextButton({ model.settings(when (type) { "country" -> s.copy(schoolCountry = c.code, schoolRegion = "", schoolGroup = ""); "region" -> s.copy(schoolRegion = c.code); else -> s.copy(schoolGroup = c.code) }); picker = null }) { Text((if (type == "country") countryName(c.code, t.locale) else c.label(t.locale)) + " · " + c.code) } }
            }
        }, confirmButton = { TextButton({ picker = null }) { Text(t("Schließen")) } })
    }
}

internal class DataPickers(val saveArchive: () -> Unit, val openArchive: () -> Unit, val saveTasks: () -> Unit, val openTasks: () -> Unit)

@Composable internal fun rememberDataPickers(model: CalendarViewModel?): DataPickers {
    val archive = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri -> uri?.let { model?.exportArchive(it) } }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { model?.prepareArchive(it) } }
    val tasksOut = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/calendar")) { uri -> uri?.let { model?.exportTasks(it) } }
    val tasksIn = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { model?.prepareTasks(it) } }
    return DataPickers({ archive.launch("Gimbo-Kalender-${LocalDate.now()}.zip") }, { restore.launch(arrayOf("application/zip", "application/octet-stream")) },
        { tasksOut.launch("Gimbo-Kalender-Aufgaben.ics") }, { tasksIn.launch(arrayOf("text/calendar", "text/plain", "application/octet-stream")) })
}

@Composable internal fun ArchiveSave(enabled: Boolean, onSave: () -> Unit) {
    val t = texts()
    SettingRow(t("ZIP-Sicherung mit Anhängen speichern"), enabled, t("Alles, auch Bilder und Dateien"), onClick = onSave)
}

@Composable internal fun ArchiveRestore(enabled: Boolean, onOpen: () -> Unit) {
    val t = texts()
    SettingRow(t("ZIP-Sicherung importieren"), enabled, onClick = onOpen)
}

@Composable internal fun TaskTransfer(enabled: Boolean, onOpen: () -> Unit, onSave: () -> Unit) {
    val t = texts()
    SettingHead(t("Aufgaben"))
    SettingRow(t("Aufgaben importieren (.ics)"), enabled, t("Gleicht vorhandene Aufgaben ab, ohne eigene Änderungen zu überschreiben"), onClick = onOpen)
    SettingRow(t("Aufgaben exportieren (.ics)"), enabled, onClick = onSave)
}

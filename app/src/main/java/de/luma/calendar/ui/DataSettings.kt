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

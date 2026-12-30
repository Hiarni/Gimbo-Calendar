package de.luma.calendar.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import de.luma.calendar.CalendarState
import de.luma.calendar.CalendarViewModel
import de.luma.calendar.data.AutoBackupKey
import de.luma.calendar.data.BackupCrypto
import de.luma.calendar.i18n.texts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

internal fun passwordProblem(password: String, repeat: String?): String? = when {
    password.length < BackupCrypto.MIN_PASSWORD -> "Das Passwort braucht mindestens 8 Zeichen."
    password.length > 256 -> "Das Passwort ist zu lang."
    repeat != null && repeat != password -> "Die Passwörter stimmen nicht überein."
    else -> null
}

@Composable
internal fun PasswordDialog(title: String, message: String, confirm: String, repeat: Boolean, busy: Boolean, error: String?, onConfirm: (CharArray) -> Unit, onDismiss: () -> Unit) {
    val t = texts()
    var password by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf<String?>(null) }
    val shown = problem?.let { t(it) } ?: error
    fun submit() {
        problem = if (repeat) passwordProblem(password, again) else if (password.isEmpty()) "Bitte ein Passwort eingeben." else null
        if (problem == null) onConfirm(password.toCharArray())
    }
    InputDialog(properties = FieldDialog, onDismissRequest = { if (!busy) onDismiss() }, title = { Text(title) },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(message, style = MaterialTheme.typography.bodyMedium)
            OutlinedTextField(password, { password = it.take(256); problem = null }, Modifier.fillMaxWidth().testTag("backup-password"), label = { Text(t("Passwort")) }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), isError = shown != null, enabled = !busy)
            if (repeat) OutlinedTextField(again, { again = it.take(256); problem = null }, Modifier.fillMaxWidth().testTag("backup-password-repeat"), label = { Text(t("Passwort wiederholen")) }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), isError = shown != null, enabled = !busy)
            shown?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        } },
        confirmButton = { TextButton(::submit, enabled = !busy && password.isNotEmpty()) { Text(confirm) } },
        dismissButton = { TextButton(onDismiss, enabled = !busy) { Text(t("Abbrechen")) } })
}

@Composable
fun BackupUnlockDialog(state: CalendarState, model: CalendarViewModel) {
    val t = texts()
    if (!state.unlockBackup) return
    PasswordDialog(t("Verschlüsselte Sicherung"), t("Diese Sicherung ist mit einem Passwort geschützt."), t("Entsperren"), repeat = false, busy = state.busy, error = state.unlockError,
        onConfirm = model::unlockImport, onDismiss = model::dismissUnlock)
}

@Composable
fun BackupProtection(state: CalendarState, model: CalendarViewModel, autoBackup: Boolean) {
    val t = texts()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var exportDialog by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<CharArray?>(null) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val password = pending; pending = null
        if (uri != null && password != null) model.exportEncrypted(uri, password)
        else {
            password?.fill(' ')
            if (uri != null) { runCatching { android.provider.DocumentsContract.deleteDocument(context.contentResolver, uri) }; android.widget.Toast.makeText(context, t("Bitte erneut versuchen."), android.widget.Toast.LENGTH_LONG).show() }
        }
    }
    SettingRow(t("Verschlüsselte Sicherung speichern"), enabled = !state.busy && !state.loading && state.error == null, note = t("Alles ohne Bilder und Anhänge, in einer kleinen Datei")) { exportDialog = true }
    if (exportDialog) PasswordDialog(t("Verschlüsselte Sicherung"), t("Ohne dieses Passwort lässt sich die Sicherung nicht wiederherstellen. Es wird nirgends gespeichert."), t("Weiter"), repeat = true, busy = false, error = null,
        onConfirm = { password -> exportDialog = false; pending?.fill(' '); pending = password; save.launch("Gimbo-Kalender-${LocalDate.now()}${BackupCrypto.EXTENSION}") }, onDismiss = { exportDialog = false })
    if (!autoBackup) return
    var revision by remember { mutableIntStateOf(0) }
    val encrypted = remember(revision) { AutoBackupKey.enabled(context) }
    var autoDialog by remember { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }
    var autoError by remember { mutableStateOf<String?>(null) }
    SettingSwitch(t("Automatische Sicherung verschlüsseln"), encrypted) { on ->
        if (on) { autoError = null; autoDialog = true } else { AutoBackupKey.clear(context); revision++ }
    }
    if (encrypted && remember(revision) { runCatching { AutoBackupKey.secret(context)?.wipe() }.isFailure }) Text(t("Der Schlüssel der verschlüsselten Sicherung fehlt. Bitte das Passwort neu setzen."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    Text(t("Das Passwort selbst wird nicht gespeichert. Ein daraus abgeleiteter Schlüssel liegt geschützt im Android-Schlüsselspeicher dieses Geräts, damit die Sicherung ohne Eingabe im Hintergrund läuft. Wiederherstellen geht auf jedem Gerät mit dem Passwort."),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (autoDialog) PasswordDialog(t("Automatische Sicherung verschlüsseln"), t("Ohne dieses Passwort lässt sich die Sicherung nicht wiederherstellen."), t("Verschlüsseln"), repeat = true, busy = working, error = autoError,
        onConfirm = { password -> working = true; scope.launch {
            val result = withContext(Dispatchers.Default) { runCatching { AutoBackupKey.set(context.applicationContext, password) }.also { password.fill(' ') } }
            working = false; revision++
            if (result.isSuccess) autoDialog = false else autoError = t("Der Android-Schlüsselspeicher ist nicht verfügbar.")
        } }, onDismiss = { autoDialog = false })
}

package de.luma.calendar.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import de.luma.calendar.i18n.texts

@Composable
fun PermissionSetupDialog(items: List<String>, onAllow: (List<String>) -> Unit, onLater: () -> Unit) {
    val t = texts()
    AlertDialog(onLater, modifier = Modifier.testTag("permission-setup"), icon = { Icon(Icons.Bell, null) }, title = { Text(t("Kurz einrichten")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(t("Damit Erinnerungen pünktlich ankommen, braucht der Kalender diese Freigaben. Danach fragt er nicht mehr."))
                if ("notifications" in items) Text("• " + t("Benachrichtigungen für Erinnerungen"))
                if ("precise" in items) Text("• " + t("Genaue Alarme für pünktliche Erinnerungen"))
                if ("battery" in items) Text("• " + t("Akku nicht einschränken, damit Erinnerungen auch im Tiefschlaf kommen"))
                Text(t("Gerätekalender, Kontakte und Standort fragt er nur, wenn du die Funktion nutzt."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { Button({ onAllow(items) }, Modifier.testTag("permission-allow")) { Text(t("Erlauben")) } },
        dismissButton = { TextButton(onLater) { Text(t("Später")) } })
}

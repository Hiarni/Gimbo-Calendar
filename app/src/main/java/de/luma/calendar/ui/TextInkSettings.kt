package de.luma.calendar.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.luma.calendar.i18n.*
import de.luma.calendar.model.*
import java.util.Locale

private val inkColors = (listOf(0xFFFFFFFFL, 0xFFE9E7EFL, 0xFFBAC1CAL, 0xFF6B6B78L, 0xFF2A2A33L, 0xFF000000L) + gimboPalette).distinct()

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun TextInkSettings(inks: TextInks, areas: List<TextArea>, onChange: (TextInks) -> Unit) {
    val t = texts()
    var editing by rememberSaveable { mutableStateOf<TextArea?>(null) }
    var custom by rememberSaveable { mutableStateOf<TextArea?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        areas.forEach { area ->
            val color = inks[area]
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button) { editing = area }.heightIn(min = 48.dp).testTag("ink-${area.name}"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(t(area.label), style = MaterialTheme.typography.bodyLarge)
                    Text(color?.let { "#%06X".format(Locale.ROOT, it and 0xFFFFFF) } ?: t("Automatisch"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Surface(Modifier.size(34.dp), shape = CircleShape, color = color?.let(::Color) ?: MaterialTheme.colorScheme.surfaceContainerHighest, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
                    Box(contentAlignment = Alignment.Center) { Text("A", fontWeight = FontWeight.Bold, color = color?.let { Color(textOnAccent(it.toInt())) } ?: MaterialTheme.colorScheme.onSurface) }
                }
            }
        }
    }
    if (inks.colors.isNotEmpty()) {
        SettingSwitch(t("Schrift bei Bedarf aufhellen oder abdunkeln, damit sie lesbar bleibt"), inks.readable, Modifier.testTag("ink-readable")) { onChange(inks.copy(readable = it)) }
        TextButton({ onChange(TextInks()) }, Modifier.testTag("ink-reset")) { Text(t("Alle Schriftfarben zurücksetzen")) }
    }
    editing?.let { area ->
        val current = inks[area]
        AlertDialog({ editing = null }, title = { Text(t(area.label)) }, text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FilterChip(current == null, { onChange(inks.with(area, null)); editing = null }, { Text(t("Automatisch")) }, Modifier.testTag("ink-auto"))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    inkColors.forEach { value ->
                        Surface(onClick = { onChange(inks.with(area, value)) }, shape = CircleShape, color = Color(value),
                            border = BorderStroke(if (value == current) 3.dp else 1.dp, if (value == current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.size(42.dp).semantics { contentDescription = t("Farbe %1\$s", "#%06X".format(Locale.ROOT, value and 0xFFFFFF)); selected = value == current }) {
                            Box(contentAlignment = Alignment.Center) { if (value == current) Icon(Icons.Check, null, tint = Color(textOnAccent(value.toInt()))) }
                        }
                    }
                }
                OutlinedButton({ custom = area; editing = null }, Modifier.fillMaxWidth().testTag("ink-custom")) { Text(t("Eigene Farbe")) }
                if (current != null && areas.size > 1) TextButton({ onChange(areas.fold(inks) { all, one -> all.with(one, current) }); editing = null }, Modifier.testTag("ink-all")) { Text(t("Diese Farbe für alle Bereiche nehmen")) }
            }
        }, confirmButton = { TextButton({ editing = null }) { Text(t("Fertig")) } })
    }
    custom?.let { area -> CustomColorDialog(inks[area] ?: 0xFFFFFFFFL, { custom = null }) { onChange(inks.with(area, it)); custom = null } }
}

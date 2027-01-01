package de.luma.calendar.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.luma.calendar.*
import de.luma.calendar.i18n.*
import de.luma.calendar.integrations.*
import de.luma.calendar.model.*
import java.time.LocalDate

@Composable internal fun SchoolSettings(state: CalendarState, onSettings: (AppSettings) -> Unit, onLoad: () -> Unit) {
    val t = texts(); val context = LocalContext.current
    val today = rememberToday()
    var picker by rememberSaveable { mutableStateOf<String?>(null) }
    val s = state.settings; val school = state.school; val load = state.schoolLoad
    val region = school.regions.firstOrNull { it.code == s.schoolRegion }
    val needsRegion = s.schoolRegion.isEmpty() && school.regions.isNotEmpty()
    val needsGroup = school.groupNeeded(s)
    val periods = remember(school, s.schoolCountry, s.schoolRegion, s.schoolGroup, t.locale) { school.events(s.copy(schoolHolidays = true), t.locale).sortedBy { it.start } }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HorizontalDivider(Modifier.padding(vertical = 4.dp))
        SettingHead(t("Schulferien"))
        SettingSwitch(t("Schulferien anzeigen"), s.schoolHolidays, Modifier.testTag("school-on")) { onSettings(s.copy(schoolHolidays = it)) }
        if (!s.schoolHolidays) { SettingNote(t("Einschalten und Bundesland wählen, den Rest lädt die App von selbst.")); return@Column }
        ChoiceRow(t("Land"), countryName(s.schoolCountry, t.locale), "school-country") { picker = "country" }
        if (school.regions.isNotEmpty()) ChoiceRow(t("Bundesland oder Region"), region?.label(t.locale) ?: s.schoolRegion.ifEmpty { t("Bitte wählen") }, "school-region", needsRegion) { picker = "region" }
        if (school.groups.isNotEmpty()) ChoiceRow(t("Schulgruppe"), school.groups.firstOrNull { it.code == s.schoolGroup }?.label(t.locale) ?: s.schoolGroup.ifEmpty { t(if (needsGroup) "Bitte wählen" else "Alle Gruppen") }, "school-group", needsGroup) { picker = "group" }
        Surface(Modifier.fillMaxWidth().testTag("school-status"), shape = RoundedCornerShape(16.dp), color = if (load.problem != null) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainerHighest) {
            Column(Modifier.padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 10.dp), Arrangement.spacedBy(4.dp)) {
                Row(Modifier.heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(when {
                        load.busy -> t("Schulferien werden geladen …")
                        load.problem != null -> t("Laden hat nicht geklappt: %1\$s", load.problem)
                        needsRegion -> t("Wähle dein Bundesland, dann erscheinen die Ferien.")
                        needsGroup -> t("Wähle deine Schulgruppe, dann erscheinen die Ferien.")
                        school.loadedYears.isEmpty() -> t("Noch nichts geladen.")
                        periods.isEmpty() -> t("Für diese Auswahl meldet der Anbieter keine Ferien. Die Quelle deckt nicht jede Schule ab.")
                        else -> t("Geladen: %1\$s", school.loadedYears.joinToString(", ")) + " · " + t.plural("%1\$s Einträge", periods.size)
                    }, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    if (load.busy) CircularProgressIndicator(Modifier.padding(end = 10.dp).size(22.dp), strokeWidth = 2.5.dp)
                    else if (load.problem == null && !needsRegion && !needsGroup) IconButton(onLoad, Modifier.testTag("school-refresh")) { Icon(Icons.Sync, t("Neu laden"), Modifier.size(20.dp)) }
                }
                if (load.problem != null && !load.busy) FilledTonalButton(onLoad, Modifier.testTag("school-retry")) { Text(t("Nochmal versuchen")) }
                periods.filter { LocalDate.parse(it.end.take(10)) > today }.take(4).forEach { period ->
                    Row(Modifier.padding(end = 8.dp), Arrangement.spacedBy(10.dp)) {
                        Text(period.title, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        val last = LocalDate.parse(period.end.take(10)).minusDays(1).toString()
                        Text(if (last == period.start.take(10)) mediumDate(last, t.locale) else mediumDate(period.start.take(10), t.locale) + " – " + mediumDate(last, t.locale), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        SettingNote(t("OpenHolidays erhält Land, Region und deine IP-Adresse, keine Termine. Geladenes bleibt offline verfügbar."))
        TextButton({ runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://www.openholidaysapi.org/"))) } }) { Text(t("Quelle: OpenHolidays · ODbL 1.0")) }
    }
    when (picker) {
        "country" -> ChoiceDialog(t("Land wählen"), school.countries.ifEmpty { listOf("DE", "AT", "CH").map { HolidayChoice(it, it, it) } }.map { it.code to countryName(it.code, t.locale) }.sortedWith(compareBy(java.text.Collator.getInstance(t.locale)) { it.second }), s.schoolCountry, { picker = null }) { if (it != s.schoolCountry) onSettings(s.copy(schoolCountry = it, schoolRegion = "", schoolGroup = "")) }
        "region" -> ChoiceDialog(t("Region wählen"), schoolRegions(school.regions, t.locale).map { it.code to it.label(t.locale) }, s.schoolRegion, { picker = null }) { if (it != s.schoolRegion) onSettings(s.copy(schoolRegion = it, schoolGroup = "")) }
        "group" -> ChoiceDialog(t("Schulgruppe wählen"), (if (school.regions.isEmpty()) emptyList() else listOf("" to t("Alle Gruppen"))) + school.groups.map { it.code to it.label(t.locale) }, s.schoolGroup, { picker = null }) { onSettings(s.copy(schoolGroup = it)) }
    }
}

internal fun schoolRegions(regions: List<HolidayChoice>, locale: java.util.Locale): List<HolidayChoice> {
    val order = java.text.Collator.getInstance(locale)
    val parents = regions.associateWith { region -> regions.filter { region.code.startsWith(it.code + "-") }.minByOrNull { it.code.length } ?: region }
    return regions.sortedWith(compareBy<HolidayChoice, String>(order) { parents.getValue(it).label(locale) }.thenBy { parents.getValue(it).code }.thenBy { parents.getValue(it) != it }.thenBy(order) { it.label(locale) })
}

@Composable internal fun ChoiceRow(label: String, value: String, tag: String, alert: Boolean = false, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button, onClick = onClick).heightIn(min = 52.dp).padding(vertical = 6.dp).testTag(tag), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            Text(value, style = MaterialTheme.typography.bodyMedium, color = if (alert) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
        }
        Icon(Icons.Down, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable internal fun ChoiceDialog(title: String, choices: List<Pair<String, String>>, chosen: String, onDismiss: () -> Unit, notes: Map<String, String> = emptyMap(), signs: Map<String, String> = emptyMap(), divider: Int = 0, onPick: (String) -> Unit) {
    val t = texts()
    var query by rememberSaveable { mutableStateOf("") }
    val found = remember(choices, query) { val word = query.trim(); choices.filter { word.isEmpty() || it.second.contains(word, true) || it.first.equals(word, true) || signs[it.first].equals(word, true) } }
    InputDialog(onDismiss, properties = FieldDialog, title = { Text(title) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (choices.size > 10) OutlinedTextField(query, { query = it.take(60) }, Modifier.fillMaxWidth().testTag("choice-search"), placeholder = { Text(t("Suche")) }, leadingIcon = { Icon(Icons.Search, null) }, singleLine = true, shape = RoundedCornerShape(16.dp))
            LazyColumn(Modifier.weight(1f, fill = false).heightIn(max = 420.dp).testTag("choice-list"), rememberLazyListState(if (query.isEmpty()) choices.indexOfFirst { it.first == chosen }.takeIf { it >= divider }?.coerceAtLeast(0) ?: 0 else 0)) { itemsIndexed(found, key = { _, choice -> choice.first }) { index, (code, name) ->
                if (divider > 0 && index == divider && query.isBlank()) HorizontalDivider()
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).selectable(code == chosen, role = Role.RadioButton) { onPick(code); onDismiss() }.heightIn(min = 48.dp).padding(horizontal = 4.dp).testTag("choice-$code"), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(code == chosen, null)
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(name, style = MaterialTheme.typography.bodyLarge)
                        notes[code]?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                    signs[code]?.let { Text(it, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    if (choices.count { it.second == name } > 1) Text(code, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } }
            if (found.isEmpty()) Text(t("Keine Treffer."), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }, confirmButton = { TextButton(onDismiss) { Text(t("Abbrechen")) } })
}

package de.luma.calendar.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import de.luma.calendar.*
import de.luma.calendar.i18n.*
import de.luma.calendar.model.*

@OptIn(ExperimentalLayoutApi::class)
@Composable fun CategoryManager(state: CalendarState, model: CalendarViewModel, onBack: () -> Unit) {
    val t = texts()
    var editing by rememberSaveable { mutableStateOf<EventCategory?>(null) }
    var removing by rememberSaveable { mutableStateOf<EventCategory?>(null) }
    fun edit(value: EventCategory) { model.clearFormError(); editing = value }
    CompletionEffect(state.categoryCompletion) { editing = null }
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack) { Icon(Icons.Back, t("Zurück")) }
            Text(t("Kategorien"), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            IconButton({ edit(EventCategory(name = "")) }, enabled = !state.busy && state.categories.size < 100) { Icon(Icons.Add, t("Kategorie hinzufügen")) }
        }
        LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { Text(t("Kategorien ordnen Termine unabhängig vom Kalender. Farben machen Arbeit, Freizeit oder Gesundheit auf einen Blick erkennbar."), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            val suggestions = listOf("Gesundheit", "Reise", "Sport", "Lernen", "Haushalt", "Finanzen", "Freunde", "Hobby", "Kinder", "Ehrenamt").map { t(it) }.filter { name -> state.categories.none { it.name.equals(name, true) } }
            if (suggestions.isNotEmpty() && state.categories.size < 100) item {
                Text(t(if (state.categories.isEmpty()) "Noch keine Kategorien" else "Vorschläge"), style = MaterialTheme.typography.titleMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    suggestions.forEachIndexed { i, label -> AssistChip({ edit(EventCategory(name = label, color = gimboPalette[i % gimboPalette.size])) }, { Text(label) }, leadingIcon = { Box(Modifier.size(10.dp).background(Color(gimboPalette[i % gimboPalette.size]), CircleShape)) }) }
                }
            }
            items(state.categories, key = { it.id }) { category ->
                Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
                    Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(12.dp).background(Color(category.color), CircleShape))
                        Text(category.name, Modifier.weight(1f).padding(start = 12.dp), style = MaterialTheme.typography.titleMedium)
                        TextButton({ edit(category) }, enabled = !state.busy) { Text(t("Bearbeiten")) }
                        IconButton({ removing = category }, enabled = !state.busy) { Icon(Icons.Delete, t("Entfernen")) }
                    }
                }
            }
        }
    }
    editing?.let { initial ->
        var name by rememberSaveable(initial.id) { mutableStateOf(initial.name) }
        var color by rememberSaveable(initial.id) { mutableLongStateOf(initial.color) }
        var discard by rememberSaveable(initial.id) { mutableStateOf(false) }
        val duplicate = state.categories.any { it.id != initial.id && it.name.equals(name.trim(), true) }
        AlertDialog(modifier = Modifier.fieldDialog(), properties = FieldDialog, onDismissRequest = { if (!state.busy) { if (name != initial.name || color != initial.color) discard = true else editing = null } }, title = { Text(t(if (initial.id == 0L) "Kategorie hinzufügen" else "Kategorie bearbeiten")) }, text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                OutlinedTextField(name, { name = it.take(40) }, label = { Text(t("Name")) }, singleLine = true, isError = duplicate)
                if (duplicate) Text(t("Diese Kategorie gibt es bereits."), color = MaterialTheme.colorScheme.error)
                ColorPicker(color, !state.busy) { color = it }
                state.formError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        }, confirmButton = { TextButton({ model.saveCategory(initial.copy(name = name, color = color)) }, enabled = !state.busy && name.isNotBlank() && !duplicate) { Text(t("Speichern")) } }, dismissButton = { TextButton({ if (name != initial.name || color != initial.color) discard = true else editing = null }, enabled = !state.busy) { Text(t("Abbrechen")) } })
        if (discard) AlertDialog(onDismissRequest = { discard = false }, title = { Text(t("Änderungen verwerfen?")) }, text = { Text(t("Deine Eingaben wurden noch nicht gespeichert.")) },
            confirmButton = { TextButton({ discard = false; editing = null }) { Text(t("Verwerfen")) } }, dismissButton = { TextButton({ discard = false }) { Text(t("Weiter bearbeiten")) } })
    }
    removing?.let { value -> AlertDialog(onDismissRequest = { removing = null }, title = { Text(t("Kategorie entfernen?")) }, text = { Text(t("„%1\$s“ wird von Terminen und Vorlagen entfernt. Die Termine bleiben erhalten.", value.name)) },
        confirmButton = { TextButton({ model.removeCategory(value.id); removing = null }, enabled = !state.busy) { Text(t("Entfernen")) } }, dismissButton = { TextButton({ removing = null }) { Text(t("Abbrechen")) } }) }
}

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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import de.luma.calendar.*
import de.luma.calendar.i18n.*
import de.luma.calendar.model.*

internal fun categoryCounts(events: List<Event>, exceptions: List<EventException>): Map<Long?, Int> {
    val changed = exceptions.filter { it.replacement != null }.groupBy({ it.eventId }, { it.replacement!!.categoryId })
    return events.flatMap { event -> changed[event.id].orEmpty().plus(event.categoryId).distinct() }.groupingBy { it }.eachCount()
}

@OptIn(ExperimentalLayoutApi::class)
@Composable fun CategoryManager(state: CalendarState, model: CalendarViewModel, onShow: (Long) -> Unit = {}, onBack: () -> Unit) {
    val t = texts()
    var local by remember { mutableStateOf<List<EventCategory>?>(null) }
    LaunchedEffect(state.categories, state.settings.categoryOrder) { local = null }
    val categories = local ?: state.categories
    val counts = remember(state.events, state.exceptions, state.templates) { categoryCounts(state.events, state.exceptions) to state.templates.groupingBy { it.event.categoryId }.eachCount() }
    val list = rememberLazyListState(); val order = rememberDragOrder(list)
    fun place(id: Any) = categories.indexOfFirst { it.id == id }
    fun keep(items: List<EventCategory>) { local = items; model.settings(model.state.value.settings.copy(categoryOrder = items.map { it.id })) }
    order.accepts = { _, b -> b is Long }
    order.onMove = { a, b -> local = moved(categories, place(a), place(b)) }
    order.onDrop = { local?.let { keep(it) } }
    var merging by rememberSaveable { mutableStateOf<Long?>(null) }
    var suggesting by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf<EventCategory?>(null) }
    val selection = rememberSelection<Long>(); val ids = categories.map { it.id }
    var asking by rememberSaveable { mutableStateOf(false) }
    SelectionScope(selection, if (state.loading) null else ids)
    LaunchedEffect(selection.active) { if (!selection.active) asking = false }
    fun edit(value: EventCategory) { model.clearFormError(); editing = value }
    CompletionEffect(state.categoryCompletion) { editing = null }
    Column(Modifier.fillMaxSize()) {
        SelectionHead(selection, ids) { Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack) { Icon(Icons.Back, t("Zurück")) }
            Text(t("Kategorien"), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            IconButton({ edit(EventCategory(name = "")) }, enabled = !state.busy && state.categories.size < 100) { Icon(Icons.Add, t("Kategorie hinzufügen")) }
        } }
        LazyColumn(Modifier.weight(1f).testTag("category-list"), list, contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { Text(t("Kategorien ordnen Termine unabhängig vom Kalender. Farben machen Arbeit, Freizeit oder Gesundheit auf einen Blick erkennbar."), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(categories, key = { it.id }) { category ->
                val marked = category.id in selection
                val index = place(category.id)
                Surface(Modifier.animateItem(placementSpec = order.glide(category.id)).dragged(order, category.id).testTag("category-${category.id}").clip(RoundedCornerShape(22.dp)).selectOnHold(selection, category.id, onOpen = { if (!state.busy) edit(category) }).chosen(marked)
                    .semantics { if (categories.size > 1 && !selection.active) customActions = listOfNotNull(if (index > 0) CustomAccessibilityAction(t("Nach oben")) { keep(moved(categories, index, index - 1)); true } else null, if (index < categories.lastIndex) CustomAccessibilityAction(t("Nach unten")) { keep(moved(categories, index, index + 1)); true } else null) }, shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surfaceContainer, border = if (marked) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else cardBorder()) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(12.dp).background(Color(category.color), CircleShape))
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(category.name, style = MaterialTheme.typography.titleMedium)
                            Text(listOfNotNull(t.plural("%1\$s Termine", counts.first[category.id] ?: 0), counts.second[category.id]?.let { t.plural("%1\$s Vorlagen", it) }).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (selection.active) Icon(if (marked) Icons.Check else Icons.Circle, null, Modifier.padding(end = 12.dp).size(20.dp), tint = if (marked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                        else {
                        if (categories.size > 1) Box(Modifier.size(40.dp, 44.dp).dragHandle(order, category.id), contentAlignment = Alignment.Center) { Icon(Icons.Drag, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                        MoreMenu(category.name, "category-more-${category.id}") { run ->
                            MenuEntry(t("Bearbeiten"), Icons.Edit, "category-edit", enabled = !state.busy) { run { edit(category) } }
                            MenuEntry(t("Termine anzeigen"), Icons.Search, "category-show", enabled = (counts.first[category.id] ?: 0) > 0) { run { onShow(category.id) } }
                            if (categories.size > 1) MenuEntry(t("Zusammenführen mit …"), Icons.Columns, "category-merge", enabled = !state.busy) { run { merging = category.id } }
                            MenuEntry(t("Auswählen"), Icons.Select, "category-select") { run { selection.toggle(category.id) } }
                            MenuLine()
                            MenuEntry(t("Löschen"), Icons.Delete, "category-delete", danger = true, enabled = !state.busy) { run { model.removeCategories(listOf(category.id)) } }
                        }
                        }
                    }
                }
            }
            val suggestions = listOf("Gesundheit", "Reise", "Sport", "Lernen", "Haushalt", "Finanzen", "Freunde", "Hobby", "Kinder", "Ehrenamt").map { t(it) }.filter { name -> state.categories.none { it.name.equals(name, true) } }
            if (suggestions.isNotEmpty() && state.categories.size < 100) item {
                if (state.categories.isEmpty()) Text(t("Noch keine Kategorien"), style = MaterialTheme.typography.titleMedium)
                else TextButton({ suggesting = !suggesting }, Modifier.testTag("category-suggestions")) { Text(t("Vorschläge")); Icon(if (suggesting) Icons.Up else Icons.Down, null, Modifier.padding(start = 6.dp).size(16.dp)) }
                if (suggesting || state.categories.isEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    suggestions.forEachIndexed { i, label -> AssistChip({ edit(EventCategory(name = label, color = gimboPalette[i % gimboPalette.size])) }, { Text(label) }, leadingIcon = { Box(Modifier.size(10.dp).background(Color(gimboPalette[i % gimboPalette.size]), CircleShape)) }) }
                }
            }
        }
        if (selection.active) SelectionActions(!state.busy, listOf(BarAction(t("Löschen"), Icons.Delete, "delete", danger = true) { if (selection.chosen.size == 1) { model.removeCategories(selection.chosen.toList()); selection.clear() } else asking = true }))
    }
    if (asking && selection.active) AskDialog(t("%1\$s löschen?", t.plural("%1\$s Kategorien", selection.chosen.size)), t("Termine und Vorlagen bleiben erhalten, sie verlieren nur die Kategorie."), t("Löschen"), { asking = false }, !state.busy) { model.removeCategories(selection.chosen.toList()); selection.clear() }
    categories.firstOrNull { it.id == merging }?.let { source ->
        AlertDialog({ merging = null }, title = { Text(t("„%1\$s“ zusammenführen", source.name)) }, text = {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    item { Text(t("Termine und Vorlagen wechseln in die gewählte Kategorie, „%1\$s“ wird danach entfernt.", source.name), Modifier.padding(bottom = 6.dp), style = MaterialTheme.typography.bodyMedium) }
                    items(categories.filter { it.id != source.id }, key = { it.id }) { target ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(!state.busy, role = androidx.compose.ui.semantics.Role.Button) { model.mergeCategories(source.id, target.id); merging = null }.testTag("category-target-${target.id}").heightIn(min = 48.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(12.dp).background(Color(target.color), CircleShape)); Text(target.name, Modifier.padding(start = 12.dp))
                    }
                } }
        }, confirmButton = {}, dismissButton = { TextButton({ merging = null }) { Text(t("Abbrechen")) } })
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
        if (discard) DiscardChangesDialog({ discard = false; editing = null }, { discard = false })
    }
}

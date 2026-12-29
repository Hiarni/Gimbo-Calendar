package de.luma.calendar.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import de.luma.calendar.*
import de.luma.calendar.i18n.*
import de.luma.calendar.model.*

@Composable internal fun templateNote(template: EventTemplate): String {
    val t = texts(); val event = template.event
    val start = java.time.LocalDateTime.parse(event.start); val minutes = java.time.Duration.between(start, java.time.LocalDateTime.parse(event.end)).toMinutes().toInt()
    val first = event.reminderOffsets.minOrNull()
    return listOfNotNull(if (event.allDay) t("Ganztägig") else Formats.timeText(t.context, t.locale, start.toLocalTime().toString()), if (event.allDay) null else if (minutes < 60) t("%1\$s Min.", minutes) else t("%1\$s Std.", hours(minutes)),
        LocalCategories.current.firstOrNull { it.id == event.categoryId }?.name,
        first?.let { if (it == 0) t("Zum Beginn") else if (it % 1440 == 0) t.plural("Erinnerung %1\$s Tage vorher", it / 1440) else if (it % 60 == 0) t.plural("Erinnerung %1\$s Stunden vorher", it / 60) else t.plural("Erinnerung %1\$s Minuten vorher", it) }).joinToString(" · ")
}

@Composable fun TemplateManager(state: CalendarState, model: CalendarViewModel, blank: (() -> Event)? = null, onUse: (EventTemplate) -> Unit = {}, onBack: () -> Unit) {
    val t = texts(); val settings = state.settings
    var local by remember { mutableStateOf<List<EventTemplate>?>(null) }
    LaunchedEffect(state.templates, settings.templateOrder) { local = null }
    val templates = local ?: state.templates
    val selection = rememberSelection<Long>(); val ids = templates.map { it.id }
    var asking by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf<Long?>(null) }
    val list = rememberLazyListState(); val order = rememberDragOrder(list)
    fun pinned(id: Any) = id in settings.pinnedTemplates
    fun place(id: Any) = templates.indexOfFirst { it.id == id }
    fun keep(items: List<EventTemplate>) { local = items; model.settings(model.state.value.settings.copy(templateOrder = items.map { it.id })) }
    order.accepts = { a, b -> b is Long && pinned(a) == pinned(b) }
    order.onMove = { a, b -> local = moved(templates, place(a), place(b)) }
    order.onDrop = { local?.let { keep(it) } }
    SelectionScope(selection, if (state.loading) null else ids)
    LaunchedEffect(selection.active) { if (!selection.active) asking = false }
    val card: @Composable LazyItemScope.(EventTemplate, List<EventTemplate>) -> Unit = { template, group ->
        val marked = template.id in selection; val index = group.indexOfFirst { it.id == template.id }
        fun step(by: Int): Boolean { group.getOrNull(index + by)?.let { keep(moved(templates, place(template.id), place(it.id))) }; return true }
        Surface(Modifier.animateItem(placementSpec = order.glide(template.id)).dragged(order, template.id).testTag("template-${template.id}").clip(RoundedCornerShape(18.dp)).selectOnHold(selection, template.id, onOpen = { editing = template.id }).chosen(marked)
            .semantics { if (group.size > 1 && !selection.active) customActions = listOfNotNull(if (index > 0) CustomAccessibilityAction(t("Nach oben")) { step(-1) } else null, if (index < group.lastIndex) CustomAccessibilityAction(t("Nach unten")) { step(1) } else null) },
            shape = RoundedCornerShape(18.dp), color = cardFill(), border = if (marked) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else cardBorder()) {
            Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(12.dp).background(Color(template.event.presentationColor()), CircleShape))
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(template.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text((if (template.event.title != template.name) template.event.title + " · " else "") + templateNote(template), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                if (selection.active) Icon(if (marked) Icons.Check else Icons.Circle, null, Modifier.padding(end = 12.dp).size(20.dp), tint = if (marked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                else {
                    if (group.size > 1) Box(Modifier.size(40.dp, 44.dp).dragHandle(order, template.id), contentAlignment = Alignment.Center) { Icon(Icons.Drag, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                    MoreMenu(template.name, "template-more-${template.id}") { run ->
                        MenuEntry(t("Termin daraus anlegen"), Icons.Add, "template-use", enabled = !state.busy) { run { onUse(template) } }
                        MenuEntry(t("Bearbeiten"), Icons.Edit, "template-edit", enabled = !state.busy) { run { editing = template.id } }
                        MenuEntry(t("Duplizieren"), Icons.Copy, "template-copy", enabled = !state.busy) { run { model.saveTemplate(template.copy(id = 0, name = t("%1\$s (Kopie)", template.name.take(48)).take(60))) } }
                        MenuEntry(t(if (pinned(template.id)) "Lösen" else "Anheften"), Icons.Pin, "template-pin") { run { model.settings(settings.copy(pinnedTemplates = if (pinned(template.id)) settings.pinnedTemplates - template.id else settings.pinnedTemplates + template.id)) } }
                        MenuEntry(t("Auswählen"), Icons.Select, "template-select") { run { selection.toggle(template.id) } }
                        MenuLine()
                        MenuEntry(t("Löschen"), Icons.Delete, "template-delete", danger = true, enabled = !state.busy) { run { model.deleteTemplates(listOf(template.id)) } }
                    }
                }
            }
        }
    }
    Column(Modifier.fillMaxSize()) {
        SelectionHead(selection, ids) { Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack) { Icon(Icons.Back, t("Zurück")) }
            Text(t("Vorlagen"), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            if (blank != null) IconButton({ editing = 0 }, Modifier.testTag("template-add"), enabled = !state.busy && state.templates.size < 1000) { Icon(Icons.Add, t("Vorlage anlegen")) }
        } }
        LazyColumn(Modifier.weight(1f).testTag("template-list"), list, contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (templates.isEmpty()) item { Text(t("Noch keine Vorlagen. Lege eine mit dem Plus an oder speichere einen Termin in seinen Details als Vorlage."), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            val (top, rest) = templates.partition { pinned(it.id) }
            if (top.isNotEmpty() && rest.isNotEmpty()) item(key = "pinned-label") { Text(t("Angeheftet"), style = MaterialTheme.typography.titleSmall) }
            items(top, key = { it.id }) { card(it, top) }
            if (top.isNotEmpty() && rest.isNotEmpty()) item(key = "other-label") { Text(t("Weitere"), style = MaterialTheme.typography.titleSmall) }
            items(rest, key = { it.id }) { card(it, rest) }
        }
        if (selection.active) SelectionActions(!state.busy, listOf(BarAction(t("Löschen"), Icons.Delete, "delete", danger = true) { if (selection.chosen.size == 1) { model.deleteTemplates(selection.chosen.toList()); selection.clear() } else asking = true }))
    }
    if (asking && selection.active) AskDialog(t("%1\$s löschen?", t.plural("%1\$s Vorlagen", selection.chosen.size)), t("Termine aus diesen Vorlagen bleiben erhalten."), t("Löschen"), { asking = false }, !state.busy) { model.deleteTemplates(selection.chosen.toList()); selection.clear() }
    editing?.let { id ->
        val template = state.templates.firstOrNull { it.id == id }
        val event = template?.event ?: if (id == 0L && blank != null) remember { blank() } else null
        if (event == null) { if (!state.loading) LaunchedEffect(id) { editing = null }; return@let }
        key(id) {
            var name by rememberSaveable { mutableStateOf(template?.name.orEmpty()) }
            EventEditor(event, state.busy, { editing = null }, heading = t(if (template == null) "Neue Vorlage" else "Vorlage bearbeiten"), headChanged = name != template?.name.orEmpty(), head = {
                OutlinedTextField(name, { name = it.take(60) }, Modifier.fillMaxWidth().testTag("template-name"), label = { Text(t("Name der Vorlage")) }, supportingText = { Text(t("Leer lassen, um den Titel zu übernehmen.")) }, singleLine = true, shape = RoundedCornerShape(16.dp))
            }) { value -> model.saveTemplate(EventTemplate(id, name.trim().ifEmpty { value.title.trim().take(60) }, value.copy(id = 0))); editing = null }
        }
    }
}

package de.luma.calendar.ui

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.heading
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.*
import de.luma.calendar.*
import de.luma.calendar.i18n.*
import de.luma.calendar.model.*

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable fun TaskManager(state: CalendarState, model: CalendarViewModel, onNotifications: () -> Unit = {}, createRequest: Long = 0, showTasksRequest: Long = 0, railSlot: MutableState<(@Composable () -> Unit)?>? = null, openNote: Pair<Long, Long> = 0L to -1L) {
    val t = texts()
    val context = LocalContext.current
    var tasks by rememberSaveable { mutableStateOf(false) }
    var archive by rememberSaveable { mutableStateOf(false) }
    var grid by rememberSaveable { mutableStateOf(true) }
    var query by rememberSaveable { mutableStateOf("") }
    var label by rememberSaveable { mutableStateOf<String?>(null) }
    var editing by rememberSaveable { mutableStateOf<CalendarNote?>(null) }
    var removing by rememberSaveable { mutableStateOf<CalendarNote?>(null) }
    var taskRequestConsumed by rememberSaveable { mutableLongStateOf(0) }
    var consumed by rememberSaveable { mutableLongStateOf(0) }
    var noteConsumed by rememberSaveable { mutableLongStateOf(0) }
    var editorChanged by remember { mutableStateOf(false) }
    var replacing by rememberSaveable { mutableStateOf<CalendarNote?>(null) }
    var session by rememberSaveable { mutableIntStateOf(0) }
    fun open(note: CalendarNote) { model.clearNoteError(); editorChanged = false; session++; editing = note }
    fun show(note: CalendarNote) {
        val current = editing
        if (current != null && current.id != 0L && current.id == note.id) return
        if (current != null && editorChanged) replacing = note else open(note)
    }
    fun create(kind: NoteKind) {
        if (state.notes.size >= CalendarNote.MAX_COUNT || state.loading || state.calendars.isEmpty()) return
        show(CalendarNote(kind = kind, calendarId = state.defaultCalendarId()))
    }
    CompletionEffect(state.noteCompletion) { editing = null }
    LaunchedEffect(showTasksRequest) { if (showTasksRequest > taskRequestConsumed) { taskRequestConsumed = showTasksRequest; tasks = true } }
    LaunchedEffect(openNote, state.loading, state.notes) { if (openNote.first > noteConsumed && !state.loading) { noteConsumed = openNote.first; state.notes.firstOrNull { it.id == openNote.second }?.let { tasks = false; archive = it.archived; show(it) } } }
    LaunchedEffect(createRequest) { if (createRequest > consumed) { consumed = createRequest; tasks = false; create(NoteKind.TEXT) } }
    val tabStates = rememberSaveableStateHolder()
    val viewStates = rememberSaveableStateHolder()
    var taskCreate by rememberSaveable { mutableLongStateOf(0) }
    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().testTag("notebook")) {
        val openTasks = state.tasks.count { !it.completed }
        val activeNotes = state.notes.count { !it.archived }
        PrimaryTabRow(if (tasks) 1 else 0) {
            Tab(!tasks, { tasks = false }, text = { Text(t("Notizen") + if (activeNotes > 0) " · $activeNotes" else "") }, modifier = Modifier.testTag("notebook-notes-tab"))
            Tab(tasks, { tasks = true }, text = { Text(t("Aufgaben") + if (openTasks > 0) " · $openTasks" else "") }, modifier = Modifier.testTag("notebook-tasks-tab"))
        }
        tabStates.SaveableStateProvider(tasks) {
        if (tasks) Box(Modifier.weight(1f)) { TaskList(state, model, onNotifications, taskCreate) }
        else {
            val allLabels = remember(state.notes) { state.notes.flatMap { it.labels }.distinct().sorted() }
            LaunchedEffect(allLabels, state.loading) { if (!state.loading && label != null && label !in allLabels) label = null }
            val search: @Composable (Modifier) -> Unit = { modifier ->
                Row(modifier, verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(query, { query = it.take(200) }, Modifier.weight(1f), label = { Text(t("Notizen suchen")) }, singleLine = true, shape = RoundedCornerShape(18.dp), leadingIcon = { Icon(Icons.Search, null) },
                        trailingIcon = { if (query.isNotEmpty()) IconButton({ query = "" }) { Icon(Icons.Close, t("Suche leeren")) } })
                    IconButton({ grid = !grid }) { Icon(if (grid) Icons.Agenda else Icons.Overview, t(if (grid) "Liste" else "Raster")) }
                }
            }
            val showChips = archive || allLabels.isNotEmpty() || state.notes.any { it.archived }
            val chips: @Composable (Modifier) -> Unit = { modifier ->
                Row(modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilterChip(archive, { archive = !archive }, { Text(t("Archiv")) }, leadingIcon = { Icon(Icons.Archive, null, Modifier.size(18.dp)) })
                    if (allLabels.isNotEmpty()) {
                        FilterChip(label == null, { label = null }, { Text(t("Alle")) })
                        allLabels.forEach { value -> FilterChip(label == value, { label = if (label == value) null else value }, { Text(value) }) }
                    }
                }
            }
            BoxWithConstraints(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp)) {
                if (maxWidth >= 600.dp && showChips) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) { search(Modifier.weight(.45f)); chips(Modifier.weight(.55f).padding(end = 8.dp)) }
                else Column { search(Modifier.fillMaxWidth()); if (showChips) chips(Modifier.fillMaxWidth().padding(end = 8.dp)) }
            }
            val haystacks = remember(state.notes, t.locale, query.isNotBlank()) { if (query.isBlank()) emptyMap() else state.notes.associate { note -> note.id to (note.title + " " + note.body + " " + note.items.joinToString(" ") { it.text } + " " + note.labels.joinToString(" ")).lowercase(t.locale) } }
            val notes = remember(state.notes, haystacks, archive, label, query, t.locale) {
                val words = query.trim().lowercase(t.locale).split(Regex("\\s+")).filter(String::isNotBlank)
                state.notes.filter { note -> note.archived == archive && (label == null || label in note.labels) && (words.isEmpty() || haystacks[note.id].orEmpty().let { text -> words.all { text.contains(it) } }) }
            }
            val pinned = notes.filter { it.pinned }; val others = notes.filterNot { it.pinned }
            val split = pinned.isNotEmpty() && others.isNotEmpty()
            val card: @Composable (CalendarNote) -> Unit = { note -> NoteCard(note, state.busy, { model.clearNoteError(); editing = note }, { model.toggleNoteItem(note.id, it) }, { model.pinNote(note.id) }, { model.archiveNote(note.id) }, { shareNote(context, t, note) }, { removing = note }) }
            if (notes.isEmpty()) Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { Text(t(if (query.isBlank() && label == null) (if (archive) "Das Archiv ist leer." else "Noch keine Notizen.") else "Keine passenden Notizen."), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            else {
                viewStates.SaveableStateProvider(grid) {
                    val padding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 140.dp)
                    if (grid) LazyVerticalGrid(columns = GridCells.Adaptive(150.dp), modifier = Modifier.weight(1f).testTag("notes-grid"), contentPadding = padding, horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(notes, key = { it.id }) { card(it) }
                    } else LazyColumn(Modifier.weight(1f).testTag("notes-list"), contentPadding = padding, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (split) item(key = "pinned-label") { NoteGroupLabel(t("Angeheftet")) }
                        items(pinned, key = { it.id }) { card(it) }
                        if (split) item(key = "other-label") { NoteGroupLabel(t("Weitere")) }
                        items(others, key = { it.id }) { card(it) }
                    }
                }
            }
        }
    }
    }
    val canAdd = !state.busy && !state.loading && state.notes.size < CalendarNote.MAX_COUNT
    if (railSlot != null) {
        val label = t(if (tasks) "Neue Aufgabe" else "Neue Notiz")
        val textLabel = t("Neue Notiz"); val checklistLabel = t("Neue Checkliste")
        SideEffect { railSlot.value = {
            var menu by remember { mutableStateOf(false) }
            Box {
                FloatingActionButton({ if (tasks) taskCreate++ else menu = true }, Modifier.testTag(if (tasks) "task-add" else "notebook-add").semantics { contentDescription = label },
                    containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) { Icon(Icons.Add, null) }
                DropdownMenu(menu && !tasks, { menu = false }) {
                    DropdownMenuItem({ Text(textLabel) }, { menu = false; if (canAdd) create(NoteKind.TEXT) }, Modifier.testTag("notebook-add-text"), leadingIcon = { Icon(Icons.Notes, null) })
                    DropdownMenuItem({ Text(checklistLabel) }, { menu = false; if (canAdd) create(NoteKind.CHECKLIST) }, Modifier.testTag("notebook-add-checklist"), leadingIcon = { Icon(Icons.Check, null) })
                }
            }
        } }
        DisposableEffect(railSlot) { onDispose { railSlot.value = null } }
    } else Column(Modifier.align(Alignment.BottomEnd).padding(16.dp), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (!tasks) SmallFloatingActionButton({ if (canAdd) create(NoteKind.CHECKLIST) }, Modifier.testTag("notebook-add-checklist").semantics { contentDescription = t("Neue Checkliste") },
            containerColor = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer) { Icon(Icons.Check, null) }
        ExtendedFloatingActionButton({ Text(t(if (tasks) "Neue Aufgabe" else "Neue Notiz")) }, { Icon(Icons.Add, null) }, { if (tasks) taskCreate++ else if (canAdd) create(NoteKind.TEXT) },
            Modifier.testTag(if (tasks) "task-add" else "notebook-add"), containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary)
    }
    }
    editing?.let { note -> key(note.id, session) { NoteEditor(note, state.calendars, state.busy, state.noteError, { editing = null; model.clearNoteError() }, model::saveNote) { editorChanged = it } } }
    replacing?.let { next -> DiscardChangesDialog(onDiscard = { replacing = null; open(next) }, onKeep = { replacing = null }) }
    removing?.let { note -> AlertDialog(onDismissRequest = { removing = null }, title = { Text(t("Notiz entfernen?")) }, text = { Text(note.title.ifBlank { note.body.take(200) }) },
        confirmButton = { TextButton({ model.deleteNote(note.id); removing = null }, enabled = !state.busy) { Text(t("Entfernen")) } }, dismissButton = { TextButton({ removing = null }) { Text(t("Abbrechen")) } }) }
}

private fun shareNote(context: android.content.Context, t: Texts, note: CalendarNote) {
    val text = listOf(note.title, note.body, note.items.joinToString("\n") { (if (it.checked) "[x] " else "[ ] ") + it.text }).filter(String::isNotBlank).joinToString("\n\n")
    try { context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text).putExtra(Intent.EXTRA_SUBJECT, note.title), t("Teilen"))) }
    catch (_: android.content.ActivityNotFoundException) { Toast.makeText(context, t("Keine passende App verfügbar."), Toast.LENGTH_SHORT).show() }
}

@Composable private fun NoteGroupLabel(text: String) {
    Text(text, Modifier.padding(start = 4.dp, top = 2.dp).semantics { heading() }, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
}

@Composable private fun NoteCard(note: CalendarNote, busy: Boolean, open: () -> Unit, toggle: (String) -> Unit, pin: () -> Unit, archive: () -> Unit, share: () -> Unit, remove: () -> Unit) {
    val t = texts()
    var menu by remember { mutableStateOf(false) }
    Surface(onClick = open, shape = RoundedCornerShape(20.dp), color = Color(note.color).copy(alpha = .16f), border = BorderStroke(1.dp, Color(note.color).copy(alpha = .45f)), modifier = Modifier.fillMaxWidth().testTag("note-${note.id}")) {
        Column(Modifier.padding(start = 14.dp, top = 4.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(note.title.ifBlank { t(if (note.kind == NoteKind.CHECKLIST) "Checkliste" else "Textnotiz") }, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (note.pinned) Icon(Icons.Pin, t("Angeheftet"), Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                Box {
                    IconButton({ menu = true }, Modifier.size(40.dp)) { Icon(Icons.More, t("Notizaktionen"), Modifier.size(20.dp)) }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem({ Text(t(if (note.pinned) "Loslösen" else "Anheften")) }, { menu = false; pin() }, enabled = !busy, leadingIcon = { Icon(Icons.Pin, null) })
                        DropdownMenuItem({ Text(t(if (note.archived) "Wiederherstellen" else "Archivieren")) }, { menu = false; archive() }, enabled = !busy, leadingIcon = { Icon(Icons.Archive, null) })
                        DropdownMenuItem({ Text(t("Teilen")) }, { menu = false; share() }, leadingIcon = { Icon(Icons.Share, null) })
                        DropdownMenuItem({ Text(t("Entfernen")) }, { menu = false; remove() }, enabled = !busy, leadingIcon = { Icon(Icons.Delete, null) })
                    }
                }
            }
            Column(Modifier.padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (note.body.isNotBlank()) Text(note.body, maxLines = if (note.kind == NoteKind.TEXT) 8 else 3, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                val shown = (note.items.filterNot { it.checked } + note.items.filter { it.checked }).take(5)
                shown.forEach { item ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 36.dp).clip(RoundedCornerShape(8.dp)).toggleable(item.checked, enabled = !busy, role = androidx.compose.ui.semantics.Role.Checkbox) { toggle(item.id) }
                        .testTag("note-item-${note.id}-${item.id}").semantics { contentDescription = item.text }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(item.checked, null, enabled = !busy)
                        Text(item.text, Modifier.padding(start = 6.dp), style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            textDecoration = if (item.checked) androidx.compose.ui.text.style.TextDecoration.LineThrough else null, color = if (item.checked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                    }
                }
                if (note.kind == NoteKind.CHECKLIST && note.items.isNotEmpty()) {
                    val done = note.items.count { it.checked }
                    Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        LinearProgressIndicator({ done / note.items.size.toFloat() }, Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(2.dp)), color = Color(note.color), trackColor = Color(note.color).copy(alpha = .25f), drawStopIndicator = {})
                        Text(if (note.items.size > shown.size) t("%1\$s von %2\$s erledigt", done, note.items.size) + " · +" + (note.items.size - shown.size) else t("%1\$s von %2\$s erledigt", done, note.items.size),
                            Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (note.labels.isNotEmpty()) Text(note.labels.joinToString(" · ") { "#$it" }, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun NoteEditor(note: CalendarNote, calendars: List<UserCalendar>, busy: Boolean, remoteError: String?, onDismiss: () -> Unit, onSave: (CalendarNote) -> Unit, onChanged: (Boolean) -> Unit = {}) {
    val t = texts()
    var title by rememberSaveable { mutableStateOf(note.title) }
    var body by rememberSaveable { mutableStateOf(note.body) }
    var labels by rememberSaveable { mutableStateOf(note.labels.joinToString(", ")) }
    var items by rememberSaveable { mutableStateOf(note.items) }
    var kind by rememberSaveable { mutableStateOf(note.kind) }
    var color by rememberSaveable { mutableLongStateOf(note.color) }
    var calendar by rememberSaveable { mutableLongStateOf(note.calendarId) }
    var entry by rememberSaveable { mutableStateOf("") }
    var discard by rememberSaveable { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val changed = title != note.title || body != note.body || items != note.items || kind != note.kind || labels != note.labels.joinToString(", ") || color != note.color || calendar != note.calendarId || entry.isNotBlank()
    SideEffect { onChanged(changed) }
    fun close() { if (!busy) { if (changed) discard = true else onDismiss() } }
    fun addEntry() { if (entry.isNotBlank() && items.size < 200) { items = items + NoteItem(text = entry.trim()); entry = "" } }
    Dialog(onDismissRequest = { close() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.safeDrawingPadding().imePadding()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ close() }, enabled = !busy) { Icon(Icons.Back, t("Zurück")) }
                    Text(t(if (note.id == 0L) "Neue Notiz" else "Notiz bearbeiten"), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    IconButton({
                        val all = items + listOfNotNull(entry.takeIf { it.isNotBlank() }?.let { NoteItem(text = it.trim()) })
                        if (kind == NoteKind.TEXT) { if (!NoteConvert.fitsChecklist(body, items)) error = t("Zu lang für eine Checkliste: höchstens 200 Punkte mit je 500 Zeichen.") else { items = NoteConvert.toChecklist(body, items); body = ""; kind = NoteKind.CHECKLIST } }
                        else if (!NoteConvert.fitsText(body, all)) error = t("Zu lang für eine Textnotiz: höchstens 20.000 Zeichen.")
                        else { body = NoteConvert.toText(body, all); items = emptyList(); entry = ""; kind = NoteKind.TEXT }
                    }, Modifier.testTag("note-convert"), enabled = !busy) { Icon(if (kind == NoteKind.TEXT) Icons.Check else Icons.Notes, t(if (kind == NoteKind.TEXT) "In Checkliste umwandeln" else "In Text umwandeln")) }
                    Button({ try {
                        val pending = if (entry.isNotBlank() && kind == NoteKind.CHECKLIST) items.filter { it.text.isNotBlank() } + NoteItem(text = entry) else items.filter { it.text.isNotBlank() }
                        onSave(note.copy(title = title, body = body, kind = kind, items = pending, labels = labels.split(',', '،').map(String::trim).filter(String::isNotBlank), color = color, calendarId = calendar).checked())
                    } catch (e: Exception) { error = t.error(e.message) } }, enabled = !busy) { Text(t("Speichern")) }
                }
                if (error != null || remoteError != null) Text(error ?: remoteError!!, Modifier.padding(horizontal = 20.dp, vertical = 8.dp), color = MaterialTheme.colorScheme.error)
                LazyColumn(Modifier.weight(1f).testTag("note-editor"), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item { OutlinedTextField(title, { title = it.take(200) }, Modifier.fillMaxWidth(), label = { Text(t("Titel")) }, singleLine = true, enabled = !busy) }
                    item { OutlinedTextField(body, { body = it.take(20000) }, Modifier.fillMaxWidth(), label = { Text(t("Inhalt")) }, minLines = if (kind == NoteKind.TEXT) 6 else 1, enabled = !busy) }
                    if (kind == NoteKind.CHECKLIST) {
                        itemsIndexed(items, key = { _, item -> item.id }) { index, item ->
                            Row(Modifier.animateItem(), verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(item.checked, { checked -> items = items.map { if (it.id == item.id) it.copy(checked = checked) else it } }, Modifier.semantics { contentDescription = item.text }, enabled = !busy)
                                TextField(item.text, { value -> items = items.map { if (it.id == item.id) it.copy(text = value.take(500)) else it } }, Modifier.weight(1f), enabled = !busy,
                                    textStyle = MaterialTheme.typography.bodyLarge.copy(textDecoration = if (item.checked) androidx.compose.ui.text.style.TextDecoration.LineThrough else null),
                                    colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent, disabledContainerColor = Color.Transparent))
                                IconButton({ items = items.toMutableList().also { java.util.Collections.swap(it, index, index - 1) } }, Modifier.size(36.dp), enabled = !busy && index > 0) { Icon(Icons.Up, t("Nach oben"), Modifier.size(20.dp)) }
                                IconButton({ items = items.toMutableList().also { java.util.Collections.swap(it, index, index + 1) } }, Modifier.size(36.dp), enabled = !busy && index < items.lastIndex) { Icon(Icons.Down, t("Nach unten"), Modifier.size(20.dp)) }
                                IconButton({ items = items.filterNot { it.id == item.id } }, Modifier.size(36.dp), enabled = !busy) { Icon(Icons.Close, t("Eintrag entfernen"), Modifier.size(20.dp)) }
                            }
                        }
                        item { Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(entry, { entry = it.take(500) }, Modifier.weight(1f).testTag("note-new-item"), label = { Text(t("Eintrag hinzufügen")) }, singleLine = true, enabled = !busy,
                                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Next),
                                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onNext = { addEntry() }))
                            IconButton({ addEntry() }, enabled = !busy && entry.isNotBlank() && items.size < 200, modifier = Modifier.testTag("note-add-item")) { Icon(Icons.Add, t("Eintrag hinzufügen")) }
                        } }
                        if (items.any { it.checked }) item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton({ items = NoteConvert.checkedLast(items) }, enabled = !busy) { Text(t("Erledigte nach unten")) }
                            TextButton({ items = NoteConvert.withoutChecked(items) }, Modifier.testTag("note-clear-checked"), enabled = !busy) { Text(t("Erledigte entfernen")) }
                        } }
                    }
                    item { OutlinedTextField(labels, { labels = it.take(420) }, Modifier.fillMaxWidth(), label = { Text(t("Etiketten (mit Komma trennen)")) }, enabled = !busy) }
                    item { FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { calendars.forEach { c -> FilterChip(calendar == c.id, { calendar = c.id }, { Text(c.displayName { t(it) }) }, enabled = !busy) } } }
                    item { ColorPicker(color, !busy) { color = it } }
                }
            }
        }
    }
    if (discard) DiscardChangesDialog(onDismiss, { discard = false })
}

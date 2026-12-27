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
import de.luma.calendar.integrations.AttachmentStore
import de.luma.calendar.integrations.NoteLock
import de.luma.calendar.model.*

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable fun TaskManager(state: CalendarState, model: CalendarViewModel, onNotifications: () -> Unit = {}, createRequest: Long = 0, showTasksRequest: Long = 0, railSlot: MutableState<(@Composable () -> Unit)?>? = null, openNote: Pair<Long, Long> = 0L to -1L, onEvent: (CalendarNote) -> Unit = {}) {
    val t = texts()
    val context = LocalContext.current
    var tasks by rememberSaveable { mutableStateOf(false) }
    var archive by rememberSaveable { mutableStateOf(false) }
    val grid = state.settings.notesGrid
    val sort = state.settings.noteSort
    var sorting by remember { mutableStateOf(false) }
    var reminded by rememberSaveable { mutableStateOf(false) }
    var local by remember { mutableStateOf<List<Long>?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var label by rememberSaveable { mutableStateOf<String?>(null) }
    var editing by rememberSaveable { mutableStateOf<CalendarNote?>(null) }
    var transferring by rememberSaveable { mutableStateOf<CalendarNote?>(null) }
    var removing by rememberSaveable { mutableStateOf<CalendarNote?>(null) }
    var taskRequestConsumed by rememberSaveable { mutableLongStateOf(0) }
    var consumed by rememberSaveable { mutableLongStateOf(0) }
    var noteConsumed by rememberSaveable { mutableLongStateOf(0) }
    var editorChanged by remember { mutableStateOf(false) }
    var replacing by rememberSaveable { mutableStateOf<CalendarNote?>(null) }
    var session by rememberSaveable { mutableIntStateOf(0) }
    fun guarded(note: CalendarNote, action: () -> Unit) { if (note.locked && model.unlockedNote != note.id) NoteLock.open(context, note.title, t("Notiz entsperren")) { model.unlockNote(note.id); action() } else action() }
    fun open(note: CalendarNote) = guarded(note) { model.clearNoteError(); model.pictures.clear(); editorChanged = false; session++; editing = note }
    LaunchedEffect(editing == null && transferring == null) { if (editing == null && transferring == null) model.relockNotes() }
    LaunchedEffect(editing == null) { if (editing == null) model.pictures.clear() }
    LaunchedEffect(transferring, model.unlockedNote) { if (transferring?.let { it.locked && model.unlockedNote != it.id } == true) transferring = null }
    fun show(note: CalendarNote) {
        val current = editing
        if (current != null && current.id != 0L && current.id == note.id) return
        if (current != null && editorChanged) replacing = note else open(note)
    }
    fun create(kind: NoteKind) {
        if (state.notes.size >= CalendarNote.MAX_COUNT || state.loading || state.calendars.isEmpty()) return
        show(CalendarNote(kind = kind, calendarId = state.defaultCalendarId()))
    }
    CompletionEffect(state.noteCompletion) { editing = null; if (reminded) { reminded = false; onNotifications() } }
    LaunchedEffect(showTasksRequest) { if (showTasksRequest > taskRequestConsumed) { taskRequestConsumed = showTasksRequest; tasks = true } }
    LaunchedEffect(openNote, state.loading, state.notes) { if (openNote.first > noteConsumed && !state.loading) { noteConsumed = openNote.first; if (openNote.second == -1L) { tasks = false; archive = false }; state.notes.firstOrNull { it.id == openNote.second }?.let { tasks = false; archive = it.archived; show(it) } } }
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
                    Box {
                        IconButton({ sorting = true }, Modifier.testTag("notes-sort")) { Icon(Icons.Sort, t("Sortieren")) }
                        DropdownMenu(sorting, { sorting = false }) {
                            NoteSort.entries.forEach { value -> DropdownMenuItem({ Text(t(value.label)) }, { sorting = false; local = null; model.settings(state.settings.copy(noteSort = value)) }, Modifier.testTag("notes-sort-${value.name}"),
                                trailingIcon = { if (value == sort) Icon(Icons.Check, null, Modifier.size(18.dp)) }) }
                        }
                    }
                    IconButton({ model.settings(state.settings.copy(notesGrid = !grid)) }) { Icon(if (grid) Icons.Agenda else Icons.Overview, t(if (grid) "Liste" else "Raster")) }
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
            val haystacks = remember(state.notes, t.locale, query.isNotBlank()) { if (query.isBlank()) emptyMap() else state.notes.associate { note -> note.id to (note.title + " " + (if (note.locked) "" else note.body + " " + note.items.joinToString(" ") { it.text }) + " " + note.labels.joinToString(" ")).lowercase(t.locale) } }
            val sorted = remember(state.notes, sort) { NoteOrder.sort(state.notes, sort) }
            val found = remember(sorted, haystacks, archive, label, query, t.locale) {
                val words = query.trim().lowercase(t.locale).split(Regex("\\s+")).filter(String::isNotBlank)
                sorted.filter { note -> note.archived == archive && (label == null || label in note.labels) && (words.isEmpty() || haystacks[note.id].orEmpty().let { text -> words.all { text.contains(it) } }) }
            }
            val notes = local?.let { ids -> found.sortedBy { note -> ids.indexOf(note.id).let { if (it < 0) Int.MAX_VALUE else it } } } ?: found
            val pinned = notes.filter { it.pinned }; val others = notes.filterNot { it.pinned }
            val listState = rememberLazyListState(); val gridState = rememberLazyGridState()
            val listOrder = rememberDragOrder(listState); val gridOrder = rememberDragOrder(gridState)
            LaunchedEffect(state.notes, sort, archive, label, query) { if (listOrder.key == null && gridOrder.key == null) local = null }
            val freshSorted by rememberUpdatedState(sorted); val freshNotes by rememberUpdatedState(notes)
            fun keep(ids: List<Long>) {
                local = ids
                model.orderNotes(NoteOrder.arrange(freshSorted.map { it.id }, ids))
                val settings = model.state.value.settings
                if (settings.noteSort != NoteSort.MANUAL) model.settings(settings.copy(noteSort = NoteSort.MANUAL))
            }
            fun pinnedState(id: Any) = freshSorted.firstOrNull { it.id == id }?.pinned
            listOf(listOrder, gridOrder).forEach { order ->
                order.accepts = { a, b -> pinnedState(b) != null && pinnedState(a) == pinnedState(b) }
                order.onMove = { a, b -> local = NoteOrder.move(local ?: freshNotes.map { it.id }, a as Long, b as Long) }
                order.onDrop = { local?.let { keep(it) } }
            }
            fun step(note: CalendarNote, by: Int) { val group = freshNotes.filter { it.pinned == note.pinned }; group.getOrNull(group.indexOfFirst { it.id == note.id } + by)?.let { keep(NoteOrder.move(freshNotes.map { n -> n.id }, note.id, it.id)) } }
            val split = pinned.isNotEmpty() && others.isNotEmpty()
            val card: @Composable (CalendarNote, DragOrder, Modifier) -> Unit = { note, order, modifier -> NoteCard(note, grid, state.busy, order, modifier, { open(note) }, { model.toggleNoteItem(note.id, it) },
                { model.pinNote(note.id) }, { model.archiveNote(note.id) }, { guarded(note) { shareNote(context, t, note); if (editing == null) model.relockNotes() } }, { removing = note }, { guarded(note) { transferring = note } }, { step(note, it) }) }
            if (notes.isEmpty()) Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { Text(t(if (query.isBlank() && label == null) (if (archive) "Das Archiv ist leer." else "Noch keine Notizen.") else "Keine passenden Notizen."), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            else {
                viewStates.SaveableStateProvider(grid) {
                    val padding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 140.dp)
                    if (grid) LazyVerticalGrid(columns = GridCells.Adaptive(150.dp), modifier = Modifier.weight(1f).testTag("notes-grid"), state = gridState, contentPadding = padding, horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(notes, key = { it.id }) { card(it, gridOrder, Modifier.animateItem(placementSpec = gridOrder.glide(it.id))) }
                    } else LazyColumn(Modifier.weight(1f).testTag("notes-list"), listState, contentPadding = padding, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (split) item(key = "pinned-label") { NoteGroupLabel(t("Angeheftet")) }
                        items(pinned, key = { it.id }) { card(it, listOrder, Modifier.animateItem(placementSpec = listOrder.glide(it.id))) }
                        if (split) item(key = "other-label") { NoteGroupLabel(t("Weitere")) }
                        items(others, key = { it.id }) { card(it, listOrder, Modifier.animateItem(placementSpec = listOrder.glide(it.id))) }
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
    editing?.let { note -> key(note.id, session) { NoteEditor(note, state.calendars, state.busy, state.noteError, { editing = null; model.clearNoteError() }, { value -> reminded = value.reminder != null && value.reminder != note.reminder; model.saveNote(value) }, { editorChanged = it }, { shareNote(context, t, it) }, { removing = note }, { transferring = note }, model.unlockedNote == note.id, { guarded(note) {} }, model.pictures, model::leaveForPicker, model::pickerClosed) } }
    replacing?.let { next -> DiscardChangesDialog(onDiscard = { replacing = null; open(next) }, onKeep = { replacing = null }) }
    transferring?.takeIf { !it.locked || model.unlockedNote == it.id }?.let { note -> NoteTransferDialog(note, state.busy, { transferring = null }, { tasks, archived -> model.noteToTasks(note.id, tasks, archived); transferring = null; editing = null }) { transferring = null; editing = null; onEvent(note) } }
    removing?.let { note -> AlertDialog(onDismissRequest = { removing = null }, title = { Text(t("Notiz entfernen?")) }, text = { Text(t("„%1\$s“ bleibt noch 30 Tage im Papierkorb.", note.preview().first.take(200).ifBlank { t("Notiz ohne Titel") })) },
        confirmButton = { TextButton({ model.deleteNote(note.id); if (editing?.id == note.id) editing = null; removing = null }, enabled = !state.busy) { Text(t("Entfernen")) } }, dismissButton = { TextButton({ removing = null }) { Text(t("Abbrechen")) } }) }
}

private fun shareNote(context: android.content.Context, t: Texts, note: CalendarNote) {
    val text = listOf(note.title, note.body, note.items.joinToString("\n") { (if (it.checked) "[x] " else "[ ] ") + it.text }).filter(String::isNotBlank).joinToString("\n\n")
    val store = AttachmentStore(context)
    val pictures = ArrayList(note.images.filter { store.file(it.id).isFile }.map { store.uri(it.id) })
    val intent = Intent(if (pictures.size > 1) Intent.ACTION_SEND_MULTIPLE else Intent.ACTION_SEND).setType(if (pictures.isEmpty()) "text/plain" else "image/*")
    if (pictures.size > 1) intent.putParcelableArrayListExtra(Intent.EXTRA_STREAM, pictures) else pictures.firstOrNull()?.let { intent.putExtra(Intent.EXTRA_STREAM, it) }
    if (pictures.isNotEmpty()) intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).clipData = android.content.ClipData.newRawUri(null, pictures.first()).also { clip -> pictures.drop(1).forEach { clip.addItem(android.content.ClipData.Item(it)) } }
    try { context.startActivity(Intent.createChooser(intent.putExtra(Intent.EXTRA_TEXT, text).putExtra(Intent.EXTRA_SUBJECT, note.title), t("Teilen"))) }
    catch (_: android.content.ActivityNotFoundException) { Toast.makeText(context, t("Keine passende App verfügbar."), Toast.LENGTH_SHORT).show() }
}

@Composable private fun NoteGroupLabel(text: String) {
    Text(text, Modifier.padding(start = 4.dp, top = 2.dp).semantics { heading() }, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
}

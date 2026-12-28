package de.luma.calendar.ui

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.heading
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.staggeredgrid.*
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.*
import de.luma.calendar.*
import de.luma.calendar.i18n.*
import de.luma.calendar.integrations.AttachmentStore
import de.luma.calendar.integrations.NoteLock
import de.luma.calendar.model.*

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable fun NotesPage(state: CalendarState, model: CalendarViewModel, onNotifications: () -> Unit = {}, createRequest: Long = 0, railSlot: MutableState<(@Composable () -> Unit)?>? = null, openNote: Pair<Long, Long> = 0L to -1L, createList: Boolean = false, onEvent: (CalendarNote) -> Unit = {}) {
    val t = texts()
    val context = LocalContext.current
    var archive by rememberSaveable { mutableStateOf(false) }
    val grid = state.settings.notesGrid
    val sort = state.settings.noteSort
    val columns = state.settings.noteColumns
    var sorting by remember { mutableStateOf(false) }
    var viewing by remember { mutableStateOf(false) }
    var coloring by rememberSaveable { mutableStateOf<List<Long>?>(null) }
    val selection = rememberSelection<Long>()
    var shown by remember { mutableStateOf<List<Long>?>(null) }
    SelectionScope(selection, if (state.loading) null else shown)
    var reminded by rememberSaveable { mutableStateOf(false) }
    var local by remember { mutableStateOf<List<Long>?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var label by rememberSaveable { mutableStateOf<String?>(null) }
    var editing by rememberSaveable { mutableStateOf<CalendarNote?>(null) }
    var transferring by rememberSaveable { mutableStateOf<CalendarNote?>(null) }
    var consumed by rememberSaveable { mutableLongStateOf(0) }
    var noteConsumed by rememberSaveable { mutableLongStateOf(0) }
    var editorChanged by rememberSaveable { mutableStateOf(false) }
    var replacing by rememberSaveable { mutableStateOf<CalendarNote?>(null) }
    var session by rememberSaveable { mutableIntStateOf(0) }
    var reminding by rememberSaveable { mutableStateOf<Long?>(null) }
    fun guarded(note: CalendarNote, action: () -> Unit) { if (note.locked && model.unlockedNote != note.id) NoteLock.open(context, note.title, t("Notiz entsperren")) { model.unlockNote(note.id); action() } else action() }
    fun open(note: CalendarNote) = guarded(note) { model.clearNoteError(); model.pictures.clear(); editorChanged = false; session++; editing = note }
    LaunchedEffect(editing == null && transferring == null) { if (editing == null && transferring == null) model.relockNotes() }
    LaunchedEffect(editing == null) { if (editing == null) model.pictures.clear() }
    LaunchedEffect(transferring, model.unlockedNote) { if (transferring?.let { it.locked && model.unlockedNote != it.id } == true) transferring = null }
    LaunchedEffect(state.notes) {
        val current = editing ?: return@LaunchedEffect
        val latest = state.notes.firstOrNull { it.id == current.id } ?: return@LaunchedEffect
        if (latest.items != current.items) editing = current.copy(items = latest.items)
    }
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
    LaunchedEffect(openNote, state.loading, state.notes) { if (openNote.first > noteConsumed && !state.loading) { noteConsumed = openNote.first; if (openNote.second == -1L) archive = false; state.notes.firstOrNull { it.id == openNote.second }?.let { archive = it.archived; show(it) } } }
    LaunchedEffect(createRequest) { if (createRequest > consumed) { consumed = createRequest; create(if (createList) NoteKind.CHECKLIST else NoteKind.TEXT) } }
    val viewStates = rememberSaveableStateHolder()
    fun archiveNotes(ids: List<Long>, archived: Boolean) { model.changeNotes(ids, if (archived) "%1\$s archiviert" else "%1\$s wiederhergestellt") { it.copy(archived = archived) }; selection.clear() }
    val delete = rememberDelete(state, model, { editing != null && editorChanged }) { selection.clear(); editing = null }
    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().testTag("notebook")) {
        val allLabels = remember(state.notes) { state.notes.flatMap { it.labels }.distinct().sorted() }
        LaunchedEffect(allLabels, state.loading) { if (!state.loading && label != null && label !in allLabels) label = null }
        SelectionHead(selection, shown.orEmpty()) { PageHead(t("Notizen"), state.notes.count { !it.archived }, query, { query = it }, t("Notizen suchen"), "notes-search") {
            Box {
                IconButton({ sorting = true }, Modifier.testTag("notes-sort")) { Icon(Icons.Sort, t("Sortieren")) }
                DropdownMenu(sorting, { sorting = false }) {
                    NoteSort.entries.forEach { value -> DropdownMenuItem({ Text(t(value.label)) }, { sorting = false; local = null; model.settings(state.settings.copy(noteSort = value)) }, Modifier.testTag("notes-sort-${value.name}"),
                        trailingIcon = { if (value == sort) Icon(Icons.Check, null, Modifier.size(18.dp)) }) }
                }
            }
            Box {
                IconButton({ viewing = true }, Modifier.testTag("notes-view")) { Icon(if (grid) Icons.Overview else Icons.Agenda, t("Ansicht")) }
                DropdownMenu(viewing, { viewing = false }) {
                    fun arrange(asGrid: Boolean, count: Int) { viewing = false; model.settings(state.settings.copy(notesGrid = asGrid, noteColumns = count)) }
                    listOf(Triple("Liste", false, columns), Triple("Raster", true, 0), Triple("2 Spalten", true, 2), Triple("3 Spalten", true, 3)).forEach { (name, asGrid, count) ->
                        DropdownMenuItem({ Text(t(name)) }, { arrange(asGrid, count) }, Modifier.testTag("notes-view-" + if (asGrid) "$count" else "list"), leadingIcon = { Icon(if (!asGrid) Icons.Agenda else if (count == 0) Icons.Overview else Icons.Columns, null) },
                            trailingIcon = { if (grid == asGrid && (!asGrid || columns == count)) Icon(Icons.Check, null, Modifier.size(18.dp)) })
                    }
                    MenuLine()
                    Text(t("Größe für alle"), Modifier.padding(horizontal = 16.dp, vertical = 6.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    NoteSize.entries.filter { it != NoteSize.WIDE }.forEach { size -> DropdownMenuItem({ Text(t(size.label)) }, { viewing = false; model.changeNotes(shown.orEmpty(), "%1\$s geändert") { it.copy(size = size) } }, Modifier.testTag("notes-size-${size.name}"), enabled = !state.busy && shown.orEmpty().isNotEmpty(), leadingIcon = { Icon(Icons.Ruler, null) }) }
                }
            }
        } }
        if (archive || allLabels.isNotEmpty() || state.notes.any { it.archived }) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (allLabels.isNotEmpty()) {
                ChoiceChip(label == null, { label = null }, { Text(t("Alle")) })
                allLabels.forEach { value -> ChoiceChip(label == value, { label = if (label == value) null else value }, { Text(value) }) }
            }
            ChoiceChip(archive, { archive = !archive }, { Text(t("Archiv")) }, leadingIcon = { Icon(Icons.Archive, null, Modifier.size(18.dp)) })
        }
        val haystacks = remember(state.notes, t.locale, query.isNotBlank()) { if (query.isBlank()) emptyMap() else state.notes.associate { note -> note.id to (note.title + " " + (if (note.locked) "" else note.body + " " + note.items.joinToString(" ") { it.text }) + " " + note.labels.joinToString(" ")).lowercase(t.locale) } }
        val sorted = remember(state.notes, sort) { NoteOrder.sort(state.notes, sort) }
        val found = remember(sorted, haystacks, archive, label, query, t.locale) {
            val words = query.trim().lowercase(t.locale).split(Regex("\\s+")).filter(String::isNotBlank)
            sorted.filter { note -> note.archived == archive && (label == null || label in note.labels) && (words.isEmpty() || haystacks[note.id].orEmpty().let { text -> words.all { text.contains(it) } }) }
        }
        val notes = local?.let { ids -> found.sortedBy { note -> ids.indexOf(note.id).let { if (it < 0) Int.MAX_VALUE else it } } } ?: found
        LaunchedEffect(notes, state.loading) { if (!state.loading) shown = notes.map { it.id } }
        val pinned = notes.filter { it.pinned }; val others = notes.filterNot { it.pinned }
        val listState = rememberLazyListState(); val gridState = rememberLazyStaggeredGridState()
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
        val card: @Composable (CalendarNote, DragOrder, Modifier, Boolean) -> Unit = { note, order, modifier, narrow -> NoteCard(note, grid, narrow, state.busy, order, selection, modifier, { open(note) }, { model.toggleNoteItem(note.id, it) }, { step(note, it) }, { size -> model.changeNotes(listOf(note.id), "%1\$s geändert") { it.copy(size = size) } }) { action -> when (action) {
            NoteAction.PIN -> model.pinNote(note.id)
            NoteAction.COLOR -> coloring = listOf(note.id)
            NoteAction.REMIND -> guarded(note) { reminding = note.id; open(note) }
            NoteAction.ARCHIVE -> archiveNotes(listOf(note.id), !note.archived)
            NoteAction.TRANSFER -> guarded(note) { transferring = note }
            NoteAction.SHARE -> guarded(note) { shareNote(context, t, note); if (editing == null) model.relockNotes() }
            NoteAction.DELETE -> delete(TrashKind.NOTE, listOf(note.id))
        } } }
        if (notes.isEmpty()) Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { Text(t(if (query.isBlank() && label == null) (if (archive) "Das Archiv ist leer." else "Noch keine Notizen.") else "Keine passenden Notizen."), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        else {
            viewStates.SaveableStateProvider(grid) {
                val padding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 140.dp)
                if (grid) BoxWithConstraints(Modifier.weight(1f)) {
                    val gap = if (columns == 3 && maxWidth < 480.dp) 8.dp else 10.dp
                    val narrow = columns > 0 && (maxWidth - 32.dp) / columns < 145.dp
                    LazyVerticalStaggeredGrid(if (columns == 0) StaggeredGridCells.Adaptive(150.dp) else StaggeredGridCells.Fixed(columns), Modifier.fillMaxSize().testTag("notes-grid"), gridState, contentPadding = padding, horizontalArrangement = Arrangement.spacedBy(gap), verticalItemSpacing = gap) {
                        items(notes, key = { it.id }, span = { if (it.size == NoteSize.WIDE) StaggeredGridItemSpan.FullLine else StaggeredGridItemSpan.SingleLane }) { card(it, gridOrder, Modifier.animateItem(placementSpec = gridOrder.glide(it.id)), narrow && it.size != NoteSize.WIDE) }
                    }
                } else LazyColumn(Modifier.weight(1f).testTag("notes-list"), listState, contentPadding = padding, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (split) item(key = "pinned-label") { NoteGroupLabel(t("Angeheftet")) }
                    items(pinned, key = { it.id }) { card(it, listOrder, Modifier.animateItem(placementSpec = listOrder.glide(it.id)), false) }
                    if (split) item(key = "other-label") { NoteGroupLabel(t("Weitere")) }
                    items(others, key = { it.id }) { card(it, listOrder, Modifier.animateItem(placementSpec = listOrder.glide(it.id)), false) }
                }
            }
        }
        if (selection.active) {
            val chosen = state.notes.filter { it.id in selection }; val ids = chosen.map { it.id }
            val unpin = chosen.isNotEmpty() && chosen.all { it.pinned }
            SelectionActions(!state.busy, listOf(
                BarAction(t(if (unpin) "Loslösen" else "Anheften"), Icons.Pin, "pin") { model.changeNotes(ids, if (unpin) "%1\$s losgelöst" else "%1\$s angeheftet") { it.copy(pinned = !unpin) }; selection.clear() },
                BarAction(t("Farbe"), Icons.Palette, "color") { coloring = ids },
                BarAction(t("Größe"), Icons.Ruler, "size", choices = NoteSize.entries.map { size -> t(size.label) to { model.changeNotes(ids, "%1\$s geändert") { it.copy(size = size) }; selection.clear() } }),
                BarAction(t(if (archive) "Wiederherstellen" else "Archivieren"), Icons.Archive, "archive") { archiveNotes(ids, !archive) },
                BarAction(t("Löschen"), Icons.Delete, "delete", danger = true) { delete(TrashKind.NOTE, ids) }))
        }
    }
    coloring?.let { ids -> ColorSheet(state.notes.firstOrNull { it.id in ids }?.color ?: CalendarNote().color, { coloring = null }, mixed = ids.size > 1) { color -> model.changeNotes(ids, "%1\$s geändert") { it.copy(color = color) }; selection.clear() } }
    val canAdd = !state.busy && !state.loading && state.notes.size < CalendarNote.MAX_COUNT
    if (railSlot != null) {
        val textLabel = t("Neue Notiz"); val checklistLabel = t("Neue Checkliste")
        SideEffect { railSlot.value = {
            var menu by remember { mutableStateOf(false) }
            Box {
                FloatingActionButton({ menu = true }, Modifier.testTag("notebook-add").semantics { contentDescription = textLabel },
                    containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) { Icon(Icons.Add, null) }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem({ Text(textLabel) }, { menu = false; if (canAdd) create(NoteKind.TEXT) }, Modifier.testTag("notebook-add-text"), leadingIcon = { Icon(Icons.Notes, null) })
                    DropdownMenuItem({ Text(checklistLabel) }, { menu = false; if (canAdd) create(NoteKind.CHECKLIST) }, Modifier.testTag("notebook-add-checklist"), leadingIcon = { Icon(Icons.Check, null) })
                }
            }
        } }
        DisposableEffect(railSlot) { onDispose { railSlot.value = null } }
    } else if (!selection.active) Column(Modifier.align(Alignment.BottomEnd).padding(16.dp), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SmallFloatingActionButton({ if (canAdd) create(NoteKind.CHECKLIST) }, Modifier.testTag("notebook-add-checklist").semantics { contentDescription = t("Neue Checkliste") },
            containerColor = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer) { Icon(Icons.Check, null) }
        val roomy = textRoom() >= 300
        ExtendedFloatingActionButton({ Text(t("Neue Notiz")) }, { Icon(Icons.Add, if (roomy) null else t("Neue Notiz")) }, { if (canAdd) create(NoteKind.TEXT) },
            Modifier.testTag("notebook-add"), expanded = roomy, containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary)
    }
    }
    editing?.let { note -> key(note.id, session) { NoteEditor(note, state.calendars, state.busy, state.noteError, { editing = null; model.clearNoteError() }, { value -> reminded = value.reminder != null && value.reminder != note.reminder; model.saveNote(value, note.takeIf { it.id != 0L }) }, { editorChanged = it }, { shareNote(context, t, it) }, { delete(TrashKind.NOTE, listOf(note.id)) }, { transferring = note }, model.unlockedNote == note.id, { guarded(note) {} }, remember(state.notes) { state.notes.flatMap { it.labels }.distinct().sorted() }, state.defaultCalendarId(), model.pictures, model::leaveForPicker, model::pickerClosed, reminding == note.id) { reminding = null } } }
    delete.dialog()
    replacing?.let { next -> DiscardChangesDialog(onDiscard = { replacing = null; open(state.notes.firstOrNull { next.id != 0L && it.id == next.id } ?: next) }, onKeep = { replacing = null }) }
    transferring?.takeIf { !it.locked || model.unlockedNote == it.id }?.let { note -> NoteTransferDialog(note, state.busy, { transferring = null }, { tasks, archived -> model.noteToTasks(note.id, tasks, archived); transferring = null; editing = null }) { transferring = null; editing = null; onEvent(note) } }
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

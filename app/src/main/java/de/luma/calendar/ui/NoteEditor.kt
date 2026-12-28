package de.luma.calendar.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.*
import de.luma.calendar.i18n.*
import de.luma.calendar.model.*
import de.luma.calendar.integrations.PictureIntake
import java.time.*

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun NoteEditor(note: CalendarNote, calendars: List<UserCalendar>, busy: Boolean, remoteError: String?, onDismiss: () -> Unit, onSave: (CalendarNote) -> Unit, onChanged: (Boolean) -> Unit = {}, onShare: (CalendarNote) -> Unit = {}, onRemove: (() -> Unit)? = null, onTransfer: (() -> Unit)? = null, unlocked: Boolean = true, onUnlock: () -> Unit = {}, allLabels: List<String> = emptyList(), defaultCalendar: Long = note.calendarId, intake: PictureIntake, onPick: () -> Unit = {}, onPicked: () -> Unit = {}, askReminder: Boolean = false, onAsked: () -> Unit = {}) {
    val t = texts()
    val context = LocalContext.current
    var title by rememberSaveable { mutableStateOf(note.title) }
    var field by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(note.body, TextRange(note.body.length))) }
    val body = field.text
    fun write(text: String) { field = TextFieldValue(text, TextRange(text.length)) }
    var labels by rememberSaveable { mutableStateOf(note.labels.joinToString(", ")) }
    var items by rememberSaveable { mutableStateOf(note.items) }
    var base by remember { mutableStateOf(note) }
    LaunchedEffect(note.items) { if (note.items != base.items) { items = note.copy(items = items).mergedWith(base, note).items; base = note } }
    var kind by rememberSaveable { mutableStateOf(note.kind) }
    var color by rememberSaveable { mutableLongStateOf(note.color) }
    var pinned by rememberSaveable { mutableStateOf(note.pinned) }
    var calendar by rememberSaveable { mutableLongStateOf(note.calendarId) }
    var reminder by rememberSaveable { mutableStateOf(note.reminder) }
    var images by rememberSaveable { mutableStateOf(note.images) }
    var viewing by rememberSaveable { mutableStateOf<Int?>(null) }
    val loading = intake.busy
    var locked by rememberSaveable { mutableStateOf(note.locked) }
    var entry by rememberSaveable { mutableStateOf("") }
    var discard by rememberSaveable { mutableStateOf(false) }
    var palette by rememberSaveable { mutableStateOf(false) }
    var picking by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(askReminder, unlocked) { if (askReminder && (unlocked || !note.locked)) { picking = "date"; onAsked() } }
    var cleared by rememberSaveable { mutableStateOf<List<Pair<Int, NoteItem>>?>(null) }
    var menu by remember { mutableStateOf(false) }
    var sheet by rememberSaveable { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val pick = rememberPicturePicker(images.size, intake, { error = null; onPick() }, onPicked) { error = it }
    LaunchedEffect(intake.result) { intake.result?.let { taken -> images = images + taken.images; error = taken.problem?.let(t::error); intake.clear() } }
    val changed = title != note.title || body != note.body || items != note.items || kind != note.kind || labels != note.labels.joinToString(", ") || color != note.color || pinned != note.pinned || calendar != note.calendarId || reminder != note.reminder || locked != note.locked || images != note.images || entry.isNotBlank()
    SideEffect { onChanged(changed || loading) }
    fun close() { if (!busy) { if (changed || loading) discard = true else onDismiss() } }
    fun addEntry() { if (entry.isNotBlank() && items.size < 200) { items = items + NoteItem(text = entry.trim()); entry = "" } }
    val tags = labels.split(',', '،').map(String::trim).filter(String::isNotBlank)
    fun draft(archived: Boolean = note.archived): CalendarNote {
        val points = items.filter { it.text.isNotBlank() } + listOfNotNull(entry.takeIf { it.isNotBlank() && kind == NoteKind.CHECKLIST }?.let { NoteItem(text = it) })
        return note.copy(title = title, body = body, kind = kind, items = points, labels = tags, color = color, pinned = pinned, archived = archived, calendarId = calendar, reminder = reminder, locked = locked, images = images)
    }
    fun save(archived: Boolean = note.archived) { if (loading) error = t("Die Bilder werden noch eingelesen.") else try { onSave(draft(archived).checked()) } catch (e: Exception) { error = t.error(e.message) } }
    fun convert() {
        cleared = null
        val all = items + listOfNotNull(entry.takeIf { it.isNotBlank() }?.let { NoteItem(text = it.trim()) })
        if (kind == NoteKind.TEXT) { if (!NoteConvert.fitsChecklist(body, items)) error = t("Zu lang für eine Checkliste: höchstens 200 Punkte mit je 500 Zeichen.") else { items = NoteConvert.toChecklist(body, items); write(""); kind = NoteKind.CHECKLIST } }
        else if (!NoteConvert.fitsText(body, all)) error = t("Zu lang für eine Textnotiz: höchstens 20.000 Zeichen.")
        else { write(NoteConvert.toText(body, all)); items = emptyList(); entry = ""; kind = NoteKind.TEXT }
    }
    fun lock() { if (de.luma.calendar.integrations.NoteLock.ready(context)) { error = null; sheet = "lock" } else error = t("Zum Sperren zuerst in den Android-Einstellungen eine Displaysperre einrichten.") }
    fun step(id: String, by: Int): Boolean {
        val index = items.indexOfFirst { it.id == id }
        val other = items.getOrNull(index + by) ?: return false
        items = NoteOrder.move(items, items[index], other); return true
    }
    val list = rememberLazyListState()
    val typing = remember { FocusRequester() }
    val home = calendars.firstOrNull { it.id == calendar }?.displayName { t(it) }
    val order = rememberDragOrder(list)
    order.accepts = { _, other -> items.any { it.id == other } }
    order.onMove = { from, to -> items.firstOrNull { it.id == from }?.let { a -> items.firstOrNull { it.id == to }?.let { b -> items = NoteOrder.move(items, a, b) } } }
    val outer = MaterialTheme.colorScheme
    Dialog(onDismissRequest = { close() }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false, securePolicy = if (locked || note.locked) SecureFlagPolicy.SecureOn else SecureFlagPolicy.Inherit)) {
        val fill = Color(color)
        val view = LocalView.current
        SideEffect { (view.parent as? DialogWindowProvider)?.window?.let { window -> androidx.core.view.WindowCompat.getInsetsController(window, view).apply { val light = textOnAccent(fill.toArgb()) == android.graphics.Color.BLACK; isAppearanceLightStatusBars = light; isAppearanceLightNavigationBars = light } } }
        NoteColors(fill) { Surface(Modifier.fillMaxSize(), color = fill, contentColor = LocalContentColor.current) {
            val bare = plainField()
            if (note.locked && !unlocked) LockedNote(note, { close() }, onUnlock) else Column(Modifier.safeDrawingPadding().imePadding(), horizontalAlignment = Alignment.CenterHorizontally) {
                LimitText(1.2f) { Row(Modifier.widthIn(max = 840.dp).fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ close() }, enabled = !busy) { Icon(Icons.Back, t("Zurück")) }
                    Spacer(Modifier.weight(1f))
                    IconButton({ palette = true }, Modifier.size(44.dp).testTag("note-palette"), enabled = !busy) { Icon(Icons.Palette, t("Farbe")) }
                    IconToggleButton(pinned, { pinned = it }, Modifier.size(44.dp).testTag("note-pin"), enabled = !busy, colors = IconButtonDefaults.iconToggleButtonColors(checkedContainerColor = MaterialTheme.colorScheme.secondaryContainer, checkedContentColor = MaterialTheme.colorScheme.onSurface)) { Icon(Icons.Pin, t(if (pinned) "Loslösen" else "Anheften")) }
                    Box {
                        IconButton({ menu = true }, Modifier.size(44.dp).testTag("note-more"), enabled = !busy) { Icon(Icons.More, t("Notizaktionen")) }
                        MaterialTheme(colorScheme = outer) { DropdownMenu(menu, { menu = false }) {
                            fun run(action: () -> Unit) { menu = false; action() }
                            DropdownMenuItem({ Text(t("Bilder hinzufügen") + if (images.isEmpty()) "" else " · ${images.size}/${CalendarNote.MAX_IMAGES}") }, { run(pick) }, Modifier.testTag("note-picture-add"), enabled = !loading && images.size < CalendarNote.MAX_IMAGES, leadingIcon = { Icon(Icons.Picture, null) })
                            DropdownMenuItem({ Text(t(if (kind == NoteKind.TEXT) "In Checkliste umwandeln" else "In Text umwandeln")) }, { run(::convert) }, Modifier.testTag("note-convert"), leadingIcon = { Icon(if (kind == NoteKind.TEXT) Icons.Agenda else Icons.Notes, null) })
                            DropdownMenuItem({ Text(t(if (reminder == null) "Erinnerung setzen" else "Erinnerung ändern")) }, { run { picking = "date" } }, Modifier.testTag("note-reminder"), leadingIcon = { Icon(Icons.Bell, null) })
                            DropdownMenuItem({ Text(t("Etiketten")) }, { run { sheet = "labels" } }, Modifier.testTag("note-labels"), leadingIcon = { Icon(Icons.Tag, null) })
                            DropdownMenuItem({ Column { Text(t("Kalender")); home?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) } } }, { run { sheet = "calendar" } }, Modifier.testTag("note-calendar"), leadingIcon = { Icon(Icons.Calendar, null) })
                            DropdownMenuItem({ Text(t(if (locked) "Sperre aufheben" else "Notiz sperren")) }, { run { if (locked) locked = false else lock() } }, Modifier.testTag("note-lock"), leadingIcon = { Icon(Icons.Lock, null) })
                            if (note.id != 0L) {
                                HorizontalDivider(Modifier.padding(vertical = 4.dp))
                                if (onTransfer != null) DropdownMenuItem({ Text(t("In Aufgabe oder Termin umwandeln")) }, { run(onTransfer) }, Modifier.testTag("note-transfer"), enabled = !changed && !loading, leadingIcon = { Icon(Icons.TaskBox, null) })
                                DropdownMenuItem({ Text(t("Teilen")) }, { run { onShare(draft()) } }, Modifier.testTag("note-share"), enabled = !loading && images == note.images, leadingIcon = { Icon(Icons.Share, null) })
                                DropdownMenuItem({ Text(t(if (note.archived) "Wiederherstellen" else "Archivieren")) }, { run { save(!note.archived) } }, Modifier.testTag("note-archive"), enabled = !loading, leadingIcon = { Icon(Icons.Archive, null) })
                                if (onRemove != null) { MenuLine(); MenuEntry(t("Löschen"), Icons.Delete, "note-delete", danger = true) { run(onRemove) } }
                                Text(t("Letzte Änderung %1\$s", noteMoment(t, Instant.ofEpochMilli(note.updatedAt).atZone(ZoneId.systemDefault()).toLocalDateTime())), Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        } }
                    }
                    Button({ save() }, Modifier.padding(start = 6.dp, end = 4.dp), enabled = !busy && !loading, contentPadding = PaddingValues(horizontal = 14.dp)) { Text(t("Speichern"), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                } }
                if (error != null || remoteError != null) Text(error ?: remoteError!!, Modifier.padding(horizontal = 20.dp, vertical = 8.dp), color = MaterialTheme.colorScheme.error)
                LazyColumn(Modifier.weight(1f).widthIn(max = 840.dp).fillMaxWidth().testTag("note-editor").pointerInput(kind, busy) {
                    detectTapGestures { spot -> if (!busy && spot.y > (list.layoutInfo.visibleItemsInfo.lastOrNull()?.let { it.offset + it.size } ?: 0)) runCatching { typing.requestFocus() } }
                }, list, contentPadding = PaddingValues(bottom = 24.dp)) {
                    item(key = "title".hashCode()) { TextField(title, { title = it.take(200) }, Modifier.fillMaxWidth().testTag("note-title"), placeholder = { Text(t("Titel"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) }, textStyle = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), singleLine = true, enabled = !busy, colors = bare) }
                    reminder?.let(LocalDateTime::parse)?.let { moment -> item(key = "reminder".hashCode()) { Row(Modifier.padding(horizontal = 16.dp).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest).testTag("note-reminder-chip"), verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f, fill = false).clickable(enabled = !busy, role = Role.Button) { picking = "date" }.heightIn(min = 44.dp).padding(start = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                            Icon(Icons.Bell, t("Erinnerung"), Modifier.size(18.dp)); Text(noteMoment(t, moment) + if (moment <= LocalDateTime.now()) " · " + t("Vorbei") else "", style = MaterialTheme.typography.labelLarge)
                        }
                        IconButton({ reminder = null }, Modifier.size(44.dp).testTag("note-reminder-clear"), enabled = !busy) { Icon(Icons.Close, t("Erinnerung entfernen"), Modifier.size(18.dp)) }
                    } } }
                    item(key = "body".hashCode()) { TextField(field, { next -> field = if (next.text.length <= 20000) next else next.text.take(20000).let { TextFieldValue(it, TextRange(minOf(next.selection.end, it.length))) } }, Modifier.fillMaxWidth().then(if (kind == NoteKind.TEXT) Modifier.focusRequester(typing) else Modifier).testTag("note-body"), placeholder = { Text(t("Inhalt")) }, minLines = if (kind == NoteKind.TEXT) 3 else 1, enabled = !busy, colors = bare) }
                    if (images.isNotEmpty()) item(key = "pictures".hashCode()) { PictureStrip(images, busy, { viewing = it }) { image -> images = images - image } }
                    if (kind == NoteKind.CHECKLIST) {
                        items(items, key = { it.id }) { item ->
                            Row(Modifier.animateItem(placementSpec = order.glide(item.id)).dragged(order, item.id).fillMaxWidth().padding(end = 4.dp).testTag("note-row-${item.id}"), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(width = 40.dp, height = 48.dp).dragHandle(order, item.id, !busy).testTag("note-drag-${item.id}").semantics {
                                    contentDescription = t("Verschieben") + ": " + item.text
                                    customActions = listOf(CustomAccessibilityAction(t("Nach oben")) { step(item.id, -1) }, CustomAccessibilityAction(t("Nach unten")) { step(item.id, 1) })
                                }, contentAlignment = Alignment.Center) { Icon(Icons.Drag, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                                Checkbox(item.checked, { checked -> items = items.map { if (it.id == item.id) it.copy(checked = checked) else it } }, Modifier.semantics { contentDescription = item.text }, enabled = !busy)
                                TextField(item.text, { value -> items = items.map { if (it.id == item.id) it.copy(text = value.take(500)) else it } }, Modifier.weight(1f), enabled = !busy, colors = bare,
                                    textStyle = MaterialTheme.typography.bodyLarge.copy(textDecoration = if (item.checked) TextDecoration.LineThrough else null))
                                IconButton({ items = items.filterNot { it.id == item.id } }, Modifier.size(40.dp), enabled = !busy) { Icon(Icons.Close, t("Eintrag entfernen"), Modifier.size(20.dp)) }
                            }
                        }
                        item { Row(Modifier.padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            TextField(entry, { entry = it.take(500) }, Modifier.weight(1f).focusRequester(typing).testTag("note-new-item"), placeholder = { Text(t("Eintrag hinzufügen")) }, singleLine = true, enabled = !busy, colors = bare, leadingIcon = { Icon(Icons.Add, null) },
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next), keyboardActions = KeyboardActions(onNext = { addEntry() }))
                            IconButton({ addEntry() }, enabled = !busy && entry.isNotBlank() && items.size < 200, modifier = Modifier.testTag("note-add-item")) { Icon(Icons.Check, t("Eintrag hinzufügen")) }
                        } }
                        if (items.any { it.checked } || cleared != null) item { FlowRow(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (items.any { it.checked }) {
                                TextButton({ items = NoteConvert.checkedLast(items) }, enabled = !busy) { Text(t("Erledigte nach unten")) }
                                TextButton({ val left = NoteConvert.withoutChecked(items); cleared = items.mapIndexedNotNull { index, item -> if (left.none { it.id == item.id }) index to item else null }; items = left }, Modifier.testTag("note-clear-checked"), enabled = !busy) { Text(t("Erledigte löschen")) }
                            } else cleared?.let { before -> TextButton({ items = items.toMutableList().apply { before.forEach { (index, item) -> if (size < 200) add(index.coerceAtMost(size), item) } }; cleared = null }, Modifier.testTag("note-clear-undo"), enabled = !busy) { Text(t("Rückgängig")) } }
                        } }
                    }
                    if (tags.isNotEmpty() || locked || calendar != defaultCalendar) item(key = "facts".hashCode()) { FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        tags.forEach { NoteFact(Icons.Tag, it, !busy) { sheet = "labels" } }
                        if (calendar != defaultCalendar && home != null) NoteFact(Icons.Calendar, home, !busy) { sheet = "calendar" }
                        if (locked) NoteFact(Icons.Lock, t("Gesperrt"), !busy, Modifier.testTag("note-locked-fact")) { sheet = "lock" }
                    } }
                }
            }
        } }
        viewing?.takeIf { it in images.indices && (unlocked || !note.locked) }?.let { index -> PictureViewer(images, index, locked || note.locked) { viewing = null } }
        val base = reminder?.let(LocalDateTime::parse) ?: LocalDateTime.now().plusHours(1).withMinute(0).withSecond(0).withNano(0)
        when (val step = picking) {
            null -> Unit
            "date" -> DatePickerDialog(maxOf(base.toLocalDate(), LocalDate.now()), { picking = null }) { picking = it.toString() }
            else -> TimeDialog(t("Erinnerung"), base.toLocalTime(), { picking = null }) { reminder = LocalDate.parse(step).atTime(it.withSecond(0).withNano(0)).toString(); picking = null }
        }
    }
    if (unlocked || !note.locked) when (sheet) {
        "labels" -> LabelDialog(labels, allLabels, locked || note.locked, { sheet = null }) { labels = it; sheet = null }
        "calendar" -> AlertDialog({ sheet = null }, title = { Text(t("Kalender")) }, text = { Column(Modifier.verticalScroll(rememberScrollState()).selectableGroup()) { calendars.forEach { c ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).selectable(calendar == c.id, role = Role.RadioButton) { calendar = c.id; sheet = null }.heightIn(min = 48.dp).padding(horizontal = 4.dp).testTag("note-calendar-${c.id}"), verticalAlignment = Alignment.CenterVertically) {
                RadioButton(calendar == c.id, null); Text(c.displayName { t(it) }, Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodyLarge)
            } } } }, confirmButton = { TextButton({ sheet = null }) { Text(t("Schließen")) } })
        "lock" -> AlertDialog({ sheet = null }, icon = { Icon(Icons.Lock, null) }, title = { Text(t(if (locked) "Gesperrt" else "Notiz sperren")) },
            text = { Text(t("Öffnet nur mit Fingerabdruck, Gesicht oder Geräte-PIN, das Widget zeigt nur den Titel. Der Inhalt wird versteckt, nicht verschlüsselt; Sicherungen enthalten ihn lesbar.")) },
            confirmButton = { TextButton({ locked = !locked; sheet = null }, Modifier.testTag("note-lock-confirm")) { Text(t(if (locked) "Sperre aufheben" else "Sperren")) } }, dismissButton = { TextButton({ sheet = null }) { Text(t("Abbrechen")) } })
    }
    if (palette) ColorSheet(color, { palette = false }, live = { color = it })
    if (discard) DiscardChangesDialog(onDismiss, { discard = false }, onSave = { discard = false; save() })
}

@Composable private fun NoteFact(icon: ImageVector, text: String, enabled: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(modifier.clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest).clickable(enabled = enabled, role = Role.Button, onClick = onClick).heightIn(min = 32.dp).padding(horizontal = 12.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(15.dp)); Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun LabelDialog(value: String, known: List<String>, secure: Boolean, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    val t = texts()
    var text by rememberSaveable { mutableStateOf(value) }
    val chosen = text.split(',', '،').map(String::trim).filter(String::isNotBlank)
    AlertDialog(onDismiss, modifier = Modifier.fieldDialog(), properties = if (secure) SecureFieldDialog else FieldDialog, title = { Text(t("Etiketten")) }, text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(text, { text = it.take(420) }, Modifier.fillMaxWidth().testTag("note-labels-field"), placeholder = { Text(t("Etiketten (mit Komma trennen)")) }, shape = RoundedCornerShape(16.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { known.forEach { label -> ChoiceChip(label in chosen, { text = (if (label in chosen) chosen - label else chosen + label).joinToString(", ").take(420) }, { Text(label) }) } }
    } }, confirmButton = { TextButton({ onDone(text) }, Modifier.testTag("note-labels-done")) { Text(t("Übernehmen")) } }, dismissButton = { TextButton(onDismiss) { Text(t("Abbrechen")) } })
}

@Composable private fun LockedNote(note: CalendarNote, onBack: () -> Unit, onUnlock: () -> Unit) {
    val t = texts()
    Column(Modifier.fillMaxSize().safeDrawingPadding().testTag("note-locked"), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().padding(4.dp)) { IconButton(onBack) { Icon(Icons.Back, t("Zurück")) } }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Lock, null, Modifier.size(48.dp))
            Text(note.title.ifBlank { t(note.untitled) }, style = MaterialTheme.typography.titleLarge, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            Button(onUnlock, Modifier.testTag("note-unlock")) { Text(t("Entsperren")) }
        }
    }
}

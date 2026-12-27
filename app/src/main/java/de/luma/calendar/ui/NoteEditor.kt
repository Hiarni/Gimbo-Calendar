package de.luma.calendar.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.*
import de.luma.calendar.i18n.*
import de.luma.calendar.model.*
import de.luma.calendar.integrations.PictureIntake
import java.time.*

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun NoteEditor(note: CalendarNote, calendars: List<UserCalendar>, busy: Boolean, remoteError: String?, onDismiss: () -> Unit, onSave: (CalendarNote) -> Unit, onChanged: (Boolean) -> Unit = {}, onShare: (CalendarNote) -> Unit = {}, onRemove: (() -> Unit)? = null, onTransfer: (() -> Unit)? = null, unlocked: Boolean = true, onUnlock: () -> Unit = {}, intake: PictureIntake, onPick: () -> Unit = {}, onPicked: () -> Unit = {}) {
    val t = texts()
    var title by rememberSaveable { mutableStateOf(note.title) }
    var body by rememberSaveable { mutableStateOf(note.body) }
    var labels by rememberSaveable { mutableStateOf(note.labels.joinToString(", ")) }
    var items by rememberSaveable { mutableStateOf(note.items) }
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
    var menu by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val pick = rememberPicturePicker(images.size, intake, { error = null; onPick() }, onPicked) { error = it }
    LaunchedEffect(intake.result) { intake.result?.let { taken -> images = images + taken.images; error = taken.problem?.let(t::error); intake.clear() } }
    val changed = title != note.title || body != note.body || items != note.items || kind != note.kind || labels != note.labels.joinToString(", ") || color != note.color || pinned != note.pinned || calendar != note.calendarId || reminder != note.reminder || locked != note.locked || images != note.images || entry.isNotBlank()
    SideEffect { onChanged(changed || loading) }
    fun close() { if (!busy) { if (changed || loading) discard = true else onDismiss() } }
    fun addEntry() { if (entry.isNotBlank() && items.size < 200) { items = items + NoteItem(text = entry.trim()); entry = "" } }
    fun draft(archived: Boolean = note.archived): CalendarNote {
        val points = items.filter { it.text.isNotBlank() } + listOfNotNull(entry.takeIf { it.isNotBlank() && kind == NoteKind.CHECKLIST }?.let { NoteItem(text = it) })
        return note.copy(title = title, body = body, kind = kind, items = points, labels = labels.split(',', '،').map(String::trim).filter(String::isNotBlank), color = color, pinned = pinned, archived = archived, calendarId = calendar, reminder = reminder, locked = locked, images = images)
    }
    fun save(archived: Boolean = note.archived) { if (loading) error = t("Die Bilder werden noch eingelesen.") else try { onSave(draft(archived).checked()) } catch (e: Exception) { error = t.error(e.message) } }
    fun convert() {
        val all = items + listOfNotNull(entry.takeIf { it.isNotBlank() }?.let { NoteItem(text = it.trim()) })
        if (kind == NoteKind.TEXT) { if (!NoteConvert.fitsChecklist(body, items)) error = t("Zu lang für eine Checkliste: höchstens 200 Punkte mit je 500 Zeichen.") else { items = NoteConvert.toChecklist(body, items); body = ""; kind = NoteKind.CHECKLIST } }
        else if (!NoteConvert.fitsText(body, all)) error = t("Zu lang für eine Textnotiz: höchstens 20.000 Zeichen.")
        else { body = NoteConvert.toText(body, all); items = emptyList(); entry = ""; kind = NoteKind.TEXT }
    }
    fun step(id: String, by: Int): Boolean {
        val index = items.indexOfFirst { it.id == id }
        val other = items.getOrNull(index + by) ?: return false
        items = NoteOrder.move(items, items[index], other); return true
    }
    val list = rememberLazyListState()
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
                Row(Modifier.widthIn(max = 840.dp).fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ close() }, enabled = !busy) { Icon(Icons.Back, t("Zurück")) }
                    Spacer(Modifier.weight(1f))
                    IconButton({ convert() }, Modifier.size(44.dp).testTag("note-convert"), enabled = !busy) { Icon(if (kind == NoteKind.TEXT) Icons.Agenda else Icons.Notes, t(if (kind == NoteKind.TEXT) "In Checkliste umwandeln" else "In Text umwandeln")) }
                    IconButton({ palette = !palette }, Modifier.size(44.dp).testTag("note-palette"), enabled = !busy) { Icon(Icons.Palette, t("Farbe")) }
                    IconToggleButton(pinned, { pinned = it }, Modifier.size(44.dp).testTag("note-pin"), enabled = !busy, colors = IconButtonDefaults.iconToggleButtonColors(checkedContainerColor = MaterialTheme.colorScheme.secondaryContainer, checkedContentColor = MaterialTheme.colorScheme.onSurface)) { Icon(Icons.Pin, t(if (pinned) "Loslösen" else "Anheften")) }
                    if (note.id != 0L) Box {
                        IconButton({ menu = true }, Modifier.size(44.dp).testTag("note-more"), enabled = !busy) { Icon(Icons.More, t("Notizaktionen")) }
                        MaterialTheme(colorScheme = outer) { DropdownMenu(menu, { menu = false }) {
                            DropdownMenuItem({ Text(t("Teilen")) }, { menu = false; onShare(draft()) }, Modifier.testTag("note-share"), enabled = !loading && images == note.images, leadingIcon = { Icon(Icons.Share, null) })
                            if (onTransfer != null) DropdownMenuItem({ Text(t("In Aufgabe oder Termin umwandeln")) }, { menu = false; onTransfer() }, Modifier.testTag("note-transfer"), enabled = !changed && !loading, leadingIcon = { Icon(Icons.Check, null) })
                            DropdownMenuItem({ Text(t(if (note.archived) "Wiederherstellen" else "Archivieren")) }, { menu = false; save(!note.archived) }, Modifier.testTag("note-archive"), enabled = !loading, leadingIcon = { Icon(Icons.Archive, null) })
                            if (onRemove != null) DropdownMenuItem({ Text(t("Entfernen")) }, { menu = false; onRemove() }, leadingIcon = { Icon(Icons.Delete, null) })
                        } }
                    }
                    Button({ save() }, Modifier.padding(start = 6.dp, end = 4.dp), enabled = !busy && !loading, contentPadding = PaddingValues(horizontal = 14.dp)) { Text(t("Speichern"), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
                if (error != null || remoteError != null) Text(error ?: remoteError!!, Modifier.padding(horizontal = 20.dp, vertical = 8.dp), color = MaterialTheme.colorScheme.error)
                if (palette) Surface(Modifier.widthIn(max = 840.dp).fillMaxWidth().padding(horizontal = 12.dp).heightIn(max = 260.dp), shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest) { Box(Modifier.verticalScroll(rememberScrollState()).padding(14.dp)) { ColorPicker(color, !busy) { color = it } } }
                LazyColumn(Modifier.weight(1f).widthIn(max = 840.dp).testTag("note-editor"), list, contentPadding = PaddingValues(bottom = 24.dp)) {
                    item(key = "title".hashCode()) { TextField(title, { title = it.take(200) }, Modifier.fillMaxWidth().testTag("note-title"), placeholder = { Text(t("Titel"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) }, textStyle = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), singleLine = true, enabled = !busy, colors = bare) }
                    item(key = "body".hashCode()) { TextField(body, { body = it.take(20000) }, Modifier.fillMaxWidth().testTag("note-body"), placeholder = { Text(t("Inhalt")) }, minLines = if (kind == NoteKind.TEXT) 8 else 1, enabled = !busy, colors = bare) }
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
                            TextField(entry, { entry = it.take(500) }, Modifier.weight(1f).testTag("note-new-item"), placeholder = { Text(t("Eintrag hinzufügen")) }, singleLine = true, enabled = !busy, colors = bare, leadingIcon = { Icon(Icons.Add, null) },
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next), keyboardActions = KeyboardActions(onNext = { addEntry() }))
                            IconButton({ addEntry() }, enabled = !busy && entry.isNotBlank() && items.size < 200, modifier = Modifier.testTag("note-add-item")) { Icon(Icons.Check, t("Eintrag hinzufügen")) }
                        } }
                        if (items.any { it.checked }) item { FlowRow(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton({ items = NoteConvert.checkedLast(items) }, enabled = !busy) { Text(t("Erledigte nach unten")) }
                            TextButton({ items = NoteConvert.withoutChecked(items) }, Modifier.testTag("note-clear-checked"), enabled = !busy) { Text(t("Erledigte entfernen")) }
                        } }
                    }
                    item { HorizontalDivider(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) }
                    item { Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(enabled = !busy, role = Role.Button) { picking = "date" }.heightIn(min = 52.dp).padding(start = 16.dp, end = 4.dp).testTag("note-reminder"), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Bell, null, Modifier.size(22.dp))
                        val moment = reminder?.let(LocalDateTime::parse)
                        Text(moment?.let { noteMoment(t, it) + if (it <= LocalDateTime.now()) " · " + t("Vorbei") else "" } ?: t("Erinnerung setzen"), Modifier.weight(1f).padding(start = 14.dp), style = MaterialTheme.typography.bodyLarge)
                        if (moment != null) IconButton({ reminder = null }, Modifier.testTag("note-reminder-clear"), enabled = !busy) { Icon(Icons.Close, t("Erinnerung entfernen"), Modifier.size(20.dp)) }
                    } }
                    item { TextField(labels, { labels = it.take(420) }, Modifier.fillMaxWidth(), placeholder = { Text(t("Etiketten (mit Komma trennen)")) }, leadingIcon = { Icon(Icons.Tag, null, Modifier.size(22.dp)) }, enabled = !busy, colors = bare) }
                    item { FlowRow(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { calendars.forEach { c -> FilterChip(calendar == c.id, { calendar = c.id }, { Text(c.displayName { t(it) }) }, enabled = !busy) } } }
                    item { PictureAdder(images.size, !busy && !loading, pick) }
                    item { Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).toggleable(locked, enabled = !busy, role = Role.Switch) { on ->
                        if (!on || de.luma.calendar.integrations.NoteLock.ready(view.context)) { locked = on; error = null } else error = t("Zum Sperren zuerst in den Android-Einstellungen eine Displaysperre einrichten.")
                    }.heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 6.dp).testTag("note-lock"), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Lock, null, Modifier.size(22.dp))
                        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                            Text(t("Notiz sperren"), style = MaterialTheme.typography.bodyLarge)
                            if (locked) Text(t("Öffnet nur mit Fingerabdruck, Gesicht oder Geräte-PIN, das Widget zeigt nur den Titel. Der Inhalt wird versteckt, nicht verschlüsselt; Sicherungen enthalten ihn lesbar."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(locked, null, enabled = !busy)
                    } }
                    if (note.id != 0L) item { Text(t("Letzte Änderung %1\$s", noteMoment(t, Instant.ofEpochMilli(note.updatedAt).atZone(ZoneId.systemDefault()).toLocalDateTime())), Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.labelMedium, textAlign = androidx.compose.ui.text.style.TextAlign.End, color = MaterialTheme.colorScheme.onSurfaceVariant) }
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
    if (discard) DiscardChangesDialog(onDismiss, { discard = false }, onSave = { discard = false; save() })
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

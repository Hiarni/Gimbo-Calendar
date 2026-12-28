package de.luma.calendar.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.luma.calendar.i18n.*
import de.luma.calendar.model.*
import java.time.LocalDateTime

@Composable internal fun NoteColors(fill: Color, content: @Composable () -> Unit) {
    val ink = textInk(TextArea.NOTES, fill) ?: Color(textOnAccent(fill.toArgb()))
    val scheme = MaterialTheme.colorScheme
    fun tone(alpha: Float) = ink.copy(alpha = alpha).compositeOver(fill)
    MaterialTheme(colorScheme = scheme.copy(primary = ink, onPrimary = fill, surface = fill, onSurface = ink, onSurfaceVariant = tone(.85f), outline = tone(.6f), outlineVariant = tone(.3f), secondaryContainer = tone(.18f), onSecondaryContainer = ink,
        surfaceContainerHighest = tone(.12f), surfaceContainerHigh = tone(.08f), error = Color(readableAccent(scheme.error.toArgb(), fill.toArgb())))) { CompositionLocalProvider(LocalContentColor provides ink, content = content) }
}

internal fun noteMoment(t: Texts, value: LocalDateTime, today: java.time.LocalDate = java.time.LocalDate.now()): String =
    value.format(Formats.pattern(t.locale, if (value.year == today.year) "MMMEd" else "yMMMEd")) + ", " + value.format(Formats.time(t.context, t.locale))

internal enum class NoteAction { PIN, COLOR, REMIND, ARCHIVE, TRANSFER, SHARE, DELETE }
internal data class NoteLimits(val lines: Int, val items: Int)
internal fun noteLimits(size: NoteSize, grid: Boolean, kind: NoteKind) = when (size) {
    NoteSize.SMALL -> NoteLimits(0, 0)
    NoteSize.LARGE -> NoteLimits(60, 60)
    NoteSize.MEDIUM, NoteSize.WIDE -> if (grid) NoteLimits(if (kind == NoteKind.TEXT) 8 else 3, 5) else NoteLimits(3, 3)
}

@Composable internal fun NoteCard(note: CalendarNote, grid: Boolean, narrow: Boolean, busy: Boolean, order: DragOrder, selection: Selection<Long>, modifier: Modifier, open: () -> Unit, toggle: (String) -> Unit, step: (Int) -> Unit, onSize: (NoteSize) -> Unit, run: (NoteAction) -> Unit) {
    val t = texts()
    var menu by remember { mutableStateOf(false) }
    val outer = MaterialTheme.colorScheme
    val fill = Color(note.color)
    val move by rememberUpdatedState(step)
    val selecting = selection.active; val selected = note.id in selection
    var sizing by remember { mutableStateOf(false) }
    val limits = noteLimits(note.size, grid, note.kind); val small = note.size == NoteSize.SMALL
    val more: @Composable () -> Unit = { if (selecting) Box(Modifier.size(if (narrow) 32.dp else 40.dp), Alignment.Center) { Icon(if (selected) Icons.Select else Icons.Circle, null, Modifier.size(22.dp)) } else Box {
        IconButton({ menu = true }, Modifier.size(if (narrow) 32.dp else 40.dp).testTag("note-menu-${note.id}")) { Icon(Icons.More, t("Notizaktionen"), Modifier.size(20.dp)) }
        MaterialTheme(colorScheme = outer) { DropdownMenu(menu, { menu = false; sizing = false }) {
            fun done(action: NoteAction) { menu = false; run(action) }
            if (sizing) NoteSize.entries.forEach { size -> DropdownMenuItem({ Text(t(size.label)) }, { menu = false; sizing = false; onSize(size) }, Modifier.testTag("note-size-${size.name}"), enabled = !busy, trailingIcon = { if (size == note.size) Icon(Icons.Check, null, Modifier.size(18.dp)) }) }
            else {
                MenuEntry(t(if (note.pinned) "Loslösen" else "Anheften"), Icons.Pin, enabled = !busy) { done(NoteAction.PIN) }
                MenuEntry(t("Farbe"), Icons.Palette, "note-color", enabled = !busy) { done(NoteAction.COLOR) }
                MenuEntry(t("Größe") + " · " + t(note.size.label), Icons.Ruler, "note-size") { sizing = true }
                MenuEntry(t(if (note.reminder == null) "Erinnerung setzen" else "Erinnerung ändern"), Icons.Bell, "note-remind", enabled = !busy) { done(NoteAction.REMIND) }
                MenuEntry(t(if (note.archived) "Wiederherstellen" else "Archivieren"), Icons.Archive, enabled = !busy) { done(NoteAction.ARCHIVE) }
                MenuEntry(t("In Aufgabe oder Termin umwandeln"), Icons.TaskBox, "note-transfer-${note.id}", enabled = !busy) { done(NoteAction.TRANSFER) }
                MenuEntry(t("Teilen"), Icons.Share) { done(NoteAction.SHARE) }
                MenuEntry(t("Auswählen"), Icons.Select, "note-select") { menu = false; selection.toggle(note.id) }
                MenuLine()
                MenuEntry(t("Löschen"), Icons.Delete, "note-delete", danger = true, enabled = !busy) { done(NoteAction.DELETE) }
            }
        } }
    } }
    val signs: @Composable () -> Unit = {
        if (note.locked) Icon(Icons.Lock, t("Gesperrt"), Modifier.padding(end = 6.dp).size(16.dp))
        if (small && note.reminder?.let { LocalDateTime.parse(it) > LocalDateTime.now() } == true) Icon(Icons.Bell, t("Erinnerung"), Modifier.padding(end = 6.dp).size(16.dp))
        if (note.pinned) Icon(Icons.Pin, t("Angeheftet"), Modifier.size(16.dp))
    }
    NoteColors(fill) {
        Surface(onClick = { if (order.key == null) { if (selecting) selection.toggle(note.id) else open() } }, border = if (selected) androidx.compose.foundation.BorderStroke(3.dp, outer.primary) else null, shape = RoundedCornerShape(14.dp), color = fill, contentColor = LocalContentColor.current,
            modifier = modifier.fillMaxWidth().dragged(order, note.id).dragOnHold(order, note.id, !selecting) { selection.toggle(note.id) }.chosen(selected).testTag("note-${note.id}").semantics {
                customActions = listOf(CustomAccessibilityAction(t("Auswählen")) { selection.toggle(note.id); true }, CustomAccessibilityAction(t("Nach oben")) { move(-1); true }, CustomAccessibilityAction(t("Nach unten")) { move(1); true })
            }) {
            Column(Modifier.padding(start = if (narrow) 10.dp else 14.dp, top = if (narrow) 10.dp else 4.dp, bottom = if (narrow) 2.dp else if (small) 4.dp else 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                val lines = if (note.locked) emptyList() else note.body.lines().filter(String::isNotBlank)
                val title = note.title.ifBlank { lines.firstOrNull() ?: t(note.untitled) }
                val body = if (note.title.isBlank()) lines.drop(1).joinToString("\n") else if (note.locked) "" else note.body.trim()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, Modifier.weight(1f), style = if (narrow) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = if (narrow || note.size == NoteSize.LARGE) 4 else if (grid) 2 else 1, overflow = TextOverflow.Ellipsis)
                    if (!narrow) { signs(); more() }
                }
                Column(Modifier.padding(end = if (narrow) 10.dp else 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (!small) CardPictures(note, grid)
                    if (body.isNotBlank() && limits.lines > 0) Text(body, maxLines = limits.lines, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                    val shown = NoteConvert.checkedLast(if (note.locked) emptyList() else note.items).take(limits.items)
                    shown.forEach { item ->
                        Row(Modifier.fillMaxWidth().heightIn(min = 36.dp).clip(RoundedCornerShape(8.dp)).toggleable(item.checked, enabled = !busy && !selecting, role = Role.Checkbox) { if (order.key == null) toggle(item.id) }
                            .testTag("note-item-${note.id}-${item.id}").semantics { contentDescription = item.text }, verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(item.checked, null, enabled = !busy)
                            Text(item.text, Modifier.padding(start = 6.dp), style = MaterialTheme.typography.bodyMedium, maxLines = if (note.size == NoteSize.LARGE) 6 else 2, overflow = TextOverflow.Ellipsis,
                                textDecoration = if (item.checked) TextDecoration.LineThrough else null, color = if (item.checked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                        }
                    }
                    val moment = note.reminder?.let(LocalDateTime::parse)?.takeIf { it > LocalDateTime.now() && !note.archived && !small }
                    val done = note.items.count { it.checked }
                    val facts = listOfNotNull(if (note.items.isEmpty() || note.locked) null else t("%1\$s von %2\$s erledigt", done, note.items.size) + if (note.items.size > shown.size) " · +" + (note.items.size - shown.size) else "",
                        note.labels.takeIf { it.isNotEmpty() }?.joinToString(" ") { "#$it" })
                    if (moment != null) Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Bell, t("Erinnerung"), Modifier.size(14.dp))
                        Text(noteMoment(t, moment), Modifier.padding(start = 6.dp), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (facts.isNotEmpty() && (!small || note.items.isNotEmpty())) Text(facts.joinToString(" · "), Modifier.padding(top = 2.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (narrow) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { signs(); Spacer(Modifier.weight(1f)); more() }
            }
        }
    }
}

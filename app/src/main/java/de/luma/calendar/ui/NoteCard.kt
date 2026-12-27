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

@Composable internal fun NoteCard(note: CalendarNote, grid: Boolean, busy: Boolean, order: DragOrder, modifier: Modifier, open: () -> Unit, toggle: (String) -> Unit, pin: () -> Unit, archive: () -> Unit, share: () -> Unit, remove: () -> Unit, transfer: () -> Unit, step: (Int) -> Unit) {
    val t = texts()
    var menu by remember { mutableStateOf(false) }
    val outer = MaterialTheme.colorScheme
    val fill = Color(note.color)
    val move by rememberUpdatedState(step)
    NoteColors(fill) {
        Surface(onClick = { if (order.key == null) open() }, shape = RoundedCornerShape(14.dp), color = fill, contentColor = LocalContentColor.current,
            modifier = modifier.fillMaxWidth().dragged(order, note.id).dragOnHold(order, note.id, !busy) { menu = true }.testTag("note-${note.id}").semantics {
                customActions = listOf(CustomAccessibilityAction(t("Nach oben")) { move(-1); true }, CustomAccessibilityAction(t("Nach unten")) { move(1); true })
            }) {
            Column(Modifier.padding(start = 14.dp, top = 4.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                val lines = if (note.locked) emptyList() else note.body.lines().filter(String::isNotBlank)
                val title = note.title.ifBlank { lines.firstOrNull() ?: t(note.untitled) }
                val body = if (note.title.isBlank()) lines.drop(1).joinToString("\n") else if (note.locked) "" else note.body.trim()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = if (grid) 2 else 1, overflow = TextOverflow.Ellipsis)
                    if (note.locked) Icon(Icons.Lock, t("Gesperrt"), Modifier.padding(end = 6.dp).size(16.dp))
                    if (note.pinned) Icon(Icons.Pin, t("Angeheftet"), Modifier.size(16.dp))
                    Box {
                        IconButton({ menu = true }, Modifier.size(40.dp)) { Icon(Icons.More, t("Notizaktionen"), Modifier.size(20.dp)) }
                        MaterialTheme(colorScheme = outer) { DropdownMenu(menu, { menu = false }) {
                            DropdownMenuItem({ Text(t(if (note.pinned) "Loslösen" else "Anheften")) }, { menu = false; pin() }, enabled = !busy, leadingIcon = { Icon(Icons.Pin, null) })
                            DropdownMenuItem({ Text(t(if (note.archived) "Wiederherstellen" else "Archivieren")) }, { menu = false; archive() }, enabled = !busy, leadingIcon = { Icon(Icons.Archive, null) })
                            DropdownMenuItem({ Text(t("In Aufgabe oder Termin umwandeln")) }, { menu = false; transfer() }, Modifier.testTag("note-transfer-${note.id}"), enabled = !busy, leadingIcon = { Icon(Icons.Check, null) })
                            DropdownMenuItem({ Text(t("Teilen")) }, { menu = false; share() }, leadingIcon = { Icon(Icons.Share, null) })
                            DropdownMenuItem({ Text(t("Entfernen")) }, { menu = false; remove() }, enabled = !busy, leadingIcon = { Icon(Icons.Delete, null) })
                        } }
                    }
                }
                Column(Modifier.padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    CardPictures(note, grid)
                    if (body.isNotBlank()) Text(body, maxLines = if (grid && note.kind == NoteKind.TEXT) 8 else 3, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                    val shown = NoteConvert.checkedLast(if (note.locked) emptyList() else note.items).take(if (grid) 5 else 3)
                    shown.forEach { item ->
                        Row(Modifier.fillMaxWidth().heightIn(min = 36.dp).clip(RoundedCornerShape(8.dp)).toggleable(item.checked, enabled = !busy, role = Role.Checkbox) { if (order.key == null) toggle(item.id) }
                            .testTag("note-item-${note.id}-${item.id}").semantics { contentDescription = item.text }, verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(item.checked, null, enabled = !busy)
                            Text(item.text, Modifier.padding(start = 6.dp), style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                textDecoration = if (item.checked) TextDecoration.LineThrough else null, color = if (item.checked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                        }
                    }
                    val moment = note.reminder?.let(LocalDateTime::parse)?.takeIf { it > LocalDateTime.now() && !note.archived }
                    val done = note.items.count { it.checked }
                    val facts = listOfNotNull(if (note.items.isEmpty() || note.locked) null else t("%1\$s von %2\$s erledigt", done, note.items.size) + if (note.items.size > shown.size) " · +" + (note.items.size - shown.size) else "",
                        note.labels.takeIf { it.isNotEmpty() }?.joinToString(" ") { "#$it" })
                    if (moment != null) Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Bell, t("Erinnerung"), Modifier.size(14.dp))
                        Text(noteMoment(t, moment), Modifier.padding(start = 6.dp), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (facts.isNotEmpty()) Text(facts.joinToString(" · "), Modifier.padding(top = 2.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

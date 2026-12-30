package de.luma.calendar.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import de.luma.calendar.*
import de.luma.calendar.i18n.*
import de.luma.calendar.model.*

@Stable internal class Selection<T : Any>(initial: List<T> = emptyList()) {
    var chosen by mutableStateOf(initial.toSet()); private set
    val active get() = chosen.isNotEmpty()
    operator fun contains(item: T) = item in chosen
    fun toggle(item: T) { chosen = if (item in chosen) chosen - item else chosen + item }
    fun all(items: Collection<T>) { chosen = if (chosen.containsAll(items)) emptySet() else items.toSet() }
    fun retain(items: Collection<T>) { val left = chosen intersect items.toSet(); if (left.size != chosen.size) chosen = left }
    fun clear() { chosen = emptySet() }
}

@Composable internal fun <T : Any> rememberSelection(): Selection<T> = rememberSaveable(saver = listSaver<Selection<T>, T>({ it.chosen.toList() }, { Selection(it) })) { Selection() }

internal val LocalSelecting = staticCompositionLocalOf<MutableState<Boolean>> { mutableStateOf(false) }

@Composable internal fun <T : Any> SelectionScope(selection: Selection<T>, present: Collection<T>?) {
    val selecting = LocalSelecting.current
    BackHandler(selection.active) { selection.clear() }
    LaunchedEffect(present) { if (present != null) selection.retain(present) }
    if (selection.active) DisposableEffect(Unit) { selecting.value = true; onDispose { selecting.value = false } }
}

@Composable internal fun <T : Any> SelectionHead(selection: Selection<T>, shown: Collection<T>, head: @Composable () -> Unit) = Box {
    val t = texts()
    Box(if (selection.active) Modifier.alpha(0f).clearAndSetSemantics { } else Modifier) { head() }
    if (selection.active) Surface(Modifier.matchParentSize().testTag("selection-bar"), color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer) {
        LimitText(1.2f) { Row(Modifier.fillMaxSize().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ selection.clear() }, Modifier.testTag("selection-close")) { Icon(Icons.Close, t("Auswahl beenden")) }
            Text(t("%1\$s ausgewählt", selection.chosen.size), Modifier.weight(1f).padding(start = 4.dp).semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            TextButton({ selection.all(shown) }, Modifier.testTag("selection-all"), colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onPrimaryContainer)) { Text(t(if (selection.chosen.containsAll(shown)) "Keine" else "Alle"), maxLines = 1) }
        } }
    }
}

internal class BarAction(val label: String, val icon: ImageVector, val tag: String, val danger: Boolean = false, val choices: List<Pair<String, () -> Unit>> = emptyList(), val run: () -> Unit = {})

@Composable internal fun SelectionActions(enabled: Boolean, actions: List<BarAction>) {
    Surface(Modifier.fillMaxWidth().testTag("selection-actions"), color = MaterialTheme.colorScheme.surfaceContainer) {
        LimitText(1.15f) { Column {
            if (lightTheme()) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp), horizontalArrangement = Arrangement.Center) {
                actions.forEach { action ->
                    var menu by remember(action.tag) { mutableStateOf(false) }
                    val ink = if (action.danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                    Box(Modifier.weight(1f, fill = false).widthIn(max = 140.dp)) {
                        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(enabled, role = Role.Button) { if (action.choices.isEmpty()) action.run() else menu = true }.heightIn(min = 56.dp).padding(horizontal = 2.dp, vertical = 6.dp).alpha(if (enabled) 1f else .5f).testTag("selection-${action.tag}"),
                            Arrangement.spacedBy(4.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
                            Icon(action.icon, null, tint = ink)
                            Text(action.label, color = ink, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                        }
                        DropdownMenu(menu, { menu = false }) { action.choices.forEachIndexed { index, (label, run) -> DropdownMenuItem({ Text(label) }, { menu = false; run() }, Modifier.testTag("selection-${action.tag}-$index")) } }
                    }
                }
            }
        } }
    }
}

@Composable internal fun MenuEntry(label: String, icon: ImageVector, tag: String? = null, danger: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    val ink = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    DropdownMenuItem({ Text(label) }, onClick, if (tag == null) Modifier else Modifier.testTag(tag), enabled = enabled, leadingIcon = { Icon(icon, null) }, colors = MenuDefaults.itemColors(textColor = ink, leadingIconColor = if (danger) ink else MaterialTheme.colorScheme.onSurfaceVariant))
}
@Composable internal fun MenuCheck(label: String, checked: Boolean, tag: String, enabled: Boolean = true, onChange: (Boolean) -> Unit) =
    DropdownMenuItem({ Text(label) }, { onChange(!checked) }, Modifier.testTag(tag).semantics { role = Role.Checkbox; toggleableState = ToggleableState(checked) }, enabled = enabled, leadingIcon = { if (checked) Icon(Icons.Check, null, tint = MaterialTheme.colorScheme.primary) else Spacer(Modifier.size(24.dp)) })
@Composable internal fun MoreMenu(name: String, tag: String, content: @Composable ((() -> Unit) -> Unit) -> Unit) = Box {
    var open by remember { mutableStateOf(false) }
    IconButton({ open = true }, Modifier.size(44.dp).testTag(tag)) { Icon(Icons.More, texts()("Aktionen") + ": " + name, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
    DropdownMenu(open, { open = false }) { content { action -> open = false; action() } }
}
@Composable internal fun MenuLine() = HorizontalDivider(Modifier.padding(vertical = 4.dp))

@Composable internal fun Modifier.chosen(selected: Boolean): Modifier = if (selected) semantics { this.selected = true } else this

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable internal fun <T : Any> Modifier.selectOnHold(selection: Selection<T>, item: T, enabled: Boolean = true, onOpen: (() -> Unit)? = null): Modifier {
    val t = texts()
    return if (!enabled) (if (onOpen == null) this else clickable(enabled = !selection.active, onClick = onOpen)) else combinedClickable(onLongClickLabel = t("Auswählen"), onLongClick = { selection.toggle(item) }) { if (selection.active) selection.toggle(item) else onOpen?.invoke() }
}

internal fun trashText(t: Texts, days: Int): String = when {
    days == 0 -> t("Der Papierkorb ist ausgeschaltet. Das lässt sich nicht rückgängig machen.")
    days >= Trash.FOREVER -> t("Der Papierkorb behält alles, bis du ihn leerst.")
    else -> t.plural("Gelöschtes bleibt %1\$s Tage im Papierkorb.", days)
}
internal fun trashName(t: Texts, days: Int): String = when { days == 0 -> t("Sofort löschen"); days >= Trash.FOREVER -> t("Nie automatisch"); else -> t.plural("%1\$s Tage", days) }

@Composable internal fun AskDialog(title: String, text: String, confirm: String, onDismiss: () -> Unit, enabled: Boolean = true, tag: String = "delete-confirm", onConfirm: () -> Unit) = AlertDialog(onDismiss, title = { Text(title) }, text = { Text(text, Modifier.testTag("ask-text")) },
    confirmButton = { TextButton({ onConfirm(); onDismiss() }, Modifier.testTag(tag), enabled, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text(confirm) } }, dismissButton = { TextButton(onDismiss) { Text(texts()("Abbrechen")) } })

internal class DeleteAsk(private val ask: (TrashKind, List<Long>) -> Unit, val dialog: @Composable () -> Unit) { operator fun invoke(kind: TrashKind, ids: List<Long>) = ask(kind, ids) }

@Composable internal fun rememberDelete(state: CalendarState, model: CalendarViewModel, unsaved: () -> Boolean = { false }, done: () -> Unit = {}): DeleteAsk {
    val t = texts()
    var kind by rememberSaveable { mutableStateOf(TrashKind.TASK) }
    var asking by rememberSaveable { mutableStateOf(emptyList<Long>()) }
    val finished by rememberUpdatedState(done)
    fun run(what: TrashKind, ids: List<Long>) { model.delete(ids.map { what to it }); finished() }
    return DeleteAsk({ what, ids -> if (ids.isNotEmpty()) { if (ids.size == 1 && state.settings.trashDays != 0 && !unsaved()) run(what, ids) else { kind = what; asking = ids } } }) { if (asking.isNotEmpty()) AskDialog(t("%1\$s löschen?", if (asking.size == 1) t(kind.label) else t.plural(when (kind) { TrashKind.EVENT -> "%1\$s Termine"; TrashKind.NOTE -> "%1\$s Notizen"; TrashKind.TASK -> "%1\$s Aufgaben" }, asking.size)),
        listOfNotNull(if (unsaved()) t("Nicht gespeicherte Änderungen gehen verloren.") else null, trashText(t, state.settings.trashDays)).joinToString(" "), t("Löschen"), { asking = emptyList() }, !state.busy) { run(kind, asking) } }
}

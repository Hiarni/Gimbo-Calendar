package de.luma.calendar.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import de.luma.calendar.*
import de.luma.calendar.i18n.*
import de.luma.calendar.model.*
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

internal fun taskDayLabel(t: Texts, value: String?, today: LocalDate): String = when (val day = value?.let(LocalDate::parse)) {
    null -> t("Ohne Datum")
    today -> t("Heute")
    today.plusDays(1) -> t("Morgen")
    today.minusDays(1) -> t("Gestern")
    else -> mediumDate(day.toString(), t.locale)
}

@Composable fun TasksPage(state: CalendarState, model: CalendarViewModel, onNotifications: () -> Unit = {}, railSlot: MutableState<(@Composable () -> Unit)?>? = null, createRequest: Long = 0) {
    val t = texts()
    var create by rememberSaveable { mutableLongStateOf(0) }
    var consumed by rememberSaveable { mutableLongStateOf(0) }
    LaunchedEffect(createRequest) { if (createRequest > consumed) { consumed = createRequest; create++ } }
    var query by rememberSaveable { mutableStateOf("") }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().testTag("tasks-page")) {
            PageHead(t("Aufgaben"), state.tasks.count { !it.completed }, query, { query = it }, t("Aufgaben suchen"), "tasks-search")
            TaskList(state, model, onNotifications, create, query) { query = "" }
        }
        if (railSlot != null) {
            val label = t("Neue Aufgabe")
            SideEffect { railSlot.value = { FloatingActionButton({ create++ }, Modifier.testTag("task-add").semantics { contentDescription = label }, containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) { Icon(Icons.Add, null) } } }
            DisposableEffect(railSlot) { onDispose { railSlot.value = null } }
        } else ExtendedFloatingActionButton({ Text(t("Neue Aufgabe")) }, { Icon(Icons.Add, if (textRoom() >= 300) null else t("Neue Aufgabe")) }, { create++ }, Modifier.align(Alignment.BottomEnd).padding(16.dp).testTag("task-add"), expanded = textRoom() >= 300, containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary)
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable internal fun TaskList(state: CalendarState, model: CalendarViewModel, onNotifications: () -> Unit = {}, createRequest: Long = 0, query: String = "", onAdded: () -> Unit = {}) {
    val t = texts()
    var edit by rememberSaveable { mutableStateOf<CalendarTask?>(null) }
    var remove by rememberSaveable { mutableStateOf<CalendarTask?>(null) }
    var showDone by rememberSaveable { mutableStateOf(false) }
    var onlyImportant by rememberSaveable { mutableStateOf(false) }
    var calendar by rememberSaveable { mutableStateOf<Long?>(null) }
    var savedReminder by rememberSaveable { mutableStateOf(false) }
    var quick by rememberSaveable { mutableStateOf("") }
    val today = rememberToday()
    val defaultCalendar = state.defaultCalendarId()
    CompletionEffect(state.taskCompletion) { if (edit != null) { edit = null; if (savedReminder) onNotifications() } }
    val haptic = LocalHapticFeedback.current
    val undo = remember { SnackbarHostState() }
    var consumed by rememberSaveable { mutableLongStateOf(createRequest) }
    var session by rememberSaveable { mutableIntStateOf(0) }
    var draft by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(createRequest) { if (createRequest > consumed) { consumed = createRequest; if (edit != null && draft) return@LaunchedEffect; session++; model.clearFormError(); edit = CalendarTask(title = "", calendarId = defaultCalendar) } }
    val scope = rememberCoroutineScope()
    fun offerUndo(message: String, action: () -> Unit) {
        undo.currentSnackbarData?.dismiss()
        scope.launch { if (undo.showSnackbar(message, t("Rückgängig"), duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) action() }
    }
    fun removeWithUndo(task: CalendarTask) { model.deleteTask(task); offerUndo(t("Aufgabe entfernt")) { model.restoreTask(task) } }
    fun toggle(task: CalendarTask) {
        if (state.busy) return
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        model.finishTask(task, today) { message, action -> offerUndo(t(message), action) }
    }
    fun postpone(task: CalendarTask) {
        if (state.busy || task.repeat != Repeat.NONE || task.completed) return
        val target = maxOf(today, task.due?.let(LocalDate::parse) ?: today).plusDays(1)
        val after = runCatching { task.postponed(target) }.getOrNull() ?: return
        model.updateTask(task, after)
        offerUndo(t("Verschoben auf %1\$s", taskDayLabel(t, after.due, today))) { model.updateTask(after, task) }
    }
    fun addQuick() {
        val task = TaskQuickAdd.parse(quick, today, t.locale, calendar ?: defaultCalendar) ?: return
        if (state.busy || state.tasks.size >= 10000) return
        val valid = runCatching { task.checked() }.isSuccess
        model.quickTask(task.copy(important = task.important || onlyImportant)); if (valid) { quick = ""; onAdded() }
    }
    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        val preview = remember(quick, today, t.locale) { if (quick.isBlank()) null else TaskQuickAdd.parse(quick, today, t.locale, 1) }
        OutlinedTextField(quick, { quick = it.take(200) }, Modifier.fillMaxWidth().padding(top = 8.dp).testTag("task-quick"), singleLine = true, colors = pageField(), shape = RoundedCornerShape(18.dp),
            placeholder = { Text(t("Aufgabe hinzufügen …"), maxLines = 1) }, leadingIcon = { Icon(Icons.Add, null) },
            trailingIcon = { if (preview != null) IconButton({ addQuick() }, Modifier.testTag("task-quick-add"), enabled = !state.busy) { Icon(Icons.Check, t("Eintragen")) } },
            supportingText = if (quick.isBlank()) null else ({
                Text(preview?.let { p -> listOfNotNull(taskDayLabel(t, p.due, today), p.reminderTime?.let { Formats.timeText(t.context, t.locale, it) }, t.repeatNote(p.repeat, p.interval, p.repeatOn, p.until), t("Wichtig").takeIf { p.important || onlyImportant }).joinToString(" · ") } ?: t("z. B. „Steuer morgen 9 Uhr !“"), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { addQuick() }))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChoiceChip(onlyImportant, { onlyImportant = !onlyImportant }, { Text(t("Wichtig")) }, Modifier.testTag("tasks-important"), leadingIcon = { Icon(if (onlyImportant) Icons.StarFilled else Icons.Star, null, Modifier.size(18.dp)) })
            if (state.calendars.size > 1) {
                ChoiceChip(calendar == null, { calendar = null }, { Text(t("Alle")) })
                state.calendars.forEach { c -> ChoiceChip(calendar == c.id, { calendar = if (calendar == c.id) null else c.id }, { Text(c.displayName { t(it) }) }) }
            }
        }
        LaunchedEffect(state.calendars, state.loading) { if (!state.loading && calendar != null && state.calendars.none { it.id == calendar }) calendar = null }
        val words = remember(query, t.locale) { query.trim().lowercase(t.locale).split(Regex("\\s+")).filter(String::isNotBlank) }
        val visible = remember(state.tasks, onlyImportant, calendar, words) { state.tasks.filter { task -> (!onlyImportant || task.important) && (calendar == null || task.calendarId == calendar) && (words.isEmpty() || (task.title + " " + task.notes + " " + task.steps.joinToString(" ") { it.text }).lowercase(t.locale).let { text -> words.all { it in text } }) } }
        var local by remember { mutableStateOf<List<Long>?>(null) }
        val groups = remember(visible, today, local) { TaskGroups.group(visible, today).mapValues { (_, tasks) -> local?.let { ids -> tasks.sortedBy { task -> ids.indexOf(task.id).let { if (it < 0) Int.MAX_VALUE else it } } } ?: tasks } }
        val listState = rememberLazyListState()
        val order = rememberDragOrder(listState)
        LaunchedEffect(state.tasks, onlyImportant, calendar, query) { if (order.key == null) local = null }
        val freshTasks by rememberUpdatedState(state.tasks); val freshGroups by rememberUpdatedState(groups)
        fun find(id: Any) = freshTasks.firstOrNull { it.id == id }
        fun same(a: CalendarTask?, b: CalendarTask?) = a != null && b != null && !a.completed && !b.completed && a.due == b.due && a.important == b.important
        fun keep(ids: List<Long>) { local = ids; model.orderTasks(NoteOrder.arrange(TaskGroups.group(freshTasks, today).values.flatten().map { it.id }, ids)) }
        fun shown() = local ?: freshGroups.values.flatten().map { it.id }
        order.accepts = { a, b -> same(find(a), find(b)) }
        order.onMove = { a, b -> local = NoteOrder.move(shown(), a as Long, b as Long) }
        order.onDrop = { local?.let { keep(it) } }
        fun step(tasks: List<CalendarTask>, task: CalendarTask, by: Int) { tasks.getOrNull(tasks.indexOf(task) + by)?.takeIf { same(it, task) }?.let { keep(NoteOrder.move(shown(), task.id, it.id)) } }
        val done = groups[TaskSection.DONE].orEmpty()
        LazyColumn(Modifier.weight(1f).testTag("task-list"), listState, contentPadding = PaddingValues(bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (groups.keys.none { it != TaskSection.DONE }) item(key = "empty") {
                Text(t(if (state.tasks.isEmpty()) "Noch keine Aufgaben." else if (onlyImportant || calendar != null || words.isNotEmpty()) "Keine passenden Aufgaben." else "Alles erledigt."), Modifier.padding(vertical = 24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            groups.filterKeys { it != TaskSection.DONE }.forEach { (section, tasks) ->
                item(key = "section-$section") { TaskSectionHeader(t(section.label), tasks.size, section == TaskSection.OVERDUE) }
                items(tasks, key = { it.id }) { task -> TaskRow(task, section, today, state, order, { step(tasks, task, it) }, { toggle(task) }, { postpone(task) }, { model.updateTask(task, task.copy(important = !task.important)) }, { model.clearFormError(); edit = task }, { remove = task }, { removeWithUndo(task) }) { id -> model.updateTask(task, task.copy(steps = task.steps.map { if (it.id == id) it.copy(checked = !it.checked) else it })) } }
            }
            if (done.isNotEmpty()) {
                item(key = "section-done") {
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp).then(if (words.isEmpty()) Modifier.toggleable(showDone, role = Role.Switch) { showDone = it } else Modifier).testTag("tasks-show-done").padding(vertical = 8.dp, horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(t("Erledigt") + " · " + done.size, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (words.isEmpty()) Icon(if (showDone) Icons.Up else Icons.Down, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (showDone || words.isNotEmpty()) items(done, key = { it.id }) { task -> TaskRow(task, TaskSection.DONE, today, state, order, {}, { toggle(task) }, {}, { model.updateTask(task, task.copy(important = !task.important)) }, { model.clearFormError(); edit = task }, { remove = task }, { removeWithUndo(task) }) { id -> model.updateTask(task, task.copy(steps = task.steps.map { if (it.id == id) it.copy(checked = !it.checked) else it })) } }
            }
        }
    }
    SnackbarHost(undo, Modifier.align(Alignment.BottomCenter).padding(bottom = 80.dp))
    }
    edit?.let { task -> key(session) { TaskEditor(task, state.calendars, state.busy, today, { edit = null }, state.formError, { draft = it }, onDelete = { edit = null; removeWithUndo(task) }) { savedReminder = it.reminderTime != null; model.saveTask(it, task) } } }
    remove?.let { task -> AlertDialog(onDismissRequest = { remove = null }, title = { Text(t("Aufgabe entfernen?")) }, text = { Text(t("„%1\$s“ bleibt noch 30 Tage im Papierkorb.", task.title)) }, confirmButton = { TextButton({ removeWithUndo(task); remove = null }, enabled = !state.busy) { Text(t("Entfernen")) } }, dismissButton = { TextButton({ remove = null }) { Text(t("Abbrechen")) } }) }
}

private val TaskSection.label get() = when (this) {
    TaskSection.OVERDUE -> "Überfällig"; TaskSection.TODAY -> "Heute"; TaskSection.TOMORROW -> "Morgen"
    TaskSection.LATER -> "Später"; TaskSection.UNDATED -> "Ohne Datum"; TaskSection.DONE -> "Erledigt"
}

@Composable private fun TaskSectionHeader(label: String, count: Int, alert: Boolean) {
    Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 2.dp, start = 4.dp).semantics(mergeDescendants = true) { heading() }, verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = if (alert) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
        Text(" · $count", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable private fun LazyItemScope.TaskRow(task: CalendarTask, section: TaskSection, today: LocalDate, state: CalendarState, order: DragOrder, step: (Int) -> Unit, onToggle: () -> Unit, onPostpone: () -> Unit, onStar: () -> Unit, onOpen: () -> Unit, onRemove: () -> Unit, onDelete: () -> Unit, onStep: (String) -> Unit) {
    val t = texts()
    var opened by rememberSaveable(task.id) { mutableStateOf(false) }
    val canPostpone = task.repeat == Repeat.NONE && !task.completed
    fun allowed(g: TaskGesture) = when (g) { TaskGesture.NONE -> false; TaskGesture.COMPLETE -> !task.completed; TaskGesture.POSTPONE -> canPostpone; else -> true }
    val run by rememberUpdatedState({ g: TaskGesture -> if (!state.busy) when (g) { TaskGesture.COMPLETE -> onToggle(); TaskGesture.POSTPONE -> onPostpone(); TaskGesture.IMPORTANT -> onStar(); TaskGesture.DELETE -> onDelete(); TaskGesture.NONE -> Unit } })
    val right = state.settings.taskSwipeRight; val left = state.settings.taskSwipeLeft
    val swipe = rememberSwipeToDismissBoxState()
    val swipeScope = androidx.compose.runtime.rememberCoroutineScope()
    val meta = listOfNotNull(
        task.due?.takeIf { section == TaskSection.OVERDUE || section == TaskSection.LATER || section == TaskSection.DONE }?.let { taskDayLabel(t, it, today) },
        task.reminderTime?.let { Formats.timeText(t.context, t.locale, it) }, t.repeatText(task).takeIf { task.repeat != Repeat.NONE }, task.notes.lineSequence().firstOrNull { it.isNotBlank() }?.trim()
    ).joinToString(" · ")
    SwipeToDismissBox(swipe, modifier = Modifier.animateItem(placementSpec = order.glide(task.id)).dragged(order, task.id), enableDismissFromStartToEnd = allowed(right), enableDismissFromEndToStart = allowed(left), onDismiss = { value ->
        when (value) { SwipeToDismissBoxValue.StartToEnd -> run(right); SwipeToDismissBoxValue.EndToStart -> run(left); else -> Unit }
        swipeScope.launch { swipe.reset() }
    }, backgroundContent = {
        val end = swipe.dismissDirection == SwipeToDismissBoxValue.EndToStart
        val gesture = if (end) left else right
        val (label, icon) = when (gesture) { TaskGesture.POSTPONE -> t("Später") to Icons.Later; TaskGesture.IMPORTANT -> t("Wichtig") to Icons.Star; TaskGesture.DELETE -> t("Entfernen") to Icons.Delete; else -> t("Erledigt") to Icons.Check }
        val color = when (gesture) { TaskGesture.DELETE -> MaterialTheme.colorScheme.errorContainer; TaskGesture.COMPLETE -> MaterialTheme.colorScheme.primaryContainer; else -> MaterialTheme.colorScheme.tertiaryContainer }
        Row(Modifier.fillMaxSize().background(color, RoundedCornerShape(14.dp)).padding(horizontal = 20.dp),
            horizontalArrangement = if (end) Arrangement.End else Arrangement.Start, verticalAlignment = Alignment.CenterVertically) {
            if (end) { Text(label, style = MaterialTheme.typography.labelLarge); Spacer(Modifier.width(8.dp)); Icon(icon, null) } else { Icon(icon, null); Spacer(Modifier.width(8.dp)); Text(label, style = MaterialTheme.typography.labelLarge) }
        }
    }) {
        Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, border = cardBorder()) {
            Row(Modifier.fillMaxWidth().testTag("task-${task.id}").semantics {
                customActions = listOfNotNull(CustomAccessibilityAction(t("Entfernen")) { if (!state.busy) onRemove(); !state.busy },
                    if (canPostpone) CustomAccessibilityAction(t("Einen Tag später")) { if (!state.busy) onPostpone(); !state.busy } else null,
                    CustomAccessibilityAction(t("Nach oben")) { step(-1); true }, CustomAccessibilityAction(t("Nach unten")) { step(1); true })
            }.dragOnHold(order, task.id) { if (!state.busy) onRemove() }.clickable { if (order.key == null) onOpen() }, verticalAlignment = if (opened && task.steps.isNotEmpty()) Alignment.Top else Alignment.CenterVertically) {
                Checkbox(task.completed, { onToggle() }, Modifier.semantics { contentDescription = task.title }, enabled = !state.busy)
                Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                    Text(task.title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis, textDecoration = if (task.completed) TextDecoration.LineThrough else null,
                        color = if (task.completed) MaterialTheme.colorScheme.onSurfaceVariant else textInk(TextArea.TASKS, MaterialTheme.colorScheme.surfaceContainerLow) ?: MaterialTheme.colorScheme.onSurface)
                    if (meta.isNotEmpty()) Text(meta, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = if (section == TaskSection.OVERDUE) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                    if (task.steps.isNotEmpty()) {
                        val progress = t("%1\$s von %2\$s erledigt", task.stepsDone, task.steps.size)
                        Row(Modifier.clip(RoundedCornerShape(10.dp)).toggleable(opened, role = Role.Switch) { opened = it }.heightIn(min = 36.dp).padding(end = 8.dp).testTag("task-steps-${task.id}").semantics { contentDescription = t("Unteraufgaben") + ": " + progress }, verticalAlignment = Alignment.CenterVertically) {
                            LinearProgressIndicator({ task.stepsDone.toFloat() / task.steps.size }, Modifier.width(56.dp).clearAndSetSemantics { }, drawStopIndicator = {})
                            Text("${task.stepsDone}/${task.steps.size}", Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Icon(if (opened) Icons.Up else Icons.Down, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (opened) task.steps.forEach { item ->
                            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).toggleable(item.checked, enabled = !state.busy, role = Role.Checkbox) { if (order.key == null) onStep(item.id) }.heightIn(min = 40.dp).testTag("task-step-${task.id}-${item.id}"), verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(item.checked, null, enabled = !state.busy)
                                Text(item.text, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodyMedium, textDecoration = if (item.checked) TextDecoration.LineThrough else null, color = if (item.checked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                            }
                        }
                    }
                }
                IconToggleButton(task.important, { onStar() }, Modifier.testTag("task-star-${task.id}"), enabled = !state.busy) {
                    Icon(if (task.important) Icons.StarFilled else Icons.Star, t("Wichtig"), Modifier.size(20.dp), tint = if (task.important) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun TaskEditor(task: CalendarTask, calendars: List<UserCalendar>, busy: Boolean, today: LocalDate, onDismiss: () -> Unit, saveError: String? = null, onChanged: (Boolean) -> Unit = {}, onDelete: () -> Unit = {}, onSave: (CalendarTask) -> Unit) {
    val t = texts()
    var title by rememberSaveable { mutableStateOf(task.title) }
    var due by rememberSaveable { mutableStateOf(task.due) }
    var repeating by rememberSaveable { mutableStateOf(RepeatChoice.of(task)) }
    var calendar by rememberSaveable { mutableLongStateOf(task.calendarId) }
    var reminder by rememberSaveable { mutableStateOf(task.reminderTime != null) }
    var reminderTime by rememberSaveable { mutableStateOf(task.reminderTime ?: "09:00") }
    var important by rememberSaveable { mutableStateOf(task.important) }
    var notes by rememberSaveable { mutableStateOf(task.notes) }
    var steps by rememberSaveable { mutableStateOf(task.steps) }
    var entry by rememberSaveable { mutableStateOf("") }
    fun addStep() { if (entry.isNotBlank() && steps.size < CalendarTask.MAX_STEPS) { steps = steps + NoteItem(text = entry.trim()); entry = "" } }
    var datePicker by rememberSaveable { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var discard by rememberSaveable { mutableStateOf(false) }
    val changed = title != task.title || due != task.due || repeating != RepeatChoice.of(task) || calendar != task.calendarId || reminder != (task.reminderTime != null) ||
        reminderTime != (task.reminderTime ?: "09:00") || important != task.important || notes != task.notes || steps != task.steps || entry.isNotBlank()
    SideEffect { onChanged(changed) }
    fun choose(day: LocalDate) { due?.let { repeating = repeating.moved(LocalDate.parse(it), day) }; due = day.toString() }
    val nextWeek = today.with(TemporalAdjusters.next(DayOfWeek.MONDAY)).let { if (it == today.plusDays(1)) it.plusWeeks(1) else it }
    AlertDialog(modifier = Modifier.fieldDialog(), properties = FieldDialog, onDismissRequest = { if (!busy) { if (changed) discard = true else onDismiss() } }, title = { Text(t(if (task.id == 0L) "Neue Aufgabe" else "Aufgabe bearbeiten")) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(title, { title = it.take(200) }, Modifier.fillMaxWidth(), label = { Text(t("Titel")) })
            (error ?: saveError)?.let { message -> Text(message, color = MaterialTheme.colorScheme.error) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ChoiceChip(due == today.toString(), { choose(today) }, { Text(t("Heute")) })
                ChoiceChip(due == today.plusDays(1).toString(), { choose(today.plusDays(1)) }, { Text(t("Morgen")) })
                ChoiceChip(due == nextWeek.toString(), { choose(nextWeek) }, { Text(t("Nächste Woche")) })
                val other = due != null && due !in listOf(today.toString(), today.plusDays(1).toString(), nextWeek.toString())
                ChoiceChip(other, { datePicker = true }, { Text(if (other) mediumDate(due!!, t.locale) else t("Datum wählen")) }, leadingIcon = { Icon(Icons.Calendar, null, Modifier.size(18.dp)) })
                if (repeating.repeat == Repeat.NONE) ChoiceChip(due == null, { due = null; reminder = false }, { Text(t("Ohne Datum")) })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                ChoiceChip(important, { important = !important }, { Text(t("Wichtig")) }, Modifier.testTag("task-important"), leadingIcon = { Icon(if (important) Icons.StarFilled else Icons.Star, null, Modifier.size(18.dp)) })
                Spacer(Modifier.width(8.dp))
                Row(Modifier.weight(1f).testTag("task-reminder-enabled").toggleable(reminder, role = Role.Checkbox) { reminder = it; if (it && due == null) due = today.toString() }, verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(reminder, null); Text(t("Aufgabenerinnerung"), maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            if (reminder) OutlinedTextField(reminderTime, { reminderTime = it.take(5) }, label = { Text(t("Uhrzeit (HH:mm)")) })
            Text(t("Wiederholung"), style = MaterialTheme.typography.titleSmall)
            RepeatFields(repeating, LocalDate.parse(due ?: today.toString()).atStartOfDay(), task = true) { repeating = it; if (it.repeat != Repeat.NONE && due == null) due = today.toString() }
            OutlinedTextField(notes, { notes = it.take(CalendarTask.MAX_NOTES) }, Modifier.fillMaxWidth().testTag("task-notes"), label = { Text(t("Notiz")) }, minLines = 2, maxLines = 6)
            Text(t("Unteraufgaben") + if (steps.isEmpty()) "" else " · ${steps.count { it.checked }}/${steps.size}", style = MaterialTheme.typography.titleSmall)
            Column {
                steps.forEach { step -> key(step.id) { Row(Modifier.testTag("task-step-${step.id}"), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(step.checked, { on -> steps = steps.map { if (it.id == step.id) it.copy(checked = on) else it } }, Modifier.semantics { contentDescription = step.text })
                    TextField(step.text, { value -> steps = steps.map { if (it.id == step.id) it.copy(text = value.take(200)) else it } }, Modifier.weight(1f), colors = plainField(), textStyle = MaterialTheme.typography.bodyLarge.copy(textDecoration = if (step.checked) TextDecoration.LineThrough else null))
                    IconButton({ steps = steps.filterNot { it.id == step.id } }, Modifier.size(40.dp)) { Icon(Icons.Close, t("Eintrag entfernen") + ": " + step.text, Modifier.size(20.dp)) }
                } } }
                if (steps.size < CalendarTask.MAX_STEPS) Row(verticalAlignment = Alignment.CenterVertically) {
                    TextField(entry, { entry = it.take(200) }, Modifier.weight(1f).testTag("task-step-new"), placeholder = { Text(t("Unteraufgabe hinzufügen")) }, singleLine = true, colors = plainField(), leadingIcon = { Icon(Icons.Add, null) },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next), keyboardActions = KeyboardActions(onNext = { addStep() }))
                    IconButton({ addStep() }, Modifier.testTag("task-step-add"), enabled = entry.isNotBlank()) { Icon(Icons.Check, t("Unteraufgabe hinzufügen")) }
                }
            }
            if (calendars.size > 1) FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) { calendars.forEach { c -> ChoiceChip(calendar == c.id, { calendar = c.id }, { Text(c.displayName { t(it) }) }) } }
            if (task.id != 0L) TextButton(onDelete, enabled = !busy, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Icon(Icons.Delete, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(t("Aufgabe entfernen")) }
        }
    }, confirmButton = { TextButton({ try {
        val again = repeating.repeat != Repeat.NONE
        val moved = due != task.due || repeating.copy(until = null) != RepeatChoice.of(task).copy(until = null)
        val day = if (moved && again) due?.let { repeating.begin(LocalDate.parse(it).atStartOfDay()).toLocalDate().toString() } else due
        onSave(task.copy(title = title, due = day, repeat = repeating.repeat, interval = repeating.steps, repeatOn = repeating.pattern, until = repeating.until.takeIf { again }, fromDone = again && repeating.fromDone,
            anchor = if (moved) day else task.anchor, completed = if (again) false else task.completed, calendarId = calendar,
            reminderTime = if (reminder && due != null) reminderTime else null, important = important, notes = notes, steps = (steps.filter { it.text.isNotBlank() } + listOfNotNull(entry.takeIf { it.isNotBlank() }?.let { NoteItem(text = it.trim()) }))).checked())
    } catch (e: Exception) { error = t.error(e.message) } }, enabled = !busy) { Text(t("Speichern")) } }, dismissButton = { TextButton({ if (changed) discard = true else onDismiss() }, enabled = !busy) { Text(t("Abbrechen")) } })
    if (discard) DiscardChangesDialog({ discard = false; onDismiss() }, { discard = false })
    if (datePicker) DatePickerDialog(due?.let(LocalDate::parse) ?: today, { datePicker = false }) { choose(it); datePicker = false }
}

@Composable internal fun plainField() = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent, disabledContainerColor = Color.Transparent, focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent, disabledIndicatorColor = Color.Transparent)

internal fun CalendarViewModel.finishTask(task: CalendarTask, today: LocalDate, offerUndo: (String, () -> Unit) -> Unit) {
    val after = completeTask(task, today) ?: return
    if (!task.completed) offerUndo(if (after.completed) "Aufgabe erledigt" else "Erledigt. Die nächste Wiederholung ist eingeplant.") { updateTask(after, task) }
}

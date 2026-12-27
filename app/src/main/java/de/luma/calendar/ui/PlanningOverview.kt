package de.luma.calendar.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.saveable.rememberSaveable
import de.luma.calendar.*
import de.luma.calendar.i18n.*
import de.luma.calendar.model.*
import java.time.*

internal fun durationLabel(t: Texts, minutes: Long): String = when {
    minutes < 60 -> t("%1\$s Min.", minutes)
    minutes % 60 == 0L -> t("%1\$s Std.", minutes / 60)
    else -> t("%1\$s Std. %2\$s Min.", minutes / 60, minutes % 60)
}

private fun busyBlocks(events: List<Occurrence>, zone: ZoneId = ZoneId.systemDefault()) =
    events.filter { !it.event.allDay }.map { it.start.withZoneSameInstant(zone).toLocalDateTime() to it.end.withZoneSameInstant(zone).toLocalDateTime() }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable private fun PlanTaskDialog(task: CalendarTask, events: List<Occurrence>, today: LocalDate, onDismiss: () -> Unit, onPlan: (LocalDateTime, Long) -> Unit) {
    val t = texts()
    var tomorrow by rememberSaveable { mutableStateOf(false) }
    var minutes by rememberSaveable { mutableLongStateOf(60L) }
    val day = if (tomorrow) today.plusDays(1) else today
    val suggestion = remember(day, events, minutes) { DayPlan.freeSlot(busyBlocks(events), day, LocalDateTime.now(), minutes) }
    val slot = suggestion ?: LocalTime.of(if (tomorrow) 8 else minOf(23, LocalTime.now().hour + 1), 0)
    val picker = rememberTimePickerState(slot.hour, slot.minute, Formats.is24Hour(t.context))
    var suggested by rememberSaveable { mutableStateOf(slot) }
    LaunchedEffect(slot) {
        if (picker.hour == suggested.hour && picker.minute == suggested.minute) { picker.hour = slot.hour; picker.minute = slot.minute }
        suggested = slot
    }
    run {
        AlertDialog(modifier = Modifier.fieldDialog(), properties = FieldDialog, onDismissRequest = onDismiss, title = { Text(t("„%1\$s“ einplanen", task.title), maxLines = 2, overflow = TextOverflow.Ellipsis) }, text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(t(if (suggestion == null) "An diesem Tag ist keine passende Zeit mehr frei. Bitte selbst eine Zeit wählen." else "Legt einen Termin im Kalender an. Vorgeschlagen wird die nächste freie Zeit."), style = MaterialTheme.typography.bodySmall, color = if (suggestion == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChoiceChip(!tomorrow, { tomorrow = false }, { Text(t("Heute")) })
                    ChoiceChip(tomorrow, { tomorrow = true }, { Text(t("Morgen")) }, Modifier.testTag("day-plan-tomorrow"))
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DayPlan.DURATIONS.forEach { value -> ChoiceChip(minutes == value, { minutes = value }, { Text(durationLabel(t, value)) }, Modifier.testTag("day-plan-duration-$value")) }
                }
                TimeInput(picker)
            }
        }, confirmButton = { TextButton({ onPlan(day.atTime(picker.hour, picker.minute), minutes) }, Modifier.testTag("day-plan-confirm")) { Text(t("Einplanen")) } },
            dismissButton = { TextButton(onDismiss) { Text(t("Abbrechen")) } })
    }
}

@Composable fun PlanningOverview(state: CalendarState, events: List<Occurrence>, open: (Occurrence) -> Unit, onDate: (LocalDate) -> Unit, onTasks: () -> Unit, onCategories: () -> Unit,
    onQuickAdd: (String) -> Unit = {}, onAllowNotifications: () -> Unit = {}, onPrecise: () -> Unit = {}, onSettings: () -> Unit = {}, onFinishTask: (CalendarTask) -> Unit = {}, onShifts: () -> Unit = {},
    onPlanTask: (CalendarTask, LocalDateTime, Long) -> Unit = { _, _, _ -> }, onQuickTask: (CalendarTask) -> Unit = {}) {
    val t = texts()
    var planning by rememberSaveable { mutableStateOf<CalendarTask?>(null) }
    val today = rememberToday()
    val context = androidx.compose.ui.platform.LocalContext.current
    var permissionsRevision by remember { mutableIntStateOf(0) }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) { permissionsRevision++; onPauseOrDispose { } }
    val notifications = remember(permissionsRevision) { de.luma.calendar.reminders.ReminderScheduler.notificationsAllowed(context) }
    val precise = remember(permissionsRevision) { de.luma.calendar.reminders.ReminderScheduler.precise(context) }
    val setupPrefs = remember { context.getSharedPreferences("ui", 0) }
    var setupHidden by remember { mutableStateOf(setupPrefs.getBoolean("setup-hidden", false)) }
    var quick by rememberSaveable { mutableStateOf("") }
    var taskMode by rememberSaveable { mutableStateOf(false) }
    val zone = rememberZone()
    val todayEvents = remember(events, today, zone) { events.filter { overlapsDay(it, today) && !ShiftEngine.isShift(it.event) }.sortedWith(compareBy<Occurrence> { !it.event.allDay }.thenBy { it.start.toInstant() }) }
    val shiftDays = remember(state.shifts, today) { overviewShifts(state.shifts, today) }
    val tasks = state.tasks.filter { !it.completed }
    val dueToday = remember(tasks, today) { tasks.filter { it.due?.let(LocalDate::parse)?.let { d -> !d.isAfter(today) } == true }.sortedWith(compareBy<CalendarTask> { !it.important }.thenBy { it.due }.thenBy { it.id }) }
    val overdue = tasks.count { it.due?.let(LocalDate::parse)?.isBefore(today) == true }
    val calendarId = state.defaultCalendarId()
    fun submit() {
        if (quick.isBlank()) return
        if (taskMode) TaskQuickAdd.parse(quick, today, t.locale, calendarId)?.let { val valid = runCatching { it.checked() }.isSuccess; onQuickTask(it); if (valid) quick = "" } else { onQuickAdd(quick); quick = "" }
    }
    planning?.let { task -> PlanTaskDialog(task, events, today, { planning = null }) { start, minutes -> onPlanTask(task, start, minutes); planning = null } }
    LazyColumn(Modifier.fillMaxSize().testTag("planning-overview"), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 104.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp)) {
                    val wide = maxWidth >= 600.dp
                    val heading: @Composable (Modifier) -> Unit = { modifier ->
                        Column(modifier.padding(start = 4.dp)) {
                            Text(today.pretty(t.locale), style = MaterialTheme.typography.labelMedium)
                            Text(t("Deine Woche im Blick"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(t.plural("%1\$s Termine heute", todayEvents.size) + " · " + t.plural("%1\$s offene Aufgaben", tasks.size), style = MaterialTheme.typography.bodySmall)
                            if (overdue > 0) Text(t.plural("%1\$s Aufgaben überfällig", overdue), Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = onTasks).padding(vertical = 2.dp),
                                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    val strip: @Composable (Modifier) -> Unit = { modifier ->
                        LimitText(1.2f) { Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            (0L..6L).forEach { offset ->
                                val date = today.plusDays(offset)
                                val count = events.count { overlapsDay(it, date) && !ShiftEngine.isShift(it.event) }
                                val label = date.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, t.locale)
                                Surface(onClick = { onDate(date) }, modifier = Modifier.weight(1f).semantics { contentDescription = date.pretty(t.locale) + " · " + t.plural("%1\$s Termine", count) },
                                    color = if (offset == 0L) MaterialTheme.colorScheme.primary else if (lightTheme()) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.surface, contentColor = if (offset == 0L) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface, shape = RoundedCornerShape(14.dp)) {
                                    Column(Modifier.padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text(label, style = MaterialTheme.typography.labelSmall, letterSpacing = androidx.compose.ui.unit.TextUnit(0f, androidx.compose.ui.unit.TextUnitType.Sp), maxLines = 1, softWrap = false)
                                        Text(date.dayOfMonth.toString(), maxLines = 1, softWrap = false, style = MaterialTheme.typography.titleSmall)
                                        Row(Modifier.height(6.dp).padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                            repeat(count.coerceAtMost(3)) { Box(Modifier.size(4.dp).background(LocalContentColor.current.copy(alpha = .8f), CircleShape)) }
                                        }
                                    }
                                }
                            }
                        } }
                    }
                    if (wide) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) { heading(Modifier.weight(.42f)); strip(Modifier.weight(.58f)) }
                    else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { heading(Modifier.fillMaxWidth()); strip(Modifier.fillMaxWidth()) }
                }
            }
        }
        item {
            val preview = remember(quick, taskMode, today, t.locale) {
                if (quick.isBlank()) null
                else if (taskMode) TaskQuickAdd.parse(quick, today, t.locale, 1)?.let { p -> listOfNotNull(taskDayLabel(t, p.due, today), p.reminderTime?.let { Formats.timeText(t.context, t.locale, it) }, t.repeatNote(p.repeat, p.interval, p.repeatOn, p.until), t("Wichtig").takeIf { p.important }).joinToString(" · ") }
                else QuickAdd.parse(quick, today, t.locale, allowEmpty = true)?.let { p -> val time = Formats.time(t.context, t.locale)
                    listOfNotNull(taskDayLabel(t, p.date.toString(), today) + (p.endDate?.let { " – " + taskDayLabel(t, it.toString(), today) } ?: ""), p.time?.let { it.format(time) + (p.end?.let { end -> "–" + end.format(time) } ?: "") }, p.rule?.let { t.repeatNote(it.repeat, it.interval, it.on, it.until?.toString()) }).joinToString(" · ") }
            }
            var focused by remember { mutableStateOf(false) }
            OutlinedTextField(quick, { quick = it.take(200) }, Modifier.fillMaxWidth().testTag("quick-add").onFocusChanged { focused = it.isFocused }, singleLine = true, colors = pageField(), shape = RoundedCornerShape(18.dp),
                placeholder = { Text(t(if (taskMode) "Aufgabe eintragen …" else "Schnell eintragen …"), maxLines = 1) },
                supportingText = if (!focused && quick.isBlank()) null else ({ Text(preview?.let { (if (taskMode) t("Aufgabe") else t("Termin")) + " · " + it } ?: t(if (taskMode) "z. B. „Steuer morgen 9 Uhr !“" else "z. B. „Zahnarzt morgen 10 Uhr“ oder „Müll jeden Dienstag“"), maxLines = 1, overflow = TextOverflow.Ellipsis) }),
                leadingIcon = {
                    IconToggleButton(taskMode, { taskMode = it }, Modifier.testTag("quick-mode")) {
                        Icon(if (taskMode) Icons.Check else Icons.Calendar, t("Als Aufgabe eintragen"), tint = MaterialTheme.colorScheme.primary)
                    }
                },
                trailingIcon = { if (quick.isNotBlank()) IconButton({ submit() }) { Icon(Icons.Add, t("Eintragen")) } },
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { submit() }))
        }
        if (!setupHidden && (!notifications || !precise || !state.settings.holidays)) item {
            Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainer, border = cardBorder(), modifier = Modifier.testTag("setup-card")) {
                Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(t("Einrichten"), style = MaterialTheme.typography.titleMedium)
                    Text(t("Drei kurze Schritte, damit Erinnerungen pünktlich kommen und Feiertage im Kalender stehen."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    SetupStep(t("Benachrichtigungen erlauben"), notifications, onAllowNotifications)
                    SetupStep(t("Genaue Alarme erlauben"), precise, onPrecise)
                    SetupStep(t("Feiertage einrichten"), state.settings.holidays, onSettings)
                    TextButton({ setupHidden = true; setupPrefs.edit().putBoolean("setup-hidden", true).apply() }, Modifier.align(Alignment.End)) { Text(t("Ausblenden")) }
                }
            }
        }
        item {
            Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainer, border = cardBorder(), modifier = Modifier.testTag("day-planner")) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(t("Mein Tag"), Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                        TextButton({ onDate(today) }) { Text(t("Kalender")) }
                    }
                    shiftDays.forEach { (plan, now, next) ->
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onShifts).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Box(Modifier.size(36.dp).background(now.type?.let { Color(it.color) } ?: MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
                                Text(now.type?.short ?: "·", fontWeight = FontWeight.Bold, color = now.type?.let { Color(textOnAccent(it.color.toInt())) } ?: MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Column(Modifier.weight(1f)) {
                                Text(now.type?.label() ?: t("keine Schicht"), style = MaterialTheme.typography.titleSmall)
                                Text(listOfNotNull(if (shiftDays.size > 1) plan.name else null, now.phase?.name, t("Morgen: %1\$s", next.type?.name ?: t("keine Schicht"))).joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    val now = java.time.Instant.now()
                    todayEvents.take(6).forEach { occurrence -> DayEventRow(occurrence, past = occurrence.end.toInstant() <= now, t = t) { open(occurrence) } }
                    if (todayEvents.size > 6) TextButton({ onDate(today) }) { Text(t("%1\$s weitere", todayEvents.size - 6)) }
                    if (todayEvents.isEmpty() && shiftDays.isEmpty() && dueToday.isEmpty()) Text(t("Heute ist nichts geplant."), Modifier.padding(vertical = 4.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (dueToday.isNotEmpty()) {
                        if (todayEvents.isNotEmpty() || shiftDays.isNotEmpty()) HorizontalDivider(Modifier.padding(vertical = 4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(t("Aufgaben"), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                            TextButton(onTasks) { Text(t("Alle")) }
                        }
                    }
                    dueToday.take(6).forEach { task ->
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = t("Aufgaben öffnen")) { onTasks() }, verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(false, { onFinishTask(task) }, Modifier.testTag("day-task-${task.id}").semantics { contentDescription = t("„%1\$s“ erledigen", task.title) }, enabled = !state.busy)
                            Column(Modifier.weight(1f).padding(start = 8.dp)) {
                                Text(task.title, color = textInk(TextArea.TASKS, MaterialTheme.colorScheme.surfaceContainer) ?: Color.Unspecified, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val due = task.due?.let(LocalDate::parse)
                                if (due != null && due.isBefore(today)) Text(t("überfällig") + " · " + taskDayLabel(t, task.due, today), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                                else if (task.reminderTime != null) Text(Formats.timeText(t.context, t.locale, task.reminderTime), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (task.important) Icon(Icons.StarFilled, t("Wichtig"), Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                            IconButton({ planning = task }, Modifier.testTag("day-plan-${task.id}"), enabled = !state.busy) { Icon(Icons.Clock, t("Zeit einplanen"), Modifier.size(20.dp)) }
                        }
                    }
                    if (dueToday.size > 6) TextButton(onTasks) { Text(t("%1\$s weitere", dueToday.size - 6)) }
                }
            }
        }
        item { Row(verticalAlignment = Alignment.CenterVertically) { Text(t("Als Nächstes"), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).semantics { heading() }); TextButton({ onDate(today.plusDays(1)) }) { Text(t("Kalender")) } } }
        val upcoming = events.filter { it.start.withZoneSameInstant(zone).toLocalDate().isAfter(today) && !ShiftEngine.isShift(it.event) }.take(5)
        if (upcoming.isEmpty()) item { Text(t("Platz für deine Pläne."), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(upcoming, key = { it.key }) { value -> EventCard(value) { open(value) } }
        item { Row(verticalAlignment = Alignment.CenterVertically) { Text(t("Kategorien"), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).semantics { heading() }); TextButton(onCategories) { Text(t("Verwalten")) } } }
        items(state.categories, key = { "category-${it.id}" }) { category ->
            val count = events.count { it.event.categoryId == category.id }
            Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, border = cardBorder()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).background(Color(category.color), CircleShape))
                    Text(category.name, Modifier.weight(1f).padding(start = 12.dp))
                    Text(t("%1\$s in 7 Tagen", count), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        if (state.categories.isEmpty()) item { TextButton(onCategories) { Icon(Icons.Tag, null); Spacer(Modifier.width(8.dp)); Text(t("Kategorien einrichten")) } }
    }
}

@Composable private fun DayEventRow(occurrence: Occurrence, past: Boolean, t: Texts, onClick: () -> Unit) {
    val zone = ZoneId.systemDefault()
    val tint = Color(occurrence.event.presentationColor())
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).alpha(if (past) .5f else 1f).clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).semantics(mergeDescendants = true) { contentDescription = occurrence.title + ", " + occurrence.timeLabel(t) }.padding(vertical = 6.dp).testTag("day-event-${occurrence.key}"), verticalAlignment = Alignment.CenterVertically) {
        val format = de.luma.calendar.i18n.Formats.time(t.context, t.locale)
        Column(Modifier.widthIn(min = 60.dp)) {
            if (occurrence.event.allDay) Text(t("Ganztägig"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            else {
                Text(occurrence.start.withZoneSameInstant(zone).format(format), style = MaterialTheme.typography.labelLarge)
                Text(occurrence.end.withZoneSameInstant(zone).format(format), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Box(Modifier.width(3.dp).fillMaxHeight().background(tint, CircleShape))
        Column(Modifier.weight(1f).padding(start = 10.dp)) {
            Text(occurrence.title, style = MaterialTheme.typography.bodyMedium, color = textInk(TextArea.LISTS, MaterialTheme.colorScheme.surfaceContainer) ?: Color.Unspecified, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (occurrence.event.location.isNotBlank()) Text(occurrence.event.location, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable private fun SetupStep(label: String, done: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(enabled = !done, onClick = onClick).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(22.dp).background(if (done) MaterialTheme.colorScheme.primary else Color.Transparent, CircleShape).border(1.5.dp, if (done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape), contentAlignment = Alignment.Center) {
            if (done) Icon(Icons.Check, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onPrimary)
        }
        Text(label, Modifier.weight(1f).padding(start = 12.dp), style = MaterialTheme.typography.bodyMedium, color = if (done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
        if (!done) Icon(Icons.Right, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

internal fun overviewShifts(plans: List<de.luma.calendar.model.ShiftPlan>, today: LocalDate) = de.luma.calendar.model.ShiftEngine.own(plans).map { plan -> Triple(plan, plan.day(today), plan.day(today.plusDays(1))) }

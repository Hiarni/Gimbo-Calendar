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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.saveable.rememberSaveable
import de.luma.calendar.*
import de.luma.calendar.i18n.*
import de.luma.calendar.model.*
import java.time.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun PlanTaskDialog(task: de.luma.calendar.model.CalendarTask, onDismiss: () -> Unit, onPlan: (java.time.LocalTime) -> Unit) {
    val t = texts()
    val next = java.time.LocalTime.now().plusHours(1).withMinute(0)
    val picker = rememberTimePickerState(next.hour, 0, true)
    AlertDialog(onDismissRequest = onDismiss, title = { Text(t("„%1\$s“ einplanen", task.title)) }, text = { Column { Text(t("Legt heute einen Termin von einer Stunde an."), style = MaterialTheme.typography.bodySmall); TimeInput(picker) } },
        confirmButton = { TextButton({ onPlan(java.time.LocalTime.of(picker.hour, picker.minute)) }, Modifier.testTag("day-plan-confirm")) { Text(t("Einplanen")) } },
        dismissButton = { TextButton(onDismiss) { Text(t("Abbrechen")) } })
}

@Composable fun PlanningOverview(state: CalendarState, events: List<Occurrence>, open: (Occurrence) -> Unit, onDate: (LocalDate) -> Unit, onTasks: () -> Unit, onCategories: () -> Unit,
    onQuickAdd: (String) -> Unit = {}, onAllowNotifications: () -> Unit = {}, onPrecise: () -> Unit = {}, onSettings: () -> Unit = {}, onFinishTask: (de.luma.calendar.model.CalendarTask) -> Unit = {}, onShifts: () -> Unit = {}, onPlanTask: (de.luma.calendar.model.CalendarTask, java.time.LocalTime) -> Unit = { _, _ -> }) {
    val t = texts()
    var planning by remember { mutableStateOf<de.luma.calendar.model.CalendarTask?>(null) }
    val today = rememberToday()
    val context = androidx.compose.ui.platform.LocalContext.current
    var permissionsRevision by remember { mutableIntStateOf(0) }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) { permissionsRevision++; onPauseOrDispose { } }
    val notifications = remember(permissionsRevision) { de.luma.calendar.reminders.ReminderScheduler.notificationsAllowed(context) }
    val precise = remember(permissionsRevision) { de.luma.calendar.reminders.ReminderScheduler.precise(context) }
    val setupPrefs = remember { context.getSharedPreferences("ui", 0) }
    var setupHidden by remember { mutableStateOf(setupPrefs.getBoolean("setup-hidden", false)) }
    var quick by rememberSaveable { mutableStateOf("") }
    val todayEvents = events.filter { overlapsDay(it, today) && !ShiftEngine.isShift(it.event) }
    val shiftDays = remember(state.shifts, today) { state.shifts.filter { it.enabled }.map { plan -> Triple(plan, plan.day(today), plan.day(today.plusDays(1))) } }
    val dueToday = state.tasks.filter { !it.completed && it.due?.let(LocalDate::parse)?.let { d -> !d.isAfter(today) } == true }.take(6)
    val tasks = state.tasks.filter { !it.completed }
    val overdue = tasks.count { it.due?.let(LocalDate::parse)?.isBefore(today) == true }
    planning?.let { task -> PlanTaskDialog(task, { planning = null }) { time -> onPlanTask(task, time); planning = null } }
    LazyColumn(Modifier.fillMaxSize().testTag("planning-overview"), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 100.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                Column(Modifier.fillMaxWidth().padding(22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(today.pretty(t.locale), style = MaterialTheme.typography.labelLarge)
                    Text(t("Deine Woche im Blick"), style = MaterialTheme.typography.headlineSmall)
                    Text(t.plural("%1\$s Termine heute", todayEvents.size) + " · " + t.plural("%1\$s offene Aufgaben", tasks.size), color = MaterialTheme.colorScheme.onPrimaryContainer)
                    if (overdue > 0) TextButton(onTasks) { Text(t.plural("%1\$s Aufgaben überfällig", overdue)) }
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        (0L..6L).forEach { day ->
                            val date = today.plusDays(day)
                            val count = events.count { overlapsDay(it, date) && !ShiftEngine.isShift(it.event) }
                            Surface(onClick = { onDate(date) }, color = if (day == 0L) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface, contentColor = if (day == 0L) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface, shape = RoundedCornerShape(18.dp)) {
                                Column(Modifier.widthIn(min = 48.dp).padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(date.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, t.locale), style = MaterialTheme.typography.labelSmall)
                                    Text(date.dayOfMonth.toString(), style = MaterialTheme.typography.titleMedium)
                                    Text(if (count == 0) "·" else count.toString(), style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            }
        }
        item {
            OutlinedTextField(quick, { quick = it.take(200) }, Modifier.fillMaxWidth().testTag("quick-add"), singleLine = true, shape = RoundedCornerShape(18.dp),
                placeholder = { Text(t("Schnell eintragen …"), maxLines = 1) }, supportingText = { Text(t("z. B. „Zahnarzt morgen 10 Uhr“")) }, leadingIcon = { Icon(Icons.Add, null) },
                trailingIcon = { if (quick.isNotBlank()) IconButton({ onQuickAdd(quick); quick = "" }) { Icon(Icons.Check, t("Eintragen")) } },
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { if (quick.isNotBlank()) { onQuickAdd(quick); quick = "" } }))
        }
        if (!setupHidden && (!notifications || !precise || !state.settings.holidays)) item {
            Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.testTag("setup-card")) {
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
        if (shiftDays.isNotEmpty() || dueToday.isNotEmpty()) item {
            Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.testTag("day-planner")) {
                Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(t("Mein Tag"), style = MaterialTheme.typography.titleMedium)
                    shiftDays.forEach { (plan, now, next) ->
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onShifts).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Box(Modifier.size(38.dp).background(now.type?.let { Color(it.color) } ?: MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
                                Text(now.type?.short ?: "·", fontWeight = FontWeight.Bold, color = now.type?.let { Color(textOnAccent(it.color.toInt())) } ?: MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Column(Modifier.weight(1f)) {
                                Text(now.type?.let { listOf(it.name, if (it.start != null && !it.off) "${it.start}–${it.end}" else "").filter(String::isNotEmpty).joinToString(" · ") } ?: t("keine Schicht"), style = MaterialTheme.typography.titleSmall)
                                Text(listOfNotNull(if (state.shifts.count { it.enabled } > 1) plan.name else null, now.phase?.name, t("Morgen: %1\$s", next.type?.name ?: t("keine Schicht"))).joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    if (shiftDays.isNotEmpty() && dueToday.isNotEmpty()) HorizontalDivider()
                    dueToday.forEach { task ->
                        Row(Modifier.toggleable(false, enabled = !state.busy, role = androidx.compose.ui.semantics.Role.Checkbox) { onFinishTask(task) }.testTag("day-task-${task.id}"), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(false, null, enabled = !state.busy)
                            Text(task.title, Modifier.weight(1f), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            if (task.due != null && LocalDate.parse(task.due).isBefore(today)) Text(t("überfällig"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                            IconButton({ planning = task }, Modifier.testTag("day-plan-${task.id}"), enabled = !state.busy) { Icon(Icons.Clock, t("Zeit einplanen"), Modifier.size(20.dp)) }
                        }
                    }
                }
            }
        }
        item { Row(verticalAlignment = Alignment.CenterVertically) { Text(t("Als Nächstes"), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f)); TextButton({ onDate(today) }) { Text(t("Kalender")) } } }
        val upcoming = events.filter { it.end.toInstant() > Instant.now() && !ShiftEngine.isShift(it.event) }.take(5)
        if (upcoming.isEmpty()) item { Text(t("Platz für deine Pläne."), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(upcoming, key = { it.key }) { value -> EventCard(value) { open(value) } }
        item {
            Surface(onClick = onTasks, shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
                Row(Modifier.fillMaxWidth().padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Check, null, tint = MaterialTheme.colorScheme.primary)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(t("Aufgaben"), style = MaterialTheme.typography.titleMedium)
                        Text(t("%1\$s offen · %2\$s überfällig", tasks.size, overdue), style = MaterialTheme.typography.bodySmall)
                    }
                    Icon(Icons.Right, null)
                }
            }
        }
        item { Row(verticalAlignment = Alignment.CenterVertically) { Text(t("Kategorien"), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f)); TextButton(onCategories) { Text(t("Verwalten")) } } }
        items(state.categories, key = { "category-${it.id}" }) { category ->
            val count = events.count { it.event.categoryId == category.id }
            Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).background(Color(category.color), CircleShape))
                    Text(category.name, Modifier.weight(1f).padding(start = 12.dp))
                    Text(t("%1\$s diese Woche", count), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        if (state.categories.isEmpty()) item { TextButton(onCategories) { Icon(Icons.Tag, null); Spacer(Modifier.width(8.dp)); Text(t("Kategorien einrichten")) } }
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

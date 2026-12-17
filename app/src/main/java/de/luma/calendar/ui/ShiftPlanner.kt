package de.luma.calendar.ui

import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.luma.calendar.*
import de.luma.calendar.i18n.*
import de.luma.calendar.model.*
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt
import android.content.ClipData
import android.content.Intent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.stateDescription
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun ShiftType.time(): String = if (start == null || end == null || off) "" else "$start–$end"
@Composable
private fun hours(minutes: Int): String = if (minutes % 60 == 0) "${minutes / 60}" else java.text.NumberFormat.getNumberInstance(texts().locale).apply { maximumFractionDigits = 2; isGroupingUsed = false }.format(minutes / 60.0)
@Composable
private fun signed(minutes: Int): String = (if (minutes > 0) "+" else if (minutes < 0) "−" else "") + hours(kotlin.math.abs(minutes))

@Composable private fun ShiftCell(type: ShiftType?, label: String? = null, size: Int = 40, selected: Boolean = false, faded: Boolean = false, onClick: (() -> Unit)? = null) {
    val back = type?.let { Color(it.color) } ?: MaterialTheme.colorScheme.surfaceContainerHighest
    val ink = type?.let { Color(textOnAccent(it.color.toInt())) } ?: MaterialTheme.colorScheme.onSurfaceVariant
    val content: @Composable () -> Unit = {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            if (label != null) Text(label, fontSize = 9.sp, color = ink.copy(alpha = .8f), maxLines = 1)
            Text(type?.short ?: "·", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = ink, maxLines = 1)
        }
    }
    val shape = RoundedCornerShape(10.dp); val fill = back.copy(alpha = if (faded) .45f else 1f)
    val border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.onSurface) else null
    if (onClick != null) Surface(onClick = onClick, shape = shape, color = fill, border = border, modifier = Modifier.size(size.dp), content = content)
    else Surface(Modifier.size(size.dp).semantics(mergeDescendants = true) {}, shape = shape, color = fill, border = border, content = content)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable fun ShiftPlanner(state: CalendarState, model: CalendarViewModel, onBack: () -> Unit) {
    val t = texts(); val locale = t.locale
    val today = LocalDate.now()
    val draft by model.shiftDraft.collectAsState()
    var choosing by rememberSaveable { mutableStateOf(false) }
    var removing by rememberSaveable { mutableStateOf<Long?>(null) }
    var hoursOf by rememberSaveable { mutableStateOf<Long?>(null) }
    var sharing by rememberSaveable { mutableStateOf<Long?>(null) }
    var shareFailed by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current; val scope = rememberCoroutineScope()
    CompletionEffect(state.categoryCompletion) { model.shiftDraft.value = null }
    val nextId = (state.shifts.maxOfOrNull { it.id } ?: 0) + 1
    val holidays = remember(state.holidays, state.settings, locale) { ShiftWork.holidays(state.holidays.visible(state.settings), locale) }
    draft?.let { current -> ShiftPlanEditor(current, state, holidays, { model.clearFormError(); model.saveShiftPlan(it) }) { model.shiftDraft.value = null }; return }
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { java.io.File(context.cacheDir, "shared").listFiles()?.filter { it.lastModified() < System.currentTimeMillis() - 3_600_000 }?.forEach { it.delete() } } }
    fun share(plan: ShiftPlan, months: Long) = scope.launch {
        try {
            val first = YearMonth.from(today).atDay(1)
            val name = plan.name.filter { it.isLetterOrDigit() || it in " -_" }.trim().ifEmpty { "Shifts" } + ".ics"
            val file = withContext(Dispatchers.IO) { java.io.File(context.cacheDir, "shared").apply { mkdirs(); listFiles()?.forEach { it.delete() } }.resolve(name).apply { writeText(de.luma.calendar.data.ShiftStore.ics(plan, first, first.plusMonths(months)), Charsets.UTF_8) } }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.attachments", file)
            val send = Intent(Intent.ACTION_SEND).setType("text/calendar").putExtra(Intent.EXTRA_STREAM, uri).putExtra(Intent.EXTRA_SUBJECT, plan.name).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            send.clipData = ClipData.newRawUri(name, uri)
            context.startActivity(Intent.createChooser(send, t("Schichtplan teilen")))
        } catch (cancelled: CancellationException) { throw cancelled } catch (_: Exception) { shareFailed = true }
    }
    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack) { Icon(Icons.Back, t("Zurück")) }
            Text(t("Schichtplan"), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 120.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item { Text(t("Schichten erscheinen im Kalender, in der Heute-Ansicht und in den Widgets. Tippe im Kalender auf eine Schicht, um einen einzelnen Tag zu ändern, etwa bei Tausch, Urlaub oder Krankheit."), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            if (shareFailed) item { Text(t("Keine passende App gefunden."), color = MaterialTheme.colorScheme.error) }
            if (state.shifts.isEmpty()) item {
                Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                    Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(t("Noch kein Schichtplan"), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        Text(t("Wähle dein Schichtsystem. Schichten, Zeiten und Farben kannst du danach anpassen."), color = MaterialTheme.colorScheme.onPrimaryContainer)
                        Button({ choosing = true }, Modifier.testTag("shift-create")) { Text(t("Schichtplan anlegen")) }
                    }
                }
            }
            items(state.shifts, key = { it.id }) { plan ->
                val month = YearMonth.from(today)
                val worked = remember(plan, month) { plan.days(month.atDay(1), month.plusMonths(1).atDay(1)).mapNotNull { it.type }.filter { !it.off } }
                val planned = remember(plan, month, holidays) { ShiftWork.month(plan, month, holidays.keys).planned }
                val day = remember(plan, today) { plan.day(today) }
                val account = remember(plan, month, holidays) { if (plan.target > 0) ShiftWork.account(plan, month, holidays.keys) else null }
                Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.testTag("shift-plan-${plan.id}")) {
                    Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(plan.name, style = MaterialTheme.typography.titleMedium)
                                Text(t("Heute: %1\$s", day.type?.let { listOf(it.name, it.time()).filter(String::isNotEmpty).joinToString(" · ") } ?: t("keine Schicht")) + (day.phase?.let { " · " + it.name } ?: ""),
                                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(plan.enabled, { model.saveShiftPlan(plan.copy(enabled = it)) }, Modifier.semantics { contentDescription = t("Im Kalender anzeigen") }, enabled = !state.busy)
                        }
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            plan.cycle.forEach { ShiftCell(plan.type(it), size = 30) }
                        }
                        Text(t("%1\$s: %2\$s · %3\$s Stunden", month.atDay(1).format(Formats.monthTitle(locale)), t.plural("%1\$s Schichten", worked.size), hours(planned)),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        account?.let { Text(t("Soll %1\$s Std. · Saldo %2\$s Std.", hours(it.target ?: 0), signed(it.balance ?: 0)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("shift-balance-${plan.id}")) }
                        plan.breaks.firstNotNullOfOrNull { rule -> rule.starts(today.plusYears(2)).firstOrNull { it >= today }?.let { rule to it } }?.let { (rule, start) ->
                            Text(t("Nächste Sonderphase: %1\$s ab %2\$s", rule.name, start.pretty(locale)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton({ model.clearFormError(); model.shiftDraft.value = ShiftDraft(plan) }, enabled = !state.busy) { Text(t("Bearbeiten")) }
                            OutlinedButton({ hoursOf = plan.id }, Modifier.testTag("shift-hours-${plan.id}")) { Text(t("Stunden")) }
                            OutlinedButton({ shareFailed = false; sharing = plan.id }, Modifier.testTag("shift-share-${plan.id}")) { Text(t("Teilen")) }
                            TextButton({ removing = plan.id }, enabled = !state.busy) { Text(t("Entfernen")) }
                        }
                    }
                }
            }
            val active = state.shifts.filter { it.enabled }
            if (active.size >= 2) item {
                val runs = remember(active, today) { ShiftWork.freeTogether(active, today, today.plusMonths(3)).take(8) }
                SectionCard(t("Gemeinsam frei"), t("Tage ohne Arbeitsschicht in allen aktiven Plänen, nächste 3 Monate.")) {
                    if (runs.isEmpty()) Text(t("Keine gemeinsamen freien Tage in den nächsten 3 Monaten."), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    runs.forEach { (from, until) ->
                        val weekend = generateSequence(from) { it.plusDays(1) }.takeWhile { it <= until }.map { it.dayOfWeek }.toSet().containsAll(setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY))
                        Row(Modifier.testTag("shift-free-$from"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(if (from == until) from.pretty(locale) else "${from.pretty(locale)} – ${until.pretty(locale)}", Modifier.weight(1f))
                            if (weekend) Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.tertiaryContainer) { Text(t("Wochenende"), Modifier.padding(horizontal = 8.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall) }
                        }
                    }
                }
            }
            if (state.shifts.isNotEmpty() && state.shifts.size < 20) item {
                OutlinedButton({ choosing = true }, Modifier.fillMaxWidth().testTag("shift-add")) { Icon(Icons.Add, null); Spacer(Modifier.width(8.dp)); Text(t("Weiteren Schichtplan anlegen")) }
            }
        }
    }
    if (choosing) AlertDialog(onDismissRequest = { choosing = false }, title = { Text(t("Schichtsystem wählen")) }, text = {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(ShiftPresets.models) { preset ->
                val sample = remember(preset) { ShiftPresets.plan(1, preset, today, { it }) }
                Surface(onClick = { model.clearFormError(); model.shiftDraft.value = ShiftDraft(ShiftPresets.plan(nextId, preset, today, { t(it) }, if (state.shifts.isEmpty()) t("Mein Schichtplan") else t("Schichtplan %1\$s", nextId))); choosing = false },
                    shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth().testTag("shift-preset-${ShiftPresets.models.indexOf(preset)}")) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(t(preset.name), style = MaterialTheme.typography.titleSmall)
                        Text(t(preset.hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(3.dp)) { sample.cycle.forEach { ShiftCell(sample.type(it), size = 22) } }
                    }
                }
            }
        }
    }, confirmButton = {}, dismissButton = { TextButton({ choosing = false }) { Text(t("Abbrechen")) } })
    state.shifts.firstOrNull { it.id == removing }?.let { plan -> AlertDialog(onDismissRequest = { removing = null }, title = { Text(t("Schichtplan entfernen?")) }, text = { Text(t("„%1\$s“ wird mit allen Tagesänderungen entfernt. Termine bleiben erhalten.", plan.name)) },
        confirmButton = { TextButton({ model.removeShiftPlan(plan.id); removing = null }, Modifier.testTag("shift-remove-confirm")) { Text(t("Entfernen")) } }, dismissButton = { TextButton({ removing = null }) { Text(t("Abbrechen")) } }) }
    state.shifts.firstOrNull { it.id == hoursOf }?.let { plan -> ShiftHoursDialog(plan, holidays.keys) { hoursOf = null } }
    state.shifts.firstOrNull { it.id == sharing }?.let { plan -> AlertDialog(onDismissRequest = { sharing = null }, title = { Text(t("Schichtplan teilen")) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(t("Als Kalenderdatei (ICS) senden, etwa an Familie oder Kollegen."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            listOf(1L to "Dieser Monat", 3L to "Nächste 3 Monate", 12L to "Nächste 12 Monate").forEach { (months, label) ->
                OutlinedButton({ share(plan, months); sharing = null }, Modifier.fillMaxWidth().testTag("shift-share-range-$months")) { Text(t(label)) }
            }
        }
    }, confirmButton = {}, dismissButton = { TextButton({ sharing = null }) { Text(t("Abbrechen")) } }) }
}

@Composable private fun HoursRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) { Text(label, Modifier.weight(1f)); Text(value, fontWeight = FontWeight.Bold) }
}

@Composable private fun ShiftHoursDialog(plan: ShiftPlan, holidays: Set<LocalDate>, onDismiss: () -> Unit) {
    val t = texts(); val locale = t.locale
    var month by rememberSaveable { mutableStateOf(YearMonth.now().toString()) }
    val shown = YearMonth.parse(month)
    val account = remember(plan, shown, holidays) { ShiftWork.account(plan, shown, holidays) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(t("Stundenkonto")) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()).testTag("shift-hours"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton({ month = shown.minusMonths(1).toString() }) { Icon(Icons.Left, t("Vorheriger Zeitraum")) }
                Text(shown.atDay(1).format(Formats.monthTitle(locale)), Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleSmall)
                IconButton({ month = shown.plusMonths(1).toString() }) { Icon(Icons.Right, t("Nächster Zeitraum")) }
            }
            HoursRow(t("Geplant (Ist)"), t("%1\$s Std.", hours(account.planned)))
            account.target?.let { target ->
                HoursRow(t("Soll"), t("%1\$s Std.", hours(target)))
                HoursRow(t("Differenz"), t("%1\$s Std.", signed(account.planned - target)))
                HoursRow(t("Saldo seit Planbeginn"), t("%1\$s Std.", signed(account.balance ?: 0)))
            } ?: Text(t("Soll-Stunden im Schichtplan eintragen, um Differenz und Saldo zu sehen."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            HorizontalDivider()
            HoursRow(t("Nachtstunden (22–6 Uhr)"), t("%1\$s Std.", hours(account.night)))
            HoursRow(t("Sonntagsstunden"), t("%1\$s Std.", hours(account.sunday)))
            HoursRow(t("Feiertagsstunden"), t("%1\$s Std.", hours(account.holiday)))
            HoursRow(t("Schichten an Feiertagen"), account.holidayShifts.toString())
        }
    }, confirmButton = {}, dismissButton = { TextButton(onDismiss) { Text(t("Schließen")) } })
}

@Composable private fun SectionCard(title: String, hint: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            hint?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            content()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun ShiftPainter(types: List<ShiftType>, cells: List<String>, brush: String, labels: List<String>? = null, onBrush: (String) -> Unit, onPaint: (Int) -> Unit) {
    val t = texts()
    Text(t("Schicht wählen, dann Tage antippen:"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        types.forEach { type -> FilterChip(brush == type.id, { onBrush(type.id) }, { Text(type.name) }, leadingIcon = { Box(Modifier.size(10.dp).background(Color(type.color), CircleShape)) }, modifier = Modifier.testTag("shift-brush-${type.id}")) }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        cells.forEachIndexed { i, id -> Box(Modifier.testTag("shift-cell-$i")) { ShiftCell(types.firstOrNull { it.id == id }, labels?.getOrNull(i) ?: "${i + 1}") { onPaint(i) } } }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable fun ShiftPlanEditor(draft: ShiftDraft, state: CalendarState, holidays: Map<LocalDate, String>, onSave: (ShiftPlan) -> Unit, onCancel: () -> Unit) {
    val t = texts(); val locale = t.locale
    val today = LocalDate.now()
    val context = LocalContext.current
    val initial = draft.initial
    var plan by draft.plan
    var remindField by rememberSaveable { mutableStateOf(false) }
    var brush by rememberSaveable { mutableStateOf(initial.cycle.first()) }
    var typeEdit by rememberSaveable { mutableStateOf<ShiftType?>(null) }
    var breakEdit by rememberSaveable { mutableStateOf<Pair<Int, ShiftBreak>?>(null) }
    var dateField by rememberSaveable { mutableStateOf<String?>(null) }
    var dayEdit by rememberSaveable { mutableStateOf<LocalDate?>(null) }
    var month by rememberSaveable { mutableStateOf(YearMonth.from(today).toString()) }
    var discard by rememberSaveable { mutableStateOf(false) }
    var addType by remember { mutableStateOf(false) }
    val problem = runCatching { plan.checked() }.exceptionOrNull()?.message?.let { t(it) }
    val n = plan.cycle.size
    val todayShift = runCatching { plan.day(today) }.getOrNull()
    val todayIndex = todayShift?.position ?: Math.floorMod(ChronoUnit.DAYS.between(LocalDate.parse(plan.anchor), today), n.toLong()).toInt()
    androidx.activity.compose.BackHandler { if (plan != initial) discard = true else onCancel() }
    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton({ if (plan != initial) discard = true else onCancel() }) { Icon(Icons.Close, t("Abbrechen")) }
            Text(t("Schichtplan bearbeiten"), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            Button({ onSave(plan) }, Modifier.padding(end = 12.dp).testTag("shift-save"), enabled = problem == null && !state.busy) { Text(t("Speichern")) }
        }
        LazyColumn(Modifier.weight(1f).testTag("shift-editor"), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            (problem ?: state.formError)?.let { item { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("shift-error")) } }
            item {
                OutlinedTextField(plan.name, { plan = plan.copy(name = it.take(40)) }, Modifier.fillMaxWidth().testTag("shift-name"), label = { Text(t("Name")) }, singleLine = true)
            }
            item {
                SectionCard(t("Schichten"), t("Zeiten, Farben und Kürzel. Frei-Tage zählen keine Stunden.")) {
                    plan.types.forEach { type ->
                        Surface(onClick = { typeEdit = type }, shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.testTag("shift-type-${type.id}")) {
                            Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                ShiftCell(type, size = 34)
                                Column(Modifier.weight(1f)) {
                                    Text(type.name, style = MaterialTheme.typography.titleSmall)
                                    Text(listOf(type.time().ifEmpty { t(if (type.off) "Frei" else "Ganztägig") }, if (type.minutes > 0) t("%1\$s Std.", hours(type.minutes)) else "", if (!type.shown) t("ausgeblendet") else "").filter(String::isNotEmpty).joinToString(" · "),
                                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                    if (plan.types.size < 20) Box {
                        OutlinedButton({ addType = true }, Modifier.testTag("shift-type-add")) { Icon(Icons.Add, null); Spacer(Modifier.width(8.dp)); Text(t("Schicht hinzufügen")) }
                        DropdownMenu(addType, { addType = false }) {
                            ShiftPresets.types.values.filter { preset -> plan.types.none { it.id == preset.id } }.forEach { preset ->
                                DropdownMenuItem({ Text(t(preset.name)) }, { plan = plan.copy(types = plan.types + preset.copy(name = t(preset.name))); addType = false }, leadingIcon = { Box(Modifier.size(12.dp).background(Color(preset.color), CircleShape)) })
                            }
                            DropdownMenuItem({ Text(t("Eigene Schicht")) }, {
                                val id = generateSequence(1) { it + 1 }.map { "C$it" }.first { id -> plan.types.none { it.id == id } }
                                typeEdit = ShiftType(id, "", "", gimboPalette[plan.types.size % gimboPalette.size], "08:00", "16:00"); addType = false
                            })
                        }
                    }
                }
            }
            item {
                SectionCard(t("Rhythmus"), t.plural("%1\$s Tage", n) + " · " + t("wiederholt sich fortlaufend")) {
                    ShiftPainter(plan.types, plan.cycle, brush, onBrush = { brush = it }) { i -> plan = plan.copy(cycle = plan.cycle.toMutableList().also { it[i] = brush }) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton({ plan = plan.copy(cycle = plan.cycle + brush) }, enabled = n < 366, modifier = Modifier.testTag("shift-day-add")) { Text(t("Tag anfügen")) }
                        OutlinedButton({ plan = plan.copy(cycle = plan.cycle.dropLast(1), breaks = plan.breaks.map { it.copy(position = it.position.coerceAtMost(n - 2)) }) }, enabled = n > 1) { Text(t("Letzten Tag entfernen")) }
                    }
                    HorizontalDivider()
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(t("Heute ist Tag %1\$s im Rhythmus", todayIndex + 1), style = MaterialTheme.typography.titleSmall, modifier = Modifier.testTag("shift-today"))
                            Text(listOfNotNull(todayShift?.phase?.name, (todayShift?.type ?: plan.type(plan.cycle[todayIndex]))?.name).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton({ plan = plan.copy(anchor = LocalDate.parse(plan.anchor).plusDays(1).toString()) }, Modifier.testTag("shift-today-minus")) { Icon(Icons.Left, t("Einen Tag früher")) }
                        IconButton({ plan = plan.copy(anchor = LocalDate.parse(plan.anchor).minusDays(1).toString()) }, Modifier.testTag("shift-today-plus")) { Icon(Icons.Right, t("Einen Tag später")) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        AssistChip({ dateField = "from" }, { Text(t("Gilt ab %1\$s", LocalDate.parse(plan.from).pretty(locale))) })
                        AssistChip({ dateField = "end" }, { Text(plan.end?.let { t("Endet %1\$s", LocalDate.parse(it).pretty(locale)) } ?: t("Ohne Ende")) })
                        if (plan.end != null) IconButton({ plan = plan.copy(end = null) }) { Icon(Icons.Close, t("Ende entfernen")) }
                    }
                }
            }
            item {
                SectionCard(t("Sonderphasen"), t("Wiederkehrende Blöcke, die den Rhythmus unterbrechen, zum Beispiel alle 3 Monate 3 Wochen Regie. Danach geht es an einer wählbaren Stelle weiter.")) {
                    plan.breaks.forEachIndexed { index, rule ->
                        Surface(onClick = { breakEdit = index to rule }, shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.testTag("shift-break-$index")) {
                            Column(Modifier.fillMaxWidth().padding(12.dp)) {
                                Text(rule.name, style = MaterialTheme.typography.titleSmall)
                                Text(t("Alle %1\$s %2\$s ab %3\$s · %4\$s", rule.every, t(rule.unit.label), LocalDate.parse(rule.first).pretty(locale), t.plural("%1\$s Tage", rule.days)), style = MaterialTheme.typography.bodySmall)
                                Text(when (rule.resume) { ShiftResume.POSITION -> t("Danach weiter mit Tag %1\$s (%2\$s)", rule.position + 1, plan.type(plan.cycle.getOrElse(rule.position) { plan.cycle[0] })?.name.orEmpty()); else -> t(rule.resume.label) },
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    if (plan.breaks.size < 10) OutlinedButton({
                        val regie = plan.types.firstOrNull { it.id == "R" }?.id ?: plan.cycle.first()
                        val free = plan.types.firstOrNull { it.off }?.id ?: regie
                        breakEdit = -1 to ShiftBreak(t("Regie"), today.with(java.time.temporal.TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY)).toString(), 3, ShiftEvery.MONTHS, 21,
                            listOf(regie, regie, regie, regie, regie, free, free), byWeekday = true, position = 0)
                    }, Modifier.testTag("shift-break-add")) { Icon(Icons.Add, null); Spacer(Modifier.width(8.dp)); Text(t("Sonderphase hinzufügen")) }
                }
            }
            item {
                SectionCard(t("Erinnerung am Vorabend"), t("Benachrichtigung am Abend vor jeder Schicht mit Schichtname und Zeiten. Freie Tage werden übersprungen.")) {
                    Row(Modifier.toggleable(plan.remind, role = androidx.compose.ui.semantics.Role.Switch) { plan = plan.copy(remind = it) }.testTag("shift-remind"), verticalAlignment = Alignment.CenterVertically) {
                        Text(t("Am Vorabend erinnern"), Modifier.weight(1f))
                        Switch(plan.remind, null)
                    }
                    if (plan.remind) {
                        AssistChip({ remindField = true }, { Text(t("Um %1\$s", Formats.timeText(context, locale, plan.remindAt))) }, Modifier.testTag("shift-remind-time"))
                        if (!de.luma.calendar.reminders.ReminderScheduler.notificationsAllowed(context)) {
                            Text(t("Ohne Benachrichtigungsfreigabe bleiben Erinnerungen stumm; Freigabe später in den Einstellungen möglich."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                            TextButton({ runCatching { context.startActivity(Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)) } }) { Text(t("Benachrichtigungen erlauben")) }
                        }
                    }
                }
            }
            item {
                val targetStart = if (plan.target > 0) hours(plan.target) else ""
                var targetText by rememberSaveable { mutableStateOf(targetStart) }
                SectionCard(t("Stundenkonto"), t("Soll-Stunden für Differenz und Saldo. Leer lassen, wenn es kein Soll gibt.")) {
                    OutlinedTextField(targetText, { value -> targetText = value.filter { it.isDigit() || it == ',' || it == '.' }.take(6); plan = plan.copy(target = ((targetText.replace(',', '.').toDoubleOrNull() ?: 0.0) * 60).roundToInt()) },
                        Modifier.width(160.dp).testTag("shift-target"), label = { Text(t("Soll-Stunden")) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(!plan.weekly, { plan = plan.copy(weekly = false) }, { Text(t("pro Monat")) })
                        FilterChip(plan.weekly, { plan = plan.copy(weekly = true) }, { Text(t("pro Woche")) }, Modifier.testTag("shift-target-weekly"))
                    }
                }
            }
            item {
                val shown = YearMonth.parse(month)
                val first = shown.atDay(1)
                val offset = Math.floorMod(first.dayOfWeek.value - (if (state.settings.mondayFirst) 1 else 7), 7)
                val days = remember(plan, shown) { runCatching { plan.checked().days(first, shown.plusMonths(1).atDay(1)) }.getOrDefault(emptyList()) }
                SectionCard(t("Vorschau")) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton({ month = shown.minusMonths(1).toString() }) { Icon(Icons.Left, t("Vorheriger Zeitraum")) }
                        Text(first.format(Formats.monthTitle(locale)), Modifier.weight(1f).testTag("shift-preview-month"), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleSmall)
                        IconButton({ month = shown.plusMonths(1).toString() }) { Icon(Icons.Right, t("Nächster Zeitraum")) }
                    }
                    val order = (0 until 7).map { DayOfWeek.of(Math.floorMod((if (state.settings.mondayFirst) 0 else 6) + it, 7) + 1) }
                    Row { order.forEach { Text(it.getDisplayName(TextStyle.NARROW, locale), Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall) } }
                    (0 until (offset + days.size + 6) / 7).forEach { week ->
                        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            (0 until 7).forEach { col ->
                                val day = days.getOrNull(week * 7 + col - offset)
                                Box(Modifier.weight(1f).aspectRatio(.9f), contentAlignment = Alignment.Center) {
                                    if (day != null) {
                                        val holiday = holidays[day.date]
                                        val back = day.type?.let { Color(it.color) } ?: MaterialTheme.colorScheme.surfaceContainerHighest
                                        Surface(onClick = { dayEdit = day.date }, shape = RoundedCornerShape(8.dp), color = back.copy(alpha = if (day.phase != null) .7f else 1f),
                                            border = if (day.date == today) BorderStroke(2.dp, MaterialTheme.colorScheme.onSurface) else if (day.changed) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
                                            modifier = Modifier.fillMaxSize().testTag("shift-preview-${day.date}").semantics { if (holiday != null) stateDescription = holiday }) {
                                            val ink = day.type?.let { Color(textOnAccent(it.color.toInt())) } ?: MaterialTheme.colorScheme.onSurfaceVariant
                                            Box {
                                                Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                                                    Text(day.date.dayOfMonth.toString(), fontSize = 10.sp, color = ink.copy(alpha = .8f))
                                                    Text(day.type?.short ?: "", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = ink, maxLines = 1, overflow = TextOverflow.Clip)
                                                }
                                                if (holiday != null) Box(Modifier.align(Alignment.TopEnd).padding(3.dp).size(7.dp).background(MaterialTheme.colorScheme.error, CircleShape).testTag("shift-holiday-${day.date}"))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    val minutes = days.mapNotNull { it.type }.filter { !it.off }
                    val planned = remember(plan, shown) { runCatching { ShiftWork.month(plan.checked(), shown, emptySet()).planned }.getOrDefault(0) }
                    Text(t("%1\$s · %2\$s Stunden", t.plural("%1\$s Schichten", minutes.size), hours(planned)), style = MaterialTheme.typography.bodyMedium)
                    Text(days.mapNotNull { it.type }.groupingBy { it }.eachCount().entries.joinToString(" · ") { "${it.key.name} ${it.value}" }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(t("Tippe auf einen Tag, um ihn einzeln zu ändern."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (plan.overrides.isNotEmpty()) item {
                SectionCard(t("Tagesänderungen")) {
                    plan.overrides.toSortedMap().entries.toList().takeLast(30).forEach { (date, id) ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(LocalDate.parse(date).pretty(locale), Modifier.weight(1f))
                            Text(if (id.isEmpty()) t("keine Schicht") else plan.type(id)?.name.orEmpty(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            IconButton({ plan = plan.copy(overrides = plan.overrides - date) }) { Icon(Icons.Close, t("Änderung entfernen")) }
                        }
                    }
                }
            }
        }
    }
    typeEdit?.let { type -> ShiftTypeDialog(type, plan, { typeEdit = null }, onRemove = { plan = plan.copy(types = plan.types.filterNot { it.id == type.id }, overrides = plan.overrides.filterValues { it != type.id }); typeEdit = null }) { value ->
        plan = plan.copy(types = if (plan.types.any { it.id == value.id }) plan.types.map { if (it.id == value.id) value else it } else plan.types + value); typeEdit = null
    } }
    breakEdit?.let { (index, rule) -> ShiftBreakDialog(rule, plan, { breakEdit = null }, onRemove = if (index >= 0) ({ plan = plan.copy(breaks = plan.breaks.filterIndexed { i, _ -> i != index }); breakEdit = null }) else null) { value ->
        plan = plan.copy(breaks = if (index >= 0) plan.breaks.mapIndexed { i, b -> if (i == index) value else b } else plan.breaks + value); breakEdit = null
    } }
    if (remindField) {
        val current = LocalTime.parse(plan.remindAt)
        val picker = rememberTimePickerState(current.hour, current.minute, true)
        AlertDialog(onDismissRequest = { remindField = false }, title = { Text(t("Erinnerung am Vorabend")) }, text = { TimeInput(picker) },
            confirmButton = { TextButton({ plan = plan.copy(remindAt = LocalTime.of(picker.hour, picker.minute).toString()); remindField = false }) { Text(t("Übernehmen")) } },
            dismissButton = { TextButton({ remindField = false }) { Text(t("Abbrechen")) } })
    }
    dayEdit?.let { date -> ShiftDayDialog(plan, date, { dayEdit = null }) { id -> plan = plan.copy(overrides = if (id == null) plan.overrides - date.toString() else plan.overrides + (date.toString() to id)); dayEdit = null } }
    dateField?.let { field ->
        DatePickerDialog(LocalDate.parse(if (field == "from") plan.from else plan.end ?: plan.from), { dateField = null }) { d ->
            plan = if (field == "from") plan.copy(from = d.toString()) else plan.copy(end = d.toString()); dateField = null
        }
    }
    if (discard) AlertDialog(onDismissRequest = { discard = false }, title = { Text(t("Änderungen verwerfen?")) }, text = { Text(t("Deine Eingaben wurden noch nicht gespeichert.")) },
        confirmButton = { TextButton({ discard = false; onCancel() }) { Text(t("Verwerfen")) } }, dismissButton = { TextButton({ discard = false }) { Text(t("Weiter bearbeiten")) } })
}

@Composable fun ShiftDayDialog(plan: ShiftPlan, date: LocalDate, onDismiss: () -> Unit, onPlanner: (() -> Unit)? = null, onSet: (String?) -> Unit) {
    val t = texts(); val locale = t.locale
    val day = remember(plan, date) { plan.day(date) }
    val planned = remember(plan, date) { plan.copy(overrides = plan.overrides - date.toString()).day(date).type }
    val context = LocalContext.current
    val holiday by produceState<String?>(null, date, locale) {
        value = withContext(Dispatchers.IO) { runCatching { ShiftWork.holidays(de.luma.calendar.data.HolidayStore(context).read().visible(de.luma.calendar.data.SettingsStore(context).read()), locale)[date] }.getOrNull() }
    }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(date.pretty(locale)) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            holiday?.let { Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.testTag("shift-day-holiday")) {
                Text(t("Feiertag") + ": " + it, Modifier.padding(horizontal = 10.dp, vertical = 4.dp), color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.labelLarge)
            } }
            Text(t("Geplant: %1\$s", planned?.name ?: t("keine Schicht")) + (day.phase?.let { " · " + it.name } ?: ""), color = MaterialTheme.colorScheme.onSurfaceVariant)
            plan.types.forEach { type ->
                Surface(onClick = { onSet(type.id) }, shape = RoundedCornerShape(14.dp), color = if (day.type == type) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth().testTag("shift-day-${type.id}")) {
                    Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        ShiftCell(type, size = 30); Text(type.name, Modifier.weight(1f)); Text(type.time(), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            TextButton({ onSet("") }, Modifier.testTag("shift-day-none")) { Text(t("Keine Schicht an diesem Tag")) }
            if (day.changed) TextButton({ onSet(null) }, Modifier.testTag("shift-day-reset")) { Text(t("Wie geplant")) }
            onPlanner?.let { TextButton(it) { Text(t("Schichtplan öffnen")) } }
        }
    }, confirmButton = {}, dismissButton = { TextButton(onDismiss) { Text(t("Schließen")) } })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun ShiftTypeDialog(initial: ShiftType, plan: ShiftPlan, onDismiss: () -> Unit, onRemove: () -> Unit, onSave: (ShiftType) -> Unit) {
    val t = texts()
    var value by rememberSaveable { mutableStateOf(initial) }
    var timeField by rememberSaveable { mutableStateOf<String?>(null) }
    val used = plan.cycle.contains(initial.id) || plan.breaks.any { initial.id in it.pattern }
    val problem = runCatching { value.checked() }.exceptionOrNull()?.message?.let { t(it) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(t(if (plan.types.any { it.id == initial.id }) "Schicht bearbeiten" else "Schicht hinzufügen")) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(value.name, { name -> value = value.copy(name = name.take(30), short = if (value.short.isEmpty() || value.short == value.name.take(1).uppercase()) name.take(1).uppercase() else value.short) }, Modifier.fillMaxWidth().testTag("shift-type-name"), label = { Text(t("Name")) }, singleLine = true)
            OutlinedTextField(value.short, { value = value.copy(short = it.take(4)) }, Modifier.fillMaxWidth(), label = { Text(t("Kürzel")) }, singleLine = true)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(t("Frei-Tag ohne Arbeitszeit"), Modifier.weight(1f))
                Switch(value.off, { value = value.copy(off = it) })
            }
            if (!value.off) Row(verticalAlignment = Alignment.CenterVertically) {
                Text(t("Mit Uhrzeit"), Modifier.weight(1f))
                Switch(value.start != null, { value = if (it) value.copy(start = "08:00", end = "16:00") else value.copy(start = null, end = null) })
            }
            if (!value.off && value.start != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip({ timeField = "start" }, { Text(t("Beginn %1\$s", value.start!!)) })
                AssistChip({ timeField = "end" }, { Text(t("Ende %1\$s", value.end!!)) })
            }
            if (value.minutes > 0) Text(t("%1\$s Std.", hours(value.minutes)) + if (value.end!! <= value.start!!) " · " + t("endet am Folgetag") else "", style = MaterialTheme.typography.bodySmall)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(t("Im Kalender anzeigen"), Modifier.weight(1f))
                Switch(value.shown, { value = value.copy(shown = it) })
            }
            ColorPicker(value.color) { value = value.copy(color = it) }
            if (plan.types.any { it.id == initial.id }) TextButton(onRemove, enabled = !used && plan.types.size > 1) { Text(t(if (used) "Wird im Rhythmus verwendet" else "Schicht entfernen")) }
            problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }, confirmButton = { TextButton({ onSave(value.checked()) }, enabled = problem == null, modifier = Modifier.testTag("shift-type-save")) { Text(t("Übernehmen")) } }, dismissButton = { TextButton(onDismiss) { Text(t("Abbrechen")) } })
    timeField?.let { field ->
        val current = LocalTime.parse(if (field == "start") value.start!! else value.end!!)
        val picker = rememberTimePickerState(current.hour, current.minute, true)
        AlertDialog(onDismissRequest = { timeField = null }, title = { Text(t(if (field == "start") "Beginn" else "Ende")) }, text = { TimeInput(picker) },
            confirmButton = { TextButton({ val text = LocalTime.of(picker.hour, picker.minute).toString(); value = if (field == "start") value.copy(start = text) else value.copy(end = text); timeField = null }) { Text(t("Übernehmen")) } },
            dismissButton = { TextButton({ timeField = null }) { Text(t("Abbrechen")) } })
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun ShiftBreakDialog(initial: ShiftBreak, plan: ShiftPlan, onDismiss: () -> Unit, onRemove: (() -> Unit)?, onSave: (ShiftBreak) -> Unit) {
    val t = texts(); val locale = t.locale
    var value by rememberSaveable { mutableStateOf(initial) }
    var brush by rememberSaveable { mutableStateOf(initial.pattern.first()) }
    var everyText by rememberSaveable { mutableStateOf(initial.every.toString()) }
    var daysText by rememberSaveable { mutableStateOf(initial.days.toString()) }
    var picking by rememberSaveable { mutableStateOf<String?>(null) }
    val every = everyText.toIntOrNull() ?: 0; val days = daysText.toIntOrNull() ?: 0
    val result = value.copy(every = every, days = days)
    val problem = runCatching { plan.copy(breaks = listOf(result)).checked() }.exceptionOrNull()?.message?.let { t(it) }
    val weekdays = (1..7).map { DayOfWeek.of(it).getDisplayName(TextStyle.SHORT, locale) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(t("Sonderphase")) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(value.name, { value = value.copy(name = it.take(30)) }, Modifier.fillMaxWidth().testTag("shift-break-name"), label = { Text(t("Name")) }, singleLine = true)
            AssistChip({ picking = "first" }, { Text(t("Erstmals ab %1\$s", LocalDate.parse(value.first).pretty(locale))) })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(everyText, { everyText = it.filter(Char::isDigit).take(3) }, Modifier.width(90.dp).testTag("shift-break-every"), label = { Text(t("Alle")) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                ShiftEvery.entries.forEach { unit -> FilterChip(value.unit == unit, { value = value.copy(unit = unit) }, { Text(t(unit.label)) }) }
            }
            OutlinedTextField(daysText, { daysText = it.filter(Char::isDigit).take(3) }, Modifier.width(160.dp).testTag("shift-break-days"), label = { Text(t("Dauer in Tagen")) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(value.byWeekday, { if (!value.byWeekday) value = value.copy(byWeekday = true, pattern = List(7) { i -> value.pattern.getOrElse(i) { value.pattern.first() } }) }, { Text(t("Nach Wochentagen")) })
                FilterChip(!value.byWeekday, { if (value.byWeekday) value = value.copy(byWeekday = false) }, { Text(t("Eigener Rhythmus")) })
            }
            ShiftPainter(plan.types, value.pattern, brush, if (value.byWeekday) weekdays else null, onBrush = { brush = it }) { i -> value = value.copy(pattern = value.pattern.toMutableList().also { it[i] = brush }) }
            if (!value.byWeekday) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ value = value.copy(pattern = value.pattern + brush) }, enabled = value.pattern.size < 366) { Text(t("Tag anfügen")) }
                OutlinedButton({ value = value.copy(pattern = value.pattern.dropLast(1)) }, enabled = value.pattern.size > 1) { Text(t("Letzten Tag entfernen")) }
            }
            Text(t("Danach geht der Rhythmus weiter:"), style = MaterialTheme.typography.titleSmall)
            ShiftResume.entries.forEach { mode ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { value = value.copy(resume = mode) }.testTag("shift-resume-${mode.name}"), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(value.resume == mode, { value = value.copy(resume = mode) }); Text(t(mode.label))
                }
            }
            if (value.resume == ShiftResume.POSITION) Row(verticalAlignment = Alignment.CenterVertically) {
                Text(t("Weiter mit Tag %1\$s (%2\$s)", value.position + 1, plan.type(plan.cycle[value.position.coerceIn(plan.cycle.indices)])?.name.orEmpty()), Modifier.weight(1f).testTag("shift-break-position"))
                IconButton({ value = value.copy(position = Math.floorMod(value.position - 1, plan.cycle.size)) }) { Icon(Icons.Left, t("Einen Tag früher")) }
                IconButton({ value = value.copy(position = Math.floorMod(value.position + 1, plan.cycle.size)) }, Modifier.testTag("shift-break-position-plus")) { Icon(Icons.Right, t("Einen Tag später")) }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                AssistChip({ picking = "until" }, { Text(value.until?.let { t("Bis %1\$s", LocalDate.parse(it).pretty(locale)) } ?: t("Ohne Ende")) })
                if (value.until != null) IconButton({ value = value.copy(until = null) }) { Icon(Icons.Close, t("Ende entfernen")) }
            }
            problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            onRemove?.let { TextButton(it) { Text(t("Sonderphase entfernen")) } }
        }
    }, confirmButton = { TextButton({ onSave(result.copy(name = result.name.trim())) }, enabled = problem == null && value.name.isNotBlank(), modifier = Modifier.testTag("shift-break-save")) { Text(t("Übernehmen")) } },
        dismissButton = { TextButton(onDismiss) { Text(t("Abbrechen")) } })
    picking?.let { field ->
        DatePickerDialog(LocalDate.parse(if (field == "first") value.first else value.until ?: value.first), { picking = null }) { d ->
            value = if (field == "first") value.copy(first = d.toString()) else value.copy(until = d.toString()); picking = null
        }
    }
}

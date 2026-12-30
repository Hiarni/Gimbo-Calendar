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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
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
import kotlin.math.roundToInt
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun ShiftType.label(): String = listOf(name, time()).filter(String::isNotEmpty).joinToString(" · ")
@Composable
internal fun ShiftType.time(): String { if (start == null || end == null || off) return ""; val t = texts(); return Formats.timeText(t.context, t.locale, start) + "–" + Formats.timeText(t.context, t.locale, end) }
@Composable
internal fun hours(minutes: Int): String = ShiftExports.short(minutes, texts().locale)
@Composable
internal fun signed(minutes: Int): String = (if (minutes > 0) "+" else if (minutes < 0) "−" else "") + hours(kotlin.math.abs(minutes))
private val extraTypes = listOf("U", "K", "ZA")

@Composable internal fun ShiftCell(type: ShiftType?, label: String? = null, size: Int = 40, selected: Boolean = false, faded: Boolean = false, description: String? = null, onClick: (() -> Unit)? = null) {
    val back = type?.let { Color(it.color) } ?: MaterialTheme.colorScheme.surfaceContainerHighest
    val ink = type?.let { Color(textOnAccent(it.color.toInt())) } ?: MaterialTheme.colorScheme.onSurfaceVariant
    val content: @Composable () -> Unit = {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            if (label != null) Text(label, fontSize = 9.sp, lineHeight = 11.sp, color = ink.copy(alpha = .8f), maxLines = 1)
            Text(type?.short ?: "·", fontWeight = FontWeight.Bold, fontSize = 13.sp, lineHeight = 16.sp, color = ink, maxLines = 1)
        }
    }
    val shape = RoundedCornerShape(10.dp); val fill = back.copy(alpha = if (faded) .45f else 1f)
    val border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.onSurface) else null
    val semantics = Modifier.semantics(mergeDescendants = true) { description?.let { contentDescription = it } }
    val height = with(LocalDensity.current) { maxOf(size.dp, (if (label != null) 11.sp.toDp() else 0.dp) + 16.sp.toDp() + 8.dp) }
    if (onClick != null) Surface(onClick = onClick, shape = shape, color = fill, border = border, modifier = Modifier.size(size.dp, height).then(semantics), content = content)
    else Surface(Modifier.size(size.dp, height).then(semantics), shape = shape, color = fill, border = border, content = content)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable fun ShiftPlanner(state: CalendarState, model: CalendarViewModel, root: Boolean = false, onBack: () -> Unit) {
    val t = texts(); val locale = t.locale
    val today = rememberToday()
    val draft by model.shiftDraft.collectAsState()
    var choosing by rememberSaveable { mutableStateOf(false) }
    var accountOf by rememberSaveable { mutableStateOf<Long?>(null) }
    val accountMonth = rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(state.shifts, state.loading) { if (!state.loading && state.shifts.none { it.id == accountOf }) accountOf = null }
    var sharing by rememberSaveable { mutableStateOf<Long?>(null) }
    var dayOf by rememberSaveable { mutableStateOf<Pair<Long, String>?>(null) }
    var templating by rememberSaveable { mutableStateOf<Long?>(null) }
    var ordering by rememberSaveable { mutableStateOf(false) }
    var viewing by rememberSaveable { mutableStateOf(false) }
    var together by rememberSaveable { mutableStateOf(false) }
    val list = rememberLazyListState()
    var shareFailed by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current; val scope = rememberCoroutineScope()
    CompletionEffect(state.shiftCompletion) { model.shiftDraft.value = null }
    var backup by rememberSaveable { mutableStateOf<ArrayList<ShiftPlan>?>(null) }
    var backupNew by rememberSaveable { mutableStateOf(false) }
    var restoring by remember { mutableStateOf(true) }
    LaunchedEffect(draft) {
        val current = draft
        if (current != null) { restoring = false; backupNew = current.new; snapshotFlow { current.plan.value }.collect { backup = if (it.bulk > MAX_SAVED) null else arrayListOf(current.initial, it) } }
        else if (restoring && backup != null) { restoring = false; backup?.let { saved -> model.shiftDraft.value = ShiftDraft(saved[0], backupNew).apply { plan.value = saved[1] } } }
        else { restoring = false; backup = null }
    }
    val nextId = (state.shifts.maxOfOrNull { it.id } ?: 0) + 1
    val holidays = remember(state.holidays, state.settings, locale) { ShiftWork.holidays(state.holidays.visible(state.settings), locale) }
    draft?.let { current ->
        val stored = !current.new && state.shifts.any { it.id == current.initial.id }
        key(current.initial.id) { ShiftPlanEditor(current, state, holidays, { model.clearFormError(); model.saveShiftPlan(it, current.initial, current.new) }, if (stored) ({ model.removeShiftPlan(current.initial.id); model.shiftDraft.value = null }) else null) { model.shiftDraft.value = null } }
        return
    }
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { java.io.File(context.cacheDir, "shared").listFiles()?.filter { it.lastModified() < System.currentTimeMillis() - 3_600_000 }?.forEach { it.delete() } } }
    fun share(plan: ShiftPlan, months: Long) = scope.launch {
        try {
            val first = YearMonth.from(today).atDay(1)
            val name = plan.name.filter { it.isLetterOrDigit() || it in " -_" }.trim().ifEmpty { "Shifts" } + ".ics"
            shareFile(context, name, "text/calendar", withContext(Dispatchers.IO) { de.luma.calendar.data.ShiftStore.ics(plan, first, first.plusMonths(months), namespace = de.luma.calendar.integrations.TaskExchange.ownNamespace(context)) }.toByteArray(Charsets.UTF_8), plan.name, t("Schichtplan teilen"))
        } catch (cancelled: CancellationException) { throw cancelled } catch (_: Exception) { shareFailed = true }
    }
    fun edit(plan: ShiftPlan, new: Boolean = false) { model.clearFormError(); model.shiftDraft.value = ShiftDraft(plan, new) }
    val account = state.shifts.firstOrNull { it.id == accountOf }
    if (account != null) ShiftAccountPage(account, accountMonth, holidays, { model.state.first { it.holidaysLoaded }.let { ShiftWork.holidays(it.holidays.visible(it.settings), locale) } }, { dayOf = account.id to it.toString() }, { model.setShiftPay(account.id, it) }, state.busy) { accountOf = null }
    else if (choosing) ShiftSystemPage(state.shiftTemplates, today, state.busy, model::renameShiftTemplate, model::removeShiftTemplate, { choosing = false }, { edit(it.started(nextId, it.name, today), new = true); choosing = false }) { preset ->
        edit(ShiftPresets.plan(nextId, preset, today, { t(it) }, if (state.shifts.isEmpty()) t("Mein Schichtplan") else t("Schichtplan %1\$s", nextId)), new = true); choosing = false
    }
    else Column(Modifier.fillMaxSize()) {
        val active = state.shifts.filter { it.enabled }
        Row(Modifier.heightIn(min = 48.dp).padding(start = if (root) 20.dp else 0.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!root) IconButton(onBack) { Icon(Icons.Back, t("Zurück")) }
            Text(t("Schichtplan"), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            if (state.shifts.isNotEmpty() && state.shifts.size < 20) IconButton({ choosing = true }, Modifier.testTag("shift-add-top")) { Icon(Icons.Add, t("Weiteren Schichtplan anlegen")) }
            MoreMenu(t("Schichtplan"), "shift-menu") { run ->
                MenuEntry(t("Ansicht einstellen"), Icons.Tune, "shift-view") { run { viewing = true } }
                if (state.shifts.size > 1) MenuEntry(t("Pläne ordnen"), Icons.Drag, "shift-order", enabled = !state.busy) { run { ordering = true } }
                if (active.size > 1) MenuEntry(t("Gemeinsam frei"), Icons.People, "shift-together") { run { together = true } }
                MenuLine()
                MenuCheck(t("In der unteren Leiste"), state.settings.shiftNav, "shift-nav-switch") { run { model.settings(state.settings.copy(shiftNav = it)) } }
            }
        }
        LazyColumn(Modifier.align(Alignment.CenterHorizontally).widthIn(max = 720.dp).fillMaxWidth().weight(1f).testTag("shift-list"), list, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 120.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (shareFailed) item { Text(t("Export fehlgeschlagen."), color = MaterialTheme.colorScheme.error) }
            if (state.shifts.isEmpty()) item {
                Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                    Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(t("Noch kein Schichtplan"), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        Text(t("Wähle dein Schichtsystem. Schichten, Zeiten und Farben kannst du danach anpassen."), color = MaterialTheme.colorScheme.onPrimaryContainer)
                        Button({ choosing = true }, Modifier.testTag("shift-create")) { Text(t("Schichtplan anlegen")) }
                    }
                }
            }
            items(state.shifts, key = { it.id }) { plan ->
                ShiftPlanCard(plan, today, holidays, state, { edit(plan) }, { month -> accountMonth.value = month?.toString(); accountOf = plan.id }, { dayOf = plan.id to it.toString() }) { run ->
                    MenuCheck(t("Im Kalender anzeigen"), plan.enabled, "shift-enabled-${plan.id}", !state.busy) { run { model.setShiftPlanEnabled(plan.id, it) } }
                    MenuLine()
                    MenuEntry(t("Duplizieren"), Icons.Copy, "shift-copy", enabled = !state.busy && state.shifts.size < 20) { run { edit(plan.copy(id = nextId, name = t("%1\$s (Kopie)", plan.name.take(30)).take(40)), new = true) } }
                    MenuEntry(t("Als Vorlage speichern"), Icons.Bookmark, "shift-template", enabled = !state.busy && state.shiftTemplates.size < 20) { run { templating = plan.id } }
                    MenuEntry(t("Teilen"), Icons.Share, "shift-share-${plan.id}") { run { shareFailed = false; sharing = plan.id } }
                    MenuLine()
                    MenuEntry(t("Löschen"), Icons.Delete, "shift-delete-${plan.id}", danger = true, enabled = !state.busy) { run { model.removeShiftPlan(plan.id) } }
                }
            }
        }
        if (viewing) ShiftViewSheet(state.settings, model::settings) { viewing = false }
        if (together && active.size > 1) FreeTogetherSheet(active, today) { together = false }
    }
    dayOf?.let { (id, text) -> state.shifts.firstOrNull { it.id == id }?.let { plan ->
        val date = LocalDate.parse(text)
        ShiftDayDialog(plan, date, holidays, { dayOf = null }, onRecord = { model.setShiftRecord(plan.id, date, it); dayOf = null }, onRange = { until, type -> model.setShiftDays(plan.id, date, until, type); dayOf = null }) { type -> model.setShiftDay(plan.id, date, type); dayOf = null }
    } ?: run { dayOf = null } }
    if (ordering) OrderDialog(state.shifts.map { it.id to it.name }, { ordering = false }) { model.arrangeShiftPlans(it); ordering = false }
    state.shifts.firstOrNull { it.id == templating }?.let { plan -> NameDialog(t("Als Vorlage speichern"), plan.name, 40, { templating = null }) { model.saveShiftTemplate(plan, it); templating = null } }
    state.shifts.firstOrNull { it.id == sharing }?.let { plan -> AlertDialog(onDismissRequest = { sharing = null }, title = { Text(t("Schichtplan teilen")) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(t("Als Kalenderdatei (ICS) senden, etwa an Familie oder Kollegen."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            listOf(1L to "Dieser Monat", 3L to "Nächste 3 Monate", 12L to "Nächste 12 Monate").forEach { (months, label) ->
                OutlinedButton({ share(plan, months); sharing = null }, Modifier.fillMaxWidth().testTag("shift-share-range-$months")) { Text(t(label)) }
            }
        }
    }, confirmButton = {}, dismissButton = { TextButton({ sharing = null }) { Text(t("Abbrechen")) } }) }
}

internal suspend fun <T> background(count: () -> T): T = withContext(Dispatchers.Main.immediate) { withContext(Dispatchers.Default) { count() } }
@Composable internal fun rememberShiftHours(plan: ShiftPlan, month: YearMonth, holidays: Set<LocalDate>): ShiftHours {
    val quick = remember(plan, month, holidays) { ShiftWork.quick(plan, month, holidays) }
    val full by produceState<Triple<ShiftHours, ShiftHours, Long>?>(null, quick) { value = if (plan.target > 0 || quick.pending) Triple(quick, background { ShiftWork.account(plan, month, holidays) }, plan.id) else Triple(quick, quick, plan.id) }
    return full?.takeIf { it.first === quick || quick.pending && it.second.month == month && it.third == plan.id }?.let { if (it.first === quick) it.second else it.second.copy(stale = true) } ?: quick
}
@Composable internal fun SectionCard(title: String?, hint: String? = null, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainer, border = cardBorder(), modifier = modifier) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            title?.let { Text(it, style = MaterialTheme.typography.titleMedium) }
            hint?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            content()
        }
    }
}

@Composable internal fun FoldCard(title: String, summary: String, open: Boolean, tag: String, onToggle: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainer, border = cardBorder()) {
        Column(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onToggle).semantics { if (open) collapse { onToggle(); true } else expand { onToggle(); true } }.testTag(tag)
                .padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Icon(if (open) Icons.Up else Icons.Down, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (open) Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
        }
    }
}

@Composable internal fun ShiftBrush(type: ShiftType, chosen: Boolean, onChoose: () -> Unit) = ChoiceChip(chosen, onChoose, { Text(type.name) }, leadingIcon = { Box(Modifier.size(10.dp).background(Color(type.color), CircleShape)) }, modifier = Modifier.testTag("shift-brush-${type.id}"))

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun ShiftPainter(types: List<ShiftType>, cells: List<String>, brush: String, labels: List<String>? = null, onBrush: (String) -> Unit, onPaint: (Int) -> Unit) {
    val t = texts()
    Text(t("Schicht wählen, dann Tage antippen:"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        types.forEach { type -> ShiftBrush(type, brush == type.id) { onBrush(type.id) } }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        cells.forEachIndexed { i, id ->
            val label = labels?.getOrNull(i) ?: "${i + 1}"
            Box(Modifier.testTag("shift-cell-$i")) { ShiftCell(types.firstOrNull { it.id == id }, label, description = t("Tag %1\$s: %2\$s", label, types.firstOrNull { it.id == id }?.name.orEmpty())) { onPaint(i) } }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable fun ShiftDayDialog(plan: ShiftPlan, date: LocalDate, holidays: Map<LocalDate, String>, onDismiss: () -> Unit, onPlanner: (() -> Unit)? = null, onRecord: ((ShiftRecord?) -> Unit)? = null, onRange: ((LocalDate, String?) -> Unit)? = null, onSet: (String?) -> Unit) {
    val t = texts(); val locale = t.locale
    val day = remember(plan, date) { plan.day(date) }
    val planned = remember(plan, date) { plan.planned(date) }
    val context = LocalContext.current
    var until by rememberSaveable { mutableStateOf<String?>(null) }
    var picking by rememberSaveable { mutableStateOf(false) }
    val last = until?.let(LocalDate::parse)
    val holiday = holidays[date]
    var record by rememberSaveable { mutableStateOf(day.record) }
    val dirty = onRecord != null && record?.takeUnless { it.empty } != day.record
    val edited = dirty && last == null
    val recordProblem = if (edited) runCatching { record?.checked() }.exceptionOrNull()?.message?.let { t(it) } else null
    val choices = plan.types + extraTypes.filter { id -> plan.types.size < 20 && plan.types.none { it.id == id } }.map { id -> ShiftPresets.types.getValue(id).let { it.copy(name = t(it.name)) } }
    val outside = date < LocalDate.parse(plan.from) || plan.end?.let { date > LocalDate.parse(it) } == true
    var leaving by rememberSaveable { mutableStateOf<String?>(null) }
    fun apply(id: String?) { if (last != null && onRange != null) onRange(last, id) else onSet(id) }
    fun choose(id: String?) { if (dirty) leaving = id ?: LEAVE_PLANNED else apply(id) }
    fun leave() { if (dirty) leaving = LEAVE_CLOSED else onDismiss() }
    InputDialog(properties = fieldDialogUnless(false), onDismissRequest = ::leave, title = { Text(date.pretty(locale)) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            holiday?.let { Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.testTag("shift-day-holiday")) {
                Text(t("Feiertag") + ": " + it, Modifier.padding(horizontal = 10.dp, vertical = 4.dp), color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.labelLarge)
            } }
            Text(t("Geplant: %1\$s", planned?.label() ?: t("keine Schicht")) + (day.phase?.let { " · " + it.name } ?: ""), color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (onRange != null) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    ChoiceChip(last == null, { until = null }, { Text(t("Nur dieser Tag")) })
                    ChoiceChip(last != null, { picking = true }, { Text(last?.let { t("Bis %1\$s", it.format(Formats.mediumDate(locale))) } ?: t("Mehrere Tage")) }, Modifier.testTag("shift-day-range"))
                }
                if (last != null) Text(t("Urlaub und Krank ersetzen nur Arbeitstage."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (outside && last == null) Text(t("Dieser Tag liegt außerhalb des Schichtplans."), Modifier.testTag("shift-day-outside"))
            else FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                choices.forEach { type ->
                    Surface(onClick = { choose(type.id) }, shape = RoundedCornerShape(14.dp), color = if (last == null && day.type == type) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.testTag("shift-day-${type.id}")) {
                        Row(Modifier.padding(start = 6.dp, end = 12.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ShiftCell(type, size = 28)
                            Column { Text(type.name, style = MaterialTheme.typography.bodyMedium); if (type.time().isNotEmpty()) Text(type.time(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                    }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (!outside || last != null) TextButton({ choose("") }, Modifier.testTag("shift-day-none")) { Text(t("Keine Schicht an diesem Tag")) }
                if (day.changed || last != null) TextButton({ choose(null) }, Modifier.testTag("shift-day-reset")) { Text(t("Wie geplant")) }
                onPlanner?.let { TextButton(it) { Text(t("Schichtplan öffnen")) } }
            }
            if (onRecord != null && last == null && !outside) ShiftRecordFields(day, record) { record = it }
            recordProblem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }, confirmButton = { if (edited) TextButton({ onRecord!!(record?.checked()?.takeUnless { it.empty }) }, Modifier.testTag("shift-record-save"), enabled = recordProblem == null) { Text(t("Speichern")) } }, dismissButton = { TextButton(::leave) { Text(t("Schließen")) } })
    leaving?.let { next -> DiscardChangesDialog({ leaving = null; when (next) { LEAVE_CLOSED -> onDismiss(); LEAVE_PLANNED -> apply(null); else -> apply(next) } }, { leaving = null }) }
    if (picking) DatePickerDialog(last ?: date.plusDays(1), { picking = false }) { d ->
        until = d.takeIf { it > date }?.let { minOf(it, date.plusDays(365)).toString() }; picking = false
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun ShiftRecordFields(day: ShiftDay, record: ShiftRecord?, onChange: (ShiftRecord?) -> Unit) {
    val t = texts(); val type = day.type
    val value = record ?: ShiftRecord()
    var timing by rememberSaveable { mutableStateOf<String?>(null) }
    HorizontalDivider()
    if (day.extra != null) Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(t("Zusätzliche Schicht an einem freien Tag"), style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChoiceChip(!value.offset, { onChange(value.copy(offset = false)) }, { Text(t("Mehrarbeit")) }, Modifier.testTag("shift-extra-work"))
            ChoiceChip(value.offset, { onChange(value.copy(offset = true)) }, { Text(t("Ersatzruhe")) }, Modifier.testTag("shift-extra-rest"))
        }
        Text(t(if (value.offset) "Keine Überstunden: Die Stunden stehen als Plus im Stundenkonto und sind bei Stundenlohn schon bezahlt. Den freien Tag dafür trägst du als „Frei“ ein. Passt auch für einen getauschten Dienst." else "Die ganze Schicht zählt als Überstunden."), Modifier.testTag("shift-extra-hint"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (type?.off == false) {
        val active = value.start != null
        Row(Modifier.fillMaxWidth().toggleable(active, role = Role.Switch) { on -> onChange(if (on) value.copy(start = type.start ?: "08:00", end = type.end ?: "16:00", pause = value.pause ?: type.pause) else value.copy(start = null, end = null, pause = null)) }.testTag("shift-actual"), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text(t("Tatsächliche Zeit"), style = MaterialTheme.typography.titleSmall)
                Text(t("Wenn du früher, später oder länger gearbeitet hast."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(active, null)
        }
        if (active) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                AssistChip({ timing = "start" }, { Text(t("Beginn %1\$s", Formats.timeText(t.context, t.locale, value.start!!))) }, Modifier.testTag("shift-actual-start"))
                AssistChip({ timing = "end" }, { Text(t("Ende %1\$s", Formats.timeText(t.context, t.locale, value.end!!))) }, Modifier.testTag("shift-actual-end"))
                MinutesField("shift-actual-pause", value.pause ?: 0) { onChange(value.copy(pause = it)) }
            }
            val worked = day.copy(record = value)
            Text(t("%1\$s Std.", hours(worked.paid)) + if (type.minutes > 0) " · " + t("%1\$s Std. gegenüber dem Plan", signed(worked.paid - type.paid)) else "", Modifier.testTag("shift-actual-sum"), style = MaterialTheme.typography.bodyMedium)
        }
    }
    OutlinedTextField(value.note, { onChange(value.copy(note = it.take(ShiftRecord.MAX_NOTE))) }, Modifier.fillMaxWidth().testTag("shift-actual-note"), label = { Text(t("Notiz zum Tag")) }, maxLines = 3)
    timing?.let { side -> TimeDialog(t(if (side == "start") "Beginn" else "Ende"), LocalTime.parse(if (side == "start") value.start!! else value.end!!), { timing = null }) { onChange(if (side == "start") value.copy(start = it.toString()) else value.copy(end = it.toString())); timing = null } }
}

@Composable private fun MinutesField(tag: String, start: Int, change: (Int) -> Unit) {
    var text by rememberSaveable { mutableStateOf(if (start > 0) "$start" else "") }
    OutlinedTextField(text, { value -> if (value.length <= 3 && value.all(Char::isDigit)) { text = value; change(value.toIntOrNull() ?: 0) } }, Modifier.width(150.dp).testTag(tag), label = { Text(texts()("Pause in Minuten"), maxLines = 1, overflow = TextOverflow.Ellipsis) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
}

private const val LEAVE_CLOSED = "schliessen ohne sichern"
private const val LEAVE_PLANNED = "wieder wie geplant"
private const val MAX_SAVED = 100_000
private val ShiftPlan.bulk: Int get() = overrides.size * 20 + records.values.sumOf { 60 + it.note.length }

internal fun freeType(plan: ShiftPlan) = generateSequence(1) { it + 1 }.map { "C$it" }.first { id -> plan.types.none { it.id == id } }
private fun ShiftPlan.turns(id: String) = cycle.contains(id) || breaks.any { id in it.pattern }
private fun ShiftPlan.funds(id: String) = pay.allowances.any { id in it.types }
internal fun ShiftPlan.uses(id: String) = turns(id) || funds(id) || shiftTypeDays(this, id) > 0

internal fun shiftTypeDays(plan: ShiftPlan, id: String) = plan.overrides.count { it.value == id }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable internal fun ShiftTypeDialog(initial: ShiftType, plan: ShiftPlan, onDismiss: () -> Unit, onRemove: () -> Unit, onSave: (ShiftType) -> Unit) {
    val t = texts()
    var value by rememberSaveable { mutableStateOf(initial) }
    var timeField by rememberSaveable { mutableStateOf<String?>(null) }
    var ownPause by rememberSaveable { mutableStateOf(initial.pause !in listOf(0, 30, 45, 60)) }
    val inRhythm = plan.turns(initial.id)
    val days = shiftTypeDays(plan, initial.id)
    val funded = plan.funds(initial.id)
    val used = inRhythm || days > 0 || funded
    val problem = runCatching { value.checked() }.exceptionOrNull()?.message?.let { t(it) }
    InputDialog(onDismissRequest = onDismiss, properties = fieldDialogUnless(value != initial), title = { Text(t(if (plan.types.any { it.id == initial.id }) "Schicht bearbeiten" else "Schicht hinzufügen")) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value.name, { name -> value = value.copy(name = name.take(30), short = if (value.short.isEmpty() || value.short == value.name.take(1).uppercase()) name.take(1).uppercase() else value.short) }, Modifier.weight(1f).testTag("shift-type-name"), label = { Text(t("Name")) }, singleLine = true)
                OutlinedTextField(value.short, { value = value.copy(short = it.take(4)) }, Modifier.width(96.dp), label = { Text(t("Kürzel")) }, singleLine = true)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(t("Frei-Tag ohne Arbeitszeit"), Modifier.weight(1f))
                Switch(value.off, { value = value.copy(off = it, credit = it && value.credit) })
            }
            if (value.off) Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(t("Geplante Stunden anrechnen"))
                    Text(t("Für Urlaub und Krank: zählt die Stunden der Schicht, die an diesem Tag geplant war."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(value.credit, { value = value.copy(credit = it) }, Modifier.testTag("shift-type-credit"))
            }
            if (!value.off) Row(verticalAlignment = Alignment.CenterVertically) {
                Text(t("Mit Uhrzeit"), Modifier.weight(1f))
                Switch(value.start != null, { value = if (it) value.copy(start = "08:00", end = "16:00") else value.copy(start = null, end = null) })
            }
            if (!value.off && value.start != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip({ timeField = "start" }, { Text(t("Beginn %1\$s", Formats.timeText(t.context, t.locale, value.start!!))) })
                AssistChip({ timeField = "end" }, { Text(t("Ende %1\$s", Formats.timeText(t.context, t.locale, value.end!!))) })
            }
            if (value.minutes > 0) {
                Text(t("Unbezahlte Pause"), style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    listOf(0, 30, 45, 60).forEach { minutes -> ChoiceChip(!ownPause && value.pause == minutes, { ownPause = false; value = value.copy(pause = minutes, pauseAt = value.pauseAt.takeIf { minutes > 0 }) }, { Text(if (minutes == 0) t("Keine") else t("%1\$s Min.", minutes)) }, Modifier.testTag("shift-type-pause-$minutes")) }
                    ChoiceChip(ownPause, { ownPause = true }, { Text(t("Eigene")) }, Modifier.testTag("shift-type-pause-own"))
                }
                if (ownPause) MinutesField("shift-type-pause", value.pause) { value = value.copy(pause = it, pauseAt = value.pauseAt.takeIf { _ -> it > 0 }) }
                if (value.pause > 0) Row(verticalAlignment = Alignment.CenterVertically) {
                    AssistChip({ timeField = "pause" }, { Text(value.breakAt?.let { t("Pause ab %1\$s", Formats.timeText(t.context, t.locale, it)) } ?: t("Pause in der Mitte der Schicht")) }, Modifier.testTag("shift-type-pause-at"))
                    if (value.pauseAt != null) IconButton({ value = value.copy(pauseAt = null) }) { Icon(Icons.Close, t("Entfernen")) }
                }
                if (value.pauseAt != null && value.breakAt == null) Text(t("Die gewählte Pausenzeit passt nicht in die Schicht. Die Pause zählt in der Mitte."), Modifier.testTag("shift-type-pause-misfit"), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            if (!value.off) AmountField("shift-type-bonus", t("Zulage je Schicht"), payCurrency(t).getSymbol(t.locale), value.bonus, 6, Modifier.fillMaxWidth()) { value = value.copy(bonus = it) }
            if (value.minutes > 0) Text(t("%1\$s Std.", hours(value.paid)) + (if (value.rest > 0) " " + t("ohne Pause") else "") + if (value.end!! <= value.start!!) " · " + t("endet am Folgetag") else "", style = MaterialTheme.typography.bodySmall)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(t("Im Kalender anzeigen"), Modifier.weight(1f))
                Switch(value.shown, { value = value.copy(shown = it) })
            }
            ColorPicker(value.color) { value = value.copy(color = it) }
            if (plan.types.any { it.id == initial.id }) TextButton(onRemove, enabled = !used && plan.types.size > 1) { Text(if (inRhythm) t("Wird im Rhythmus verwendet") else if (days > 0) t("In Tagesänderungen verwendet (%1\$s)", days) else if (funded) t("In Zulagen verwendet") else t("Schicht entfernen")) }
            problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }, confirmButton = { TextButton({ onSave(value.checked()) }, enabled = problem == null, modifier = Modifier.testTag("shift-type-save")) { Text(t("Übernehmen")) } }, dismissButton = { TextButton(onDismiss) { Text(t("Abbrechen")) } })
    timeField?.let { field ->
        TimeDialog(t(when (field) { "start" -> "Beginn"; "end" -> "Ende"; else -> "Unbezahlte Pause" }), when (field) { "start" -> LocalTime.parse(value.start!!); "end" -> LocalTime.parse(value.end!!); else -> value.breakAt?.let(LocalTime::parse) ?: LocalTime.parse(value.start!!).plusMinutes(((value.minutes - value.rest) / 2).toLong()) }, { timeField = null }) { picked ->
            val text = picked.toString(); value = when (field) { "start" -> value.copy(start = text); "end" -> value.copy(end = text); else -> value.copy(pauseAt = text) }; timeField = null }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun ShiftBreakDialog(initial: ShiftBreak, plan: ShiftPlan, onDismiss: () -> Unit, onRemove: (() -> Unit)?, onSave: (ShiftBreak) -> Unit) {
    val t = texts(); val locale = t.locale
    var value by rememberSaveable { mutableStateOf(initial) }
    var brush by rememberSaveable { mutableStateOf(initial.pattern.first()) }
    var everyText by rememberSaveable { mutableStateOf(initial.every.toString()) }
    var daysText by rememberSaveable { mutableStateOf(initial.days.toString()) }
    var picking by rememberSaveable { mutableStateOf<String?>(null) }
    val every = everyText.toIntOrNull() ?: 0; val days = daysText.toIntOrNull() ?: 0
    val result = value.copy(every = every, days = days)
    val problem = runCatching { result.checked(plan.types.map { it.id }.toSet(), plan.cycle.size) }.exceptionOrNull()?.message?.let { t(it) }
    val weekdays = (1..7).map { DayOfWeek.of(it).getDisplayName(TextStyle.SHORT, locale) }
    InputDialog(onDismissRequest = onDismiss, properties = fieldDialogUnless(result != initial), title = { Text(t("Sonderphase")) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(value.name, { value = value.copy(name = it.take(30)) }, Modifier.fillMaxWidth().testTag("shift-break-name"), label = { Text(t("Name")) }, singleLine = true)
            AssistChip({ picking = "first" }, { Text(t("Erstmals ab %1\$s", LocalDate.parse(value.first).pretty(locale))) })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(everyText, { everyText = it.filter(Char::isDigit).take(3) }, Modifier.width(80.dp).testTag("shift-break-every"), label = { Text(t("Alle")) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                ShiftEvery.entries.forEach { unit -> ChoiceChip(value.unit == unit, { value = value.copy(unit = unit) }, { Text(t(unit.label)) }) }
            }
            OutlinedTextField(daysText, { daysText = it.filter(Char::isDigit).take(3) }, Modifier.width(160.dp).testTag("shift-break-days"), label = { Text(t("Dauer in Tagen")) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChoiceChip(value.byWeekday, { if (!value.byWeekday) value = value.copy(byWeekday = true, pattern = List(7) { i -> value.pattern.getOrElse(i) { value.pattern.first() } }) }, { Text(t("Nach Wochentagen")) })
                ChoiceChip(!value.byWeekday, { if (value.byWeekday) value = value.copy(byWeekday = false) }, { Text(t("Eigener Rhythmus")) })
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
            value = if (field == "first") value.startingAt(d) else value.copy(until = d.toString()); picking = null
        }
    }
}

internal fun targetMinutes(text: String): Int? =
    if (text.isEmpty()) 0 else Regex("\\d{0,3}([.,]\\d{0,2})?").matchEntire(text)?.let { ((text.replace(',', '.').trimEnd('.').toDoubleOrNull() ?: 0.0) * 60).roundToInt() }

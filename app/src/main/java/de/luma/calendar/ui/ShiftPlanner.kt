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
import kotlin.math.roundToInt
import android.content.Intent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.stateDescription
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
internal fun hours(minutes: Int): String = if (minutes % 60 == 0) "${minutes / 60}" else java.text.NumberFormat.getNumberInstance(texts().locale).apply { maximumFractionDigits = 2; isGroupingUsed = false }.format(minutes / 60.0)
@Composable
internal fun signed(minutes: Int): String = (if (minutes > 0) "+" else if (minutes < 0) "−" else "") + hours(kotlin.math.abs(minutes))
private val extraTypes = listOf("U", "K")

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

@Composable private fun shiftDayHeight() = with(LocalDensity.current) { maxOf(46.dp, 13.sp.toDp() + 17.sp.toDp() + 16.dp) }

@Composable private fun ShiftDayCell(day: ShiftDay, today: LocalDate, holiday: String?, modifier: Modifier, faded: Boolean = false, onClick: () -> Unit) {
    val t = texts(); val locale = t.locale
    val back = day.type?.let { Color(it.color) } ?: MaterialTheme.colorScheme.surfaceContainerHighest
    val ink = day.type?.let { Color(textOnAccent(it.color.toInt())) } ?: MaterialTheme.colorScheme.onSurfaceVariant
    val label = listOfNotNull(day.date.pretty(locale), day.type?.name ?: t("keine Schicht"), day.phase?.name, holiday, if (day.changed || day.timed) t("geändert") else null, day.record?.note?.ifEmpty { null }).joinToString(", ")
    Surface(onClick = onClick, shape = RoundedCornerShape(8.dp), color = back.copy(alpha = if (faded) .5f else if (day.phase != null) .75f else 1f),
        border = if (day.date == today) BorderStroke(2.dp, MaterialTheme.colorScheme.onSurface) else null,
        modifier = modifier.height(shiftDayHeight()).semantics(mergeDescendants = true) { contentDescription = label }) {
        Box {
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Text(day.date.dayOfMonth.toString(), fontSize = 10.sp, lineHeight = 13.sp, color = ink.copy(alpha = .8f), maxLines = 1)
                Text(day.type?.short ?: "", fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.Bold, color = ink, maxLines = 1, overflow = TextOverflow.Clip)
            }
            if (holiday != null) Box(Modifier.align(Alignment.TopEnd).padding(3.dp).size(6.dp).background(MaterialTheme.colorScheme.error, CircleShape).testTag("shift-holiday-${day.date}"))
            if (day.changed || day.record != null) Box(Modifier.align(Alignment.TopStart).padding(3.dp).size(6.dp).background(ink, CircleShape))
        }
    }
}

@Composable private fun ShiftDayGrid(days: List<ShiftDay>, offset: Int, today: LocalDate, holidays: Map<LocalDate, String>, mondayFirst: Boolean, tag: String, onDay: (LocalDate) -> Unit) {
    val locale = texts().locale
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            (0 until 7).map { DayOfWeek.of(Math.floorMod((if (mondayFirst) 0 else 6) + it, 7) + 1) }.forEach {
                Text(it.getDisplayName(TextStyle.NARROW, locale), Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        (0 until (offset + days.size + 6) / 7).forEach { week ->
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                (0 until 7).forEach { col ->
                    val day = days.getOrNull(week * 7 + col - offset)
                    if (day == null) Spacer(Modifier.weight(1f).height(shiftDayHeight()))
                    else ShiftDayCell(day, today, holidays[day.date], Modifier.weight(1f).testTag("$tag-${day.date}"), faded = day.date < today) { onDay(day.date) }
                }
            }
        }
    }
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
            shareFile(context, name, "text/calendar", de.luma.calendar.data.ShiftStore.ics(plan, first, first.plusMonths(months)).toByteArray(Charsets.UTF_8), plan.name, t("Schichtplan teilen"))
        } catch (cancelled: CancellationException) { throw cancelled } catch (_: Exception) { shareFailed = true }
    }
    fun edit(plan: ShiftPlan, new: Boolean = false, section: String? = null) { model.clearFormError(); model.shiftDraft.value = ShiftDraft(plan, new, section) }
    val account = state.shifts.firstOrNull { it.id == accountOf }
    if (account != null) ShiftAccountPage(account, accountMonth, holidays, { model.state.first { it.holidaysLoaded }.let { ShiftWork.holidays(it.holidays.visible(it.settings), locale) } }, { edit(account, section = "pay") }, { dayOf = account.id to it.toString() }) { accountOf = null }
    else if (choosing) ShiftSystemPage(state.shiftTemplates, today, state.busy, model::renameShiftTemplate, model::removeShiftTemplate, { choosing = false }, { edit(it.started(nextId, it.name, today), new = true); choosing = false }) { preset ->
        edit(ShiftPresets.plan(nextId, preset, today, { t(it) }, if (state.shifts.isEmpty()) t("Mein Schichtplan") else t("Schichtplan %1\$s", nextId)), new = true); choosing = false
    }
    else Column(Modifier.fillMaxSize()) {
        Row(Modifier.heightIn(min = 48.dp).padding(start = if (root) 20.dp else 0.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!root) IconButton(onBack) { Icon(Icons.Back, t("Zurück")) }
            Text(t("Schichtplan"), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            if (state.shifts.isNotEmpty() && state.shifts.size < 20) IconButton({ choosing = true }, Modifier.testTag("shift-add-top")) { Icon(Icons.Add, t("Weiteren Schichtplan anlegen")) }
        }
        LazyColumn(Modifier.weight(1f).testTag("shift-list"), list, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 120.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
                ShiftPlanCard(plan, today, holidays, state, { edit(plan) }, { accountMonth.value = null; accountOf = plan.id }, { model.setShiftPlanEnabled(plan.id, it) }, { dayOf = plan.id to it.toString() }) { run ->
                    MenuEntry(t("Bearbeiten"), Icons.Edit, enabled = !state.busy) { run { edit(plan) } }
                    MenuEntry(t("Duplizieren"), Icons.Copy, "shift-copy", enabled = !state.busy && state.shifts.size < 20) { run { edit(plan.copy(id = nextId, name = t("%1\$s (Kopie)", plan.name.take(30)).take(40)), new = true) } }
                    MenuEntry(t("Als Vorlage speichern"), Icons.Bookmark, "shift-template", enabled = !state.busy && state.shiftTemplates.size < 20) { run { templating = plan.id } }
                    if (state.shifts.size > 1) MenuEntry(t("Reihenfolge ändern"), Icons.Drag, "shift-order", enabled = !state.busy) { run { ordering = true } }
                    MenuEntry(t("Teilen"), Icons.Share, "shift-share-${plan.id}") { run { shareFailed = false; sharing = plan.id } }
                    MenuLine()
                    MenuEntry(t("Löschen"), Icons.Delete, "shift-delete-${plan.id}", danger = true, enabled = !state.busy) { run { model.removeShiftPlan(plan.id) } }
                }
            }
            val active = state.shifts.filter { it.enabled }
            if (active.size >= 2) item {
                val runs = remember(active, today) { ShiftWork.freeTogether(active, today, today.plusMonths(3)).take(8) }
                SectionCard(t("Gemeinsam frei"), t("Tage ohne Arbeitsschicht in allen aktiven Plänen, nächste 3 Monate.") + if (active.any { it.partner }) " " + t("Im Kalender sind sie umrandet.") else "") {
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
            if (state.shifts.isNotEmpty()) item {
                Text(t("Tippe auf einen Tag, um ihn zu ändern, etwa bei Tausch, Urlaub oder Krankheit.") + " " + t("Schichten erscheinen auch im Kalender, in der Heute-Ansicht und in den Widgets."),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            item {
                Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainer, border = cardBorder()) {
                    SettingSwitch(t("„Schichten“ in der unteren Leiste zeigen"), state.settings.shiftNav, Modifier.testTag("shift-nav-switch").padding(horizontal = 16.dp, vertical = 10.dp)) { model.settings(state.settings.copy(shiftNav = it)) }
                }
            }
            if (state.shifts.isNotEmpty() && state.shifts.size < 20) item {
                OutlinedButton({ choosing = true }, Modifier.fillMaxWidth().testTag("shift-add")) { Icon(Icons.Add, null); Spacer(Modifier.width(8.dp)); Text(t("Weiteren Schichtplan anlegen")) }
            }
        }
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

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun ShiftPlanCard(plan: ShiftPlan, today: LocalDate, holidays: Map<LocalDate, String>, state: CalendarState, onEdit: () -> Unit, onAccount: () -> Unit, onEnabled: (Boolean) -> Unit, onDay: (LocalDate) -> Unit, menu: @Composable ((() -> Unit) -> Unit) -> Unit) {
    val t = texts(); val locale = t.locale; val mondayFirst = state.settings.mondayFirst
    val account = rememberShiftHours(plan, ShiftPayroll.month(today, plan.pay.cut), holidays.keys)
    var monthly by rememberSaveable { mutableStateOf(false) }
    var month by rememberSaveable { mutableStateOf(YearMonth.from(today).toString()) }
    val shown = YearMonth.parse(month)
    val start = if (monthly) shown.atDay(1) else today.minusDays(weekOffset(today, mondayFirst).toLong())
    val near = remember(plan, today) { plan.days(today, today.plusDays(2)) }
    val strip = remember(plan, start, monthly) { plan.days(start, if (monthly) start.plusMonths(1) else start.plusDays(14)) }
    val special = remember(plan, today) { plan.breaks.mapNotNull { rule -> rule.starts(today.plusYears(2)).firstOrNull { it >= today && plan.day(it).phase == rule }?.let { rule to it } }.minByOrNull { it.second } }
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainer, border = cardBorder(), modifier = Modifier.testTag("shift-plan-${plan.id}")) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(plan.name, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (plan.partner) Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.tertiaryContainer, modifier = Modifier.testTag("shift-partner-badge-${plan.id}")) {
                            Text(t("Zweite Person"), Modifier.padding(horizontal = 8.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onTertiaryContainer)
                        }
                    }
                    Text(t("Heute: %1\$s", near[0].type?.label() ?: t("keine Schicht")) + (near[0].phase?.let { " · " + it.name } ?: "") + " · " + t("Morgen: %1\$s", near[1].type?.name ?: t("keine Schicht")),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(plan.enabled, onEnabled, Modifier.semantics { contentDescription = t("Im Kalender anzeigen") }, enabled = !state.busy)
            }
            if (monthly) Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton({ month = shown.minusMonths(1).toString() }) { Icon(Icons.Left, t("Vorheriger Zeitraum")) }
                Text(start.format(Formats.monthTitle(locale)), Modifier.weight(1f).testTag("shift-month-title-${plan.id}"), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleSmall)
                IconButton({ month = shown.plusMonths(1).toString() }) { Icon(Icons.Right, t("Nächster Zeitraum")) }
            }
            ShiftDayGrid(strip, if (monthly) weekOffset(start, mondayFirst) else 0, today, holidays, mondayFirst, "shift-strip-${plan.id}", onDay)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip({ onDay(today) }, { Text(t("Heute eintragen")) }, Modifier.testTag("shift-today-${plan.id}"), enabled = today >= LocalDate.parse(plan.from) && plan.end?.let { today <= LocalDate.parse(it) } != false, leadingIcon = { Icon(Icons.Clock, null, Modifier.size(16.dp)) })
                AssistChip({ monthly = !monthly; month = YearMonth.from(today).toString() }, { Text(t(if (monthly) "Zwei Wochen" else "Ganzer Monat")) }, Modifier.testTag("shift-month-${plan.id}"), leadingIcon = { Icon(Icons.Calendar, null, Modifier.size(16.dp)) })
            }
            val tiles = listOfNotNull(Triple(if (plan.pay.cut == 1) account.month.atDay(1).format(Formats.pattern(locale, "LLLL")) else t("Zeitraum"), t("%1\$s Std.", hours(account.total)), t.plural("%1\$s Schichten", account.shifts)),
                account.target?.let { Triple(t("Differenz"), t("%1\$s Std.", signed(account.total - it)), t("Soll %1\$s Std.", hours(it))) },
                account.payout?.takeIf { it.base != null }?.let { Triple(t("Brutto"), money(it.total, t), t("geschätzt")) })
            LimitText(1.3f) { FlowRow(Modifier.fillMaxWidth().testTag("shift-balance-${plan.id}"), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                tiles.forEach { (title, value, note) ->
                    Surface(onClick = onAccount, shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest, modifier = Modifier.weight(1f).widthIn(min = 92.dp)) {
                        Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                            Text(title, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(value, style = MaterialTheme.typography.titleSmall, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            Text(note, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            } }
            account.balance?.let { Text(t("Saldo seit Planbeginn") + ": " + t("%1\$s Std.", signed(it)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            special?.let { (rule, first) -> Text(t("Nächste Sonderphase: %1\$s ab %2\$s", rule.name, first.pretty(locale)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            val compact = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
            val stacked = textRoom() < 300f
            if (stacked) FilledTonalButton(onAccount, Modifier.fillMaxWidth().testTag("shift-hours-${plan.id}"), contentPadding = compact) { Text(t("Stunden & Lohn"), maxLines = 1, overflow = TextOverflow.Ellipsis) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (!stacked) FilledTonalButton(onAccount, Modifier.weight(1f).testTag("shift-hours-${plan.id}"), contentPadding = compact) { Text(t("Stunden & Lohn"), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                OutlinedButton(onEdit, Modifier.weight(1f).testTag("shift-edit-${plan.id}"), enabled = !state.busy, contentPadding = compact) { Text(t("Bearbeiten"), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                MoreMenu(plan.name, "shift-more-${plan.id}", menu)
            }
        }
    }
}

@Composable internal fun rememberShiftHours(plan: ShiftPlan, month: YearMonth, holidays: Set<LocalDate>): ShiftHours {
    val quick = remember(plan, month, holidays) { ShiftWork.month(plan, month, holidays) }
    val full by produceState<Pair<ShiftHours, ShiftHours>?>(null, quick) { value = if (plan.target > 0) quick to withContext(Dispatchers.Default) { ShiftWork.account(plan, month, holidays) } else null }
    return full?.takeIf { it.first === quick }?.second ?: quick
}
@Composable private fun SectionCard(title: String, hint: String? = null, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainer, border = cardBorder(), modifier = modifier) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            hint?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            content()
        }
    }
}

@Composable private fun FoldCard(title: String, summary: String, open: Boolean, tag: String, onToggle: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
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

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun ShiftPainter(types: List<ShiftType>, cells: List<String>, brush: String, labels: List<String>? = null, onBrush: (String) -> Unit, onPaint: (Int) -> Unit) {
    val t = texts()
    Text(t("Schicht wählen, dann Tage antippen:"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        types.forEach { type -> ChoiceChip(brush == type.id, { onBrush(type.id) }, { Text(type.name) }, leadingIcon = { Box(Modifier.size(10.dp).background(Color(type.color), CircleShape)) }, modifier = Modifier.testTag("shift-brush-${type.id}")) }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        cells.forEachIndexed { i, id ->
            val label = labels?.getOrNull(i) ?: "${i + 1}"
            Box(Modifier.testTag("shift-cell-$i")) { ShiftCell(types.firstOrNull { it.id == id }, label, description = t("Tag %1\$s: %2\$s", label, types.firstOrNull { it.id == id }?.name.orEmpty())) { onPaint(i) } }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable fun ShiftPlanEditor(draft: ShiftDraft, state: CalendarState, holidays: Map<LocalDate, String>, onSave: (ShiftPlan) -> Unit, onRemove: (() -> Unit)? = null, onCancel: () -> Unit) {
    val t = texts(); val locale = t.locale
    val today = rememberToday()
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
    var removing by rememberSaveable { mutableStateOf(false) }
    var open by rememberSaveable { mutableStateOf(draft.section ?: if (initial.cycle.size <= 2) "rhythm" else "") }
    var sorting by rememberSaveable { mutableStateOf(false) }
    var guiding by rememberSaveable { mutableStateOf(false) }
    val scroll = androidx.compose.foundation.lazy.rememberLazyListState()
    var landed by rememberSaveable { mutableStateOf(draft.section != "pay") }
    LaunchedEffect(Unit) {
        if (landed) return@LaunchedEffect
        val count = snapshotFlow { scroll.layoutInfo.totalItemsCount }.first { it > 0 }
        scroll.scrollToItem(count - 1 - listOf(onRemove != null, plan.overrides.isNotEmpty() || plan.records.isNotEmpty()).count { it }); landed = true
    }
    var addType by remember { mutableStateOf(false) }
    val kept = rememberKeptPay()
    fun isOpen(key: String) = key in open.split(',')
    fun toggle(key: String) { open = (if (isOpen(key)) open.split(',') - key else open.split(',') + key).filter(String::isNotEmpty).joinToString(",") }
    val problem = runCatching { plan.checked() }.exceptionOrNull()?.message?.let { t(it) }
    val n = plan.cycle.size
    val activeBrush = brush.takeIf { id -> plan.types.any { it.id == id } } ?: plan.cycle.first()
    val reference = remember(plan, today) { if (problem == null) runCatching { plan.referenceDate(today) }.getOrNull() else null }
    val position = remember(plan, reference) { reference?.let { runCatching { plan.positionAt(it) }.getOrNull() } }
    androidx.activity.compose.BackHandler { if (plan != initial) discard = true else onCancel() }

    val preview: @Composable () -> Unit = {
        val shown = YearMonth.parse(month)
        val first = shown.atDay(1)
        val days = remember(plan, shown) { runCatching { plan.checked().days(first, shown.plusMonths(1).atDay(1)) }.getOrDefault(emptyList()) }
        val counts = remember(plan, shown) { runCatching { ShiftWork.month(plan.checked().let { it.copy(pay = it.pay.copy(cut = 1)) }, shown, emptySet()) }.getOrNull() }
        Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainer, border = cardBorder()) { Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(t("Vorschau"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(first.format(Formats.monthTitle(locale)), Modifier.testTag("shift-preview-month"), style = MaterialTheme.typography.titleMedium)
                }
                if (shown != YearMonth.from(today)) IconButton({ month = YearMonth.from(today).toString() }) { Icon(Icons.Today, t("Heute")) }
                IconButton({ month = shown.minusMonths(1).toString() }) { Icon(Icons.Left, t("Vorheriger Zeitraum")) }
                IconButton({ month = shown.plusMonths(1).toString() }) { Icon(Icons.Right, t("Nächster Zeitraum")) }
            }
            Column(Modifier.padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ShiftDayGrid(days, weekOffset(first, state.settings.mondayFirst), today, holidays, state.settings.mondayFirst, "shift-preview") { dayEdit = it }
            counts?.let { c ->
                Text(t("%1\$s · %2\$s Stunden", t.plural("%1\$s Schichten", c.counts.filterKeys { !it.off }.values.sum()), hours(c.total)), style = MaterialTheme.typography.bodyMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    plan.types.mapNotNull { type -> c.counts[type]?.let { type to it } }.forEach { (type, count) ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Box(Modifier.size(10.dp).background(Color(type.color), CircleShape)); Text("${type.name} $count", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            Text(t("Tippe auf einen Tag, um ihn einzeln zu ändern."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } }
    }

    val sections: LazyListScope.(Boolean) -> Unit = { withPreview ->
        item {
            OutlinedTextField(plan.name, { plan = plan.copy(name = it.take(40)) }, Modifier.fillMaxWidth().testTag("shift-name"), label = { Text(t("Name")) }, singleLine = true)
        }
        if (plan.partner || state.shifts.any { it.id != initial.id }) item {
            Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainer, border = cardBorder()) {
                Row(Modifier.fillMaxWidth().toggleable(plan.partner, role = Role.Switch) { plan = plan.copy(partner = it) }.testTag("shift-partner").padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(t("Plan einer zweiten Person"), style = MaterialTheme.typography.titleSmall)
                        Text(t("Etwa für Partner oder Partnerin: erscheint im Kalender als schmaler Streifen unter deinen Schichten, gemeinsame freie Tage werden umrandet."),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(plan.partner, null)
                }
            }
        }
        item {
            SectionCard(t("Start"), t("Tippe auf den Tag im Rhythmus, an dem du dann bist.")) {
                if (reference != null && position != null) {
                    val scroll = rememberScrollState()
                    val step = with(LocalDensity.current) { 44.dp.roundToPx() }
                    LaunchedEffect(position) { scroll.animateScrollTo((position - 3).coerceAtLeast(0) * step) }
                    Row(Modifier.horizontalScroll(scroll), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        plan.cycle.forEachIndexed { i, id ->
                            Box(Modifier.testTag("shift-start-$i")) {
                                ShiftCell(plan.type(id), "${i + 1}", size = 40, selected = i == position, description = t("Tag %1\$s: %2\$s", i + 1, plan.type(id)?.name.orEmpty())) { plan = plan.withPositionAt(reference, i) }
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(if (reference == today) t("Heute ist Tag %1\$s im Rhythmus", position + 1) else t("Am %1\$s ist Tag %2\$s im Rhythmus", reference.pretty(locale), position + 1),
                                style = MaterialTheme.typography.titleSmall, modifier = Modifier.testTag("shift-today"))
                            Text(plan.type(plan.cycle[position])?.label().orEmpty(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton({ plan = plan.withPositionAt(reference, position - 1) }, Modifier.testTag("shift-today-minus")) { Icon(Icons.Left, t("Einen Tag früher")) }
                        IconButton({ plan = plan.withPositionAt(reference, position + 1) }, Modifier.testTag("shift-today-plus")) { Icon(Icons.Right, t("Einen Tag später")) }
                    }
                } else if (problem == null) Text(t("Der Plan läuft dauerhaft in einer Sonderphase."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    AssistChip({ dateField = "from" }, { Text(t("Gilt ab %1\$s", LocalDate.parse(plan.from).format(Formats.mediumDate(locale)))) }, Modifier.testTag("shift-from"))
                    AssistChip({ dateField = "end" }, { Text(plan.end?.let { t("Endet %1\$s", LocalDate.parse(it).format(Formats.mediumDate(locale))) } ?: t("Ohne Ende")) })
                    if (plan.end != null) IconButton({ plan = plan.copy(end = null) }) { Icon(Icons.Close, t("Ende entfernen")) }
                }
            }
        }
        if (withPreview) item { preview() }
        item {
            FoldCard(t("Rhythmus"), t.plural("%1\$s Tage", n) + " · " + t("wiederholt sich fortlaufend"), isOpen("rhythm"), "shift-fold-rhythm", { toggle("rhythm") }) {
                ShiftPainter(plan.types, plan.cycle, activeBrush, onBrush = { brush = it }) { i -> plan = plan.copy(cycle = plan.cycle.toMutableList().also { it[i] = activeBrush }) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton({ plan = plan.copy(cycle = plan.cycle + activeBrush) }, enabled = n < 366, modifier = Modifier.testTag("shift-day-add")) { Text(t("Tag anfügen")) }
                    OutlinedButton({ plan = plan.copy(cycle = plan.cycle.dropLast(1), breaks = plan.breaks.map { it.copy(position = it.position.coerceAtMost(n - 2)) }) }, enabled = n > 1) { Text(t("Letzten Tag entfernen")) }
                }
            }
        }
        item {
            FoldCard(t("Schichten"), plan.types.joinToString(" · ") { it.name }, isOpen("types"), "shift-fold-types", { toggle("types") }) {
                Text(t("Zeiten, Farben und Kürzel. Frei-Tage zählen keine Stunden."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                plan.types.forEach { type ->
                    Surface(onClick = { typeEdit = type }, shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, border = cardBorder(), modifier = Modifier.testTag("shift-type-${type.id}")) {
                        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            ShiftCell(type, size = 32)
                            Column(Modifier.weight(1f)) {
                                Text(type.name, style = MaterialTheme.typography.titleSmall)
                                Text(listOf(type.time().ifEmpty { t(if (type.off) "Frei" else "Ganztägig") }, if (type.minutes > 0) t("%1\$s Std.", hours(type.paid)) else "", if (type.rest > 0) t("%1\$s Min. Pause", type.rest) else "", if (type.bonus > 0) t("Zulage %1\$s", money(type.bonus.toLong(), t)) else "", if (type.credit) t("Geplante Stunden anrechnen") else "", if (!type.shown) t("ausgeblendet") else "").filter(String::isNotEmpty).joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            MoreMenu(type.name, "shift-type-more-${type.id}") { run ->
                                MenuEntry(t("Bearbeiten"), Icons.Edit, "shift-type-edit") { run { typeEdit = type } }
                                MenuEntry(t("Duplizieren"), Icons.Copy, "shift-type-copy", enabled = plan.types.size < 20) { run { plan = plan.copy(types = plan.types.flatMap { if (it.id == type.id) listOf(it, it.copy(id = freeType(plan), name = t("%1\$s (Kopie)", it.name.take(20)).take(30))) else listOf(it) }) } }
                                if (plan.types.size > 1) MenuEntry(t("Reihenfolge ändern"), Icons.Drag, "shift-type-order") { run { sorting = true } }
                                MenuLine()
                                MenuEntry(t("Löschen"), Icons.Delete, "shift-type-delete", danger = true, enabled = plan.types.size > 1 && !plan.uses(type.id)) { run { plan = plan.copy(types = plan.types.filterNot { it.id == type.id }) } }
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
                            typeEdit = ShiftType(freeType(plan), "", "", gimboPalette[plan.types.size % gimboPalette.size], "08:00", "16:00"); addType = false
                        })
                    }
                }
            }
        }
        item {
            FoldCard(t("Sonderphasen"), plan.breaks.map { it.name }.distinct().joinToString(" · ").ifEmpty { t("Keine") }, isOpen("breaks"), "shift-fold-breaks", { toggle("breaks") }) {
                Text(t("Wiederkehrende Blöcke, die den Rhythmus unterbrechen, zum Beispiel alle 3 Monate 3 Wochen Regie. Danach geht es an einer wählbaren Stelle weiter."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                plan.breaks.forEachIndexed { index, rule ->
                    Surface(onClick = { breakEdit = index to rule }, shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, border = cardBorder(), modifier = Modifier.testTag("shift-break-$index")) {
                        Column(Modifier.fillMaxWidth().padding(12.dp)) {
                            Text(rule.name, style = MaterialTheme.typography.titleSmall)
                            Text(t("%1\$s ab %2\$s · %3\$s", if (rule.every == 1) t(if (rule.unit == ShiftEvery.WEEKS) "Jede Woche" else "Jeden Monat") else t(if (rule.unit == ShiftEvery.WEEKS) "Alle %1\$s Wochen" else "Alle %1\$s Monate", rule.every), (rule.starts(LocalDate.of(2100, 12, 31)).firstOrNull() ?: LocalDate.parse(rule.first)).pretty(locale), t.plural("%1\$s Tage", rule.days)) + (rule.until?.let { " · " + t("bis %1\$s", LocalDate.parse(it).pretty(locale)) } ?: ""), style = MaterialTheme.typography.bodySmall)
                            Text(when (rule.resume) { ShiftResume.POSITION -> t("Danach weiter mit Tag %1\$s (%2\$s)", rule.position + 1, plan.type(plan.cycle.getOrElse(rule.position) { plan.cycle[0] })?.name.orEmpty()); else -> t(rule.resume.label) },
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                if (plan.breaks.size < 10) OutlinedButton({
                    val regie = plan.types.firstOrNull { it.id == "R" }?.id ?: plan.cycle.first()
                    val free = plan.types.firstOrNull { it.off && !it.credit }?.id ?: plan.types.firstOrNull { it.off }?.id ?: regie
                    breakEdit = -1 to ShiftBreak(t("Regie"), today.with(java.time.temporal.TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY)).toString(), 3, ShiftEvery.MONTHS, 21,
                        listOf(regie, regie, regie, regie, regie, free, free), byWeekday = true, position = 0)
                }, Modifier.testTag("shift-break-add")) { Icon(Icons.Add, null); Spacer(Modifier.width(8.dp)); Text(t("Sonderphase hinzufügen")) }
            }
        }
        if (!plan.partner) item {
            FoldCard(t("Erinnerung am Vorabend"), if (plan.remind) t("Um %1\$s", Formats.timeText(context, locale, plan.remindAt)) else t("Aus"), isOpen("remind"), "shift-fold-remind", { toggle("remind") }) {
                Text(t("Benachrichtigung am Abend vor jeder Schicht mit Schichtname und Zeiten. Freie Tage werden übersprungen."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(Modifier.toggleable(plan.remind, role = Role.Switch) { plan = plan.copy(remind = it) }.testTag("shift-remind"), verticalAlignment = Alignment.CenterVertically) {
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
            FoldCard(t("Stundenkonto"), if (plan.target <= 0) t("Kein Soll") else t(if (plan.weekly) "Soll %1\$s Std. pro Woche" else "Soll %1\$s Std. pro Monat", hours(plan.target)), isOpen("hours"), "shift-fold-hours", { toggle("hours") }) {
                Text(t("Soll-Stunden für Differenz und Saldo. Leer lassen, wenn es kein Soll gibt."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TargetFields(plan) { plan = it }
            }
        }
        item {
            FoldCard(t("Zuschläge und Lohn"), paySummary(plan.pay), isOpen("pay"), "shift-fold-pay", { toggle("pay") }) { PayFields(plan, kept, { guiding = true }) { plan = plan.copy(pay = it) } }
        }
        if (plan.overrides.isNotEmpty() || plan.records.isNotEmpty()) item {
            val dates = (plan.overrides.keys + plan.records.keys).sorted()
            FoldCard(t("Tagesänderungen"), t("Geänderte Tage: %1\$s", dates.size), isOpen("changes"), "shift-fold-changes", { toggle("changes") }) {
                dates.filter { it >= today.toString() }.take(30).ifEmpty { dates.takeLast(30) }.forEach { date ->
                    val day = remember(plan, date) { plan.day(LocalDate.parse(date)) }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(day.date.pretty(locale), Modifier.weight(1f))
                        Text((day.type?.name ?: t("keine Schicht")) + if (day.timed && day.length > 0) " " + Formats.timeText(context, locale, day.start!!) + "–" + Formats.timeText(context, locale, day.end!!) else "", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        IconButton({ plan = plan.copy(overrides = plan.overrides - date, records = plan.records - date) }) { Icon(Icons.Close, t("Änderung entfernen")) }
                    }
                }
            }
        }
        if (onRemove != null) item {
            TextButton({ if (plan != initial) removing = true else onRemove() }, Modifier.testTag("shift-remove")) { Icon(Icons.Delete, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.error); Spacer(Modifier.width(8.dp)); Text(t("Schichtplan löschen"), color = MaterialTheme.colorScheme.error) }
        }
    }

    if (guiding) { ShiftPayGuide(plan, holidays.keys, kept.value, { guiding = false }) { done, held -> plan = done; kept.value = held; guiding = false }; return }
    if (removing && onRemove != null) AskDialog(t("%1\$s löschen?", t("Schichtplan")), t("Nicht gespeicherte Änderungen gehen verloren."), t("Löschen"), { removing = false }, !state.busy) { onRemove() }
    Column(Modifier.fillMaxSize().imePadding()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton({ if (plan != initial) discard = true else onCancel() }) { Icon(Icons.Close, t("Abbrechen")) }
            Text(t(if (onRemove == null) "Neuer Schichtplan" else "Bearbeiten"), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Button({ onSave(plan) }, Modifier.padding(end = 12.dp).testTag("shift-save"), enabled = problem == null && !state.busy) { Text(t("Speichern")) }
        }
        (problem ?: state.formError)?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp).testTag("shift-error")) }
        BoxWithConstraints(Modifier.weight(1f)) {
            if (maxWidth >= 720.dp) Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                LazyColumn(Modifier.weight(1f).testTag("shift-editor"), scroll, contentPadding = PaddingValues(start = 16.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { sections(false) }
                Column(Modifier.width(380.dp).fillMaxHeight().verticalScroll(rememberScrollState()).padding(end = 16.dp, bottom = 40.dp)) { preview() }
            } else LazyColumn(Modifier.fillMaxSize().testTag("shift-editor"), scroll, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { sections(true) }
        }
    }
    typeEdit?.let { type -> ShiftTypeDialog(type, plan, { typeEdit = null }, onRemove = { plan = plan.copy(types = plan.types.filterNot { it.id == type.id }); typeEdit = null }) { value ->
        plan = plan.copy(types = if (plan.types.any { it.id == value.id }) plan.types.map { if (it.id == value.id) value else it } else plan.types + value); typeEdit = null
    } }
    if (sorting) OrderDialog(plan.types.map { it.id to it.name }, { sorting = false }) { ids -> plan = plan.copy(types = plan.types.sortedBy { ids.indexOf(it.id) }); sorting = false }
    breakEdit?.let { (index, rule) -> ShiftBreakDialog(rule, plan, { breakEdit = null }, onRemove = if (index >= 0) ({ plan = plan.copy(breaks = plan.breaks.filterIndexed { i, _ -> i != index }); breakEdit = null }) else null) { value ->
        plan = plan.copy(breaks = if (index >= 0) plan.breaks.mapIndexed { i, b -> if (i == index) value else b } else plan.breaks + value); breakEdit = null
    } }
    if (remindField) {
        TimeDialog(t("Erinnerung am Vorabend"), LocalTime.parse(plan.remindAt), { remindField = false }) { plan = plan.copy(remindAt = it.toString()); remindField = false }
    }
    dayEdit?.let { date ->
        if (problem != null) dayEdit = null
        else ShiftDayDialog(plan, date, holidays, { dayEdit = null }, onRecord = { plan = plan.withRecord(date, it); dayEdit = null }, onRange = { until, id -> plan = plan.withDays(date, until, id) { t(it) }; dayEdit = null }) { id -> plan = plan.withDays(date, date, id) { t(it) }; dayEdit = null }
    }
    dateField?.let { field ->
        DatePickerDialog(LocalDate.parse(if (field == "from") plan.from else plan.end ?: plan.from), { dateField = null }) { d ->
            plan = if (field == "from") plan.withFrom(d, today) else plan.copy(end = d.toString()); dateField = null
        }
    }
    if (discard) DiscardChangesDialog({ discard = false; onCancel() }, { discard = false })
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
    val choices = plan.types + extraTypes.filter { id -> plan.types.none { it.id == id } }.map { id -> ShiftPresets.types.getValue(id).let { it.copy(name = t(it.name)) } }
    val outside = date < LocalDate.parse(plan.from) || plan.end?.let { date > LocalDate.parse(it) } == true
    var leaving by rememberSaveable { mutableStateOf<String?>(null) }
    fun apply(id: String?) { if (last != null && onRange != null) onRange(last, id) else onSet(id) }
    fun choose(id: String?) { if (dirty) leaving = id ?: LEAVE_PLANNED else apply(id) }
    fun leave() { if (dirty) leaving = LEAVE_CLOSED else onDismiss() }
    AlertDialog(modifier = Modifier.fieldDialog(), properties = fieldDialogUnless(false), onDismissRequest = ::leave, title = { Text(date.pretty(locale)) }, text = {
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
        Text(t(if (value.offset) "Keine Überstunden: Die Stunden bleiben als Plus im Stundenkonto, bis du dafür frei nimmst. Passt auch für einen getauschten Dienst." else "Die ganze Schicht zählt als Überstunden."), Modifier.testTag("shift-extra-hint"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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

private fun freeType(plan: ShiftPlan) = generateSequence(1) { it + 1 }.map { "C$it" }.first { id -> plan.types.none { it.id == id } }
private fun ShiftPlan.turns(id: String) = cycle.contains(id) || breaks.any { id in it.pattern }
private fun ShiftPlan.funds(id: String) = pay.allowances.any { id in it.types }
private fun ShiftPlan.uses(id: String) = turns(id) || funds(id) || shiftTypeDays(this, id) > 0

internal fun shiftTypeDays(plan: ShiftPlan, id: String) = plan.overrides.count { it.value == id }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable private fun ShiftTypeDialog(initial: ShiftType, plan: ShiftPlan, onDismiss: () -> Unit, onRemove: () -> Unit, onSave: (ShiftType) -> Unit) {
    val t = texts()
    var value by rememberSaveable { mutableStateOf(initial) }
    var timeField by rememberSaveable { mutableStateOf<String?>(null) }
    var ownPause by rememberSaveable { mutableStateOf(initial.pause !in listOf(0, 30, 45, 60)) }
    val inRhythm = plan.turns(initial.id)
    val days = shiftTypeDays(plan, initial.id)
    val funded = plan.funds(initial.id)
    val used = inRhythm || days > 0 || funded
    val problem = runCatching { value.checked() }.exceptionOrNull()?.message?.let { t(it) }
    AlertDialog(modifier = Modifier.fieldDialog(), onDismissRequest = onDismiss, properties = fieldDialogUnless(value != initial), title = { Text(t(if (plan.types.any { it.id == initial.id }) "Schicht bearbeiten" else "Schicht hinzufügen")) }, text = {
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
            if (!value.off) AmountField("shift-type-bonus", t("Zulage je Schicht"), payCurrency(t.context).getSymbol(t.locale), value.bonus, 6, Modifier.fillMaxWidth()) { value = value.copy(bonus = it) }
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
@Composable private fun ShiftBreakDialog(initial: ShiftBreak, plan: ShiftPlan, onDismiss: () -> Unit, onRemove: (() -> Unit)?, onSave: (ShiftBreak) -> Unit) {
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
    AlertDialog(modifier = Modifier.fieldDialog(), onDismissRequest = onDismiss, properties = fieldDialogUnless(result != initial), title = { Text(t("Sonderphase")) }, text = {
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

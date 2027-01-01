package de.luma.calendar.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.*
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.drawText
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.animation.togetherWith
import de.luma.calendar.*
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import de.luma.calendar.model.*
import de.luma.calendar.widget.planBars
import de.luma.calendar.widget.planEntries
import de.luma.calendar.i18n.*
import java.time.*
import java.time.temporal.WeekFields
import java.util.Locale

fun LocalDate.pretty(locale: Locale) = format(Formats.dayTitle(locale))
fun Occurrence.timeLabel(t: Texts): String {
    if (event.allDay) return t("Ganztägig")
    val zone = ZoneId.systemDefault()
    val start = start.withZoneSameInstant(zone)
    val end = end.withZoneSameInstant(zone)
    return start.format(Formats.time(t.context, t.locale)) + " – " + end.format(if (start.toLocalDate() == end.toLocalDate()) Formats.time(t.context, t.locale) else Formats.dayTime(t.context, t.locale))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalendarApp(state: CalendarState, model: CalendarViewModel, target: LaunchTarget, permissionMessage: String?, clearPermission: () -> Unit,
    onNotifications: () -> Unit, onPrecise: () -> Unit, onBackup: () -> Unit, onRestore: () -> Unit, onIcs: () -> Unit, onWidget: (de.luma.calendar.widget.WidgetKind) -> Unit, onLanguage: (AppLanguage) -> Unit, onHolidayImport: () -> Unit, onEventImport: () -> Unit = {}, onDeviceCalendars: () -> Unit = {}, onContactBirthdays: () -> Unit = {}, onConnectDeviceCalendars: () -> Unit = {}, onAllowNotifications: () -> Unit = onNotifications, onAutoBackup: () -> Unit = {}) {
    val t = texts()
    val locale = t.locale
    val displayCalendars = LocalCalendars.current
    val holidayKey = with(state.settings) { listOf(holidays, holidayCountry, holidayRegion, importedHolidays, schoolHolidays, schoolCountry, schoolRegion, schoolGroup) }
    val baseEvents = remember(state.events, state.deviceSources, state.holidays, state.school, holidayKey, locale) { state.events + state.deviceSources.events + state.holidays.events(state.settings, locale) + state.school.events(state.settings, locale) }
    var dateText by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    val date = LocalDate.parse(dateText)
    val shiftMonth = YearMonth.from(date)
    val shiftWindow = YearMonth.of(shiftMonth.year, 1)
    val deviceZone = rememberZone()
    val shiftEvents = remember(state.shifts, shiftWindow, deviceZone) {
        val now = YearMonth.of(YearMonth.now().year, 1)
        listOf(now, shiftWindow).distinct().map { it.minusMonths(13).atDay(1) to it.plusMonths(26).atDay(1) }.let { ranges ->
            if (ranges.size == 2 && ranges[0].second >= ranges[1].first && ranges[1].second >= ranges[0].first) listOf(minOf(ranges[0].first, ranges[1].first) to maxOf(ranges[0].second, ranges[1].second)) else ranges
        }.map { (from, until) -> from.coerceAtLeast(LocalDate.of(1900, 1, 1)) to until.coerceAtMost(LocalDate.of(2101, 1, 1)) }.filter { (from, until) -> until > from }
            .flatMap { (from, until) -> ShiftEngine.events(state.shifts, from, until) }
    }
    val calendarEvents = remember(baseEvents, shiftEvents) { baseEvents + shiftEvents }
    var view by rememberSaveable { mutableStateOf(state.settings.startView.name) }
    var pages by rememberSaveable { mutableStateOf(if (state.settings.startToday) listOf("calendar", "overview") else listOf("calendar")) }
    val page = pages.last()
    val pageStates = rememberSaveableStateHolder()
    val viewStates = rememberSaveableStateHolder()
    LaunchedEffect(pages) { if ("settings" !in pages) pageStates.removeState("settings") }
    var searchScope by rememberSaveable { mutableIntStateOf(0) }
    fun navigate(destination: String, root: Boolean = false) {
        if (destination == page && !root) return
        pages = if (root) if (destination == "calendar") listOf("calendar") else listOf("calendar", destination) else pages.indexOf(destination).let { index -> if (index >= 0) pages.take(index + 1) else pages + destination }
    }
    fun openTasks() = navigate("tasks")
    fun back() { pages = pages.dropLast(1).ifEmpty { listOf("calendar") } }
    var taskCreation by rememberSaveable { mutableLongStateOf(0) }
    var noteCreation by rememberSaveable { mutableLongStateOf(0) }
    var noteOpen by rememberSaveable { mutableStateOf(0L to -1L) }
    var noteList by rememberSaveable { mutableStateOf(false) }
    var taskOpen by rememberSaveable { mutableStateOf(0L to -1L) }
    var search by rememberSaveable { mutableStateOf("") }
    var activeCategory by rememberSaveable { mutableStateOf<Long?>(null) }
    var activeCalendar by rememberSaveable { mutableStateOf<Long?>(null) }
    var filterBefore by rememberSaveable { mutableStateOf<CalendarFilter?>(null) }
    LaunchedEffect(page) { if (page != "search") filterBefore?.let { activeCalendar = it.calendar; activeCategory = it.category; search = it.text; searchScope = it.scope; filterBefore = null } }
    var selected by rememberSaveable { mutableStateOf<Occurrence?>(null) }
    var editor by rememberSaveable { mutableStateOf<Event?>(null) }
    var occurrenceParent by rememberSaveable { mutableStateOf<Event?>(null) }
    var occurrenceEdit by rememberSaveable { mutableStateOf<Occurrence?>(null) }
    var managedSeries by rememberSaveable { mutableStateOf<Long?>(null) }
    var futureStart by rememberSaveable { mutableStateOf<String?>(null) }
    var futurePending by rememberSaveable { mutableStateOf<Event?>(null) }
    var skipping by rememberSaveable { mutableStateOf<Occurrence?>(null) }
    var resetSeries by rememberSaveable { mutableStateOf<Event?>(null) }
    var jump by rememberSaveable { mutableStateOf(false) }
    var launchConsumed by rememberSaveable { mutableLongStateOf(0L) }
    var editorSession by rememberSaveable { mutableIntStateOf(0) }
    var editorDirty by rememberSaveable { mutableStateOf(false) }
    var editorShared by rememberSaveable { mutableStateOf(false) }
    var editorFile by rememberSaveable { mutableStateOf<String?>(null) }
    var replaceDraft by rememberSaveable { mutableStateOf(false) }
    var showFilters by rememberSaveable { mutableStateOf(false) }
    val window = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize
    val density = androidx.compose.ui.platform.LocalDensity.current
    val screenWidth = with(density) { window.width.toDp().value }; val screenHeight = with(density) { window.height.toDp().value }
    val compact = screenHeight < 480 && screenWidth > screenHeight
    val wide = screenWidth >= 840 || screenWidth >= 600 && screenWidth > screenHeight || compact && screenWidth >= 480
    val low = screenHeight < 440
    val tight = textRoom() < if (compact) 640 else 380
    val navItems = listOfNotNull(Triple("overview", t("Heute"), Icons.Today), Triple("calendar", t("Kalender"), Icons.Calendar), Triple("shifts", t("Schichten"), Icons.Shift).takeIf { state.settings.shiftNav }, Triple("notes", t("Notizen"), Icons.Notes), Triple("tasks", t("Aufgaben"), Icons.TaskBox))
    val today = rememberToday()
    var shownToday by rememberSaveable { mutableStateOf(today.toString()) }
    LaunchedEffect(today) { if (shownToday != today.toString()) { if (dateText == shownToday) dateText = today.toString(); shownToday = today.toString() } }
    fun openEditor(event: Event, occurrence: Occurrence? = null, parent: Event? = null, future: String? = null, shared: Boolean = false) {
        occurrenceEdit = occurrence; occurrenceParent = parent; futureStart = future; futurePending = null; resetSeries = null; editorSession++
        editorDirty = false; editorShared = shared; editorFile = model.state.value.sharedFile?.toString(); editor = event
    }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    fun draft(day: LocalDate, hour: Int = 9): Event {
        val id = state.calendars.firstOrNull { it.id == activeCalendar && it.id !in de.luma.calendar.data.SubscribedCalendars.ids.value }?.id ?: state.defaultCalendarId()
        return newEvent(day, hour, id).let { event -> state.calendars.firstOrNull { it.id == id }?.defaultCategory?.let { event.copy(category = it) } ?: event }
    }
    LaunchedEffect(date, page, today) { model.sourceDate(if (page == "overview" || page == "search") today else date) }
    LaunchedEffect(state.deviceSources) {
        if (!state.sourcesLoading && selected?.event?.let { it.calendarId < 0 && !ShiftEngine.isShift(it) } == true && state.deviceSources.events.none { it.id == selected?.event?.id }) selected = null
    }
    LaunchedEffect(state.categories) { if (!state.loading && activeCategory != null && state.categories.none { it.id == activeCategory }) activeCategory = null }
    LaunchedEffect(displayCalendars, state.loading, state.sourcesLoading, state.shifts, state.holidaysLoaded, calendarEvents) {
        if (!state.loading && !state.sourcesLoading && calendarFilterGone(activeCalendar, displayCalendars, ShiftEngine.own(state.shifts).isNotEmpty(), !state.holidaysLoaded || calendarEvents.any { it.category == Category.HOLIDAY })) activeCalendar = null
    }
    LaunchedEffect(model) { model.messages.collect { snackbar.showSnackbar(it) } }
    val undo by model.undo.collectAsState()
    LaunchedEffect(undo) {
        val notice = undo ?: return@LaunchedEffect
        val before = snackbar.currentSnackbarData
        val shown = async(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) { snackbar.showSnackbar(notice.text, notice.action?.let { t("Rückgängig") }, duration = if (notice.action == null) SnackbarDuration.Short else SnackbarDuration.Long) }
        before?.dismiss()
        if (shown.await() == SnackbarResult.ActionPerformed) notice.action?.invoke()
        model.undoShown(notice)
    }
    val selecting = remember { mutableStateOf(false) }
    LaunchedEffect(permissionMessage) { if (permissionMessage != null) { snackbar.showSnackbar(permissionMessage); clearPermission() } }
    CompletionEffect(state.editCompletion) {
        editor = null; occurrenceEdit = null; occurrenceParent = null; futureStart = null; futurePending = null; resetSeries = null; selected = null
        if (state.savedWithReminder) onNotifications()
    }
    LaunchedEffect(target, state.loading, state.holidaysLoaded, state.sourcesLoading, calendarEvents, editor == null, editorDirty) {
        if (!state.loading && state.holidaysLoaded && !state.sourcesLoading && launchConsumed != target.token) {
            if ((target.add || target.eventId != -1L) && editor != null && editorDirty) { replaceDraft = true; return@LaunchedEffect }
            if (target.navigate) { dateText = target.date.toString(); if (view == CalendarView.YEAR.name && target.page == null && !target.note && target.noteId <= 0 && !target.add && target.date != today) view = CalendarView.MONTH.name; navigate(if (target.note || target.noteId > 0 || target.page == "notes") "notes" else target.page ?: "calendar", root = true); if (target.noteId > 0) noteOpen = target.token to target.noteId else if (target.page == "notes") noteOpen = target.token to -1L; if (target.note) { noteList = target.checklist; noteCreation++ }; if (target.task) taskCreation++; if (target.taskId > 0) taskOpen = target.token to target.taskId }
            if (target.add) openEditor(draft(target.date).let { event -> event.copy(title = target.sharedTitle ?: event.title, notes = target.sharedNotes ?: event.notes) }, shared = target.sharedTitle != null || target.sharedNotes != null)
            if (target.eventId != -1L && !target.add) { editor = null; futurePending = null; resetSeries = null; occurrenceEdit = null }
            if (target.eventId != -1L) selected = targeted(calendarEvents.filter { it.id == target.eventId }, target.date, target.occurrenceKey, state.exceptions)
            launchConsumed = target.token
        }
    }
    fun keepDraft() {
        replaceDraft = false; launchConsumed = target.token
        editorFile?.let { model.receiveSharedFile(android.net.Uri.parse(it)) } ?: model.cancelSharedFile()
    }
    BackHandler(pages.size > 1 && editor == null && selected == null) { back() }
    val subscriptionLink by de.luma.calendar.data.SubscriptionLinks.pending.collectAsState()
    LaunchedEffect(subscriptionLink) { if (subscriptionLink != null && page != "subscriptions") navigate("subscriptions") }
    var prevView by rememberSaveable { mutableStateOf<String?>(null) }
    BackHandler(pages.size == 1 && editor == null && selected == null && (prevView != null || showFilters)) { if (showFilters) showFilters = false else { view = prevView!!; prevView = null } }
    var query by remember { mutableStateOf(search) }
    LaunchedEffect(search) { if (search.isNotBlank() && query.isNotBlank()) kotlinx.coroutines.delay(250); query = search }
    val words = (if (page == "search") query else "").trim().lowercase(locale).split(Regex("\\s+")).filter { it.isNotBlank() }
    fun haystack(event: Event) = "${event.title} ${event.location} ${event.notes} ${event.calendarLabel(displayCalendars) { t(it) }} ${state.categories.firstOrNull { it.id == event.categoryId }?.name.orEmpty()}".lowercase(locale)
    val haystacks = remember(calendarEvents, displayCalendars, state.categories, locale, page == "search") {
        java.util.IdentityHashMap<Event, String>().apply { if (page == "search") calendarEvents.forEach { put(it, haystack(it)) } }
    }
    fun matches(event: Event): Boolean = (activeCalendar == null || event.calendarId == activeCalendar || (activeCalendar == ShiftEngine.CALENDAR_BASE && ShiftEngine.isShift(event))) && (activeCategory == null || event.categoryId == activeCategory) &&
        (words.isEmpty() || (haystacks[event] ?: haystack(event)).let { text -> words.all { text.contains(it) } })
    val filtered = remember(calendarEvents, displayCalendars, state.exceptions, deviceZone, activeCalendar, activeCategory, state.categories, query, page, locale) {
        val matchingParents = state.exceptions.filter { it.replacement?.let(::matches) == true }.map { it.eventId }.toSet()
        calendarEvents.filter { matches(it) || it.id in matchingParents }
    }
    fun displayed(from: LocalDate, to: LocalDate) = (EventEngine.occurrences(filtered, from, to, exceptions = state.exceptions, filterEvent = ::matches) + ShiftEngine.moved(filtered.filter(::matches), from, to)).distinctBy { it.key }
    fun listable(event: Event) = matches(event) && (state.settings.shiftsInLists || activeCalendar == ShiftEngine.CALENDAR_BASE || !ShiftEngine.isShift(event))
    fun listed(from: LocalDate, to: LocalDate) = EventEngine.occurrences(filtered, from, to, exceptions = state.exceptions, filterEvent = ::listable)
    Scaffold(
        contentWindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout),
        snackbarHost = { SnackbarHost(snackbar, if (selecting.value || !wide && page in listOf("tasks", "notes")) Modifier.padding(bottom = 76.dp) else Modifier) },
        bottomBar = {
            val tight = navItems.size > 4 && textRoom(false) < 392f
            if (!wide && !selecting.value) LimitText(if (tight && textRoom(false) < 360f) 1f else 1.2f) { Column { if (lightTheme()) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant); NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                navItems.forEach { (key, label, icon) ->
                    NavigationBarItem(page == key || (key == "calendar" && page == "search"), { navigate(key, root = true) }, modifier = Modifier.testTag("nav-$key"), icon = { Icon(icon, label) }, label = { Text(label, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, style = if (tight) MaterialTheme.typography.labelSmall.copy(letterSpacing = androidx.compose.ui.unit.TextUnit.Unspecified) else LocalTextStyle.current) })
                }
            } } }
        },
        floatingActionButton = {
            if (!wide && !selecting.value && page in listOf("calendar", "overview", "search") && !(page == "calendar" && view == CalendarView.YEAR.name && !state.settings.yearLarge)) {
                val label = t("Neuer Termin")
                FloatingActionButton({ openEditor(draft(if (page == "overview") today else date)) },
                    Modifier.testTag("nav-create").semantics { contentDescription = label }, containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) { Icon(Icons.Add, null) }
            }
        },
    ) { padding ->
        val fade = remember { Animatable(1f) }
        LaunchedEffect(page) { fade.snapTo(0f); fade.animateTo(1f, tween(180)) }
        CompositionLocalProvider(LocalSelecting provides selecting) { pageStates.SaveableStateProvider(page) {
        val direction = androidx.compose.ui.platform.LocalLayoutDirection.current
        val railAction = remember { mutableStateOf<(@Composable () -> Unit)?>(null) }
        Row(Modifier.fillMaxSize().then(if (wide) Modifier else Modifier.padding(padding).consumeWindowInsets(padding))) {
        if (wide) NavigationRail(Modifier.width(96.dp + padding.calculateStartPadding(direction)), containerColor = MaterialTheme.colorScheme.surfaceContainer,
            windowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Start + WindowInsetsSides.Vertical), header = {
            val action = railAction.value
            if (action != null) action()
            else if (page !in listOf("calendar", "overview", "search")) Spacer(Modifier.height(56.dp))
            else FloatingActionButton({ openEditor(draft(if (page == "overview") today else date)) }, Modifier.testTag("rail-create").semantics { contentDescription = t("Neuer Termin") },
                containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) { Icon(Icons.Add, null) }
        }) {
            LimitText(1.2f) { Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), Arrangement.spacedBy(if (low) 0.dp else 4.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
                navItems.forEach { (key, label, icon) -> RailEntry(page == key || (key == "calendar" && page == "search"), label, "nav-$key", low, onClick = { navigate(key, root = true) }) { Icon(icon, label) } }
                RailEntry(page == "settings", t("Einstellungen"), "nav-settings", low, settingsHint(), { navigate("settings", root = true) }) { SettingsIcon() }
            } }
        }
        Box(Modifier.weight(1f).fillMaxHeight().then(if (wide) PaddingValues(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding(), end = padding.calculateEndPadding(direction)).let { Modifier.padding(it).consumeWindowInsets(it) } else Modifier), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = if (page == "calendar" || page == "search") 1400.dp else 960.dp).fillMaxSize().graphicsLayer { alpha = fade.value }) {
            if (page == "overview") {
                if (state.loading || state.sourcesLoading || !state.holidaysLoaded) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                else PlanningOverview(state, remember(calendarEvents, state.exceptions, today, deviceZone) { EventEngine.occurrences(calendarEvents, today, today.plusDays(7), exceptions = state.exceptions) }, { selected = it }, { dateText = it.toString(); if (view == CalendarView.YEAR.name) { view = CalendarView.MONTH.name; prevView = CalendarView.YEAR.name }; navigate("calendar", root = true) }, { openTasks() }, { navigate("categories") },
                    onQuickAdd = { text -> QuickAdd.parse(text, today, locale, allowEmpty = true)?.let { parsed -> openEditor(quickEvent(parsed, draft(parsed.date, parsed.time?.hour ?: 9))) } },
                    onAllowNotifications = onAllowNotifications, onPrecise = onPrecise, onSettings = { settingsRequest.value = "holidays"; navigate("settings") }, onFinishTask = { task ->
                        model.finishTask(task, today) { message, action -> model.offerUndo(t(message), action) }
                    }, onShifts = { navigate("shifts") }, onQuickTask = model::quickTask, onPlanTask = { task, start, minutes ->
                    val calendar = state.defaultCalendarId()
                    model.save(plannedEvent(task.title, start, minutes, calendar, state.calendars.firstOrNull { it.id == calendar }?.defaultCategory ?: Category.PERSONAL), inline = false)
                })
            }
            else if (page == "shared") SharedCalendarHub(state, model, onConnectDeviceCalendars) { navigate("subscriptions") }
            else if (page == "categories") CategoryManager(state, model, { id -> filterBefore = CalendarFilter(activeCalendar, activeCategory, search, searchScope); activeCalendar = null; activeCategory = id; search = ""; searchScope = 0; navigate("search") }) { back() }
            else if (page == "shifts" && !state.holidaysLoaded) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            else if (page == "shifts") ShiftPlanner(state, model, root = state.settings.shiftNav && pages.size <= 2) { back() }
            else if (page == "sources") DeviceSourceManager(state, model, { back() }, onConnectDeviceCalendars)
            else if (page == "subscriptions") SubscriptionManager(state, model) { back() }
            else if (page == "templates") TemplateManager(state, model, { draft(today) }, { openEditor(it.draft(today)) }) { back() }
            else if (page == "tasks") TasksPage(state, model, onNotifications, if (wide) railAction else null, taskCreation, taskOpen)
            else if (page == "notes") NotesPage(state, model, onNotifications, noteCreation, if (wide) railAction else null, noteOpen, noteList) { note -> openEditor(NoteTransfer.event(note, draft(today))) }
            else if (page == "series") SeriesManager(state, model, { back() }, { event -> openEditor(event) }, { managedSeries = it.id })
            else if (page == "trash") TrashManager(state, model) { back() }
            else if (page == "calendars") CalendarManager(state, model) { back() }
            else if (page == "settings") CalendarSettings(state, model::settings, { back() }, onAllowNotifications, onPrecise, onBackup, onRestore, onIcs, onWidget, onLanguage, onHolidayImport, model::fetchHolidays, model::removeHolidayImport, onManageCategories = { navigate("categories") }, onShifts = { navigate("shifts") }, onSharedCalendars = { navigate("shared") }, onManageCalendars = { navigate("calendars") }, onManageSeries = { navigate("series") }, onEventImport = onEventImport, onDeviceCalendars = onDeviceCalendars, onManageTemplates = { navigate("templates") }, onContactBirthdays = onContactBirthdays, onManageSources = { navigate("sources") }, onAutoBackup = onAutoBackup, onSubscriptions = { navigate("subscriptions") }, onTrash = { navigate("trash") }, model = model)
            else {
                val filterActive = activeCalendar != null || activeCategory != null
                val filterButton: @Composable () -> Unit = {
                    IconButton({ showFilters = !showFilters }, Modifier.testTag("toggle-filters")) {
                        BadgedBox(badge = { if (filterActive) Badge() }) { Icon(Icons.Filter, t("Filter"), tint = if (showFilters || filterActive) MaterialTheme.colorScheme.primary else LocalContentColor.current) }
                    }
                }
                val chosenEvents = rememberEventSelection()
                val haptic = LocalHapticFeedback.current
                val periodActions = Modifier.semantics { customActions = listOf(-1L to t("Vorheriger Zeitraum"), 1L to t("Nächster Zeitraum")).map { (step, label) -> CustomAccessibilityAction(label) { dateText = move(date, CalendarView.valueOf(view), step, state.settings.weekDays, today).toString(); true } } }
                val viewSwitch: @Composable (Modifier) -> Unit = { modifier ->
                    SwitchRow(CalendarView.entries, CalendarView.valueOf(view), { t(it.label) }, modifier, { if (it == CalendarView.AGENDA) "nav-agenda" else "view-${it.name}" }) { mode ->
                        if (view != mode.name) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick); view = mode.name; prevView = null
                    }
                }
                if (page == "search") {
                    SelectionHead(chosenEvents.keys, chosenEvents.open.map { it.key }) { Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton({ back() }) { Icon(Icons.Back, t("Zurück")) }
                        Text(t("Suche"), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                        filterButton()
                    } }
                    OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                        placeholder = { Text(t("Titel, Ort oder Notiz suchen")) }, leadingIcon = { Icon(Icons.Search, null) }, singleLine = true,
                        trailingIcon = { if (search.isNotEmpty()) IconButton({ search = "" }) { Icon(Icons.Close, t("Suche leeren")) } }, shape = RoundedCornerShape(18.dp), colors = pageField())
                    FlowRow(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Jederzeit", "Kommend", "Vergangen").forEachIndexed { index, label -> ChoiceChip(searchScope == index, { searchScope = index }, { Text(t(label)) }, Modifier.testTag("search-scope-$index")) }
                    }
                } else {
                    LimitText(if (tight) 1.1f else 1.3f) { Column {
                    SelectionHead(chosenEvents.keys, chosenEvents.open.map { it.key }) { Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        TextButton({ jump = true }, (if (compact && tight) Modifier else if (compact) Modifier.weight(1f, fill = false) else if (wide) Modifier else Modifier.weight(1f)).then(periodActions), contentPadding = PaddingValues(horizontal = 8.dp)) {
                            Text(if (view == CalendarView.YEAR.name) date.year.toString() else if (view == CalendarView.MONTH.name || view == CalendarView.AGENDA.name) date.format(if (tight) Formats.pattern(locale, "yMMM") else Formats.monthTitle(locale)) else if (view == CalendarView.WEEK.name && state.settings.weekNumbers) t("KW") + " " + weekViewStart(date, state.settings.weekDays, state.settings.mondayFirst).let { if (it.dayOfWeek == DayOfWeek.SUNDAY) it.plusDays(1) else it }.get(WeekFields.ISO.weekOfWeekBasedYear()) + if (compact && tight) "" else " · " + date.format(Formats.pattern(locale, if (tight) "MMM" else "yMMM")) else date.format(if (tight && date.year == today.year) Formats.pattern(locale, "MMMd") else Formats.mediumDate(locale)),
                                Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleLarge.copy(fontSize = if (compact) 18.sp else 20.sp), color = textInk(TextArea.HEADER, MaterialTheme.colorScheme.background) ?: MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Icon(Icons.Down, null, Modifier.padding(start = 2.dp).size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (compact) viewSwitch(Modifier.weight(if (tight) 1f else 1.4f)) else if (wide) Spacer(Modifier.weight(1f))
                        IconButton({ dateText = today.toString() }, Modifier.testTag("go-today")) {
                            Box(Modifier.size(24.dp)) { Icon(Icons.CalendarBlank, t("Heute")); Text(today.dayOfMonth.toString(), Modifier.align(Alignment.Center).padding(top = 5.dp), style = androidx.compose.ui.text.TextStyle(fontSize = 9.sp, lineHeight = 9.sp, fontWeight = FontWeight.Bold, platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false)), color = androidx.compose.material3.LocalContentColor.current) }
                        }
                        if (compact) filterButton()
                        IconButton({ navigate("search") }, Modifier.testTag("nav-search")) { Icon(Icons.Search, t("Suche")) }
                        if (!wide) IconButton(onClick = { navigate("settings") }, modifier = Modifier.testTag("nav-settings")) { SettingsIcon() }
                    } }
                    if (!compact) Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) { viewSwitch(Modifier.weight(1f)); filterButton() }
                    } }
                }
                androidx.compose.animation.AnimatedVisibility(showFilters) {
                    Column(Modifier.padding(bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ChoiceChip(activeCalendar == null, { activeCalendar = null }, label = { Text(t("Alle")) })
                            displayCalendars.filterNot { ShiftEngine.isShiftCalendar(it.id) }.forEach { calendar -> ChoiceChip(activeCalendar == calendar.id, { activeCalendar = if (activeCalendar == calendar.id) null else calendar.id },
                                modifier = Modifier.testTag("filter-calendar-${calendar.id}"), label = { Text(calendar.displayName { t(it) } + if (calendar.id < 0) " · " + t("Gerätekalender") else "") },
                                leadingIcon = { Box(Modifier.size(7.dp).background(Color(calendar.color), CircleShape)) }) }
                            if (ShiftEngine.own(state.shifts).isNotEmpty()) ChoiceChip(activeCalendar == ShiftEngine.CALENDAR_BASE, { activeCalendar = if (activeCalendar == ShiftEngine.CALENDAR_BASE) null else ShiftEngine.CALENDAR_BASE },
                                modifier = Modifier.testTag("filter-shifts"), label = { Text(t("Schichten")) }, leadingIcon = { Icon(Icons.Shift, null, Modifier.size(16.dp)) })
                            if (calendarEvents.any { it.category == Category.HOLIDAY }) ChoiceChip(activeCalendar == 0L, { activeCalendar = if (activeCalendar == 0L) null else 0L },
                                label = { Text(t(if (calendarEvents.any { it.category == Category.HOLIDAY && !it.publicHoliday }) "Feiertage & Ferien" else "Feiertag")) }, leadingIcon = { Box(Modifier.size(7.dp).background(Color(Category.HOLIDAY.color), CircleShape)) })
                        }
                        if (state.categories.isNotEmpty()) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ChoiceChip(activeCategory == null, { activeCategory = null }, { Text(t("Alle Kategorien")) })
                            state.categories.forEach { category -> ChoiceChip(activeCategory == category.id, { activeCategory = if (activeCategory == category.id) null else category.id }, { Text(category.name) }, leadingIcon = { Box(Modifier.size(7.dp).background(Color(category.color), CircleShape)) }) }
                        }
                    }
                }
                if (state.sourcesLoading && state.deviceSources.sources.isNotEmpty()) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (state.deviceSources.unavailable) TextButton({ navigate("sources") }, Modifier.fillMaxWidth()) { Text(t("Einige Gerätekalender sind nicht verfügbar. Verbindungen prüfen.")) }
                val swipe = periodActions.pointerInput(view, date, state.settings.swipePaging) {
                    if (!state.settings.swipePaging) return@pointerInput
                    var total = 0f
                    detectHorizontalDragGestures(onDragStart = { total = 0f }, onDragEnd = { if (kotlin.math.abs(total) > 80.dp.toPx()) dateText = move(date, CalendarView.valueOf(view), if (total < 0) 1 else -1, state.settings.weekDays, today).toString() }) { _, amount -> total += amount }
                }
                CompositionLocalProvider(LocalEventSelection provides chosenEvents) { Column(Modifier.weight(1f)) {
                if (state.loading || !state.holidaysLoaded) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                else if (state.error != null) Text(state.error, Modifier.padding(24.dp), color = MaterialTheme.colorScheme.error)
                else if (page == "search" || view == CalendarView.AGENDA.name) {
                    val from = if (page == "search") today else date
                    fun compute(): List<Occurrence> {
                        return if (page == "search") searchOrder((listed(from, from.plusYears(1)) + listed(from.minusYears(1), from)).let { near -> if (filterBefore == null) near else near + beyond(filtered, state.exceptions, near, from, ::listable) }, Instant.now()).let { found -> val now = Instant.now(); when (searchScope) { 1 -> found.filter { it.end.toInstant() > now }; 2 -> found.filter { it.end.toInstant() <= now }; else -> found } } else listed(from, from.plusYears(1))
                    }
                    val computed = if (listLoad(filtered) <= 2000) remember(filtered, state.exceptions, deviceZone, activeCalendar, activeCategory, state.categories, query, from, page, locale, searchScope, state.settings.shiftsInLists) { compute() }
                        else listOf<Any?>(from, page, query, searchScope, activeCalendar, activeCategory, state.settings.shiftsInLists, locale).let { range -> produceState<Pair<Any, List<Occurrence>>?>(null, filtered, state.exceptions, deviceZone, activeCalendar, activeCategory, state.categories, query, from, page, locale, searchScope, state.settings.shiftsInLists) { value = range to background { compute() } }.value?.takeIf { it.first == range }?.second }
                    val found = computed
                    if (found == null) Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } else {
                        Text(if (page == "search") t("Treffer · %1\$s bis %2\$s", minOf(from.minusYears(1).year, found.minOfOrNull { it.start.year } ?: from.year), maxOf(from.plusYears(1).year, found.maxOfOrNull { it.start.year } ?: from.year)) else t("Ab %1\$s · nächste 12 Monate", date.pretty(locale)),
                            Modifier.padding(horizontal = 24.dp, vertical = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        CapNotice(found.size)
                        EventSelectionScope(chosenEvents, found)
                        Box(if (page == "search") Modifier else swipe.testTag("agenda-swipe")) { AgendaList(found, today, onOpen = { selected = it }, onAdd = { openEditor(draft(date)) }) }
                    }
                } else {
                    fun moveOccurrence(occurrence: Occurrence, local: LocalDateTime) {
                        val parent = state.events.firstOrNull { it.id == occurrence.event.id }
                        if (parent != null) {
                            val draft = occurrence.asSingleEvent()
                            val shifted = local.atZone(ZoneId.systemDefault()).withZoneSameInstant(ZoneId.of(draft.zone)).toLocalDateTime()
                            val duration = Duration.between(LocalDateTime.parse(draft.start), LocalDateTime.parse(draft.end))
                            openEditor(draft.copy(start = shifted.toString(), end = shifted.plus(duration).toString()), if (occurrence.originalStart != null) occurrence else null, parent)
                        }
                    }
                    val saveZoom = { zoom: Float -> model.settings(state.settings.copy(timelineZoom = zoom)) }
                    val openDay = { day: LocalDate -> prevView = view; dateText = day.toString(); view = CalendarView.DAY.name }
                    viewStates.SaveableStateProvider(view) {
                    when (CalendarView.valueOf(view)) {
                        CalendarView.MONTH -> {
                            val month = YearMonth.from(date)
                            val first = month.atDay(1)
                            val start = weekStart(first, state.settings.mondayFirst)
                            val occurrences = remember(filtered, state.exceptions, deviceZone, activeCalendar, activeCategory, state.categories, query, start, locale) { displayed(start, start.plusDays(42)) }
                            val day = occurrences.filter { onDay(it, date) }
                            if (state.settings.monthList) EventSelectionScope(chosenEvents, day)
                            if (wide) Row(Modifier.fillMaxSize()) {
                                BoxWithConstraints(Modifier.weight(1.5f).fillMaxHeight()) {
                                    val height = maxHeight
                                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                                        CapNotice(occurrences.size)
                                        Box(swipe.testTag("month-swipe")) { LimitText(1.2f) { MonthGrid(date, start, occurrences, state.settings, today, state.shifts, { dateText = it.toString() }, openDay, height - 8.dp) { dateText = it.toString(); openEditor(draft(it)) } } }
                                    }
                                }
                                if (state.settings.monthList) LazyColumn(Modifier.weight(1f).fillMaxHeight().then(swipe).testTag("month-day-pane"), contentPadding = PaddingValues(bottom = 40.dp)) {
                                    item { Text(date.pretty(locale), Modifier.padding(horizontal = 20.dp, vertical = 12.dp), style = MaterialTheme.typography.titleMedium) }
                                    if (day.isEmpty()) item { EmptyAgenda { openEditor(draft(date)) } }
                                    items(day, key = { it.key }) { occurrence -> Box(Modifier.padding(horizontal = 12.dp)) { EventCard(occurrence) { selected = occurrence } } }
                                }
                            } else LazyColumn(swipe, contentPadding = PaddingValues(bottom = 100.dp)) {
                                item { CapNotice(occurrences.size) }
                                item {
                                    androidx.compose.animation.AnimatedContent(month, Modifier.testTag("month-swipe"), transitionSpec = {
                                        val forward = targetState > initialState
                                        (androidx.compose.animation.slideInHorizontally { if (forward) it / 3 else -it / 3 } + androidx.compose.animation.fadeIn()) togetherWith androidx.compose.animation.fadeOut()
                                    }, label = "month") { shown ->
                                        if (shown == month) LimitText(1.2f) { MonthGrid(date, start, occurrences, state.settings, today, state.shifts, { dateText = it.toString() }, openDay) { dateText = it.toString(); openEditor(draft(it)) } }
                                    }
                                }
                                if (state.settings.monthList) item { Text(date.pretty(locale), Modifier.padding(horizontal = 24.dp, vertical = 12.dp), style = MaterialTheme.typography.titleMedium) }
                                if (state.settings.monthList && day.isEmpty()) item { EmptyAgenda { openEditor(draft(date)) } }
                                if (state.settings.monthList) items(day, key = { it.key }) { occurrence -> Box(Modifier.padding(horizontal = 20.dp)) { EventCard(occurrence) { selected = occurrence } } }
                            }
                        }
                        CalendarView.WEEK -> {
                            val count = state.settings.weekDays
                            val start = weekViewStart(date, count, state.settings.mondayFirst)
                            val occurrences = remember(filtered, state.exceptions, deviceZone, activeCalendar, activeCategory, state.categories, query, start, count, locale) { displayed(start, start.plusDays(count.toLong())) }
                            CapNotice(occurrences.size)
                            Box(swipe.testTag("week-swipe")) { LimitText(1.15f) { WeekTimeline(start, occurrences, today, { selected = it }, { day, hour -> openEditor(draft(day, hour)) }, onDay = openDay, count = count, startHour = state.settings.dayStart, settings = state.settings, onZoom = saveZoom, plans = state.shifts, onMove = ::moveOccurrence) } }
                        }
                        CalendarView.DAY -> {
                            val occurrences = remember(filtered, state.exceptions, deviceZone, activeCalendar, activeCategory, state.categories, query, date, locale) { displayed(date, date.plusDays(1)) }
                            CapNotice(occurrences.size)
                            if (!state.settings.dayGrid) EventSelectionScope(chosenEvents, occurrences)
                            if (state.settings.dayGrid) Box(swipe.testTag("day-grid")) { LimitText(1.15f) { WeekTimeline(date, occurrences, today, { selected = it }, { day, hour -> openEditor(draft(day, hour)) }, onDay = {}, count = 1, startHour = state.settings.dayStart, settings = state.settings, onZoom = saveZoom, plans = state.shifts, onMove = ::moveOccurrence) } }
                            else Box(swipe) { DayTimeline(date, occurrences, today, { selected = it }, { hour -> openEditor(draft(date, hour)) }, state.settings.dayStart, state.shifts) }
                        }
                        CalendarView.YEAR -> {
                            val first = LocalDate.of(date.year, 1, 1)
                            val marked = state.settings.highlightHolidays
                            fun computeYear() = yearData(listed(first, first.plusYears(1)), first.year, ZoneId.systemDefault(), marked)
                            val occurrences = if (listLoad(filtered) <= 2000) remember(filtered, state.exceptions, deviceZone, activeCalendar, activeCategory, state.categories, query, first, locale, state.settings.shiftsInLists, marked) { computeYear() }
                                else listOf<Any?>(first, activeCalendar, activeCategory, state.settings.shiftsInLists, locale, marked).let { range -> produceState<Pair<Any, YearData>?>(null, filtered, state.exceptions, deviceZone, activeCalendar, activeCategory, state.categories, query, first, locale, state.settings.shiftsInLists, marked) { value = range to background { computeYear() } }.value?.takeIf { it.first == range }?.second }
                            if (occurrences == null) Box(swipe.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                            else {
                                CapNotice(occurrences.occurrences)
                                Box(swipe) { YearGrid(date.year, occurrences, state.settings, today, if (activeCategory == null && (activeCalendar == null || ShiftEngine.isShiftCalendar(activeCalendar!!))) state.shifts else emptyList(), { model.settings(state.settings.copy(yearLarge = it)) }, openDay) { prevView = view; dateText = (if (YearMonth.from(it) == YearMonth.from(today)) today else it).toString(); view = CalendarView.MONTH.name } }
                            }
                        }
                        CalendarView.AGENDA -> Unit
                    }
                    }
                }
                } }
                if (chosenEvents.keys.active) EventActions(chosenEvents, state, model)
            }
        }
        }
        }
    } }
    }
    if (jump) DatePickerDialog(date, { jump = false }, { dateText = it.toString(); jump = false })
    if (replaceDraft) DiscardChangesDialog({ replaceDraft = false; editorDirty = false; if (editorFile != null && model.state.value.sharedFile?.toString() == editorFile) model.cancelSharedFile(); editorFile = null }, { keepDraft() }, "replace-draft")
    selected?.takeIf { ShiftEngine.isShift(it.event) }?.let { original ->
        val plan = state.shifts.firstOrNull { it.id == ShiftEngine.planOf(original.event) }
        if (plan == null) selected = null
        else ShiftDayDialog(plan, ShiftEngine.dateOf(original.event), remember(state.holidays, state.settings, locale) { ShiftWork.holidays(state.holidays.visible(state.settings), locale) }, { selected = null }, onPlanner = { selected = null; navigate("shifts") }, onRecord = { model.setShiftRecord(plan.id, ShiftEngine.dateOf(original.event), it); selected = null }, onRange = { until, id -> model.setShiftDays(plan.id, ShiftEngine.dateOf(original.event), until, id); selected = null }) { id -> model.setShiftDay(plan.id, ShiftEngine.dateOf(original.event), id); selected = null }
    }
    selected?.takeUnless { ShiftEngine.isShift(it.event) }?.let { original ->
        val parent = calendarEvents.firstOrNull { it.id == original.event.id } ?: original.event
        val selectedDate = original.start.withZoneSameInstant(ZoneId.systemDefault()).toLocalDate()
        val occurrence = EventEngine.occurrences(listOf(parent), selectedDate.minusDays(1), selectedDate.plusDays(2), exceptions = state.exceptions)
            .firstOrNull { it.key == original.key } ?: original
        EventDetails(occurrence, state.busy, { selected = null },
            onEdit = { selected = null; openEditor(parent) },
            onDuplicate = { selected = null; openEditor(occurrence.asSingleEvent().copy(id = 0, calendarId = if (occurrence.event.calendarId < 0 || occurrence.event.calendarId in de.luma.calendar.data.SubscribedCalendars.ids.value) draft(date).calendarId else occurrence.event.calendarId, title = t("%1\$s (Kopie)", occurrence.event.title.take(190)))) },
            onDelete = { model.delete(parent) }, trashDays = state.settings.trashDays,
            onEditOccurrence = { selected = null; openEditor(occurrence.asSingleEvent(), occurrence, parent) },
            onSkip = { if (occurrence.changed) skipping = occurrence else model.deleteOccurrences(listOf(occurrence)); selected = null },
            onRestore = { occurrence.originalStart?.let { model.restoreOccurrence(parent.id, it) } },
            onManage = { managedSeries = parent.id; selected = null },
            onTemplate = { name -> model.saveTemplate(EventTemplate(name = name, event = (if (occurrence.originalStart != null && !occurrence.changed) parent.futureDraft(occurrence.originalStart) else occurrence.asSingleEvent()).copy(id = 0))); selected = null },
            onEditFuture = { selected = null; openEditor(parent.futureDraft(occurrence.originalStart!!), parent = parent, future = occurrence.originalStart) }, sourceEventId = state.deviceSources.providerIds[occurrence.event.id],
            onEditSource = { state.deviceSources.sources.firstOrNull { it.calendar.displayId == occurrence.event.calendarId }?.let { source -> model.beginProviderEdit(source.calendar, state.deviceSources.providerIds[occurrence.event.id]); selected = null } },
            onDeleteSource = { state.deviceSources.sources.firstOrNull { it.calendar.displayId == occurrence.event.calendarId }?.let { source -> model.beginProviderEdit(source.calendar, state.deviceSources.providerIds[occurrence.event.id], true); selected = null } },
            extras = { AttachmentSection(occurrence.event, state, model); TravelWeather(occurrence.asSingleEvent(), state, model, onNotifications) })
    }
    TaskImportDialog(state, model)
    var providerOpen by rememberSaveable { mutableStateOf<String?>(null) }
    var providerSeen by remember { mutableStateOf(false) }
    LaunchedEffect(state.providerEditor) {
        val record = state.providerEditor
        if (record != null) { providerOpen = listOf(record.calendar.identity, record.eventId?.toString().orEmpty(), record.remove.toString()).joinToString("\n"); providerSeen = true }
        else if (providerSeen) { providerOpen = null; providerSeen = false }
    }
    LaunchedEffect(providerOpen, state.deviceSources.sources) {
        val saved = providerOpen?.split("\n")?.takeIf { it.size == 3 && !providerSeen && state.providerEditor == null } ?: return@LaunchedEffect
        state.deviceSources.sources.firstOrNull { it.calendar.identity == saved[0] }?.let { source -> providerOpen = null; model.beginProviderEdit(source.calendar, saved[1].toLongOrNull(), saved[2].toBoolean()) }
    }
    state.providerEditor?.let { record ->
        if (record.remove) AlertDialog(onDismissRequest = model::dismissProviderEdit, title = { Text(t("Termin im Originalkalender entfernen?")) }, text = { Column { Text(t("„%1\$s“ wird aus „%2\$s“ entfernt. Der Android-Anbieter synchronisiert die Löschung.", record.draft.title, record.calendar.name)); state.eventError?.let { Text(it, color = MaterialTheme.colorScheme.error) } } }, confirmButton = { TextButton({ model.saveProviderEvent(record.draft) }, enabled = !state.busy) { Text(t("Entfernen")) } }, dismissButton = { TextButton(model::dismissProviderEdit, enabled = !state.busy) { Text(t("Abbrechen")) } })
        else key(record.calendar.identity, record.eventId, record.baseline?.hashCode()) { EventEditor(record.draft, state.saving, model::dismissProviderEdit, singleOccurrence = true, external = true, externalCalendarName = record.calendar.name, remoteError = state.eventError, onSave = model::saveProviderEvent) }
    }
    LaunchedEffect(editor, selected) { model.clearEventError() }
    editor?.let { event -> key(editorSession) { EventEditor(event, state.saving, pinned = state.settings.pinnedTemplates, onPin = { id -> model.settings(state.settings.copy(pinnedTemplates = if (id in state.settings.pinnedTemplates) state.settings.pinnedTemplates - id else state.settings.pinnedTemplates + id)) }, onDismiss = { editor = null; occurrenceEdit = null; futureStart = null; futurePending = null; model.cancelSharedFile() }, sharedAttachment = state.sharedFile != null, startsDirty = editorShared || editorFile != null, onDirty = { editorDirty = it }, templates = state.templates, futureOccurrence = futureStart != null, singleOccurrence = occurrenceEdit != null, remoteError = state.eventError) { value ->
        val occurrence = occurrenceEdit
        val old = state.events.firstOrNull { it.id == value.id }
        val future = futureStart
        if (future != null) { require(futureStartAllowed(occurrenceParent!!, future, value)) { "Der Beginn darf nicht vor dem gewählten Serientermin liegen." }; futurePending = value }
        else if (occurrence != null) {
            model.saveOccurrence(occurrenceParent ?: old ?: occurrence.event, occurrence.originalStart!!, value)
        } else if (old != null && state.exceptions.any { it.eventId == old.id && it.carriedTo(old, value) == null }) resetSeries = value
        else model.save(value)
    } } }
    skipping?.let { occurrence -> AskDialog(t("%1\$s löschen?", occurrence.title), t("Dieser Serientermin hat eigene Änderungen. Er kommt nicht in den Papierkorb."), t("Löschen"), { skipping = null }, !state.busy) { model.deleteOccurrences(listOf(occurrence)) } }
    futurePending?.let { value -> AlertDialog(onDismissRequest = { futurePending = null }, title = { Text(t("Serie ab hier ändern?")) },
        text = { val draft = occurrenceParent!!.futureDraft(futureStart!!); val cutoff = java.time.LocalDateTime.parse(futureStart!!)
        Text(t(if (draft.recurrenceChanged(value))
            "Frühere Vorkommen und ihre Einzeländerungen bleiben erhalten. Einzeländerungen ab dem gewählten ursprünglichen Serientag werden zurückgesetzt."
            else if (state.exceptions.any { it.eventId == draft.id && java.time.LocalDateTime.parse(it.originalStart) >= cutoff && it.carriedTo(draft, value) == null })
                "Beginn, Zeitzone, Wiederholung oder ein früheres Enddatum passen nicht mehr zu allen Einzeländerungen. Nicht mehr passende Einzeländerungen und ausgelassene Vorkommen werden entfernt."
            else "Frühere Vorkommen bleiben erhalten. Bestehende Einzeländerungen behalten ihre eigenen Werte. Die Zuordnung erfolgt nach dem ursprünglichen Serientag.")) },
        confirmButton = { TextButton({ model.saveFuture(occurrenceParent!!, futureStart!!, value); futurePending = null }, enabled = !state.saving) { Text(t("Ab hier speichern")) } },
        dismissButton = { TextButton({ futurePending = null }, enabled = !state.saving) { Text(t("Weiter bearbeiten")) } }) }
    resetSeries?.let { value -> AlertDialog(onDismissRequest = { resetSeries = null }, title = { Text(t("Einzeländerungen zurücksetzen?")) },
        text = { Text(t("Beginn, Zeitzone, Wiederholung oder ein früheres Enddatum passen nicht mehr zu allen Einzeländerungen. Nicht mehr passende Einzeländerungen und ausgelassene Vorkommen werden entfernt.")) },
        confirmButton = { TextButton({ model.save(value); resetSeries = null }, enabled = !state.saving) { Text(t("Zurücksetzen & speichern")) } },
        dismissButton = { TextButton({ resetSeries = null }, enabled = !state.saving) { Text(t("Weiter bearbeiten")) } }) }
    managedSeries?.let { id -> state.events.firstOrNull { it.id == id }?.let { parent ->
        SeriesExceptions(parent, state.exceptions.filter { it.eventId == id }, state.busy, { managedSeries = null }) { start -> model.restoreOccurrence(id, start) }
    } }
    state.deviceCalendars?.let { DeviceCalendarPicker(it, state.busy, model::dismissDeviceCalendars, { c -> if (state.connectDeviceCalendar) model.connectDeviceCalendar(c) else model.importDeviceCalendar(c) }, connect = state.connectDeviceCalendar, connected = state.deviceSources.sources.map { it.calendar.identity }.toSet()) }
    BackupUnlockDialog(state, model)
    state.pendingImport?.let { backup -> AlertDialog(onDismissRequest = { if (!state.busy) model.dismissImport() },
        title = { Text(t("%1\$s hinzufügen?", t.counts("%1\$s Termine" to backup.events.size, "%1\$s Aufgaben" to backup.tasks.size, "%1\$s Notizen" to backup.notes.size, "%1\$s Vorlagen" to backup.templates.size))) },
        text = { Text(t("Termine, Aufgaben, Notizen und Kalender werden hinzugefügt. Gleiche Kalender werden wiederverwendet; Namenskonflikte erhalten einen Importzusatz. Erneuter Import erzeugt doppelte Einträge.") + if (backup.skipped > 0) "\n\n" + t("Nicht lesbar und übersprungen: %1\$s", backup.skipped) else "") },
        confirmButton = { TextButton(onClick = model::confirmImport, enabled = !state.busy) { Text(t("Hinzufügen")) } },
        dismissButton = { TextButton(onClick = model::dismissImport, enabled = !state.busy) { Text(t("Abbrechen")) } }) }
}

@Composable internal fun DiscardChangesDialog(onDiscard: () -> Unit, onKeep: () -> Unit, discardTag: String? = null, onSave: (() -> Unit)? = null) {
    val t = texts()
    AlertDialog(onDismissRequest = onKeep, title = { Text(t("Änderungen verwerfen?")) }, text = { Text(t("Deine Eingaben wurden noch nicht gespeichert.")) },
        confirmButton = {
            TextButton(onDiscard, discardTag?.let { Modifier.testTag(it) } ?: Modifier) { Text(t("Verwerfen")) }
            if (onSave != null) TextButton(onSave, Modifier.testTag("discard-save")) { Text(t("Speichern")) }
        }, dismissButton = { TextButton(onKeep) { Text(t("Weiter bearbeiten")) } })
}
@Composable internal fun CompletionEffect(completion: Long, token: String = processToken, onComplete: () -> Unit) {
    var consumed by rememberSaveable { mutableStateOf(token to completion) }
    LaunchedEffect(completion) {
        if (consumed.first != token) consumed = token to completion
        else if (completion != consumed.second) { consumed = token to completion; onComplete() }
    }
}
private val processToken = java.util.UUID.randomUUID().toString()
private data class CalendarFilter(val calendar: Long?, val category: Long?, val text: String, val scope: Int) : java.io.Serializable

internal fun beyond(events: List<Event>, exceptions: List<EventException>, near: List<Occurrence>, today: LocalDate, matches: (Event) -> Boolean): List<Occurrence> {
    val first = today.minusYears(1); val last = today.plusYears(1)
    val shown = near.map { it.event.id }.toSet(); val changes = exceptions.groupBy { it.eventId }
    return events.flatMap { event ->
        val own = changes[event.id].orEmpty()
        val moved = own.filter { it.replacement?.let(matches) == true }.flatMap { change ->
            val day = LocalDate.parse(change.replacement!!.start.take(10))
            EventEngine.occurrences(listOf(event), day.minusDays(1), day.plusDays(2), exceptions = own) { it === change.replacement }
        }
        if (event.id in shown || !matches(event)) return@flatMap moved
        val start = LocalDate.parse(event.start.take(10))
        val end = listOfNotNull(first, event.until?.let(LocalDate::parse), start.takeIf { event.repeat == Repeat.NONE }).min().plusDays(2)
        val past = EventEngine.occurrences(listOf(event), maxOf(start.minusDays(1), end.minusDays(3650)).coerceAtMost(end.minusDays(1)), end, exceptions = own, filterEvent = matches).lastOrNull()
        moved + listOfNotNull(past ?: maxOf(start, last).minusDays(1).let { EventEngine.occurrences(listOf(event), it, it.plusDays(3650), exceptions = own, maxOccurrences = 1, filterEvent = matches).firstOrNull() })
    }
}
internal fun searchOrder(occurrences: List<Occurrence>, now: Instant, cap: Int = 10000): List<Occurrence> {
    val (upcoming, past) = occurrences.distinctBy { it.key }.partition { it.end.toInstant() > now }
    return (upcoming.sortedBy { it.start.toInstant() } + past.sortedByDescending { it.start.toInstant() }).take(cap)
}
@Composable private fun settingsHint(): String? = when {
    de.luma.calendar.reminders.Notices.problems.isNotEmpty() -> texts()("Bitte prüfen")
    de.luma.calendar.Updater.infoOf(de.luma.calendar.Updater.state) != null -> texts()("Update")
    else -> null
}

@Composable
private fun SettingsIcon() {
    val t = texts()
    val hint = settingsHint()
    val problem = de.luma.calendar.reminders.Notices.problems.isNotEmpty()
    if (hint == null) Icon(Icons.Settings, t("Einstellungen"))
    else Box(Modifier.size(24.dp)) {
        Icon(Icons.Settings, t("Einstellungen") + " · " + hint)
        AttentionDot(problem, Modifier.align(Alignment.TopEnd).offset(x = 2.dp, y = (-2).dp).testTag(if (problem) "problem-badge" else "update-badge"), MaterialTheme.colorScheme.surface, 10.dp)
    }
}

internal fun weekendDays(locale: Locale): Set<DayOfWeek> = when {
    locale.language == "fa" -> setOf(DayOfWeek.FRIDAY)
    locale.language in setOf("he", "iw") -> setOf(DayOfWeek.FRIDAY, DayOfWeek.SATURDAY)
    locale.language == "ar" && locale.country !in setOf("MA", "TN", "LB") -> setOf(DayOfWeek.FRIDAY, DayOfWeek.SATURDAY)
    else -> setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)
}
internal fun futureStartAllowed(parent: Event, originalStart: String, value: Event): Boolean {
    val cutoff = LocalDateTime.parse(originalStart)
    return cutoff == LocalDateTime.parse(parent.start) || LocalDateTime.parse(value.start).toLocalDate() >= cutoff.toLocalDate()
}
internal fun quickTimes(date: LocalDate, time: java.time.LocalTime, zone: ZoneId = ZoneId.systemDefault(), end: java.time.LocalTime? = null, endDate: LocalDate? = null) = date.atTime(time).atZone(zone).toLocalDateTime().let { start ->
    start to (if (endDate != null && endDate > date) endDate.atTime(end ?: time) else if (end == null || end == time) start.plusHours(1) else date.atTime(end).let { if (end > time) it else it.plusDays(1) }).atZone(zone).toLocalDateTime().let { if (it > start) it else start.plusHours(1).atZone(zone).toLocalDateTime() } }
internal fun quickEvent(parsed: QuickAdd.Parsed, draft: Event): Event {
    val event = if (parsed.endDate != null && parsed.time == null) draft.copy(allDay = true, allDayReminderTime = "09:00", start = parsed.date.atStartOfDay().toString(), end = parsed.endDate.plusDays(1).atStartOfDay().toString())
        else if (parsed.time == null) draft else quickTimes(parsed.date, parsed.time, end = parsed.end, endDate = parsed.endDate).let { (start, end) -> draft.copy(start = start.toString(), end = end.toString()) }
    val rule = parsed.rule ?: return event.copy(title = parsed.title)
    return event.copy(title = parsed.title, repeat = rule.repeat, interval = rule.interval, repeatOn = rule.on, until = rule.until?.toString())
}
fun plannedEvent(title: String, start: LocalDateTime, minutes: Long, calendarId: Long, category: Category, zone: ZoneId = ZoneId.systemDefault()): Event = start.atZone(zone).let { at ->
    Event(title = title, start = at.toLocalDateTime().toString(), end = at.plusMinutes(minutes).toLocalDateTime().toString(), zone = zone.id, calendarId = calendarId, category = category)
}

fun newEvent(date: LocalDate, hour: Int = 9, calendarId: Long = 1, zone: ZoneId = ZoneId.systemDefault()): Event = date.atTime(hour, 0).atZone(zone).toLocalDateTime().let { start ->
    Event(calendarId = calendarId, title = "", start = start.toString(), end = start.plusHours(1).atZone(zone).toLocalDateTime().toString(), zone = zone.id)
}
fun move(date: LocalDate, view: CalendarView, step: Long, weekDays: Int = 7, today: LocalDate = LocalDate.now()): LocalDate = when (view) { CalendarView.MONTH -> date.plusMonths(step).let { if (YearMonth.from(it) == YearMonth.from(today)) today else it.withDayOfMonth(1) }; CalendarView.YEAR -> date.plusYears(step); CalendarView.WEEK -> if (weekDays == 3) date.plusDays(3 * step) else date.plusWeeks(step); CalendarView.DAY -> date.plusDays(step); CalendarView.AGENDA -> date.plusMonths(step).withDayOfMonth(1) }
fun onDay(o: Occurrence, date: LocalDate, zone: ZoneId = ZoneId.systemDefault()) = if (de.luma.calendar.model.ShiftEngine.isShift(o.event)) o.start.withZoneSameInstant(zone).toLocalDate().minusDays(de.luma.calendar.model.ShiftEngine.lag(o.event)) == date else overlapsDay(o, date, zone)
fun overlapsDay(o: Occurrence, date: LocalDate, zone: ZoneId = ZoneId.systemDefault()) = o.start.toInstant() < date.plusDays(1).atStartOfDay(zone).toInstant() && o.end.toInstant() > date.atStartOfDay(zone).toInstant()

private fun Modifier.fadeEnd(cut: () -> Boolean) = graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen).drawWithContent {
    drawContent()
    if (!cut()) return@drawWithContent
    val edge = 6.dp.toPx(); val left = size.width - edge
    drawRect(Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), startX = left, endX = left + edge), topLeft = androidx.compose.ui.geometry.Offset(left, 0f), size = androidx.compose.ui.geometry.Size(edge, size.height), blendMode = BlendMode.DstIn)
}

@Composable
private fun YearGrid(year: Int, data: YearData, settings: AppSettings, currentDay: LocalDate, plans: List<ShiftPlan>, onLarge: (Boolean) -> Unit, onDay: (LocalDate) -> Unit, onMonth: (LocalDate) -> Unit) {
    val t = texts()
    val locale = t.locale
    val counts = data.days
    val holidays = data.holidays; val breaks = data.breaks
    val shifts = remember(plans, year) { yearShifts(plans, year) }
    val weekend = remember(locale) { weekendDays(locale) }
    val weekdays = (0L..6L).map { LocalDate.of(2024, 1, if (settings.mondayFirst) 1 else 7).plusDays(it) }
    val density = LocalDensity.current
    val currentOnLarge by rememberUpdatedState(onLarge)
    BoxWithConstraints(Modifier.fillMaxSize().pointerInput(settings.pinchZoom) { if (settings.pinchZoom) pinchStep { currentOnLarge(it) } }) {
        val layout = yearLayout(maxWidth, maxHeight, settings.yearLarge)
        val cell = minOf(layout.cellWidth, layout.cellHeight)
        val number = with(density) { minOf(layout.cellWidth * .68f, layout.cellHeight * .64f).coerceIn(8.dp, 18.dp).toSp() }
        val small = with(density) { (minOf(layout.cellWidth, layout.cellHeight) * .55f).coerceIn(7.dp, 13.dp).toSp() }
        val title = with(density) { (if (settings.yearLarge) 17.dp else 14.dp).toSp() }
        val measurer = androidx.compose.ui.text.rememberTextMeasurer(0)
        val style = LocalTextStyle.current.copy(fontSize = number, lineHeight = number, letterSpacing = (-0.05).em)
        val numbers = remember(style, density, locale) { (1..31).map { measurer.measure(it.toString(), style, maxLines = 1, softWrap = false) } }
        val mirrored = androidx.compose.ui.platform.LocalLayoutDirection.current == LayoutDirection.Rtl
        val primary = MaterialTheme.colorScheme.primary; val onPrimary = MaterialTheme.colorScheme.onPrimary; val ink = MaterialTheme.colorScheme.onSurface
        val faint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .55f); val holidayFill = Color(Category.HOLIDAY.color).copy(alpha = .35f); val breakFill = Color(Category.HOLIDAY.color).copy(alpha = .15f)
        LazyVerticalGrid(GridCells.Fixed(layout.columns), Modifier.fillMaxSize().testTag("year-grid"), contentPadding = PaddingValues(start = YEAR_EDGE, end = YEAR_EDGE, top = 4.dp, bottom = if (layout.fill) 8.dp else 100.dp),
            horizontalArrangement = Arrangement.spacedBy(YEAR_GAP), verticalArrangement = Arrangement.spacedBy(YEAR_ROW_GAP)) {
            items(12) { index ->
                val month = YearMonth.of(year, index + 1)
                val first = month.atDay(1)
                val offset = weekOffset(first, settings.mondayFirst)
                val name = first.month.getDisplayName(java.time.format.TextStyle.FULL_STANDALONE, locale)
                val count = data.months[index]
                val weeks = if (layout.fill) 6 else (offset + month.lengthOfMonth() + 6) / 7
                Column(Modifier.padding(horizontal = YEAR_PAD)) {
                    Text(name, Modifier.fillMaxWidth().height(YEAR_TITLE).clip(RoundedCornerShape(8.dp)).clickable(onClickLabel = name) { onMonth(first) }.testTag("year-month-${index + 1}")
                        .semantics { contentDescription = "$name $year · " + t.plural("%1\$s Termine", count) }.padding(start = 2.dp).wrapContentHeight(Alignment.CenterVertically),
                        fontSize = title, lineHeight = title, fontWeight = FontWeight.Medium, color = if (YearMonth.from(currentDay) == month) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Row(Modifier.height(YEAR_WEEKDAYS)) { weekdays.forEach { Text(it.dayOfWeek.getDisplayName(java.time.format.TextStyle.NARROW, locale), Modifier.weight(1f), fontSize = small, lineHeight = small, textAlign = androidx.compose.ui.text.style.TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .7f)) } }
                    Layout({
                        for (day in 1..month.lengthOfMonth()) {
                            val date = month.atDay(day)
                            Box(Modifier.clip(CircleShape).clickable { onDay(date) }.testTag("year-day-$date").semantics {
                                contentDescription = listOfNotNull(date.pretty(locale), t("Heute").takeIf { date == currentDay }, t("Feiertag").takeIf { date in holidays }, t(if (date in data.school) "Schulferien" else "Feiertage & Ferien").takeIf { date in breaks }, t.plural("%1\$s Termine", counts[date] ?: 0).takeIf { (counts[date] ?: 0) > 0 }, t("Schicht").takeIf { shifts[date] != null }).joinToString(" · ")
                            })
                        }
                    }, Modifier.fillMaxWidth().height(layout.cellHeight * weeks).drawBehind {
                        val wide = size.width / 7; val high = size.height / weeks; val round = cell.toPx() * .94f
                        for (day in 1..month.lengthOfMonth()) {
                            val date = month.atDay(day); val place = day + offset - 1; val n = counts[date] ?: 0
                            val left = wide * (if (mirrored) 6 - place % 7 else place % 7); val top = high * (place / 7)
                            val fill = when { date == currentDay -> primary; date in holidays -> holidayFill; n >= 4 -> primary.copy(alpha = .5f); n >= 2 -> primary.copy(alpha = .32f); n == 1 -> primary.copy(alpha = .17f); date in breaks -> breakFill; else -> Color.Transparent }
                            if (fill != Color.Transparent) drawCircle(fill, round / 2, Offset(left + wide / 2, top + high / 2))
                            val text = numbers[day - 1]
                            drawText(text, if (date == currentDay) onPrimary else if (settings.highlightWeekends && date.dayOfWeek in weekend) faint else ink, Offset(left + (wide - text.size.width) / 2, top + (high - text.size.height) / 2))
                            shifts[date]?.let { val bar = Size(wide * .62f, (if (cell >= 20.dp) 3.dp else 2.dp).toPx()); drawRoundRect(Color(it), Offset(left + (wide - bar.width) / 2, top + high - bar.height), bar, CornerRadius(2.dp.toPx())) }
                        }
                    }) { days, constraints ->
                        val wide = constraints.maxWidth / 7f; val high = constraints.maxHeight / weeks.toFloat(); val round = (cell.toPx() * .94f).roundToInt()
                        val placed = days.map { it.measure(Constraints.fixed(round, round)) }
                        layout(constraints.maxWidth, constraints.maxHeight) {
                            placed.forEachIndexed { index, item -> val place = index + offset; item.placeRelative((wide * (place % 7) + (wide - round) / 2).roundToInt(), (high * (place / 7) + (high - round) / 2).roundToInt()) }
                        }
                    }
                }
            }
        }
    }
}

private val YEAR_EDGE = 4.dp
private val YEAR_GAP = 4.dp
private val YEAR_ROW_GAP = 8.dp
private val YEAR_PAD = 1.dp
private val YEAR_TITLE = 22.dp
private val YEAR_WEEKDAYS = 12.dp

internal data class YearLayout(val columns: Int, val cellWidth: Dp, val cellHeight: Dp, val fill: Boolean)

internal fun yearLayout(width: Dp, height: Dp, large: Boolean): YearLayout {
    fun cellWidth(columns: Int) = ((width - YEAR_EDGE * 2 - YEAR_GAP * (columns - 1)) / columns - YEAR_PAD * 2) / 7
    if (large) {
        val columns = ((width - YEAR_EDGE * 2) / 170.dp).toInt().coerceIn(1, 4)
        return YearLayout(columns, cellWidth(columns), cellWidth(columns) * .9f, false)
    }
    val best = listOf(2, 3, 4, 6).map { columns ->
        val rows = (12 + columns - 1) / columns
        val w = cellWidth(columns)
        val h = (((height - 12.dp - YEAR_ROW_GAP * (rows - 1)) / rows) - YEAR_TITLE - YEAR_WEEKDAYS) / 6
        Triple(columns, w, minOf(h, w * 1.5f))
    }.maxBy { (_, w, h) -> minOf(w, h) }
    return if (minOf(best.second, best.third) >= 13.dp) YearLayout(best.first, best.second, best.third, true)
    else YearLayout(3, cellWidth(3), cellWidth(3), false)
}

private suspend fun PointerInputScope.pinchStep(onLarge: (Boolean) -> Unit) {
    var total = 1f
    var done = false
    pinch({ total = 1f; done = false }) { zoom -> total *= zoom; if (!done && (total > 1.25f || total < .8f)) { done = true; onLarge(total > 1f) } }
}

internal fun dayCounts(events: List<Occurrence>, year: Int, zone: ZoneId): Map<LocalDate, Int> = HashMap<LocalDate, Int>().also { map ->
    val first = LocalDate.of(year, 1, 1); val last = LocalDate.of(year, 12, 31)
    events.forEach { o -> val (a, b) = daySpan(o, zone); var day = maxOf(a, first); while (day <= minOf(b, last)) { map.merge(day, 1, Int::plus); day = day.plusDays(1) } }
}

internal fun yearShifts(plans: List<ShiftPlan>, year: Int): Map<LocalDate, Long> = HashMap<LocalDate, Long>().also { map ->
    val first = LocalDate.of(year, 1, 1)
    ShiftEngine.own(plans).forEach { plan -> runCatching { plan.days(first, first.plusYears(1)) }.getOrDefault(emptyList()).forEach { d -> d.type?.takeIf { it.shown && !it.off }?.let { map.putIfAbsent(d.date, it.color) } } }
}

internal fun busyDays(events: List<Occurrence>, year: Int, zone: ZoneId): Set<LocalDate> = dayCounts(events, year, zone).keys

internal fun daySpan(o: Occurrence, zone: ZoneId) = o.start.withZoneSameInstant(zone).toLocalDate() to o.end.withZoneSameInstant(zone).minusNanos(1).toLocalDate()

@Composable
internal fun MonthGrid(selected: LocalDate, start: LocalDate, events: List<Occurrence>, settings: AppSettings, currentDay: LocalDate, plans: List<ShiftPlan>, onSelect: (LocalDate) -> Unit, onOpen: (LocalDate) -> Unit, fill: Dp = Dp.Unspecified, onCreate: (LocalDate) -> Unit) {
    val haptic = LocalHapticFeedback.current
    val t = texts()
    val locale = t.locale
    val calendars = LocalCalendars.current
    val categories = LocalCategories.current
    val categoryColors = remember(categories) { categories.associate { it.id to it.color } }
    val weekendSet = remember(locale) { weekendDays(locale) }
    fun paint(event: Event) = categoryColors[event.categoryId] ?: event.calendarColor(calendars)
    val zone = rememberZone()
    fun act(gesture: DayGesture, day: LocalDate) = when (gesture) { DayGesture.SELECT -> onSelect(day); DayGesture.OPEN -> onOpen(day); DayGesture.CREATE -> onCreate(day); DayGesture.NONE -> Unit }
    fun gestureLabel(gesture: DayGesture) = when (gesture) { DayGesture.OPEN -> t("Tagesansicht öffnen"); DayGesture.CREATE -> t("Termin hinzufügen"); else -> null }
    val spans = remember(events, zone) { events.associate { it.key to daySpan(it, zone) } }
    val partner = rememberPartnerDraw(remember(plans, start) { ShiftPartner.view(plans, start, start.plusDays(42)) })
    val byDay = remember(events, start, zone) {
        val last = start.plusDays(41)
        val found = HashMap<LocalDate, MutableList<Occurrence>>()
        events.forEach { o ->
            val (from, to) = spans.getValue(o.key)
            val room = if (ShiftEngine.isShift(o.event)) 1L else 0L
            var day = maxOf(from.minusDays(room), start); val end = minOf(maxOf(to.plusDays(room), o.end.withZoneSameInstant(zone).toLocalDate()), last)
            while (day <= end) { if (onDay(o, day, zone)) found.getOrPut(day) { mutableListOf() } += o; day = day.plusDays(1) }
        }
        (0L..41L).associate { offset -> val day = start.plusDays(offset); day to found[day].orEmpty().sortedByDescending { spans.getValue(it.key).let { (a, b) -> b > a } } }
    }
    val days = (0L..6L).map { LocalDate.of(2024, 1, if (settings.mondayFirst) 1 else 7).plusDays(it).dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, locale) }
    val light = lightTheme()
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        Row(Modifier.padding(bottom = 4.dp)) {
            if (settings.weekNumbers) Text(t("KW"), Modifier.width(22.dp), fontSize = 10.sp, letterSpacing = 0.sp, maxLines = 1, softWrap = false, color = MaterialTheme.colorScheme.onSurfaceVariant)
            days.forEach { Text(it, Modifier.weight(1f).wrapContentWidth(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        val rows = ((YearMonth.from(selected).lengthOfMonth() + java.time.temporal.ChronoUnit.DAYS.between(start, selected.withDayOfMonth(1)) + 6) / 7).toInt()
        val rowHeight = if (fill.isSpecified) ((fill - 22.dp) / rows).coerceAtLeast(48.dp) else Dp.Unspecified
        val entryHeight = with(LocalDensity.current) { 13.sp.toDp() } + 2.dp
        val coded = settings.shiftStyle == ShiftStyle.CODE && remember(byDay, start, rows) { byDay.any { (day, all) -> day < start.plusDays(rows * 7L) && all.any { ShiftEngine.isShift(it.event) } } }
        val codeLine = with(LocalDensity.current) { 10.sp.toDp() }
        val codeHeight = if (coded && (!rowHeight.isSpecified || rowHeight >= 39.dp + codeLine + entryHeight)) codeLine else 0.dp
        val limit = if (!rowHeight.isSpecified) settings.monthEntries else ((rowHeight - 39.dp - codeHeight) / entryHeight).toInt().coerceIn(0, maxOf(settings.monthEntries, 6))
        val scheme = MaterialTheme.colorScheme
        val numberWidth = if (settings.weekNumbers) 22.dp else 0.dp
        repeat(rows) { row -> Box {
            val dates = (0L..6L).map { start.plusDays(row * 7L + it) }
            val shown = remember(byDay, start, row, settings.shiftStyle) { dates.map { day -> byDay[day].orEmpty().let { all -> if (settings.shiftStyle == ShiftStyle.CHIP) all.sortedByDescending { ShiftEngine.isShift(it.event) } else all.filterNot { ShiftEngine.isShift(it.event) } } } }
            val bars = remember(shown, limit, settings.monthStyle) { if (settings.monthStyle == MonthStyle.DETAILED && limit > 0) planBars(shown, limit, { ShiftEngine.isShift(it.event) }, counted = false) else emptyList() }
            fun outside(day: LocalDate) = day.month != selected.month
            fun chipColor(event: Event, outside: Boolean, tile: Color) = Color(paint(event)).copy(alpha = if (outside) .26f else .9f).compositeOver(tile)
            fun title(o: Occurrence, day: LocalDate) = (if (settings.monthTimes && !o.event.allDay && day == spans.getValue(o.key).first) o.start.withZoneSameInstant(zone).format(Formats.time(t.context, locale)) + " " else "") + o.title
            @Composable fun Entry(text: String, color: Color, outside: Boolean, modifier: Modifier) {
                var cut by remember { mutableStateOf(false) }
                val rtl = android.text.TextDirectionHeuristics.FIRSTSTRONG_LTR.isRtl(text, 0, text.length)
                val ink = LocalTextInks.current.on(TextArea.ENTRIES, color.toArgb())?.let(::Color)
                Text(text, modifier.height(entryHeight).padding(top = 2.dp).background(color, RoundedCornerShape(4.dp)).padding(horizontal = 3.dp).fadeEnd { cut }, maxLines = 1, softWrap = false, overflow = if (rtl) TextOverflow.Ellipsis else TextOverflow.Clip, onTextLayout = { cut = !rtl && it.didOverflowWidth },
                    fontSize = 9.5.sp, lineHeight = 13.sp, fontWeight = FontWeight.Medium, color = if (outside) (ink ?: scheme.onSurfaceVariant).copy(alpha = .7f) else ink ?: Color(textOnAccent(color.toArgb())))
            }
            Row(if (rowHeight.isSpecified) Modifier else Modifier.height(IntrinsicSize.Max), verticalAlignment = Alignment.Top) {
            if (settings.weekNumbers) Text(start.plusDays(row * 7L + if (settings.mondayFirst) 0 else 1).get(WeekFields.ISO.weekOfWeekBasedYear()).toString(), Modifier.width(numberWidth).padding(top = 12.dp + codeHeight), fontSize = 10.sp, color = scheme.onSurfaceVariant.copy(alpha = .7f))
            dates.forEachIndexed { col, day ->
                val active = day == selected
                val today = day == currentDay
                val shift = byDay[day].orEmpty().firstOrNull { ShiftEngine.isShift(it.event) }
                val values = shown[col]
                val shiftColor = shift?.let { Color(it.event.calendarColor(calendars)) }
                val holidayCount = values.count { it.event.publicHoliday }
                val detailed = settings.monthStyle == MonthStyle.DETAILED && (limit > 0 || values.isEmpty())
                val own = bars.filter { col - it.from in 0 until it.days }
                val plan = if (detailed) planEntries(values.filter { value -> own.none { it.value == value } }, own.mapTo(hashSetOf()) { it.lane }, limit) else emptyList()
                val hidden = if (settings.eventCounts) values.size - own.size - plan.count { it != null } else 0
                val weekend = day.dayOfWeek in weekendSet
                val outside = outside(day)
                val base = if (light && !outside) scheme.surfaceContainer else scheme.background
                val tileColor = when {
                    active -> scheme.primaryContainer
                    shiftColor != null && settings.shiftStyle == ShiftStyle.TINT -> shiftColor.copy(alpha = if (outside) .08f else .26f)
                    outside -> Color.Transparent
                    holidayCount > 0 && settings.highlightHolidays -> Color(Category.HOLIDAY.color).copy(alpha = .14f)
                    weekend && settings.highlightWeekends -> if (light) lerp(scheme.background, base, .4f) else scheme.surfaceContainerLow
                    else -> Color.Transparent
                }
                val tile = tileColor.compositeOver(base)
                val dayInk = textInk(TextArea.DAYS, tile)
                val quiet = if (outside) scheme.onSurfaceVariant.copy(alpha = .5f) else scheme.onSurfaceVariant
                Column(Modifier.weight(1f).then(if (rowHeight.isSpecified) Modifier.height(rowHeight) else Modifier.fillMaxHeight().heightIn(min = if (settings.monthStyle == MonthStyle.DETAILED && limit > 0) 76.dp + 15.dp * (settings.monthEntries - 2) else 56.dp)).padding(1.5.dp)
                    .then(if (light) Modifier.dayTile(tile, if (active) scheme.primary else if (outside) Color.Transparent else scheme.outlineVariant, if (active) 1.5.dp else 1.dp, 10.dp) else Modifier.background(tileColor, RoundedCornerShape(12.dp))).partnerMark(partner, day, outside)
                    .testTag("calendar-day-$day").semantics { contentDescription = day.pretty(locale) + (shift?.let { " · " + it.event.title }.orEmpty()) + (partner?.view?.get(day)?.let { " · " + partnerText(t, partner.view, it) }.orEmpty()) + " · " + t.plural("%1\$s Termine", values.size) + " · " + t.plural("%1\$s Feiertage", holidayCount); this.selected = active }
                    .combinedClickable(onClickLabel = gestureLabel(settings.dayTap) ?: day.pretty(locale), onLongClickLabel = gestureLabel(settings.dayLongPress),
                        onLongClick = if (settings.dayLongPress == DayGesture.NONE) null else ({ haptic.performHapticFeedback(HapticFeedbackType.LongPress); act(settings.dayLongPress, day) }),
                        onDoubleClick = if (settings.dayDoubleTap == DayGesture.NONE) null else ({ act(settings.dayDoubleTap, day) })) { act(settings.dayTap, day) }.padding(horizontal = 2.dp, vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    @Composable fun Code(modifier: Modifier) {
                        val codeFill = shiftColor?.copy(alpha = if (outside) .26f else 1f)?.compositeOver(tile)
                        if (shift != null && codeFill != null) Text(de.luma.calendar.widget.CalendarWidgets.shiftCode(shift.event, plans), modifier.background(codeFill, RoundedCornerShape(4.dp)).padding(horizontal = 3.dp).testTag("shift-code-$day"),
                            fontSize = 8.sp, lineHeight = 10.sp, fontWeight = FontWeight.Bold, color = if (outside) scheme.onSurfaceVariant.copy(alpha = .7f) else Color(textOnAccent(codeFill.toArgb())), maxLines = 1)
                    }
                    if (codeHeight > 0.dp) Box(Modifier.fillMaxWidth().height(codeHeight)) { Code(Modifier.align(Alignment.TopEnd)) }
                    val beside = coded && codeHeight == 0.dp
                    Box(Modifier.fillMaxWidth().height(28.dp)) {
                        if (beside) Code(Modifier.align(Alignment.TopEnd).padding(start = 28.dp))
                        Box(Modifier.align(if (beside) Alignment.CenterStart else Alignment.Center).size(28.dp).background(if (today) scheme.primary else Color.Transparent, CircleShape), contentAlignment = Alignment.Center) {
                            Text(day.dayOfMonth.toString(), style = MaterialTheme.typography.labelLarge, fontWeight = if (today || active) FontWeight.Bold else if (outside) FontWeight.Normal else FontWeight.Medium,
                                color = when { today -> scheme.onPrimary; outside -> dayInk?.copy(alpha = .5f) ?: quiet; dayInk != null -> dayInk; active -> scheme.onPrimaryContainer; weekend -> scheme.onSurfaceVariant; else -> scheme.onSurface })
                        }
                        if (rowHeight.isSpecified && detailed && hidden > 0) Text("+$hidden", Modifier.align(if (beside) Alignment.BottomEnd else Alignment.TopEnd), fontSize = 9.sp, lineHeight = 11.sp, color = quiet)
                    }
                    if (detailed) {
                        plan.forEach { o -> if (o == null) Spacer(Modifier.height(entryHeight)) else Entry(title(o, day), chipColor(o.event, outside, tile), outside, Modifier.fillMaxWidth()) }
                        if (!rowHeight.isSpecified && hidden > 0) Text("+$hidden", Modifier.padding(top = 1.dp), fontSize = 9.sp, lineHeight = 11.sp, color = quiet)
                    } else {
                        Row(Modifier.height(10.dp).padding(top = 4.dp).testTag("day-dots-$day"), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            values.map { paint(it.event) }.distinct().take(3).forEach { color -> Box(Modifier.size(width = 10.dp, height = 4.dp).background(Color(color).copy(alpha = if (outside) .35f else 1f), CircleShape)) }
                        }
                        if (values.size > 3 && settings.eventCounts) Text("+${values.size - 3}", fontSize = 9.sp, lineHeight = 11.sp, color = quiet)
                    }
                }
            }
            }
            val parts = bars.flatMap { bar -> bar.split { outside(dates[it]) } }
            if (parts.isNotEmpty()) Layout({
                parts.forEach { part ->
                    val day = dates[part.from]; val outside = outside(day)
                    val base = if (light && !outside) scheme.surfaceContainer else scheme.background
                    Entry(if (part.titled || !outside) title(part.value, day) else "", chipColor(part.value.event, outside, base), outside, Modifier.testTag("month-bar-$day").semantics { hideFromAccessibility() })
                }
            }, Modifier.matchParentSize().padding(start = numberWidth)) { items, constraints ->
                val cell = constraints.maxWidth / 7f; val edge = 3.5.dp.toPx(); val line = entryHeight.roundToPx(); val top = 1.5.dp.roundToPx() + 4.dp.roundToPx() + codeHeight.roundToPx() + 28.dp.roundToPx()
                val placed = items.mapIndexed { index, item -> item.measure(Constraints.fixedWidth((cell * parts[index].days - edge * 2).roundToInt().coerceAtLeast(0))) }
                layout(constraints.maxWidth, constraints.maxHeight) { placed.forEachIndexed { index, item -> item.placeRelative((cell * parts[index].from + edge).roundToInt(), top + line * parts[index].lane) } }
            }
        } }
    }
}

@Composable
fun EventCard(occurrence: Occurrence, onClick: () -> Unit) {
    val t = texts()
    val tint = Color(occurrence.event.presentationColor())
    val now by produceState(Instant.now(), occurrence.key) { while (true) { kotlinx.coroutines.delay(60000); value = Instant.now() } }
    val ongoing = !occurrence.event.allDay && now >= occurrence.start.toInstant() && now < occurrence.end.toInstant()
    val holiday = occurrence.event.category == Category.HOLIDAY
    val fill = if (ongoing || holiday) tint.copy(alpha = .16f).compositeOver(MaterialTheme.colorScheme.surface) else MaterialTheme.colorScheme.surfaceContainerLow
    val ink = textInk(TextArea.LISTS, fill)
    val selection = LocalEventSelection.current
    val marked = selection != null && occurrence.key in selection.keys
    val touch = if (selection == null) Modifier.clickable(onClick = onClick) else Modifier.selectOnHold(selection.keys, occurrence.key, selection.allows(occurrence), onClick).chosen(marked)
    Surface(Modifier.fillMaxWidth().alpha(if (LocalDimPast.current && now >= occurrence.end.toInstant()) .5f else 1f).padding(vertical = 3.dp).testTag("occurrence-${occurrence.key}").clip(RoundedCornerShape(16.dp)).then(touch), shape = RoundedCornerShape(16.dp),
        color = fill, border = if (marked) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else if (ongoing) BorderStroke(1.5.dp, tint.copy(alpha = .9f)) else cardBorder()) {
        Row(Modifier.height(IntrinsicSize.Min).padding(start = 10.dp, end = 12.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(4.dp).fillMaxHeight().background(tint, CircleShape))
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(occurrence.title, style = MaterialTheme.typography.titleSmall, color = ink ?: MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(listOf(occurrence.timeLabel(t), occurrence.event.location).filter { it.isNotBlank() }.joinToString(" · "), color = ink?.copy(alpha = .85f) ?: MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                val tags = listOfNotNull(t("Jetzt").takeIf { ongoing }, t(occurrence.event.holidayLabel).takeIf { holiday }, LocalCategories.current.firstOrNull { it.id == occurrence.event.categoryId }?.name)
                if (tags.isNotEmpty()) Text(tags.joinToString(" · "), Modifier.padding(top = 2.dp), color = if (ongoing) MaterialTheme.colorScheme.primary else Color(readableAccent(tint.toArgb(), fill.toArgb())), style = MaterialTheme.typography.labelSmall)
            }
            if (occurrence.originalStart != null) Icon(Icons.Repeat, t(if (occurrence.changed) "Einzeländerung einer Serie" else "Serientermin"), Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            if (selection?.keys?.active == true && selection.allows(occurrence)) Icon(if (marked) Icons.Check else Icons.Circle, null, Modifier.padding(start = 8.dp).size(20.dp), tint = if (marked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

internal fun listLoad(events: List<Event>) = events.sumOf { when (it.repeat) { Repeat.DAILY -> 365; Repeat.WEEKLY -> 52; Repeat.MONTHLY -> 12; else -> 1 }.toInt() }
internal fun countedInYear(events: List<Occurrence>) = events.filter { !ShiftEngine.isShift(it.event) && it.event.category != Category.HOLIDAY }
internal class YearData(val occurrences: Int, val days: Map<LocalDate, Int>, val months: IntArray, val holidays: Set<LocalDate>, val breaks: Set<LocalDate> = emptySet(), val school: Set<LocalDate> = emptySet())
internal fun yearData(events: List<Occurrence>, year: Int, zone: ZoneId, holidays: Boolean): YearData {
    val counted = countedInYear(events)
    val months = IntArray(12)
    counted.forEach { o -> val (a, b) = daySpan(o, zone); if (a.year <= year && b.year >= year) for (m in (if (a.year < year) 1 else a.monthValue)..(if (b.year > year) 12 else b.monthValue)) months[m - 1]++ }
    val (public, breaks) = (if (holidays) events.filter { it.event.category == Category.HOLIDAY } else emptyList()).partition { it.event.publicHoliday }
    return YearData(events.size, dayCounts(counted, year, zone), months, busyDays(public, year, zone), busyDays(breaks, year, zone), busyDays(breaks.filter { it.event.schoolBreak }, year, zone))
}
internal fun agendaSections(events: List<Occurrence>, zone: ZoneId): List<Pair<YearMonth, List<Pair<LocalDate, List<Occurrence>>>>> {
    val days = mutableListOf<Pair<LocalDate, MutableList<Occurrence>>>()
    events.forEach { occurrence -> val date = occurrence.start.withZoneSameInstant(zone).toLocalDate(); if (days.lastOrNull()?.first == date) days.last().second += occurrence else days += date to mutableListOf(occurrence) }
    val months = mutableListOf<Pair<YearMonth, MutableList<Pair<LocalDate, List<Occurrence>>>>>()
    days.forEach { day -> val month = YearMonth.from(day.first); if (months.lastOrNull()?.first == month) months.last().second += day else months += month to mutableListOf<Pair<LocalDate, List<Occurrence>>>(day) }
    return months
}
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AgendaList(events: List<Occurrence>, today: LocalDate, onOpen: (Occurrence) -> Unit, onAdd: () -> Unit) {
    val t = texts()
    val locale = t.locale
    val zone = rememberZone()
    val sections = remember(events, zone) { agendaSections(events, zone) }
    if (events.isEmpty()) EmptyAgenda(onAdd) else LazyColumn(contentPadding = PaddingValues(start = 12.dp, end = 20.dp, bottom = 100.dp)) {
        val seen = mutableMapOf<LocalDate, Int>()
        sections.forEachIndexed { run, (month, days) ->
        stickyHeader(key = "month-$month-$run") {
            Text(month.atDay(1).format(Formats.monthTitle(locale)), Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).padding(start = 12.dp, top = 10.dp, bottom = 4.dp), style = MaterialTheme.typography.titleSmall, color = textInk(TextArea.HEADER, MaterialTheme.colorScheme.background) ?: MaterialTheme.colorScheme.primary)
        }
        days.forEach { (date, items) ->
            item(key = "day-$date-${seen.merge(date, 1, Int::plus)}") {
                Row(Modifier.fillMaxWidth().padding(top = 10.dp)) {
                    val isToday = date == today
                    LimitText(1.2f) { Column(Modifier.width(52.dp).padding(top = 6.dp).semantics(mergeDescendants = true) { contentDescription = date.pretty(locale) }, horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(when (date) { today -> t("Heute"); today.plusDays(1) -> t("Morgen"); else -> date.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, locale) }, style = MaterialTheme.typography.labelSmall, color = if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false,
                            modifier = Modifier.testTag("agenda-day-$date"), autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(7.sp, MaterialTheme.typography.labelSmall.fontSize, .5.sp))
                        Box(Modifier.size(36.dp).background(if (isToday) MaterialTheme.colorScheme.primary else Color.Transparent, CircleShape), contentAlignment = Alignment.Center) {
                            Text(date.dayOfMonth.toString(), style = MaterialTheme.typography.titleLarge, color = if (isToday) MaterialTheme.colorScheme.onPrimary else textInk(TextArea.DAYS, MaterialTheme.colorScheme.background) ?: MaterialTheme.colorScheme.onSurface)
                        }
                    } }
                    Column(Modifier.weight(1f)) { items.forEach { occurrence -> EventCard(occurrence) { onOpen(occurrence) } } }
                }
            }
        }
        }
    }
}

@Composable
private fun EmptyAgenda(onAdd: () -> Unit) {
    val t = texts()
    val locale = t.locale
    Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Calendar, null, Modifier.size(34.dp), tint = MaterialTheme.colorScheme.primary)
        Text(t("Platz für deine Pläne."), Modifier.padding(top = 12.dp), fontWeight = FontWeight.SemiBold)
        Text(t("Hier ist noch kein Termin eingetragen."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onAdd) { Text(t("Termin hinzufügen")) }
    }
}

@Composable
internal fun DayTimeline(date: LocalDate, events: List<Occurrence>, currentDay: LocalDate, onOpen: (Occurrence) -> Unit, onAdd: (Int) -> Unit, startHour: Int = 8, plans: List<ShiftPlan> = emptyList()) {
    val t = texts()
    val locale = t.locale
    val initialHour = if (date == currentDay) maxOf(0, LocalTime.now().hour - 1) else startHour
    val firstItem = initialHour + if (events.any { it.event.allDay || ShiftEngine.isShift(it.event) && onDay(it, date) }) 1 else 0
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = firstItem)
    var scrolledFor by rememberSaveable { mutableStateOf("$date|$currentDay") }
    LaunchedEffect(date, currentDay) { if (scrolledFor != "$date|$currentDay") { scrolledFor = "$date|$currentDay"; listState.scrollToItem(firstItem) } }
    val partner = remember(plans, date) { ShiftPartner.view(plans, date, date.plusDays(1)) }
    Column {
    PartnerDayLine(partner, date, Modifier.padding(horizontal = 20.dp))
    LazyColumn(Modifier.weight(1f), state = listState, contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 100.dp)) {
        val allDay = events.filter { it.event.allDay || ShiftEngine.isShift(it.event) && onDay(it, date) }
        if (allDay.isNotEmpty()) item { Text(t("GANZTÄGIG"), style = MaterialTheme.typography.labelSmall); allDay.forEach { EventCard(it) { onOpen(it) } } }
        items((0..23).toList(), key = { it }) { hour ->
            Row(Modifier.fillMaxWidth().heightIn(min = 64.dp), verticalAlignment = Alignment.Top) {
                LimitText(1.2f) { Text(LocalTime.of(hour, 0).format(Formats.hour(t.context, t.locale)), Modifier.width(52.dp).padding(top = 16.dp), maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                Column(Modifier.weight(1f)) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    val atHour = events.filter { !it.event.allDay && !ShiftEngine.isShift(it.event) && maxOf(it.start.toInstant(), date.atStartOfDay(ZoneId.systemDefault()).toInstant()).atZone(ZoneId.systemDefault()).hour == hour }
                    if (atHour.isEmpty()) Box(Modifier.fillMaxWidth().height(62.dp).clickable(onClickLabel = t("Termin am %1\$s hinzufügen", date.pretty(t.locale) + ", " + LocalTime.of(hour, 0).format(Formats.time(t.context, t.locale)))) { onAdd(hour) })
                    atHour.forEach { EventCard(it) { onOpen(it) } }
                }
            }
        }
    }
    }
}

internal fun weekOffset(date: LocalDate, mondayFirst: Boolean) = Math.floorMod(date.dayOfWeek.value - (if (mondayFirst) 1 else 7), 7)
internal fun weekStart(date: LocalDate, mondayFirst: Boolean): LocalDate = date.minusDays(weekOffset(date, mondayFirst).toLong())
internal fun weekViewStart(date: LocalDate, count: Int, mondayFirst: Boolean): LocalDate = when (count) {
    3 -> date
    5 -> date.with(java.time.temporal.TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    else -> weekStart(date, mondayFirst)
}

@Composable private fun CapNotice(size: Int) {
    if (size >= 10000) Text(texts()("Es werden höchstens 10.000 Vorkommen gezeigt. Bitte Kalender filtern oder den Zeitraum verkleinern."), Modifier.padding(horizontal = 20.dp, vertical = 4.dp), style = MaterialTheme.typography.bodySmall)
}

internal fun calendarFilterGone(active: Long?, calendars: List<UserCalendar>, hasShifts: Boolean, hasHolidays: Boolean = true) = when (active) {
    null -> false
    0L -> !hasHolidays
    ShiftEngine.CALENDAR_BASE -> !hasShifts
    else -> calendars.none { it.id == active }
}

internal fun targeted(events: List<Event>, date: LocalDate, key: String?, exceptions: List<EventException>, zone: ZoneId = ZoneId.systemDefault()): Occurrence? {
    fun between(first: LocalDate, last: LocalDate) = EventEngine.occurrences(events, first, last, zone, exceptions)
    if (key == null) return between(date, date.plusDays(1)).firstOrNull()
    return between(date.minusDays(1), date.plusDays(2)).firstOrNull { it.key == key } ?: between(date, date.plusDays(1)).firstOrNull { it.event.allDay && it.event.repeat == Repeat.NONE && it.originalStart == null && it.start.toLocalDate() == date }
}

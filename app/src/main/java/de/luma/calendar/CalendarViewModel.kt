package de.luma.calendar

import de.luma.calendar.data.openWritable
import de.luma.calendar.data.saving
import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import de.luma.calendar.data.*
import de.luma.calendar.i18n.*
import de.luma.calendar.model.*
import de.luma.calendar.integrations.*
import de.luma.calendar.reminders.ReminderScheduler
import de.luma.calendar.widget.CalendarWidgets
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.time.LocalDate

fun CalendarState.defaultCalendarId(): Long = calendars.firstOrNull { it.id == settings.defaultCalendarId }?.id ?: calendars.firstOrNull()?.id ?: 1
data class CalendarState(
    val categories: List<EventCategory> = emptyList(),
    val events: List<Event> = emptyList(),
    val templates: List<EventTemplate> = emptyList(),
    val tasks: List<CalendarTask> = emptyList(),
    val notes: List<CalendarNote> = emptyList(),
    val noteCompletion: Long = 0,
    val noteError: String? = null,
    val calendars: List<UserCalendar> = emptyList(),
    val exceptions: List<EventException> = emptyList(),
    val calendarCompletion: Long = 0,
    val calendarError: String? = null,
    val school: de.luma.calendar.integrations.SchoolSnapshot = de.luma.calendar.integrations.SchoolSnapshot(),
    val schoolLoad: de.luma.calendar.integrations.SchoolLoad = de.luma.calendar.integrations.SchoolLoad(),
    val holidays: HolidaySnapshot = HolidaySnapshot(),
    val holidayLoad: de.luma.calendar.integrations.SchoolLoad = de.luma.calendar.integrations.SchoolLoad(),
    val holidaysLoaded: Boolean = false,
    val settings: AppSettings = AppSettings(),
    val loading: Boolean = true,
    val busy: Boolean = false,
    val saving: Boolean = false,
    val error: String? = null,
    val eventError: String? = null,
    val deviceCalendars: List<de.luma.calendar.integrations.DeviceCalendar>? = null,
    val providerEditor: de.luma.calendar.integrations.ProviderEdit? = null,
    val needsWritePermission: Boolean = false,
    val pendingTasks: List<de.luma.calendar.integrations.TaskPreview>? = null,
    val sharedFile: Uri? = null,
    val pendingArchive: de.luma.calendar.data.AttachmentArchive.Read? = null,
    val attachments: List<EventAttachment> = emptyList(),
    val travel: List<TravelPlan> = emptyList(),
    val connectDeviceCalendar: Boolean = false,
    val deviceSources: DeviceSourceSnapshot = DeviceSourceSnapshot(),
    val sourcesLoading: Boolean = true,
    val pendingImport: CalendarBackup? = null,
    val unlockBackup: Boolean = false,
    val unlockError: String? = null,
    val editCompletion: Long = 0,
    val savedWithReminder: Boolean = false,
    val categoryCompletion: Long = 0,
    val shiftCompletion: Long = 0,
    val taskCompletion: Long = 0,
    val formError: String? = null,
    val shifts: List<ShiftPlan> = emptyList(),
    val shiftTemplates: List<ShiftPlan> = emptyList(),
)
internal fun shiftPlansAfterSave(current: List<ShiftPlan>, plan: ShiftPlan, initial: ShiftPlan?, new: Boolean) =
    ShiftPartner.saved(current, if (new) plan.copy(id = (current.maxOfOrNull { it.id } ?: 0) + 1) else plan.mergedDays(initial, current.firstOrNull { it.id == plan.id }))
@androidx.compose.runtime.Composable internal fun CalendarState.arranged(): CalendarState {
    val templates = androidx.compose.runtime.remember(templates, settings.templateOrder) { arranged(templates, settings.templateOrder) { it.id } }
    val categories = androidx.compose.runtime.remember(categories, settings.categoryOrder) { arranged(categories, settings.categoryOrder) { it.id } }
    return if (templates === this.templates && categories === this.categories) this else copy(templates = templates, categories = categories)
}
internal fun shiftPlansRestored(current: List<ShiftPlan>, plan: ShiftPlan, index: Int): List<ShiftPlan> {
    val free = if (current.none { it.id == plan.id }) plan else plan.copy(id = current.maxOf { it.id } + 1)
    return current.toMutableList().apply { add(index.coerceAtMost(size), if (plan.partner && current.any { it.partner && it.enabled }) free.copy(enabled = false) else free) }
}
class ShiftDraft(val initial: ShiftPlan, val new: Boolean = false) { val plan = androidx.compose.runtime.mutableStateOf(initial) }
class CalendarViewModel(application: Application) : AndroidViewModel(application) {
    private val database = CalendarDatabase.get(application)
    private val calendarRepository = CalendarRepository(database)
    private val eventRepository = EventRepository(database)
    private var providerRequest: Triple<de.luma.calendar.integrations.DeviceCalendar, Long?, Boolean>? = null
    private val schoolStore = de.luma.calendar.integrations.SchoolHolidays(application)
    private val holidayStore = HolidayStore(application)
    private val settingsStore = SettingsStore(application)
    private val shiftStore = ShiftStore(application)
    private val shiftTemplateStore = ShiftStore.templates(application)
    private val connections = (application as CalendarApplication).deviceConnections
    private val sourceDate = MutableStateFlow(LocalDate.now())
    private val mutableState = MutableStateFlow(CalendarState(settings = settingsStore.read(), shifts = shiftStore.read(), shiftTemplates = shiftTemplateStore.read()))
    val state = mutableState.asStateFlow()
    private val mutableMessages = kotlinx.coroutines.channels.Channel<String>(64, kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST)
    private fun kotlinx.coroutines.channels.SendChannel<String>.emit(value: String) { trySend(value) }
    val messages = mutableMessages.receiveAsFlow()
    private val mutableUndo = MutableStateFlow<UndoNotice?>(null)
    val undo = mutableUndo.asStateFlow()
    fun offerUndo(text: String, action: (() -> Unit)?) { mutableUndo.value = UndoNotice(text, action) }
    fun undoShown(notice: UndoNotice) { mutableUndo.compareAndSet(notice, null) }
    private fun counted(kind: TrashKind, count: Int) = AppLocale.wrap(getApplication()).plural(when (kind) { TrashKind.EVENT -> "%1\$s Termine"; TrashKind.NOTE -> "%1\$s Notizen"; TrashKind.TASK -> "%1\$s Aufgaben" }, count)
    private fun t(source: String, vararg arguments: Any) = AppLocale.wrap(getApplication()).text(source, *arguments)
    fun syncDeviceCalendar(calendar: DeviceCalendar) = operation {
        val result = SharedCalendars.requestSync(getApplication(), calendar)
        connections.refresh(widgets = false)
        mutableMessages.emit(t(when (result) { SyncRequest.REQUESTED -> "Anbieterabgleich angefordert"; SyncRequest.NO_ADAPTER -> "Für dieses Konto ist kein Kalenderabgleich eingerichtet. Android-Kontoeinstellungen prüfen."; SyncRequest.UNAVAILABLE -> "Kalender oder Freigabe nicht verfügbar." }))
    }
    fun refreshSettings() { mutableState.update { it.copy(settings = settingsStore.read()) } }
    init {
        viewModelScope.launch {
            var loaded: LocalDate? = null
            var loadedRevision: Any? = null
            combine(connections.revision, sourceDate.map { java.time.YearMonth.from(it).atDay(1) }.distinctUntilChanged(), connections.visible) { revision, date, visible -> Triple(revision, date, visible) }.collectLatest { (revision, date, visible) ->
                if (!sourceReloadNeeded(loaded, loadedRevision, revision, date, visible)) return@collectLatest
                if (date != loaded) mutableState.update { it.copy(sourcesLoading = true) }
                val from = date.minusYears(1).minusMonths(2).coerceAtLeast(LocalDate.of(1900, 1, 1))
                val until = date.plusMonths(3).plusYears(1).coerceAtMost(LocalDate.of(2101, 1, 1))
                val snapshot = try { withContext(Dispatchers.IO) { DeviceCalendarSources.read(getApplication(), from, until) } }
                    catch (cancelled: CancellationException) { throw cancelled }
                    catch (error: Exception) { android.util.Log.e("GimboCalendar", "Cannot read device calendars", error); mutableState.value.deviceSources }
                loaded = date; loadedRevision = revision
                mutableState.update { it.copy(deviceSources = snapshot, sourcesLoading = false) }
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            logged("Cannot refresh imported holidays") { holidayStore.refreshImport(t("Ohne Titel")) }
            val holidays = try { holidayStore.read() } catch (cancelled: CancellationException) { throw cancelled } catch (error: Exception) { android.util.Log.e("GimboCalendar", "Cannot read holidays", error); HolidaySnapshot() }
            val school = try { schoolStore.read(mutableState.value.settings) } catch (cancelled: CancellationException) { throw cancelled } catch (error: Exception) { android.util.Log.e("GimboCalendar", "Cannot read school holidays", error); de.luma.calendar.integrations.SchoolSnapshot() }
            mutableState.update { it.copy(holidays = holidays, school = school, holidaysLoaded = true) }
            autoHolidays(mutableState.value.settings); loadSchool()
        }
        viewModelScope.launch {
            database.observeSnapshot { mutableState.update { it.copy(loading = false, error = t("Termine konnten nicht geladen werden. Bitte die App erneut öffnen.")) } }.catch { mutableState.update { it.copy(loading = false, error = t("Termine konnten nicht geladen werden. Bitte die App erneut öffnen.")) } }
                .collect { (events, calendars, exceptions, tasks, templates, attachments, travel, categories, notes) -> mutableState.update { it.copy(notes = notes, categories = categories, events = events, calendars = calendars, exceptions = exceptions, tasks = tasks, templates = templates, attachments = attachments, travel = travel, loading = false, error = null) } }
        }
    }
    fun saveCategory(value: EventCategory) = formOperation { CategoryRepository(database).save(value); mutableState.update { it.copy(categoryCompletion = it.categoryCompletion + 1) } }
    fun clearFormError() { mutableState.update { it.copy(formError = null) } }
    private fun formOperation(block: suspend () -> Unit) {
        clearFormError()
        operation {
            try { block() }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { mutableState.update { it.copy(formError = AppLocale.wrap(getApplication()).userError(error.message)) } }
        }
    }
    fun removeCategories(ids: List<Long>) = operation {
        val repository = CategoryRepository(database)
        val removed = database.withTransaction { ids.distinct().mapNotNull { repository.remove(it) } }
        if (removed.isNotEmpty()) offerUndo(if (removed.size == 1) t("Kategorie gelöscht") else t("%1\$s gelöscht", AppLocale.wrap(getApplication()).plural("%1\$s Kategorien", removed.size))) { operation { database.withTransaction { removed.forEach { repository.bringBack(it) } } } }
    }
    fun mergeCategories(source: Long, target: Long) = operation {
        val repository = CategoryRepository(database)
        val removed = repository.merge(source, target) ?: return@operation
        offerUndo(t("Kategorien zusammengeführt")) { operation { repository.bringBack(removed, target) } }
    }
    fun arrangeShiftPlans(order: List<Long>) = operation { shiftStore.write(arranged(shiftStore.read(), order) { it.id }); shiftsChanged() }
    fun setShiftRecord(planId: Long, date: java.time.LocalDate, record: ShiftRecord?) = operation { shiftStore.write(shiftStore.read().map { if (it.id == planId) it.withRecord(date, record) else it }); shiftsChanged() }
    fun setShiftPay(planId: Long, change: (ShiftPlan) -> ShiftPlan) = operation { shiftStore.write(shiftStore.read().map { if (it.id == planId) change(it).checked() else it }); shiftsChanged() }
    fun saveShiftTemplate(plan: ShiftPlan, name: String) = operation {
        val current = shiftTemplateStore.read()
        shiftTemplateStore.write(current + plan.asTemplate((current.maxOfOrNull { it.id } ?: 0) + 1, name)); templatesChanged()
        mutableMessages.emit(t("Vorlage gespeichert"))
    }
    fun renameShiftTemplate(id: Long, name: String) = operation { shiftTemplateStore.write(shiftTemplateStore.read().map { if (it.id == id) it.copy(name = name) else it }); templatesChanged() }
    fun removeShiftTemplate(id: Long) = operation {
        val before = shiftTemplateStore.read(); val index = before.indexOfFirst { it.id == id }; if (index < 0) return@operation
        shiftTemplateStore.write(before.filterNot { it.id == id }); templatesChanged()
        offerUndo(t("Vorlage gelöscht")) { operation { shiftTemplateStore.write(shiftPlansRestored(shiftTemplateStore.read(), before[index], index)); templatesChanged() } }
    }
    private fun templatesChanged() { mutableState.update { it.copy(shiftTemplates = shiftTemplateStore.read()) } }
    private suspend fun shiftsChanged() {
        mutableState.update { it.copy(shifts = shiftStore.read()) }
        if (mutableState.value.holidaysLoaded) autoHolidays(mutableState.value.settings)
        getApplication<CalendarApplication>().scope.launch { logged("Cannot schedule shift reminders") { de.luma.calendar.reminders.ShiftReminders.rebuild(getApplication()) }; logged("Cannot update widgets") { CalendarWidgets.update(getApplication()) } }
    }
    val shiftDraft = MutableStateFlow<ShiftDraft?>(null)
    fun saveShiftPlan(plan: ShiftPlan, initial: ShiftPlan? = null, new: Boolean = false) = formOperation {
        val current = shiftStore.read()
        shiftStore.write(shiftPlansAfterSave(current, plan, initial, new))
        shiftsChanged()
        mutableState.update { it.copy(shiftCompletion = it.shiftCompletion + 1) }
    }
    fun setShiftPlanEnabled(id: Long, enabled: Boolean) = operation { shiftStore.write(ShiftPartner.enabled(shiftStore.read(), id, enabled)); shiftsChanged() }
    fun removeShiftPlan(id: Long) = operation {
        val before = shiftStore.read(); val index = before.indexOfFirst { it.id == id }; if (index < 0) return@operation
        shiftStore.write(before.filterNot { it.id == id }); val told = de.luma.calendar.reminders.ReminderLedger.forget(getApplication(), "shift", id); shiftsChanged()
        offerUndo(t("Schichtplan gelöscht")) { operation { val now = shiftStore.read(); if (told.isNotEmpty() && now.none { it.id == id }) de.luma.calendar.reminders.ReminderLedger.mark(getApplication(), told); shiftStore.write(shiftPlansRestored(now, before[index], index)); shiftsChanged() } }
    }
    fun setShiftDay(planId: Long, date: java.time.LocalDate, typeId: String?) = setShiftDays(planId, date, date, typeId)
    fun setShiftDays(planId: Long, first: java.time.LocalDate, last: java.time.LocalDate, typeId: String?) = operation {
        val context = AppLocale.wrap(getApplication())
        shiftStore.write(shiftStore.read().map { plan -> if (plan.id != planId) plan else plan.withDays(first, last, typeId) { context.text(it) } })
        shiftsChanged()
    }
    fun settings(value: AppSettings) {
        val old = mutableState.value.settings
        settingsStore.write(value)
        mutableState.update { it.copy(settings = value) }
        if (old.trashDays != value.trashDays) operation { trashRepository.purge(); sweepFiles() }
        if (old.copy(timelineZoom = value.timelineZoom, uiScale = value.uiScale, pureBlack = value.pureBlack, dimPast = value.dimPast, dayGrid = value.dayGrid, swipePaging = value.swipePaging, pinchZoom = value.pinchZoom,
                notesGrid = value.notesGrid, noteColumns = value.noteColumns, trashDays = value.trashDays, shiftNav = value.shiftNav, shiftView = value.shiftView, currency = value.currency, templateOrder = value.templateOrder, categoryOrder = value.categoryOrder, pinnedTemplates = value.pinnedTemplates, dayTap = value.dayTap, dayLongPress = value.dayLongPress, dayDoubleTap = value.dayDoubleTap, taskSwipeRight = value.taskSwipeRight, taskSwipeLeft = value.taskSwipeLeft) == value) return
        if (old.schoolChoice() != value.schoolChoice()) {
            viewModelScope.launch(Dispatchers.IO) { logged("Cannot read school holidays") { val snapshot = schoolStore.read(value); mutableState.update { if (it.settings.schoolChoice() == value.schoolChoice()) it.copy(school = snapshot) else it } } }
            loadSchool()
        }
        getApplication<CalendarApplication>().scope.launch { logged("Cannot update widgets") { CalendarWidgets.update(getApplication()) } }
        autoHolidays(value)
    }
    private var holidayJob: kotlinx.coroutines.Job? = null
    private var holidayJobCountry: String? = null
    @Volatile private var holidayAgain = false
    private val holidayTried = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    fun retryHolidays() {
        if (!mutableState.value.holidaysLoaded) return
        autoHolidays(mutableState.value.settings)
        if (schoolDay != LocalDate.now() || mutableState.value.schoolLoad.problem != null && android.os.SystemClock.elapsedRealtime() - schoolTried > 60_000) loadSchool()
    }
    fun loadHolidays() = autoHolidays(mutableState.value.settings, force = true)
    private fun autoHolidays(value: AppSettings, force: Boolean = false) {
        if (!force && android.os.Build.FINGERPRINT == "robolectric") return
        val country = value.holidayCountry
        if (!value.holidays || holidayJobCountry != country) { holidayJob?.cancel(); mutableState.update { it.copy(holidayLoad = de.luma.calendar.integrations.SchoolLoad()) } }
        if (!value.holidays || !value.holidayAuto && !force) return
        if (!force && holidayJob?.isActive == true && holidayJobCountry == country) { holidayAgain = true; return }
        holidayJob?.cancel(); holidayJobCountry = country; holidayAgain = false
        holidayJob = viewModelScope.launch(Dispatchers.IO) { logged("Cannot fetch holidays") {
            val year = LocalDate.now().year
            val since = runCatching { shiftStore.read().filter { it.pay.holiday > 0 }.minOfOrNull { LocalDate.parse(it.from).year } }.getOrNull()?.coerceIn(year - 10, year) ?: year
            val due = (if (force) listOf(year, year + 1) + holidayStore.due(country, year, since = since) else holidayStore.due(country, year, since = since)).distinct().filter { force && it in year..year + 1 || "$country-$it" !in holidayTried }
            if (due.isEmpty()) return@logged
            fun show(load: de.luma.calendar.integrations.SchoolLoad) = mutableState.update { if (isActive && it.settings.holidays && it.settings.holidayCountry == country) it.copy(holidayLoad = load) else it }
            show(de.luma.calendar.integrations.SchoolLoad(busy = true))
            val known = holidayStore.read().years(country); var problem: String? = null; var loaded = 0
            due.forEach { wanted -> if (isActive) runCatching { holidayStore.fetch(country, wanted) }.onSuccess { loaded++; holidayTried.add("$country-$wanted") }.onFailure { error ->
                android.util.Log.w("GimboCalendar", "Cannot load holidays", error)
                if (error.message == HolidayStore.NO_YEAR || wanted in known) holidayTried.add("$country-$wanted")
                if ((force || wanted !in known) && !(error.message == HolidayStore.NO_YEAR && wanted != year)) problem = problem ?: AppLocale.wrap(getApplication()).userError(error.message?.takeIf { it in LocalizedText.resources } ?: HolidayStore.FAILED)
            } }
            if (loaded > 0) { val snapshot = holidayStore.read(); mutableState.update { it.copy(holidays = snapshot) } }
            show(de.luma.calendar.integrations.SchoolLoad(problem = problem))
            if (loaded > 0) getApplication<CalendarApplication>().scope.launch { logged("Cannot update widgets") { CalendarWidgets.update(getApplication()) } }
        } }.also { job -> job.invokeOnCompletion { stopped -> if (stopped == null && holidayAgain) viewModelScope.launch { autoHolidays(mutableState.value.settings) } } }
    }
    fun receiveSharedFile(uri: Uri) {
        if (uri.scheme != "content") return
        mutableState.update { it.copy(sharedFile = uri) }
        viewModelScope.launch(Dispatchers.IO) {
            val problem = (try { sharedFileProblem(getApplication(), uri) } catch (cancelled: CancellationException) { throw cancelled } catch (_: Exception) { "Datei kann nicht geöffnet werden." }) ?: return@launch
            var dropped = false
            mutableState.update { dropped = it.sharedFile == uri; if (dropped) it.copy(sharedFile = null) else it }
            if (dropped) mutableMessages.emit(t(problem))
        }
    }
    fun writePermissionLaunched() { mutableState.update { it.copy(needsWritePermission = false) } }
    fun cancelSharedFile() { mutableState.update { it.copy(sharedFile = null) } }
    fun beginProviderEdit(calendar: de.luma.calendar.integrations.DeviceCalendar, eventId: Long? = null, remove: Boolean = false) {
        providerRequest = Triple(calendar, eventId, remove)
        if (de.luma.calendar.integrations.DeviceCalendarMutations.allowed(getApplication())) resumeProviderEdit(true)
        else mutableState.update { it.copy(needsWritePermission = true) }
    }
    fun resumeProviderEdit(allowed: Boolean) {
        mutableState.update { it.copy(needsWritePermission = false, eventError = null) }
        val request = providerRequest; providerRequest = null
        if (allowed && request != null) operation {
            val record = de.luma.calendar.integrations.DeviceCalendarMutations.prepare(getApplication(), request.first, request.second, request.third, sourceDate.value)
            mutableState.update { it.copy(providerEditor = record) }
        } else mutableMessages.emit(t(if (allowed) "Bitte erneut versuchen." else "Ohne Schreibfreigabe bleiben Gerätekalender schreibgeschützt."))
    }
    fun dismissProviderEdit() { mutableState.update { it.copy(providerEditor = null, eventError = null) } }
    fun saveProviderEvent(event: Event) = eventOperation {
        val record = mutableState.value.providerEditor ?: return@eventOperation
        de.luma.calendar.integrations.DeviceCalendarMutations.write(getApplication(), record, event)
        mutableState.update { it.copy(providerEditor = null, editCompletion = it.editCompletion + 1, savedWithReminder = false) }
        connections.refresh(widgets = false); mutableMessages.emit(t("Gerätekalender aktualisiert"))
    }
    fun prepareTasks(uri: Uri) = operation {
        val stream = getApplication<Application>().contentResolver.openInputStream(uri) ?: error("Datei kann nicht geöffnet werden.")
        val bytes = stream.use { de.luma.calendar.integrations.AttachmentStore.bounded(it, CalendarFiles.MAX_BYTES) }
        val text = IcsFiles.decode(bytes)
        val (records, skipped) = de.luma.calendar.integrations.TaskExchange.scan(text, mutableState.value.defaultCalendarId(), t("Ohne Titel"))
        val preview = de.luma.calendar.integrations.TaskExchange.preview(database, records, getApplication<Application>().getSharedPreferences("task-exchange", 0).getString("namespace", null))
        mutableState.update { it.copy(pendingTasks = preview) }
        if (skipped > 0) mutableMessages.emit(t("Nicht lesbar und übersprungen: %1\$s", skipped))
    }
    fun dismissTasks() { mutableState.update { it.copy(pendingTasks = null) } }
    fun confirmTasks(replace: Set<String>) = operation(durable = true) {
        val preview = mutableState.value.pendingTasks ?: return@operation
        de.luma.calendar.integrations.TaskExchange.apply(database, preview, replace)
        mutableState.update { it.copy(pendingTasks = null) }; mutableMessages.emit(t("Aufgaben übernommen"))
    }
    private fun exchangeNamespace(): String = de.luma.calendar.integrations.TaskExchange.ownNamespace(getApplication())
    fun exportTasks(uri: Uri) = operation(durable = true) {
        saving(uri) {
            val namespace = exchangeNamespace()
            val text = database.withTransaction { de.luma.calendar.integrations.TaskExchange.write(database.tasks().all(), database.integrations().origins(), namespace) }
            require(text.toByteArray().size <= CalendarFiles.MAX_BYTES) { "Der Export ist zu groß (maximal 64 MB)." }
            output(uri).use { it.write(text.toByteArray(Charsets.UTF_8)) }
        }
        mutableMessages.emit(t("Aufgaben exportiert"))
    }
    fun saveTravel(plan: TravelPlan) = operation { database.withTransaction { require(database.events().find(plan.eventId)?.allDay == false) { "Abfahrtserinnerungen benötigen einen Termin mit Uhrzeit." }; database.integrations().travel(plan.checked()) }; mutableMessages.emit(t("Abfahrtserinnerung gespeichert")) }
    fun removeTravel(id: Long) = operation { database.integrations().removeTravel(id) }
    fun clearWeather() = operation { de.luma.calendar.integrations.WeatherStore(getApplication()).clear(); getApplication<Application>().getSharedPreferences("weather-inputs", 0).edit().clear().commit(); de.luma.calendar.integrations.PlaceSearch(getApplication()).clear(); mutableMessages.emit(t("Wettercache entfernt")) }
    private var schoolJob: kotlinx.coroutines.Job? = null
    private var schoolTried = 0L
    private var schoolDay: LocalDate? = null
    private fun AppSettings.schoolChoice() = listOf(schoolHolidays, schoolCountry, schoolRegion, schoolGroup)
    fun loadSchool(force: Boolean = false) {
        val wanted = mutableState.value.settings
        if (!force && android.os.Build.FINGERPRINT == "robolectric") return
        schoolJob?.cancel()
        if (!wanted.schoolHolidays) { mutableState.update { it.copy(schoolLoad = de.luma.calendar.integrations.SchoolLoad()) }; return }
        schoolTried = android.os.SystemClock.elapsedRealtime(); schoolDay = LocalDate.now()
        mutableState.update { it.copy(schoolLoad = de.luma.calendar.integrations.SchoolLoad(busy = true)) }
        schoolJob = viewModelScope.launch(Dispatchers.IO) {
            var result: de.luma.calendar.integrations.SchoolResult? = null
            val problem = try { result = schoolStore.ensure(wanted, LocalDate.now().year, force) { isActive }; null }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (error: Exception) { android.util.Log.w("GimboCalendar", "Cannot load school holidays", error); AppLocale.wrap(getApplication()).userError(error.message) }
            if (!isActive) return@launch
            val snapshot = schoolStore.read(wanted)
            mutableState.update { if (it.settings.schoolChoice() == wanted.schoolChoice()) it.copy(school = snapshot, schoolLoad = de.luma.calendar.integrations.SchoolLoad(problem = problem)) else it }
            if (result == de.luma.calendar.integrations.SchoolResult.REGION_NEEDED && wanted.holidayCountry == wanted.schoolCountry && snapshot.regions.any { it.code == wanted.holidayRegion })
                withContext(Dispatchers.Main) { mutableState.value.settings.let { if (it.schoolChoice() == wanted.schoolChoice()) settings(it.copy(schoolRegion = wanted.holidayRegion)) } }
            else logged("Cannot update widgets") { CalendarWidgets.update(getApplication()) }
        }
    }
    fun attach(eventId: Long, uri: Uri) = operation { de.luma.calendar.integrations.AttachmentStore(getApplication()).add(eventId, uri); mutableMessages.emit(t("Anhang gespeichert")) }
    fun removeAttachment(id: String) = operation { de.luma.calendar.integrations.AttachmentStore(getApplication()).remove(id) }
    fun exportArchive(uri: Uri) = operation(durable = true) {
        val app = getApplication<Application>()
        val temp = saving(uri) { java.io.File.createTempFile("backup", ".zip", app.cacheDir) }
        try {
            val missing = saving(uri) {
                val count = temp.outputStream().use { de.luma.calendar.data.AttachmentArchive.write(app, it) }
                output(uri).use { output -> temp.inputStream().use { it.copyTo(output) } }
                count
            }
            mutableMessages.emit(if (missing == 0) t("ZIP-Sicherung mit Anhängen gespeichert") else t("ZIP-Sicherung gespeichert, %1\$s fehlende Anhänge nicht enthalten", missing))
        } finally { temp.delete() }
    }
    fun prepareArchive(uri: Uri) = operation {
        if (EncryptedBackups.isEncrypted(getApplication(), uri)) { lockImport(uri); return@operation }
        val stream = getApplication<Application>().contentResolver.openInputStream(uri) ?: error("Datei kann nicht geöffnet werden.")
        val archive = try { stream.use { de.luma.calendar.data.AttachmentArchive.read(it, java.io.File(getApplication<Application>().cacheDir, "restore-${java.util.UUID.randomUUID()}")) } } catch (error: OutOfMemoryError) { throw IllegalArgumentException("Die Datei ist zu groß.", error) }
        mutableState.value.pendingArchive?.discard()
        mutableState.update { it.copy(pendingArchive = archive, pendingImport = archive.backup) }
    }
    fun saveTemplate(template: EventTemplate) = operation { database.withTransaction {
        val value = template.checked()
        require(database.calendars().find(value.calendarId) != null) { "Bitte einen vorhandenen Kalender wählen." }
        if (value.id == 0L) { require(database.templates().count() < 1000) { "Maximal 1.000 Vorlagen." }; database.templates().insert(value) }
        else check(database.templates().update(value) == 1)
    }; mutableMessages.emit(t("Vorlage gespeichert")) }
    fun deleteTemplates(ids: List<Long>) = operation {
        val removed = database.withTransaction { database.templates().all().filter { it.id in ids }.onEach { database.templates().delete(it.id) } }
        if (removed.isNotEmpty()) offerUndo(if (removed.size == 1) t("Vorlage gelöscht") else t("%1\$s gelöscht", AppLocale.wrap(getApplication()).plural("%1\$s Vorlagen", removed.size))) { operation { database.withTransaction {
            removed.forEach { template -> val home = trashRepository.calendar(template.calendarId); database.templates().insert(template.copy(calendarId = home, event = trashRepository.usable(template.event.copy(calendarId = home)))) }
        } } }
    }
    var unlockedNote by androidx.compose.runtime.mutableStateOf<Long?>(null)
        private set
    val pictures = de.luma.calendar.integrations.PictureIntake(viewModelScope) { uri -> de.luma.calendar.integrations.NoteImages.take(getApplication(), uri) }
    private var away = 0L
    fun unlockNote(id: Long) { unlockedNote = id }
    fun relockNotes() { unlockedNote = null; away = 0 }
    fun leaveForPicker() { away = android.os.SystemClock.elapsedRealtime() }
    fun pickerClosed() { away = 0 }
    fun leftApp() { if (away == 0L) relockNotes() }
    fun backInApp() { if (away != 0L && android.os.SystemClock.elapsedRealtime() - away > PICKER_TIME) relockNotes(); away = 0 }
    fun clearNoteError() { mutableState.update { it.copy(noteError = null) } }
    private fun noteOperation(block: suspend () -> Unit) = operation { try { block() } finally { withContext(NonCancellable) { logged("Cannot update widgets") { CalendarWidgets.update(getApplication()) } } } }
    fun saveNote(note: CalendarNote, initial: CalendarNote? = null) = noteOperation {
        mutableState.update { it.copy(noteError = null) }
        try {
            de.luma.calendar.integrations.AttachmentStore(getApplication()).saveNote(note, initial)
            sweepFiles()
            mutableState.update { it.copy(noteCompletion = it.noteCompletion + 1) }
            mutableMessages.emit(t("Notiz gespeichert"))
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (error: Exception) { mutableState.update { it.copy(noteError = AppLocale.wrap(getApplication()).userError(error.message)) } }
    }
    fun toggleNoteItem(id: Long, itemId: String) = noteOperation { NoteRepository(database).toggleItem(id, itemId) }
    fun pinNote(id: Long) = noteOperation { NoteRepository(database).pin(id) }
    fun orderNotes(ids: List<Long>) = noteOperation { NoteRepository(database).order(ids) }
    fun orderTasks(ids: List<Long>) = operation { database.withTransaction { ids.distinct().let { list -> list.forEachIndexed { index, id -> database.tasks().place(id, index - list.size.toLong()) } } } }
    fun noteToTasks(id: Long, tasks: List<CalendarTask>, archive: Boolean) = noteOperation {
        database.withTransaction {
            require(database.tasks().count() + tasks.size <= 10000) { "Maximal 10.000 Aufgaben." }
            tasks.forEach { task -> require(database.calendars().find(task.calendarId) != null) { "Bitte einen vorhandenen Kalender wählen." }; database.tasks().insert(task.checked()) }
            if (archive && database.notes().find(id)?.archived == false) NoteRepository(database).archive(id)
        }
        mutableMessages.emit(AppLocale.wrap(getApplication()).plural("%1\$s Aufgaben angelegt", tasks.size))
    }
    fun changeNotes(ids: List<Long>, message: String, action: (CalendarNote) -> CalendarNote) = noteOperation {
        val changed = NoteRepository(database).change(ids, action)
        if (changed.isNotEmpty()) offerUndo(t(message, counted(TrashKind.NOTE, changed.size))) { noteOperation { NoteRepository(database).revert(changed) } }
    }
    fun deleteNote(id: Long) = delete(listOf(TrashKind.NOTE to id))
    fun delete(items: List<Pair<TrashKind, Long>>) = operation {
        if (items.isEmpty()) return@operation
        val undoable = mutableState.value.settings.trashDays != 0
        val displaced = trashRepository.all(items)
        if (!undoable || displaced > 0) sweepFiles()
        if (items.any { it.first == TrashKind.NOTE }) withContext(NonCancellable) { logged("Cannot update widgets") { CalendarWidgets.update(getApplication()) } }
        val kind = items.first().first
        val text = if (items.size > 1) t("%1\$s gelöscht", counted(kind, items.size)) else t(kind.deleted)
        offerUndo(text + displacedText(displaced), if (undoable) ({ restore(items) }) else null)
    }
    private fun displacedText(count: Int) = if (count == 0) "" else " · " + t("Papierkorb voll, älteste Einträge entfernt: %1\$s", count)
    private fun restore(items: List<Pair<TrashKind, Long>>) = noteOperation { trashRepository.undoAll(items) }
    fun changeTasks(ids: List<Long>, message: String, change: (CalendarTask) -> CalendarTask?) = operation {
        val changed = database.withTransaction { ids.mapNotNull { id ->
            val old = database.tasks().find(id) ?: return@mapNotNull null
            val new = change(old)?.checked()?.takeIf { it != old } ?: return@mapNotNull null
            check(database.tasks().update(new) == 1); old to new
        } }
        if (changed.isEmpty()) { mutableMessages.emit(t("Hier gibt es nichts zu ändern.")); return@operation }
        offerUndo(t(message, counted(TrashKind.TASK, changed.size))) { operation { database.withTransaction { changed.forEach { (old, new) -> val now = database.tasks().find(new.id); if (now != null && now.copy(position = new.position) == new) database.tasks().update(old.copy(position = now.position, calendarId = trashRepository.calendar(old.calendarId))) } } } }
    }
    fun saveTask(task: CalendarTask, initial: CalendarTask? = null) = formOperation { database.withTransaction {
        val current = if (task.id == 0L || initial == null) null else database.tasks().find(task.id)
        val value = (if (current != null && current != initial) task.mergedWith(initial!!, current) else task).checked()
        require(database.calendars().find(value.calendarId) != null) { "Bitte einen vorhandenen Kalender wählen." }
        if (value.id == 0L) { require(database.tasks().count() < 10000) { "Maximal 10.000 Aufgaben." }; database.tasks().insert(value) }
        else check(database.tasks().update(value) == 1)
    }; mutableState.update { it.copy(taskCompletion = it.taskCompletion + 1) }; mutableMessages.emit(t("Aufgabe gespeichert")) }
    fun completeTask(task: CalendarTask, today: LocalDate): CalendarTask? {
        val after = runCatching { task.finish(today) }.getOrElse { error -> operation { throw error }; return null }
        updateTask(task, after); return after
    }
    fun updateTask(before: CalendarTask, after: CalendarTask) = operation {
        database.withTransaction {
            val current = database.tasks().find(before.id) ?: error("Bitte Eingaben prüfen.")
            require(current == before) { "Bitte Eingaben prüfen." }
            require(database.calendars().find(after.calendarId) != null) { "Bitte einen vorhandenen Kalender wählen." }
            check(database.tasks().update(after.copy(id = before.id).checked()) == 1)
        }
    }
    fun quickTask(task: CalendarTask) = operation {
        val value = task.checked()
        require(database.calendars().find(value.calendarId) != null) { "Bitte einen vorhandenen Kalender wählen." }
        require(database.tasks().count() < 10000) { "Maximal 10.000 Aufgaben." }
        database.tasks().insert(value)
        mutableMessages.emit(t("Aufgabe gespeichert"))
    }
    private val trashRepository = TrashRepository(database, { mutableState.value.settings.trashDays }, de.luma.calendar.data.TrashClock(application))
    suspend fun trashExpiring(days: Int): Int = withContext(Dispatchers.IO) { trashRepository.expiring(days) }
    val trash = database.trash().observe().retrying().stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.WhileSubscribed(5000), null)
    fun restoreTrash(ids: List<Long>) = noteOperation { trashRepository.restoreAll(ids); mutableMessages.emit(t("Wiederhergestellt")) }
    fun removeTrash(ids: List<Long>) = operation { trashRepository.remove(ids); sweepFiles() }
    private suspend fun sweepFiles() = logged("Cannot clean attachments") { de.luma.calendar.integrations.AttachmentStore(getApplication()).collectGarbageIfIdle() }
    fun deleteTask(task: CalendarTask) = delete(listOf(TrashKind.TASK to task.id))
    fun save(event: Event, inline: Boolean = true) = if (inline) eventOperation { saveEvent(event) } else operation { saveEvent(event) }
    private fun dismissReminder(id: Long, affects: (String?) -> Boolean = { true }) {
        if (id <= 0) return
        val manager = getApplication<Application>().getSystemService(android.app.NotificationManager::class.java)
        val tags = setOf(id.toString(), de.luma.calendar.reminders.ExtraReminderScheduler.identity("travel", id))
        val shown = runCatching { manager.activeNotifications.filter { it.tag in tags && it.id == 1 } }.getOrDefault(emptyList())
        shown.filter { affects(it.notification.extras.getString(de.luma.calendar.reminders.ReminderScheduler.ORIGINAL_START)) }.forEach { manager.cancel(it.tag, 1) }
    }
    private fun Event.timing() = listOf(start, end, zone, allDay, repeat, interval, until, reminderOffsets, allDayReminderTime)
    private suspend fun saveEvent(event: Event) {
        require(event.id >= 0 && event.category != Category.HOLIDAY) { "Ungültige Feiertagsdaten." }
        val checked = event.checked()
        val share = mutableState.value.sharedFile
        val before = if (checked.id > 0) database.events().find(checked.id) else null
        if (share != null && checked.id == 0L) de.luma.calendar.integrations.AttachmentStore(getApplication()).createFromShare(checked, share) else eventRepository.save(checked)
        if (before != null && before.timing() != checked.timing()) dismissReminder(checked.id)
        mutableState.update { it.copy(sharedFile = null) }
        mutableState.update { it.copy(editCompletion = it.editCompletion + 1, savedWithReminder = checked.reminderOffsets.isNotEmpty()) }
        mutableMessages.emit(if (event.id == 0L) t("Termin angelegt") else t("Termin aktualisiert"))
    }
    fun saveOccurrence(parent: Event, originalStart: String, event: Event) = eventOperation {
        eventRepository.exception(parent, originalStart, event)
        dismissReminder(parent.id) { it == null || it == originalStart }
        finishOccurrenceEdit(event.reminderOffsets.isNotEmpty())
        mutableMessages.emit(t("Einzeltermin gespeichert"))
    }
    fun saveFuture(parent: Event, originalStart: String, event: Event) = eventOperation {
        var skipped = 0
        val id = de.luma.calendar.integrations.AttachmentStore(getApplication()).saveFuture(parent, originalStart, event) { skipped = it }
        ReminderScheduler.moveSnoozes(getApplication(), parent.id, id, originalStart)
        dismissReminder(parent.id) { it == null || it >= originalStart }
        finishOccurrenceEdit(event.reminderOffsets.isNotEmpty())
        mutableMessages.emit(t("Serie ab diesem Termin gespeichert") + if (skipped > 0) " · " + t("Anhänge übersprungen, Speicher voll: %1\$s", skipped) else "")
    }
    fun restoreOccurrence(id: Long, originalStart: String) = operation {
        eventRepository.restore(id, originalStart)
        finishOccurrenceEdit(false)
        mutableMessages.emit(t("Ursprüngliches Vorkommen wiederhergestellt"))
    }
    private fun finishOccurrenceEdit(reminder: Boolean) {
        mutableState.update { it.copy(editCompletion = it.editCompletion + 1, savedWithReminder = reminder) }
    }
    fun delete(event: Event) = operation {
        require(event.id > 0) { "Ungültige Feiertagsdaten." }
        require(!database.subscriptions().subscribed(database.events().find(event.id)?.calendarId ?: event.calendarId)) { SubscriptionRepository.READ_ONLY }
        val undoable = mutableState.value.settings.trashDays != 0
        val displaced = trashRepository.event(event.id)
        if (!undoable || displaced > 0) sweepFiles()
        logged("Cannot cancel reminders") { ReminderScheduler.cancel(getApplication(), event) }
        mutableState.update { it.copy(editCompletion = it.editCompletion + 1, savedWithReminder = false) }
        offerUndo(t("Termin gelöscht") + displacedText(displaced), if (undoable) ({ restore(listOf(TrashKind.EVENT to event.id)) }) else null)
    }
    private suspend fun exceptionAt(id: Long, start: String) = database.exceptions().find(id, start)
    private suspend fun revertExceptions(changes: List<Pair<EventException?, EventException>>) = changes.forEach { (old, made) ->
        val parent = database.events().find(made.eventId)
        if (parent != null && exceptionAt(made.eventId, made.originalStart) == made) { if (old == null) database.exceptions().delete(made.eventId, made.originalStart) else database.exceptions().save(EventException(old.eventId, old.originalStart, old.replacement?.let { trashRepository.usable(it) }).checked(parent)) }
    }
    fun deleteOccurrences(chosen: List<Occurrence>) = operation {
        val whole = chosen.filter { it.originalStart == null }.distinctBy { it.event.id }
        val single = chosen.mapNotNull { o -> o.originalStart?.let { o.event.id to it } }.distinct()
        require((whole.map { it.event.id } + single.map { it.first }).all { it > 0 }) { "Ungültige Feiertagsdaten." }
        val undoable = whole.isEmpty() || mutableState.value.settings.trashDays != 0
        var displaced = 0; trashRepository.align()
        val before = database.withTransaction {
            whole.forEach { o -> require(!database.subscriptions().subscribed(database.events().find(o.event.id)?.calendarId ?: o.event.calendarId)) { SubscriptionRepository.READ_ONLY } }
            val old = single.map { (id, start) -> val before = exceptionAt(id, start)
                eventRepository.exception(database.events().find(id) ?: error("Dieser Termin wurde bereits entfernt."), start, null); before to exceptionAt(id, start)!! }
            displaced = trashRepository.all(whole.map { TrashKind.EVENT to it.event.id }); old
        }
        if (!undoable || displaced > 0) sweepFiles()
        logged("Cannot cancel reminders") { whole.forEach { ReminderScheduler.cancel(getApplication(), it.event) }; single.forEach { (id, start) -> dismissReminder(id) { it == null || it == start } } }
        val text = (if (whole.size + single.size == 1) t("Termin gelöscht") else t("%1\$s gelöscht", counted(TrashKind.EVENT, whole.size + single.size))) + displacedText(displaced)
        if (!undoable) offerUndo(text, null) else offerUndo(text) { operation { database.withTransaction {
            trashRepository.undoAll(whole.map { TrashKind.EVENT to it.event.id })
            revertExceptions(before)
        } } }
    }
    fun moveOccurrences(chosen: List<Occurrence>, days: Long) = changeOccurrences(chosen, "%1\$s verschoben") {
        it.copy(start = java.time.LocalDateTime.parse(it.start).plusDays(days).toString(), end = java.time.LocalDateTime.parse(it.end).plusDays(days).toString())
    }
    fun changeOccurrences(chosen: List<Occurrence>, message: String, change: (Event) -> Event) = operation {
        val whole = chosen.filter { it.originalStart == null }.map { it.event.id }.distinct()
        val single = chosen.filter { it.originalStart != null }.distinctBy { it.key }
        val (events, changes) = database.withTransaction {
            val events = whole.mapNotNull { id -> database.events().find(id)?.takeIf { change(it) != it }?.let { eventRepository.save(change(it)); it to database.events().find(id) } }
            val changes = single.mapNotNull { o -> val id = o.event.id; val start = o.originalStart!!; val now = o.asSingleEvent(); val next = change(now)
                if (next == now) return@mapNotNull null
                val old = exceptionAt(id, start)
                eventRepository.exception(database.events().find(id) ?: error("Dieser Termin wurde bereits entfernt."), start, next); old to exceptionAt(id, start)!! }
            events to changes
        }
        if (events.isEmpty() && changes.isEmpty()) { mutableMessages.emit(t("Hier gibt es nichts zu ändern.")); return@operation }
        offerUndo(t(message, counted(TrashKind.EVENT, events.size + changes.size))) { operation { database.withTransaction {
            events.forEach { (old, made) -> if (database.events().find(old.id) == made) eventRepository.save(trashRepository.usable(old)) }
            revertExceptions(changes)
        } } }
    }
    private suspend fun exportText(ics: Boolean) = database.withTransaction {
        val events = database.events().all()
        if (ics) IcsFiles.write(events, database.calendars().all(), database.exceptions().all(), database.categories().all(), exchangeNamespace()) else database.backupJson(events, shiftStore.read(), shiftTemplateStore.read(), de.luma.calendar.integrations.TaskExchange.namespace(getApplication()))
    }
    fun exportEncrypted(uri: Uri, password: CharArray) = operation(durable = true) {
        try { saving(uri) { val text = exportText(false); output(uri).use { EncryptedBackups.writeJson(it, text, password) } } } finally { password.fill(' ') }
        mutableMessages.emit(t("Verschlüsselte Sicherung gespeichert"))
    }
    private var lockedImport: Uri? = null
    private fun lockImport(uri: Uri) { lockedImport = uri; mutableState.update { it.copy(unlockBackup = true, unlockError = null) } }
    fun dismissUnlock() { lockedImport = null; mutableState.update { it.copy(unlockBackup = false, unlockError = null) } }
    fun unlockImport(password: CharArray) = operation {
        val uri = lockedImport ?: return@operation
        val opened = try { EncryptedBackups.open(getApplication(), uri, password) }
            catch (wrong: WrongBackupPassword) { mutableState.update { it.copy(unlockError = t("Falsches Passwort.")) }; return@operation }
            catch (error: Exception) { dismissUnlock(); throw error }
            catch (error: OutOfMemoryError) { dismissUnlock(); throw IllegalArgumentException("Die Datei ist zu groß.", error) }
            finally { password.fill(' ') }
        lockedImport = null
        mutableState.value.pendingArchive?.discard()
        mutableState.update { it.copy(unlockBackup = false, unlockError = null, pendingImport = opened.backup, pendingArchive = (opened as? EncryptedBackups.Archive)?.read) }
    }
    fun export(uri: Uri, ics: Boolean) = operation(durable = true) {
        saving(uri) {
            val text = exportText(ics)
            require(text.toByteArray().size <= CalendarFiles.MAX_BYTES) { "Der Export ist zu groß (maximal 64 MB)." }
            output(uri).use { it.write(text.toByteArray(Charsets.UTF_8)) }
        }
        mutableMessages.emit(if (ics) t("Kalender mit vollständigen Serien exportiert") else t("Terminsicherung gespeichert"))
    }
    fun prepareImport(uri: Uri, ics: Boolean = false) = operation {
        if (!ics && EncryptedBackups.isEncrypted(getApplication(), uri)) { lockImport(uri); return@operation }
        val input = getApplication<Application>().contentResolver.openInputStream(uri) ?: error("Datei kann nicht geöffnet werden.")
        val bytes = input.use { de.luma.calendar.integrations.AttachmentStore.bounded(it, CalendarFiles.MAX_BYTES, "Die Sicherung ist zu groß (maximal 64 MB).") }
        val content = if (ics) IcsFiles.decode(bytes) else IcsFiles.utf8(bytes)
        val backup = if (ics) IcsFiles.read(content, untitled = t("Ohne Titel")) else CalendarFiles.readCalendarBackup(content)
        require(backup.events.isNotEmpty() || backup.calendars.isNotEmpty() || backup.tasks.isNotEmpty() || backup.notes.isNotEmpty()) { "Diese Sicherung enthält keine Termine." }
        mutableState.update { it.copy(pendingImport = backup) }
    }
    fun importContactBirthdays() = operation {
        val backup = de.luma.calendar.integrations.ContactBirthdays.read(getApplication<Application>().contentResolver)
        mutableState.update { it.copy(pendingImport = backup) }
    }
    fun loadDeviceCalendars(connect: Boolean = false) = operation {
        val calendars = de.luma.calendar.integrations.DeviceCalendars.list(getApplication<Application>().contentResolver)
        mutableState.update { it.copy(deviceCalendars = calendars, connectDeviceCalendar = connect) }
    }
    fun sourceDate(date: LocalDate) { sourceDate.value = date.coerceIn(LocalDate.of(1900, 1, 1), LocalDate.of(2100, 12, 31)) }
    fun refreshDeviceSources() { connections.refresh(widgets = false) }
    fun retryDeviceSources() { if (mutableState.value.deviceSources.sources.any { it.status != de.luma.calendar.integrations.SourceStatus.READY }) refreshDeviceSources() }
    fun connectDeviceCalendar(calendar: DeviceCalendar) = operation {
        connections.connect(calendar)
        mutableState.update { it.copy(deviceCalendars = null) }
        mutableMessages.emit(t("Gerätekalender verbunden"))
    }
    fun disconnectDeviceCalendar(id: Long) = operation {
        connections.disconnect(id)
        mutableMessages.emit(t("Verbindung entfernt. Der ursprüngliche Kalender bleibt erhalten."))
    }
    fun dismissDeviceCalendars() { mutableState.update { it.copy(deviceCalendars = null) } }
    fun importDeviceCalendar(calendar: de.luma.calendar.integrations.DeviceCalendar) = operation {
        val today = LocalDate.now()
        val backup = de.luma.calendar.integrations.DeviceCalendars.snapshot(getApplication<Application>().contentResolver, calendar, today, today.plusYears(1))
        mutableState.update { it.copy(deviceCalendars = null, pendingImport = backup) }
    }
    fun dismissImport() { mutableState.value.pendingArchive?.discard(); mutableState.update { it.copy(pendingImport = null, pendingArchive = null) } }
    fun confirmImport() = operation(durable = true) {
        val backup = mutableState.value.pendingImport ?: return@operation
        val archive = mutableState.value.pendingArchive
        shiftStore.fresh(backup.shifts); shiftTemplateStore.fresh(backup.shiftTemplates)
        var skipped = 0; val notesBefore = database.notes().count()
        val count = try { archive?.let { de.luma.calendar.integrations.AttachmentStore(getApplication()).restore(it) { name -> t(name) }.also { r -> skipped = r.second }.first } ?: calendarRepository.import(backup, namespace = de.luma.calendar.integrations.TaskExchange.namespace(getApplication())) { t(it) } }
            finally { archive?.let { done -> done.discard(); mutableState.update { it.copy(pendingImport = null, pendingArchive = null) } } }
        mutableState.update { it.copy(pendingImport = null, pendingArchive = null) }
        val shiftsKept = backup.shifts.isEmpty() && backup.shiftTemplates.isEmpty() || runCatching { shiftStore.merge(backup.shifts); shiftTemplateStore.merge(backup.shiftTemplates); templatesChanged() }.onFailure { android.util.Log.e("GimboCalendar", "Cannot store shift plans", it) }.isSuccess
        if (backup.shifts.isNotEmpty()) shiftsChanged()
        if (backup.notes.isNotEmpty()) logged("Cannot update widgets") { CalendarWidgets.update(getApplication()) }
        mutableMessages.emit((if (backup.notes.isEmpty() && backup.tasks.isEmpty() && backup.templates.isEmpty()) t("%1\$s hinzugefügt", AppLocale.wrap(getApplication()).plural("%1\$s Termine", count)) else t("Hinzugefügt · Termine: %1\$s · Aufgaben: %2\$s · Notizen: %3\$s · Vorlagen: %4\$s", count, backup.tasks.size, database.notes().count() - notesBefore, backup.templates.size)) + (if (shiftsKept) "" else " · " + t("Schichtpläne nicht übernommen")) + if (skipped > 0) " · " + t("Anhänge übersprungen, Speicher voll: %1\$s", skipped) else "")
    }
    fun clearEventError() { mutableState.update { it.copy(eventError = null) } }
    private val saves = java.util.concurrent.atomic.AtomicInteger()
    private fun eventOperation(block: suspend () -> Unit) {
        clearEventError()
        saves.incrementAndGet(); mutableState.update { it.copy(saving = true) }
        operation {
            try { block() }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) {
                mutableState.update { it.copy(eventError = failure(error)) }
            }
            finally { saves.decrementAndGet(); mutableState.update { it.copy(saving = saves.get() > 0) } }
        }
    }
    fun clearCalendarError() { mutableState.update { it.copy(calendarError = null) } }
    fun saveCalendar(calendar: UserCalendar) = calendarOperation {
        calendarRepository.save(calendar) { t(it) }
        mutableState.update { it.copy(calendarCompletion = it.calendarCompletion + 1) }
        mutableMessages.emit(t("Kalender gespeichert"))
    }
    fun removeCalendar(source: Long, target: Long) = calendarOperation {
        val subscribed = database.subscriptions().subscribed(source)
        calendarRepository.removeAndMove(source, target)
        de.luma.calendar.widget.WidgetSettingsStore(getApplication()).replaceCalendar(source, target)
        val settings = mutableState.value.settings
        if (settings.defaultCalendarId == source) this.settings(settings.copy(defaultCalendarId = target))
        mutableState.update { it.copy(calendarCompletion = it.calendarCompletion + 1) }
        mutableMessages.emit(t(if (subscribed) "Abo entfernt" else "Kalender gelöscht. Termine wurden übernommen."))
    }
    fun defaultCalendar(id: Long) = operation {
        require(database.calendars().find(id) != null) { "Bitte einen vorhandenen Kalender wählen." }
        require(!database.subscriptions().subscribed(id)) { de.luma.calendar.data.SubscriptionRepository.READ_ONLY }
        settings(mutableState.value.settings.copy(defaultCalendarId = id))
    }
    private fun calendarOperation(block: suspend () -> Unit) {
        clearCalendarError()
        operation(durable = true) {
            try { block() }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) {
                mutableState.update { it.copy(calendarError = AppLocale.wrap(getApplication()).userError(error.message)) }
            }
        }
    }
    fun fetchHolidays(year: Int) = operation {
        val country = mutableState.value.settings.holidayCountry
        try { holidayStore.fetch(country, year) }
        catch (error: Exception) { if (error.message == HolidayStore.NO_YEAR) throw error; throw IllegalStateException(HolidayStore.FAILED, error) }
        mutableState.update { it.copy(holidays = holidayStore.read(), holidayLoad = if (it.holidayLoad.busy || year - LocalDate.now().year !in 0..1) it.holidayLoad else de.luma.calendar.integrations.SchoolLoad(), school = schoolStore.read(mutableState.value.settings), holidaysLoaded = true) }
        logged("Cannot update widgets") { CalendarWidgets.update(getApplication()) }
        mutableMessages.emit(t("Feiertage geladen"))
        autoHolidays(mutableState.value.settings)
    }
    fun importHolidays(uri: Uri) = operation {
        val stream = getApplication<Application>().contentResolver.openInputStream(uri) ?: error("Datei kann nicht geöffnet werden.")
        val skipped = holidayStore.importCalendarIcs(IcsFiles.decode(stream.use { de.luma.calendar.integrations.AttachmentStore.bounded(it, HolidayStore.MAX_BYTES) }), untitled = t("Ohne Titel"))
        val settings = mutableState.value.settings.copy(importedHolidays = true)
        settingsStore.write(settings)
        mutableState.update { it.copy(holidays = holidayStore.read(), settings = settings) }
        logged("Cannot update widgets") { CalendarWidgets.update(getApplication()) }
        mutableMessages.emit(if (skipped > 0) t("Feiertagsdatei importiert") + " · " + t("Nicht lesbar und übersprungen: %1\$s", skipped) else t("Feiertagsdatei importiert"))
    }
    fun removeHolidayImport() = operation {
        holidayStore.removeImport()
        mutableState.update { it.copy(holidays = holidayStore.read(), school = schoolStore.read(mutableState.value.settings), holidaysLoaded = true) }
        logged("Cannot update widgets") { CalendarWidgets.update(getApplication()) }
        mutableMessages.emit(t("Feiertagsdatei entfernt"))
    }
    private fun failure(error: Exception): String {
        val context = AppLocale.wrap(getApplication())
        return if (error.message?.let { it in LocalizedText.resources } != true && (error is java.io.IOException || error is SecurityException)) context.text("Datei kann nicht geöffnet werden.") else context.userError(error.message)
    }
    private inline fun <T> saving(uri: Uri, block: () -> T): T = getApplication<Application>().contentResolver.saving(uri, block)
    private fun output(uri: Uri): java.io.OutputStream = getApplication<Application>().contentResolver.openWritable(uri)
    private val operations = kotlinx.coroutines.sync.Mutex()
    override fun onCleared() {
        val scope = (getApplication<Application>() as? CalendarApplication)?.scope
        if (scope == null) mutableState.value.pendingArchive?.discard() else scope.launch { operations.withLock { mutableState.value.pendingArchive?.discard() } }
        super.onCleared()
    }
    private val queued = java.util.concurrent.atomic.AtomicInteger()
    private fun operation(durable: Boolean = false, block: suspend () -> Unit) {
        queued.incrementAndGet()
        mutableState.update { it.copy(busy = true) }
        viewModelScope.launch(Dispatchers.IO, if (durable) CoroutineStart.ATOMIC else CoroutineStart.DEFAULT) {
            try { if (durable) withContext(NonCancellable) { operations.withLock { block() } } else operations.withLock { block() } }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { mutableMessages.emit(failure(error)) }
            catch (_: OutOfMemoryError) { mutableMessages.emit(t("Die Datei ist zu groß.")) }
            finally { queued.decrementAndGet(); mutableState.update { it.copy(busy = queued.get() > 0) } }
        }
    }
}
class UndoNotice(val text: String, val action: (() -> Unit)?)
internal fun sharedFileProblem(context: android.content.Context, uri: Uri): String? {
    val resolver = context.contentResolver
    val mime = resolver.getType(uri)?.lowercase(java.util.Locale.ROOT) ?: return "Nicht unterstützter Dateityp."
    if (mime !in AttachmentStore.TYPES) return "Nur Bilder, PDF und Textdateien sind erlaubt."
    val size = resolver.query(uri, arrayOf(android.provider.OpenableColumns.SIZE), null, null, null)?.use { c -> if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else null }
        ?: runCatching { resolver.openAssetFileDescriptor(uri, "r")?.use { it.length } }.getOrNull()
    return if (size != null && size > AttachmentStore.MAX_FILE) "Die Datei ist zu groß." else null
}

private const val PICKER_TIME = 120_000L

internal fun sourceReloadNeeded(loaded: LocalDate?, loadedRevision: Any?, revision: Any?, date: LocalDate, visible: Boolean) =
    loaded == null || visible && (revision != loadedRevision || date < loaded.minusMonths(2) || date > loaded.plusMonths(2))

package de.luma.calendar.widget

import de.luma.calendar.reminders.launchAsync
import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.*
import android.content.*
import android.content.res.Configuration
import android.graphics.*
import android.net.Uri
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.RemoteViews
import androidx.room.withTransaction
import de.luma.calendar.*
import de.luma.calendar.data.*
import de.luma.calendar.i18n.*
import de.luma.calendar.integrations.DeviceCalendarSource
import de.luma.calendar.integrations.SourceStatus
import de.luma.calendar.model.*
import de.luma.calendar.ui.deepAccent
import de.luma.calendar.ui.on
import de.luma.calendar.ui.readableAccent
import de.luma.calendar.ui.textOnAccent
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.*
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.WeekFields

open class CalendarWidget : AppWidgetProvider() {
    override fun onDeleted(context: Context, ids: IntArray) { CalendarWidgets.discard(ids); ids.forEach { WidgetSettingsStore(context).remove(it) } }
    override fun onDisabled(context: Context) = refresh(context)
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) { CalendarWidgets.forget(ids); refresh(context) }
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) { CalendarWidgets.forget(intArrayOf(id)); refresh(context) }
    private fun refresh(context: Context) = launchAsync(context) { logged("Cannot update widgets") { CalendarWidgets.update(context) } }
}
class WidgetClockReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0)
        when (intent.action) {
            CalendarWidgets.MONTH -> WidgetSettingsStore(context).move(id, intent.getIntExtra("months", 0))
            CalendarWidgets.WEEK -> WidgetSettingsStore(context).moveWeek(id, intent.getIntExtra("weeks", 0))
            CalendarWidgets.TASK, CalendarWidgets.ITEM, CalendarWidgets.STEP -> Unit
            CalendarWidgets.EXPAND -> WidgetSettingsStore(context).expand(id, intent.getLongExtra("expand", 0))
            Intent.ACTION_LOCALE_CHANGED -> CalendarWidgets.forgetAll()
            null -> Unit
            else -> return
        }
        launchAsync(context) {
            logged("Cannot update widgets") {
                if (intent.action == CalendarWidgets.TASK) CalendarWidgets.completeTask(context, intent.getLongExtra("task", 0), intent.getStringExtra("due"))
                else if (intent.action == CalendarWidgets.ITEM) CalendarWidgets.checkItem(context, intent.getLongExtra("itemNote", 0), intent.getStringExtra("item").orEmpty(), intent.getBooleanExtra("checked", false))
                else if (intent.action == CalendarWidgets.STEP) CalendarWidgets.checkStep(context, intent.getLongExtra("stepTask", 0), intent.getStringExtra("step").orEmpty(), intent.getBooleanExtra("checked", false), intent.getStringExtra("due"))
                else CalendarWidgets.update(context)
            }
        }
    }
}
class AgendaWidget : CalendarWidget()
class MonthWidget : CalendarWidget()
class NextWidget : CalendarWidget()
class CountdownWidget : CalendarWidget()
class WidgetSourceJob : android.app.job.JobService() {
    override fun onStartJob(params: android.app.job.JobParameters): Boolean {
        val context = applicationContext
        (context as CalendarApplication).scope.launch {
            try { logged("Cannot update widgets") { CalendarWidgets.update(context) } }
            finally { jobFinished(params, false); logged("Cannot watch calendar changes") { CalendarWidgets.watchSources(context, CalendarWidgets.sourcesNeeded(context), renew = true) } }
        }
        return true
    }
    override fun onStopJob(params: android.app.job.JobParameters) = false
}

internal class WidgetData(val settings: AppSettings, val events: List<Event>, val calendars: List<UserCalendar>, val exceptions: List<EventException>,
    val tasks: List<CalendarTask>, val categories: List<EventCategory>, val sources: List<DeviceCalendarSource>, val shifts: Boolean, val plans: List<ShiftPlan> = emptyList(), val notes: List<CalendarNote> = emptyList()) {
    fun unavailable(options: WidgetSettings) = sources.any { it.status != SourceStatus.READY && (options.calendars == null || it.calendar.displayId in options.calendars) }
    val fingerprint: Int by lazy { java.util.Objects.hash(settings, events, calendars, exceptions, tasks, categories, sources.map { it.calendar.displayId to it.status }, plans, notes) }
}

internal data class WidgetZones(val top: List<WidgetPart>, val left: List<WidgetPart> = emptyList(), val right: List<WidgetPart> = emptyList(), val side: List<WidgetPart> = emptyList()) {
    val all get() = top + left + right + side
    fun tidy(): WidgetZones {
        val first = left.ifEmpty { right }; val second = if (left.isEmpty()) emptyList() else right
        return if (top.isEmpty() && first.isEmpty()) WidgetZones(side) else if (second.isEmpty()) WidgetZones(top + first, side = side) else WidgetZones(top, first, second, side)
    }
}

object CalendarWidgets {
    private val barLayouts = listOf(R.layout.widget_bar_1, R.layout.widget_bar_2, R.layout.widget_bar_3, R.layout.widget_bar_4, R.layout.widget_bar_5, R.layout.widget_bar_6, R.layout.widget_bar_7)
    internal fun listTasks(tasks: List<CalendarTask>, current: Boolean, from: LocalDate, end: LocalDate): List<CalendarTask> = tasks.filter { task ->
        !task.completed && task.due?.let(LocalDate::parse).let { due -> if (current) due == null || due < end else due != null && due >= from && due < end }
    }.sortedWith(compareBy<CalendarTask, LocalDate?>(nullsLast()) { it.due?.let(LocalDate::parse) }.thenBy { !it.important })
    const val MONTH = "de.luma.calendar.widget.MONTH"
    const val WEEK = "de.luma.calendar.widget.WEEK"
    const val TASK = "de.luma.calendar.widget.TASK"
    const val ITEM = "de.luma.calendar.widget.ITEM"
    const val STEP = "de.luma.calendar.widget.STEP"
    const val EXPAND = "de.luma.calendar.widget.EXPAND"
    private const val SOURCE_JOB = 0x6A1D0001
    private const val FADED_FILL = 52
    private const val FADED_TEXT = 130
    private const val FADED_NUMBER = 100
    private const val MAX_ROWS = 30
    internal const val MAX_LINES = 60
    internal const val NOTE_PICTURES = 6
    private const val LARGE_NOTE = 14
    private const val NOTE_LINE = 160
    private const val NOTE_ROOM = 20_000
    internal const val MAX_BYTES = 400_000
    private const val TILE_WIDTH = 96
    internal const val NOTE_PICTURE_SIDE = 96
    private val updateMutex = Mutex()
    private val drawn = java.util.concurrent.ConcurrentHashMap<Int, Int>()
    fun forget(ids: IntArray) = ids.forEach { drawn.remove(it) }
    internal fun discard(ids: IntArray) { forget(ids); ids.forEach(WidgetRows::forget) }
    fun forgetAll() = drawn.clear()
    internal fun openIntent(context: Context, date: LocalDate, eventId: Long = -1, add: Boolean = false, occurrenceKey: String? = null, page: String? = null, noteId: Long = -1, note: Boolean = false, task: Boolean = false, checklist: Boolean = false, taskId: Long = -1): Intent =
        Intent(context, MainActivity::class.java).setData(Uri.parse("luma://widget/$date/$eventId/$add/${Uri.encode(occurrenceKey.orEmpty())}/${page.orEmpty()}/$noteId/$note" + if (task) "/task" else if (checklist) "/checklist" else if (taskId > 0) "/task/$taskId" else ""))
            .putExtra("date", date.toString()).putExtra("eventId", eventId).putExtra("add", add).putExtra("occurrenceKey", occurrenceKey).putExtra("page", page).also { if (noteId > 0) it.putExtra("noteId", noteId); if (note) it.putExtra("note", true); if (task) it.putExtra("newTask", true); if (checklist) it.putExtra("checklist", true); if (taskId > 0) it.putExtra("taskId", taskId) }
    internal fun open(context: Context, date: LocalDate, eventId: Long = -1, add: Boolean = false, occurrenceKey: String? = null, page: String? = null, noteId: Long = -1, note: Boolean = false, task: Boolean = false, checklist: Boolean = false): PendingIntent = PendingIntent.getActivity(context, 0,
        openIntent(context, date, eventId, add, occurrenceKey, page, noteId, note, task, checklist), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    private fun press(context: Context, button: WidgetButton, today: LocalDate, day: LocalDate): PendingIntent = when (button) {
        WidgetButton.TODAY -> open(context, today, page = "overview"); WidgetButton.CALENDAR -> open(context, today); WidgetButton.NOTES -> open(context, today, page = "notes"); WidgetButton.TASKS -> open(context, today, page = "tasks")
        WidgetButton.SEARCH -> open(context, today, page = "search"); WidgetButton.SHIFTS -> open(context, today, page = "shifts"); WidgetButton.SETTINGS -> open(context, today, page = "settings")
        WidgetButton.NEW_EVENT -> open(context, day, add = true); WidgetButton.NEW_NOTE -> open(context, today, note = true)
        WidgetButton.NEW_CHECKLIST -> open(context, today, note = true, checklist = true); WidgetButton.NEW_TASK -> open(context, today, page = "tasks", task = true)
    }
    internal fun navigate(context: Context, id: Int, amount: Int, week: Boolean = false): PendingIntent = PendingIntent.getBroadcast(context, id,
        Intent(context, WidgetClockReceiver::class.java).setAction(if (week) WEEK else MONTH).setData(Uri.parse("luma://widget-${if (week) "week" else "month"}/$id/$amount"))
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id).putExtra(if (week) "weeks" else "months", amount), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    internal fun setupIntent(context: Context, id: Int): Intent = Intent(context, WidgetConfigurationActivity::class.java).setData(Uri.parse("luma://widget-setup/$id")).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NEW_DOCUMENT)
    private fun configure(context: Context, id: Int): PendingIntent = PendingIntent.getActivity(context, id, setupIntent(context, id), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun midnight(context: Context): PendingIntent = PendingIntent.getBroadcast(context, 0, Intent(context, WidgetClockReceiver::class.java).setData(Uri.parse("luma://widget-clock")), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    internal fun nextMidnight(now: ZonedDateTime): Instant = now.toLocalDate().plusDays(1).atStartOfDay(now.zone).toInstant()
    internal fun nextRefresh(now: ZonedDateTime, ends: List<Instant>): Instant = minOf(nextMidnight(now), ends.filter { it > now.toInstant() }.minOrNull() ?: Instant.MAX)
    private fun clock(context: Context, at: Instant?) {
        val alarm = context.getSystemService(AlarmManager::class.java)
        if (at == null) alarm.cancel(midnight(context))
        else if (de.luma.calendar.reminders.ReminderScheduler.precise(context)) alarm.setExact(AlarmManager.RTC, at.toEpochMilli(), midnight(context))
        else alarm.setWindow(AlarmManager.RTC, at.toEpochMilli(), 10 * 60_000L, midnight(context))
    }
    internal fun sourcesNeeded(context: Context, widgets: Boolean = WidgetKind.entries.any { it.placed(context).isNotEmpty() }): Boolean {
        return widgets && de.luma.calendar.integrations.DeviceCalendarSources.allowed(context) && de.luma.calendar.integrations.DeviceCalendarLinksStore(context).read().isNotEmpty()
    }
    internal fun watchSources(context: Context, active: Boolean, renew: Boolean = false) {
        val scheduler = context.getSystemService(android.app.job.JobScheduler::class.java) ?: return
        if (!active) { if (scheduler.getPendingJob(SOURCE_JOB) != null) scheduler.cancel(SOURCE_JOB); return }
        if (!renew && scheduler.getPendingJob(SOURCE_JOB) != null) return
        scheduler.schedule(android.app.job.JobInfo.Builder(SOURCE_JOB, ComponentName(context, WidgetSourceJob::class.java))
            .addTriggerContentUri(android.app.job.JobInfo.TriggerContentUri(android.provider.CalendarContract.CONTENT_URI, android.app.job.JobInfo.TriggerContentUri.FLAG_NOTIFY_FOR_DESCENDANTS))
            .setTriggerContentUpdateDelay(3_000).setTriggerContentMaxDelay(60_000).build())
    }
    internal suspend fun completeTask(context: Context, id: Long, due: String?): Boolean {
        val db = CalendarDatabase.get(context)
        val done = db.withTransaction {
            val current = db.tasks().find(id)
            if (current == null || current.completed || current.due != due) false else db.tasks().update(current.finish()) == 1
        }
        if (done) logged("Cannot schedule extra reminders") { de.luma.calendar.reminders.ExtraReminderScheduler.rebuild(context) }
        update(context)
        return done
    }
    internal suspend fun checkItem(context: Context, note: Long, item: String, checked: Boolean): Boolean {
        val done = NoteRepository(CalendarDatabase.get(context)).checkItem(note, item, checked)
        update(context)
        return done
    }
    internal suspend fun checkStep(context: Context, task: Long, step: String, checked: Boolean, due: String?): Boolean {
        val db = CalendarDatabase.get(context)
        val done = db.withTransaction {
            val current = db.tasks().find(task)?.takeIf { !it.completed && it.due == due && it.steps.any { item -> item.id == step && item.checked != checked } }
            current != null && db.tasks().update(current.copy(steps = current.steps.map { if (it.id == step) it.copy(checked = checked) else it })) == 1
        }
        update(context)
        return done
    }
    internal fun size(options: Bundle, landscape: Boolean, monthProvider: Boolean): Pair<Int, Int> {
        fun dp(primary: String, fallback: String, default: Int) = options.getInt(primary, 0).takeIf { it > 0 } ?: options.getInt(fallback, 0).takeIf { it > 0 } ?: default
        val width = dp(if (landscape) AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH else AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 320)
        val height = dp(if (landscape) AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT else AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, if (monthProvider) 350 else 220)
        return width.coerceIn(120, 900) to height.coerceIn(40, 900)
    }
    private val surfaces = intArrayOf(R.drawable.widget_surface_0, R.drawable.widget_surface_4, R.drawable.widget_surface_8, R.drawable.widget_surface_12, R.drawable.widget_surface_16,
        R.drawable.widget_surface_20, R.drawable.widget_surface_24, R.drawable.widget_surface_28, R.drawable.widget_surface_32)
    internal fun surfaceResource(corners: Int) = surfaces[((corners + 2) / 4).coerceIn(0, surfaces.size - 1)]
    internal fun effectiveLayout(options: WidgetSettings, monthProvider: Boolean) = if (options.layout != WidgetLayout.DEFAULT) options.layout else if (monthProvider) WidgetLayout.MONTH_AGENDA else WidgetLayout.AGENDA
    internal fun zones(options: WidgetSettings, monthProvider: Boolean, width: Int = 0, height: Int = 1): WidgetZones {
        var zones = (options.left?.let { WidgetZones(options.top, it, options.right, options.side) } ?: when (effectiveLayout(options, monthProvider)) {
            WidgetLayout.MONTH -> WidgetZones(listOf(WidgetPart.MONTH))
            WidgetLayout.MONTH_AGENDA -> if (width >= 420 && width * 10 >= height * 14) WidgetZones(emptyList(), listOf(WidgetPart.MONTH), listOf(WidgetPart.EVENTS)) else WidgetZones(listOf(WidgetPart.MONTH, WidgetPart.EVENTS))
            WidgetLayout.WEEK -> WidgetZones(listOf(WidgetPart.WEEK, WidgetPart.EVENTS))
            else -> WidgetZones(listOf(WidgetPart.EVENTS))
        }).tidy()
        if (width <= 0) return zones
        val inner = width - 40
        fun need(parts: List<WidgetPart>) = if (parts.any { it.calendar }) 220 else 110
        if (zones.side.isNotEmpty()) {
            val side = inner * sideRatioOf(options) / 100
            if (side < need(zones.side) || inner - side < need(zones.top + zones.left + zones.right)) {
                val (calendar, lists) = (zones.top + zones.side).partition { it.calendar }
                val besides = zones.side.filterNot { it.calendar }
                zones = (if (zones.left.isEmpty()) WidgetZones(calendar, lists - besides.toSet(), besides) else WidgetZones(calendar + (lists - besides.toSet()), zones.left, zones.right + besides)).tidy()
            }
        }
        if (zones.right.isNotEmpty()) {
            val room = if (zones.side.isEmpty()) inner else inner * (100 - sideRatioOf(options)) / 100
            val first = room * ratioOf(options) / 100
            if (zones.left.any { it.calendar } && first < 220 || zones.right.any { it.calendar } && room - first < 220) {
                val (calendar, lists) = zones.left.partition { it.calendar }; val (other, rest) = zones.right.partition { it.calendar }
                zones = WidgetZones(zones.top + calendar + other, lists, rest, zones.side).tidy()
            }
            if (zones.right.isNotEmpty() && minOf(first, room - first) < 110) zones = WidgetZones(zones.top + zones.left + zones.right, side = zones.side)
        }
        return zones
    }
    internal fun partsOf(options: WidgetSettings, monthProvider: Boolean) = zones(options, monthProvider).all
    internal fun ratioOf(options: WidgetSettings) = if (options.left == null) 60 else listOf(40, 50, 60).minBy { kotlin.math.abs(it - options.ratio) }
    internal fun sideRatioOf(options: WidgetSettings) = listOf(30, 40, 50).minBy { kotlin.math.abs(it - options.sideRatio) }
    private val grids = mapOf(40 to intArrayOf(R.layout.widget_grid_40_30, R.layout.widget_grid_40_40, R.layout.widget_grid_40_50), 50 to intArrayOf(R.layout.widget_grid_50_30, R.layout.widget_grid_50_40, R.layout.widget_grid_50_50),
        60 to intArrayOf(R.layout.widget_grid_60_30, R.layout.widget_grid_60_40, R.layout.widget_grid_60_50))
    private class Slot(val title: Int, val box: Int, val list: Int)
    private val topSlots = listOf(Slot(R.id.widget_title_m1, R.id.widget_box_m1, R.id.widget_list_m1), Slot(R.id.widget_title_m2, R.id.widget_box_m2, R.id.widget_list_m2), Slot(R.id.widget_title_m3, R.id.widget_box_m3, R.id.widget_list_m3), Slot(R.id.widget_title_m4, R.id.widget_box_m4, R.id.widget_list_m4))
    private val leftSlots = listOf(Slot(R.id.widget_title_a1, R.id.widget_box_a1, R.id.widget_list_a1), Slot(R.id.widget_title_a2, R.id.widget_box_a2, R.id.widget_list_a2), Slot(R.id.widget_title_a3, R.id.widget_box_a3, R.id.widget_list_a3))
    private val rightSlots = listOf(Slot(R.id.widget_title_b1, R.id.widget_box_b1, R.id.widget_list_b1), Slot(R.id.widget_title_b2, R.id.widget_box_b2, R.id.widget_list_b2), Slot(R.id.widget_title_b3, R.id.widget_box_b3, R.id.widget_list_b3))
    private val sideSlots = listOf(Slot(R.id.widget_title_c1, R.id.widget_box_c1, R.id.widget_list_c1), Slot(R.id.widget_title_c2, R.id.widget_box_c2, R.id.widget_list_c2), Slot(R.id.widget_title_c3, R.id.widget_box_c3, R.id.widget_list_c3))
    internal fun effectiveShiftStyle(options: WidgetSettings, settings: AppSettings) = if (options.shiftStyle != WidgetShiftStyle.APP) options.shiftStyle else when (settings.shiftStyle) {
        ShiftStyle.CHIP -> WidgetShiftStyle.CHIP; ShiftStyle.TINT -> WidgetShiftStyle.TINT; ShiftStyle.CODE -> WidgetShiftStyle.CODE
    }
    internal fun shiftCode(event: Event, plans: List<ShiftPlan>): String {
        val key = ShiftEngine.CALENDAR_BASE - event.calendarId
        return plans.firstOrNull { it.id == key / 100 }?.types?.getOrNull((key % 100).toInt())?.short ?: event.title.take(2)
    }
    internal fun dayLabel(context: Context, date: LocalDate, today: LocalDate, locale: java.util.Locale): String = when (date) {
        today -> context.text("Heute")
        today.plusDays(1) -> context.text("Morgen")
        else -> date.format(Formats.pattern(locale, "EEEddMM"))
    }
    internal fun isMonthProvider(context: Context, id: Int) = WidgetKind.of(context, id) == WidgetKind.MONTH
    internal fun reconfigurable(sdk: Int = android.os.Build.VERSION.SDK_INT) = sdk >= 31
    internal fun countdownWindow() = listOf(YearMonth.now().plusMonths(12))

    internal fun readWindow(shown: List<YearMonth>, today: LocalDate): Pair<LocalDate, LocalDate> {
        val until = maxOf(shown.max().plusMonths(1).atDay(1).plusDays(14), today.plusMonths(3).plusDays(1), shown.max().atDay(1).plusDays(91))
        return maxOf(shown.min().atDay(1).minusDays(7), until.minusYears(3).plusDays(1)) to until
    }

    internal suspend fun load(context: Context, months: List<YearMonth>): WidgetData {
        val local = AppLocale.wrap(context)
        val today = LocalDate.now()
        val shown = months + YearMonth.from(today)
        val (from, until) = readWindow(shown, today)
        val settings = SettingsStore(local).read()
        val db = CalendarDatabase.get(context)
        val (snapshot, notes) = db.withTransaction { CalendarSnapshot(db.events().all(), db.calendars().all(), db.exceptions().all(), db.tasks().all(), emptyList(), categories = db.categories().all()) to db.notes().all() }
        val linked = de.luma.calendar.integrations.DeviceCalendarSources.read(context, from, until)
        val plans = ShiftStore(context).read()
        val locale = local.resources.configuration.locales[0]
        val events = snapshot.events + linked.events + HolidayStore(local).read().events(settings, locale) + de.luma.calendar.integrations.SchoolHolidays(local).read(settings).events(settings, locale) + ShiftEngine.events(plans, from, until)
        return WidgetData(settings, events, snapshot.calendars + linked.calendars + ShiftEngine.calendars(plans), snapshot.exceptions, snapshot.tasks, snapshot.categories, linked.sources, ShiftEngine.own(plans).isNotEmpty(), plans, notes)
    }

    private val requests = java.util.concurrent.atomic.AtomicLong()
    private var covered = 0L
    private fun both(options: Bundle, monthProvider: Boolean, views: (Pair<Int, Int>, Int) -> RemoteViews): Pair<Any, () -> RemoteViews> {
        val portrait = size(options, false, monthProvider); val landscape = size(options, true, monthProvider)
        return (portrait to landscape) to { fitted { thin -> if (portrait == landscape) views(portrait, thin) else RemoteViews(views(landscape, thin), views(portrait, thin)) } }
    }
    internal fun bytes(views: RemoteViews): Int { val parcel = android.os.Parcel.obtain(); try { views.writeToParcel(parcel, 0); return parcel.dataSize() } finally { parcel.recycle() } }
    internal fun fitted(build: (Int) -> RemoteViews): RemoteViews { for (thin in 1..4) { val made = build(thin); if (bytes(made) <= MAX_BYTES) return made }; return build(8) }
    suspend fun update(context: Context) {
        val request = requests.incrementAndGet()
        updateMutex.withLock {
            if (covered >= request) return
            val start = requests.get()
            draw(context)
            covered = start
        }
    }
    private suspend fun draw(context: Context) {
        val local = AppLocale.wrap(context)
        val manager = AppWidgetManager.getInstance(context.applicationContext)
        val placed = WidgetKind.entries.associateWith { it.placed(context).toList() }
        val countdown = placed.getValue(WidgetKind.COUNTDOWN)
        val calendar = (placed - WidgetKind.COUNTDOWN).flatMap { (kind, ids) -> ids.map { it to kind } }
        val now = ZonedDateTime.now()
        val today = now.toLocalDate()
        val configuration = local.resources.configuration
        val appearance = java.util.Objects.hash(configuration.uiMode, configuration.locales.toLanguageTags(), configuration.fontScale, ChipTitles.bold(configuration), configuration.densityDpi, Formats.is24Hour(local), now.zone, System.identityHashCode(manager))
        var refresh: Instant? = if (calendar.isNotEmpty() || countdown.isNotEmpty()) nextMidnight(now) else null
        val store = WidgetSettingsStore(context)
        var followsSystem = false
        fun show(id: Int, key: Int, views: () -> RemoteViews) {
            if (drawn[id] == key) return
            runCatching { WidgetRows.forget(id); manager.updateAppWidget(id, views()); drawn[id] = key; WidgetRows.changed(manager, id) }.onFailure { android.util.Log.e("GimboCalendar", "Cannot draw widget $id", it) }
        }
        try {
        val calendarMonths = calendar.flatMap { (id, _) -> listOf(store.month(id), YearMonth.from(store.week(id))) }
        val combined = calendarMonths + countdownWindow()
        val shared = if (calendar.isNotEmpty() && countdown.isNotEmpty() && combined.min().plusMonths(22) >= combined.max()) load(context, combined) else null
        if (calendar.isNotEmpty()) {
            val data = shared ?: load(context, calendarMonths)
            val lists = calendar.any { (id, kind) -> WidgetPart.EVENTS in partsOf(store.read(id, kind.defaults), kind == WidgetKind.MONTH) }
            if (lists) refresh = nextRefresh(now, EventEngine.occurrences(data.events, today, today.plusDays(1), exceptions = data.exceptions, filterEvent = { !it.allDay && !ShiftEngine.isShift(it) }).map { it.end.toInstant() })
            if (data.settings.theme == ThemeMode.SYSTEM) followsSystem = true
            val base = java.util.Objects.hash(data.fingerprint, today, refresh, appearance)
            calendar.forEach { (id, kind) ->
                val monthProvider = kind == WidgetKind.MONTH
                val options = store.read(id, kind.defaults)
                val shown = store.month(id); val week = store.week(id)
                val unavailable = data.unavailable(options); val expanded = store.expanded(id)
                val (sizes, views) = both(manager.getAppWidgetOptions(id) ?: Bundle(), monthProvider) { size, thin ->
                    render(local, id, monthProvider, data.settings, data.events, data.calendars, data.exceptions, data.tasks, unavailable, data.categories, options, size, shown, week, data.plans, data.notes, expanded = expanded, thin = thin).views
                }
                show(id, java.util.Objects.hash(base, options, sizes, shown, week, monthProvider, expanded), views)
            }
        }
        if (countdown.isNotEmpty()) {
            val data = shared ?: load(context, countdownWindow())
            if (data.settings.theme == ThemeMode.SYSTEM) followsSystem = true
            countdown.forEach { id ->
                val options = store.read(id)
                val (sizes, views) = both(manager.getAppWidgetOptions(id) ?: Bundle(), false) { size, _ -> renderCountdown(local, id, data.settings, data.events, data.exceptions, options, size, today) }
                show(id, java.util.Objects.hash(data.fingerprint, today, appearance, options, sizes), views)
            }
        }
        } finally {
            clock(context, if (followsSystem) refresh?.let { minOf(it, now.toInstant().plusSeconds(3600)) } else refresh)
        }
        watchSources(context, sourcesNeeded(context, calendar.isNotEmpty() || countdown.isNotEmpty()))
    }

    internal fun countdownTarget(options: WidgetSettings, events: List<Event>, exceptions: List<EventException>, today: LocalDate = LocalDate.now()): Pair<String, LocalDate>? {
        val zone = ZoneId.systemDefault()
        val renamed = options.copy(countdownTitle = events.firstOrNull { it.id == options.countdownEvent && it.category == Category.HOLIDAY }?.title ?: options.countdownTitle)
        val matches = events.filter { countdownMatches(options, it) || countdownMatches(renamed, it) }
        val next = if (matches.isEmpty()) null else EventEngine.occurrences(matches, today, today.plusYears(5), exceptions = exceptions).firstOrNull { it.start.withZoneSameInstant(zone).toLocalDate() >= today }
        return next?.let { it.title to it.start.withZoneSameInstant(zone).toLocalDate() } ?: options.countdownDate?.let { options.countdownTitle to LocalDate.parse(it) }
    }
    internal fun countdownMatches(options: WidgetSettings, event: Event) = options.countdownEvent.let { id ->
        id != null && (event.id == id || id < 0 && event.id < 0 && event.title == options.countdownTitle && event.calendarId == options.countdownCalendar)
    }
    internal fun countdownLabel(context: Context, days: Long): String = when {
        days < 0 -> context.text("Vorbei")
        days == 0L -> context.text("Heute!")
        days == 1L -> context.text("Morgen")
        else -> context.text("Noch %1\$s Tage", days)
    }
    private data class Look(val lightInk: Boolean, val foreground: Int, val background: Int, val accent: Int, val weekend: Int, val plainAccent: Boolean)
    private fun look(configuration: Configuration, settings: AppSettings, options: WidgetSettings): Look {
        val appDark = settings.theme == ThemeMode.DARK || settings.theme == ThemeMode.SYSTEM && configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        val dark = options.palette == WidgetPalette.DARK || options.palette == WidgetPalette.SYSTEM && appDark
        val background = options.background?.toInt() ?: if (dark) Color.rgb(29, 29, 36) else Color.WHITE
        val darkSurface = if (options.background != null) textOnAccent(background or 0xFF000000.toInt()) == Color.WHITE else dark
        val foreground = options.foregroundColor?.toInt() ?: if (options.ink == WidgetInk.LIGHT || options.ink == WidgetInk.AUTO && darkSurface) Color.rgb(244, 244, 250) else Color.rgb(20, 24, 31)
        val lightInk = Color.luminance(foreground) > .5f
        val plain = options.opacity < 70 || options.ink != WidgetInk.AUTO || options.foregroundColor != null
        val accent = options.accentColor?.toInt() ?: if (plain) foreground else readableAccent(if (darkSurface) settings.accent.toInt() else deepAccent(settings.accent.toInt()), background)
        val weekend = options.weekendColor?.toInt() ?: if (lightInk) Color.rgb(255, 154, 92) else Color.rgb(196, 82, 24)
        return Look(lightInk, foreground, background, accent, weekend, plain && options.accentColor == null)
    }
    private fun surface(views: RemoteViews, background: Int, options: WidgetSettings) {
        views.setViewVisibility(R.id.widget_surface, if (options.opacity == 0) View.GONE else View.VISIBLE)
        views.setImageViewResource(R.id.widget_surface, surfaceResource(options.corners))
        views.setInt(R.id.widget_surface, "setColorFilter", background or 0xFF000000.toInt())
        views.setInt(R.id.widget_surface, "setImageAlpha", options.opacity * 255 / 100)
    }

    internal fun renderCountdown(context: Context, id: Int, settings: AppSettings, events: List<Event>, exceptions: List<EventException>, options: WidgetSettings = WidgetSettingsStore(context).read(id),
        size: Pair<Int, Int>? = null, today: LocalDate = LocalDate.now(), sdk: Int = android.os.Build.VERSION.SDK_INT): RemoteViews {
        val configuration = context.resources.configuration
        val (width, height) = size ?: size(AppWidgetManager.getInstance(context).getAppWidgetOptions(id) ?: Bundle(), configuration.orientation == Configuration.ORIENTATION_LANDSCAPE, false)
        val (_, foreground, background, accent) = look(configuration, settings, options)
        val headline = options.headerScale / 100f
        val views = RemoteViews(context.packageName, R.layout.countdown_widget)
        surface(views, background, options)
        val locale = configuration.locales[0]
        val target = countdownTarget(options, events, exceptions, today)
        val label = if (target == null) context.text("Countdown") else countdownLabel(context, ChronoUnit.DAYS.between(today, target.second))
        val title = target?.first?.ifBlank { context.text("Countdown") } ?: context.text("Tippen, um ein Ziel zu wählen")
        val date = target?.second?.format(Formats.mediumDate(locale)).orEmpty()
        val compact = height < 110
        val pad = if (compact) 8 else 14
        val scale = options.textScale / 100f
        val room = (height - pad * 2) / configuration.fontScale
        val big = minOf((room * if (compact) .42f else .3f).coerceIn(14f, 40f), (width - pad * 2) / (.6f * maxOf(6, label.length)) / configuration.fontScale) * scale
        val small = (big / scale * .45f).coerceIn(11f, 18f) * headline
        val density = context.resources.displayMetrics.density
        views.setViewPadding(R.id.widget_content, (pad * density).toInt(), (pad * density).toInt(), (pad * density).toInt(), (pad * density).toInt())
        views.setTextViewText(R.id.countdown_value, label)
        views.setTextViewText(R.id.countdown_title, if (compact && date.isNotEmpty()) "$title · $date" else title)
        views.setTextViewText(R.id.countdown_date, date)
        views.setViewVisibility(R.id.countdown_date, if (compact || date.isEmpty()) View.GONE else View.VISIBLE)
        views.setTextViewTextSize(R.id.countdown_value, TypedValue.COMPLEX_UNIT_SP, big)
        views.setTextViewTextSize(R.id.countdown_title, TypedValue.COMPLEX_UNIT_SP, small)
        views.setTextViewTextSize(R.id.countdown_date, TypedValue.COMPLEX_UNIT_SP, small * .85f)
        views.setInt(R.id.countdown_title, "setMaxLines", if (compact) 1 else 2)
        views.setTextColor(R.id.countdown_value, accent)
        views.setTextColor(R.id.countdown_title, foreground)
        views.setTextColor(R.id.countdown_date, Color.argb(190, Color.red(foreground), Color.green(foreground), Color.blue(foreground)))
        views.setContentDescription(R.id.widget_root, listOf(label, title, date).filter { it.isNotEmpty() }.joinToString(", "))
        views.setOnClickPendingIntent(R.id.widget_root, if (target == null || target.second < today) configure(context, id) else open(context, target.second))
        if (!reconfigurable(sdk)) views.setOnClickPendingIntent(R.id.countdown_title, configure(context, id))
        return views
    }

    internal fun render(context: Context, id: Int, monthProvider: Boolean, settings: AppSettings, events: List<Event>, calendars: List<UserCalendar>, exceptions: List<EventException>, tasks: List<CalendarTask>, unavailable: Boolean,
        categories: List<EventCategory> = emptyList(), options: WidgetSettings = WidgetSettingsStore(context).read(id), size: Pair<Int, Int>? = null, shown: YearMonth = WidgetSettingsStore(context).month(id),
        week: LocalDate = WidgetSettingsStore(context).week(id), plans: List<ShiftPlan> = emptyList(), notes: List<CalendarNote> = emptyList(), sdk: Int = android.os.Build.VERSION.SDK_INT, preview: Boolean = false, expanded: Set<Long> = WidgetSettingsStore(context).expanded(id), thin: Int = 1): WidgetFrame {
        val maxRows = MAX_ROWS / thin; val maxLines = MAX_LINES / thin
        val pinned = !reconfigurable(sdk)
        val given = options
        val chosen = if (given.noteMode == WidgetNotes.ONE) notes.firstOrNull { it.id == given.noteId && !it.archived } else null
        @Suppress("NAME_SHADOWING") val options = if (chosen == null || given.background != null || given.palette != WidgetPalette.SYSTEM || partsOf(given, monthProvider).singleOrNull() != WidgetPart.NOTES) given
            else (chosen.color or 0xFF000000).let { color -> given.copy(background = color, foregroundColor = given.foregroundColor ?: (textOnAccent(color.toInt()).toLong() and 0xFFFFFFFF), accentColor = given.accentColor ?: (textOnAccent(color.toInt()).toLong() and 0xFFFFFFFF)) }
        val configuration = context.resources.configuration
        val (width, height) = size ?: size(AppWidgetManager.getInstance(context).getAppWidgetOptions(id) ?: Bundle(), configuration.orientation == Configuration.ORIENTATION_LANDSCAPE, monthProvider)
        val (lightInk, foreground, background, accent, weekend, plainAccent) = look(configuration, settings, options)
        val weekendDays = de.luma.calendar.ui.weekendDays(configuration.locales[0])
        fun dim(color: Int, alpha: Int) = Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))
        fun paint(event: Event) = (categories.firstOrNull { it.id == event.categoryId }?.color ?: event.calendarColor(calendars)).toInt()
        val solid = options.opacity >= 70
        fun ink(area: TextArea, base: Int?, automatic: Int): Int = options.inks[area]?.toInt()?.let { if (base == null) it else options.inks.on(area, base) } ?: automatic
        val surface = background.takeIf { solid }
        val headerInk = ink(TextArea.HEADER, surface, accent)
        val zones = zones(options, monthProvider, width, height)
        val parts = zones.all
        val only = parts.singleOrNull()
        val calendarPart = parts.firstOrNull { it.calendar }
        val showMonth = calendarPart == WidgetPart.MONTH
        val showWeek = calendarPart == WidgetPart.WEEK
        val listCount = parts.count { !it.calendar }
        val shiftStyle = effectiveShiftStyle(options, settings)
        val today = LocalDate.now()
        val zone = ZoneId.systemDefault()
        fun weekStart(date: LocalDate) = de.luma.calendar.ui.weekStart(date, settings.mondayFirst)
        val current = if (showMonth) shown == YearMonth.from(today) else !showWeek || weekStart(week) == weekStart(today)
        val first = if (showMonth) shown.atDay(1) else if (current) today.withDayOfMonth(1) else weekStart(week)
        val locale = configuration.locales[0]
        val time = Formats.time(context, locale)
        val listStart = if (current) today else first
        val legacyDay = options.left == null && effectiveLayout(options, monthProvider) == WidgetLayout.DAY
        val end = if (legacyDay) listStart.plusDays(1) else listStart.plusDays(if (showWeek) 7 else options.horizon.toLong())
        val views = RemoteViews(context.packageName, grids.getValue(ratioOf(options))[sideRatioOf(options) / 10 - 3])
        surface(views, background, options)
        val density = context.resources.displayMetrics.density
        fun px(dp: Float) = (dp * density).toInt()
        val font = configuration.fontScale
        val pad = if (height < 240 || width < 200) 8 else if (options.density == WidgetDensity.COMPACT) 10 else 14
        val scale = options.textScale / 100f * font
        val listScale = options.listScale / 100f
        val headScale = options.headerScale / 100f * font
        val rowHeight = (maxOf(48f, (if (options.density == WidgetDensity.COMPACT) 48 else 54) * listScale) * font).toInt() + ((options.titleLines - 1) * 18 * listScale * font).toInt()
        val shiftToday = if (options.shifts) events.filter { ShiftEngine.isShift(it) && ShiftEngine.dateOf(it) == today }.joinToString(" · ") {
            it.title + if (it.allDay) "" else " " + LocalDateTime.parse(it.start).format(time) + "–" + LocalDateTime.parse(it.end).format(time)
        } else ""
        val subtitle = if (unavailable) context.text("Gerätekalender prüfen") else if (showMonth || only == WidgetPart.NOTES || only == WidgetPart.TASKS) "" else shiftToday
        val showSubtitle = subtitle.isNotEmpty() && (unavailable || height >= 150)
        val headerHeight = maxOf(34, (26 * headScale).toInt()) + if (showSubtitle) (20 * headScale).toInt() else 0
        val showHeader = (pinned || options.header) && (if (showMonth) height >= 190 else height - pad * 2 >= headerHeight + rowHeight)
        val configurable = pinned || options.configure
        views.setViewPadding(R.id.widget_content, px(pad.toFloat()), px(pad.toFloat()), px(pad.toFloat()), px(pad.toFloat()))
        views.setViewVisibility(R.id.widget_header, if (showHeader) View.VISIBLE else View.GONE)
        views.setViewVisibility(R.id.widget_subtitle, if (showSubtitle) View.VISIBLE else View.GONE)
        views.setViewVisibility(R.id.widget_title_spacer, if (options.titleAlign == WidgetTitleAlign.CENTER) View.VISIBLE else View.GONE)
        val arrows = options.arrows && (showMonth || showWeek)
        views.setViewVisibility(R.id.widget_prev, if (arrows) View.VISIBLE else View.GONE)
        views.setViewVisibility(R.id.widget_next, if (arrows) View.VISIBLE else View.GONE)
        views.setViewVisibility(R.id.widget_title, if (options.title) View.VISIBLE else View.GONE)
        val headerRoom = width - pad * 2 - 34 * ((if (arrows) 2 else 0) + (if (configurable) 1 else 0))
        val buttons = if (arrows && width < 230) emptyList() else options.buttons(only).take(maxOf(1, (headerRoom - if (options.title) (56 * headScale).toInt() else 0) / 34))
        val titleRoom = (headerRoom - 34 * buttons.size).coerceAtLeast(40).toFloat()
        views.setInt(R.id.widget_title, "setMaxWidth", px(titleRoom))
        views.setViewVisibility(R.id.widget_configure, if (configurable) View.VISIBLE else View.GONE)
        listOf(R.id.widget_prev, R.id.widget_next, R.id.widget_configure).forEach { views.setInt(it, "setColorFilter", headerInk) }
        views.setContentDescription(R.id.widget_prev, context.text(if (showWeek) "Vorige Woche" else "Voriger Monat"))
        views.setContentDescription(R.id.widget_next, context.text(if (showWeek) "Nächste Woche" else "Nächster Monat"))
        views.removeAllViews(R.id.widget_buttons)
        buttons.forEach { button -> views.addView(R.id.widget_buttons, RemoteViews(context.packageName, R.layout.widget_button).apply {
            setImageViewResource(R.id.widget_button, if (button.creates && buttons.count { it.creates } == 1) R.drawable.ic_widget_add else button.icon)
            setInt(R.id.widget_button, "setColorFilter", headerInk); setContentDescription(R.id.widget_button, context.text(button.label))
            setOnClickPendingIntent(R.id.widget_button, press(context, button, today, if (current) today else first))
        }) }
        views.setContentDescription(R.id.widget_configure, context.text("Widget anpassen"))
        views.setTextColor(R.id.widget_title, headerInk)
        views.setTextColor(R.id.widget_subtitle, ink(TextArea.HEADER, surface, foreground))
        val titleSize = (18 * options.headerScale / 100f).let { if (arrows && width / font < 230) minOf(it, titleRoom / 3.4f / font) else it }
        val pen = Paint().apply { textSize = titleSize * font * density; typeface = Typeface.DEFAULT_BOLD }
        fun squeeze(text: String) = minOf(1f, titleRoom * density / maxOf(1f, pen.measureText(text)))
        fun fitting(vararg texts: String) = texts.firstOrNull { squeeze(it) >= .8f } ?: texts.last()
        views.setTextViewTextSize(R.id.widget_subtitle, TypedValue.COMPLEX_UNIT_SP, 12 * options.headerScale / 100f)
        val weekTitle = weekStart(week).let { start ->
            val number = context.text("KW") + " " + start.plusDays(if (settings.mondayFirst) 0 else 1).get(WeekFields.ISO.weekOfWeekBasedYear())
            val range = start.format(Formats.numericDay(locale)) + "–" + start.plusDays(6).format(Formats.numericDay(locale))
            if (width / font < 230) number else if (options.weekNumbers && width / font < 340) fitting(range, number) else fitting("$number · $range", range, number)
        }
        val title = if (showMonth) (if (width / font < 230) first.format(Formats.pattern(locale, "LLL")) else fitting(first.format(Formats.monthTitle(locale)), first.format(Formats.pattern(locale, "LLLL")), first.format(Formats.pattern(locale, "LLL")))) else if (showWeek) weekTitle else if (only == WidgetPart.NOTES) when (options.noteMode) {
            WidgetNotes.ALL -> context.text("Alle Notizen"); WidgetNotes.PINNED -> context.text("Angeheftete Notizen"); WidgetNotes.LABEL -> options.noteLabel.ifBlank { context.text("Alle Notizen") }
            WidgetNotes.ONE -> chosen?.let { it.title.ifBlank { context.text(it.untitled) } } ?: context.text("Notiz")
        } else if (only == WidgetPart.TASKS) context.text(when (options.taskMode) { WidgetTasks.ALL -> "Aufgaben"; WidgetTasks.DUE -> "Fällige Aufgaben"; WidgetTasks.IMPORTANT -> "Wichtige Aufgaben" }) else fitting(today.format(Formats.pattern(locale, "MMMMEEEd")), today.format(Formats.pattern(locale, "MMMEEEd")), today.format(Formats.pattern(locale, "MMMd")))
        views.setTextViewText(R.id.widget_title, title); views.setTextViewTextSize(R.id.widget_title, TypedValue.COMPLEX_UNIT_SP, titleSize * maxOf(.8f, squeeze(title)))
        views.setTextViewText(R.id.widget_subtitle, subtitle)
        views.setOnClickPendingIntent(R.id.widget_configure, configure(context, id))
        views.setOnClickPendingIntent(R.id.widget_prev, navigate(context, id, -1, showWeek))
        views.setOnClickPendingIntent(R.id.widget_next, navigate(context, id, 1, showWeek))
        val home = if (only == WidgetPart.NOTES && options.noteMode == WidgetNotes.ONE) (if (chosen == null) configure(context, id) else open(context, today, page = "notes", noteId = chosen.id)) else open(context, today, page = when (only) { WidgetPart.NOTES -> "notes"; WidgetPart.TASKS -> "tasks"; else -> null })
        views.setOnClickPendingIntent(R.id.widget_title, if (current) home else navigate(context, id, 0, showWeek))
        views.setOnClickPendingIntent(R.id.widget_root, if (pinned && !showHeader) configure(context, id) else home)
        val available = height - pad * 2 - (if (showHeader) headerHeight else 0)
        val inner = width - pad * 2
        val sideWidth = if (zones.side.isEmpty()) 0 else (inner - 12) * sideRatioOf(options) / 100
        val mainWidth = if (sideWidth == 0) inner else inner - 12 - sideWidth
        val leftWidth = (mainWidth - 12) * ratioOf(options) / 100
        fun partWidth(part: WidgetPart) = when (part) { in zones.top -> mainWidth; in zones.left -> if (zones.right.isEmpty()) mainWidth else leftWidth; in zones.right -> mainWidth - 12 - leftWidth; else -> sideWidth }
        val bottom = zones.left.isNotEmpty()
        val topLists = zones.top.count { !it.calendar }
        val titles = options.sectionTitles && listCount >= 2
        val titleHeight = if (titles) (20 * listScale * font).toInt() else 0
        var gridHeight = 0
        var calendarViews: RemoteViews? = null
        var monthTooSmall = false
        if (calendarPart != null) {
            val column = listOf(zones.top, zones.left, zones.right, zones.side).first { calendarPart in it }
            val alone = column.size == 1 && (column !== zones.top || !bottom)
            val room = if (calendarPart in zones.left || calendarPart in zones.right) available / (topLists + 1) else available
            val start = weekStart(if (showWeek) week else first)
            val rows = if (showWeek) 1 else ((first.lengthOfMonth() + ChronoUnit.DAYS.between(start, first) + 6) / 7).toInt()
            val names = if (options.weekdays) maxOf(16, (16 * scale).toInt()) else 0
            val occurrences = (EventEngine.occurrences(events, start, start.plusDays(rows * 7L), exceptions = exceptions, filterEvent = options::includesEvent) + ShiftEngine.moved(events.filter(options::includesEvent), start, start.plusDays(rows * 7L), zone)).distinctBy { it.key }
                .sortedWith(compareBy({ !ShiftEngine.isShift(it.event) }, { !it.event.allDay }, { it.start }))
            fun onDay(date: LocalDate): List<Occurrence> {
                val from = date.atStartOfDay(zone).toInstant(); val until = date.plusDays(1).atStartOfDay(zone).toInstant()
                return occurrences.filter { if (ShiftEngine.isShift(it.event)) ShiftEngine.dateOf(it.event) == date else it.start.toInstant() < until && it.end.toInstant() > from }
            }
            val busiest = if (!showWeek) 0 else (0L..6L).maxOf { offset -> onDay(start.plusDays(offset)).count { shiftStyle == WidgetShiftStyle.CHIP || !ShiftEngine.isShift(it.event) } }
            val wanted = if (showWeek) maxOf(room * options.split * 3 / 400, names + 26) else maxOf(room * options.split / 100, names + rows * 26)
            val most = names + if (showWeek) ((34 + 16 * minOf(busiest, 5)) * maxOf(1f, scale)).toInt() else rows * 72
            val space = if (alone) room else minOf(if (room - wanted < titleHeight + rowHeight) room else wanted, most)
            val cellHeight = (space - names) / rows
            monthTooSmall = cellHeight < 16
            if (monthTooSmall) gridHeight = rowHeight
            if (!monthTooSmall) {
                val partWidth = when (calendarPart) { in zones.top -> mainWidth; in zones.left -> leftWidth; in zones.right -> mainWidth - 12 - leftWidth; else -> sideWidth }
                val numbered = options.weekNumbers && partWidth >= 190
                val gridWidth = partWidth - if (numbered) 18 else 0
                val cellWidth = gridWidth / 7f
                val baseSize = minOf(13f * options.textScale / 100f, cellWidth * .5f / font, (cellHeight - 4) * .6f / font)
                val chipSize = maxOf(7.5f, 9f * options.textScale / 100f)
                val chipHeight = (chipSize * font * 1.3f).toInt() + 1
                val fit = if (options.chips == WidgetChips.DOTS) 0 else minOf(6, (cellHeight - minOf(cellHeight - 2, (baseSize * font * 1.35f).toInt() + 2) - 2) / (chipHeight + 1))
                val chips = fit >= 1
                val dots = !chips && cellHeight >= 24
                val dotRoom = if (cellHeight < 34) 8 else 12
                val numberSize = if (dots) minOf(baseSize, (cellHeight - dotRoom - 2) / 1.35f / font) else baseSize
                val beside = ((cellWidth - 2 - numberSize * font * 1.25f) / 2).toInt().coerceIn(0, 4)
                val numberHeight = minOf(cellHeight - 2, (numberSize * font * 1.35f).toInt() + 2)
                gridHeight = rows * cellHeight + names
                val grid = RemoteViews(context.packageName, R.layout.widget_part_days)
                val dayInk = ink(TextArea.DAYS, surface, foreground)
                fun entryInk(fill: Int) = ink(TextArea.ENTRIES, fill or 0xFF000000.toInt(), textOnAccent(fill or 0xFF000000.toInt()))
                val density = context.resources.displayMetrics.density
                val titles = ChipTitles(chipSize * font * density, ((cellWidth - 7.5f) * density).toInt(), ChipTitles.bold(context.resources.configuration))
                fun entries(date: LocalDate) = onDay(date).let { all -> if (shiftStyle == WidgetShiftStyle.CHIP) all else all.filterNot { ShiftEngine.isShift(it.event) } }
                fun before(o: Occurrence, date: LocalDate): String { val local = o.start.withZoneSameInstant(zone); return if (options.chipTimes && !o.event.allDay && (ShiftEngine.isShift(o.event) || local.toLocalDate() == date)) local.format(time) + " " else "" }
                fun chip(layout: Int, text: String, lines: Int, event: Event?, bar: Boolean = false, faded: Boolean = false): RemoteViews {
                    val chip = RemoteViews(context.packageName, layout)
                    chip.setTextViewText(R.id.widget_chip_text, text)
                    chip.setTextViewTextSize(R.id.widget_chip_text, TypedValue.COMPLEX_UNIT_SP, chipSize)
                    chip.setInt(R.id.widget_chip_text, "setHeight", px(chipHeight * lines + (lines - 1f)))
                    val color = event?.let(::paint)
                    if (color != null && options.chips == WidgetChips.FILLED) {
                        chip.setInt(R.id.widget_chip_background, "setColorFilter", color)
                        if (faded) chip.setInt(R.id.widget_chip_background, "setImageAlpha", FADED_FILL)
                        chip.setTextColor(R.id.widget_chip_text, if (faded) dim(dayInk, FADED_TEXT) else entryInk(color))
                    } else {
                        if (color != null && bar) { chip.setInt(R.id.widget_chip_background, "setColorFilter", color); chip.setInt(R.id.widget_chip_background, "setImageAlpha", if (faded) 26 else 56) }
                        else chip.setViewVisibility(R.id.widget_chip_background, View.GONE)
                        chip.setTextColor(R.id.widget_chip_text, if (color == null) dim(dayInk, if (faded) FADED_TEXT else 220) else if (faded) dim(dayInk, FADED_TEXT) else ink(TextArea.ENTRIES, surface, readableAccent(color or 0xFF000000.toInt(), background)))
                    }
                    return chip
                }
                fun row(dates: List<LocalDate>, header: Boolean): RemoteViews {
                    val bars = if (header || !chips) emptyList() else planBars(dates.map { date -> if (showMonth && date.month != first.month && !options.outsideDays) null else entries(date) }, fit, { ShiftEngine.isShift(it.event) })
                    val rv = RemoteViews(context.packageName, R.layout.widget_week_row)
                    if (numbered) {
                        val number = RemoteViews(context.packageName, R.layout.widget_week_number)
                        number.setTextViewText(R.id.widget_week_number, if (header) "" else dates.first().plusDays(if (settings.mondayFirst) 0 else 1).get(WeekFields.ISO.weekOfWeekBasedYear()).toString())
                        number.setTextColor(R.id.widget_week_number, dim(dayInk, 160))
                        number.setTextViewTextSize(R.id.widget_week_number, TypedValue.COMPLEX_UNIT_SP, minOf(9f * options.textScale / 100f, numberSize))
                        number.setInt(R.id.widget_week_number, "setHeight", px((if (header) names else if (dots) cellHeight - dotRoom else numberHeight).toFloat()))
                        rv.addView(R.id.widget_week_row, number)
                    }
                    dates.forEach { date ->
                        val day = RemoteViews(context.packageName, R.layout.widget_day)
                        if (beside < 4) day.setViewPadding(R.id.widget_day_number, px(beside.toFloat()), 0, px(beside.toFloat()), 0)
                        val weekendDay = options.weekend && date.dayOfWeek in weekendDays
                        val outside = !header && showMonth && date.month != first.month
                        if (header) {
                            day.setTextViewText(R.id.widget_day_number, date.dayOfWeek.getDisplayName(java.time.format.TextStyle.NARROW, locale))
                            day.setTextColor(R.id.widget_day_number, if (weekendDay) weekend else dim(dayInk, 200))
                            day.setTextViewTextSize(R.id.widget_day_number, TypedValue.COMPLEX_UNIT_SP, minOf(10.5f * options.textScale / 100f, numberSize))
                            day.setInt(R.id.widget_day_number, "setHeight", px(names.toFloat()))
                            day.setViewVisibility(R.id.widget_day_dots, View.GONE)
                            rv.addView(R.id.widget_week_row, day)
                            return@forEach
                        }
                        if (outside && !options.outsideDays) {
                            day.setTextViewText(R.id.widget_day_number, "")
                            day.setViewVisibility(R.id.widget_day_dots, View.GONE)
                            day.setInt(R.id.widget_day_column, "setMinimumHeight", px(cellHeight.toFloat()))
                            rv.addView(R.id.widget_week_row, day)
                            return@forEach
                        }
                        val all = onDay(date)
                        val shift = all.firstOrNull { ShiftEngine.isShift(it.event) }
                        val values = if (shiftStyle == WidgetShiftStyle.CHIP) all else all.filterNot { ShiftEngine.isShift(it.event) }
                        val holiday = options.weekend && values.any { it.event.publicHoliday }
                        val ink = if ((weekendDay || holiday) && !outside) weekend else dayInk
                        if (shift != null && shiftStyle == WidgetShiftStyle.TINT) {
                            day.setViewVisibility(R.id.widget_day_tint, View.VISIBLE)
                            day.setInt(R.id.widget_day_tint, "setColorFilter", paint(shift.event) or 0xFF000000.toInt())
                            day.setInt(R.id.widget_day_tint, "setImageAlpha", if (outside) 24 else 76)
                        }
                        if (shift != null && shiftStyle == WidgetShiftStyle.CODE) {
                            val color = paint(shift.event) or 0xFF000000.toInt()
                            day.setViewVisibility(R.id.widget_day_code, View.VISIBLE)
                            day.setInt(R.id.widget_day_code_background, "setColorFilter", color)
                            day.setInt(R.id.widget_day_code_background, "setImageAlpha", if (outside) FADED_FILL else 255)
                            day.setTextViewText(R.id.widget_day_code_text, shiftCode(shift.event, plans))
                            day.setTextColor(R.id.widget_day_code_text, if (outside) dim(dayInk, FADED_TEXT) else entryInk(color))
                            day.setTextViewTextSize(R.id.widget_day_code_text, TypedValue.COMPLEX_UNIT_SP, minOf(8f * options.textScale / 100f, numberSize * .75f))
                        }
                        if (date == today) {
                            day.setViewVisibility(R.id.widget_day_mark, View.VISIBLE)
                            day.setInt(R.id.widget_day_mark, "setColorFilter", accent)
                            day.setTextColor(R.id.widget_day_number, textOnAccent(accent or 0xFF000000.toInt()))
                        } else day.setTextColor(R.id.widget_day_number, if (outside) dim(ink, FADED_NUMBER) else ink)
                        day.setTextViewText(R.id.widget_day_number, date.dayOfMonth.toString())
                        day.setTextViewTextSize(R.id.widget_day_number, TypedValue.COMPLEX_UNIT_SP, numberSize)
                        day.setInt(R.id.widget_day_number, "setHeight", px((if (dots) minOf(numberHeight + 4, cellHeight - dotRoom) else numberHeight).toFloat()))
                        day.setInt(R.id.widget_day_column, "setMinimumHeight", px(cellHeight.toFloat()))
                        day.setInt(R.id.widget_day_column, "setGravity", if (chips) Gravity.TOP or Gravity.CENTER_HORIZONTAL else Gravity.CENTER)
                        if (chips) {
                            day.setViewVisibility(R.id.widget_day_dots, View.GONE)
                            day.setViewVisibility(R.id.widget_day_chips, View.VISIBLE)
                            val own = bars.filter { dates.indexOf(date) - it.from in 0 until it.days }
                            val singles = values.filter { value -> own.none { it.value == value } }
                            val long = if (options.titles == WidgetTitles.ONE) emptySet() else singles.filterTo(hashSetOf()) { o -> (own.isEmpty() || !ShiftEngine.isShift(o.event)) && titles.long(before(o, date), o.title.take(40)) }
                            val plan = planChips(singles, own.mapTo(hashSetOf()) { it.lane }, fit, long, options.titles == WidgetTitles.TWO)
                            val more = plan.hidden > 0 && fit >= 2
                            var line = 0
                            fun reach(slot: Int) { while (line < slot) { day.addView(R.id.widget_day_chips, chip(R.layout.widget_chip, "", 1, null)); line++ } }
                            plan.chips.sortedBy { it.second }.forEach { (o, slot, lines) ->
                                reach(slot); line += lines
                                day.addView(R.id.widget_day_chips, chip(if (lines == 2) R.layout.widget_chip_two else R.layout.widget_chip, titles.best(before(o, date), o.title.take(40), lines), lines, o.event, faded = outside))
                            }
                            if (more) { reach(fit - 1); day.addView(R.id.widget_day_chips, chip(R.layout.widget_chip, "+" + plan.hidden, 1, null, faded = outside)) }
                            else if (plan.hidden > 0) {
                                day.setViewVisibility(R.id.widget_day_more, View.VISIBLE)
                                day.setTextViewText(R.id.widget_day_more, "+" + plan.hidden)
                                day.setTextColor(R.id.widget_day_more, dim(dayInk, if (outside) FADED_TEXT else 220))
                                day.setTextViewTextSize(R.id.widget_day_more, TypedValue.COMPLEX_UNIT_SP, minOf(8f * options.textScale / 100f, numberSize * .75f))
                            }
                        } else if (!dots) day.setViewVisibility(R.id.widget_day_dots, View.GONE)
                        else {
                            day.setTextViewText(R.id.widget_day_dots, if (values.isEmpty()) "" else "●".repeat(minOf(3, values.size)))
                            day.setInt(R.id.widget_day_dots, "setHeight", px(dotRoom.toFloat()))
                            day.setTextViewTextSize(R.id.widget_day_dots, TypedValue.COMPLEX_UNIT_SP, dotRoom * .9f / font)
                            day.setTextColor(R.id.widget_day_dots, (values.firstOrNull()?.event?.let(::paint) ?: accent).let { if (outside) dim(it, FADED_TEXT) else it })
                        }
                        day.setContentDescription(R.id.widget_day_root, listOfNotNull(date.format(DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.FULL).withLocale(locale)),
                            shift?.takeIf { shiftStyle != WidgetShiftStyle.CHIP }?.title, context.plural("%1\$s Termine", values.size)).joinToString(", "))
                        day.setOnClickPendingIntent(R.id.widget_day_root, open(context, date))
                        rv.addView(R.id.widget_week_row, day)
                    }
                    if (bars.isEmpty()) return rv
                    val mirrored = android.content.res.Resources.getSystem().configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL
                    val week = RemoteViews(context.packageName, R.layout.widget_week)
                    week.addView(R.id.widget_week_days, rv)
                    week.setViewPadding(R.id.widget_week_bars, if (numbered && !mirrored) px(18f) else 0, px(numberHeight.toFloat()), if (numbered && mirrored) px(18f) else 0, 0)
                    (0..bars.maxOf { it.lane }).forEach { number ->
                        val lane = RemoteViews(context.packageName, R.layout.widget_lane); var at = 0
                        fun gap(until: Int) { if (until > at) { lane.addView(R.id.widget_lane, chip(barLayouts[until - at - 1], "", 1, null)); at = until } }
                        bars.filter { it.lane == number }.sortedBy { it.from }.flatMap { bar -> bar.split { showMonth && dates[it].month != first.month } }.forEach { bar ->
                            gap(bar.from); at += bar.days
                            val faded = showMonth && dates[bar.from].month != first.month
                            lane.addView(R.id.widget_lane, chip(barLayouts[bar.days - 1], if (faded && !bar.titled) "" else titles.best(before(bar.value, dates[bar.from]), bar.value.title.take(80), 1, ((cellWidth * bar.days - 7.5f) * density).toInt()), 1, bar.value.event, true, faded))
                        }
                        gap(7); week.addView(R.id.widget_week_bars, lane)
                    }
                    return week
                }
                if (options.weekdays) grid.addView(R.id.widget_days, row((0L..6L).map { start.plusDays(it) }, true))
                repeat(rows) { number -> grid.addView(R.id.widget_days, row((0L..6L).map { start.plusDays(number * 7L + it) }, false)) }
                calendarViews = grid
            }
        }
        class Entry(val date: LocalDate?, val title: String, val detail: String, val color: Int, val open: Intent, val check: CalendarTask? = null)
        val behind = if (solid) background or 0xFF000000.toInt() else if (lightInk) Color.BLACK else Color.WHITE
        val listInk = ink(TextArea.LISTS, surface, foreground); val taskInk = ink(TextArea.TASKS, surface, foreground)
        fun taskText(area: TextArea) = if (area == TextArea.TASKS) taskInk else listInk
        fun detailInk(area: TextArea) = options.inks[area]?.let { dim(if (area == TextArea.TASKS) taskInk else listInk, 210) } ?: accent
        fun fill(intent: Intent) = Intent().setData(intent.data).putExtras(intent)
        fun line(title: String, detail: String, area: TextArea): RemoteViews = RemoteViews(context.packageName, R.layout.widget_event).apply {
            setTextViewText(R.id.widget_event_title, title); setTextColor(R.id.widget_event_title, if (area == TextArea.TASKS) taskInk else listInk)
            setTextViewText(R.id.widget_event_time, detail); setTextColor(R.id.widget_event_time, detailInk(area))
            setTextViewTextSize(R.id.widget_event_title, TypedValue.COMPLEX_UNIT_SP, 14 * listScale)
            setTextViewTextSize(R.id.widget_event_time, TypedValue.COMPLEX_UNIT_SP, 11 * listScale)
            setInt(R.id.widget_event_title, "setMaxLines", options.titleLines)
            setInt(R.id.widget_event_root, "setMinimumHeight", px(rowHeight.toFloat())); setViewVisibility(R.id.widget_calendar_color, View.VISIBLE)
            listOf(R.id.widget_event_steps, R.id.widget_event_check, R.id.widget_event_more).forEach { setViewVisibility(it, View.GONE) }
        }
        fun entry(value: Entry, area: TextArea): RemoteViews = line(value.title, value.detail, area).apply {
            setInt(R.id.widget_calendar_color, "setColorFilter", value.color)
            val rim = if (androidx.core.graphics.ColorUtils.calculateContrast(value.color or 0xFF000000.toInt(), behind) >= 1.7) 0 else if (textOnAccent(behind) == Color.WHITE) R.drawable.widget_rim_light else R.drawable.widget_rim_dark
            setInt(R.id.widget_calendar_color, "setBackgroundResource", rim)
            px(if (rim == 0) 0f else 1f).let { setViewPadding(R.id.widget_calendar_color, it, it, it, it) }
            setOnClickFillInIntent(R.id.widget_event_root, fill(value.open))
            if (value.check != null) {
                setViewVisibility(R.id.widget_event_check, View.VISIBLE)
                setInt(R.id.widget_event_check, "setColorFilter", if (plainAccent) foreground else readableAccent(value.color or 0xFF000000.toInt(), background))
                setContentDescription(R.id.widget_event_check, context.text("Als erledigt markieren") + ": " + value.title)
                setOnClickFillInIntent(R.id.widget_event_check, Intent().setData(Uri.parse("luma://widget-task/${value.check.id}/${value.check.due.orEmpty()}")).putExtra("task", value.check.id).putExtra("due", value.check.due))
                val narrow = partWidth(if (area == TextArea.TASKS) WidgetPart.TASKS else WidgetPart.EVENTS) < 118 + 84 * maxOf(1f, font * listScale)
                if (options.taskMenu) {
                    val actions = Intent().setData(Uri.parse("luma://widget-menu/${value.check.id}")).putExtra("menuTask", value.check.id)
                    if (narrow) setOnClickFillInIntent(R.id.widget_event_root, actions) else {
                        setViewVisibility(R.id.widget_event_more, View.VISIBLE); setInt(R.id.widget_event_more, "setColorFilter", dim(taskText(area), 200))
                        setContentDescription(R.id.widget_event_more, context.text("Aktionen") + ": " + value.title); setOnClickFillInIntent(R.id.widget_event_more, actions)
                    }
                }
                if (value.check.steps.isNotEmpty()) {
                    val open = value.check.id in expanded
                    setViewVisibility(R.id.widget_event_steps, View.VISIBLE); setViewVisibility(R.id.widget_event_count, if (narrow) View.GONE else View.VISIBLE)
                    setTextViewText(R.id.widget_event_count, "${value.check.stepsDone}/${value.check.steps.size}"); setTextColor(R.id.widget_event_count, taskText(area))
                    setTextViewTextSize(R.id.widget_event_count, TypedValue.COMPLEX_UNIT_SP, 12 * listScale)
                    setImageViewResource(R.id.widget_event_open, if (open) R.drawable.ic_widget_collapse else R.drawable.ic_widget_expand); setInt(R.id.widget_event_open, "setColorFilter", taskText(area))
                    setContentDescription(R.id.widget_event_steps, context.text(if (open) "Unteraufgaben ausblenden" else "Unteraufgaben anzeigen") + ": ${value.title}, ${value.check.stepsDone}/${value.check.steps.size}")
                    setOnClickFillInIntent(R.id.widget_event_steps, Intent().setData(Uri.parse("luma://widget-expand/$id/${value.check.id}")).putExtra("widget", id).putExtra("expand", value.check.id))
                }
            }
        }
        var stepsLeft = maxLines
        fun steps(task: CalendarTask?, area: TextArea): List<RemoteViews> {
            if (task == null || task.id !in expanded || task.steps.isEmpty()) return emptyList()
            val shown = task.steps.take(stepsLeft); stepsLeft -= shown.size
            fun row(text: String, done: Boolean) = RemoteViews(context.packageName, R.layout.widget_step).apply {
                setTextViewText(R.id.widget_step_text, text); setTextColor(R.id.widget_step_text, if (done) dim(taskText(area), 170) else taskText(area))
                setTextViewTextSize(R.id.widget_step_text, TypedValue.COMPLEX_UNIT_SP, 13 * listScale)
                setInt(R.id.widget_step_text, "setPaintFlags", Paint.ANTI_ALIAS_FLAG or if (done) Paint.STRIKE_THRU_TEXT_FLAG else 0)
            }
            return shown.map { step -> row(step.text, step.checked).apply {
                setViewVisibility(R.id.widget_step_check, View.VISIBLE)
                setImageViewResource(R.id.widget_step_check, if (step.checked) R.drawable.ic_widget_checked else R.drawable.ic_widget_unchecked); setInt(R.id.widget_step_check, "setColorFilter", taskText(area))
                setContentDescription(R.id.widget_step_check, context.text(if (step.checked) "Als offen markieren" else "Als erledigt markieren") + ": " + step.text)
                setOnClickFillInIntent(R.id.widget_step_root, Intent().setData(Uri.parse("luma://widget-step/${task.id}/${Uri.encode(step.id)}/${step.checked}/${task.due.orEmpty()}")).putExtra("stepTask", task.id).putExtra("due", task.due).putExtra("step", step.id).putExtra("checked", !step.checked))
            } } + if (shown.size == task.steps.size) emptyList() else listOf(row(context.text("Weiter in Gimbo Kalender"), false).apply {
                setViewVisibility(R.id.widget_step_check, View.INVISIBLE); setOnClickFillInIntent(R.id.widget_step_root, fill(openIntent(context, today, page = "tasks", taskId = task.id)))
            })
        }
        fun hint(title: String, detail: String, area: TextArea = TextArea.LISTS, page: String? = null): RemoteViews = line(title, detail, area).apply {
            setInt(R.id.widget_event_title, "setMaxLines", 3); setViewVisibility(R.id.widget_calendar_color, View.INVISIBLE)
            if (page != null) setOnClickFillInIntent(R.id.widget_event_root, fill(openIntent(context, today, page = page)))
        }
        var pictures = 0
        fun linesOf(note: CalendarNote) = when (options.noteSize) {
            WidgetNoteSize.SMALL -> 0; WidgetNoteSize.MEDIUM -> options.noteLines; WidgetNoteSize.LARGE -> LARGE_NOTE
            WidgetNoteSize.APP -> when (note.size) { NoteSize.SMALL -> 0; NoteSize.LARGE -> LARGE_NOTE; else -> options.noteLines }
        }
        val noteTexts = HashMap<Long, String>(); var noteRoom = NOTE_ROOM / thin
        fun noteText(note: CalendarNote) = noteTexts.getOrPut(note.id) {
            val lines = maxOf(1, linesOf(note)); val text = note.preview().second.lineSequence().take(lines).joinToString("\n")
            val room = minOf(lines * NOTE_LINE, maxOf(NOTE_LINE, noteRoom))
            (if (text.length > room) text.take(room - 1).trimEnd() + "…" else text).also { if (linesOf(note) > 0) noteRoom -= it.length }
        }
        fun noteIntent(note: CalendarNote) = fill(openIntent(context, today, page = "notes", noteId = note.id))
        fun noteRow(note: CalendarNote, tile: Int = 0): RemoteViews = RemoteViews(context.packageName, R.layout.widget_note).apply {
            val color = note.color.toInt() or 0xFF000000.toInt()
            val text = ink(TextArea.NOTES, color, textOnAccent(color))
            val heading = note.preview().first; val preview = noteText(note); val lines = linesOf(note)
            setInt(R.id.widget_note_background, "setColorFilter", color)
            setTextViewText(R.id.widget_note_title, heading.ifBlank { context.text(note.untitled) }.take(200)); setTextColor(R.id.widget_note_title, text)
            setTextViewText(R.id.widget_note_text, if (lines == 0) "" else preview); setTextColor(R.id.widget_note_text, text)
            setViewVisibility(R.id.widget_note_text, if (preview.isBlank() || lines == 0) View.GONE else View.VISIBLE)
            setInt(R.id.widget_note_text, "setMaxLines", maxOf(1, lines)); setInt(R.id.widget_note_title, "setMaxLines", if (tile > 0) maxOf(2, options.titleLines) else options.titleLines)
            setTextViewTextSize(R.id.widget_note_title, TypedValue.COMPLEX_UNIT_SP, 14 * listScale); setTextViewTextSize(R.id.widget_note_text, TypedValue.COMPLEX_UNIT_SP, 12 * listScale)
            val picture = if (pictures < NOTE_PICTURES && (tile == 0 || tile >= 150)) runCatching { de.luma.calendar.integrations.NoteImages.thumbnail(context, note, NOTE_PICTURE_SIDE) }.getOrNull() else null
            if (picture != null) { pictures++; setImageViewBitmap(R.id.widget_note_image, picture) }
            setViewVisibility(R.id.widget_note_image, if (picture == null) View.GONE else View.VISIBLE)
            if (tile == 0) setOnClickFillInIntent(R.id.widget_note_root, noteIntent(note))
        }
        fun tiles(shown: List<CalendarNote>, columns: Int, width: Int): List<RemoteViews> {
            val perLine = maxOf(6, ((width - 24) / (6.2f * listScale * font)).toInt())
            fun height(note: CalendarNote): Int {
                val heading = note.preview().first; val text = noteText(note); val lines = linesOf(note)
                fun wrapped(value: String) = (value.length + perLine - 1) / perLine
                return 30 + 16 * wrapped(heading).coerceIn(1, 2) + 14 * minOf(lines, text.lineSequence().take(lines).sumOf { maxOf(1, wrapped(it)) }.takeIf { text.isNotBlank() } ?: 0)
            }
            val rows = mutableListOf<RemoteViews>(); var waiting = emptyList<CalendarNote>()
            fun flush() {
                while (waiting.isNotEmpty()) {
                    val stacks = List(columns) { mutableListOf<CalendarNote>() }; val heights = IntArray(columns)
                    waiting.takeWhile { note ->
                        val target = stacks.indices.filter { stacks[it].size < WidgetTiles.ids[0].size }.minByOrNull { heights[it] }
                        if (target != null) { stacks[target] += note; heights[target] += height(note) }
                        target != null
                    }
                    waiting = waiting.drop(stacks.sumOf { it.size })
                    rows += RemoteViews(context.packageName, R.layout.widget_tiles).apply {
                        WidgetTiles.columns.forEachIndexed { column, view -> setViewVisibility(view, if (column < columns) View.VISIBLE else View.GONE) }
                        stacks.forEachIndexed { column, notes -> WidgetTiles.ids[column].forEachIndexed { index, slot ->
                            removeAllViews(slot); val note = notes.getOrNull(index)
                            setViewVisibility(slot, if (note == null) View.GONE else View.VISIBLE)
                            if (note != null) { addView(slot, noteRow(note, width)); setOnClickFillInIntent(slot, noteIntent(note)) }
                        } }
                    }
                }
            }
            shown.forEach { note -> if (options.noteSize == WidgetNoteSize.APP && note.size == NoteSize.WIDE) { flush(); rows += noteRow(note) } else waiting = waiting + note }
            flush()
            return rows
        }
        val noteInk = if (options === given) ink(TextArea.NOTES, surface, foreground) else ink(TextArea.NOTES, background, foreground)
        fun textRow(note: CalendarNote, text: String, item: NoteItem? = null, bold: Boolean = false, picture: android.graphics.Bitmap? = null): RemoteViews = RemoteViews(context.packageName, R.layout.widget_line).apply {
            setTextViewText(R.id.widget_line_text, text); setTextColor(R.id.widget_line_text, if (item?.checked == true) dim(noteInk, 170) else noteInk)
            setTextViewTextSize(R.id.widget_line_text, TypedValue.COMPLEX_UNIT_SP, (if (bold) 16 else 15) * listScale)
            setInt(R.id.widget_line_text, "setPaintFlags", android.graphics.Paint.ANTI_ALIAS_FLAG or (if (item?.checked == true) android.graphics.Paint.STRIKE_THRU_TEXT_FLAG else 0) or if (bold) android.graphics.Paint.FAKE_BOLD_TEXT_FLAG else 0)
            setViewVisibility(R.id.widget_line_text, if (text.isEmpty()) View.GONE else View.VISIBLE)
            setViewVisibility(R.id.widget_line_check, if (item == null) View.GONE else View.VISIBLE)
            setInt(R.id.widget_line_text, "setMinimumHeight", if (item == null) 0 else (40 * context.resources.displayMetrics.density).toInt())
            setViewVisibility(R.id.widget_line_image, if (picture == null) View.GONE else View.VISIBLE)
            if (picture != null) setImageViewBitmap(R.id.widget_line_image, picture)
            if (item == null) setOnClickFillInIntent(R.id.widget_line_root, fill(openIntent(context, today, page = "notes", noteId = note.id)))
            else {
                setImageViewResource(R.id.widget_line_check, if (item.checked) R.drawable.ic_widget_checked else R.drawable.ic_widget_unchecked)
                setInt(R.id.widget_line_check, "setColorFilter", noteInk)
                setContentDescription(R.id.widget_line_check, context.text(if (item.checked) "Als offen markieren" else "Als erledigt markieren") + ": " + item.text)
                setOnClickFillInIntent(R.id.widget_line_text, fill(openIntent(context, today, page = "notes", noteId = note.id)))
                setOnClickFillInIntent(R.id.widget_line_check, Intent().setData(Uri.parse("luma://widget-item/${note.id}/${Uri.encode(item.id)}/${item.checked}")).putExtra("itemNote", note.id).putExtra("item", item.id).putExtra("checked", !item.checked))
            }
        }
        fun noteLines(note: CalendarNote): List<RemoteViews> = buildList {
            if ((only != WidgetPart.NOTES || !showHeader || !options.title) && (note.locked || note.title.isNotBlank())) add(textRow(note, note.title.ifBlank { context.text(note.untitled) }, bold = true))
            if (note.locked) { add(textRow(note, context.text("Gesperrt. Zum Öffnen antippen."))); return@buildList }
            runCatching { de.luma.calendar.integrations.NoteImages.thumbnail(context, note, NOTE_PICTURE_SIDE) }.getOrNull()?.let { add(textRow(note, "", picture = it)) }
            val body = note.body.trim()
            if (body.isNotEmpty()) add(textRow(note, body.take(4000)))
            (if (note.items.size > maxLines) NoteConvert.checkedLast(note.items) else note.items).take(maxLines).forEach { add(textRow(note, it.text, it)) }
            if (note.items.size > maxLines || body.length > 4000) add(textRow(note, context.text("Weiter in Gimbo Kalender")))
            if (isEmpty()) add(textRow(note, context.text("Die Notiz ist leer.")))
        }
        fun noteList(): List<RemoteViews> {
            if (options.noteMode == WidgetNotes.ONE) return chosen?.let(::noteLines) ?: listOf(hint(context.text("Notiz wählen"), context.text("Tippen, um eine Notiz für dieses Widget zu wählen")).apply { setOnClickFillInIntent(R.id.widget_event_root, Intent().setData(Uri.parse("luma://widget-choose/$id")).putExtra("configure", id)) })
            val shown = notes.filter { note -> !note.archived && (options.calendars == null || note.calendarId in options.calendars) && when (options.noteMode) {
                WidgetNotes.PINNED -> note.pinned; WidgetNotes.LABEL -> options.noteLabel.isBlank() || note.labels.any { it.equals(options.noteLabel, true) }; else -> true
            } }
            val sorted = NoteOrder.sort(shown, settings.noteSort).take(maxRows)
            val room = partWidth(WidgetPart.NOTES); val columns = minOf(options.noteColumns, (room + 5) / (TILE_WIDTH + 5)).coerceAtLeast(1)
            return (if (columns == 1) sorted.map { noteRow(it) } else tiles(sorted, columns, (room - 5 * (columns - 1)) / columns)).ifEmpty { listOf(hint(context.text("Keine Notizen"), context.text("Neue Notizen legst du in Gimbo Kalender an"), page = "notes")) }
        }
        val mixTasks = options.tasks && WidgetPart.TASKS !in parts
        fun taskEntry(task: CalendarTask, plain: Boolean): Entry {
            val date = task.due?.let(LocalDate::parse)
            val label = when {
                date == null -> context.text(if (plain) "Aufgabe" else "Ohne Datum")
                date < today -> context.text("Überfällig") + " · " + dayLabel(context, date, today, locale)
                else -> (if (plain) context.text("Aufgabe") + " · " else "") + dayLabel(context, date, today, locale)
            }
            return Entry(date, task.title, label, (calendars.firstOrNull { it.id == task.calendarId }?.color ?: settings.accent).toInt(), openIntent(context, date ?: today, page = "tasks"), task)
        }
        fun dayHeading(date: LocalDate) = RemoteViews(context.packageName, R.layout.widget_list_day).apply {
            setTextViewText(R.id.widget_list_day, dayLabel(context, date, today, locale)); setTextColor(R.id.widget_list_day, dim(listInk, 220))
            setTextViewTextSize(R.id.widget_list_day, TypedValue.COMPLEX_UNIT_SP, 11 * listScale)
        }
        fun eventRows(): List<RemoteViews> {
            val mixed = if (mixTasks) listTasks(tasks.filter { options.calendars == null || it.calendarId in options.calendars }, current, listStart, end).take(minOf(options.entries, maxRows)) else emptyList()
            val upcoming = EventEngine.occurrences(events, listStart, end, exceptions = exceptions, filterEvent = { options.includesEvent(it) && !ShiftEngine.isShift(it) })
                .filter { !current || it.end.toInstant() > Instant.now() }
            val entries = (upcoming.take(minOf(options.entries, maxRows)).map { o ->
                val date = o.start.withZoneSameInstant(zone).toLocalDate()
                val shownDay = maxOf(date, listStart)
                val ends = o.end.withZoneSameInstant(zone)
                val start = when {
                    o.event.allDay -> context.text("ganztägig")
                    date == shownDay -> o.start.withZoneSameInstant(zone).format(time) + if (options.endTimes) "–" + ends.format(time) else ""
                    ends.toLocalDate() > shownDay -> context.text("ganztägig")
                    else -> context.text("bis %1\$s", ends.format(time))
                }
                val detail = listOf(if (options.dayHeaders) "" else dayLabel(context, shownDay, today, locale), start,
                    if (options.calendarNames) o.event.calendarLabel(calendars) { context.text(it) } else "", if (options.locations) o.event.location else "").filter { it.isNotBlank() }.joinToString(" · ")
                Entry(shownDay, o.title, detail, paint(o.event), openIntent(context, shownDay, o.event.id, occurrenceKey = o.key))
            } + mixed.filter { it.due != null }.map { taskEntry(it, true) }).sortedBy { it.date } + mixed.filter { it.due == null }.map { taskEntry(it, true) }
            var lastDay: LocalDate? = null
            return entries.take(minOf(options.entries, maxRows)).flatMap { value -> listOfNotNull(value.date?.takeIf { options.dayHeaders && it != lastDay }?.let { lastDay = it; dayHeading(it) }, entry(value, TextArea.LISTS)) + steps(value.check, TextArea.LISTS) }
        }
        fun rows(part: WidgetPart): List<RemoteViews> = when (part) {
            WidgetPart.TASKS -> tasks.filter { !it.completed && (options.calendars == null || it.calendarId in options.calendars) && when (options.taskMode) { WidgetTasks.ALL -> true; WidgetTasks.DUE -> it.due != null && LocalDate.parse(it.due) <= today; WidgetTasks.IMPORTANT -> it.important } }
                .sortedWith(compareBy({ it.due == null }, { it.due }, { !it.important })).take(maxRows).flatMap { listOf(entry(taskEntry(it, false), TextArea.TASKS)) + steps(it, TextArea.TASKS) }
                .ifEmpty { listOf(hint(context.text("Keine offenen Aufgaben"), context.text("Neue Aufgaben legst du in Gimbo Kalender an"), TextArea.TASKS, "tasks")) }
            WidgetPart.NOTES -> noteList()
            else -> eventRows().ifEmpty { listOf(hint(context.text(if (unavailable) "Gerätekalender nicht verfügbar" else "Platz für deine Pläne."), context.text(if (unavailable) "Verbindungen in Gimbo Kalender prüfen" else "Keine Einträge im gewählten Zeitraum"), page = "overview")) }
        }
        val lists = mutableMapOf<WidgetPart, WidgetList>()
        fun place(slots: List<Slot>, column: List<WidgetPart>, room: Int, below: Boolean = false): Boolean {
            val inside = calendarPart in column
            val fitting = maxOf((room - if (inside) gridHeight else 0) / (titleHeight + rowHeight), if (inside) 0 else 1)
            val shownParts = column.filter { !it.calendar }.take(fitting)
            slots.forEachIndexed { index, slot ->
                val part = column.getOrNull(index)?.takeIf { it.calendar || it in shownParts }
                val scrolls = part != null && !part.calendar
                views.removeAllViews(slot.box)
                views.setViewVisibility(slot.title, if (scrolls && titles) View.VISIBLE else View.GONE)
                views.setViewVisibility(slot.box, if (part?.calendar == true) View.VISIBLE else View.GONE)
                views.setViewVisibility(slot.list, if (scrolls) View.VISIBLE else View.GONE)
                if (part?.calendar == true) {
                    calendarViews?.let { views.addView(slot.box, it) }
                    if (monthTooSmall) views.addView(slot.box, hint(context.text(if (part == WidgetPart.WEEK) "Für die Wochenansicht das Widget höher ziehen." else "Für die Monatsansicht das Widget höher ziehen."), context.text("Keine Einträge im gewählten Zeitraum")))
                }
                if (part == null || part.calendar) return@forEachIndexed
                views.setTextViewText(slot.title, context.text(part.label).uppercase(locale))
                views.setTextColor(slot.title, dim(if (part == WidgetPart.TASKS) taskInk else listInk, 190))
                views.setTextViewTextSize(slot.title, TypedValue.COMPLEX_UNIT_SP, 11 * listScale)
                val list = WidgetList(slot.list, rows(part))
                if (!preview) WidgetRows.attach(context, views, id, list, width to height, sdk)
                lists[part] = list
            }
            return below && shownParts.size < fitting
        }
        val under = place(topSlots, zones.top, available, bottom)
        views.setViewVisibility(R.id.widget_bottom, if (under) View.VISIBLE else View.GONE)
        val lower = (available - if (calendarPart in zones.top) gridHeight else 0) / (topLists + 1)
        place(leftSlots, if (under) zones.left else emptyList(), lower)
        place(rightSlots, if (under) zones.right else emptyList(), lower)
        views.setViewVisibility(R.id.widget_side, if (zones.side.isEmpty()) View.GONE else View.VISIBLE)
        place(sideSlots, zones.side, available)
        return WidgetFrame(views, lists)
    }
}

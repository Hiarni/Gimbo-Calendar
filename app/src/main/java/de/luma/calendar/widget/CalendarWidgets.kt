package de.luma.calendar.widget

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
import de.luma.calendar.ui.readableAccent
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.*
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.WeekFields

open class CalendarWidget : AppWidgetProvider() {
    override fun onDeleted(context: Context, ids: IntArray) { CalendarWidgets.forget(ids); ids.forEach { WidgetSettingsStore(context).remove(it) } }
    override fun onDisabled(context: Context) = refresh(context)
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) { CalendarWidgets.forget(ids); refresh(context) }
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) { CalendarWidgets.forget(intArrayOf(id)); refresh(context) }
    private fun refresh(context: Context) {
        val result = goAsync()
        (context.applicationContext as CalendarApplication).scope.launch {
            try { logged("Cannot update widgets") { CalendarWidgets.update(context) } } finally { result?.finish() }
        }
    }
}
class WidgetClockReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0)
        when (intent.action) {
            CalendarWidgets.MONTH -> WidgetSettingsStore(context).move(id, intent.getIntExtra("months", 0))
            CalendarWidgets.WEEK -> WidgetSettingsStore(context).moveWeek(id, intent.getIntExtra("weeks", 0))
            CalendarWidgets.TASK -> Unit
            Intent.ACTION_LOCALE_CHANGED -> CalendarWidgets.forgetAll()
            null -> Unit
            else -> return
        }
        val result = goAsync()
        (context.applicationContext as CalendarApplication).scope.launch {
            try {
                logged("Cannot update widgets") {
                    if (intent.action == CalendarWidgets.TASK) CalendarWidgets.completeTask(context, intent.getLongExtra("task", 0), intent.getStringExtra("due"))
                    else CalendarWidgets.update(context)
                }
            } finally { result?.finish() }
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
    val tasks: List<CalendarTask>, val categories: List<EventCategory>, val sources: List<DeviceCalendarSource>, val shifts: Boolean, val plans: List<ShiftPlan> = emptyList()) {
    fun unavailable(options: WidgetSettings) = sources.any { it.status != SourceStatus.READY && (options.calendars == null || it.calendar.displayId in options.calendars) }
    val fingerprint: Int by lazy { java.util.Objects.hash(settings, events, calendars, exceptions, tasks, categories, sources.map { it.calendar.displayId to it.status }, plans) }
}

object CalendarWidgets {
    const val MONTH = "de.luma.calendar.widget.MONTH"
    const val WEEK = "de.luma.calendar.widget.WEEK"
    const val TASK = "de.luma.calendar.widget.TASK"
    private const val SOURCE_JOB = 0x6A1D0001
    private val updateMutex = Mutex()
    private val drawn = java.util.concurrent.ConcurrentHashMap<Int, Int>()
    fun forget(ids: IntArray) = ids.forEach { drawn.remove(it) }
    fun forgetAll() = drawn.clear()
    internal fun open(context: Context, date: LocalDate, eventId: Long = -1, add: Boolean = false, occurrenceKey: String? = null, page: String? = null): PendingIntent = PendingIntent.getActivity(context, 0,
        Intent(context, MainActivity::class.java).setData(Uri.parse("luma://widget/$date/$eventId/$add/${Uri.encode(occurrenceKey.orEmpty())}/${page.orEmpty()}"))
            .putExtra("date", date.toString()).putExtra("eventId", eventId).putExtra("add", add).putExtra("occurrenceKey", occurrenceKey).putExtra("page", page),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    internal fun navigate(context: Context, id: Int, amount: Int, week: Boolean = false): PendingIntent = PendingIntent.getBroadcast(context, id,
        Intent(context, WidgetClockReceiver::class.java).setAction(if (week) WEEK else MONTH).setData(Uri.parse("luma://widget-${if (week) "week" else "month"}/$id/$amount"))
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id).putExtra(if (week) "weeks" else "months", amount), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    private fun configure(context: Context, id: Int): PendingIntent = PendingIntent.getActivity(context, id, Intent(context, WidgetConfigurationActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    internal fun complete(context: Context, task: CalendarTask): PendingIntent = PendingIntent.getBroadcast(context, 0,
        Intent(context, WidgetClockReceiver::class.java).setAction(TASK).setData(Uri.parse("luma://widget-task/${task.id}/${task.due.orEmpty()}")).putExtra("task", task.id).putExtra("due", task.due),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun midnight(context: Context): PendingIntent = PendingIntent.getBroadcast(context, 0, Intent(context, WidgetClockReceiver::class.java).setData(Uri.parse("luma://widget-clock")), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    internal fun nextMidnight(now: ZonedDateTime): Instant = now.toLocalDate().plusDays(1).atStartOfDay(now.zone).toInstant()
    internal fun nextRefresh(now: ZonedDateTime, ends: List<Instant>): Instant = minOf(nextMidnight(now), ends.filter { it > now.toInstant() }.minOrNull() ?: Instant.MAX)
    private fun clock(context: Context, at: Instant?) {
        val alarm = context.getSystemService(AlarmManager::class.java)
        if (at != null) alarm.setWindow(AlarmManager.RTC, at.toEpochMilli(), 10 * 60_000L, midnight(context)) else alarm.cancel(midnight(context))
    }
    internal fun sourcesNeeded(context: Context, widgets: Boolean = AppWidgetManager.getInstance(context.applicationContext).let { manager ->
        listOf(AgendaWidget::class.java, MonthWidget::class.java, NextWidget::class.java, CountdownWidget::class.java).any { manager.getAppWidgetIds(ComponentName(context, it)).isNotEmpty() } }): Boolean {
        return widgets && de.luma.calendar.integrations.DeviceCalendarSources.allowed(context) && de.luma.calendar.integrations.DeviceCalendarLinksStore(context).read().isNotEmpty()
    }
    internal fun watchSources(context: Context, active: Boolean, renew: Boolean = false) {
        val scheduler = context.getSystemService(android.app.job.JobScheduler::class.java) ?: return
        if (!active) { if (scheduler.getPendingJob(SOURCE_JOB) != null) scheduler.cancel(SOURCE_JOB); return }
        if (!renew && scheduler.getPendingJob(SOURCE_JOB) != null) return
        scheduler.schedule(android.app.job.JobInfo.Builder(SOURCE_JOB, ComponentName(context, WidgetSourceJob::class.java))
            .addTriggerContentUri(android.app.job.JobInfo.TriggerContentUri(android.provider.CalendarContract.Events.CONTENT_URI, android.app.job.JobInfo.TriggerContentUri.FLAG_NOTIFY_FOR_DESCENDANTS))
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
    internal fun size(options: Bundle, landscape: Boolean, monthProvider: Boolean): Pair<Int, Int> {
        fun dp(primary: String, fallback: String, default: Int) = options.getInt(primary, 0).takeIf { it > 0 } ?: options.getInt(fallback, 0).takeIf { it > 0 } ?: default
        val width = dp(if (landscape) AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH else AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 320)
        val height = dp(if (landscape) AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT else AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, if (monthProvider) 350 else 220)
        return width.coerceIn(120, 900) to height.coerceIn(100, 900)
    }
    private val surfaces = intArrayOf(R.drawable.widget_surface_0, R.drawable.widget_surface_4, R.drawable.widget_surface_8, R.drawable.widget_surface_12, R.drawable.widget_surface_16,
        R.drawable.widget_surface_20, R.drawable.widget_surface_24, R.drawable.widget_surface_28, R.drawable.widget_surface_32)
    internal fun surfaceResource(corners: Int) = surfaces[((corners + 2) / 4).coerceIn(0, surfaces.size - 1)]
    internal fun effectiveLayout(options: WidgetSettings, monthProvider: Boolean) = if (options.layout != WidgetLayout.DEFAULT) options.layout else if (monthProvider) WidgetLayout.MONTH_AGENDA else WidgetLayout.AGENDA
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
    internal fun isMonthProvider(context: Context, id: Int) = AppWidgetManager.getInstance(context).getAppWidgetInfo(id)?.provider?.className == MonthWidget::class.java.name
    internal fun isCountdownProvider(context: Context, id: Int) = AppWidgetManager.getInstance(context).getAppWidgetInfo(id)?.provider?.className == CountdownWidget::class.java.name
    internal fun countdownWindow() = listOf(YearMonth.now().plusMonths(12))

    internal suspend fun load(context: Context, months: List<YearMonth>): WidgetData {
        val local = AppLocale.wrap(context)
        val today = LocalDate.now()
        val shown = months + YearMonth.from(today)
        val until = maxOf(shown.max().plusMonths(1).atDay(1).plusDays(14), today.plusMonths(3).plusDays(1))
        val from = maxOf(shown.min().atDay(1).minusDays(7), until.minusYears(2))
        val settings = SettingsStore(local).read()
        val db = CalendarDatabase.get(context)
        val snapshot = db.withTransaction { CalendarSnapshot(db.events().all(), db.calendars().all(), db.exceptions().all(), db.tasks().all(), emptyList(), categories = db.categories().all()) }
        val linked = de.luma.calendar.integrations.DeviceCalendarSources.read(context, from, until)
        val plans = ShiftStore(context).read()
        val locale = local.resources.configuration.locales[0]
        val events = snapshot.events + linked.events + HolidayStore(local).read().events(settings, locale) + de.luma.calendar.integrations.SchoolHolidays(local).read(settings).events(settings, locale) + ShiftEngine.events(plans, from, until)
        return WidgetData(settings, events, snapshot.calendars + linked.calendars + ShiftEngine.calendars(plans), snapshot.exceptions, snapshot.tasks, snapshot.categories, linked.sources, plans.any { it.enabled }, plans)
    }

    suspend fun update(context: Context) = updateMutex.withLock {
        val local = AppLocale.wrap(context)
        val manager = AppWidgetManager.getInstance(context.applicationContext)
        val agenda = manager.getAppWidgetIds(ComponentName(context, AgendaWidget::class.java))
        val month = manager.getAppWidgetIds(ComponentName(context, MonthWidget::class.java))
        val next = manager.getAppWidgetIds(ComponentName(context, NextWidget::class.java))
        val countdown = manager.getAppWidgetIds(ComponentName(context, CountdownWidget::class.java))
        val calendar = agenda + month + next
        val now = ZonedDateTime.now()
        val today = now.toLocalDate()
        val configuration = local.resources.configuration
        val landscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val appearance = java.util.Objects.hash(configuration.uiMode, configuration.locales.toLanguageTags(), configuration.fontScale, configuration.densityDpi, landscape, Formats.is24Hour(local), now.zone, System.identityHashCode(manager))
        var refresh: Instant? = if (calendar.isNotEmpty() || countdown.isNotEmpty()) nextMidnight(now) else null
        val store = WidgetSettingsStore(context)
        var followsSystem = false
        fun draw(id: Int, key: Int, views: () -> RemoteViews) {
            if (drawn[id] == key) return
            runCatching { manager.updateAppWidget(id, views()); drawn[id] = key }.onFailure { android.util.Log.e("GimboCalendar", "Cannot draw widget $id", it) }
        }
        try {
        val calendarMonths = calendar.flatMap { listOf(store.month(it), YearMonth.from(store.week(it))) }
        val combined = calendarMonths + countdownWindow()
        val shared = if (calendar.isNotEmpty() && countdown.isNotEmpty() && combined.min().plusMonths(22) >= combined.max()) load(context, combined) else null
        if (calendar.isNotEmpty()) {
            val data = shared ?: load(context, calendarMonths)
            val lists = agenda.any { effectiveLayout(store.read(it), false) != WidgetLayout.MONTH } || next.isNotEmpty() || month.any { effectiveLayout(store.read(it), true) != WidgetLayout.MONTH }
            if (lists) refresh = nextRefresh(now, EventEngine.occurrences(data.events, today, today.plusDays(1), exceptions = data.exceptions, filterEvent = { !it.allDay && !ShiftEngine.isShift(it) }).map { it.end.toInstant() })
            if (data.settings.theme == ThemeMode.SYSTEM) followsSystem = true
            val base = java.util.Objects.hash(data.fingerprint, today, refresh, appearance)
            fun show(id: Int, monthProvider: Boolean) {
                val options = store.read(id)
                val size = size(manager.getAppWidgetOptions(id) ?: Bundle(), landscape, monthProvider)
                val shown = store.month(id); val week = store.week(id)
                val unavailable = data.unavailable(options)
                draw(id, java.util.Objects.hash(base, options, size, shown, week, monthProvider)) {
                    render(local, id, monthProvider, data.settings, data.events, data.calendars, data.exceptions, data.tasks, unavailable, data.categories, options, size, shown, week, data.plans)
                }
            }
            (agenda + next).forEach { show(it, false) }
            month.forEach { show(it, true) }
        }
        if (countdown.isNotEmpty()) {
            val data = shared ?: load(context, countdownWindow())
            if (data.settings.theme == ThemeMode.SYSTEM) followsSystem = true
            countdown.forEach { id ->
                val options = store.read(id)
                val size = size(manager.getAppWidgetOptions(id) ?: Bundle(), landscape, false)
                draw(id, java.util.Objects.hash(data.settings, data.events, data.exceptions, today, appearance, options, size)) { renderCountdown(local, id, data.settings, data.events, data.exceptions, options, size, today) }
            }
        }
        } finally {
            clock(context, if (followsSystem) refresh?.let { minOf(it, now.toInstant().plusSeconds(3600)) } else refresh)
        }
        watchSources(context, sourcesNeeded(context, calendar.isNotEmpty() || countdown.isNotEmpty()))
    }

    internal fun countdownTarget(options: WidgetSettings, events: List<Event>, exceptions: List<EventException>, today: LocalDate = LocalDate.now()): Pair<String, LocalDate>? {
        val zone = ZoneId.systemDefault()
        val matches = events.filter { countdownMatches(options, it) }
        val next = if (matches.isEmpty()) null else EventEngine.occurrences(matches, today, today.plusDays(400), exceptions = exceptions).firstOrNull { it.start.withZoneSameInstant(zone).toLocalDate() >= today }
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
    private data class Look(val lightInk: Boolean, val foreground: Int, val background: Int, val accent: Int)
    private fun look(configuration: Configuration, settings: AppSettings, options: WidgetSettings): Look {
        val appDark = settings.theme == ThemeMode.DARK || settings.theme == ThemeMode.SYSTEM && configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        val dark = options.palette == WidgetPalette.DARK || options.palette == WidgetPalette.SYSTEM && appDark
        val lightInk = options.ink == WidgetInk.LIGHT || options.ink == WidgetInk.AUTO && dark
        val foreground = if (lightInk) Color.rgb(244, 244, 250) else Color.rgb(32, 32, 42)
        val background = if (dark) Color.rgb(29, 29, 36) else Color.rgb(248, 247, 250)
        return Look(lightInk, foreground, background, if (options.opacity < 70 || options.ink != WidgetInk.AUTO) foreground else readableAccent(settings.accent.toInt(), background))
    }
    private fun surface(views: RemoteViews, background: Int, options: WidgetSettings) {
        views.setViewVisibility(R.id.widget_surface, if (options.opacity == 0) View.GONE else View.VISIBLE)
        views.setImageViewResource(R.id.widget_surface, surfaceResource(options.corners))
        views.setInt(R.id.widget_surface, "setColorFilter", background or 0xFF000000.toInt())
        views.setInt(R.id.widget_surface, "setImageAlpha", options.opacity * 255 / 100)
    }

    internal fun renderCountdown(context: Context, id: Int, settings: AppSettings, events: List<Event>, exceptions: List<EventException>, options: WidgetSettings = WidgetSettingsStore(context).read(id),
        size: Pair<Int, Int>? = null, today: LocalDate = LocalDate.now()): RemoteViews {
        val configuration = context.resources.configuration
        val (width, height) = size ?: size(AppWidgetManager.getInstance(context).getAppWidgetOptions(id) ?: Bundle(), configuration.orientation == Configuration.ORIENTATION_LANDSCAPE, false)
        val (_, foreground, background, accent) = look(configuration, settings, options)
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
        val small = (big * .45f).coerceIn(11f, 18f)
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
        views.setOnClickPendingIntent(R.id.widget_root, if (target == null) configure(context, id) else open(context, target.second))
        return views
    }

    internal fun render(context: Context, id: Int, monthProvider: Boolean, settings: AppSettings, events: List<Event>, calendars: List<UserCalendar>, exceptions: List<EventException>, tasks: List<CalendarTask>, unavailable: Boolean,
        categories: List<EventCategory> = emptyList(), options: WidgetSettings = WidgetSettingsStore(context).read(id), size: Pair<Int, Int>? = null, shown: YearMonth = WidgetSettingsStore(context).month(id),
        week: LocalDate = WidgetSettingsStore(context).week(id), plans: List<ShiftPlan> = emptyList()): RemoteViews {
        val configuration = context.resources.configuration
        val (width, height) = size ?: size(AppWidgetManager.getInstance(context).getAppWidgetOptions(id) ?: Bundle(), configuration.orientation == Configuration.ORIENTATION_LANDSCAPE, monthProvider)
        val (lightInk, foreground, background, accent) = look(configuration, settings, options)
        val weekendDays = de.luma.calendar.ui.weekendDays(configuration.locales[0])
        val weekend = if (lightInk) Color.rgb(255, 154, 92) else Color.rgb(196, 82, 24)
        fun dim(color: Int, alpha: Int) = Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))
        fun paint(event: Event) = (categories.firstOrNull { it.id == event.categoryId }?.color ?: event.calendarColor(calendars)).toInt()
        val layout = effectiveLayout(options, monthProvider)
        val shiftStyle = effectiveShiftStyle(options, settings)
        val showMonth = layout == WidgetLayout.MONTH || layout == WidgetLayout.MONTH_AGENDA
        val showWeek = layout == WidgetLayout.WEEK
        val showEntries = layout != WidgetLayout.MONTH
        val wide = layout == WidgetLayout.MONTH_AGENDA && width >= 420 && width * 10 >= height * 14
        val today = LocalDate.now()
        val zone = ZoneId.systemDefault()
        fun weekStart(date: LocalDate) = de.luma.calendar.ui.weekStart(date, settings.mondayFirst)
        val current = if (showMonth) shown == YearMonth.from(today) else !showWeek || weekStart(week) == weekStart(today)
        val first = if (showMonth) shown.atDay(1) else if (current) today.withDayOfMonth(1) else weekStart(week)
        val locale = configuration.locales[0]
        val time = Formats.time(context, locale)
        val listStart = if (current) today else first
        val end = if (layout == WidgetLayout.DAY) listStart.plusDays(1) else listStart.plusDays(if (showWeek) 7 else options.horizon.toLong())
        val upcoming = EventEngine.occurrences(events, listStart, end, exceptions = exceptions, filterEvent = { options.includesEvent(it) && !ShiftEngine.isShift(it) })
            .filter { !current || it.end.toInstant() > Instant.now() }
        val views = RemoteViews(context.packageName, if (wide) R.layout.calendar_widget_wide else R.layout.calendar_widget)
        surface(views, background, options)
        val density = context.resources.displayMetrics.density
        fun px(dp: Float) = (dp * density).toInt()
        val pad = if (height < 240 || width < 200) 8 else if (options.density == WidgetDensity.COMPACT) 10 else 14
        val scale = options.textScale / 100f * configuration.fontScale
        val rowHeight = (maxOf(48f, (if (options.density == WidgetDensity.COMPACT) 48 else 54) * options.textScale / 100f) * configuration.fontScale).toInt()
        val shiftToday = if (options.shifts) events.filter { ShiftEngine.isShift(it) && ShiftEngine.dateOf(it) == today }.joinToString(" · ") {
            it.title + if (it.allDay) "" else " " + LocalDateTime.parse(it.start).format(time) + "–" + LocalDateTime.parse(it.end).format(time)
        } else ""
        val subtitle = if (unavailable) context.text("Gerätekalender prüfen") else if (showMonth) "" else shiftToday
        val showSubtitle = subtitle.isNotEmpty() && (unavailable || height >= 150)
        val headerHeight = maxOf(34, (26 * scale).toInt()) + if (showSubtitle) (20 * scale).toInt() else 0
        val showHeader = options.header && (if (showMonth) height >= 190 else height - pad * 2 >= headerHeight + rowHeight)
        views.setViewPadding(R.id.widget_content, px(pad.toFloat()), px(pad.toFloat()), px(pad.toFloat()), px(pad.toFloat()))
        views.setViewVisibility(R.id.widget_header, if (showHeader) View.VISIBLE else View.GONE)
        views.setViewVisibility(R.id.widget_subtitle, if (showSubtitle) View.VISIBLE else View.GONE)
        val arrows = options.arrows && (showMonth || showWeek)
        views.setViewVisibility(R.id.widget_prev, if (arrows) View.VISIBLE else View.GONE)
        views.setViewVisibility(R.id.widget_next, if (arrows) View.VISIBLE else View.GONE)
        views.setViewVisibility(R.id.widget_title, if (options.title) View.VISIBLE else View.GONE)
        views.setInt(R.id.widget_title, "setMaxWidth", px((width - pad * 2 - 34 * ((if (arrows) 2 else 0) + (if (options.add) 1 else 0) + (if (options.configure) 1 else 0))).coerceAtLeast(40).toFloat()))
        views.setViewVisibility(R.id.widget_add, if (options.add) View.VISIBLE else View.GONE)
        views.setViewVisibility(R.id.widget_configure, if (options.configure) View.VISIBLE else View.GONE)
        listOf(R.id.widget_prev, R.id.widget_next, R.id.widget_add, R.id.widget_configure).forEach { views.setInt(it, "setColorFilter", accent) }
        views.setContentDescription(R.id.widget_prev, context.text(if (showWeek) "Vorige Woche" else "Voriger Monat"))
        views.setContentDescription(R.id.widget_next, context.text(if (showWeek) "Nächste Woche" else "Nächster Monat"))
        views.setContentDescription(R.id.widget_add, context.text("Neuer Termin"))
        views.setContentDescription(R.id.widget_configure, context.text("Widget anpassen"))
        views.setTextColor(R.id.widget_title, accent)
        views.setTextColor(R.id.widget_subtitle, foreground)
        views.setTextViewTextSize(R.id.widget_title, TypedValue.COMPLEX_UNIT_SP, 18 * options.textScale / 100f)
        val weekTitle = weekStart(week).let { start -> context.text("KW") + " " + start.plusDays(if (settings.mondayFirst) 0 else 1).get(WeekFields.ISO.weekOfWeekBasedYear()) + " · " + start.format(Formats.numericDay(locale)) + "–" + start.plusDays(6).format(Formats.numericDay(locale)) }
        views.setTextViewText(R.id.widget_title, if (showMonth) first.format(Formats.monthTitle(locale)) else if (showWeek) weekTitle else today.format(Formats.pattern(locale, "MMMMEEEd")))
        views.setTextViewText(R.id.widget_subtitle, subtitle)
        views.setOnClickPendingIntent(R.id.widget_configure, configure(context, id))
        views.setOnClickPendingIntent(R.id.widget_prev, navigate(context, id, -1, showWeek))
        views.setOnClickPendingIntent(R.id.widget_next, navigate(context, id, 1, showWeek))
        views.setOnClickPendingIntent(R.id.widget_title, if (current) open(context, today) else navigate(context, id, 0, showWeek))
        views.setOnClickPendingIntent(R.id.widget_root, open(context, today))
        views.setOnClickPendingIntent(R.id.widget_add, open(context, if (current) today else first, add = true))
        val available = height - pad * 2 - (if (showHeader) headerHeight else 0)
        var gridHeight = 0
        var monthTooSmall = false
        if (showMonth || showWeek) {
            val start = weekStart(if (showWeek) week else first)
            val rows = if (showWeek) 1 else ((first.lengthOfMonth() + ChronoUnit.DAYS.between(start, first) + 6) / 7).toInt()
            val names = if (options.weekdays) maxOf(16, (16 * scale).toInt()) else 0
            val occurrences = EventEngine.occurrences(events, start, start.plusDays(rows * 7L), exceptions = exceptions, filterEvent = options::includesEvent)
                .sortedWith(compareBy({ !ShiftEngine.isShift(it.event) }, { !it.event.allDay }, { it.start }))
            fun onDay(date: LocalDate): List<Occurrence> {
                val from = date.atStartOfDay(zone).toInstant(); val until = date.plusDays(1).atStartOfDay(zone).toInstant()
                return occurrences.filter { if (ShiftEngine.isShift(it.event)) ShiftEngine.dateOf(it.event) == date else it.start.toInstant() < until && it.end.toInstant() > from }
            }
            val busiest = if (!showWeek) 0 else (0L..6L).maxOf { offset -> onDay(start.plusDays(offset)).count { shiftStyle == WidgetShiftStyle.CHIP || !ShiftEngine.isShift(it.event) } }
            val space = when {
                wide || !showEntries -> available
                showWeek -> minOf(available * 45 / 100, names + ((34 + 16 * minOf(busiest, 5)) * maxOf(1f, scale)).toInt())
                else -> minOf(maxOf(available * 60 / 100, names + rows * 26), names + rows * 72)
            }
            val cellHeight = (space - names) / rows
            monthTooSmall = cellHeight < 16
            if (!monthTooSmall) {
                val gridWidth = (if (wide) (width - pad * 2 - 12) * 14 / 24 else width - pad * 2) - if (options.weekNumbers) 18 else 0
                val cellWidth = gridWidth / 7f
                val numberSize = minOf(13f * options.textScale / 100f, cellWidth * .5f / configuration.fontScale, (cellHeight - 4) * .6f / configuration.fontScale)
                val numberHeight = minOf(cellHeight - 2, (numberSize * configuration.fontScale * 1.35f).toInt() + 2)
                val chipSize = maxOf(7.5f, 9f * options.textScale / 100f)
                val chipHeight = (chipSize * configuration.fontScale * 1.3f).toInt() + 1
                val fit = if (options.chips == WidgetChips.DOTS) 0 else (cellHeight - numberHeight - 2) / (chipHeight + 1)
                val chips = fit >= 1
                gridHeight = rows * cellHeight + names
                views.setViewVisibility(R.id.widget_days, View.VISIBLE)
                views.removeAllViews(R.id.widget_days)
                fun row(dates: List<LocalDate>, header: Boolean): RemoteViews {
                    val rv = RemoteViews(context.packageName, R.layout.widget_week_row)
                    if (options.weekNumbers) {
                        val week = RemoteViews(context.packageName, R.layout.widget_week_number)
                        week.setTextViewText(R.id.widget_week_number, if (header) "" else dates.first().plusDays(if (settings.mondayFirst) 0 else 1).get(WeekFields.ISO.weekOfWeekBasedYear()).toString())
                        week.setTextColor(R.id.widget_week_number, dim(foreground, 130))
                        week.setTextViewTextSize(R.id.widget_week_number, TypedValue.COMPLEX_UNIT_SP, minOf(9f * options.textScale / 100f, numberSize))
                        week.setInt(R.id.widget_week_number, "setHeight", px((if (header) names else if (chips) numberHeight else cellHeight).toFloat()))
                        rv.addView(R.id.widget_week_row, week)
                    }
                    dates.forEach { date ->
                        val day = RemoteViews(context.packageName, R.layout.widget_day)
                        val weekendDay = options.weekend && date.dayOfWeek in weekendDays
                        val outside = !header && showMonth && date.month != first.month
                        if (header) {
                            day.setTextViewText(R.id.widget_day_number, date.dayOfWeek.getDisplayName(java.time.format.TextStyle.NARROW, locale))
                            day.setTextColor(R.id.widget_day_number, if (weekendDay) weekend else dim(foreground, 190))
                            day.setTextViewTextSize(R.id.widget_day_number, TypedValue.COMPLEX_UNIT_SP, minOf(10.5f * options.textScale / 100f, numberSize))
                            day.setInt(R.id.widget_day_number, "setHeight", px(names.toFloat()))
                            day.setViewVisibility(R.id.widget_day_dots, View.GONE)
                            rv.addView(R.id.widget_week_row, day)
                            return@forEach
                        }
                        val all = onDay(date)
                        val shift = all.firstOrNull { ShiftEngine.isShift(it.event) }
                        val values = if (shiftStyle == WidgetShiftStyle.CHIP) all else all.filterNot { ShiftEngine.isShift(it.event) }
                        val holiday = options.weekend && values.any { it.event.category == Category.HOLIDAY }
                        val ink = if (weekendDay || holiday) weekend else foreground
                        if (shift != null && shiftStyle == WidgetShiftStyle.TINT) {
                            day.setViewVisibility(R.id.widget_day_tint, View.VISIBLE)
                            day.setInt(R.id.widget_day_tint, "setColorFilter", paint(shift.event) or 0xFF000000.toInt())
                            day.setInt(R.id.widget_day_tint, "setImageAlpha", if (outside) 36 else 76)
                        }
                        if (shift != null && shiftStyle == WidgetShiftStyle.CODE) {
                            val color = paint(shift.event) or 0xFF000000.toInt()
                            day.setViewVisibility(R.id.widget_day_code, View.VISIBLE)
                            day.setInt(R.id.widget_day_code_background, "setColorFilter", color)
                            day.setInt(R.id.widget_day_code_background, "setImageAlpha", if (outside) 115 else 255)
                            day.setTextViewText(R.id.widget_day_code_text, shiftCode(shift.event, plans))
                            day.setTextColor(R.id.widget_day_code_text, if (Color.luminance(color) > .5f) Color.rgb(24, 24, 32) else Color.WHITE)
                            day.setTextViewTextSize(R.id.widget_day_code_text, TypedValue.COMPLEX_UNIT_SP, minOf(8f * options.textScale / 100f, numberSize * .75f))
                        }
                        if (date == today) {
                            day.setViewVisibility(R.id.widget_day_mark, View.VISIBLE)
                            day.setInt(R.id.widget_day_mark, "setColorFilter", accent)
                            day.setTextColor(R.id.widget_day_number, if (Color.luminance(accent) > .45f) Color.rgb(24, 24, 32) else Color.WHITE)
                        } else day.setTextColor(R.id.widget_day_number, if (outside) dim(ink, 110) else ink)
                        day.setTextViewText(R.id.widget_day_number, date.dayOfMonth.toString())
                        day.setTextViewTextSize(R.id.widget_day_number, TypedValue.COMPLEX_UNIT_SP, numberSize)
                        day.setInt(R.id.widget_day_number, "setHeight", px((if (chips) numberHeight else minOf(numberHeight + 4, cellHeight - 12)).toFloat()))
                        day.setInt(R.id.widget_day_column, "setMinimumHeight", px(cellHeight.toFloat()))
                        day.setInt(R.id.widget_day_column, "setGravity", if (chips) Gravity.TOP or Gravity.CENTER_HORIZONTAL else Gravity.CENTER)
                        if (chips) {
                            day.setViewVisibility(R.id.widget_day_dots, View.GONE)
                            day.setViewVisibility(R.id.widget_day_chips, View.VISIBLE)
                            val visible = if (values.size > fit && fit >= 2) fit - 1 else minOf(fit, values.size)
                            values.take(visible).forEach { o ->
                                val chip = RemoteViews(context.packageName, R.layout.widget_chip)
                                val color = paint(o.event)
                                val local = o.start.withZoneSameInstant(zone)
                                chip.setTextViewText(R.id.widget_chip_text, (if (options.chipTimes && !o.event.allDay && local.toLocalDate() == date) local.format(time) + " " else "") + o.title)
                                chip.setTextViewTextSize(R.id.widget_chip_text, TypedValue.COMPLEX_UNIT_SP, chipSize)
                                chip.setInt(R.id.widget_chip_text, "setHeight", px(chipHeight.toFloat()))
                                if (options.chips == WidgetChips.FILLED) {
                                    chip.setInt(R.id.widget_chip_background, "setColorFilter", color)
                                    chip.setTextColor(R.id.widget_chip_text, if (Color.luminance(color) > .5f) Color.rgb(24, 24, 32) else Color.WHITE)
                                } else {
                                    chip.setViewVisibility(R.id.widget_chip_background, View.GONE)
                                    chip.setTextColor(R.id.widget_chip_text, readableAccent(color or 0xFF000000.toInt(), background))
                                }
                                day.addView(R.id.widget_day_chips, chip)
                            }
                            if (values.size > visible && visible >= fit) {
                                day.setViewVisibility(R.id.widget_day_more, View.VISIBLE)
                                day.setTextViewText(R.id.widget_day_more, "+" + (values.size - visible))
                                day.setTextColor(R.id.widget_day_more, dim(foreground, 200))
                                day.setTextViewTextSize(R.id.widget_day_more, TypedValue.COMPLEX_UNIT_SP, minOf(8f * options.textScale / 100f, numberSize * .75f))
                            }
                            if (values.size > visible && visible < fit) {
                                val more = RemoteViews(context.packageName, R.layout.widget_chip)
                                more.setViewVisibility(R.id.widget_chip_background, View.GONE)
                                more.setTextViewText(R.id.widget_chip_text, "+" + (values.size - visible))
                                more.setTextColor(R.id.widget_chip_text, dim(foreground, 200))
                                more.setTextViewTextSize(R.id.widget_chip_text, TypedValue.COMPLEX_UNIT_SP, chipSize)
                                more.setInt(R.id.widget_chip_text, "setHeight", px(chipHeight.toFloat()))
                                day.addView(R.id.widget_day_chips, more)
                            }
                        } else {
                            day.setTextViewText(R.id.widget_day_dots, if (values.isEmpty()) "" else "●".repeat(minOf(3, values.size)))
                            day.setTextColor(R.id.widget_day_dots, values.firstOrNull()?.event?.let(::paint) ?: accent)
                        }
                        day.setContentDescription(R.id.widget_day_root, listOfNotNull(date.format(DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.FULL).withLocale(locale)),
                            shift?.takeIf { shiftStyle != WidgetShiftStyle.CHIP }?.title, context.plural("%1\$s Termine", values.size)).joinToString(", "))
                        day.setOnClickPendingIntent(R.id.widget_day_root, open(context, date))
                        rv.addView(R.id.widget_week_row, day)
                    }
                    return rv
                }
                if (options.weekdays) views.addView(R.id.widget_days, row((0L..6L).map { start.plusDays(it) }, true))
                repeat(rows) { number -> views.addView(R.id.widget_days, row((0L..6L).map { start.plusDays(number * 7L + it) }, false)) }
            }
        }
        val space = available - if (wide) 0 else gridHeight
        val limit = if (showEntries) minOf(options.entries, (space / rowHeight).coerceIn(1, 15)) else 0
        data class Entry(val date: LocalDate, val title: String, val detail: String, val color: Int, val intent: PendingIntent, val check: PendingIntent? = null)
        val rows = upcoming.take(limit).map { o ->
            val date = o.start.withZoneSameInstant(zone).toLocalDate()
            val shown = maxOf(date, listStart)
            val start = if (o.event.allDay) context.text("ganztägig") else o.start.withZoneSameInstant(zone).format(time)
            val detail = listOf(dayLabel(context, shown, today, locale), start,
                if (options.calendarNames) o.event.calendarLabel(calendars) { context.text(it) } else "", if (options.locations) o.event.location else "").filter { it.isNotBlank() }.joinToString(" · ")
            Entry(shown, o.title, detail, paint(o.event), open(context, shown, o.event.id, occurrenceKey = o.key))
        } + if (options.tasks) tasks.filter { !it.completed && (options.calendars == null || it.calendarId in options.calendars) && (it.due == null || LocalDate.parse(it.due) < end) }.sortedBy { it.due?.let(LocalDate::parse) ?: today }.take(limit).map { task ->
            val date = task.due?.let(LocalDate::parse) ?: today
            Entry(date, task.title, context.text(if (date < today) "Überfällig" else "Aufgabe") + if (task.due == null) "" else " · " + dayLabel(context, date, today, locale),
                (calendars.firstOrNull { it.id == task.calendarId }?.color ?: settings.accent).toInt(), open(context, date, page = "tasks"), complete(context, task))
        } else emptyList()
        views.removeAllViews(R.id.widget_items)
        rows.sortedBy { it.date }.take(limit).forEach { entry ->
            val item = RemoteViews(context.packageName, R.layout.widget_event)
            item.setInt(R.id.widget_event_root, "setMinimumHeight", px(rowHeight.toFloat()))
            item.setTextColor(R.id.widget_event_time, accent)
            item.setTextColor(R.id.widget_event_title, foreground)
            item.setTextViewTextSize(R.id.widget_event_title, TypedValue.COMPLEX_UNIT_SP, 14 * options.textScale / 100f)
            item.setTextViewTextSize(R.id.widget_event_time, TypedValue.COMPLEX_UNIT_SP, 11 * options.textScale / 100f)
            item.setInt(R.id.widget_calendar_color, "setColorFilter", entry.color)
            item.setTextViewText(R.id.widget_event_time, entry.detail)
            item.setTextViewText(R.id.widget_event_title, entry.title)
            item.setOnClickPendingIntent(R.id.widget_event_root, entry.intent)
            if (entry.check != null) {
                item.setViewVisibility(R.id.widget_event_check, View.VISIBLE)
                item.setInt(R.id.widget_event_check, "setColorFilter", if (options.opacity < 70 || options.ink != WidgetInk.AUTO) foreground else readableAccent(entry.color or 0xFF000000.toInt(), background))
                item.setContentDescription(R.id.widget_event_check, context.text("Als erledigt markieren") + ": " + entry.title)
                item.setOnClickPendingIntent(R.id.widget_event_check, entry.check)
            }
            views.addView(R.id.widget_items, item)
        }
        if (monthTooSmall || rows.isEmpty() && limit > 0) {
            val item = RemoteViews(context.packageName, R.layout.widget_event)
            item.setTextViewText(R.id.widget_event_title, context.text(if (monthTooSmall) "Für die Monatsansicht das Widget höher ziehen." else if (unavailable) "Gerätekalender nicht verfügbar" else "Platz für deine Pläne."))
            item.setTextColor(R.id.widget_event_title, foreground)
            item.setTextViewText(R.id.widget_event_time, context.text(if (unavailable) "Verbindungen in Gimbo Kalender prüfen" else "Keine Einträge im gewählten Zeitraum"))
            item.setInt(R.id.widget_event_root, "setMinimumHeight", px(rowHeight.toFloat()))
            item.setTextColor(R.id.widget_event_time, accent)
            item.setViewVisibility(R.id.widget_calendar_color, View.INVISIBLE)
            views.addView(R.id.widget_items, item)
        }
        return views
    }
}

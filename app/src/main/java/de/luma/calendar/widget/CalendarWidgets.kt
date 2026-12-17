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
    override fun onDeleted(context: Context, ids: IntArray) { ids.forEach { WidgetSettingsStore(context).remove(it) } }
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = refresh(context)
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) = refresh(context)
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
            null, Intent.ACTION_LOCALE_CHANGED, Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_TIME_CHANGED -> Unit
            else -> return
        }
        val result = goAsync()
        (context.applicationContext as CalendarApplication).scope.launch {
            try { logged("Cannot update widgets") { CalendarWidgets.update(context) } } finally { result?.finish() }
        }
    }
}
class AgendaWidget : CalendarWidget()
class MonthWidget : CalendarWidget()
class NextWidget : CalendarWidget()
class CountdownWidget : CalendarWidget()

internal class WidgetData(val settings: AppSettings, val events: List<Event>, val calendars: List<UserCalendar>, val exceptions: List<EventException>,
    val tasks: List<CalendarTask>, val categories: List<EventCategory>, val sources: List<DeviceCalendarSource>, val shifts: Boolean) {
    fun unavailable(options: WidgetSettings) = sources.any { it.status != SourceStatus.READY && (options.calendars == null || it.calendar.displayId in options.calendars) }
}

object CalendarWidgets {
    const val MONTH = "de.luma.calendar.widget.MONTH"
    const val WEEK = "de.luma.calendar.widget.WEEK"
    private val updateMutex = Mutex()
    internal fun open(context: Context, date: LocalDate, eventId: Long = -1, add: Boolean = false, occurrenceKey: String? = null, page: String? = null): PendingIntent = PendingIntent.getActivity(context, 0,
        Intent(context, MainActivity::class.java).setData(Uri.parse("luma://widget/$date/$eventId/$add/${Uri.encode(occurrenceKey.orEmpty())}/${page.orEmpty()}"))
            .putExtra("date", date.toString()).putExtra("eventId", eventId).putExtra("add", add).putExtra("occurrenceKey", occurrenceKey).putExtra("page", page),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    internal fun navigate(context: Context, id: Int, amount: Int, week: Boolean = false): PendingIntent = PendingIntent.getBroadcast(context, id,
        Intent(context, WidgetClockReceiver::class.java).setAction(if (week) WEEK else MONTH).setData(Uri.parse("luma://widget-${if (week) "week" else "month"}/$id/$amount"))
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id).putExtra(if (week) "weeks" else "months", amount), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    private fun configure(context: Context, id: Int): PendingIntent = PendingIntent.getActivity(context, id, Intent(context, WidgetConfigurationActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun midnight(context: Context): PendingIntent = PendingIntent.getBroadcast(context, 0, Intent(context, WidgetClockReceiver::class.java).setData(Uri.parse("luma://widget-clock")), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    internal fun nextMidnight(now: ZonedDateTime): Instant = now.toLocalDate().plusDays(1).atStartOfDay(now.zone).toInstant()
    private fun clock(context: Context, active: Boolean) {
        val alarm = context.getSystemService(AlarmManager::class.java)
        if (active) alarm.setWindow(AlarmManager.RTC, nextMidnight(ZonedDateTime.now()).toEpochMilli(), 10 * 60_000L, midnight(context)) else alarm.cancel(midnight(context))
    }
    internal fun size(options: Bundle, landscape: Boolean, monthProvider: Boolean): Pair<Int, Int> {
        fun dp(primary: String, fallback: String, default: Int) = options.getInt(primary, 0).takeIf { it > 0 } ?: options.getInt(fallback, 0).takeIf { it > 0 } ?: default
        val width = dp(if (landscape) AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH else AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 320)
        val height = dp(if (landscape) AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT else AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, if (monthProvider) 350 else 220)
        return width.coerceIn(120, 900) to height.coerceIn(100, 900)
    }
    internal fun surfaceScale(width: Int, height: Int, density: Float): Float = minOf(density, kotlin.math.sqrt(1_500_000f / (width * height))).coerceAtLeast(.25f)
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
        return WidgetData(settings, events, snapshot.calendars + linked.calendars + ShiftEngine.calendars(plans), snapshot.exceptions, snapshot.tasks, snapshot.categories, linked.sources, plans.any { it.enabled })
    }

    suspend fun update(context: Context) = updateMutex.withLock {
        val local = AppLocale.wrap(context)
        val manager = AppWidgetManager.getInstance(context)
        val agenda = manager.getAppWidgetIds(ComponentName(context, AgendaWidget::class.java))
        val month = manager.getAppWidgetIds(ComponentName(context, MonthWidget::class.java))
        val next = manager.getAppWidgetIds(ComponentName(context, NextWidget::class.java))
        val countdown = manager.getAppWidgetIds(ComponentName(context, CountdownWidget::class.java))
        val calendar = agenda + month + next
        clock(context, calendar.isNotEmpty() || countdown.isNotEmpty())
        val store = WidgetSettingsStore(context)
        if (calendar.isNotEmpty()) {
            val data = load(context, calendar.flatMap { listOf(store.month(it), YearMonth.from(store.week(it))) })
            fun draw(id: Int, monthProvider: Boolean) {
                val options = store.read(id)
                manager.updateAppWidget(id, render(local, id, monthProvider, data.settings, data.events, data.calendars, data.exceptions, data.tasks, data.unavailable(options), data.categories, options))
            }
            (agenda + next).forEach { draw(it, false) }
            month.forEach { draw(it, true) }
        }
        if (countdown.isNotEmpty()) {
            val data = load(context, countdownWindow())
            countdown.forEach { manager.updateAppWidget(it, renderCountdown(local, it, data.settings, data.events, data.exceptions, store.read(it))) }
        }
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
    private fun surface(context: Context, views: RemoteViews, width: Int, height: Int, background: Int, options: WidgetSettings) {
        val pixels = surfaceScale(width, height, context.resources.displayMetrics.density)
        val surface = Bitmap.createBitmap((width * pixels).toInt().coerceAtLeast(1), (height * pixels).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        Canvas(surface).drawRoundRect(0f, 0f, surface.width.toFloat(), surface.height.toFloat(), options.corners * pixels, options.corners * pixels, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = background; alpha = options.opacity * 255 / 100 })
        views.setImageViewBitmap(R.id.widget_surface, surface)
    }

    internal fun renderCountdown(context: Context, id: Int, settings: AppSettings, events: List<Event>, exceptions: List<EventException>, options: WidgetSettings = WidgetSettingsStore(context).read(id),
        size: Pair<Int, Int>? = null, today: LocalDate = LocalDate.now()): RemoteViews {
        val configuration = context.resources.configuration
        val (width, height) = size ?: size(AppWidgetManager.getInstance(context).getAppWidgetOptions(id) ?: Bundle(), configuration.orientation == Configuration.ORIENTATION_LANDSCAPE, false)
        val (_, foreground, background, accent) = look(configuration, settings, options)
        val views = RemoteViews(context.packageName, R.layout.countdown_widget)
        surface(context, views, width, height, background, options)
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
        week: LocalDate = WidgetSettingsStore(context).week(id)): RemoteViews {
        val configuration = context.resources.configuration
        val (width, height) = size ?: size(AppWidgetManager.getInstance(context).getAppWidgetOptions(id) ?: Bundle(), configuration.orientation == Configuration.ORIENTATION_LANDSCAPE, monthProvider)
        val (lightInk, foreground, background, accent) = look(configuration, settings, options)
        val weekendDays = de.luma.calendar.ui.weekendDays(configuration.locales[0])
        val weekend = if (lightInk) Color.rgb(255, 154, 92) else Color.rgb(196, 82, 24)
        fun dim(color: Int, alpha: Int) = Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))
        fun paint(event: Event) = (categories.firstOrNull { it.id == event.categoryId }?.color ?: event.calendarColor(calendars)).toInt()
        val layout = if (options.layout == WidgetLayout.DEFAULT) if (monthProvider) WidgetLayout.MONTH_AGENDA else WidgetLayout.AGENDA else options.layout
        val showMonth = layout == WidgetLayout.MONTH || layout == WidgetLayout.MONTH_AGENDA
        val showWeek = layout == WidgetLayout.WEEK
        val showEntries = layout != WidgetLayout.MONTH
        val wide = layout == WidgetLayout.MONTH_AGENDA && width >= 420 && width * 10 >= height * 14
        val today = LocalDate.now()
        val zone = ZoneId.systemDefault()
        fun weekStart(date: LocalDate) = date.minusDays((if (settings.mondayFirst) date.dayOfWeek.value - 1 else date.dayOfWeek.value % 7).toLong())
        val current = if (showMonth) shown == YearMonth.from(today) else !showWeek || weekStart(week) == weekStart(today)
        val first = if (showMonth) shown.atDay(1) else if (current) today.withDayOfMonth(1) else weekStart(week)
        val locale = configuration.locales[0]
        val time = Formats.time(context, locale)
        val listStart = if (current) today else first
        val end = if (layout == WidgetLayout.DAY) listStart.plusDays(1) else listStart.plusDays(if (showWeek) 7 else options.horizon.toLong())
        val upcoming = EventEngine.occurrences(events, listStart, end, exceptions = exceptions, filterEvent = { options.includesEvent(it) && !ShiftEngine.isShift(it) })
            .filter { !current || it.end.toInstant() > Instant.now() }
        val views = RemoteViews(context.packageName, if (wide) R.layout.calendar_widget_wide else R.layout.calendar_widget)
        surface(context, views, width, height, background, options)
        val density = context.resources.displayMetrics.density
        fun px(dp: Float) = (dp * density).toInt()
        val pad = if (height < 240 || width < 200) 8 else if (options.density == WidgetDensity.COMPACT) 10 else 14
        val scale = options.textScale / 100f * configuration.fontScale
        val rowHeight = (maxOf(48f, (if (options.density == WidgetDensity.COMPACT) 48 else 54) * options.textScale / 100f) * configuration.fontScale).toInt()
        val shiftToday = if (options.shifts) events.filter { ShiftEngine.isShift(it) && ShiftEngine.dateOf(it) == today }.joinToString(" · ") {
            it.title + if (it.allDay) "" else " " + LocalDateTime.parse(it.start).format(time) + "–" + LocalDateTime.parse(it.end).format(time)
        } else ""
        val showSubtitle = unavailable || !showMonth && height >= 240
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
        views.setTextViewText(R.id.widget_title, if (showMonth) first.format(Formats.monthTitle(locale)) else if (showWeek) weekTitle else context.text(layout.label))
        views.setTextViewText(R.id.widget_subtitle, if (unavailable) context.text("Gerätekalender prüfen") else listOf(today.format(Formats.dayTitle(locale)), shiftToday).filter { it.isNotEmpty() }.joinToString(" · "))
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
            val space = when {
                wide || !showEntries -> available
                showWeek -> minOf(available * 45 / 100, names + 120)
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
                val occurrences = EventEngine.occurrences(events, start, start.plusDays(rows * 7L), exceptions = exceptions, filterEvent = options::includesEvent)
                    .sortedWith(compareBy({ !ShiftEngine.isShift(it.event) }, { !it.event.allDay }, { it.start }))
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
                        val from = date.atStartOfDay(zone).toInstant(); val until = date.plusDays(1).atStartOfDay(zone).toInstant()
                        val values = occurrences.filter { if (ShiftEngine.isShift(it.event)) ShiftEngine.dateOf(it.event) == date else it.start.toInstant() < until && it.end.toInstant() > from }
                        val ink = if (weekendDay) weekend else foreground
                        if (date == today) {
                            day.setViewVisibility(R.id.widget_day_mark, View.VISIBLE)
                            day.setInt(R.id.widget_day_mark, "setColorFilter", accent)
                            day.setTextColor(R.id.widget_day_number, if (Color.luminance(accent) > .45f) Color.rgb(24, 24, 32) else Color.WHITE)
                        } else day.setTextColor(R.id.widget_day_number, if (outside) dim(ink, 110) else ink)
                        day.setTextViewText(R.id.widget_day_number, date.dayOfMonth.toString())
                        day.setTextViewTextSize(R.id.widget_day_number, TypedValue.COMPLEX_UNIT_SP, numberSize)
                        day.setInt(R.id.widget_day_number, "setHeight", px((if (chips) numberHeight else minOf(numberHeight + 4, cellHeight - 12)).toFloat()))
                        day.setInt(R.id.widget_day_root, "setMinimumHeight", px(cellHeight.toFloat()))
                        day.setInt(R.id.widget_day_root, "setGravity", if (chips) Gravity.TOP or Gravity.CENTER_HORIZONTAL else Gravity.CENTER)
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
                        day.setContentDescription(R.id.widget_day_root, date.format(DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.FULL).withLocale(locale)) + ", " + context.plural("%1\$s Termine", values.size))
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
        data class Entry(val date: LocalDate, val title: String, val detail: String, val color: Int, val intent: PendingIntent)
        val rows = upcoming.take(limit).map { o ->
            val date = o.start.withZoneSameInstant(zone).toLocalDate()
            val start = if (o.event.allDay) context.text("ganztägig") else o.start.withZoneSameInstant(zone).format(time)
            val detail = listOf(date.format(Formats.numericDay(locale)), start,
                if (options.calendarNames) o.event.calendarLabel(calendars) { context.text(it) } else "", if (options.locations) o.event.location else "").filter { it.isNotBlank() }.joinToString(" · ")
            Entry(date, o.title, detail, paint(o.event), open(context, date, o.event.id, occurrenceKey = o.key))
        } + if (options.tasks) tasks.filter { !it.completed && (options.calendars == null || it.calendarId in options.calendars) && (it.due == null || LocalDate.parse(it.due) < end) }.sortedBy { it.due?.let(LocalDate::parse) ?: today }.take(limit).map { task ->
            val date = task.due?.let(LocalDate::parse) ?: today
            Entry(date, "○  " + task.title, context.text(if (date < today) "Überfällig" else "Aufgabe") + if (task.due == null) "" else " · " + date.format(DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.SHORT).withLocale(locale)), (calendars.firstOrNull { it.id == task.calendarId }?.color ?: settings.accent).toInt(), open(context, date, page = "tasks"))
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

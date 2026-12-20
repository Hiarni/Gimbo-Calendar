package de.luma.calendar.widget

import android.appwidget.AppWidgetManager
import android.content.*
import android.content.res.Configuration
import android.os.Bundle
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.lifecycleScope
import de.luma.calendar.data.*
import de.luma.calendar.i18n.*
import de.luma.calendar.model.*
import de.luma.calendar.ui.DatePickerDialog
import de.luma.calendar.ui.GimboTheme
import kotlinx.coroutines.*
import java.time.LocalDate
import java.time.ZoneId

class WidgetConfigurationActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) { super.attachBaseContext(AppLocale.wrap(newBase)) }
    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED)
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val info = AppWidgetManager.getInstance(this).getAppWidgetInfo(id)
        if (id <= 0 || info?.provider?.packageName != packageName) { finish(); return }
        val monthProvider = CalendarWidgets.isMonthProvider(this, id)
        val countdown = CalendarWidgets.isCountdownProvider(this, id)
        val store = WidgetSettingsStore(this)
        val initial = store.read(id)
        setContent {
            val t = texts()
            val data by produceState<WidgetData?>(null) { value = withContext(Dispatchers.IO) { runCatching { CalendarWidgets.load(this@WidgetConfigurationActivity, if (countdown) CalendarWidgets.countdownWindow() else listOf(store.month(id), java.time.YearMonth.from(store.week(id)))) }.getOrElse { CalendarWidgets.load(this@WidgetConfigurationActivity, emptyList()) } } }
            var options by rememberSaveable { mutableStateOf(initial) }
            var tab by rememberSaveable { mutableIntStateOf(0) }
            var saving by remember { mutableStateOf(false) }
            var error by remember { mutableStateOf<String?>(null) }
            val calendars = data?.calendars?.filterNot { ShiftEngine.isShiftCalendar(it.id) }
            val upcoming = remember(data) { if (countdown) data?.let { upcoming(it) } else null }
            GimboTheme(SettingsStore(this).read()) {
                Scaffold(topBar = { TopAppBar(title = { Text(t("Widget anpassen")) }, navigationIcon = { TextButton({ finish() }, enabled = !saving) { Text(t("Abbrechen")) } }) },
                    bottomBar = { Surface { Button({
                        saving = true
                        lifecycleScope.launch {
                            try {
                                withContext(Dispatchers.IO) { store.write(id, options); de.luma.calendar.logged("Cannot update widgets") { CalendarWidgets.update(this@WidgetConfigurationActivity) } }
                                setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)); finish()
                            } catch (cancelled: CancellationException) { throw cancelled }
                            catch (_: Exception) { error = t("Widget konnte nicht gespeichert werden."); saving = false }
                        }
                    }, Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp), enabled = data != null && !saving) { Text(t(if (saving) "Speichert…" else "Speichern")) } } }) { padding ->
                    BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
                        val side = maxWidth > maxHeight && maxWidth >= 600.dp
                        val previewHeight = minOf(maxHeight * .42f, 340.dp)
                        val preview: @Composable (Modifier) -> Unit = { modifier -> WidgetLivePreview(id, monthProvider, countdown, options, data, modifier) }
                        val settings: @Composable (Modifier) -> Unit = { modifier ->
                            Column(modifier.widthIn(max = 1000.dp)) {
                                PrimaryScrollableTabRow(tab, edgePadding = 12.dp) { (if (countdown) listOf("Ziel", "Darstellung") else listOf("Inhalt", "Kopfzeile", "Darstellung", "Kalender")).forEachIndexed { index, label -> Tab(tab == index, { tab = index }, text = { Text(t(label), maxLines = 1) }) } }
                                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                    if (countdown) when (tab) {
                                        0 -> target(options, upcoming) { options = it }
                                        else -> look(options) { options = it }
                                    } else when (tab) {
                                        0 -> content(options, monthProvider, data?.shifts == true) { options = it }
                                        1 -> header(options) { options = it }
                                        2 -> look(options) { options = it }
                                        else -> sources(options, calendars, data?.shifts == true) { options = it }
                                    }
                                    item { Text(t("Diese Auswahl gilt nur für dieses Widget."), style = MaterialTheme.typography.bodySmall) }
                                    if (error != null) item { Text(error!!, color = MaterialTheme.colorScheme.error) }
                                }
                            }
                        }
                        if (side) Row(Modifier.fillMaxSize()) { preview(Modifier.weight(1f).fillMaxHeight()); settings(Modifier.weight(1.2f)) }
                        else Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) { preview(Modifier.fillMaxWidth().height(previewHeight)); settings(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

private fun LazyListScope.content(options: WidgetSettings, monthProvider: Boolean, shifts: Boolean, change: (WidgetSettings) -> Unit) {
    val layout = CalendarWidgets.effectiveLayout(options, monthProvider)
    item { WidgetSection("Was zeigt das Widget?") {
        listOf(WidgetLayout.MONTH_AGENDA to ("Kalender und Termine" to "Monat oben, die nächsten Termine darunter"), WidgetLayout.MONTH to ("Nur Kalender" to "Großer Monat mit farbigen Einträgen"),
            WidgetLayout.AGENDA to ("Nur Termine" to "Liste der nächsten Termine"), WidgetLayout.WEEK to ("Woche und Termine" to "Die aktuelle Woche, darunter die Termine"),
            WidgetLayout.DAY to ("Nur heute" to "Die Termine des heutigen Tages")).forEach { (value, text) ->
            WidgetOption(text.first, text.second, layout == value) { change(options.copy(layout = value)) }
        }
    } }
    if (layout != WidgetLayout.AGENDA && layout != WidgetLayout.DAY) item { WidgetSection("Kalenderansicht") {
        WidgetToggle("ISO-Kalenderwochen anzeigen", options.weekNumbers) { change(options.copy(weekNumbers = it)) }
        WidgetToggle("Wochentage anzeigen", options.weekdays) { change(options.copy(weekdays = it)) }
        WidgetToggle("Wochenenden und Feiertage hervorheben", options.weekend) { change(options.copy(weekend = it)) }
        val t = texts()
        Text(t("Einträge im Kalender"), style = MaterialTheme.typography.labelLarge)
        WidgetChoices(WidgetChips.entries, options.chips, { t(it.label) }) { change(options.copy(chips = it)) }
        if (options.chips != WidgetChips.DOTS) WidgetToggle("Uhrzeit in Einträgen", options.chipTimes) { change(options.copy(chipTimes = it)) }
        if (shifts && options.shifts) {
            Text(t("Schichten im Kalender"), style = MaterialTheme.typography.labelLarge)
            WidgetChoices(WidgetShiftStyle.entries, options.shiftStyle, { t(it.label) }) { change(options.copy(shiftStyle = it)) }
        }
        Text(t("Je höher das Widget, desto mehr Einträge passen in einen Tag."), style = MaterialTheme.typography.bodySmall)
    } }
    if (layout != WidgetLayout.MONTH) item { WidgetSection("Termine und Aufgaben") {
        val t = texts()
        WidgetSlider(t.plural("Höchstens %1\$s Einträge", options.entries), options.entries, 1..15, 13) { change(options.copy(entries = it)) }
        WidgetChoices(listOf(1, 7, 14, 30, 90), options.horizon, { t.plural("%1\$s Tage", it) }) { change(options.copy(horizon = it)) }
        WidgetToggle("Aufgaben anzeigen", options.tasks) { change(options.copy(tasks = it)) }
        if (options.tasks) Text(t("Ein Tipp auf den Kreis hakt die Aufgabe direkt im Widget ab."), style = MaterialTheme.typography.bodySmall)
        WidgetToggle("Kalendernamen anzeigen", options.calendarNames) { change(options.copy(calendarNames = it)) }
        WidgetToggle("Orte anzeigen", options.locations) { change(options.copy(locations = it)) }
        Text(t("Die verfügbare Widgethöhe begrenzt die Anzahl zusätzlich."), style = MaterialTheme.typography.bodySmall)
    } }
}

private fun LazyListScope.header(options: WidgetSettings, change: (WidgetSettings) -> Unit) {
    item { WidgetSection("Kopfzeile") {
        WidgetToggle("Kopfzeile anzeigen", options.header) { change(options.copy(header = it)) }
        if (options.header) {
            HorizontalDivider()
            WidgetToggle("Monatsname und Titel", options.title) { change(options.copy(title = it)) }
            WidgetToggle("Pfeile zum Blättern", options.arrows) { change(options.copy(arrows = it)) }
            WidgetToggle("Plus für neuen Termin", options.add) { change(options.copy(add = it)) }
            WidgetToggle("Schaltfläche Widget anpassen", options.configure) { change(options.copy(configure = it)) }
        }
    } }
    item { Text(texts()("Ein Tipp auf den Titel springt zurück zum aktuellen Monat oder zur aktuellen Woche. Ausgeblendete Bedienelemente lassen sich über die Widget-Einstellungen des Startbildschirms wieder einschalten."), style = MaterialTheme.typography.bodySmall) }
}

private fun LazyListScope.look(options: WidgetSettings, change: (WidgetSettings) -> Unit) {
    item { WidgetSection("Schnellvorlagen") { val t = texts(); WidgetChoices(listOf("Klar", "Glas", "Transparent"), "", { t(it) }) {
        change(when (it) {
            "Klar" -> options.copy(opacity = 100, palette = WidgetPalette.SYSTEM, ink = WidgetInk.AUTO, density = WidgetDensity.COMFORTABLE, textScale = 100, corners = 24)
            "Glas" -> options.copy(opacity = 25, palette = WidgetPalette.DARK, ink = WidgetInk.LIGHT, corners = 28)
            else -> options.copy(opacity = 0, ink = WidgetInk.LIGHT, density = WidgetDensity.COMPACT)
        })
    } } }
    item { WidgetSection("Farben") {
        val t = texts()
        WidgetChoices(WidgetPalette.entries, options.palette, { t(it.label) }) { change(options.copy(palette = it)) }
        WidgetChoices(WidgetInk.entries, options.ink, { t(it.label) }) { change(options.copy(ink = it)) }
        Text(t("Bei transparentem Hintergrund die Schrift passend zum Hintergrundbild wählen."), style = MaterialTheme.typography.bodySmall)
    } }
    item { WidgetSection("Form und Größe") {
        val t = texts()
        WidgetSlider(t("Hintergrunddeckung: %1\$s %%", options.opacity), options.opacity, 0..100, 19) { change(options.copy(opacity = it)) }
        WidgetSlider(t("Schriftgröße: %1\$s %%", options.textScale), options.textScale, 80..140, 11) { change(options.copy(textScale = it)) }
        WidgetSlider(t("Runde Ecken: %1\$s", options.corners), options.corners, 0..32, 7) { change(options.copy(corners = it)) }
        WidgetChoices(WidgetDensity.entries, options.density, { t(it.label) }) { change(options.copy(density = it)) }
        Text(t("Die Größe stellst du auf dem Startbildschirm durch langes Drücken und Ziehen ein. Der Inhalt passt sich der verfügbaren Breite und Höhe an."), style = MaterialTheme.typography.bodySmall)
    } }
}

private fun LazyListScope.sources(options: WidgetSettings, calendars: List<UserCalendar>?, shifts: Boolean, change: (WidgetSettings) -> Unit) {
    item { WidgetSection("Kalenderauswahl") {
        WidgetToggle("Alle Kalender", options.calendars == null) { change(options.copy(calendars = if (it) null else calendars.orEmpty().map { c -> c.id }.toSet())) }
        WidgetToggle("Feiertage anzeigen", options.holidays) { change(options.copy(holidays = it)) }
        if (shifts) WidgetToggle("Schichten anzeigen", options.shifts) { change(options.copy(shifts = it)) }
    } }
    if (options.calendars != null) items(calendars.orEmpty(), key = { it.id }) { c ->
        val t = texts()
        WidgetSection(c.displayName { t(it) }, raw = true) { WidgetToggle(if (c.id < 0) "Gerätekalender" else "Anzeigen", c.id in options.calendars) {
            change(options.copy(calendars = if (it) options.calendars + c.id else options.calendars - c.id))
        } }
    }
}

private fun upcoming(data: WidgetData): List<Occurrence> {
    val today = LocalDate.now()
    val zone = ZoneId.systemDefault()
    return EventEngine.occurrences(data.events, today, today.plusMonths(12), exceptions = data.exceptions, filterEvent = { !ShiftEngine.isShift(it) })
        .filter { it.start.withZoneSameInstant(zone).toLocalDate() >= today }.distinctBy { if (it.event.id < 0) it.event.title to it.event.calendarId else it.event.id }.take(60)
}

private fun LazyListScope.target(options: WidgetSettings, upcoming: List<Occurrence>?, change: (WidgetSettings) -> Unit) {
    item { WidgetSection("Countdown bis") {
        val t = texts()
        var picking by remember { mutableStateOf(false) }
        WidgetOption("Eigenes Ziel", "Titel und Datum selbst festlegen", options.countdownEvent == null) { change(options.copy(countdownEvent = null, countdownCalendar = 0)) }
        if (options.countdownEvent == null) {
            OutlinedTextField(options.countdownTitle, { change(options.copy(countdownTitle = it.take(200))) }, Modifier.fillMaxWidth(), label = { Text(t("Titel")) }, singleLine = true)
            OutlinedButton({ picking = true }) { Text(options.countdownDate?.let { LocalDate.parse(it).format(Formats.mediumDate(t.locale)) } ?: t("Datum wählen")) }
        }
        if (picking) DatePickerDialog(options.countdownDate?.let(LocalDate::parse) ?: LocalDate.now(), { picking = false }) { change(options.copy(countdownDate = it.toString())); picking = false }
    } }
    item { WidgetSection("Nächste Termine") {
        val t = texts()
        val zone = ZoneId.systemDefault()
        when {
            upcoming == null -> CircularProgressIndicator()
            upcoming.isEmpty() -> Text(t("Keine anstehenden Termine in den nächsten 12 Monaten."), style = MaterialTheme.typography.bodySmall)
            else -> upcoming.forEach { o ->
                val date = o.start.withZoneSameInstant(zone).toLocalDate()
                WidgetOption(o.title, date.format(Formats.mediumDate(t.locale)), CalendarWidgets.countdownMatches(options, o.event), raw = true) {
                    change(options.copy(countdownEvent = o.event.id, countdownCalendar = o.event.calendarId, countdownTitle = o.event.title, countdownDate = date.toString()))
                }
            }
        }
    } }
    item { Text(texts()("Wiederkehrende Termine wie Geburtstage springen automatisch zum nächsten Termin."), style = MaterialTheme.typography.bodySmall) }
}

@Composable private fun WidgetLivePreview(id: Int, monthProvider: Boolean, countdown: Boolean, options: WidgetSettings, data: WidgetData?, modifier: Modifier) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    val size = remember(configuration) { CalendarWidgets.size(AppWidgetManager.getInstance(context).getAppWidgetOptions(id) ?: Bundle(), configuration.orientation == Configuration.ORIENTATION_LANDSCAPE, monthProvider) }
    BoxWithConstraints(modifier.background(Brush.linearGradient(listOf(Color(0xFF486782), Color(0xFF1F2938)))).padding(16.dp), contentAlignment = Alignment.Center) {
        if (data == null) CircularProgressIndicator() else {
        val views = remember(options, data, size, configuration) { runCatching {
            if (countdown) CalendarWidgets.renderCountdown(context, id, data.settings, data.events, data.exceptions, options, size)
            else CalendarWidgets.render(context, id, monthProvider, data.settings, data.events, data.calendars, data.exceptions, data.tasks, data.unavailable(options), data.categories, options, size, plans = data.plans)
        }.getOrNull() }
        val scale = minOf(1f, maxWidth.value / size.first, maxHeight.value / size.second)
        Box(Modifier.size((size.first * scale).dp, (size.second * scale).dp).clip(RoundedCornerShape((options.corners * scale).dp))) {
            AndroidView({ FrameLayout(it) }, Modifier.wrapContentSize(Alignment.TopStart, unbounded = true).requiredSize(size.first.dp, size.second.dp)
                .graphicsLayer { scaleX = scale; scaleY = scale; transformOrigin = TransformOrigin(0f, 0f) }) { frame ->
                frame.removeAllViews()
                views?.let { frame.addView(runCatching { it.apply(frame.context, frame) }.getOrNull() ?: return@let) }
            }
            Box(Modifier.matchParentSize().pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } } })
        }
        }
    }
}

@Composable private fun WidgetSection(label: String, raw: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    val t = texts()
    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(if (raw) label else t(label), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            content()
        }
    }
}
@Composable private fun WidgetOption(label: String, detail: String, selected: Boolean, raw: Boolean = false, select: () -> Unit) {
    val t = texts()
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
        .clickable(role = Role.RadioButton, onClick = select).padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected, null)
        Column(Modifier.padding(start = 12.dp)) {
            Text(if (raw) label else t(label), style = MaterialTheme.typography.bodyLarge)
            Text(if (raw) detail else t(detail), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
@OptIn(ExperimentalLayoutApi::class)
@Composable private fun <T> WidgetChoices(values: List<T>, value: T, label: (T) -> String, select: (T) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { values.forEach { item -> FilterChip(value == item, { select(item) }, { Text(label(item)) }) } }
}
@Composable private fun WidgetToggle(label: String, value: Boolean, change: (Boolean) -> Unit) {
    val t = texts()
    Row(Modifier.fillMaxWidth().toggleable(value, role = Role.Switch, onValueChange = change), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) { Text(t(label), Modifier.weight(1f)); Switch(value, null) }
}
@Composable private fun WidgetSlider(label: String, value: Int, range: IntRange, steps: Int, change: (Int) -> Unit) {
    Text(label, style = MaterialTheme.typography.bodyMedium)
    Slider(value.toFloat(), { change(kotlin.math.round(it).toInt()) }, valueRange = range.first.toFloat()..range.last.toFloat(), steps = steps)
}

package de.luma.calendar.widget

import android.appwidget.AppWidgetManager
import android.content.*
import android.content.res.Configuration
import android.os.Bundle
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.lifecycleScope
import de.luma.calendar.readable
import de.luma.calendar.data.*
import de.luma.calendar.i18n.*
import de.luma.calendar.model.*
import de.luma.calendar.ui.ChoiceChip
import de.luma.calendar.ui.DatePickerDialog
import de.luma.calendar.ui.GimboTheme
import de.luma.calendar.ui.Icons
import de.luma.calendar.ui.TextInkSettings
import de.luma.calendar.ui.LimitText
import de.luma.calendar.ui.TileGrid
import de.luma.calendar.ui.textRoom
import de.luma.calendar.ui.WidgetSketch
import de.luma.calendar.ui.cardBorder
import de.luma.calendar.ui.gimboPalette
import de.luma.calendar.ui.ColorPicker
import kotlinx.coroutines.*
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

class WidgetConfigurationActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) { super.attachBaseContext(AppLocale.wrap(newBase)) }
    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED)
        val id = intent.readable().getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val manager = AppWidgetManager.getInstance(this)
        val info = manager.getAppWidgetInfo(id)
        if (id <= 0 || info?.provider?.packageName != packageName) { finish(); return }
        val kind = WidgetKind.of(this, id) ?: WidgetKind.AGENDA
        val monthProvider = kind == WidgetKind.MONTH
        val countdown = kind == WidgetKind.COUNTDOWN
        val store = WidgetSettingsStore(this)
        val initial = store.read(id, kind.defaults)
        val live = WidgetKind.entries.flatMap { it.placed(this).toList() }.toSet()
        val others = store.others(id).filter { it.first in live }.map { (other, value) -> Triple(other, manager.getAppWidgetInfo(other)?.loadLabel(packageManager).orEmpty(), value.copied(CalendarWidgets.isMonthProvider(this, other))) }
        setContent {
            val t = texts()
            val data by produceState<WidgetData?>(null) { value = withContext(Dispatchers.IO) { runCatching { CalendarWidgets.load(this@WidgetConfigurationActivity, if (countdown) CalendarWidgets.countdownWindow() else listOf(store.month(id), java.time.YearMonth.from(store.week(id)))) }.getOrElse { CalendarWidgets.load(this@WidgetConfigurationActivity, emptyList()) } } }
            var options by rememberSaveable { mutableStateOf(initial) }
            var tab by rememberSaveable { mutableIntStateOf(if (kind == WidgetKind.NOTE) 1 else 0) }
            var backdrop by rememberSaveable { mutableIntStateOf(0) }
            var menu by remember { mutableStateOf(false) }
            var copying by rememberSaveable { mutableStateOf(false) }
            var saving by remember { mutableStateOf(false) }
            var error by remember { mutableStateOf<String?>(null) }
            val calendars = data?.calendars?.filterNot { ShiftEngine.isShiftCalendar(it.id) }
            val upcoming by produceState<List<Occurrence>?>(null, data) { value = if (countdown) data?.let { loaded -> withContext(Dispatchers.Default) { upcoming(loaded) } } else null }
            fun keepTarget(value: WidgetSettings) = value.copy(countdownEvent = options.countdownEvent, countdownCalendar = options.countdownCalendar, countdownTitle = options.countdownTitle, countdownDate = options.countdownDate)
            GimboTheme(SettingsStore(this).read()) {
                Scaffold(topBar = { TopAppBar(title = { LimitText(1.1f) { Text(t("Widget anpassen"), fontSize = if (textRoom() < 380) 17.sp else androidx.compose.ui.unit.TextUnit.Unspecified, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) } }, navigationIcon = { LimitText(1.1f) { TextButton({ finish() }, enabled = !saving) { Text(t("Abbrechen")) } } }, actions = {
                    Box {
                        IconButton({ menu = true }, Modifier.testTag("widget-menu")) { Icon(Icons.More, t("Mehr")) }
                        DropdownMenu(menu, { menu = false }) {
                            if (others.isNotEmpty()) DropdownMenuItem({ Text(t("Von anderem Widget übernehmen")) }, { menu = false; copying = true })
                            DropdownMenuItem({ Text(t("Alles zurücksetzen")) }, { menu = false; options = keepTarget(kind.defaults) })
                        }
                    }
                }) },
                    bottomBar = { Surface { Button({
                        saving = true
                        lifecycleScope.launch {
                            try {
                                withContext(Dispatchers.IO) { store.write(id, options) }
                                val app = application as de.luma.calendar.CalendarApplication
                                app.scope.launch(Dispatchers.IO) { de.luma.calendar.logged("Cannot update widgets") { CalendarWidgets.update(app) } }
                                setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)); finish()
                            } catch (cancelled: CancellationException) { throw cancelled }
                            catch (_: Exception) { error = t("Widget konnte nicht gespeichert werden."); saving = false }
                        }
                    }, Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp), enabled = data != null && !saving) { Text(t(if (saving) "Speichert…" else "Speichern")) } } }) { padding ->
                    BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
                        val side = maxWidth > maxHeight && maxWidth >= 480.dp
                        val previewHeight = minOf(maxHeight * .42f, 340.dp)
                        val preview: @Composable (Modifier) -> Unit = { modifier ->
                            Column(modifier) {
                                WidgetLivePreview(id, monthProvider, countdown, options, data, backdrop, Modifier.weight(1f).fillMaxWidth())
                                LimitText(1.15f) { Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
                                    listOf("Bunt", "Hell", "Dunkel").forEachIndexed { index, label -> ChoiceChip(backdrop == index, { backdrop = index }, { Text(t(label), maxLines = 1, softWrap = false) }) }
                                } }
                            }
                        }
                        val labels = if (countdown) listOf("Ziel", "Farben", "Schrift & Form") else listOf("Aufbau", "Inhalt", "Kopfzeile", "Farben", "Schrift & Form", "Kalender")
                        val settings: @Composable (Modifier) -> Unit = { modifier ->
                            Column(modifier.widthIn(max = 1000.dp)) {
                                PrimaryScrollableTabRow(tab.coerceIn(0, labels.size - 1), edgePadding = 12.dp) { labels.forEachIndexed { index, label -> Tab(tab == index, { tab = index }, Modifier.testTag("widget-tab-$index"), text = { Text(t(label), maxLines = 1) }) } }
                                val list = remember(tab) { LazyListState() }
                                LazyColumn(Modifier.fillMaxSize().testTag("widget-settings"), list, contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                    val change: (WidgetSettings) -> Unit = { options = it }
                                    when (labels[tab.coerceIn(0, labels.size - 1)]) {
                                        "Ziel" -> target(options, upcoming, change)
                                        "Aufbau" -> arrangement(options, monthProvider, list::scrollBy, change)
                                        "Inhalt" -> content(options, monthProvider, data?.shifts == true, data?.notes.orEmpty(), change)
                                        "Kopfzeile" -> header(options, CalendarWidgets.partsOf(options, monthProvider).singleOrNull(), list::scrollBy, change)
                                        "Farben" -> colors(options, countdown, change)
                                        "Schrift & Form" -> shape(options, countdown, change)
                                        else -> sources(options, calendars, data?.shifts == true, change)
                                    }
                                    item { Text(t("Diese Auswahl gilt nur für dieses Widget."), style = MaterialTheme.typography.bodySmall) }
                                    if (error != null) item { Text(error!!, color = MaterialTheme.colorScheme.error) }
                                }
                            }
                        }
                        if (side) Row(Modifier.fillMaxSize()) { preview(Modifier.weight(1f).fillMaxHeight()); settings(Modifier.weight(1.2f)) }
                        else Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) { preview(Modifier.fillMaxWidth().height(previewHeight + 48.dp)); settings(Modifier.weight(1f)) }
                    }
                }
                if (copying) AlertDialog({ copying = false }, confirmButton = { TextButton({ copying = false }) { Text(t("Abbrechen")) } }, title = { Text(t("Von anderem Widget übernehmen")) }, text = {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(t("Übernimmt Aufbau, Farben und alle Einstellungen. Das Countdown-Ziel bleibt."), style = MaterialTheme.typography.bodySmall)
                        others.forEach { (other, label, value) ->
                            WidgetOption(label.ifBlank { t("Widget") }, describe(value, t), false, raw = true) { options = keepTarget(value); copying = false }
                        }
                    }
                })
            }
        }
    }
}

private fun describe(value: WidgetSettings, t: Texts): String = buildList {
    value.left?.let { left -> add((value.top + left + value.right + value.side).joinToString(" · ") { t(it.label) }) } ?: add(t(value.layout.label))
    add(t("Deckkraft %1\$s %%", value.opacity))
}.joinToString(" · ")

private fun WidgetSettings.zoned(top: List<WidgetPart>, left: List<WidgetPart> = emptyList(), right: List<WidgetPart> = emptyList(), side: List<WidgetPart> = emptyList()) = copy(top = top, left = left, right = right, side = side)
internal fun WidgetSettings.zoned(zones: WidgetZones) = zoned(zones.top, zones.left, zones.right, zones.side)

private val presets: List<Triple<String, String, (WidgetSettings) -> WidgetSettings>> = listOf(
    Triple("Kalender und Termine", "Monat oben, die nächsten Termine darunter") { it.zoned(listOf(WidgetPart.MONTH, WidgetPart.EVENTS)).copy(layout = WidgetLayout.MONTH_AGENDA) },
    Triple("Planer", "Monat oben, darunter Termine links und Aufgaben rechts") { it.zoned(listOf(WidgetPart.MONTH), listOf(WidgetPart.EVENTS), listOf(WidgetPart.TASKS)).copy(ratio = 50) },
    Triple("Kalender, Termine und Notizen", "Monat oben, darunter Termine links und Notizen rechts") { it.zoned(listOf(WidgetPart.MONTH), listOf(WidgetPart.EVENTS), listOf(WidgetPart.NOTES)).copy(ratio = 50) },
    Triple("Kalender mit Seitenleiste", "Kalender und Termine, rechts in voller Höhe Aufgaben und Notizen") { it.zoned(listOf(WidgetPart.MONTH, WidgetPart.EVENTS), side = listOf(WidgetPart.TASKS, WidgetPart.NOTES)).copy(sideRatio = 40) },
    Triple("Kalender neben Terminen", "Monat links, Termine rechts daneben") { it.zoned(emptyList(), listOf(WidgetPart.MONTH), listOf(WidgetPart.EVENTS)).copy(ratio = 60, layout = WidgetLayout.MONTH_AGENDA) },
    Triple("Nur Kalender", "Großer Monat mit farbigen Einträgen") { it.zoned(listOf(WidgetPart.MONTH)).copy(layout = WidgetLayout.MONTH) },
    Triple("Nur Termine", "Liste der nächsten Termine") { it.zoned(listOf(WidgetPart.EVENTS)).copy(layout = WidgetLayout.AGENDA) },
    Triple("Woche und Termine", "Die aktuelle Woche, darunter die Termine") { it.zoned(listOf(WidgetPart.WEEK, WidgetPart.EVENTS)).copy(layout = WidgetLayout.WEEK) },
    Triple("Nur heute", "Die Termine des heutigen Tages") { it.zoned(listOf(WidgetPart.EVENTS)).copy(horizon = 1, layout = WidgetLayout.DAY) },
    Triple("Termine und Aufgaben", "Zwei Spalten: Termine links, Aufgaben rechts") { it.zoned(emptyList(), listOf(WidgetPart.EVENTS), listOf(WidgetPart.TASKS)).copy(ratio = 50) },
    Triple("Woche und Aufgaben", "Die Woche oben, darunter Termine und Aufgaben") { it.zoned(listOf(WidgetPart.WEEK), listOf(WidgetPart.EVENTS), listOf(WidgetPart.TASKS)).copy(ratio = 50) },
    Triple("Aufgaben und Notizen", "Offene Aufgaben, darunter die Notizen") { it.zoned(listOf(WidgetPart.TASKS, WidgetPart.NOTES)) },
    Triple("Nur Notizen", "Farbige Notizkarten zum Durchwischen") { it.zoned(listOf(WidgetPart.NOTES)) },
)

internal fun WidgetSettings.withHorizon(days: Int, monthProvider: Boolean) = (if (CalendarWidgets.effectiveLayout(this, monthProvider) == WidgetLayout.DAY) explicit(monthProvider) else this).copy(horizon = days)

internal fun WidgetSettings.copied(monthProvider: Boolean) = if (left == null) copy(layout = CalendarWidgets.effectiveLayout(this, monthProvider)) else this

internal fun WidgetSettings.explicit(monthProvider: Boolean): WidgetSettings = if (left != null) this else CalendarWidgets.zones(this, monthProvider).let { zones ->
    zoned(zones).copy(horizon = if (CalendarWidgets.effectiveLayout(this, monthProvider) == WidgetLayout.DAY) 1 else horizon)
}

private fun LazyListScope.arrangement(options: WidgetSettings, monthProvider: Boolean, scroll: suspend (Float) -> Float, change: (WidgetSettings) -> Unit) {
    val current = CalendarWidgets.zones(options, monthProvider)
    item { WidgetSection("Vorlagen") {
        val t = texts()
        TileGrid(presets) { (label, detail, apply), modifier ->
            val zones = CalendarWidgets.zones(apply(options), monthProvider)
            val today = label == "Nur heute"
            val selected = current == zones && today == (options.explicit(monthProvider).horizon == 1)
            Column(modifier.clip(RoundedCornerShape(16.dp)).background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent).border(if (selected) 1.5.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
                .selectable(selected, role = Role.RadioButton) {
                    val next = apply(options.explicit(monthProvider))
                    change(if (!today && next.horizon == 1) next.copy(horizon = WidgetSettings().horizon) else next)
                }.semantics(mergeDescendants = true) { contentDescription = t(detail) }.padding(10.dp)) {
                WidgetSketch(zones, Modifier.fillMaxWidth().height(84.dp))
                Text(t(label), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.labelLarge)
            }
        }
    } }
    item { WidgetSection("Bausteine") {
        val t = texts()
        Text(t("Ziehe die Bausteine am Griff in den gewünschten Bereich oder tippe sie an. Es passt immer nur ein Kalender hinein: Monat oder Woche."), style = MaterialTheme.typography.bodySmall)
        WidgetBoard(current, scroll) { change(options.explicit(monthProvider).zoned(it)) }
    } }
    val two = current.right.isNotEmpty(); val side = current.side.isNotEmpty()
    if (two || side) item { WidgetSection("Breite") {
        val t = texts()
        if (two) {
            Text(t("Unten links und rechts"), style = MaterialTheme.typography.labelLarge)
            WidgetChoices(listOf(40, 50, 60), CalendarWidgets.ratioOf(options), { t(when (it) { 40 -> "Links schmal"; 50 -> "Gleich breit"; else -> "Links breit" }) }) { change(options.explicit(monthProvider).copy(ratio = it)) }
        }
        if (side) {
            Text(t("Rechte Seite"), style = MaterialTheme.typography.labelLarge)
            WidgetChoices(listOf(30, 40, 50), CalendarWidgets.sideRatioOf(options), { t(when (it) { 30 -> "Schmal"; 40 -> "Mittel"; else -> "Halbe Breite" }) }) { change(options.copy(sideRatio = it)) }
        }
        Text(t("Ist das Widget zu schmal für eine Seitenleiste, rückt sie nach unten rechts."), style = MaterialTheme.typography.bodySmall)
    } }
    if (current.all.any { it.calendar } && current.all.size > 1) item { WidgetSection("Kalenderhöhe") {
        val t = texts()
        WidgetSlider(t("Anteil des Kalenders an der Höhe: %1\$s %%", options.split), options.split, 30..85, 10) { change(options.copy(split = it)) }
    } }
}

private fun LazyListScope.content(options: WidgetSettings, monthProvider: Boolean, shifts: Boolean, notes: List<CalendarNote>, change: (WidgetSettings) -> Unit) {
    val parts = CalendarWidgets.partsOf(options, monthProvider)
    val month = WidgetPart.MONTH in parts
    if (month || WidgetPart.WEEK in parts) item { WidgetSection("Kalenderansicht") {
        WidgetToggle("ISO-Kalenderwochen anzeigen", options.weekNumbers) { change(options.copy(weekNumbers = it)) }
        WidgetToggle("Wochentage anzeigen", options.weekdays) { change(options.copy(weekdays = it)) }
        WidgetToggle("Wochenenden und Feiertage hervorheben", options.weekend) { change(options.copy(weekend = it)) }
        if (month) WidgetToggle("Tage der Nachbarmonate anzeigen", options.outsideDays) { change(options.copy(outsideDays = it)) }
        val t = texts()
        Text(t("Einträge im Kalender"), style = MaterialTheme.typography.labelLarge)
        WidgetChoices(WidgetChips.entries, options.chips, { t(it.label) }) { change(options.copy(chips = it)) }
        if (options.chips != WidgetChips.DOTS) {
            WidgetToggle("Uhrzeit in Einträgen", options.chipTimes) { change(options.copy(chipTimes = it)) }
            Text(t("Titel im Kalender"), style = MaterialTheme.typography.labelLarge)
            WidgetChoices(WidgetTitles.entries, options.titles, { t(it.label) }) { change(options.copy(titles = it)) }
        }
        if (shifts && options.shifts) {
            Text(t("Schichten im Kalender"), style = MaterialTheme.typography.labelLarge)
            WidgetChoices(WidgetShiftStyle.entries, options.shiftStyle, { t(it.label) }) { change(options.copy(shiftStyle = it)) }
        }
        Text(t("Je höher das Widget, desto mehr Einträge passen in einen Tag."), style = MaterialTheme.typography.bodySmall)
    } }
    if (WidgetPart.EVENTS in parts) item { WidgetSection("Termine") {
        val t = texts()
        WidgetSlider(t.plural("Höchstens %1\$s Einträge", options.entries), options.entries, 1..30, 28) { change(options.copy(entries = it)) }
        if (WidgetPart.WEEK !in parts) WidgetChoices(listOf(1, 7, 14, 30, 90), options.explicit(monthProvider).horizon, { t.plural("%1\$s Tage", it) }) { change(options.withHorizon(it, monthProvider)) }
        if (WidgetPart.TASKS !in parts) WidgetToggle("Aufgaben in der Terminliste", options.tasks) { change(options.copy(tasks = it)) }
        WidgetToggle("Nach Tagen gruppieren", options.dayHeaders) { change(options.copy(dayHeaders = it)) }
        WidgetToggle("Endzeit anzeigen", options.endTimes) { change(options.copy(endTimes = it)) }
        WidgetToggle("Kalendernamen anzeigen", options.calendarNames) { change(options.copy(calendarNames = it)) }
        WidgetToggle("Orte anzeigen", options.locations) { change(options.copy(locations = it)) }
        Text(t("Passt nicht alles hinein, wischst du im Widget durch die Liste."), style = MaterialTheme.typography.bodySmall)
    } }
    if (WidgetPart.TASKS in parts || options.tasks) item { WidgetSection("Aufgaben") {
        val t = texts()
        if (WidgetPart.TASKS in parts) WidgetChoices(WidgetTasks.entries, options.taskMode, { t(it.label) }) { change(options.copy(taskMode = it)) }
        WidgetToggle("Punktmenü an jeder Aufgabe", options.taskMenu) { change(options.copy(taskMenu = it)) }
        Text(t("Ein Tipp auf den Kreis hakt die Aufgabe ab, der Pfeil klappt Unteraufgaben auf. Das Punktmenü öffnet Bearbeiten, Verschieben, Wichtig und Löschen."), style = MaterialTheme.typography.bodySmall)
    } }
    if (WidgetPart.NOTES in parts) item { WidgetSection("Notizen") {
        val t = texts()
        WidgetChoices(WidgetNotes.entries, options.noteMode, { t(it.label) }) { change(options.copy(noteMode = it)) }
        if (options.noteMode == WidgetNotes.LABEL) {
            val labels = remember(notes) { notes.flatMap { it.labels }.distinctBy { it.lowercase() }.sorted() }
            if (labels.isEmpty()) Text(t("Noch keine Etiketten. Du vergibst sie im Menü einer Notiz."), style = MaterialTheme.typography.bodySmall)
            else WidgetChoices(labels, labels.firstOrNull { it.equals(options.noteLabel, true) } ?: "", { it }) { change(options.copy(noteLabel = it)) }
        }
        if (options.noteMode == WidgetNotes.ONE) {
            val open = remember(notes) { notes.filter { !it.archived }.sortedWith(compareByDescending<CalendarNote> { it.pinned }.thenByDescending { it.updatedAt }).take(200) }
            if (open.isEmpty()) Text(t("Keine Notizen"), style = MaterialTheme.typography.bodySmall)
            LazyColumn(Modifier.heightIn(max = 280.dp).testTag("widget-notes")) { items(open.size, key = { open[it].id }) { index -> val note = open[index]; val (title, text) = note.preview()
                WidgetOption(title.ifBlank { t(note.untitled) }, text.lineSequence().firstOrNull().orEmpty(), note.id == options.noteId, raw = true) { change(options.copy(noteId = note.id)) } } }
            Text(t("Häkchen lassen sich direkt im Widget antippen, der Text öffnet die Notiz."), style = MaterialTheme.typography.bodySmall)
        } else {
            Text(t("Anordnung"), style = MaterialTheme.typography.labelLarge)
            WidgetChoices(listOf(1, 2, 3), options.noteColumns, { t(when (it) { 1 -> "Liste"; 2 -> "2 Spalten"; else -> "3 Spalten" }) }) { change(options.copy(noteColumns = it)) }
            Text(t("Kachelgröße"), style = MaterialTheme.typography.labelLarge)
            WidgetChoices(WidgetNoteSize.entries, options.noteSize, { t(it.label) }) { change(options.copy(noteSize = it)) }
            if (options.noteSize == WidgetNoteSize.APP) Text(t("Jede Notiz behält ihre Größe aus der App. Breite Notizen gehen über alle Spalten."), style = MaterialTheme.typography.bodySmall)
            if (options.noteSize == WidgetNoteSize.APP || options.noteSize == WidgetNoteSize.MEDIUM) WidgetSlider(t("Textzeilen bei mittlerer Größe: %1\$s", options.noteLines), options.noteLines, 0..8, 7) { change(options.copy(noteLines = it)) }
        }
        if (options.noteMode != WidgetNotes.ONE) Text(t("Die Reihenfolge ist dieselbe wie in der App. Ein Tipp öffnet die Notiz."), style = MaterialTheme.typography.bodySmall)
    } }
    if (parts.any { it != WidgetPart.MONTH && it != WidgetPart.WEEK }) item { WidgetSection("Listen") {
        val t = texts()
        Text(t("Zeilen pro Titel"), style = MaterialTheme.typography.labelLarge)
        WidgetChoices(listOf(1, 2, 3), options.titleLines, { it.toString() }) { change(options.copy(titleLines = it)) }
        if (parts.count { it != WidgetPart.MONTH && it != WidgetPart.WEEK } > 1) WidgetToggle("Überschriften über den Listen", options.sectionTitles) { change(options.copy(sectionTitles = it)) }
    } }
}

private fun LazyListScope.header(options: WidgetSettings, only: WidgetPart?, scroll: suspend (Float) -> Float, change: (WidgetSettings) -> Unit) {
    item { WidgetSection("Kopfzeile") {
        val reconfigurable = CalendarWidgets.reconfigurable()
        if (reconfigurable) WidgetToggle("Kopfzeile anzeigen", options.header) { change(options.copy(header = it)) }
        if (options.header || !reconfigurable) {
            if (reconfigurable) HorizontalDivider()
            WidgetToggle("Monatsname und Titel", options.title) { change(options.copy(title = it)) }
            WidgetToggle("Pfeile zum Blättern", options.arrows) { change(options.copy(arrows = it)) }
            if (reconfigurable) WidgetToggle("Schaltfläche Widget anpassen", options.configure) { change(options.copy(configure = it)) }
            val t = texts()
            Text(t("Titel ausrichten"), style = MaterialTheme.typography.labelLarge)
            WidgetChoices(WidgetTitleAlign.entries, options.titleAlign, { t(it.label) }) { change(options.copy(titleAlign = it)) }
        }
    } }
    if (options.header || !CalendarWidgets.reconfigurable()) item { WidgetSection("Knöpfe in der Kopfzeile") { WidgetButtons(options.buttons(only), scroll) { change(options.copy(buttons = it)) } } }
    item { Text(texts()(if (CalendarWidgets.reconfigurable()) "Ein Tipp auf den Titel springt zurück zum aktuellen Monat oder zur aktuellen Woche. Ausgeblendete Bedienelemente lassen sich über die Widget-Einstellungen des Startbildschirms wieder einschalten." else "Ein Tipp auf den Titel springt zurück zum aktuellen Monat oder zur aktuellen Woche. Das Zahnrad in der Kopfzeile öffnet diese Einstellungen wieder. Ist das Widget für die Kopfzeile zu klein, öffnet ein Tipp auf eine freie Stelle sie."), style = MaterialTheme.typography.bodySmall) }
}

private val looks: List<Pair<String, (WidgetSettings) -> WidgetSettings>> = listOf(
    "Klar" to { it.copy(opacity = 100, palette = WidgetPalette.SYSTEM, ink = WidgetInk.AUTO, background = null, foregroundColor = null, accentColor = null, weekendColor = null, corners = 24) },
    "Glas" to { it.copy(opacity = 35, palette = WidgetPalette.DARK, ink = WidgetInk.LIGHT, background = 0xFF14141AL, foregroundColor = null, accentColor = null, weekendColor = null, corners = 28) },
    "Transparent" to { it.copy(opacity = 0, ink = WidgetInk.LIGHT, background = null, foregroundColor = 0xFFFFFFFFL, accentColor = null, weekendColor = null) },
    "Nacht" to { it.copy(opacity = 100, background = 0xFF000000L, foregroundColor = 0xFFF2F2F7L, accentColor = null, weekendColor = null, ink = WidgetInk.AUTO) },
    "Papier" to { it.copy(opacity = 100, background = 0xFFFBF7EFL, foregroundColor = 0xFF2B2620L, accentColor = 0xFFB4541EL, weekendColor = 0xFFB4541EL, ink = WidgetInk.AUTO) },
    "Pastell" to { it.copy(opacity = 92, background = 0xFFEDE7FFL, foregroundColor = 0xFF2E2648L, accentColor = 0xFF6A4FD8L, weekendColor = 0xFFD0487AL, ink = WidgetInk.AUTO) },
    "Kontrast" to { it.copy(opacity = 100, background = 0xFFFFFFFFL, foregroundColor = 0xFF000000L, accentColor = 0xFF0B57D0L, weekendColor = 0xFFC5221FL, ink = WidgetInk.AUTO) },
)

private val neutrals = listOf(0xFFFFFFFFL, 0xFFF8F7FAL, 0xFFE9E7EFL, 0xFFBAC1CAL, 0xFF6B6B78L, 0xFF2A2A33L, 0xFF1D1D24L, 0xFF000000L, 0xFF14213DL, 0xFF1F3A2EL, 0xFF3B1F2BL)

private fun LazyListScope.colors(options: WidgetSettings, countdown: Boolean, change: (WidgetSettings) -> Unit) {
    item { WidgetSection("Schnellvorlagen") { val t = texts(); WidgetChoices(looks.map { it.first }, "", { t(it) }) { name -> change(looks.first { it.first == name }.second(options)) } } }
    item { WidgetSection("Hintergrund") {
        val t = texts()
        val choice = if (options.background != null) 3 else options.palette.ordinal
        val oneNote = options.noteMode == WidgetNotes.ONE && CalendarWidgets.partsOf(options, false).singleOrNull() == WidgetPart.NOTES
        WidgetChoices(listOf(0, 1, 2, 3), choice, { t(listOf(if (oneNote) "Wie die Notiz" else "Wie die App", "Hell", "Dunkel", "Eigene Farbe")[it]) }) {
            change(if (it == 3) options.copy(background = options.background ?: 0xFF1D1D24L) else options.copy(background = null, palette = WidgetPalette.entries[it]))
        }
        if (options.background != null) WidgetColors(options.background, neutrals + gimboPalette, "widget-background") { change(options.copy(background = it)) }
        WidgetSlider(t("Deckkraft: %1\$s %%", options.opacity), options.opacity, 0..100, 19) { change(options.copy(opacity = it)) }
        Text(t("0 %% ist ganz durchsichtig, 100 %% zeigt die Farbe voll. Dazwischen scheint das Hintergrundbild durch."), style = MaterialTheme.typography.bodySmall)
    } }
    item { WidgetSection("Schrift") {
        val t = texts()
        val choice = if (options.foregroundColor != null) 3 else options.ink.ordinal
        WidgetChoices(listOf(0, 1, 2, 3), choice, { t(listOf("Automatisch", "Helle Schrift", "Dunkle Schrift", "Eigene Farbe")[it]) }) {
            change(if (it == 3) options.copy(foregroundColor = options.foregroundColor ?: 0xFFFFFFFFL) else options.copy(foregroundColor = null, ink = WidgetInk.entries[it]))
        }
        if (options.foregroundColor != null) WidgetColors(options.foregroundColor, neutrals + gimboPalette, "widget-foreground") { change(options.copy(foregroundColor = it)) }
        Text(t("Bei transparentem Hintergrund die Schrift passend zum Hintergrundbild wählen."), style = MaterialTheme.typography.bodySmall)
    } }
    if (!countdown) item { WidgetSection("Schriftfarbe je Bereich") {
        val t = texts()
        Text(t("Jeder Bereich kann eine eigene Schriftfarbe haben. Automatisch wählt immer eine gut lesbare."), style = MaterialTheme.typography.bodySmall)
        TextInkSettings(options.inks, TextArea.entries) { change(options.copy(inks = it)) }
    } }
    item { WidgetSection("Akzent") {
        val t = texts()
        Text(t("Titel, Heute-Markierung, Uhrzeiten und Knöpfe"), style = MaterialTheme.typography.bodySmall)
        WidgetChoices(listOf(false, true), options.accentColor != null, { t(if (it) "Eigene Farbe" else "Wie die App") }) { change(options.copy(accentColor = if (it) options.accentColor ?: 0xFF40CCBEL else null)) }
        if (options.accentColor != null) WidgetColors(options.accentColor, gimboPalette + neutrals, "widget-accent") { change(options.copy(accentColor = it)) }
    } }
    if (!countdown) item { WidgetSection("Wochenende und Feiertage") {
        val t = texts()
        WidgetChoices(listOf(false, true), options.weekendColor != null, { t(if (it) "Eigene Farbe" else "Standard") }) { change(options.copy(weekendColor = if (it) options.weekendColor ?: 0xFFFF7070L else null)) }
        if (options.weekendColor != null) WidgetColors(options.weekendColor, gimboPalette + neutrals, "widget-weekend") { change(options.copy(weekendColor = it)) }
    } }
}

private fun LazyListScope.shape(options: WidgetSettings, countdown: Boolean, change: (WidgetSettings) -> Unit) {
    item { WidgetSection("Schriftgrößen") {
        val t = texts()
        WidgetSlider(t(if (countdown) "Titel: %1\$s %%" else "Kopfzeile: %1\$s %%", options.headerScale), options.headerScale, 70..160, 8) { change(options.copy(headerScale = it)) }
        WidgetSlider(t(if (countdown) "Zahl: %1\$s %%" else "Kalender: %1\$s %%", options.textScale), options.textScale, 70..160, 8) { change(options.copy(textScale = it)) }
        if (!countdown) WidgetSlider(t("Listen: %1\$s %%", options.listScale), options.listScale, 70..160, 8) { change(options.copy(listScale = it)) }
        TextButton({ change(options.copy(textScale = 100, headerScale = 100, listScale = 100)) }) { Text(t("Alle auf 100 %%")) }
    } }
    item { WidgetSection("Form") {
        val t = texts()
        WidgetSlider(t("Runde Ecken: %1\$s", options.corners), options.corners, 0..32, 7) { change(options.copy(corners = it)) }
        if (!countdown) {
            Text(t("Abstände"), style = MaterialTheme.typography.labelLarge)
            WidgetChoices(WidgetDensity.entries, options.density, { t(it.label) }) { change(options.copy(density = it)) }
        }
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

private val backdrops = listOf(listOf(Color(0xFF486782), Color(0xFF1F2938)), listOf(Color(0xFFF3F0EA), Color(0xFFD9DEE6)), listOf(Color(0xFF101014), Color(0xFF26262E)))

@Composable private fun WidgetLivePreview(id: Int, monthProvider: Boolean, countdown: Boolean, options: WidgetSettings, data: WidgetData?, backdrop: Int, modifier: Modifier) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    val size = remember(configuration) { CalendarWidgets.size(AppWidgetManager.getInstance(context).getAppWidgetOptions(id) ?: Bundle(), configuration.orientation == Configuration.ORIENTATION_LANDSCAPE, monthProvider) }
    BoxWithConstraints(modifier.background(Brush.linearGradient(backdrops[backdrop.coerceIn(0, 2)])).padding(16.dp).testTag("widget-preview"), contentAlignment = Alignment.Center) {
        if (data == null) CircularProgressIndicator() else {
        val views by produceState<Any?>(null, options, data, size, configuration) { value = withContext(Dispatchers.Default) { runCatching {
            if (countdown) CalendarWidgets.renderCountdown(context, id, data.settings, data.events, data.exceptions, options, size)
            else CalendarWidgets.render(context, id, monthProvider, data.settings, data.events, data.calendars, data.exceptions, data.tasks, data.unavailable(options), data.categories, options, size, plans = data.plans, notes = data.notes, preview = true)
        }.getOrNull() } }
        val scale = minOf(1f, maxWidth.value / size.first, maxHeight.value / size.second)
        Box(Modifier.size((size.first * scale).dp, (size.second * scale).dp).clip(RoundedCornerShape((options.corners * scale).dp))) {
            AndroidView({ FrameLayout(it) }, Modifier.wrapContentSize(Alignment.TopStart, unbounded = true).requiredSize(size.first.dp, size.second.dp)
                .graphicsLayer { scaleX = scale; scaleY = scale; transformOrigin = TransformOrigin(0f, 0f) }) { frame ->
                frame.removeAllViews()
                views?.let { drawn -> frame.addView(runCatching { if (drawn is WidgetFrame) drawn.apply(frame.context, frame) else (drawn as android.widget.RemoteViews).apply(frame.context, frame) }.getOrNull() ?: return@let) }
            }
            Box(Modifier.matchParentSize().pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } } })
        }
        }
    }
}

@Composable private fun WidgetColors(value: Long, swatches: List<Long>, tag: String, select: (Long) -> Unit) = ColorPicker(value or 0xFF000000L, palette = swatches.distinct(), tag = tag) { select(it or 0xFF000000L) }

@Composable private fun WidgetSection(label: String, raw: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    val t = texts()
    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainer, border = cardBorder()) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(if (raw) label else t(label), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            content()
        }
    }
}
@Composable private fun WidgetOption(label: String, detail: String, selected: Boolean, raw: Boolean = false, select: () -> Unit) {
    val t = texts()
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
        .selectable(selected, role = Role.RadioButton, onClick = select).padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected, null)
        Column(Modifier.padding(start = 12.dp)) {
            Text(if (raw) label else t(label), style = MaterialTheme.typography.bodyLarge)
            Text(if (raw) detail else t(detail), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
@OptIn(ExperimentalLayoutApi::class)
@Composable private fun <T> WidgetChoices(values: List<T>, value: T, label: (T) -> String, select: (T) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { values.forEach { item -> ChoiceChip(value == item, { select(item) }, { Text(label(item)) }) } }
}
@Composable private fun WidgetToggle(label: String, value: Boolean, change: (Boolean) -> Unit) {
    val t = texts()
    Row(Modifier.fillMaxWidth().toggleable(value, role = Role.Switch, onValueChange = change), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) { Text(t(label), Modifier.weight(1f)); Switch(value, null) }
}
@Composable private fun WidgetSlider(label: String, value: Int, range: IntRange, steps: Int, change: (Int) -> Unit) {
    Text(label, style = MaterialTheme.typography.bodyMedium)
    Slider(value.toFloat(), { change(kotlin.math.round(it).toInt()) }, valueRange = range.first.toFloat()..range.last.toFloat(), steps = steps)
}

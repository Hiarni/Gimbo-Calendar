package de.luma.calendar.ui

import androidx.compose.foundation.*
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.focusRequester
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.LifecycleResumeEffect
import de.luma.calendar.CalendarState
import de.luma.calendar.model.*
import de.luma.calendar.i18n.*
import de.luma.calendar.reminders.ReminderScheduler

internal val settingsRequest = mutableStateOf<String?>(null)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CalendarSettings(state: CalendarState, onSettings: (AppSettings) -> Unit, onBack: () -> Unit, onNotifications: () -> Unit,
    onPrecise: () -> Unit, onBackup: () -> Unit, onRestore: () -> Unit, onIcs: () -> Unit, onWidget: (de.luma.calendar.widget.WidgetKind) -> Unit, onLanguage: (AppLanguage) -> Unit, onHolidayImport: () -> Unit, onFetchHolidays: (Int) -> Unit, onRemoveHolidayImport: () -> Unit, onManageCalendars: () -> Unit, onManageSeries: () -> Unit, onEventImport: () -> Unit = {}, onDeviceCalendars: () -> Unit = {}, onManageTemplates: () -> Unit = {}, onContactBirthdays: () -> Unit = {}, onManageSources: () -> Unit = {}, onAutoBackup: () -> Unit = {}, onManageCategories: () -> Unit = {}, onSharedCalendars: () -> Unit = {}, onShifts: () -> Unit = {}, onSubscriptions: () -> Unit = {}, onTrash: () -> Unit = {}, model: de.luma.calendar.CalendarViewModel? = null) {
    val t = texts()
    val locale = t.locale
    val settings = state.settings
    val context = LocalContext.current
    var privacy by remember { mutableStateOf(false) }
    var licenses by remember { mutableStateOf(false) }
    var permissionsRevision by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) { permissionsRevision++; onPauseOrDispose { } }
    val notifications = remember(permissionsRevision) { ReminderScheduler.notificationsAllowed(context) }
    val precise = remember(permissionsRevision) { ReminderScheduler.precise(context) }
    val unrestricted = remember(permissionsRevision) { ReminderScheduler.unrestricted(context) }
    if (privacy) PrivacyInformation { privacy = false }
    if (licenses) OpenSourceLicenses { licenses = false }
    val update = de.luma.calendar.Updater.infoOf(de.luma.calendar.Updater.state)
    var section by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(permissionsRevision) { de.luma.calendar.reminders.Notices.refresh(context) }
    val problems = de.luma.calendar.reminders.Notices.problems
    val requested by settingsRequest
    val view = "KALENDER"; val pages = "NOTIZEN & AUFGABEN"; val handling = "BEDIENUNG"; val data = "DATEN & APP"
    val pickers = rememberDataPickers(model)
    fun words(vararg keys: String) = keys.map { t(it) }
    val groups = listOf(
        SettingsGroup("look", Icons.Palette, t("Design & Farben"), t("Hell oder dunkel, Akzent, Schriftfarben"), "AUSSEHEN", words("Darstellung", "Design", "Akzentfarbe", "Systemfarben verwenden (Material You)", "Tiefschwarz für OLED-Displays", "Schriftfarben")),
        SettingsGroup("size", Icons.Ruler, t("Größe & Sprache"), t("Anzeigegröße und Sprache der App"), "AUSSEHEN", words("Darstellung", "Anzeigegröße", "Sprache")),
        SettingsGroup("calendar", Icons.Calendar, t("Ansichten"), t("Start, Monat, Woche, Tag und Jahr"), view, words("Darstellung", "Startansicht", "Woche beginnt am Montag", "ISO-Kalenderwochen anzeigen", "Vergangene Termine abblenden", "Monatsdarstellung", "Feiertage hervorheben", "Wochenenden hervorheben", "Terminanzahl anzeigen", "Terminliste unter dem Monat", "Termine pro Tag im Monat", "Uhrzeit vor Terminen im Monat", "Wochenansicht zeigt", "Woche und Tag beginnen um", "Tagesansicht als Zeitraster wie die Woche", "Große Monate in der Jahresansicht")),
        SettingsGroup("holidays", Icons.Star, t("Feiertage & Ferien"), t("Land, Region und Schulferien"), view, words("Feiertage", "Schulferien", "Feiertagsdatei importieren (.ics)")),
        SettingsGroup("shifts", Icons.Shift, t("Schichtplan"), if (state.shifts.isEmpty()) t("Rotationen, Sonderphasen, Stunden") else state.shifts.joinToString(" · ") { it.name }, view, words("Schichtpläne verwalten", "„Schichten“ in der unteren Leiste zeigen", "Währung", "Schichten im Monat", "Schichten auch in Agenda und Suche")),
        SettingsGroup("organize", Icons.Tag, t("Kalender & Kategorien"), t("Auch Vorlagen und Serien"), view, words("Organisieren", "Kalender verwalten", "Kategorien", "Vorlagen", "Serien & Einzeländerungen")),
        SettingsGroup("notes", Icons.Notes, t("Notizen"), t("Liste oder Raster, Reihenfolge"), pages, words("Reihenfolge", "Als Liste", "Als Raster", "Sortieren")),
        SettingsGroup("tasks", Icons.TaskBox, t("Aufgaben"), t("Wischen nach links und rechts"), pages, words("Gesten", "Nach rechts wischen", "Nach links wischen")),
        SettingsGroup("gestures", Icons.Gesture, t("Gesten im Kalender"), t("Wischen, Tippen und Zoomen"), handling, words("Gesten", "Wischen", "Doppeltippen", "Lange drücken", "Zoomen")),
        SettingsGroup("reminders", Icons.Bell, t("Erinnerungen & Hinweise"), if (notifications && precise) t("Benachrichtigungen und genaue Alarme aktiv") else t("Benachrichtigungen prüfen"), handling, words("Benachrichtigungen erlauben", "Genaue Alarme erlauben", "Akku nicht einschränken") + de.luma.calendar.reminders.Notices.Kind.entries.map { t(it.label) }),
        SettingsGroup("widgets", Icons.Overview, t("Widgets"), t("Für den Startbildschirm hinzufügen"), handling, de.luma.calendar.widget.WidgetKind.entries.map { t(it.label) }),
        SettingsGroup("connect", Icons.People, t("Verbindungen"), if ("connect" in problems) t("Ein Abo oder eine Kalenderfreigabe braucht Aufmerksamkeit") else t("Abos, gemeinsam planen, Gerätekalender"), data, words("Gemeinsam planen", "Verbundene Gerätekalender", "Kalender abonnieren", "Wetter", "Wettercache entfernen")),
        SettingsGroup("backup", Icons.Archive, t("Sicherung"), if ("backup" in problems) t("Letzte automatische Sicherung fehlgeschlagen") else t("Automatisch, speichern, wiederherstellen"), data, words("Sichern & Übertragen", "Wöchentlich automatisch sichern (ZIP mit Anhängen)", "ZIP-Sicherung mit Anhängen speichern", "Terminsicherung speichern", "Verschlüsselte Sicherung speichern", "ZIP-Sicherung importieren", "Gimbo-Sicherung importieren")),
        SettingsGroup("transfer", Icons.Share, t("Import & Export"), t("ICS-Dateien, Geburtstage, Gerätekalender"), data, words("Sichern & Übertragen", "Termine importieren (.ics)", "Kalender exportieren (.ics)", "Gerätekalender importieren", "Geburtstage aus Kontakten importieren", "Aufgaben exportieren (.ics)", "Aufgaben importieren (.ics)")),
        SettingsGroup("trash", Icons.Delete, t("Papierkorb"), t("Gelöschtes zurückholen · %1\$s", trashName(t, settings.trashDays)), data),
        SettingsGroup("about", Icons.Info, t("Update & Info"), update?.let { t("v%1\$s verfügbar", it.version) } ?: t("Gimbo Kalender %1\$s", de.luma.calendar.BuildConfig.VERSION_NAME), data, words("Datenschutz & Datenquellen", "Open-Source-Lizenzen", "Jetzt prüfen", "Automatisch nach Updates suchen", "Update-Datei nach dem Installieren behalten", "Was ist neu")),
    ).map { if (it.key in problems || it.key == "about" && update != null) it.copy(theme = "BRAUCHT AUFMERKSAMKEIT") else it }.sortedBy { it.theme != "BRAUCHT AUFMERKSAMKEIT" }
    val needle = query.trim().lowercase(locale)
    val shown = if (needle.isEmpty()) groups else groups.filter { group -> (listOf(group.title, group.subtitle) + group.keys).any { it.lowercase(locale).contains(needle) } }
    val list = rememberLazyListState()
    LaunchedEffect(requested) { requested?.let { key ->
        section = key; query = ""; settingsRequest.value = null
        val at = groups.indexOfFirst { it.key == key }
        if (at >= 0) list.scrollToItem(at + groups.take(at).map { it.theme }.distinct().size)
    } }
    val urgent = groups.filter { it.theme == "BRAUCHT AUFMERKSAMKEIT" }.map { it.key }
    var seen by remember { mutableStateOf(urgent) }
    LaunchedEffect(urgent) { if (urgent != seen) { seen = urgent; if (urgent.isNotEmpty() && list.firstVisibleItemIndex <= urgent.size + 1) list.scrollToItem(0) } }
    val sharing = !state.busy && !state.loading && state.error == null
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.widthIn(max = 720.dp).fillMaxWidth().align(Alignment.CenterHorizontally).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack, Modifier.testTag("settings-back")) { Icon(Icons.Back, t("Zurück")) }
            LimitText(1.2f) { Text(t("Einstellungen"), fontSize = 24.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) }
        }
        CompactSearch(query, { query = it; if (it.isEmpty()) section = null }, t("Einstellung suchen"), Modifier.widthIn(max = 720.dp).fillMaxWidth().align(Alignment.CenterHorizontally).padding(horizontal = 20.dp, vertical = 4.dp), "settings-search")
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(modifier = Modifier.widthIn(max = 720.dp).fillMaxSize().testTag("settings-list"), state = list, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 40.dp)) {
            if (shown.isEmpty()) item { Text(t("Keine Einstellung gefunden"), Modifier.padding(8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            shown.groupBy { it.theme }.forEach { (theme, members) ->
            item(key = "theme-$theme") { Text(t(theme), Modifier.padding(start = 6.dp, top = 18.dp, bottom = 8.dp).semantics { heading() }, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.2.sp, color = MaterialTheme.colorScheme.primary) }
            itemsIndexed(members, key = { _, group -> group.key }) { index, group ->
                    val open = group.key != "trash" && (section == group.key || needle.isNotEmpty())
                    val first = index == 0; val last = index == members.lastIndex
                    Surface(shape = groupShape(first, last), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth().groupEdge(first, last, cardBorder()).animateContentSize()) {
                        Column {
                            if (!first) HorizontalDivider(Modifier.padding(start = 72.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .7f))
                            Row(Modifier.fillMaxWidth().clickable(role = androidx.compose.ui.semantics.Role.Button) { if (group.key == "trash") onTrash() else section = if (open) null else group.key }.semantics { if (group.key != "trash") { if (open) collapse { section = null; true } else expand { section = group.key; true } } }.testTag("settings-group-${group.key}").padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                val problem = group.key in problems
                                val attention = problem || group.key == "about" && update != null
                                Box(Modifier.size(40.dp).background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                                    Icon(group.icon, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
                                    if (attention) AttentionDot(problem, Modifier.align(Alignment.TopEnd).offset(x = 3.dp, y = (-3).dp).testTag("attention-${group.key}"), MaterialTheme.colorScheme.surfaceContainer)
                                }
                                Column(Modifier.weight(1f)) {
                                    Text(group.title, style = MaterialTheme.typography.titleMedium)
                                    Text(group.subtitle, style = MaterialTheme.typography.bodySmall, color = if (problem) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                }
                                Icon(if (group.key == "trash") Icons.Right else if (open) Icons.Up else Icons.Down, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (open) Column(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                when (group.key) {
                                    "look" -> {
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { ThemeMode.entries.forEach { mode -> ChoiceChip(settings.theme == mode, { onSettings(settings.copy(theme = mode)) }, { Text(t(mode.label)) }) } }
                                        SettingSwitch(t("Tiefschwarz für OLED-Displays"), settings.pureBlack) { onSettings(settings.copy(pureBlack = it)) }
                                        SettingHead(t("Akzentfarbe"))
                                        if (android.os.Build.VERSION.SDK_INT >= 31) SettingSwitch(t("Systemfarben verwenden (Material You)"), settings.dynamicColor) { onSettings(settings.copy(dynamicColor = it)) }
                                        if (!settings.dynamicColor || android.os.Build.VERSION.SDK_INT < 31) ColorPicker(settings.accent, !state.busy, t("Akzentfarbe")) { onSettings(settings.copy(accent = it)) }
                                        SettingHead(t("Schriftfarben"))
                                        SettingNote(t("Automatisch wählt helle oder dunkle Schrift passend zum Untergrund."))
                                        TextInkSettings(settings.inks, TextArea.entries) { onSettings(settings.copy(inks = it)) }
                                    }
                                    "size" -> {
                                        SettingHead(t("Anzeigegröße"))
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf(.9f to "Kompakt", 1f to "Normal", 1.1f to "Groß").forEach { (scale, label) -> ChoiceChip(settings.uiScale == scale, { onSettings(settings.copy(uiScale = scale)) }, { Text(t(label)) }, modifier = Modifier.testTag("ui-scale-$label")) } }
                                        SettingHead(t("Sprache"))
                                        LanguagePicker(settings.language, onLanguage)
                                    }
                                    "calendar" -> {
                                        SettingHead(t("Startansicht"))
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            ChoiceChip(settings.startToday, { onSettings(settings.copy(startToday = true)) }, { Text(t("Heute")) })
                                            CalendarView.entries.forEach { view -> ChoiceChip(!settings.startToday && settings.startView == view, { onSettings(settings.copy(startView = view, startToday = false)) }, { Text(t(view.label)) }) }
                                        }
                                        SettingSwitch(t("Woche beginnt am Montag"), settings.mondayFirst) { onSettings(settings.copy(mondayFirst = it)) }
                                        SettingSwitch(t("ISO-Kalenderwochen anzeigen"), settings.weekNumbers) { onSettings(settings.copy(weekNumbers = it)) }
                                        SettingSwitch(t("Vergangene Termine abblenden"), settings.dimPast) { onSettings(settings.copy(dimPast = it)) }
                                        SettingHead(t("Monat"))
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { MonthStyle.entries.forEach { mode -> ChoiceChip(settings.monthStyle == mode, { onSettings(settings.copy(monthStyle = mode)) }, { Text(t(mode.label)) }) } }
                                        if (settings.monthStyle == MonthStyle.DETAILED) {
                                        SettingHead(t("Termine pro Tag im Monat"))
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { (2..4).forEach { n -> ChoiceChip(settings.monthEntries == n, { onSettings(settings.copy(monthEntries = n)) }, { Text("$n") }, modifier = Modifier.testTag("month-entries-$n")) } }
                                        SettingSwitch(t("Uhrzeit vor Terminen im Monat"), settings.monthTimes) { onSettings(settings.copy(monthTimes = it)) }
                                        }
                                        SettingSwitch(t("Terminliste unter dem Monat"), settings.monthList) { onSettings(settings.copy(monthList = it)) }
                                        SettingSwitch(t("Terminanzahl anzeigen"), settings.eventCounts) { onSettings(settings.copy(eventCounts = it)) }
                                        SettingSwitch(t("Feiertage hervorheben"), settings.highlightHolidays) { onSettings(settings.copy(highlightHolidays = it)) }
                                        SettingSwitch(t("Wochenenden hervorheben"), settings.highlightWeekends) { onSettings(settings.copy(highlightWeekends = it)) }
                                        SettingHead(t("Woche und Tag"))
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf(7 to "7 Tage", 5 to "Arbeitswoche (Mo–Fr)", 3 to "3 Tage").forEach { (days, label) ->
                                        ChoiceChip(settings.weekDays == days, { onSettings(settings.copy(weekDays = days)) }, { Text(t(label)) }, modifier = Modifier.testTag("week-days-$days")) } }
                                        SettingHead(t("Woche und Tag beginnen um"))
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf(0, 6, 7, 8, 9).forEach { hour ->
                                        ChoiceChip(settings.dayStart == hour, { onSettings(settings.copy(dayStart = hour)) }, { Text(java.time.LocalTime.of(hour, 0).format(Formats.hour(t.context, t.locale))) }) } }
                                        SettingSwitch(t("Tagesansicht als Zeitraster wie die Woche"), settings.dayGrid) { onSettings(settings.copy(dayGrid = it)) }
                                        SettingHead(t("Jahr"))
                                        SettingSwitch(t("Große Monate in der Jahresansicht"), settings.yearLarge, Modifier.testTag("year-large")) { onSettings(settings.copy(yearLarge = it)) }
                                    }
                                    "holidays" -> {
                                        HolidaySettings(state, onSettings, onHolidayImport, onFetchHolidays, onRemoveHolidayImport) { model?.loadHolidays() }
                                        model?.let { SchoolSettings(state, onSettings) { it.loadSchool(force = true) } }
                                    }
                                    "shifts" -> {
                                        SettingRow(t("Schichtpläne verwalten"), onClick = onShifts)
                                        SettingSwitch(t("„Schichten“ in der unteren Leiste zeigen"), settings.shiftNav, Modifier.testTag("shift-nav-setting")) { onSettings(settings.copy(shiftNav = it)) }
                                        CurrencyRow()
                                        SettingHead(t("Schichten im Monat"))
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { ShiftStyle.entries.forEach { mode -> ChoiceChip(settings.shiftStyle == mode, { onSettings(settings.copy(shiftStyle = mode)) }, { Text(t(mode.label)) }, modifier = Modifier.testTag("shift-style-${mode.name}")) } }
                                        SettingSwitch(t("Schichten auch in Agenda und Suche"), settings.shiftsInLists) { onSettings(settings.copy(shiftsInLists = it)) }
                                    }
                                    "organize" -> {
                                        SettingRow(t("Kalender verwalten"), onClick = onManageCalendars)
                                        SettingRow(t("Kategorien"), onClick = onManageCategories)
                                        SettingRow(t("Vorlagen"), onClick = onManageTemplates)
                                        SettingRow(t("Serien & Einzeländerungen"), onClick = onManageSeries)
                                    }
                                    "notes" -> {
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf(false to "Als Liste", true to "Als Raster").forEach { (grid, label) -> ChoiceChip(settings.notesGrid == grid, { onSettings(settings.copy(notesGrid = grid)) }, { Text(t(label)) }, Modifier.testTag("notes-grid-$grid")) } }
                                        SettingHead(t("Reihenfolge"))
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { NoteSort.entries.forEach { sort -> ChoiceChip(settings.noteSort == sort, { onSettings(settings.copy(noteSort = sort)) }, { Text(t(sort.label)) }, Modifier.testTag("note-sort-${sort.name}")) } }
                                    }
                                    "tasks" -> {
                                        GestureChoice(t("Nach rechts wischen"), TaskGesture.entries, settings.taskSwipeRight, "gesture-task-right") { onSettings(settings.copy(taskSwipeRight = it)) }
                                        GestureChoice(t("Nach links wischen"), TaskGesture.entries, settings.taskSwipeLeft, "gesture-task-left") { onSettings(settings.copy(taskSwipeLeft = it)) }
                                        SettingNote(t("Entfernen und Verschieben lassen sich gleich danach rückgängig machen."))
                                    }
                                    "gestures" -> {
                                        SettingSwitch(t("Wischen nach links oder rechts blättert den Zeitraum"), settings.swipePaging) { onSettings(settings.copy(swipePaging = it)) }
                                        SettingSwitch(t("Mit zwei Fingern zoomen (Woche und Jahr)"), settings.pinchZoom) { onSettings(settings.copy(pinchZoom = it)) }
                                        GestureChoice(t("Tippen auf einen Tag"), DayGesture.entries - DayGesture.NONE, settings.dayTap, "gesture-day-tap") { onSettings(settings.copy(dayTap = it)) }
                                        GestureChoice(t("Doppeltippen auf einen Tag"), DayGesture.entries - DayGesture.SELECT, settings.dayDoubleTap, "gesture-day-double") { onSettings(settings.copy(dayDoubleTap = it)) }
                                        GestureChoice(t("Lange drücken auf einen Tag"), DayGesture.entries - DayGesture.SELECT, settings.dayLongPress, "gesture-day-long") { onSettings(settings.copy(dayLongPress = it)) }
                                    }
                                    "connect" -> {
                                        SettingRow(t("Kalender abonnieren"), onClick = onSubscriptions)
                                        SettingRow(t("Gemeinsam planen"), onClick = onSharedCalendars)
                                        SettingRow(t("Verbundene Gerätekalender"), onClick = onManageSources)
                                        model?.let { SettingRow(t("Wettercache entfernen"), enabled = !state.busy, note = t("Wetter wird nur auf Abfrage für den Ort eines Termins geladen."), onClick = it::clearWeather) }
                                    }
                                    "reminders" -> {
                                Text(if (notifications) t("Benachrichtigungen sind erlaubt.") else t("Benachrichtigungen sind noch nicht erlaubt."), style = MaterialTheme.typography.bodySmall)
                                OutlinedButton(onNotifications, enabled = !notifications) { Text(if (notifications) t("Benachrichtigungen aktiv") else t("Benachrichtigungen erlauben")) }
                                Text(if (precise) t("Genaue Alarme sind erlaubt.") else t("Android kann Erinnerungen derzeit verzögern."), style = MaterialTheme.typography.bodySmall)
                                OutlinedButton(onPrecise, enabled = !precise) { Text(if (precise) t("Genaue Alarme aktiv") else t("Genaue Alarme erlauben")) }
                                Text(if (unrestricted) t("Akku ist nicht eingeschränkt, Erinnerungen kommen auch im Tiefschlaf.") else t("Energiesparen kann Erinnerungen im Tiefschlaf verzögern."), style = MaterialTheme.typography.bodySmall)
                                OutlinedButton({ runCatching { context.startActivity(ReminderScheduler.batteryIntent(context)) } }, enabled = !unrestricted) { Text(if (unrestricted) t("Akku nicht eingeschränkt") else t("Akku nicht einschränken")) }
                                SettingNote(t("Manche Hersteller schränken Apps zusätzlich ein. Dann hilft ein Blick in die Android-Einstellungen von Gimbo Kalender."))
                                SettingHead(t("Hinweise"))
                                SettingNote(t("Punkt am Zahnrad und leise Benachrichtigung, wenn etwas deine Aufmerksamkeit braucht."))
                                de.luma.calendar.reminders.Notices.Kind.entries.forEach { kind ->
                                    var on by remember { mutableStateOf(de.luma.calendar.reminders.Notices.enabled(context, kind)) }
                                    SettingSwitch(t(kind.label), on, Modifier.testTag("notice-${kind.key}")) { on = it; de.luma.calendar.reminders.Notices.enabled(context, kind, it) }
                                }
                                    }
                                    "widgets" -> {
                                        SettingNote(t("Antippen und auf dem Startbildschirm ablegen. Inhalt, Farben und Schrift stellst du je Widget ein."))
                                        WidgetTiles(onWidget)
                                    }
                                    "backup" -> {
                                val autoFolder = remember(permissionsRevision) { de.luma.calendar.data.AutoBackup.folderName(context) }
                                SettingSwitch(t("Wöchentlich automatisch sichern (ZIP mit Anhängen)"), autoFolder != null) { on -> if (on) onAutoBackup() else { de.luma.calendar.data.AutoBackup.disable(context); permissionsRevision++ } }
                                if (autoFolder != null) {
                                val last = remember(permissionsRevision) { de.luma.calendar.data.AutoBackup.lastRun(context) }
                                Text(t("Ordner: %1\$s", autoFolder) + if (last > 0) " · " + t("Zuletzt: %1\$s", java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM, t.locale).format(java.util.Date(last))) else "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (remember(permissionsRevision) { de.luma.calendar.data.AutoBackup.failed(context) }) {
                                val lost = remember(permissionsRevision) { de.luma.calendar.data.AutoBackup.folderLost(context) }
                                Text(t(remember(permissionsRevision) { de.luma.calendar.data.AutoBackup.problem(context) }), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                                if (lost) TextButton(onAutoBackup) { Text(t("Ordner wählen")) }
                                }
                                else if (remember(permissionsRevision) { de.luma.calendar.data.AutoBackup.incomplete(context) })
                                    Text(t("In der letzten automatischen Sicherung fehlen Anhänge oder Schichtpläne, die sich nicht lesen ließen.") + if (de.luma.calendar.data.AutoBackup.guarded(context)) " " + t("Die letzte vollständige Sicherung bleibt erhalten.") else "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                                var backups by remember { mutableIntStateOf(0) }
                                LaunchedEffect(backups) { if (backups > 0) de.luma.calendar.data.AutoBackup.finished(context).collect { permissionsRevision++ } }
                                TextButton({ de.luma.calendar.data.AutoBackup.now(context); backups++ }) { Text(t("Jetzt sichern")) }
                                }
                                        SettingHead(t("Speichern"))
                                        if (model != null) ArchiveSave(sharing, pickers.saveArchive)
                                        SettingRow(t("Terminsicherung speichern"), enabled = sharing, note = t("Alles ohne Bilder und Anhänge, in einer kleinen Datei"), onClick = onBackup)
                                        model?.let { BackupProtection(state, it, autoFolder != null) }
                                        SettingHead(t("Wiederherstellen"))
                                        if (model != null) ArchiveRestore(!state.busy, pickers.openArchive)
                                        SettingRow(t("Gimbo-Sicherung importieren"), enabled = sharing, note = t("Für Sicherungen ohne Anhänge und verschlüsselte"), onClick = onRestore)
                                        SettingNote(t("Gesichert werden Kalender, Termine, Notizen, Aufgaben, Kategorien, Vorlagen, Schichtpläne und Abos samt ihren Links. Nicht enthalten sind Einstellungen wie Feiertage, Währung und Darstellung sowie der Papierkorb. Verbundene Gerätekalender richtest du neu ein."))
                                    }
                                    "transfer" -> {
                                        SettingHead(t("Termine"))
                                        SettingRow(t("Termine importieren (.ics)"), enabled = sharing, note = t("Ein erneuter Import fügt Termine nochmals hinzu"), onClick = onEventImport)
                                        SettingRow(t("Kalender exportieren (.ics)"), enabled = sharing, onClick = onIcs)
                                        SettingRow(t("Gerätekalender importieren"), enabled = !state.busy, onClick = onDeviceCalendars)
                                        SettingRow(t("Geburtstage aus Kontakten importieren"), enabled = !state.busy, note = t("Als jährliche Termine. Ein erneuter Import erzeugt Duplikate."), onClick = onContactBirthdays)
                                        if (model != null) TaskTransfer(!state.busy && !state.loading, pickers.openTasks, pickers.saveTasks)
                                    }
                        "about" -> {
                                SettingRow(t("Datenschutz & Datenquellen"), onClick = { privacy = true })
                                SettingRow(t("Open-Source-Lizenzen"), onClick = { licenses = true })
                                UpdateSection()
                                Text(t("© 2026 Hiarni · GPL-3.0-Lizenz"), Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                                }
                            }
                        }
                    }
                }
            }
        }
        }
    }
}
internal data class SettingsGroup(val key: String, val icon: androidx.compose.ui.graphics.vector.ImageVector, val title: String, val subtitle: String, val theme: String, val keys: List<String> = emptyList())
@Composable
internal fun SettingRow(label: String, enabled: Boolean = true, note: String? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(enabled = enabled, role = androidx.compose.ui.semantics.Role.Button, onClick = onClick).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge, color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = .38f))
            if (note != null) SettingNote(note)
        }
        Icon(Icons.Right, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
@Composable
private fun UpdateSection() {
    val t = texts()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state = de.luma.calendar.Updater.state
    val info = de.luma.calendar.Updater.infoOf(state)
    val german = t.locale.language == "de"
    val changelog = remember(german) { de.luma.calendar.Changelog.load(context, german) }
    fun run(block: (android.content.Context) -> Unit) { scope.launch(kotlinx.coroutines.Dispatchers.IO) { block(context) } }
    SectionLabel(t("PROGRAMM-UPDATE"))
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainer, border = cardBorder()) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(t("Gimbo Kalender %1\$s", de.luma.calendar.BuildConfig.VERSION_NAME), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                val (badge, color) = when (state) {
                    is de.luma.calendar.UpdateState.UpToDate -> t("Aktuell") to MaterialTheme.colorScheme.primary
                    is de.luma.calendar.UpdateState.Failed -> t("Prüfung fehlgeschlagen") to MaterialTheme.colorScheme.error
                    else -> if (info != null) t("v%1\$s verfügbar", info.version) to MaterialTheme.colorScheme.tertiary else null to Color.Transparent
                }
                if (badge != null) Text(badge, Modifier.background(color.copy(alpha = .15f), RoundedCornerShape(99.dp)).padding(horizontal = 10.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium, color = color)
            }
            val checked = de.luma.calendar.Updater.lastChecked(context)
            if (checked > 0) Text(t("Zuletzt geprüft: %1\$s", java.time.Instant.ofEpochMilli(checked).atZone(java.time.ZoneId.systemDefault()).format(Formats.dateTime(t.context, t.locale))), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            (state as? de.luma.calendar.UpdateState.Failed)?.let { Text(it.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
            when (state) {
                is de.luma.calendar.UpdateState.Downloading -> LinearProgressIndicator({ state.progress }, Modifier.fillMaxWidth())
                is de.luma.calendar.UpdateState.Checking, is de.luma.calendar.UpdateState.Installing -> LinearProgressIndicator(Modifier.fillMaxWidth())
                else -> Unit
            }
            if (info != null && info.notes.isNotEmpty()) Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { info.notes.forEach { (de, en) -> Text("✓  " + if (german) de else en, style = MaterialTheme.typography.bodySmall) } }
            }
            if (info != null) Button({ run(de.luma.calendar.Updater::install) }, enabled = state is de.luma.calendar.UpdateState.Available || state is de.luma.calendar.UpdateState.Failed) { Text(t("Jetzt aktualisieren")) }
            else OutlinedButton({ run(de.luma.calendar.Updater::check) }, enabled = state !is de.luma.calendar.UpdateState.Checking) { Text(t("Jetzt prüfen")) }
            val prefs = remember { context.getSharedPreferences("updates", 0) }
            var auto by remember { mutableStateOf(prefs.getBoolean("auto", true)) }
            SettingSwitch(t("Automatisch nach Updates suchen"), auto) { auto = it; prefs.edit().putBoolean("auto", it).apply(); de.luma.calendar.reminders.Notices.schedule(context) }
            var keep by remember { mutableStateOf(de.luma.calendar.Updater.keepFile(context)) }
            Row(Modifier.fillMaxWidth().toggleable(keep, role = Role.Switch) { keep = it; de.luma.calendar.Updater.keepFile(context, it) }.testTag("update-keep-file"), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(t("Update-Datei nach dem Installieren behalten"))
                    Text(t("Landet in Downloads/Gimbo, sonst wird sie automatisch gelöscht"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(keep, null)
            }
        }
    }
    if (changelog.isNotEmpty()) Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(t("Was ist neu"), style = MaterialTheme.typography.titleSmall)
        changelog.take(1).forEach { entry ->
            Text(entry.version, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            entry.points.forEach { Text("✓  $it", style = MaterialTheme.typography.bodySmall) }
            if (entry.fixes.isNotEmpty()) {
                var fixesOpen by remember { mutableStateOf(false) }
                TextButton({ fixesOpen = !fixesOpen }, Modifier.testTag("changelog-fixes"), contentPadding = PaddingValues(horizontal = 0.dp)) {
                    Text(t("Fehlerbehebungen: %1\$s", entry.fixes.size), style = MaterialTheme.typography.labelLarge)
                    Icon(Icons.Down, null, Modifier.padding(start = 4.dp).size(18.dp).rotate(if (fixesOpen) 180f else 0f))
                }
                if (fixesOpen) entry.fixes.forEach { Text("•  $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
        TextButton({ runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://github.com/Hiarni/Gimbo-Calendar/blob/main/" + if (german) "CHANGELOG.md" else "CHANGELOG.en.md"))) } }) { Text(t("Alle Versionen auf GitHub")) }
    }
    Text(t("Alle Funktionen sind frei nutzbar. Kein Gimbo Kalender-Konto nötig. Gerätekalender verwenden vorhandene Android-Konten."), Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
@Composable
internal fun CompactSearch(value: String, onValue: (String) -> Unit, hint: String, modifier: Modifier = Modifier, tag: String = "search", focus: androidx.compose.ui.focus.FocusRequester? = null) {
    val t = texts()
    Surface(modifier.heightIn(min = 44.dp), shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, border = cardBorder()) {
        Row(Modifier.padding(start = 14.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Search, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Box(Modifier.weight(1f).padding(start = 10.dp), contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) Text(hint, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                androidx.compose.foundation.text.BasicTextField(value, onValue, Modifier.fillMaxWidth().then(if (focus == null) Modifier else Modifier.focusRequester(focus)).testTag(tag).semantics { contentDescription = hint }, singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface), cursorBrush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.primary))
            }
            if (value.isNotEmpty()) IconButton({ onValue("") }, Modifier.size(36.dp)) { Icon(Icons.Close, t("Suche leeren"), Modifier.size(18.dp)) }
        }
    }
}
@Composable
private fun <T : Enum<T>> GestureChoice(title: String, options: List<T>, selected: T, tag: String, onSelect: (T) -> Unit) {
    val t = texts()
    fun label(value: T) = t(when (value) { is DayGesture -> value.label; is TaskGesture -> value.label; else -> value.name })
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f).padding(end = 8.dp), style = MaterialTheme.typography.bodyLarge)
        Box {
            OutlinedButton({ menu = true }, Modifier.testTag(tag), contentPadding = PaddingValues(start = 14.dp, end = 8.dp)) {
                Text(label(selected), maxLines = 1); Icon(Icons.Down, null, Modifier.padding(start = 4.dp).size(16.dp))
            }
            DropdownMenu(menu, { menu = false }) {
                options.forEach { option ->
                    DropdownMenuItem({ Text(label(option)) }, { menu = false; onSelect(option) }, Modifier.testTag("$tag-${option.name}"), trailingIcon = { if (option == selected) Icon(Icons.Check, null, Modifier.size(18.dp)) })
                }
            }
        }
    }
}
@Composable
internal fun AttentionDot(problem: Boolean, modifier: Modifier, ring: Color, size: Dp = 12.dp) {
    Box(modifier.size(size).background(ring, CircleShape).padding(2.dp).background(if (problem) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary, CircleShape))
}
@Composable
internal fun SettingHead(text: String) { Text(text, Modifier.padding(top = 6.dp).semantics { heading() }, style = MaterialTheme.typography.titleSmall) }
@Composable
internal fun SettingNote(text: String) { Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
internal fun groupShape(first: Boolean, last: Boolean) = RoundedCornerShape(if (first) 22.dp else 0.dp, if (first) 22.dp else 0.dp, if (last) 22.dp else 0.dp, if (last) 22.dp else 0.dp)
@Composable
internal fun SectionLabel(text: String) { Text(text, Modifier.padding(bottom = 10.dp), fontSize = 11.sp, letterSpacing = 2.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
@Composable
internal fun SettingSwitch(label: String, value: Boolean, modifier: Modifier = Modifier, change: (Boolean) -> Unit) {
    Row(modifier.fillMaxWidth().toggleable(value, role = Role.Switch, onValueChange = change), verticalAlignment = Alignment.CenterVertically) { Text(label, Modifier.weight(1f).padding(end = 16.dp)); Switch(value, null) }
}

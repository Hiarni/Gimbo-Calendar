package de.luma.calendar

import android.Manifest
import android.app.AlarmManager
import android.appwidget.AppWidgetManager
import android.content.*
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.*
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.luma.calendar.ui.*
import de.luma.calendar.i18n.*
import de.luma.calendar.reminders.ReminderScheduler
import de.luma.calendar.widget.*
import kotlinx.coroutines.launch
import java.time.LocalDate

data class LaunchTarget(val date: LocalDate = LocalDate.now(), val eventId: Long = -1, val add: Boolean = false, val token: Long = System.nanoTime(), val navigate: Boolean = false, val occurrenceKey: String? = null, val page: String? = null, val sharedTitle: String? = null, val sharedNotes: String? = null, val note: Boolean = false, val noteId: Long = -1, val task: Boolean = false, val checklist: Boolean = false, val taskId: Long = -1)
class MainActivity : ComponentActivity() {
    private val model: CalendarViewModel by viewModels { androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory(application) }
    private var target by mutableStateOf(LaunchTarget())
    private var connectCalendar = false
    private var permissionMessage by mutableStateOf<String?>(null)
    private var setupItems by mutableStateOf(emptyList<String>())
    private val setupQueue = ArrayDeque<String>()
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        permissionMessage = if (allowed) AppLocale.wrap(this).text("Terminerinnerungen sind aktiviert.") else AppLocale.wrap(this).text("Ohne Benachrichtigungsfreigabe bleiben Erinnerungen stumm; Freigabe später in den Einstellungen möglich.")
    }
    private val contactsPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        if (allowed) model.importContactBirthdays() else permissionMessage = AppLocale.wrap(this).text("Ohne Kontaktfreigabe ist kein Geburtstagsimport möglich.")
    }
    private val writeCalendarPermission = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { model.resumeProviderEdit(de.luma.calendar.integrations.DeviceCalendarMutations.allowed(this)) }
    private val calendarPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        if (allowed) model.loadDeviceCalendars(connectCalendar) else permissionMessage = AppLocale.wrap(this).text("Ohne Kalenderfreigabe ist kein Geräteimport möglich. Lokale Termine bleiben nutzbar.")
    }
    private val backup = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { it?.let { uri -> model.export(uri, false) } }
    private val ics = registerForActivityResult(ActivityResultContracts.CreateDocument("text/calendar")) { it?.let { uri -> model.export(uri, true) } }
    private val eventImport = registerForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let { uri -> model.prepareImport(uri, true) } }
    private val holidayImport = registerForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(model::importHolidays) }
    private val autoBackupFolder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { it?.let { uri -> runCatching { de.luma.calendar.data.AutoBackup.enable(this, uri); de.luma.calendar.data.AutoBackup.now(this) } } }
    private val restore = registerForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let { uri -> model.prepareImport(uri) } }

    override fun attachBaseContext(newBase: Context) { super.attachBaseContext(AppLocale.wrap(newBase)) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        intent.readable()
        connectCalendar = savedInstanceState?.getBoolean("connectCalendar") ?: false
        savedInstanceState?.getStringArrayList("setupQueue")?.let(setupQueue::addAll)
        setupItems = savedInstanceState?.getStringArrayList("setupItems").orEmpty()
        enableEdgeToEdge()
        shortcuts()
        lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) { runCatching { de.luma.calendar.reminders.Notices.channels(applicationContext) }; runCatching { Updater.checkIfDue(this@MainActivity) } }
        val fromHistory = savedInstanceState == null && (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0
        if (!fromHistory) readTarget(intent, savedInstanceState?.getLong("launchToken"))
        if (savedInstanceState == null && Build.FINGERPRINT != "robolectric" && !getSharedPreferences("permission-requests", MODE_PRIVATE).getBoolean("setup", false)) setupItems = permissionSetupItems(this)
        if (savedInstanceState == null && !fromHistory) receiveSubscription(intent)
        if (savedInstanceState == null) { if (!fromHistory) receiveShare(intent) } else {
            savedInstanceState.getString("sharedFile")?.let { model.receiveSharedFile(Uri.parse(it)) }
            if (savedInstanceState.getBoolean("shareOpen")) target = target.copy(add = true, navigate = true, sharedTitle = savedInstanceState.getString("sharedTitle"), sharedNotes = savedInstanceState.getString("sharedNotes"))
        }
        setContent {
            val current by model.state.collectAsStateWithLifecycle()
            val state = current.arranged()
            LaunchedEffect(state.needsWritePermission) { if (state.needsWritePermission) { writeCalendarPermission.launch(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)); model.writePermissionLaunched() } }
            val currency = remember(state.settings.currency) { PayCurrency(state.settings.currency) { code -> model.settings(model.state.value.settings.copy(currency = code)) } }
            GimboTheme(state.settings) {
              CompositionLocalProvider(de.luma.calendar.ui.LocalDimPast provides state.settings.dimPast, de.luma.calendar.ui.LocalTextInks provides state.settings.inks, LocalPayCurrency provides currency, LocalCategories provides state.categories, LocalCalendars provides (state.calendars + state.deviceSources.calendars + de.luma.calendar.model.ShiftEngine.calendars(state.shifts))) {
                CalendarApp(state, model, target, permissionMessage, { permissionMessage = null },
                    onNotifications = { requestNotifications(false) }, onPrecise = { openPreciseSettings() },
                    onBackup = { backup.launch("Gimbo-Kalender-${LocalDate.now()}.json") },
                    onRestore = { restore.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
                    onIcs = { ics.launch("Gimbo-Kalender-Serien.ics") },
                    onWidget = ::pinWidget,
                    onLanguage = { language ->
                        model.settings(state.settings.copy(language = language))
                        AppLocale.set(this, language)
                        runCatching { de.luma.calendar.reminders.Notices.channels(applicationContext) }
                        (application as CalendarApplication).scope.launch { logged("Cannot update widgets") { CalendarWidgets.update(applicationContext) } }
                        if (Build.VERSION.SDK_INT < 33) recreate()
                    }, onContactBirthdays = {
                        if (androidx.core.content.ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CONTACTS) == android.content.pm.PackageManager.PERMISSION_GRANTED) model.importContactBirthdays()
                        else requestPermission(Manifest.permission.READ_CONTACTS, contactsPermission, "Ohne Kontaktfreigabe ist kein Geburtstagsimport möglich.")
                    }, onDeviceCalendars = { requestDeviceCalendars(false) }, onConnectDeviceCalendars = { requestDeviceCalendars(true) }, onEventImport = { eventImport.launch(arrayOf("text/calendar", "text/plain", "application/octet-stream")) }, onHolidayImport = { holidayImport.launch(arrayOf("text/calendar", "text/plain", "application/octet-stream")) },
                    onAllowNotifications = { requestNotifications(true) }, onAutoBackup = { autoBackupFolder.launch(null) })
                if (setupItems.isNotEmpty()) PermissionSetupDialog(setupItems, onAllow = { finishSetup(); setupQueue.addAll(it); nextSetupStep() }, onLater = ::finishSetup)
              }
            }
        }
    }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); intent.readable(); setIntent(intent); readTarget(intent); receiveShare(intent); receiveSubscription(intent) }
    private fun receiveSubscription(intent: Intent) {
        val data = intent.data ?: return
        if (intent.action == Intent.ACTION_VIEW && data.scheme?.lowercase() in setOf("webcal", "webcals")) de.luma.calendar.data.SubscriptionLinks.pending.value = data.toString().take(2048)
    }
    override fun onStart() { super.onStart(); model.backInApp(); (application as CalendarApplication).deviceConnections.foreground(true) }
    override fun onStop() { if (!isChangingConfigurations) model.leftApp(); (application as CalendarApplication).deviceConnections.foreground(false); super.onStop() }
    override fun onResume() {
        super.onResume()
        if (setupQueue.isNotEmpty()) window.decorView.post { nextSetupStep() }
        model.refreshSettings()
        model.retryHolidays()
        model.retryDeviceSources()
        runCatching { de.luma.calendar.reminders.Notices.refresh(this) }
        val now = android.os.SystemClock.elapsedRealtime()
        val app = application as? CalendarApplication ?: return
        val allowed = de.luma.calendar.reminders.ReminderScheduler.notificationsAllowed(this)
        if (app.safetyNet != 0L && now - app.safetyNet < 15 * 60_000L && app.notified == allowed) return
        app.notified = allowed
        app.safetyNet = now
        (application as CalendarApplication).scope.launch(kotlinx.coroutines.Dispatchers.IO) {
            de.luma.calendar.reminders.rebuildAll(applicationContext)
            logged("Cannot update widgets") { CalendarWidgets.update(applicationContext) }
        }
    }
    override fun onSaveInstanceState(outState: Bundle) { if (intent.action == Intent.ACTION_SEND && target.add) { outState.putBoolean("shareOpen", true); outState.putString("sharedTitle", target.sharedTitle); outState.putString("sharedNotes", target.sharedNotes) }; model.state.value.sharedFile?.let { outState.putString("sharedFile", it.toString()) }; outState.putBoolean("connectCalendar", connectCalendar); outState.putStringArrayList("setupQueue", ArrayList(setupQueue)); outState.putStringArrayList("setupItems", ArrayList(setupItems)); outState.putLong("launchToken", target.token); super.onSaveInstanceState(outState) }
    private fun readTarget(intent: Intent, token: Long? = null) {
        if (token == null && intent.getStringExtra("page") == "settings") de.luma.calendar.ui.settingsRequest.value = intent.getStringExtra("section")?.takeIf { section -> de.luma.calendar.reminders.Notices.Kind.entries.any { it.section == section } }
        target = runCatching { LaunchTarget(runCatching { LocalDate.parse(intent.getStringExtra("date")).coerceIn(LocalDate.of(1900, 1, 1), LocalDate.of(2100, 12, 31)) }.getOrDefault(LocalDate.now()),
            intent.getLongExtra("eventId", -1), intent.getBooleanExtra("add", false), token ?: System.nanoTime(),
            intent.hasExtra("date") || intent.hasExtra("eventId") || intent.hasExtra("add") || intent.hasExtra("page") || intent.hasExtra("note") || intent.hasExtra("noteId"), intent.getStringExtra("occurrenceKey"), intent.getStringExtra("page")?.takeIf { it in listOf("tasks", "notes", "overview", "settings", "search", "shifts") }, note = intent.getBooleanExtra("note", false), noteId = intent.getLongExtra("noteId", -1), task = intent.getBooleanExtra("newTask", false), checklist = intent.getBooleanExtra("checklist", false), taskId = intent.getLongExtra("taskId", -1)) }
            .getOrElse { LaunchTarget(token = token ?: System.nanoTime()) }
    }
    private fun receiveShare(intent: Intent) { runCatching {
        if (intent.action != Intent.ACTION_SEND) return
        val uri = androidx.core.content.IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
        if (uri?.scheme == "content") { model.receiveSharedFile(uri); target = LaunchTarget(add = true, navigate = true) }
        else intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.take(10000)?.takeIf { it.isNotBlank() }?.let { text ->
            model.cancelSharedFile()
            target = LaunchTarget(add = true, navigate = true, sharedTitle = intent.getStringExtra(Intent.EXTRA_SUBJECT)?.take(200) ?: text.lineSequence().first().take(200), sharedNotes = text)
        }
    } }
    private fun requestDeviceCalendars(connect: Boolean) {
        connectCalendar = connect
        if (de.luma.calendar.integrations.DeviceCalendarSources.allowed(this)) model.loadDeviceCalendars(connect)
        else requestPermission(Manifest.permission.READ_CALENDAR, calendarPermission, "Ohne Kalenderfreigabe ist kein Geräteimport möglich. Lokale Termine bleiben nutzbar.")
    }
    private fun requestPermission(permission: String, launcher: ActivityResultLauncher<String>, denied: String) {
        val asked = getSharedPreferences("permission-requests", MODE_PRIVATE)
        if (!asked.getBoolean(permission, false) || shouldShowRequestPermissionRationale(permission)) { asked.edit().putBoolean(permission, true).apply(); launcher.launch(permission) }
        else try { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))) }
        catch (_: ActivityNotFoundException) { permissionMessage = AppLocale.wrap(this).text(denied) }
    }
    private fun requestNotifications(explicit: Boolean) {
        if (ReminderScheduler.notificationsAllowed(this)) return
        val asked = getSharedPreferences("permission-requests", MODE_PRIVATE)
        val granted = Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED
        val silent = AppLocale.wrap(this).text("Ohne Benachrichtigungsfreigabe bleiben Erinnerungen stumm; Freigabe später in den Einstellungen möglich.")
        if (!granted && (!asked.getBoolean("notifications", false) || shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS))) {
            asked.edit().putBoolean("notifications", true).apply()
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else if (explicit) try { startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)) }
        catch (_: ActivityNotFoundException) { permissionMessage = silent }
        else if (!notificationHintShown) { notificationHintShown = true; permissionMessage = silent }
    }
    private fun nextSetupStep() {
        while (true) when (setupQueue.removeFirstOrNull()) {
            "notifications" -> if (!ReminderScheduler.notificationsAllowed(this)) { requestNotifications(true); return }
            "precise" -> if (!ReminderScheduler.precise(this)) { openPreciseSettings(); return }
            "battery" -> if (!ReminderScheduler.unrestricted(this)) { try { startActivity(ReminderScheduler.batteryIntent(this)) } catch (_: ActivityNotFoundException) { continue }; return }
            else -> return
        }
    }
    private fun finishSetup() { getSharedPreferences("permission-requests", MODE_PRIVATE).edit().putBoolean("setup", true).apply(); setupItems = emptyList() }
    private fun openPreciseSettings() {
        if (Build.VERSION.SDK_INT >= 31 && !getSystemService(AlarmManager::class.java).canScheduleExactAlarms()) {
            try { startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName"))) }
            catch (_: ActivityNotFoundException) { permissionMessage = AppLocale.wrap(this).text("Bitte genaue Alarme in den Android-App-Einstellungen erlauben.") }
        } else permissionMessage = AppLocale.wrap(this).text("Genaue Erinnerungen sind bereits erlaubt.")
    }
    private fun shortcuts() = runCatching {
        val text = AppLocale.wrap(this)
        val shifts = java.io.File(filesDir, "shifts.json").length() > 2
        val stamp = "${BuildConfig.VERSION_CODE}|${text.text("Neuer Termin")}|$shifts"
        val prefs = getSharedPreferences("shortcuts", MODE_PRIVATE)
        if (prefs.getString("stamp", null) == stamp && androidx.core.content.pm.ShortcutManagerCompat.getDynamicShortcuts(this).isNotEmpty()) return@runCatching
        prefs.edit().putString("stamp", stamp).apply()
        fun shortcut(id: String, label: String, icon: Int, extras: Intent.() -> Unit) = androidx.core.content.pm.ShortcutInfoCompat.Builder(this, id).setShortLabel(text.text(label))
            .setIcon(androidx.core.graphics.drawable.IconCompat.createWithResource(this, icon))
            .setIntent(Intent(this, MainActivity::class.java).setAction(Intent.ACTION_VIEW).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP).apply(extras)).build()
        androidx.core.content.pm.ShortcutManagerCompat.setDynamicShortcuts(this, listOfNotNull(
            shortcut("event", "Neuer Termin", R.drawable.ic_shortcut_event) { putExtra("add", true) },
            shortcut("note", "Neue Notiz", R.drawable.ic_shortcut_note) { putExtra("note", true) },
            shortcut("today", "Heute", R.drawable.ic_shortcut_today) { putExtra("page", "overview") },
            if (shifts) shortcut("shifts", "Schichtplan", R.drawable.ic_shortcut_shift) { putExtra("page", "shifts") } else null))
    }
    private fun pinWidget(kind: WidgetKind) {
        val manager = AppWidgetManager.getInstance(this)
        if (manager.isRequestPinAppWidgetSupported) manager.requestPinAppWidget(ComponentName(this, kind.provider), null, null)
        else permissionMessage = AppLocale.wrap(this).text("Homescreen lange berühren → Widgets → Gimbo Kalender.")
    }
    private companion object { var notificationHintShown = false }
}

@Suppress("DEPRECATION")
internal fun Intent.readable(): Intent = apply { if (runCatching { extras?.let { values -> values.keySet().forEach { values.get(it) } } }.isFailure) replaceExtras(Bundle()) }

internal fun permissionSetupItems(context: Context): List<String> = buildList {
    if (!ReminderScheduler.notificationsAllowed(context)) add("notifications")
    if (!ReminderScheduler.precise(context)) add("precise")
    if (!ReminderScheduler.unrestricted(context)) add("battery")
}

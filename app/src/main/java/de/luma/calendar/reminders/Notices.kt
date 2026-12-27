package de.luma.calendar.reminders

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import de.luma.calendar.BuildConfig
import de.luma.calendar.MainActivity
import de.luma.calendar.R
import de.luma.calendar.UpdateState
import de.luma.calendar.Updater
import de.luma.calendar.data.AutoBackup
import de.luma.calendar.data.CalendarDatabase
import de.luma.calendar.data.SettingsStore
import de.luma.calendar.i18n.AppLocale
import de.luma.calendar.i18n.text
import de.luma.calendar.integrations.DeviceCalendarLinksStore
import de.luma.calendar.integrations.DeviceCalendarSources
import de.luma.calendar.model.CalendarSubscription
import java.util.concurrent.TimeUnit

object Notices {
    const val CHANNEL = "calendar-notices"
    const val UPDATE_WORK = "calendar-update-check"
    const val STALE_MILLIS = 24 * 60 * 60 * 1000L
    const val BADGE_MILLIS = 12 * 60 * 60 * 1000L
    const val INSTALL_READY_MILLIS = 30 * 60 * 1000L

    enum class Kind(val key: String, val section: String, val label: String) {
        UPDATE("update", "about", "Neue Version verfügbar"),
        BACKUP("backup", "backup", "Automatische Sicherung fehlgeschlagen"),
        SUBSCRIPTION("subscription", "connect", "Kalender-Abo nicht erreichbar"),
        REMINDERS("reminders", "reminders", "Erinnerungen können sich verspäten"),
    }

    var problems by mutableStateOf(emptySet<String>())
        private set

    private fun prefs(context: Context) = context.getSharedPreferences("notices", Context.MODE_PRIVATE)
    fun enabled(context: Context, kind: Kind) = prefs(context).getBoolean(kind.key, true)
    fun enabled(context: Context, kind: Kind, on: Boolean) {
        prefs(context).edit().putBoolean(kind.key, on).apply()
        if (!on) clear(context, kind)
        if (kind == Kind.UPDATE) schedule(context)
        refresh(context)
    }

    fun refresh(context: Context): Set<String> {
        val links = runCatching { DeviceCalendarLinksStore(context).read().isNotEmpty() }.getOrDefault(false)
        val found = buildSet {
            if (enabled(context, Kind.REMINDERS) && prefs(context).getBoolean("reminders-waiting", false) && (!ReminderScheduler.notificationsAllowed(context) || !ReminderScheduler.precise(context))) add("reminders")
            if (enabled(context, Kind.BACKUP) && AutoBackup.failed(context) && AutoBackup.folderName(context) != null) add("backup")
            if (enabled(context, Kind.SUBSCRIPTION) && (prefs(context).getBoolean("subscriptions-failing", false) || links && !DeviceCalendarSources.allowed(context))) add("connect")
        }
        if (found != problems) problems = found
        return found
    }

    fun accent(context: Context): Int {
        val settings = SettingsStore(context).read()
        return if (Build.VERSION.SDK_INT >= 31 && settings.dynamicColor) context.getColor(android.R.color.system_accent1_400) else settings.accent.toInt()
    }

    fun channels(base: Context) {
        val context = AppLocale.wrap(base)
        val importance = NotificationManager.IMPORTANCE_DEFAULT
        context.getSystemService(NotificationManager::class.java).createNotificationChannels(listOf(
            NotificationChannel(ReminderScheduler.CHANNEL, context.text("Terminerinnerungen"), importance),
            NotificationChannel(ExtraReminderScheduler.TASKS, context.text("Aufgabenerinnerungen"), importance),
            NotificationChannel(ExtraReminderScheduler.NOTES, context.text("Notizerinnerungen"), importance),
            NotificationChannel(ExtraReminderScheduler.DEPARTURES, context.text("Abfahrtserinnerungen"), importance),
            NotificationChannel(ShiftReminders.CHANNEL, context.text("Schichterinnerungen"), importance),
            NotificationChannel(CHANNEL, context.text("Hinweise"), NotificationManager.IMPORTANCE_LOW)))
    }

    fun builder(context: Context, channel: String, category: String): NotificationCompat.Builder {
        channels(context)
        return NotificationCompat.Builder(context, channel).setSmallIcon(R.drawable.ic_notification).setColor(accent(context))
            .setCategory(category).setAutoCancel(true)
    }

    private fun tag(kind: Kind) = "luma://notice/${kind.key}"

    fun post(base: Context, kind: Kind, version: String, title: String, body: String) {
        val context = AppLocale.wrap(base)
        val prefs = prefs(context)
        if (!enabled(context, kind) || prefs.getString("sent-${kind.key}", null) == version || !ReminderScheduler.notificationsAllowed(context)) return
        val open = PendingIntent.getActivity(context, 900 + kind.ordinal, Intent(context, MainActivity::class.java).setData(Uri.parse(tag(kind)))
            .putExtra("page", "settings").putExtra("section", kind.section), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = builder(context, CHANNEL, NotificationCompat.CATEGORY_STATUS).setContentTitle(title).setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body)).setContentIntent(open).build()
        try { NotificationManagerCompat.from(context).notify(tag(kind), 1, notification) } catch (_: SecurityException) { return }
        prefs.edit().putString("sent-${kind.key}", version).apply()
    }

    fun installReady(base: Context, version: String, confirm: Intent) {
        val context = AppLocale.wrap(base)
        if (!ReminderScheduler.notificationsAllowed(context)) return
        val open = PendingIntent.getActivity(context, 950, confirm, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = builder(context, CHANNEL, NotificationCompat.CATEGORY_STATUS).setContentTitle(context.text("Gimbo Kalender %1\$s ist bereit", version))
            .setContentText(context.text("Tippen, um das Update zu installieren.")).setContentIntent(open).setTimeoutAfter(INSTALL_READY_MILLIS).build()
        try { NotificationManagerCompat.from(context).notify(tag(Kind.UPDATE), 2, notification) } catch (_: SecurityException) { }
    }
    fun installDone(context: Context) = NotificationManagerCompat.from(context).cancel(tag(Kind.UPDATE), 2)

    fun clear(context: Context, kind: Kind) {
        if (!prefs(context).contains("sent-${kind.key}")) return
        prefs(context).edit().remove("sent-${kind.key}").apply()
        NotificationManagerCompat.from(context).cancel(tag(kind), 1)
    }

    @Synchronized fun reminders(base: Context, own: Boolean, source: String = "events") {
        val context = AppLocale.wrap(base)
        if (prefs(context).getBoolean("reminders-waiting-$source", false) != own) prefs(context).edit().putBoolean("reminders-waiting-$source", own).apply()
        val waiting = listOf("events", "extras", "shifts").any { prefs(context).getBoolean("reminders-waiting-$it", false) }
        if (prefs(context).getBoolean("reminders-waiting", false) != waiting) prefs(context).edit().putBoolean("reminders-waiting", waiting).apply()
        refresh(context)
        if (ReminderScheduler.precise(context)) clear(context, Kind.REMINDERS)
        else if (!waiting) NotificationManagerCompat.from(context).cancel(tag(Kind.REMINDERS), 1)
        else post(context, Kind.REMINDERS, "precise", context.text("Erinnerungen können sich verspäten"),
            context.text("Genaue Alarme sind für Gimbo Kalender ausgeschaltet. Tippen, um sie wieder zu erlauben."))
    }

    fun backup(base: Context, failed: Boolean) {
        val context = AppLocale.wrap(base)
        refresh(context)
        if (!failed) clear(context, Kind.BACKUP)
        else post(context, Kind.BACKUP, "failed", context.text("Automatische Sicherung fehlgeschlagen"), if (de.luma.calendar.data.AutoBackup.keyMissing(context)) context.text(de.luma.calendar.data.AutoBackupKey.MISSING) else context.text("Die letzte automatische Sicherung ist fehlgeschlagen. Bitte den Ordner neu wählen."))
    }

    suspend fun subscriptions(base: Context, list: List<CalendarSubscription>, now: Long = System.currentTimeMillis()) {
        val context = AppLocale.wrap(base)
        prefs(context).edit().putBoolean("subscriptions-failing", list.any { it.error != null && it.error != de.luma.calendar.data.SubscriptionRepository.PARTIAL && (it.updatedAt == 0L || now - it.updatedAt > BADGE_MILLIS) }).apply()
        refresh(context)
        val stale = list.filter { it.error != null && it.error != de.luma.calendar.data.SubscriptionRepository.PARTIAL && it.updatedAt > 0 && now - it.updatedAt > STALE_MILLIS }.sortedBy { it.calendarId }
        if (stale.isEmpty()) { clear(context, Kind.SUBSCRIPTION); return }
        val version = stale.joinToString(",") { "${it.calendarId}" }
        val known = prefs(context).getString("sent-${Kind.SUBSCRIPTION.key}", null)?.split(',').orEmpty().toSet()
        if (stale.all { "${it.calendarId}" in known }) { prefs(context).edit().putString("sent-${Kind.SUBSCRIPTION.key}", version).apply(); return }
        val calendars = CalendarDatabase.get(context).calendars()
        val names = stale.map { calendars.find(it.calendarId)?.name ?: it.url.substringAfter("://").substringBefore('/') }
        post(context, Kind.SUBSCRIPTION, version, context.text("Kalender-Abo nicht erreichbar"),
            context.text("%1\$s: seit über einem Tag keine Aktualisierung.", names.joinToString(", ")))
    }

    fun update(base: Context) {
        val context = AppLocale.wrap(base)
        val info = (Updater.state as? UpdateState.Available)?.info ?: return
        val german = context.resources.configuration.locales[0].language == "de"
        val notes = info.notes.joinToString("\n") { "• " + if (german) it.first else it.second }
        post(context, Kind.UPDATE, info.version, context.text("Gimbo Kalender %1\$s ist da", info.version),
            notes.ifBlank { context.text("Tippen, um in den Einstellungen zu aktualisieren.") })
    }

    fun settle(context: Context) {
        val sent = prefs(context).getString("sent-${Kind.UPDATE.key}", null) ?: return
        if (!Updater.newer(BuildConfig.VERSION_NAME, sent)) clear(context, Kind.UPDATE)
    }

    fun schedule(context: Context) {
        val work = try { WorkManager.getInstance(context) } catch (_: IllegalStateException) { return }
        val auto = context.getSharedPreferences("updates", Context.MODE_PRIVATE).getBoolean("auto", true)
        if (!auto || !enabled(context, Kind.UPDATE)) { work.cancelUniqueWork(UPDATE_WORK); return }
        work.enqueueUniquePeriodicWork(UPDATE_WORK, ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<UpdateCheckWorker>(1, TimeUnit.DAYS).setInitialDelay(1, TimeUnit.DAYS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).setRequiresBatteryNotLow(true).build()).build())
    }
}

class UpdateCheckWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val context = applicationContext
        if (!context.getSharedPreferences("updates", Context.MODE_PRIVATE).getBoolean("auto", true) || !Notices.enabled(context, Notices.Kind.UPDATE)) return Result.success()
        Updater.check(context)
        Notices.update(context)
        return Result.success()
    }
}

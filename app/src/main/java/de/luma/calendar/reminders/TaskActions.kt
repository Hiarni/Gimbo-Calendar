package de.luma.calendar.reminders

import android.app.PendingIntent
import android.content.*
import android.net.Uri
import androidx.core.app.NotificationManagerCompat
import de.luma.calendar.CalendarApplication
import de.luma.calendar.logged
import de.luma.calendar.model.CalendarTask
import de.luma.calendar.widget.CalendarWidgets
import kotlinx.coroutines.launch
import java.time.Instant

internal object TaskSnoozes {
    data class Entry(val id: Long, val due: String, val original: Long, val fireAt: Long, val time: String = "")
    private fun prefs(context: Context) = context.getSharedPreferences("task-snoozes", Context.MODE_PRIVATE)
    private fun parse(id: String, value: Any?): Entry? = runCatching {
        val parts = (value as String).split('|'); require(parts.size in 3..4)
        Entry(id.toLong(), parts[0], parts[1].toLong(), parts[2].toLong(), parts.getOrElse(3) { "" })
    }.getOrNull()
    @Synchronized fun all(context: Context): List<Entry> = prefs(context).all.mapNotNull { (key, value) -> parse(key, value) }
    @Synchronized fun get(context: Context, id: Long): Entry? = prefs(context).getString(id.toString(), null)?.let { parse(id.toString(), it) }
    @Synchronized fun put(context: Context, entry: Entry) { check(prefs(context).edit().putString(entry.id.toString(), "${entry.due}|${entry.original}|${entry.fireAt}|${entry.time}").commit()) }
    @Synchronized fun remove(context: Context, id: Long) { if (prefs(context).contains(id.toString())) prefs(context).edit().remove(id.toString()).commit() }
    @Synchronized fun retain(context: Context, keep: Set<Long>) {
        val stale = prefs(context).all.keys.filter { key -> key.toLongOrNull()?.let { it in keep } != true }
        if (stale.isNotEmpty()) prefs(context).edit().also { editor -> stale.forEach { editor.remove(it) } }.commit()
    }
    fun valid(entry: Entry, task: CalendarTask?): Boolean = task != null && task.id == entry.id && !task.completed && task.due == entry.due &&
        if (entry.time.isNotEmpty()) task.reminderTime == entry.time && ExtraReminderScheduler.taskTime(task) != null else ExtraReminderScheduler.taskTime(task)?.toEpochMilli() == entry.original
}

object TaskActions {
    const val DONE = "de.luma.calendar.TASK_DONE"
    const val LATER = "de.luma.calendar.TASK_LATER"
    const val LATER_MINUTES = 60L
    fun intent(context: Context, action: String, task: CalendarTask, start: Instant): PendingIntent {
        require(action == DONE || action == LATER)
        val path = if (action == DONE) "done" else "later"
        return PendingIntent.getBroadcast(context, 0, Intent(context, TaskActionReceiver::class.java).setAction(action)
            .setData(Uri.parse(ExtraReminderScheduler.identity("task", task.id) + "/$path/${start.toEpochMilli()}"))
            .putExtra("id", task.id).putExtra("due", task.due).putExtra("start", start.toEpochMilli()), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }
    suspend fun handle(context: Context, intent: Intent, now: Instant = Instant.now()): Boolean {
        val id = intent.getLongExtra("id", -1)
        if (id <= 0) return false
        try {
            val due = intent.getStringExtra("due")
            return when (intent.action) {
                DONE -> CalendarWidgets.completeTask(context, id, due).also { if (it) TaskSnoozes.remove(context, id) }
                LATER -> ExtraReminderScheduler.snoozeTask(context, id, due, Instant.ofEpochMilli(intent.getLongExtra("start", 0)), now.plusSeconds(LATER_MINUTES * 60)).also {
                    logged("Cannot schedule extra reminders") { ExtraReminderScheduler.rebuild(context) }
                }
                else -> false
            }
        } finally { NotificationManagerCompat.from(context).cancel(ExtraReminderScheduler.identity("task", id), 1) }
    }
}

class TaskActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != TaskActions.DONE && intent.action != TaskActions.LATER) return
        val result = goAsync()
        (context.applicationContext as CalendarApplication).scope.launch {
            try { logged("Cannot handle task action") { TaskActions.handle(context, intent) } } finally { result.finish() }
        }
    }
}

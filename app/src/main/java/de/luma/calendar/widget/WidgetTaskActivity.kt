package de.luma.calendar.widget

import android.content.*
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.dp
import androidx.room.withTransaction
import de.luma.calendar.*
import de.luma.calendar.data.*
import de.luma.calendar.i18n.*
import de.luma.calendar.model.*
import de.luma.calendar.reminders.ExtraReminderScheduler
import de.luma.calendar.ui.*
import kotlinx.coroutines.*
import java.time.LocalDate

internal object WidgetTaskActions {
    private fun trash(context: Context) = TrashRepository(CalendarDatabase.get(context), { SettingsStore(context).trashDays() }, de.luma.calendar.data.TrashClock(context)::jump)
    private suspend fun done(context: Context) { logged("Cannot schedule extra reminders") { ExtraReminderScheduler.rebuild(context) }; logged("Cannot update widgets") { CalendarWidgets.update(context) } }
    suspend fun change(context: Context, id: Long, action: (CalendarTask) -> CalendarTask): Pair<CalendarTask, CalendarTask>? {
        val db = CalendarDatabase.get(context)
        return db.withTransaction {
            val old = db.tasks().find(id) ?: return@withTransaction null
            val new = action(old).checked()
            if (new == old || db.tasks().update(new) != 1) null else old to new
        }?.also { done(context) }
    }
    suspend fun revert(context: Context, change: Pair<CalendarTask, CalendarTask>) {
        val db = CalendarDatabase.get(context)
        db.withTransaction { if (db.tasks().find(change.second.id) == change.second) db.tasks().update(change.first) }
        done(context)
    }
    suspend fun delete(context: Context, id: Long) { trash(context).task(id); done(context) }
    suspend fun restore(context: Context, id: Long) { trash(context).undoAll(listOf(TrashKind.TASK to id)); done(context) }
}

class WidgetTaskActivity : ComponentActivity() {
    private class Result(val text: String, val undo: (suspend () -> Unit)?)
    override fun attachBaseContext(newBase: Context) { super.attachBaseContext(AppLocale.wrap(newBase)) }
    override fun onStop() { super.onStop(); if (!isChangingConfigurations) finish() }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.readable().getLongExtra("task", 0)
        if (id <= 0) { finish(); return }
        val app = application as CalendarApplication
        val store = SettingsStore(this)
        setContent {
            val t = texts(); val today = rememberToday()
            val dao = remember { CalendarDatabase.get(app).tasks() }
            var task by remember { mutableStateOf<CalendarTask?>(null) }
            var result by remember { mutableStateOf<Result?>(null) }
            var asking by rememberSaveable { mutableStateOf(false) }
            var busy by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { val found = withContext(Dispatchers.IO) { dao.find(id) }; if (found == null) result = Result(t("Diese Aufgabe gibt es nicht mehr."), null) else task = found }
            val waits = androidx.compose.ui.platform.LocalAccessibilityManager.current
            LaunchedEffect(result) { if (result != null) { val base = if (result?.undo == null) 2_500L else 7_000L; delay(waits?.calculateRecommendedTimeoutMillis(base, containsText = true, containsControls = result?.undo != null) ?: base); finish() } }
            fun run(action: suspend () -> Result?) {
                if (busy) return
                busy = true
                app.scope.launch {
                    val next = try { withContext(Dispatchers.IO) { action() } } catch (stopped: CancellationException) { throw stopped } catch (error: Exception) { Result(this@WidgetTaskActivity.userError(error.message), null) }
                    withContext(Dispatchers.Main) { busy = false; if (next == null) finish() else result = next }
                }
            }
            fun change(text: (CalendarTask) -> String, action: (CalendarTask) -> CalendarTask) = run { WidgetTaskActions.change(app, id, action)?.let { made -> Result(text(made.second)) { WidgetTaskActions.revert(app, made) } } }
            fun delete() = run { val keeps = store.trashDays() != 0; WidgetTaskActions.delete(app, id); Result(t("Aufgabe gelöscht"), if (keeps) ({ WidgetTaskActions.restore(app, id) }) else null) }
            GimboTheme(store.read()) {
                Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null, onClickLabel = t("Schließen")) { finish() }.safeDrawingPadding().padding(20.dp), Alignment.Center) {
                    Surface(Modifier.widthIn(max = 420.dp).fillMaxWidth().clickable(remember { MutableInteractionSource() }, null) { }.testTag("widget-task"), shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, border = cardBorder()) {
                        Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), Arrangement.spacedBy(12.dp)) {
                            val current = task; val finished = result
                            if (finished != null) Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(finished.text, Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }.testTag("widget-task-result"), style = MaterialTheme.typography.bodyLarge)
                                if (finished.undo != null) TextButton({ run { finished.undo.invoke(); null } }, Modifier.testTag("widget-task-undo"), !busy) { Text(t("Rückgängig")) }
                            } else if (current != null) {
                                Column(Modifier.padding(horizontal = 4.dp)) {
                                    Text(current.title, style = MaterialTheme.typography.titleMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                    Text(taskDayLabel(t, current.due, today), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                LimitText(1.15f) { Row(Modifier.fillMaxWidth()) {
                                    val target = maxOf(today, current.due?.let(LocalDate::parse) ?: today).plusDays(1)
                                    WindowAction(t("Bearbeiten"), Icons.Edit, "edit", !busy) { startActivity(CalendarWidgets.openIntent(this@WidgetTaskActivity, today, page = "tasks", taskId = id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); finish() }
                                    if (current.repeat == Repeat.NONE && !current.completed) WindowAction(t(if (target == today.plusDays(1)) "Auf morgen" else "Einen Tag später"), Icons.Later, "later", !busy) { change({ t("Verschoben auf %1\$s", taskDayLabel(t, it.due, today)) }) { it.postponed(target) } }
                                    WindowAction(t(if (current.important) "Nicht wichtig" else "Wichtig"), if (current.important) Icons.StarFilled else Icons.Star, "important", !busy) { change({ t(if (it.important) "Als wichtig markiert" else "Nicht mehr wichtig") }) { it.copy(important = !current.important) } }
                                    WindowAction(t("Löschen"), Icons.Delete, "delete", !busy, true) { if (store.trashDays() == 0) asking = true else delete() }
                                } }
                            }
                        }
                    }
                }
                if (asking) AskDialog(t("%1\$s löschen?", t("Aufgabe")), trashText(t, store.trashDays()), t("Löschen"), { asking = false }) { delete() }
            }
        }
    }
}

@Composable private fun RowScope.WindowAction(label: String, icon: ImageVector, tag: String, enabled: Boolean, danger: Boolean = false, run: () -> Unit) {
    val ink = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).clickable(enabled, role = Role.Button, onClick = run).heightIn(min = 64.dp).padding(horizontal = 2.dp, vertical = 8.dp).testTag("widget-task-$tag"), Arrangement.spacedBy(6.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        Icon(icon, null, tint = ink)
        Text(label, color = ink, style = MaterialTheme.typography.labelMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    }
}

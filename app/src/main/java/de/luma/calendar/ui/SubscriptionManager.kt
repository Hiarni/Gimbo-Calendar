package de.luma.calendar.ui

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import de.luma.calendar.*
import de.luma.calendar.data.*
import de.luma.calendar.i18n.*
import de.luma.calendar.integrations.*
import de.luma.calendar.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.time.Instant
import java.time.ZoneId

class SubscriptionViewModel(application: Application) : AndroidViewModel(application) {
    private val database = CalendarDatabase.get(application)
    private val sync = SubscriptionSync(application, database)
    val subscriptions = database.subscriptions().observe().catch { emit(emptyList()) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val busy = MutableStateFlow<Set<Long>>(emptySet())
    val adding = MutableStateFlow(false)
    val message = MutableStateFlow<String?>(null)
    val dialogError = MutableStateFlow<String?>(null)
    val added = MutableStateFlow(0L)
    private fun context() = AppLocale.wrap(getApplication())
    private fun failure(error: Exception) = context().text(SubscriptionSync.message(error))
    fun add(link: String, name: String, color: Long) {
        if (adding.value) return
        adding.value = true; dialogError.value = null
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val id = sync.add(link, name, color)
                val count = database.subscriptions().events(id).size
                message.value = context().text("Abo hinzugefügt · %1\$s", context().plural("%1\$s Termine", count))
                added.update { it + 1 }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { dialogError.value = failure(error) }
            finally { adding.value = false }
        }
    }
    fun refresh(id: Long) = run(id) {
        val changes = sync.refresh(id)
        message.value = if (changes.empty) context().text(de.luma.calendar.data.SubscriptionRepository.EMPTY) else if (changes.added + changes.changed + changes.removed == 0) context().text("Abo ist aktuell")
            else context().text("Abo aktualisiert · neu: %1\$s · geändert: %2\$s · entfernt: %3\$s", changes.added, changes.changed, changes.removed)
    }
    fun remove(id: Long, model: CalendarViewModel) = run(id) {
        val store = SettingsStore(getApplication())
        val settings = store.read()
        val fallback = sync.remove(id, settings.defaultCalendarId)
        if (settings.defaultCalendarId == id) { store.write(settings.copy(defaultCalendarId = fallback)); withContext(Dispatchers.Main) { model.refreshSettings() } }
        try { de.luma.calendar.widget.WidgetSettingsStore(getApplication()).replaceCalendar(id, fallback) } catch (error: Exception) { android.util.Log.e("GimboCalendar", "Cannot update widget calendars", error) }
        message.value = context().text("Abo entfernt")
    }
    private fun run(id: Long, block: suspend () -> Unit) {
        if (id in busy.value) return
        busy.update { it + id }; message.value = null
        viewModelScope.launch(Dispatchers.IO) {
            try { block() }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { message.value = failure(error) }
            finally { busy.update { it - id } }
        }
    }
    fun clearDialog() { dialogError.value = null }
}

@Composable fun SubscriptionManager(state: CalendarState, model: CalendarViewModel, onBack: () -> Unit) {
    val t = texts()
    val subscriptions: SubscriptionViewModel = viewModel()
    val list by subscriptions.subscriptions.collectAsState()
    val busy by subscriptions.busy.collectAsState()
    val adding by subscriptions.adding.collectAsState()
    val message by subscriptions.message.collectAsState()
    val pending by SubscriptionLinks.pending.collectAsState()
    var dialog by rememberSaveable { mutableStateOf<String?>(null) }
    var removing by rememberSaveable { mutableStateOf<Long?>(null) }
    val format = remember(t.locale, Formats.is24Hour(t.context)) { Formats.dateTime(t.context, t.locale) }
    fun time(millis: Long) = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(format)
    Column(Modifier.fillMaxSize().testTag("subscription-manager")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack) { Icon(Icons.Back, t("Zurück")) }
            Text(t("Kalender-Abos"), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item {
                Text(t("Kalender per Link abonnieren, zum Beispiel von Verein, Schule oder Müllabfuhr. Die Termine aktualisieren sich von selbst und sind schreibgeschützt."))
                Spacer(Modifier.height(12.dp))
                Button({ subscriptions.clearDialog(); dialog = "" }, Modifier.fillMaxWidth().testTag("subscription-add"), enabled = !adding && state.calendars.size < UserCalendar.MAX_COUNT) { Icon(Icons.Add, null); Spacer(Modifier.width(8.dp)); Text(t("Kalender abonnieren")) }
                message?.let { Text(it, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
            }
            if (list.isEmpty()) item { Text(t("Noch keine Kalender abonniert."), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(list, key = { it.calendarId }) { subscription ->
                val calendar = state.calendars.firstOrNull { it.id == subscription.calendarId }
                val working = subscription.calendarId in busy
                Surface(shape = RoundedCornerShape(16.dp), tonalElevation = 2.dp, modifier = Modifier.testTag("subscription-${subscription.calendarId}")) {
                    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(14.dp).background(Color(calendar?.color ?: 0xFF9DCBEA), CircleShape))
                            Text(calendar?.displayName { t(it) } ?: "…", Modifier.padding(start = 10.dp).weight(1f), style = MaterialTheme.typography.titleMedium)
                            MoreMenu(calendar?.displayName { t(it) } ?: "…", "subscription-more-${subscription.calendarId}") { run ->
                                MenuEntry(t("Jetzt aktualisieren"), Icons.Sync, enabled = !working) { run { subscriptions.refresh(subscription.calendarId) } }
                                MenuLine()
                                MenuEntry(t("Abo entfernen"), Icons.Delete, "subscription-remove", danger = true, enabled = !working) { run { removing = subscription.calendarId } }
                            }
                        }
                        Text(subscription.url.removePrefix("https://"), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(t.plural("%1\$s Termine", state.events.count { it.calendarId == subscription.calendarId }), style = MaterialTheme.typography.bodySmall)
                        Text(if (subscription.updatedAt > 0) t("Zuletzt aktualisiert: %1\$s", time(subscription.updatedAt)) else t("Noch nicht aktualisiert"), style = MaterialTheme.typography.bodySmall)
                        subscription.error?.let { error ->
                            Text(t("Letzter Versuch %1\$s: %2\$s", time(subscription.checkedAt), t(error)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        }
                        if (working) LinearProgressIndicator(Modifier.fillMaxWidth())
                        Row {
                            TextButton({ subscriptions.refresh(subscription.calendarId) }, enabled = !working, modifier = Modifier.testTag("subscription-refresh-${subscription.calendarId}")) { Text(t("Jetzt aktualisieren")) }
                        }
                    }
                }
            }
            item {
                Text(t("Abos werden etwa alle 6 Stunden aktualisiert, nur mit Internet und nicht bei niedrigem Akku. Erlaubt sind nur verschlüsselte Links (https, webcal). Bei Fehlern bleibt der bisherige Stand erhalten."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                Text(t("Die Sicherung enthält den Link. Nach dem Wiederherstellen wird das Abo neu geladen. Zum Ändern eines Termins ihn als eigenen Termin kopieren."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    dialog?.let { initial -> SubscriptionDialog(initial, subscriptions, onDismiss = { if (!adding) { dialog = null; subscriptions.clearDialog() } }) }
    val completed by subscriptions.added.collectAsState()
    CompletionEffect(completed) { dialog = null }
    val failed by subscriptions.dialogError.collectAsState()
    var queued by remember { mutableStateOf(false) }
    LaunchedEffect(pending) { queued = pending != null && adding }
    LaunchedEffect(pending, adding, failed) { if (!adding && !(queued && failed != null)) pending?.let { link -> subscriptions.clearDialog(); dialog = link; SubscriptionLinks.pending.value = null } }
    removing?.let { id ->
        val name = state.calendars.firstOrNull { it.id == id }?.displayName { t(it) } ?: ""
        AlertDialog(onDismissRequest = { removing = null }, title = { Text(t("Abo entfernen?")) },
            text = { Text(t("„%1\$s“ und alle Termine aus diesem Abo werden entfernt. Aufgaben und Notizen in diesem Kalender wandern in den Standardkalender.", name)) },
            confirmButton = { TextButton({ subscriptions.remove(id, model); removing = null }, modifier = Modifier.testTag("subscription-remove-confirm")) { Text(t("Entfernen")) } },
            dismissButton = { TextButton({ removing = null }) { Text(t("Abbrechen")) } })
    }
}

@Composable private fun SubscriptionDialog(initial: String, subscriptions: SubscriptionViewModel, onDismiss: () -> Unit) {
    val t = texts()
    val adding by subscriptions.adding.collectAsState()
    val remote by subscriptions.dialogError.collectAsState()
    var link by rememberSaveable(initial) { mutableStateOf(initial) }
    var name by rememberSaveable(initial) { mutableStateOf("") }
    var color by rememberSaveable { mutableLongStateOf(gimboPalette[12]) }
    val local = remember(link) { if (link.isBlank()) null else runCatching { SubscriptionLinks.normalize(link) }.exceptionOrNull()?.message }
    var discard by rememberSaveable { mutableStateOf(false) }
    fun close() { if (!adding) { if (link.trim() != initial.trim() || name.isNotBlank()) discard = true else onDismiss() } }
    InputDialog(properties = FieldDialog, onDismissRequest = ::close, title = { Text(t("Kalender abonnieren")) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(link, { link = it.take(2048); subscriptions.clearDialog() }, Modifier.fillMaxWidth().testTag("subscription-link"), label = { Text(t("Link (https oder webcal)")) },
                singleLine = true, enabled = !adding, isError = local != null, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                supportingText = local?.let { { Text(t(it)) } })
            OutlinedTextField(name, { name = it.take(60) }, Modifier.fillMaxWidth().testTag("subscription-name"), label = { Text(t("Name (optional)")) }, singleLine = true, enabled = !adding)
            Text(t("Farbe"), style = MaterialTheme.typography.titleSmall)
            ColorPicker(color, !adding) { color = it }
            if (adding) LinearProgressIndicator(Modifier.fillMaxWidth())
            remote?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }, confirmButton = {
        TextButton({ subscriptions.add(link, name, color) }, enabled = !adding && link.isNotBlank() && local == null, modifier = Modifier.testTag("subscription-confirm")) { Text(t("Abonnieren")) }
    }, dismissButton = { TextButton(::close, enabled = !adding) { Text(t("Abbrechen")) } })
    if (discard) DiscardChangesDialog(onDiscard = { discard = false; onDismiss() }, onKeep = { discard = false })
}

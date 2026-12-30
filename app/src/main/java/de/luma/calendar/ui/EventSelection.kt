package de.luma.calendar.ui

import android.content.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import de.luma.calendar.*
import de.luma.calendar.i18n.*
import de.luma.calendar.model.*
import java.time.ZoneId

@Stable internal class EventSelection(val keys: Selection<String>) {
    var shown by mutableStateOf<List<Occurrence>>(emptyList())
    var locked: Set<Long> = emptySet()
    fun allows(occurrence: Occurrence) = occurrence.event.let { it.id > 0 && it.calendarId > 0 && it.calendarId !in locked && it.category != Category.HOLIDAY && !ShiftEngine.isShift(it) }
    val open get() = shown.filter(::allows)
    val chosen get() = shown.filter { it.key in keys }.distinctBy { it.key }
}
internal val LocalEventSelection = compositionLocalOf<EventSelection?> { null }

@Composable internal fun rememberEventSelection(): EventSelection {
    val keys = rememberSelection<String>()
    return remember(keys) { EventSelection(keys) }.also { it.locked = de.luma.calendar.data.SubscribedCalendars.ids.collectAsState().value }
}

@Composable internal fun EventSelectionScope(selection: EventSelection, shown: List<Occurrence>) {
    SideEffect { if (selection.shown != shown) selection.shown = shown }
    DisposableEffect(Unit) { onDispose { selection.keys.clear() } }
    SelectionScope(selection.keys, remember(shown) { shown.map { it.key } })
}

internal fun eventText(occurrence: Occurrence, t: Texts) = listOf(occurrence.event.title, occurrence.start.withZoneSameInstant(ZoneId.systemDefault()).toLocalDate().pretty(t.locale) + " · " + occurrence.timeLabel(t), occurrence.event.location, occurrence.event.notes).filter { it.isNotBlank() }.joinToString("\n")
internal fun shareEvents(context: Context, occurrences: List<Occurrence>, t: Texts): Boolean = try {
    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, occurrences.joinToString("\n\n") { eventText(it, t) }.take(100_000)), t("Termin teilen"))); true
} catch (_: ActivityNotFoundException) { false }

@Composable internal fun EventActions(selection: EventSelection, state: CalendarState, model: CalendarViewModel) {
    val t = texts(); val context = LocalContext.current
    var asking by rememberSaveable { mutableStateOf(false) }
    val chosen = selection.chosen
    val series = chosen.count { it.originalStart != null }
    fun done(action: () -> Unit) { action(); selection.keys.clear() }
    fun delete() = done { model.deleteOccurrences(chosen) }
    fun move(days: Long) = done { model.moveOccurrences(chosen, days) }
    fun change(action: (Event) -> Event) = done { model.changeOccurrences(chosen, "%1\$s geändert", action) }
    SelectionActions(!state.busy && chosen.isNotEmpty(), listOfNotNull(
        BarAction(t("Datum"), Icons.Calendar, "date", choices = listOf(t("Einen Tag früher") to { move(-1) }, t("Einen Tag später") to { move(1) }, t("Eine Woche später") to { move(7) })),
        BarAction(t("Kalender"), Icons.Circle, "calendar", choices = state.calendars.filter { it.id !in selection.locked }.map { c -> c.displayName { t(it) } to { change { it.copy(calendarId = c.id) } } }).takeIf { it.choices.size > 1 },
        BarAction(t("Kategorie"), Icons.Tag, "category", choices = listOf(t("Ohne Kategorie") to { change { it.copy(categoryId = null) } }) + state.categories.map { c -> c.name to { change { it.copy(categoryId = c.id) } } }).takeIf { state.categories.isNotEmpty() },
        BarAction(t("Teilen"), Icons.Share, "share") { if (shareEvents(context, chosen, t)) selection.keys.clear() },
        BarAction(t("Löschen"), Icons.Delete, "delete", danger = true) { if (chosen.size == 1 && chosen.none { it.originalStart != null && it.changed } && (series == 1 || state.settings.trashDays != 0)) delete() else asking = true }))
    if (asking && chosen.isNotEmpty()) AskDialog(t("%1\$s löschen?", t.plural("%1\$s Termine", chosen.size)),
        listOfNotNull(if (series > 0) t("Von Serien verschwinden nur die markierten Termine.") + " " + t("Sie kommen nicht in den Papierkorb.") else null, if (series < chosen.size) trashText(t, state.settings.trashDays) else null).joinToString(" "), t("Löschen"), { asking = false }, !state.busy) { delete() }
}

package de.luma.calendar.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import de.luma.calendar.R

class NotesWidget : CalendarWidget()
class NoteWidget : CalendarWidget()
class TasksWidget : CalendarWidget()
class WeekWidget : CalendarWidget()
class PlannerWidget : CalendarWidget()

enum class WidgetKind(val provider: Class<out CalendarWidget>, val label: String, val detail: String, val preview: Int, val defaults: WidgetSettings = WidgetSettings()) {
    MONTH(MonthWidget::class.java, "Monat", "Monat mit den nächsten Terminen", R.drawable.widget_preview_month),
    WEEK(WeekWidget::class.java, "Woche", "Sieben Tage und die Termine", R.drawable.widget_preview_week, WidgetSettings(layout = WidgetLayout.WEEK)),
    AGENDA(AgendaWidget::class.java, "Agenda", "Liste der nächsten Termine", R.drawable.widget_preview_agenda),
    PLANNER(PlannerWidget::class.java, "Planer", "Monat, Termine und Aufgaben", R.drawable.widget_preview_planner,
        WidgetSettings(top = listOf(WidgetPart.MONTH), left = listOf(WidgetPart.EVENTS), right = listOf(WidgetPart.TASKS), ratio = 50)),
    TASKS(TasksWidget::class.java, "Aufgaben", "Alle, fällige oder wichtige", R.drawable.widget_preview_tasks, WidgetSettings(top = listOf(WidgetPart.TASKS), left = emptyList())),
    NOTES(NotesWidget::class.java, "Notizen", "Alle, angeheftete oder ein Etikett", R.drawable.widget_preview_notes, WidgetSettings(top = listOf(WidgetPart.NOTES), left = emptyList(), noteLines = 4)),
    NOTE(NoteWidget::class.java, "Einzelne Notiz", "Eine Notiz groß, Häkchen direkt antippen", R.drawable.widget_preview_note,
        WidgetSettings(top = listOf(WidgetPart.NOTES), left = emptyList(), noteMode = WidgetNotes.ONE, add = false)),
    NEXT(NextWidget::class.java, "Nächster Termin", "Klein, nur der nächste Termin", R.drawable.widget_preview_next),
    COUNTDOWN(CountdownWidget::class.java, "Countdown", "Tage bis zu einem Termin", R.drawable.widget_preview_countdown);

    fun placed(context: Context): IntArray = AppWidgetManager.getInstance(context.applicationContext).getAppWidgetIds(ComponentName(context, provider))

    companion object {
        fun of(context: Context, id: Int): WidgetKind? = AppWidgetManager.getInstance(context).getAppWidgetInfo(id)?.provider?.className.let { name -> entries.firstOrNull { it.provider.name == name } }
    }
}

package de.luma.calendar

import android.app.Application
import android.appwidget.*
import android.content.*
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ApplicationProvider
import de.luma.calendar.data.*
import de.luma.calendar.model.*
import de.luma.calendar.widget.*
import de.luma.calendar.widget.WidgetPart.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*
import java.time.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = CalendarApplication::class, qualifiers = "de-rDE")
class WidgetActionsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val today = LocalDate.now()
    private val steps = listOf(NoteItem("a", "Idee", true), NoteItem("b", "Bestellen"), NoteItem("c", "Einpacken"))
    private val tasks = listOf(CalendarTask(id = 1, title = "Paket", due = today.toString()), CalendarTask(id = 2, title = "Geschenk", due = today.plusDays(1).toString(), steps = steps))
    private fun frame(options: WidgetSettings, size: Pair<Int, Int> = 340 to 420, tasks: List<CalendarTask> = this.tasks, notes: List<CalendarNote> = emptyList(), expanded: Set<Long> = emptySet(), sdk: Int = 35) =
        CalendarWidgets.render(context, 70, true, AppSettings(theme = ThemeMode.DARK), emptyList(), UserCalendar.defaults(), emptyList(), tasks, false, options = options, size = size, shown = YearMonth.from(today), week = today, notes = notes, sdk = sdk, expanded = expanded)
    private fun view(options: WidgetSettings, size: Pair<Int, Int> = 340 to 420, notes: List<CalendarNote> = emptyList(), expanded: Set<Long> = emptySet()) = frame(options, size, notes = notes, expanded = expanded).apply(context, FrameLayout(context))
    private fun buttons(view: View) = view.findViewById<LinearLayout>(R.id.widget_buttons).let { row -> (0 until row.childCount).map { row.getChildAt(it) } }
    private fun next() = Shadows.shadowOf(context as Application).nextStartedActivity

    @Test fun headerButtonsFollowTheChoiceAndOpenTheirTarget() {
        val all = WidgetButton.entries.toList()
        val wide = view(WidgetSettings(top = listOf(MONTH), left = emptyList(), buttons = all), 700 to 460)
        assertEquals(listOf("Heute", "Kalender", "Notizen", "Aufgaben", "Neuer Termin", "Neue Notiz", "Neue Checkliste", "Neue Aufgabe", "Suche", "Schichtplan", "Einstellungen"), buttons(wide).map { it.contentDescription.toString() })
        val opened = buttons(wide).map { it.performClick(); next() }
        assertEquals(listOf("overview", null, "notes", "tasks", null, null, null, "tasks", "search", "shifts", "settings"), opened.map { it.getStringExtra("page") })
        assertTrue(opened[4].getBooleanExtra("add", false)); assertTrue(opened[5].getBooleanExtra("note", false)); assertFalse(opened[5].hasExtra("checklist"))
        assertTrue(opened[6].getBooleanExtra("note", false) && opened[6].getBooleanExtra("checklist", false)); assertTrue(opened[7].getBooleanExtra("newTask", false))
        assertEquals(opened.size, opened.map { it.data }.distinct().size)
    }
    @Test fun narrowWidgetsDropTheLastButtonsAndKeepTheOrder() {
        val wanted = listOf(WidgetButton.TASKS, WidgetButton.NOTES, WidgetButton.TODAY, WidgetButton.NEW_EVENT, WidgetButton.SEARCH, WidgetButton.SETTINGS)
        val labels = listOf("Aufgaben", "Notizen", "Heute", "Neuer Termin", "Suche", "Einstellungen")
        var before = 99
        for (width in listOf(500, 340, 300, 260, 235)) {
            val shown = buttons(view(WidgetSettings(top = listOf(MONTH), left = emptyList(), buttons = wanted), width to 420)).map { it.contentDescription.toString() }
            assertEquals(labels.take(shown.size), shown); assertTrue(shown.size in 1..before); before = shown.size
            assertTrue("$width", shown.size * 34 + 3 * 34 + 28 <= width)
        }
        assertTrue(before < wanted.size)
        assertEquals(0, buttons(view(WidgetSettings(top = listOf(MONTH), left = emptyList(), buttons = wanted), 200 to 420)).size)
    }
    @Test fun oldSettingsKeepTheirPlusAndNewOnesSurviveSaving() {
        val store = WidgetSettingsStore(context)
        context.getSharedPreferences("widget-settings", 0).edit().putString("93", """{"add":false}""").putString("94", """{"left":["NOTES"],"noteLines":5}""").commit()
        assertEquals(emptyList<WidgetButton>(), store.read(93).buttons(null)); assertEquals(listOf(WidgetButton.NEW_NOTE), store.read(94).buttons(NOTES))
        store.read(94).let { assertEquals(1, it.noteColumns); assertEquals(WidgetNoteSize.MEDIUM, it.noteSize); assertEquals(5, it.noteLines); assertTrue(it.taskMenu) }
        val value = WidgetSettings(top = listOf(NOTES), left = emptyList(), buttons = listOf(WidgetButton.SEARCH, WidgetButton.TODAY), taskMenu = false, noteColumns = 3, noteSize = WidgetNoteSize.APP)
        store.write(95, value); assertEquals(value, store.read(95)); store.write(95, value.copy(buttons = emptyList())); assertEquals(emptyList<WidgetButton>(), store.read(95).buttons(NOTES))
        assertTrue(runCatching { store.write(95, value.copy(noteColumns = 4)) }.isFailure)
        store.expand(95, 7); store.expand(95, 8); store.expand(95, 7); assertEquals(setOf(8L), store.expanded(95))
        listOf(93, 94, 95).forEach { store.remove(it) }; assertTrue(store.expanded(95).isEmpty())
    }
    @Test fun aTaskWithSubtasksUnfoldsAndEachSubtaskCanBeTicked() {
        val options = WidgetSettings(top = listOf(TASKS), left = emptyList())
        val closed = view(options).rows(TASKS); assertEquals(2, closed.size)
        assertEquals(View.GONE, closed[0].findViewById<View>(R.id.widget_event_steps).visibility)
        closed[1].findViewById<View>(R.id.widget_event_steps).let { assertEquals(View.VISIBLE, it.visibility); assertTrue(it.contentDescription.startsWith("Unteraufgaben anzeigen")) }
        assertEquals("1/3", closed[1].findViewById<TextView>(R.id.widget_event_count).text.toString())
        val open = view(options, expanded = setOf(2)); assertEquals(listOf("Idee", "Bestellen", "Einpacken"), open.texts(R.id.widget_step_text))
        val list = frame(options, expanded = setOf(2)).views.apply(context, AppWidgetHostView(context)).lists().single()
        fun sent(index: Int, child: Int? = null): Intent { list.tap(index, child); val tapped = next(); Robolectric.buildActivity(WidgetTapActivity::class.java, tapped).create(); return Shadows.shadowOf(context as Application).broadcastIntents.last() }
        sent(1, R.id.widget_event_steps).let { assertEquals(CalendarWidgets.EXPAND, it.action); assertEquals(2L, it.getLongExtra("expand", 0)); assertEquals(70, it.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0)) }
        sent(3).let { assertEquals(CalendarWidgets.STEP, it.action); assertEquals(2L, it.getLongExtra("stepTask", 0)); assertEquals("b", it.getStringExtra("step")); assertTrue(it.getBooleanExtra("checked", false)) }
        list.tap(1, R.id.widget_event_more); Robolectric.buildActivity(WidgetTapActivity::class.java, next()).create()
        next().let { assertEquals(WidgetTaskActivity::class.java.name, it.component!!.className); assertEquals(2L, it.getLongExtra("task", 0)) }
        val mixed = view(WidgetSettings(top = listOf(EVENTS), left = emptyList(), tasks = true), expanded = setOf(2)); assertEquals(3, mixed.texts(R.id.widget_step_text).size)
    }
    @Test fun theDotMenuCanBeHiddenAndNarrowListsOpenItWithATap() {
        fun more(view: View) = view.rows(TASKS).map { it.findViewById<View>(R.id.widget_event_more).visibility }.distinct().single()
        assertEquals(View.VISIBLE, more(view(WidgetSettings(top = listOf(TASKS), left = emptyList())))); assertEquals(View.GONE, more(view(WidgetSettings(top = listOf(TASKS), left = emptyList(), taskMenu = false))))
        val narrow = WidgetSettings(top = emptyList(), left = listOf(TASKS), right = listOf(NOTES), ratio = 50)
        assertEquals(View.GONE, more(view(narrow)))
        fun tapped(options: WidgetSettings): Intent { frame(options).views.apply(context, AppWidgetHostView(context)).lists().first().tap(0); return next() }
        assertEquals(1L, tapped(narrow).getLongExtra("menuTask", 0)); assertEquals("tasks", tapped(narrow.copy(taskMenu = false)).getStringExtra("page"))
    }
    @Test fun anEmptyListReusingATaskRowForgetsTheTask() {
        val options = WidgetSettings(top = emptyList(), left = listOf(TASKS), right = listOf(NOTES), ratio = 50)
        val host = AppWidgetHostView(context); val full = frame(options, notes = listOf(CalendarNote(id = 5, title = "Notiz"))).views.apply(context, host); host.addView(full); val rows = full.lists().map { it.rows().first() }; assertEquals("Paket", rows[0].findViewById<TextView>(R.id.widget_event_title).text.toString())
        val empty = full.also { frame(options, tasks = emptyList(), notes = emptyList()).views.reapply(context, it) }
        empty.lists().forEachIndexed { index, list -> list.tap(0, reused = rows[index]); next().let { assertFalse(it.hasExtra("menuTask")); assertEquals(listOf("tasks", "notes")[index], it.getStringExtra("page")) } }
    }
    @Test fun theActionWindowKeepsItsUndoWhenTheDeviceTurns() {
        val info = context.packageManager.getActivityInfo(ComponentName(context, WidgetTaskActivity::class.java), 0).configChanges
        listOf(android.content.pm.ActivityInfo.CONFIG_ORIENTATION, android.content.pm.ActivityInfo.CONFIG_SCREEN_SIZE, android.content.pm.ActivityInfo.CONFIG_SMALLEST_SCREEN_SIZE, android.content.pm.ActivityInfo.CONFIG_UI_MODE).forEach { assertTrue(info and it != 0) }
    }
    @Test fun theTranslatedContextFollowsDarkModeAndTextSize() {
        val wrapped = de.luma.calendar.i18n.AppLocale.wrap(context); assertEquals("de", wrapped.resources.configuration.locales[0].language)
        fun night() = wrapped.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK
        RuntimeEnvironment.setQualifiers("+night"); try { assertEquals(android.content.res.Configuration.UI_MODE_NIGHT_YES, night()) } finally { RuntimeEnvironment.setQualifiers("+notnight") }
        assertEquals(android.content.res.Configuration.UI_MODE_NIGHT_NO, night())
        RuntimeEnvironment.setFontScale(1.5f); try { assertEquals(1.5f, wrapped.resources.configuration.fontScale, 0.01f) } finally { RuntimeEnvironment.setFontScale(1f) }
    }
    @Test fun manySubtasksStayWithinTheRowLimit() {
        val many = (1L..5L).map { id -> CalendarTask(id = id, title = "T$id", steps = (1..50).map { NoteItem("$it", "S$it") }) }
        val rows = frame(WidgetSettings(top = listOf(TASKS), left = emptyList()), tasks = many, expanded = (1L..5L).toSet()).apply(context, FrameLayout(context)).rows(TASKS)
        assertTrue(rows.size <= 5 + CalendarWidgets.MAX_LINES + 5); assertTrue(rows.any { it.findViewById<TextView?>(R.id.widget_step_text)?.text?.toString() == "Weiter in Gimbo Kalender" })
    }
    @Test fun tickingASubtaskKeepsTheRestAndIgnoresStaleTaps() = runBlocking {
        val db = CalendarDatabase.get(context); val id = db.tasks().insert(CalendarTask(title = "Schritte", steps = steps))
        assertTrue(CalendarWidgets.checkStep(context, id, "b", true, null)); assertEquals(listOf(true, true, false), db.tasks().find(id)!!.steps.map { it.checked })
        assertFalse(CalendarWidgets.checkStep(context, id, "b", true, null)); assertFalse(CalendarWidgets.checkStep(context, id, "weg", true, null)); assertFalse(CalendarWidgets.checkStep(context, 99_999, "b", true, null))
        db.tasks().delete(id); Unit
    }
    @Test fun theReceiverTicksASubtaskOfADatedTask() {
        val db = CalendarDatabase.get(context); val id = runBlocking { db.tasks().insert(CalendarTask(title = "Heute", due = today.toString(), steps = steps)) }
        val list = frame(WidgetSettings(top = listOf(TASKS), left = emptyList()), tasks = listOf(runBlocking { db.tasks().find(id)!! }), expanded = setOf(id)).views.apply(context, AppWidgetHostView(context)).lists().single()
        list.tap(2); Robolectric.buildActivity(WidgetTapActivity::class.java, next()).create(); WidgetClockReceiver().onReceive(context, Shadows.shadowOf(context as Application).broadcastIntents.last { it.action == CalendarWidgets.STEP })
        val until = System.currentTimeMillis() + 10_000
        while (System.currentTimeMillis() < until && runBlocking { db.tasks().find(id)!! }.steps.none { it.id == "b" && it.checked }) { Thread.sleep(20); Shadows.shadowOf(Looper.getMainLooper()).idle() }
        assertEquals(listOf(true, true, false), runBlocking { db.tasks().find(id)!! }.steps.map { it.checked }); runBlocking { db.tasks().delete(id) }; Unit
    }
    @Test fun aFullWidgetStaysWithinTheLimitInARealUpdate() = runBlocking {
        val db = CalendarDatabase.get(context); val long = "Eine ziemlich lange Zeile mit Text darin, damit es voll wird. ".repeat(4)
        val made = (1..30).map { db.tasks().insert(CalendarTask(title = long.take(200), due = today.toString(), steps = (1..20).map { NoteItem("$it", long.take(200)) })) }
        val notes = (1..30).map { db.notes().insert(CalendarNote(title = long.take(200), body = (long + "\n").repeat(20), position = it.toLong())) }
        val manager = AppWidgetManager.getInstance(context); val shadow = Shadows.shadowOf(manager); shadow.setAlwaysRecreateViewsDuringUpdate(true); val id = shadow.createWidget(MonthWidget::class.java, R.layout.calendar_widget); val store = WidgetSettingsStore(context)
        manager.updateAppWidgetOptions(id, android.os.Bundle().apply { putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 700); putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 900); putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 420); putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 800) })
        store.write(id, WidgetSettings(top = listOf(MONTH), left = listOf(TASKS), right = listOf(NOTES), titleLines = 3, noteSize = WidgetNoteSize.LARGE)); made.forEach { store.expand(id, it) }
        assertEquals(made.toSet(), store.expanded(id)); CalendarWidgets.update(context); val counts = shadow.getViewFor(id).lists().map { it.adapter.count }
        println("WIDGETUPDATE $counts"); assertEquals(2, counts.size); assertTrue("$counts", counts[0] in 30..60 && counts[1] == 15)
        made.forEach { db.tasks().delete(it) }; notes.forEach { db.notes().delete(it) }; store.remove(id)
    }
    @Test fun aTapFromTheLastRoundDoesNotTickTheNextOne() = runBlocking {
        val db = CalendarDatabase.get(context); val id = db.tasks().insert(CalendarTask(title = "Runde", due = today.toString(), anchor = today.toString(), repeat = Repeat.DAILY, steps = steps))
        val row = frame(WidgetSettings(top = listOf(TASKS), left = emptyList()), tasks = listOf(db.tasks().find(id)!!), expanded = setOf(id)).views.apply(context, AppWidgetHostView(context)).lists().single()
        row.tap(2); val tapped = next(); Robolectric.buildActivity(WidgetTapActivity::class.java, tapped).create()
        assertEquals(today.toString(), Shadows.shadowOf(context as Application).broadcastIntents.last { it.action == CalendarWidgets.STEP }.getStringExtra("due"))
        assertTrue(CalendarWidgets.completeTask(context, id, today.toString())); assertFalse(CalendarWidgets.checkStep(context, id, "b", true, today.toString()))
        assertTrue(db.tasks().find(id)!!.steps.none { it.checked }); db.tasks().delete(id); Unit
    }
    @Test fun aLongParagraphFillsALargeTile() {
        val note = CalendarNote(id = 1, title = "Lang", body = "Wort ".repeat(400).trim())
        fun text(size: WidgetNoteSize, columns: Int = 1) = view(WidgetSettings(top = listOf(NOTES), left = emptyList(), noteSize = size, noteColumns = columns), 380 to 420, listOf(note)).rows(NOTES).single().let { if (columns > 1) slots(it).flatten().single() else it }.findViewById<TextView>(R.id.widget_note_text).text.toString()
        for (columns in 1..2) assertTrue(text(WidgetNoteSize.LARGE, columns).length > 1500)
        assertTrue(text(WidgetNoteSize.MEDIUM).let { it.length in 200..500 && it.endsWith("…") })
    }
    @Test fun bothOrientationsTogetherFitTheTransferBuffer() {
        val long = "Eine ziemlich lange Zeile mit Text darin, damit es voll wird. ".repeat(4)
        val many = (1L..40L).map { id -> CalendarTask(id = id, title = long.take(200), due = today.toString(), steps = (1..20).map { NoteItem("$id-$it", long.take(200)) }) }
        val notes = (1L..40L).map { CalendarNote(id = it, title = long.take(200), body = (long + "\n").repeat(20), position = it) }
        val events = (1..60).map { Event(id = it.toLong(), title = long.take(120), start = today.plusDays(it % 20L).atTime(9, 0).toString(), end = today.plusDays(it % 20L).atTime(10, 0).toString(), location = "Raum") }
        for (columns in 1..3) {
            val options = WidgetSettings(top = listOf(MONTH), left = listOf(EVENTS), right = listOf(TASKS), side = listOf(NOTES), entries = 30, titleLines = 3, noteColumns = columns, noteSize = WidgetNoteSize.LARGE, buttons = WidgetButton.entries.toList())
            fun views(size: Pair<Int, Int>, thin: Int) = CalendarWidgets.render(context, 71, true, AppSettings(), events, UserCalendar.defaults(), emptyList(), many, false, options = options, size = size, shown = YearMonth.from(today), week = today, notes = notes, expanded = many.map { it.id }.toSet(), thin = thin).views
            val tried = mutableListOf<Int>(); val made = CalendarWidgets.fitted { thin -> tried += thin; android.widget.RemoteViews(views(900 to 420, thin), views(700 to 800, thin)) }
            println("WIDGETPAIR $columns $tried ${CalendarWidgets.bytes(made)}"); assertTrue(CalendarWidgets.bytes(made) <= CalendarWidgets.MAX_BYTES); assertTrue(tried.size in 2..4)
            made.apply(context, AppWidgetHostView(context)).lists().map { it.adapter.count }.let { counts -> println("WIDGETROWS $columns $counts"); assertTrue("$counts", counts.size >= 2 && counts.all { it > 0 } && counts.count { it >= 7 } >= 2) }
        }
    }
    @Test fun largeTextKeepsRoomForTheTaskTitle() {
        RuntimeEnvironment.setFontScale(2f)
        try {
            val task = CalendarTask(id = 1, title = "Geschenk besorgen", due = today.toString(), steps = (1..12).map { NoteItem("$it", "S$it") }); val density = context.resources.displayMetrics.density
            for (width in listOf(210, 300, 380)) {
                val row = frame(WidgetSettings(top = listOf(TASKS), left = emptyList()), width to 420, listOf(task)).apply(context, FrameLayout(context)).rows(TASKS).first()
                row.measure(View.MeasureSpec.makeMeasureSpec(((width - 24) * density).toInt(), View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED)
                val title = row.findViewById<View>(R.id.widget_event_title).measuredWidth / density; println("WIDGETTITLE $width $title"); assertTrue("$width: $title", title >= 80)
            }
        } finally { RuntimeEnvironment.setFontScale(1f) }
    }

    private fun note(id: Long, title: String, lines: Int = 0, size: NoteSize = NoteSize.MEDIUM) = CalendarNote(id = id, title = title, body = (1..lines).joinToString("\n") { "Zeile $it" }, size = size, position = id)
    private fun slots(row: View) = (1..3).map { column -> row.findViewById<ViewGroup>(context.resources.getIdentifier("widget_tiles_$column", "id", context.packageName)) }.filter { it.visibility == View.VISIBLE }
        .map { column -> (0 until column.childCount).map { column.getChildAt(it) }.filter { it.visibility == View.VISIBLE } }
    private fun title(slot: View) = slot.findViewById<TextView>(R.id.widget_note_title).text.toString()
    @Test fun notesStandInColumnsAndEveryTileOpensItsNote() {
        val notes = listOf(note(1, "A", 9), note(2, "B"), note(3, "C"), note(4, "D"), note(5, "E"))
        for (columns in 2..3) for (sdk in listOf(35, 29)) {
            val options = WidgetSettings(top = listOf(NOTES), left = emptyList(), noteColumns = columns, noteSize = WidgetNoteSize.LARGE)
            val row = frame(options, 380 to 420, notes = notes, sdk = sdk).apply(context, FrameLayout(context)).rows(NOTES).single()
            val shown = slots(row); assertEquals(columns, shown.size); assertEquals(setOf("A", "B", "C", "D", "E"), shown.flatten().map(::title).toSet()); assertEquals(5, shown.flatten().size)
            assertTrue(shown.first().size < 5 - shown.first().size)
        }
        val list = frame(WidgetSettings(top = listOf(NOTES), left = emptyList(), noteColumns = 2), 380 to 420, notes = notes).views.apply(context, AppWidgetHostView(context)).lists().single()
        list.tap(0, R.id.widget_tile_2_1); assertEquals(2L, next().getLongExtra("noteId", 0))
    }
    @Test fun wideNotesSpanAllColumnsAndSizesFollowTheApp() {
        val notes = listOf(note(1, "Klein", 6, NoteSize.SMALL), note(2, "Gross", 9, NoteSize.LARGE), note(3, "Breit", 6, NoteSize.WIDE), note(4, "Mittel", 6))
        val rows = view(WidgetSettings(top = listOf(NOTES), left = emptyList(), noteColumns = 2, noteSize = WidgetNoteSize.APP, noteLines = 3), 380 to 420, notes).rows(NOTES)
        assertEquals(3, rows.size); assertEquals("Breit", rows[1].findViewById<TextView>(R.id.widget_note_title).text.toString()); assertNull(rows[1].findViewById<View?>(R.id.widget_tiles))
        fun lines(view: View) = view.findViewById<TextView>(R.id.widget_note_text).let { if (it.visibility == View.GONE) 0 else it.text.lines().size }
        val first = slots(rows[0]).flatten().associateBy(::title); assertEquals(0, lines(first.getValue("Klein"))); assertEquals(9, lines(first.getValue("Gross"))); assertEquals(3, lines(rows[1])); assertEquals(3, lines(slots(rows[2]).flatten().single()))
        val small = view(WidgetSettings(top = listOf(NOTES), left = emptyList(), noteSize = WidgetNoteSize.SMALL), 380 to 420, notes).rows(NOTES); assertEquals(4, small.size); assertTrue(small.all { lines(it) == 0 })
        assertEquals(4, view(WidgetSettings(top = listOf(NOTES), left = emptyList(), noteColumns = 3), 150 to 420, notes).rows(NOTES).size)
    }
    @Test fun thirtyNotesFitWithoutLosingOne() {
        val notes = (1L..30L).map { note(it, "N$it", if (it == 1L) 14 else 0) }
        for (columns in 2..3) assertEquals((1..30).map { "N$it" }.toSet(), view(WidgetSettings(top = listOf(NOTES), left = emptyList(), noteColumns = columns, noteSize = WidgetNoteSize.LARGE), 380 to 420, notes).rows(NOTES).flatMap { slots(it).flatten() }.map(::title).also { assertEquals(30, it.size) }.toSet())
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = CalendarApplication::class, qualifiers = "de-rDE-w411dp-h891dp-xhdpi")
class WidgetWindowTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val today = LocalDate.now()
    private val db get() = CalendarDatabase.get(context)
    private fun wait(what: () -> Boolean) = compose.waitUntil(15_000) { Shadows.shadowOf(Looper.getMainLooper()).idle(); what() }
    private fun shown(tag: String) = compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun open(task: CalendarTask): Pair<Long, android.app.Activity> {
        val id = runBlocking { db.tasks().insert(task) }
        val activity = Robolectric.buildActivity(WidgetTaskActivity::class.java, Intent(context, WidgetTaskActivity::class.java).putExtra("task", id)).setup().get()
        wait { shown("widget-task-delete") }
        return id to activity
    }
    private fun find(id: Long) = runBlocking { db.tasks().find(id) }
    private fun keep(days: Int) { SettingsStore(context).let { it.write(it.read().copy(trashDays = days)) } }
    @After fun tidy() { keep(Trash.DAYS); runBlocking { db.tasks().all().forEach { db.tasks().delete(it.id) }; db.trash().clear() } }

    @Test fun deletingFromTheHomeScreenCanBeUndone() {
        val task = CalendarTask(title = "Geschenk", due = today.toString(), important = true, steps = listOf(NoteItem("a", "Idee", true)))
        val (id, _) = open(task); compose.onNodeWithTag("widget-task-delete").performClick()
        wait { find(id) == null && shown("widget-task-undo") }; compose.onNodeWithText("Aufgabe gelöscht").assertExists()
        compose.onNodeWithTag("widget-task-undo").performClick(); wait { find(id) != null }; assertEquals(task.copy(id = id), find(id))
    }
    @Test fun withoutATrashTheWindowAsksFirst() {
        keep(0); val (id, activity) = open(CalendarTask(title = "Weg"))
        compose.onNodeWithTag("widget-task-delete").performClick(); compose.waitForIdle(); assertNotNull(find(id))
        compose.onNodeWithTag("delete-confirm").performClick(); var undo = false; wait { undo = undo || shown("widget-task-undo"); find(id) == null && activity.isFinishing }; assertFalse(undo)
    }
    @Test fun postponeAndImportantWorkAndRepeatingTasksStay() {
        val (late, _) = open(CalendarTask(title = "Alt", due = today.minusDays(3).toString()))
        compose.onNodeWithTag("widget-task-later").performClick(); wait { find(late)?.due == today.plusDays(1).toString() }
        wait { shown("widget-task-undo") }; compose.onNodeWithTag("widget-task-undo").performClick(); wait { find(late)?.due == today.minusDays(3).toString() }
    }
    @Test fun importantTogglesAndRepeatingTasksCannotBePostponed() {
        val (id, _) = open(CalendarTask(title = "Serie", due = today.toString(), repeat = Repeat.DAILY)); assertFalse(shown("widget-task-later"))
        compose.onNodeWithTag("widget-task-important").performClick(); wait { find(id)?.important == true }
    }
    @Test fun editOpensExactlyThisTaskInTheApp() {
        val (id, activity) = open(CalendarTask(title = "Bearbeite mich"))
        compose.onNodeWithTag("widget-task-edit").performClick(); compose.waitForIdle()
        val started = Shadows.shadowOf(activity).nextStartedActivity; assertEquals(id, started.getLongExtra("taskId", 0)); assertEquals("tasks", started.getStringExtra("page")); assertTrue(activity.isFinishing)
        Robolectric.buildActivity(MainActivity::class.java, started).setup()
        wait { compose.onAllNodes(hasSetTextAction() and hasText("Bearbeite mich")).fetchSemanticsNodes().isNotEmpty() }
    }
    @Test fun buttonsAreChosenInTheSetup() {
        val id = 951; val store = WidgetSettingsStore(context)
        val controller = Robolectric.buildActivity(WidgetConfigurationActivity::class.java, Intent(context, WidgetConfigurationActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
        Shadows.shadowOf(AppWidgetManager.getInstance(controller.get())).addBoundWidget(id, AppWidgetProviderInfo().apply { provider = ComponentName(context, MonthWidget::class.java) })
        controller.setup(); wait { shown("widget-settings") }; compose.onNodeWithTag("widget-tab-2").performClick(); compose.waitForIdle()
        fun tap(tag: String) { compose.onNodeWithTag("widget-settings").performScrollToNode(hasAnyDescendant(hasTestTag(tag))); compose.onNodeWithTag(tag).performScrollTo().performClick(); compose.waitForIdle() }
        tap("button-add-NOTES"); tap("button-add-TODAY")
        assertEquals(listOf("Nach oben", "Nach unten"), compose.onNode(hasText("Heute") and SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions)).fetchSemanticsNode().config[SemanticsActions.CustomActions].map { it.label })
        tap("button-remove-NEW_EVENT")
        compose.onNodeWithTag("button-TODAY").assertExists(); compose.onNodeWithTag("button-add-NEW_EVENT").assertExists()
        wait { compose.onAllNodes(hasText("Speichern") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Speichern").performClick(); wait { store.read(id).buttons == listOf(WidgetButton.NOTES, WidgetButton.TODAY) }; store.remove(id)
    }
}

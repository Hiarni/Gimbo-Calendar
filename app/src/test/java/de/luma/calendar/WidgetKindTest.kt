package de.luma.calendar

import android.app.Application
import android.appwidget.AppWidgetManager
import android.content.*
import android.graphics.*
import android.os.Looper
import android.view.View
import android.widget.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ApplicationProvider
import de.luma.calendar.data.CalendarDatabase
import de.luma.calendar.model.*
import de.luma.calendar.widget.*
import de.luma.calendar.widget.WidgetPart.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "de-rDE-w411dp-h891dp-xhdpi")
class WidgetKindTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val today = LocalDate.now()
    private val list = CalendarNote(id = 5, title = "Einkauf", kind = NoteKind.CHECKLIST, items = listOf(NoteItem("a", "Brot", true), NoteItem("b", "Käse")), color = 0xFFFFE082, labels = listOf("Haus"))
    private val idea = CalendarNote(id = 6, title = "Ideen", body = "Garten", pinned = true)
    private val secret = CalendarNote(id = 7, title = "Tagebuch", body = "geheim", locked = true)

    private fun render(options: WidgetSettings, notes: List<CalendarNote> = listOf(list, idea, secret), tasks: List<CalendarTask> = emptyList(), size: Pair<Int, Int> = 320 to 400) =
        CalendarWidgets.render(context, 70, false, AppSettings(theme = ThemeMode.DARK), emptyList(), UserCalendar.defaults(), emptyList(), tasks, false, options = options, size = size, shown = YearMonth.from(today), week = today, notes = notes)
            .apply(context, FrameLayout(context))
    private fun lines(view: View) = view.rows(NOTES).mapNotNull { it.findViewById<TextView?>(R.id.widget_line_text)?.text?.toString() }
    private fun title(view: View) = view.findViewById<TextView>(R.id.widget_title).text.toString()

    @Test fun everyKindIsInTheManifestWithItsOwnNamePictureAndSetup() {
        val receivers = context.packageManager.queryBroadcastReceivers(Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE).setPackage(context.packageName), android.content.pm.PackageManager.GET_META_DATA).associateBy { it.activityInfo.name }
        assertEquals(WidgetKind.entries.map { it.provider.name }.toSet(), receivers.keys)
        assertEquals(WidgetKind.entries.size, receivers.values.map { it.loadLabel(context.packageManager).toString() }.toSet().size)
        WidgetKind.entries.forEach { kind ->
            val xml = context.resources.getXml(receivers.getValue(kind.provider.name).activityInfo.metaData.getInt(AppWidgetManager.META_DATA_APPWIDGET_PROVIDER))
            while (xml.next() != org.xmlpull.v1.XmlPullParser.START_TAG) Unit
            val space = "http://schemas.android.com/apk/res/android"
            assertEquals(kind.name, kind.preview, xml.getAttributeResourceValue(space, "previewImage", 0))
            assertTrue(kind.name, xml.getAttributeResourceValue(space, "description", 0) != 0)
            assertEquals(WidgetConfigurationActivity::class.java.name, xml.getAttributeValue(space, "configure"))
        }
    }

    @Test fun aFreshWidgetStartsWithTheContentOfItsKind() {
        val store = WidgetSettingsStore(context)
        fun parts(kind: WidgetKind) = CalendarWidgets.partsOf(store.read(900, kind.defaults), kind == WidgetKind.MONTH)
        assertEquals(listOf(NOTES), parts(WidgetKind.NOTES)); assertEquals(listOf(NOTES), parts(WidgetKind.NOTE)); assertEquals(listOf(TASKS), parts(WidgetKind.TASKS))
        assertEquals(setOf(WEEK, EVENTS), parts(WidgetKind.WEEK).toSet()); assertEquals(setOf(MONTH, EVENTS, TASKS), parts(WidgetKind.PLANNER).toSet())
        store.write(900, WidgetSettings(top = listOf(EVENTS), left = emptyList())); assertEquals(listOf(EVENTS), parts(WidgetKind.NOTES))
        WidgetKind.entries.forEach { store.write(901, it.defaults) }
    }

    @Test fun oldFiltersCarryOver() {
        context.getSharedPreferences("widget-settings", Context.MODE_PRIVATE).edit().putString("72", """{"taskDueOnly":true,"notesPinnedOnly":true}""").commit()
        WidgetSettingsStore(context).read(72).let { assertEquals(WidgetTasks.DUE, it.taskMode); assertEquals(WidgetNotes.PINNED, it.noteMode) }
    }

    @Test fun notesAndTasksCanBeNarrowedAndTheHeaderSaysHow() {
        val notes = WidgetKind.NOTES.defaults
        render(notes).let { assertEquals("Alle Notizen", title(it)); assertEquals(setOf("Einkauf", "Ideen", "Tagebuch"), it.titles(NOTES).toSet()) }
        render(notes.copy(noteMode = WidgetNotes.PINNED)).let { assertEquals("Angeheftete Notizen", title(it)); assertEquals(listOf("Ideen"), it.titles(NOTES)) }
        render(notes.copy(noteMode = WidgetNotes.LABEL, noteLabel = "haus")).let { assertEquals("haus", title(it)); assertEquals(listOf("Einkauf"), it.titles(NOTES)) }
        val tasks = listOf(CalendarTask(id = 1, title = "Heute", due = today.toString()), CalendarTask(id = 2, title = "Stern", important = true), CalendarTask(id = 3, title = "Später", due = today.plusDays(2).toString()))
        fun shown(mode: WidgetTasks) = render(WidgetKind.TASKS.defaults.copy(taskMode = mode), tasks = tasks).let { title(it) to it.titles(TASKS).toSet() }
        assertEquals("Aufgaben" to setOf("Heute", "Stern", "Später"), shown(WidgetTasks.ALL))
        assertEquals("Fällige Aufgaben" to setOf("Heute"), shown(WidgetTasks.DUE)); assertEquals("Wichtige Aufgaben" to setOf("Stern"), shown(WidgetTasks.IMPORTANT))
    }

    @Test fun oneNoteIsShownInFullInItsColour() {
        val one = WidgetKind.NOTE.defaults
        val view = render(one.copy(noteId = 5))
        assertEquals("Einkauf", title(view)); assertEquals(listOf("Brot", "Käse"), lines(view))
        assertEquals(PorterDuffColorFilter(0xFFFFE082.toInt(), PorterDuff.Mode.SRC_ATOP), view.findViewById<ImageView>(R.id.widget_surface).colorFilter)
        assertTrue(Color.luminance(view.rows(NOTES).last().findViewById<TextView>(R.id.widget_line_text).currentTextColor) < .3f)
        assertEquals(listOf("Garten"), lines(render(one.copy(noteId = 6))))
        render(one.copy(noteId = 7)).let { assertEquals("Tagebuch", title(it)); assertEquals(listOf("Gesperrt. Zum Öffnen antippen."), lines(it)) }
        listOf(0L, 99L).forEach { missing -> assertEquals(listOf("Notiz wählen"), render(one.copy(noteId = missing)).rows(NOTES).mapNotNull { it.findViewById<TextView?>(R.id.widget_event_title)?.text?.toString() }) }
        val long = list.copy(items = List(200) { NoteItem("$it", "Punkt $it") })
        lines(render(one.copy(noteId = 5), listOf(long))).let { assertEquals(61, it.size); assertEquals("Weiter in Gimbo Kalender", it.last()) }
    }

    @Test fun aNoteWithoutTitleIsShownCompletelyAndOnlyOnce() {
        val one = WidgetKind.NOTE.defaults.copy(noteId = 8)
        val text = "Ein langer Absatz ".repeat(12).trim()
        render(one, listOf(CalendarNote(id = 8, body = text))).let { assertEquals("Textnotiz", title(it)); assertEquals(listOf(text), lines(it)) }
        assertEquals(listOf(text), lines(render(one.copy(title = false), listOf(CalendarNote(id = 8, body = text)))))
        render(one, listOf(list.copy(id = 8, title = ""))).let { assertEquals("Checkliste", title(it)); assertEquals(listOf("Brot", "Käse"), lines(it)) }
    }

    @Test fun openItemsComeFirstWhenTheListIsCut() {
        val long = list.copy(items = List(80) { NoteItem("$it", "Punkt $it", it < 60) })
        assertEquals("Punkt 60", lines(render(WidgetKind.NOTE.defaults.copy(noteId = 5), listOf(long))).first())
    }

    @Test fun anArchivedNoteLeavesTheWidgetAndAChosenBackgroundWins() {
        val one = WidgetKind.NOTE.defaults.copy(noteId = 5)
        assertEquals(emptyList<String>(), lines(render(one, listOf(list.copy(archived = true)))))
        val dark = render(one.copy(palette = WidgetPalette.DARK)).findViewById<ImageView>(R.id.widget_surface).colorFilter
        assertNotEquals(PorterDuffColorFilter(0xFFFFE082.toInt(), PorterDuff.Mode.SRC_ATOP), dark)
    }

    @Test fun aTickInTheWidgetChangesExactlyThatItemOnce() = runBlocking {
        val db = CalendarDatabase.get(context); db.notes().all().forEach { db.notes().delete(it.id) }
        val id = db.notes().insert(list.copy(id = 0)); val locked = db.notes().insert(list.copy(id = 0, locked = true))
        fun checked(note: Long) = runBlocking { db.notes().find(note)!!.items.map { it.checked } }
        assertTrue(CalendarWidgets.checkItem(context, id, "b", true)); assertEquals(listOf(true, true), checked(id))
        assertFalse(CalendarWidgets.checkItem(context, id, "b", true)); assertEquals(listOf(true, true), checked(id))
        assertFalse(CalendarWidgets.checkItem(context, id, "weg", true)); assertFalse(CalendarWidgets.checkItem(context, 999, "b", true))
        assertFalse(CalendarWidgets.checkItem(context, locked, "b", true)); assertEquals(listOf(true, false), checked(locked))
        val archived = db.notes().insert(list.copy(id = 0, archived = true)); assertFalse(CalendarWidgets.checkItem(context, archived, "b", true))
        db.notes().all().forEach { db.notes().delete(it.id) }
    }

    @Test fun theBoxTicksAndTheTextOpensTheNote() {
        val options = WidgetKind.NOTE.defaults.copy(noteId = 5)
        val frame = CalendarWidgets.render(context, 70, false, AppSettings(), emptyList(), UserCalendar.defaults(), emptyList(), emptyList(), false, options = options, size = 320 to 400, shown = YearMonth.from(today), week = today, notes = listOf(this.list))
        val list = frame.views.apply(context, android.appwidget.AppWidgetHostView(context)).findViewById<ListView>(frame.lists.getValue(NOTES).view)
        list.measure(View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1200, View.MeasureSpec.EXACTLY)); list.layout(0, 0, 600, 1200)
        val row = (0 until list.childCount).map { list.getChildAt(it) }.first { it.findViewById<TextView?>(R.id.widget_line_text)?.text?.toString() == "Käse" }
        fun intent(id: Int): Intent { row.findViewById<View>(id).performClick(); return Shadows.shadowOf(context as Application).nextStartedActivity }
        intent(R.id.widget_line_check).let { assertEquals("b", it.getStringExtra("item")); assertTrue(it.getBooleanExtra("checked", false)) }
        intent(R.id.widget_line_text).let { assertEquals(5L, it.getLongExtra("noteId", 0)); assertEquals("notes", it.getStringExtra("page")); assertFalse(it.hasExtra("item")) }
    }

    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test fun aLongItemIsShownInFullAndAShortOneIsEasyToHit() {
        val long = "Sehr langer Punkt mit vielen Wörtern ".repeat(8).trim()
        val rows = render(WidgetKind.NOTE.defaults.copy(noteId = 5), listOf(list.copy(items = listOf(NoteItem("a", long), NoteItem("b", "Ei"))))).rows(NOTES)
        fun text(value: String): TextView {
            val row = rows.first { it.findViewById<TextView?>(R.id.widget_line_text)?.text?.toString() == value }
            row.measure(View.MeasureSpec.makeMeasureSpec(500, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)); row.layout(0, 0, row.measuredWidth, row.measuredHeight)
            return row.findViewById(R.id.widget_line_text)
        }
        text(long).let { assertTrue(it.lineCount > 2); assertTrue(it.height >= it.layout.height + it.paddingTop + it.paddingBottom) }
        assertTrue(text("Ei").height >= (40 * context.resources.displayMetrics.density).toInt())
    }

    @Test fun everyWidgetOpensItsOwnSetup() {
        val setups = listOf(12, 13).map { id ->
            Robolectric.buildActivity(WidgetTapActivity::class.java, Intent(context, WidgetTapActivity::class.java).putExtra("configure", id)).create()
            Shadows.shadowOf(context as Application).nextStartedActivity
        }
        assertFalse(setups[0].filterEquals(setups[1]))
        assertTrue(setups.all { it.flags and Intent.FLAG_ACTIVITY_NEW_DOCUMENT != 0 && it.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0 && it.flags and Intent.FLAG_ACTIVITY_MULTIPLE_TASK == 0 })
    }

    @Test fun tapsReachTheTickTheSetupAndANewTask() {
        val app = context as Application
        Robolectric.buildActivity(WidgetTapActivity::class.java, Intent(context, WidgetTapActivity::class.java).putExtra("itemNote", 5L).putExtra("item", "b").putExtra("checked", true)).create()
        val sent = Shadows.shadowOf(app).broadcastIntents.last { it.action == CalendarWidgets.ITEM }
        assertEquals(5L, sent.getLongExtra("itemNote", 0)); assertEquals("b", sent.getStringExtra("item")); assertTrue(sent.getBooleanExtra("checked", false))
        Robolectric.buildActivity(WidgetTapActivity::class.java, Intent(context, WidgetTapActivity::class.java).putExtra("configure", 12)).create()
        val setup = Shadows.shadowOf(app).nextStartedActivity
        assertEquals(WidgetConfigurationActivity::class.java.name, setup.component!!.className); assertEquals(12, setup.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0))
        render(WidgetKind.TASKS.defaults).findViewById<View>(R.id.widget_button).performClick()
        val add = Shadows.shadowOf(app).nextStartedActivity
        assertEquals("tasks", add.getStringExtra("page")); assertTrue(add.getBooleanExtra("newTask", false)); assertFalse(add.getBooleanExtra("add", false))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = CalendarApplication::class, qualifiers = "de-rDE-w411dp-h891dp-xhdpi")
class WidgetNoteSetupTest {
    @get:Rule val compose = createEmptyComposeRule()
    @Test fun theNoteIsChosenInTheSetup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = CalendarDatabase.get(context)
        val id = runBlocking { db.notes().all().forEach { db.notes().delete(it.id) }; db.notes().insert(CalendarNote(title = "Packliste", body = "Zelt")) }
        val controller = Robolectric.buildActivity(WidgetConfigurationActivity::class.java, Intent(context, WidgetConfigurationActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 950))
        Shadows.shadowOf(AppWidgetManager.getInstance(controller.get())).addBoundWidget(950, android.appwidget.AppWidgetProviderInfo().apply { provider = ComponentName(context, NoteWidget::class.java) })
        controller.setup()
        compose.waitUntil(15_000) { Shadows.shadowOf(Looper.getMainLooper()).idle(); compose.onAllNodesWithTag("widget-settings").fetchSemanticsNodes().isNotEmpty() }
        compose.waitUntil(15_000) { Shadows.shadowOf(Looper.getMainLooper()).idle(); runCatching { compose.onNodeWithTag("widget-settings").performScrollToNode(hasTestTag("widget-notes")) }.isSuccess && compose.onAllNodesWithText("Packliste").fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodesWithText("Packliste").onFirst().performScrollTo().performClick(); compose.waitForIdle()
        compose.onNodeWithText("Speichern").performClick(); compose.waitForIdle()
        compose.waitUntil(15_000) { Shadows.shadowOf(Looper.getMainLooper()).idle(); WidgetSettingsStore(context).read(950).noteId == id }
        assertEquals(WidgetNotes.ONE, WidgetSettingsStore(context).read(950).noteMode)
        runBlocking { db.notes().delete(id) }
    }
}

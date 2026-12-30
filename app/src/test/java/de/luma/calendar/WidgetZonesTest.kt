package de.luma.calendar

import android.app.Application
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import androidx.test.core.app.ApplicationProvider
import de.luma.calendar.data.CalendarDatabase
import de.luma.calendar.model.*
import de.luma.calendar.ui.gimboPalette
import de.luma.calendar.widget.*
import de.luma.calendar.widget.WidgetPart.*
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*
import java.time.LocalDate
import java.time.YearMonth

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = CalendarApplication::class, qualifiers = "de-rDE")
class WidgetZonesTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val today = LocalDate.now()
    private val notes = listOf(CalendarNote(id = 1, title = "Gelb", body = "eins\nzwei\ndrei\nvier", color = 0xFFFFD66A, position = 2), CalendarNote(id = 2, title = "Blau", color = 0xFF1E3A8A, position = 1), CalendarNote(id = 3, body = "Ohne Titel\nRest", color = 0xFFE05A5A, pinned = true, position = 9))
    private fun frame(options: WidgetSettings, size: Pair<Int, Int>, events: List<Event> = emptyList(), tasks: List<CalendarTask> = emptyList(), notes: List<CalendarNote> = this.notes, sdk: Int = 35) =
        CalendarWidgets.render(context, 60, true, AppSettings(theme = ThemeMode.DARK), events, UserCalendar.defaults(), emptyList(), tasks, false, options = options, size = size, shown = YearMonth.from(today), week = today, notes = notes, sdk = sdk)
    private fun events(count: Int) = (1..count).map { Event(id = it.toLong(), title = "Termin $it", start = today.plusDays(it.toLong()).atTime(9, 0).toString(), end = today.plusDays(it.toLong()).atTime(10, 0).toString(), calendarId = 1) }

    @Test fun secondColumnSitsBesideTheLowerPartAndTheSideCanFillTheHeight() {
        val below = WidgetSettings(top = listOf(MONTH), left = listOf(EVENTS), right = listOf(TASKS), ratio = 50)
        assertEquals(WidgetZones(listOf(MONTH), listOf(EVENTS), listOf(TASKS)), CalendarWidgets.zones(below, true, 340, 460))
        val view = frame(below, 340 to 460, events(3)).apply(context, FrameLayout(context))
        assertNotNull(view.findViewById<View>(R.id.widget_box_m1).findViewById<View>(R.id.widget_days))
        assertEquals(listOf(EVENTS), view.findViewById<View>(R.id.widget_left).lists().map { it.tag }); assertEquals(listOf(TASKS), view.findViewById<View>(R.id.widget_right).lists().map { it.tag })
        val side = WidgetSettings(top = listOf(MONTH, EVENTS), left = emptyList(), side = listOf(TASKS, NOTES), sideRatio = 40)
        assertEquals(listOf(TASKS, NOTES), CalendarWidgets.zones(side, true, 640, 440).side)
        assertEquals(WidgetZones(listOf(MONTH), listOf(EVENTS), listOf(TASKS, NOTES)), CalendarWidgets.zones(side, true, 340, 460))
        val all = WidgetSettings(top = listOf(MONTH), left = listOf(EVENTS), right = listOf(TASKS), side = listOf(NOTES), sideRatio = 30)
        assertEquals(3, frame(all, 700 to 480, events(2)).apply(context, FrameLayout(context)).lists().size)
        val old = WidgetSettings(left = listOf(MONTH, EVENTS), right = listOf(TASKS, NOTES), ratio = 60)
        assertEquals(listOf(MONTH, EVENTS), CalendarWidgets.zones(old, true, 640, 420).left)
        assertEquals(WidgetZones(listOf(MONTH), listOf(EVENTS), listOf(TASKS, NOTES)), CalendarWidgets.zones(old, true, 340, 460))
    }
    @Test fun theLastDayOfTheWeekKeepsANightStartedAfterMidnight() {
        val sunday = today.with(java.time.temporal.TemporalAdjusters.nextOrSame(java.time.DayOfWeek.SUNDAY))
        val plan = ShiftPlan(1, "Werk", listOf(ShiftType("N", "Nacht", "N", 0xFF6A6FD8, "22:00", "06:00")), listOf("N"), sunday.toString(), end = sunday.toString()).checked().withRecord(sunday, ShiftRecord("00:30", "06:00"))
        val events = ShiftEngine.events(listOf(plan), sunday, sunday.plusDays(1)); assertEquals(sunday.plusDays(1).toString(), events.single().start.take(10))
        fun texts(view: View): List<String> = if (view is ViewGroup) (0 until view.childCount).flatMap { texts(view.getChildAt(it)) } else listOfNotNull((view as? TextView)?.text?.toString())
        val shown = texts(frame(WidgetSettings(top = listOf(WEEK), left = emptyList()), 640 to 420, events).apply(context, FrameLayout(context)).findViewById(R.id.widget_days))
        assertEquals(shown.toString(), 1, shown.count { it.contains("Nacht") })
    }
    @Test fun everyArrangementKeepsItsPartsAtEverySize() {
        val parts = listOf(MONTH, EVENTS, TASKS, NOTES)
        for (code in 0 until 256) {
            val places = parts.mapIndexed { index, part -> part to (code shr index * 2 and 3) }
            fun of(zone: Int) = places.filter { it.second == zone }.map { it.first }
            val options = WidgetSettings(top = of(0), left = of(1), right = of(2), side = of(3)).checked()
            for (width in listOf(0, 160, 250, 340, 420, 640, 900)) assertEquals("$options $width", parts.toSet(), CalendarWidgets.zones(options, true, width, 460).all.also { assertEquals(4, it.size) }.toSet())
            if (code % 8 == 0) for (size in listOf(160 to 220, 340 to 460, 640 to 420, 900 to 900)) frame(options, size, events(3)).apply(context, FrameLayout(context))
        }
    }
    @Test fun settingsKeepZonesColoursAndLiftTheOldLimit() {
        val store = WidgetSettingsStore(context)
        val value = WidgetSettings(top = listOf(WEEK), left = listOf(EVENTS), right = listOf(NOTES), side = listOf(TASKS), sideRatio = 30, noteLines = 6, entries = 12, inks = TextInks(mapOf(TextArea.ENTRIES to 0xFF112233), false))
        store.write(90, value); assertEquals(value, store.read(90))
        context.getSharedPreferences("widget-settings", 0).edit().putString("91", """{"entries":5,"left":["MONTH","EVENTS"],"right":["EVENTS","TASKS"]}""").commit()
        store.read(91).let { assertEquals(30, it.entries); assertEquals(listOf(TASKS), it.right); assertEquals(listOf(MONTH, EVENTS), it.left) }
        assertTrue(runCatching { store.write(92, WidgetSettings(top = listOf(MONTH), left = listOf(MONTH))) }.isFailure)
        store.remove(90); store.remove(91)
    }
    @Test fun noteWidgetShowsColouredCardsInTheOrderOfTheApp() {
        val view = frame(WidgetSettings(left = listOf(NOTES)), 340 to 400).apply(context, FrameLayout(context))
        assertEquals("Alle Notizen", view.findViewById<TextView>(R.id.widget_title).text.toString())
        assertEquals("Neue Notiz", view.findViewById<View>(R.id.widget_button).contentDescription.toString())
        assertEquals(listOf("Ohne Titel", "Blau", "Gelb"), view.titles(NOTES))
        val rows = view.rows(NOTES)
        assertEquals("eins\nzwei\ndrei", rows[2].findViewById<TextView>(R.id.widget_note_text).text.toString())
        assertEquals(View.GONE, rows[1].findViewById<View>(R.id.widget_note_text).visibility)
        assertEquals(android.graphics.Color.WHITE, rows[1].findViewById<TextView>(R.id.widget_note_title).currentTextColor); assertEquals(android.graphics.Color.BLACK, rows[2].findViewById<TextView>(R.id.widget_note_title).currentTextColor)
        view.findViewById<View>(R.id.widget_button).performClick()
        assertTrue(Shadows.shadowOf(context as Application).nextStartedActivity.getBooleanExtra("note", false))
        view.findViewById<View>(R.id.widget_title).performClick()
        assertEquals("notes", Shadows.shadowOf(context).nextStartedActivity.getStringExtra("page"))
    }
    @Test fun tappingARowOpensExactlyThatEntry() {
        val host = AppWidgetHostView(context)
        val view = frame(WidgetSettings(left = listOf(NOTES)), 340 to 400).views.apply(context, host)
        val list = view.lists().single(); assertEquals(3, list.adapter.count); list.tap(1)
        val application = Shadows.shadowOf(context as Application); val tapped = application.nextStartedActivity
        assertEquals(WidgetTapActivity::class.java.name, tapped.component?.className)
        Robolectric.buildActivity(WidgetTapActivity::class.java, tapped).create()
        application.nextStartedActivity.let { assertEquals(MainActivity::class.java.name, it.component?.className); assertEquals(2L, it.getLongExtra("noteId", 0)) }
    }
    @Test fun entryTextIsReadableOnEveryColourAndOwnColoursWin() {
        val zone = events(1).single().let { it.copy(start = today.withDayOfMonth(15).atTime(9, 0).toString(), end = today.withDayOfMonth(15).atTime(10, 0).toString(), title = "Farbe") }
        fun chip(options: WidgetSettings, color: Long): Int {
            val view = CalendarWidgets.render(context, 61, true, AppSettings(theme = ThemeMode.LIGHT), listOf(zone.copy(categoryId = 9)), UserCalendar.defaults(), emptyList(), emptyList(), false, listOf(EventCategory(id = 9, name = "x", color = color)), options, 360 to 700, YearMonth.from(today), today).apply(context, FrameLayout(context))
            fun find(v: View): TextView? = if (v.id == R.id.widget_chip_text && (v as TextView).text.toString() == "Farbe") v else (v as? android.view.ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }
            return find(view)!!.currentTextColor
        }
        gimboPalette.forEach { color -> assertTrue("%08X".format(color), ColorUtils.calculateContrast(chip(WidgetSettings(left = listOf(MONTH)), color), color.toInt()) >= 4.5) }
        val own = WidgetSettings(left = listOf(MONTH), inks = TextInks(mapOf(TextArea.ENTRIES to 0xFFFFFFFF), readable = false))
        assertEquals(android.graphics.Color.WHITE, chip(own, 0xFFFFD66A)); assertTrue(ColorUtils.calculateContrast(chip(own.copy(inks = own.inks.copy(readable = true)), 0xFFFFD66A), 0xFFFFD66A.toInt()) >= 4.5)
        val lists = frame(WidgetSettings(left = listOf(EVENTS), inks = TextInks(mapOf(TextArea.LISTS to 0xFFFFD66A, TextArea.HEADER to 0xFF80FF80))), 340 to 300, events(1)).apply(context, FrameLayout(context))
        assertEquals(0xFFFFD66A.toInt(), lists.rows(EVENTS).first().findViewById<TextView>(R.id.widget_event_title).currentTextColor); assertEquals(0xFF80FF80.toInt(), lists.findViewById<TextView>(R.id.widget_title).currentTextColor)
    }
    @GraphicsMode(GraphicsMode.Mode.NATIVE) @Test fun fullListsStaySmall() {
        (context as CalendarApplication).scope.cancel()
        runBlocking { de.luma.calendar.integrations.AttachmentStore(context).locked { } }
        val folder = java.io.File(context.filesDir, "attachments").apply { mkdirs() }
        val noise = java.util.Random(1)
        val images = (1..8).map { val id = java.util.UUID.randomUUID().toString()
            val bitmap = android.graphics.Bitmap.createBitmap(IntArray(300 * 200) { noise.nextInt() or 0xFF000000.toInt() }, 300, 200, android.graphics.Bitmap.Config.ARGB_8888)
            java.io.File(folder, id).outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }; NoteImage(id, "image/png", 1, 300, 200) }
        val many = (1..60).map { CalendarNote(id = it.toLong(), title = "Titel ".repeat(30), body = "Zeile mit etwas Text darin ".repeat(100), color = 0xFFFFD66A, images = listOfNotNull(images.getOrNull(it - 1)), locked = it == 1, position = it.toLong(), updatedAt = 1000L - it, createdAt = 1) }
        val shown = frame(WidgetSettings(left = listOf(NOTES)), 340 to 400, notes = many).apply(context, FrameLayout(context)).rows(NOTES)
        assertEquals(listOf(View.GONE, View.VISIBLE, View.VISIBLE, View.VISIBLE, View.VISIBLE, View.VISIBLE, View.VISIBLE, View.GONE), shown.take(8).map { it.findViewById<View>(R.id.widget_note_image).visibility })
        assertEquals("", shown[0].findViewById<TextView>(R.id.widget_note_text).text.toString())
        val tasks = (1..60).map { CalendarTask(id = it.toLong(), title = "Aufgabe ".repeat(20)) }
        val parcel = android.os.Parcel.obtain()
        frame(WidgetSettings(top = listOf(MONTH), left = listOf(EVENTS), right = listOf(TASKS), side = listOf(NOTES), noteLines = 8), 700 to 600, events(80), tasks, many.map { it.copy(images = emptyList()) }).views.writeToParcel(parcel, 0)
        val size = parcel.dataSize(); parcel.recycle()
        println("WIDGETSIZE $size"); assertTrue("$size", size < 240_000)
        val side = CalendarWidgets.NOTE_PICTURE_SIDE; assertTrue("larger bitmaps leave the binder buffer", side * side * 2 > 16 * 1024); assertTrue(CalendarWidgets.NOTE_PICTURES <= 6)
    }
    @Config(sdk = [29]) @Test fun olderAndroidAlsoSwitchesTheLayoutWhenTurned() {
        fun views(size: Pair<Int, Int>) = CalendarWidgets.render(context, 62, false, AppSettings(), emptyList(), UserCalendar.defaults(), emptyList(), emptyList(), false, options = WidgetSettings(), size = size).views
        val both = android.widget.RemoteViews(views(520 to 60), views(300 to 410))
        fun header() = both.apply(context, AppWidgetHostView(context)).findViewById<View>(R.id.widget_header).visibility
        assertEquals(View.VISIBLE, header())
        RuntimeEnvironment.setQualifiers("+land")
        try { assertEquals(View.GONE, header()) } finally { RuntimeEnvironment.setQualifiers("+port") }
    }
    @Config(sdk = [29]) @Test fun olderAndroidGetsItsRowsFromTheService() = runBlocking {
        val db = CalendarDatabase.get(context); db.notes().all().forEach { db.notes().delete(it.id) }
        (1..12).forEach { db.notes().insert(CalendarNote(title = "Notiz $it", position = it.toLong())) }
        val id = Shadows.shadowOf(AppWidgetManager.getInstance(context)).createWidget(AgendaWidget::class.java, R.layout.calendar_widget)
        WidgetSettingsStore(context).write(id, WidgetSettings(left = listOf(NOTES)))
        CalendarWidgets.discard(intArrayOf(id)); CalendarWidgets.update(context)
        val size = CalendarWidgets.size(AppWidgetManager.getInstance(context).getAppWidgetOptions(id), false, false)
        val key = "$id/${R.id.widget_list_m1}/${size.first}/${size.second}"
        fun rows(): Int = WidgetRows.Factory(context, key).let { it.onCreate(); it.onDataSetChanged(); assertNull(it.getViewAt(99)); if (it.count > 0) it.getViewAt(0)!!.apply(context, FrameLayout(context)); it.count }
        assertEquals(12, rows())
        WidgetRows.forget(id); assertEquals(12, rows())
        db.notes().all().forEach { db.notes().delete(it.id) }
    }
    @Config(sdk = [29]) @Test fun thePreviewDoesNotTouchTheRowsOfTheRealWidget() {
        val options = WidgetSettings(left = listOf(NOTES)); val size = 400 to 500
        val list = frame(options, size, sdk = 29).lists.getValue(NOTES)
        fun rows() = WidgetRows.Factory(context, "60/${list.view}/400/500").let { it.onDataSetChanged(); it.count }
        assertEquals(3, rows())
        CalendarWidgets.render(context, 60, true, AppSettings(), emptyList(), UserCalendar.defaults(), emptyList(), emptyList(), false, options = options, size = size, notes = notes.take(1), preview = true)
        assertEquals(3, rows())
    }
    @Test fun importantTasksComeFirstWithinADay() {
        val tasks = listOf("Normal" to false, "Wichtig" to true).mapIndexed { i, (title, star) -> CalendarTask(id = i + 1L, title = title, due = today.toString(), important = star) }
        assertEquals(listOf("Wichtig", "Normal"), CalendarWidgets.listTasks(tasks, true, today, today.plusDays(1)).map { it.title })
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "de-rDE-w411dp-h891dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WidgetBoardTest {
    @get:Rule val compose = createComposeRule()
    @Test fun partsAreDraggedAndTappedIntoAnyArea() {
        var zones by mutableStateOf(WidgetZones(listOf(MONTH, EVENTS)))
        compose.setContent { MaterialTheme { WidgetBoard(zones) { zones = it } } }
        val from = compose.onNodeWithTag("part-drag-EVENTS", useUnmergedTree = true); val target = compose.onNodeWithTag("zone-RIGHT")
        val distance = target.fetchSemanticsNode().boundsInRoot.bottom - from.fetchSemanticsNode().boundsInRoot.center.y
        from.performTouchInput { down(center) }
        repeat(20) { from.performTouchInput { moveBy(androidx.compose.ui.geometry.Offset(0f, distance / 20)) }; compose.waitForIdle() }
        from.performTouchInput { up() }; compose.waitForIdle()
        assertEquals(WidgetZones(listOf(MONTH), right = listOf(EVENTS)), zones)
        compose.onNodeWithTag("part-NOTES").performClick(); compose.onNodeWithTag("part-NOTES-LEFT").performClick(); compose.waitForIdle()
        assertEquals(WidgetZones(listOf(MONTH), listOf(NOTES), listOf(EVENTS)), zones)
        compose.onNodeWithTag("part-WEEK").performClick(); compose.onNodeWithTag("part-WEEK-SIDE").performClick(); compose.waitForIdle()
        assertEquals(WidgetZones(emptyList(), listOf(NOTES), listOf(EVENTS), listOf(WEEK)), zones)
    }
    @Test fun draggingToTheEdgeScrollsToHiddenAreas() {
        var zones by mutableStateOf(WidgetZones(listOf(MONTH, EVENTS)))
        compose.setContent { MaterialTheme {
            val list = androidx.compose.foundation.lazy.rememberLazyListState()
            androidx.compose.foundation.lazy.LazyColumn(androidx.compose.ui.Modifier.height(260.dp).testTag("list"), list) { item { WidgetBoard(zones, list::scrollBy) { zones = it } } }
        } }
        val from = compose.onNodeWithTag("part-drag-MONTH", useUnmergedTree = true)
        val list = compose.onNodeWithTag("list")
        val start = from.fetchSemanticsNode().boundsInRoot.center
        val bottom = list.fetchSemanticsNode().boundsInRoot.bottom - 5f
        list.performTouchInput { down(start) }
        repeat(12) { step -> list.performTouchInput { moveTo(androidx.compose.ui.geometry.Offset(start.x, start.y + (bottom - start.y) * (step + 1) / 12)) }; compose.waitForIdle() }
        compose.mainClock.advanceTimeBy(3000); compose.waitForIdle()
        list.performTouchInput { up() }; compose.waitForIdle()
        assertEquals(WidgetZones(listOf(EVENTS)), zones)
    }
    @Test fun screenReadersFindTheMovesOnTheFocusedRow() {
        var zones by mutableStateOf(WidgetZones(listOf(MONTH, EVENTS)))
        compose.setContent { MaterialTheme { WidgetBoard(zones) { zones = it } } }
        val moves = SemanticsMatcher("moves") { node -> node.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.CustomActions).orEmpty().map { it.label }.containsAll(listOf("Nach oben", "Nach unten")) }
        val row = compose.onNode(moves and hasClickAction() and hasText("Termine")).fetchSemanticsNode()
        compose.runOnIdle { row.config[androidx.compose.ui.semantics.SemanticsActions.CustomActions].first { it.label == "Nach oben" }.action() }
        compose.waitForIdle()
        assertEquals(listOf(EVENTS, MONTH), zones.top)
    }
    @Test fun theLastPartCannotBeHidden() {
        assertNull(WidgetBoard.place(WidgetZones(listOf(NOTES)), NOTES, WidgetZone.OFF))
        assertEquals(WidgetZones(listOf(NOTES)), WidgetBoard.place(WidgetZones(listOf(NOTES), listOf(TASKS)), TASKS, WidgetZone.OFF))
    }
}

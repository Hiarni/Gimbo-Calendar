package de.luma.calendar

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.os.Looper
import android.view.View
import android.widget.FrameLayout
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ApplicationProvider
import de.luma.calendar.data.CalendarDatabase
import de.luma.calendar.i18n.text
import de.luma.calendar.model.*
import de.luma.calendar.widget.*
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate
import java.time.YearMonth

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = CalendarApplication::class, qualifiers = "de-rDE-w411dp-h891dp-night-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StoreScreenshotsWidgetsGerman : StoreScreenshotsWidgets(false)

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = CalendarApplication::class, qualifiers = "en-rGB-w411dp-h891dp-night-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StoreScreenshotsWidgetsEnglish : StoreScreenshotsWidgets(true)

abstract class StoreScreenshotsWidgets(private val english: Boolean) {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val output = File(System.getProperty("screenshots.dir") ?: "build/screenshots", if (english) "en" else "de")
    private val density = context.resources.displayMetrics.density
    private val today = LocalDate.now()
    private val first = today.withDayOfMonth(1)
    private fun s(german: String, english: String) = if (this.english) english else german
    private fun px(dp: Int) = (dp * density).toInt()
    private fun save(bitmap: Bitmap, name: String) { output.mkdirs(); File(output, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    private fun wallpaper(canvas: Canvas, width: Int, height: Int) = canvas.drawPaint(Paint().apply { shader = LinearGradient(0f, 0f, width.toFloat(), height.toFloat(), intArrayOf(0xFF3B2A63.toInt(), 0xFF1C4A5C.toInt(), 0xFF6B3A1E.toInt()), null, Shader.TileMode.CLAMP) })

    private val calendars = listOf(0xFF7AA2FF, 0xFFEBD3AE, 0xFFD9A3BC, 0xFFA5D6BE).mapIndexed { index, color -> UserCalendar.defaults().first().copy(id = index + 1L, name = "K$index", color = color) }
    private fun day(id: Long, title: String, day: Int, days: Long, calendar: Long, category: Category = Category.PERSONAL) =
        Event(id = id, title = title, start = first.withDayOfMonth(day).atStartOfDay().toString(), end = first.withDayOfMonth(day).plusDays(days).atStartOfDay().toString(), allDay = true, category = category, calendarId = calendar)
    private val events = listOf(
        day(1, s("Miete", "Rent"), 1, 1, 2), day(2, s("Physiotherapie", "Physiotherapy"), 3, 1, 1), day(3, s("Fortbildung Projektleitung", "Project management course"), 7, 3, 1), day(4, s("Geburtstag Alex", "Alex's birthday"), 11, 1, 3, Category.BIRTHDAY),
        day(5, s("Urlaub am Meer", "Seaside holiday"), 14, 6, 4), day(6, s("Zahnarzt", "Dentist"), 14, 1, 1), day(7, s("Elternabend", "Parents' evening"), 22, 1, 3), day(8, s("Besuch aus Hamburg", "Friends visiting"), 24, 4, 2), day(9, s("Kino", "Cinema"), 5, 1, 3),
    )
    private val tasks = listOf(
        CalendarTask(id = 1, title = s("Paket abholen", "Pick up parcel"), due = today.toString()),
        CalendarTask(id = 2, title = s("Geschenk besorgen", "Buy a present"), due = today.plusDays(6).toString(), steps = listOf(NoteItem("a", s("Idee notieren", "Note an idea"), true), NoteItem("b", s("Bestellen", "Order it")), NoteItem("c", s("Einpacken", "Wrap it")))),
        CalendarTask(id = 3, title = s("Pflanzen gießen", "Water the plants"), due = today.plusDays(1).toString()),
    )
    @Test fun home() {
        val plan = ShiftPresets.plan(1, ShiftPresets.models.first(), first.plusDays(3), { context.text(it) }, "Team A")
        val glass = WidgetSettings(left = emptyList(), opacity = 62, background = 0xFF000000, ink = WidgetInk.LIGHT)
        val month = glass.copy(top = listOf(WidgetPart.MONTH), titles = WidgetTitles.TWO, shiftStyle = WidgetShiftStyle.CODE)
        val lists = glass.copy(top = listOf(WidgetPart.TASKS))
        val width = px(411); val height = px(891); val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888); val canvas = Canvas(bitmap)
        wallpaper(canvas, width, height)
        var top = px(28)
        for ((options, size) in listOf(month to (387 to 500), lists to (387 to 326))) {
            val view = CalendarWidgets.render(context, 80, true, AppSettings(theme = ThemeMode.DARK), events, calendars, emptyList(), tasks, false, options = options, size = size, shown = YearMonth.from(today), week = today, plans = listOf(plan), expanded = setOf(2L)).apply(context, FrameLayout(context))
            view.measure(View.MeasureSpec.makeMeasureSpec(px(size.first), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(px(size.second), View.MeasureSpec.EXACTLY)); view.layout(0, 0, px(size.first), px(size.second))
            canvas.save(); canvas.translate(px(12).toFloat(), top.toFloat()); view.draw(canvas); canvas.restore(); top += px(size.second + 16)
        }
        save(bitmap, "15-widgets")
    }

    private fun idle() = repeat(6) { Shadows.shadowOf(Looper.getMainLooper()).idle(); compose.waitForIdle(); Thread.sleep(80) }
    private fun await(tag: String) = compose.waitUntil(15_000) { Shadows.shadowOf(Looper.getMainLooper()).idle(); compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
    private fun shot(activity: Activity, name: String) {
        idle(); val view = activity.window.decorView; val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888); val canvas = Canvas(bitmap)
        wallpaper(canvas, view.width, view.height); view.draw(canvas); save(bitmap, name)
    }

    @Test fun setup() {
        WidgetSettingsStore(context).write(900, WidgetSettings(top = listOf(WidgetPart.MONTH), left = listOf(WidgetPart.EVENTS), right = listOf(WidgetPart.TASKS)))
        val controller = Robolectric.buildActivity(WidgetConfigurationActivity::class.java, Intent(context, WidgetConfigurationActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 900))
        Shadows.shadowOf(AppWidgetManager.getInstance(controller.get())).addBoundWidget(900, AppWidgetProviderInfo().apply { provider = ComponentName(context, MonthWidget::class.java) })
        controller.setup(); await("widget-tab-1"); shot(controller.get(), "16-widget-setup")
    }

    @Test fun task() {
        val id = runBlocking { CalendarDatabase.get(context).tasks().insert(tasks[1].copy(id = 0)) }
        val activity = Robolectric.buildActivity(WidgetTaskActivity::class.java, Intent(context, WidgetTaskActivity::class.java).putExtra("task", id)).setup().get()
        await("widget-task-delete"); shot(activity, "17-widget-task")
    }
}

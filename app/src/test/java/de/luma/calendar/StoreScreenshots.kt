package de.luma.calendar

import androidx.activity.compose.setContent
import android.graphics.Bitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import de.luma.calendar.data.CalendarDatabase
import de.luma.calendar.model.*
import de.luma.calendar.i18n.text
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.TemporalAdjusters

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = CalendarApplication::class, qualifiers = "de-rDE-w411dp-h891dp-night-420dpi")
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StoreScreenshotsGerman : StoreScreenshots(false)

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = CalendarApplication::class, qualifiers = "en-rGB-w411dp-h891dp-night-420dpi")
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StoreScreenshotsEnglish : StoreScreenshots(true)

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = CalendarApplication::class, qualifiers = "de-rDE-w891dp-h411dp-land-night-420dpi")
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StoreScreenshotsLandscape : StoreScreenshots(false, landscape = true)

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = CalendarApplication::class, qualifiers = "de-rDE-w740dp-h360dp-land-night-420dpi")
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StoreScreenshotsLandscapeSmall : StoreScreenshots(false, landscape = true, variant = "klein")

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = CalendarApplication::class, qualifiers = "de-rDE-w1280dp-h800dp-land-notnight-240dpi")
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StoreScreenshotsLandscapeTablet : StoreScreenshots(false, landscape = true, variant = "tablet")

abstract class StoreScreenshots(private val english: Boolean, private val landscape: Boolean = false, private val variant: String = "handy") {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val model get() = ViewModelProvider(compose.activity)[CalendarViewModel::class.java]
    private val output = File(System.getProperty("screenshots.dir") ?: "build/screenshots", if (english) "en" else "de")
    private fun s(german: String, english: String) = if (this.english) english else german
    private val today = LocalDate.now()
    private val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    private val month = today.withDayOfMonth(1)

    private fun await(block: () -> Boolean) { compose.waitUntil(15000) { Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); compose.waitForIdle(); block() } }
    private fun settle() { repeat(4) { compose.mainClock.advanceTimeBy(1000); Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); compose.waitForIdle() } }
    private fun capture(name: String, dir: File = output) {
        settle()
        dir.mkdirs()
        val view = compose.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(android.graphics.Canvas(bitmap)) }
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    private fun closeDialog() { compose.runOnUiThread { @Suppress("DEPRECATION") org.robolectric.shadows.ShadowDialog.getLatestDialog().onBackPressed() }; settle() }
    private fun captureOver(name: String) {
        settle()
        val page = compose.activity.window.decorView; val dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog().window!!.decorView
        val bitmap = Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888); val canvas = android.graphics.Canvas(bitmap)
        compose.runOnUiThread { page.draw(canvas); canvas.drawColor(0x99000000.toInt()); canvas.translate((page.width - dialog.width) / 2f, (page.height - dialog.height) / 2f); dialog.draw(canvas) }
        output.mkdirs(); File(output, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    private fun at(day: LocalDate, time: String) = day.atTime(LocalTime.parse(time)).toString()
    private fun event(title: String, day: LocalDate, from: String, to: String, category: Category, repeat: Repeat = Repeat.NONE, location: String = "", categoryId: Long? = null) =
        Event(title = title, start = at(day, from), end = at(day, to), category = category, repeat = repeat, location = location, categoryId = categoryId)
    private fun allDay(title: String, day: LocalDate, category: Category, repeat: Repeat = Repeat.NONE, days: Long = 1) =
        Event(title = title, start = day.atStartOfDay().toString(), end = day.plusDays(days).atStartOfDay().toString(), allDay = true, category = category, repeat = repeat)

    private fun picture(): NoteImage {
        val bitmap = Bitmap.createBitmap(1200, 800, Bitmap.Config.ARGB_8888).apply { setHasAlpha(false) }
        val canvas = android.graphics.Canvas(bitmap); val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        paint.shader = android.graphics.LinearGradient(0f, 0f, 0f, 520f, 0xFF7EC8F2.toInt(), 0xFFFFE0B8.toInt(), android.graphics.Shader.TileMode.CLAMP); canvas.drawRect(0f, 0f, 1200f, 800f, paint)
        paint.shader = null; paint.color = 0xFFFFF3C4.toInt(); canvas.drawCircle(880f, 210f, 80f, paint)
        fun hills(color: Long, vararg points: Float) { paint.color = color.toInt(); canvas.drawPath(android.graphics.Path().apply { moveTo(0f, 800f); points.toList().chunked(2).forEach { lineTo(it[0], it[1]) }; lineTo(1200f, 800f); close() }, paint) }
        hills(0xFF6E8FB5, 0f, 430f, 260f, 230f, 470f, 420f, 700f, 270f, 960f, 460f, 1200f, 330f); hills(0xFF4C7A6B, 0f, 540f, 330f, 440f, 640f, 560f, 930f, 470f, 1200f, 560f)
        hills(0xFF3A8FB0, 0f, 610f, 1200f, 610f)
        return de.luma.calendar.integrations.NoteImages.stage(compose.activity, bitmap).also { image ->
            de.luma.calendar.integrations.NoteImages.file(compose.activity, image.id)!!.copyTo(File(File(compose.activity.filesDir, "attachments").apply { mkdirs() }, image.id))
        }
    }

    @Before fun seed() {
        Shadows.shadowOf(compose.activity.application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        org.robolectric.shadows.ShadowAlarmManager.setCanScheduleExactAlarms(true)
        await { !model.state.value.loading }
        runBlocking {
            val db = CalendarDatabase.get(compose.activity)
            val sport = db.categories().insert(EventCategory(name = s("Sport", "Sport"), color = 0xFFA5D6BE))
            val project = db.categories().insert(EventCategory(name = s("Projekt", "Project"), color = 0xFF9DCBEA))
            val home = db.categories().insert(EventCategory(name = s("Haushalt", "Home"), color = 0xFFF0BD91))
            listOf(
                event(s("Team-Besprechung", "Team meeting"), monday, "09:00", "10:00", Category.WORK, Repeat.WEEKLY, s("Raum 2", "Room 2"), project),
                event(s("Laufen im Park", "Run in the park"), monday.plusDays(1), "18:00", "19:00", Category.PERSONAL, Repeat.WEEKLY, categoryId = sport),
                event(s("Projektplanung", "Project planning"), monday.plusDays(2), "10:00", "11:30", Category.WORK, location = s("Büro", "Office"), categoryId = project),
                event(s("Kundentermin", "Client call"), monday.plusDays(2), "11:00", "12:00", Category.WORK, location = s("Videokonferenz", "Video call"), categoryId = project),
                event(s("Yoga", "Yoga"), monday.plusDays(3), "19:00", "20:00", Category.PERSONAL, Repeat.WEEKLY, categoryId = sport),
                event(s("Zahnarzt", "Dentist"), monday.plusDays(4), "08:30", "09:15", Category.PERSONAL),
                event(s("Wocheneinkauf", "Weekly shopping"), monday.plusDays(5), "10:00", "11:00", Category.FAMILY, Repeat.WEEKLY, categoryId = home),
                event(s("Familienessen", "Family lunch"), monday.plusDays(6), "12:30", "14:00", Category.FAMILY),
                event(s("Mittagspause", "Lunch break"), today, "12:00", "13:00", Category.PERSONAL),
                event(s("Konzert", "Concert"), monday.plusDays(11), "20:00", "22:30", Category.PERSONAL, location = s("Stadthalle", "City hall")),
                event(s("Elternabend", "Parents' evening"), monday.plusDays(16), "19:00", "20:30", Category.FAMILY),
                event(s("Quartalsbericht", "Quarterly report"), monday.plusDays(-5), "14:00", "15:30", Category.WORK, categoryId = project),
                allDay(s("Ausflug ins Grüne", "Day trip"), monday.plusDays(13), Category.FAMILY),
                allDay(s("Urlaub am Meer", "Seaside holiday"), monday.plusDays(15), Category.FAMILY, days = 4),
                allDay(s("Geburtstag Alex", "Alex's birthday"), monday.plusDays(9), Category.BIRTHDAY, Repeat.YEARLY),
                allDay(s("Wohnung putzen", "Clean the flat"), monday.plusDays(-2), Category.FAMILY),
                event(s("Friseur", "Haircut"), month.plusDays(2), "16:00", "16:45", Category.PERSONAL),
                event(s("Workshop", "Workshop"), month.plusDays(5), "09:00", "12:00", Category.WORK, location = s("Seminarraum", "Seminar room"), categoryId = project),
                allDay(s("Kinobesuch", "Cinema night"), month.plusDays(9), Category.FAMILY),
                event(s("Schwimmen", "Swimming"), month.plusDays(13), "07:00", "08:00", Category.PERSONAL, categoryId = sport),
                event(s("Abendessen mit Freunden", "Dinner with friends"), month.plusDays(18), "19:00", "21:30", Category.FAMILY, location = s("Trattoria", "Trattoria")),
            ).forEach { db.events().insert(it) }
            listOf(
                CalendarTask(title = s("Rechnungen prüfen", "Check bills"), due = today.toString(), important = true, notes = s("Strom und Internet", "Power and internet")),
                CalendarTask(title = s("Paket abholen", "Pick up parcel"), due = today.minusDays(1).toString(), reminderTime = "17:00"),
                CalendarTask(title = s("Ideen für den Urlaub sammeln", "Collect holiday ideas")),
                CalendarTask(title = s("Geschenk besorgen", "Buy a present"), due = monday.plusDays(8).toString(), steps = listOf(NoteItem(text = s("Idee notieren", "Note an idea"), checked = true), NoteItem(text = s("Bestellen", "Order it")), NoteItem(text = s("Einpacken", "Wrap it")))),
                CalendarTask(title = s("Pflanzen gießen", "Water the plants"), due = today.plusDays(1).toString(), repeat = Repeat.WEEKLY),
                CalendarTask(title = s("Fahrrad zur Inspektion", "Bike service"), due = monday.plusDays(12).toString()),
                CalendarTask(title = s("Altpapier rausstellen", "Put out recycling"), due = today.minusDays(2).toString(), completed = true),
            ).forEach { db.tasks().insert(it) }
            val now = System.currentTimeMillis()
            listOf(
                CalendarNote(title = s("Einkauf", "Shopping"), kind = NoteKind.CHECKLIST, items = listOf(NoteItem(text = s("Brot", "Bread")), NoteItem(text = s("Äpfel", "Apples")), NoteItem(text = s("Milch", "Milk"), checked = true), NoteItem(text = s("Kaffee", "Coffee"))), labels = listOf(s("Haushalt", "Home")), color = 0xFFA5D6BE, pinned = true, size = NoteSize.WIDE, createdAt = now - 4000, updatedAt = now - 4000),
                CalendarNote(title = s("Urlaubsideen", "Holiday ideas"), body = s("Wanderung am See\nStädtetrip im Frühling\nFerienhaus am Meer", "Lakeside hike\nCity trip in spring\nCottage by the sea"), labels = listOf(s("Reisen", "Travel")), images = listOf(picture()), color = 0xFF9DCBEA, size = NoteSize.LARGE, createdAt = now, updatedAt = now),
                CalendarNote(title = s("Buchtipps", "Book tips"), body = s("Drei Romane für den Winter notieren und in der Bibliothek reservieren.", "Note three novels for winter and reserve them at the library."), color = 0xFFB9A7FF, createdAt = now - 2000, updatedAt = now - 2000),
                CalendarNote(title = s("WLAN Gäste", "Guest Wi-Fi"), body = s("Zettel am Kühlschrank", "Note on the fridge"), color = 0xFFFFD66A, size = NoteSize.SMALL, createdAt = now - 3000, updatedAt = now - 3000),
                CalendarNote(title = s("Projekt-Ideen", "Project ideas"), kind = NoteKind.CHECKLIST, items = listOf(NoteItem(text = s("Entwurf skizzieren", "Sketch a draft"), checked = true), NoteItem(text = s("Feedback einholen", "Collect feedback")), NoteItem(text = s("Zeitplan festlegen", "Set a schedule"))), labels = listOf(s("Arbeit", "Work")), color = 0xFFF0BD91, createdAt = now - 1000, updatedAt = now - 1000),
            ).forEach { db.notes().insert(it) }
        }
        await { model.state.value.events.size >= 20 && model.state.value.notes.size >= 4 && model.state.value.tasks.size >= 5 }
    }

    @After fun finish() { (compose.activity.application as CalendarApplication).scope.cancel() }

    private fun captureDialog(name: String, dir: File = File("build/preview")) {
        settle()
        val window = org.robolectric.shadows.ShadowDialog.getLatestDialog().window!!.decorView
        val shot = Bitmap.createBitmap(window.width, window.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { window.draw(android.graphics.Canvas(shot)) }
        dir.apply { mkdirs() }.let { File(it, "$name.png") }.outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun notebookPreviews() {
        val preview = File("build/preview")
        compose.activity.getSharedPreferences("ui", 0).edit().putBoolean("setup-hidden", true).commit()
        compose.onNodeWithTag("nav-calendar").performClick()
        compose.onNodeWithTag("nav-tasks").performClick()
        compose.onNodeWithTag("tasks-show-done").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick) { it() }
        capture("p22-aufgaben", preview)
        compose.onNodeWithTag("nav-notes").performClick()
        compose.onNodeWithTag("nav-overview").performClick()
        capture("p20-heute-mein-tag", preview)
        val bills = model.state.value.tasks.first { it.important }
        compose.onNodeWithTag("planning-overview").performScrollToNode(hasTestTag("day-plan-${bills.id}"))
        compose.onNodeWithTag("day-plan-${bills.id}").performClick()
        captureDialog("p21-einplanen")
        compose.onNodeWithText("Abbrechen").performClick()
        compose.onNodeWithTag("nav-notes").performClick()
        model.settings(model.state.value.settings.copy(theme = ThemeMode.LIGHT))
        await { model.state.value.settings.theme == ThemeMode.LIGHT }
        capture("p25-hell-notizen", preview)
        compose.onNodeWithTag("nav-tasks").performClick()
        capture("p26-hell-aufgaben", preview)
        compose.onNodeWithTag("nav-overview").performClick()
        capture("p27-hell-heute", preview)
        model.settings(model.state.value.settings.copy(theme = ThemeMode.SYSTEM))
        await { model.state.value.settings.theme == ThemeMode.SYSTEM }
    }

    private fun noticePreviews(preview: File) {
        val app = compose.activity
        val backup = app.getSharedPreferences("auto-backup", 0)
        backup.edit().putString("folder", "content://com.android.externalstorage.documents/tree/primary%3ABackup").putBoolean("failed", true).commit()
        compose.runOnUiThread { de.luma.calendar.reminders.Notices.refresh(app) }
        compose.onNodeWithTag("nav-calendar").performClick(); compose.waitForIdle(); capture("p40-hinweis-zahnrad", preview)
        compose.onNodeWithTag("nav-settings").performClick(); compose.waitForIdle(); capture("p41-hinweis-einstellungen", preview)
        compose.onNodeWithTag("settings-list").performScrollToNode(hasTestTag("settings-group-reminders"))
        compose.onNodeWithTag("settings-group-reminders").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick) { it() }
        compose.onNodeWithTag("settings-list").performScrollToNode(hasTestTag("notice-reminders")); compose.waitForIdle(); capture("p42-hinweise-schalter", preview)
        compose.onNodeWithTag("settings-group-reminders").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick) { it() }
        val manager = app.getSystemService(android.app.NotificationManager::class.java)
        app.getSharedPreferences("notices", 0).edit().clear().commit()
        de.luma.calendar.reminders.Notices.backup(app, true)
        compose.runOnUiThread { Updater.state = UpdateState.Available(UpdateInfo("2.30.0", "https://example.invalid/a.apk", 1, listOf("Hinweise bei Problemen" to "Notices for problems", "Benachrichtigungen im Gimbo-Stil" to "Notifications in Gimbo style"))) }
        de.luma.calendar.reminders.Notices.update(app)
        compose.runOnUiThread { Updater.state = UpdateState.Idle }
        val now = java.time.LocalDateTime.now().withSecond(0).withNano(0)
        val task = runBlocking { CalendarDatabase.get(app).tasks().insert(CalendarTask(title = s("Müll rausbringen", "Take out the bins"), due = now.toLocalDate().toString(), reminderTime = "%02d:%02d".format(now.hour, now.minute), notes = s("Gelbe Tonne und Papier an die Straße stellen", "Put the recycling and paper bins out"))) }
        runBlocking { de.luma.calendar.reminders.ExtraReminderScheduler.notify(app, "task", task, de.luma.calendar.reminders.ExtraReminderScheduler.taskTime(CalendarDatabase.get(app).tasks().find(task)!!)!!, null) }
        manager.activeNotifications.forEachIndexed { index, status ->
            runCatching {
                val builder = android.app.Notification.Builder.recoverBuilder(app, status.notification)
                val views = builder.createBigContentView() ?: builder.createContentView()
                val frame = android.widget.FrameLayout(app)
                var shot: Bitmap? = null
                compose.runOnUiThread {
                    val view = views.apply(app, frame)
                    view.setBackgroundColor(android.graphics.Color.parseColor("#2B2C31"))
                    view.measure(android.view.View.MeasureSpec.makeMeasureSpec(1000, android.view.View.MeasureSpec.EXACTLY), android.view.View.MeasureSpec.makeMeasureSpec(0, android.view.View.MeasureSpec.UNSPECIFIED))
                    view.layout(0, 0, 1000, view.measuredHeight)
                    shot = Bitmap.createBitmap(1000, maxOf(1, view.measuredHeight), Bitmap.Config.ARGB_8888).also { view.draw(android.graphics.Canvas(it)) }
                }
                File(preview, "p5$index-benachrichtigung-${status.tag.substringAfterLast('/')}.png").outputStream().use { shot!!.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }.onFailure { println("notification preview failed: $it") }
        }
        manager.cancelAll()
        runBlocking { CalendarDatabase.get(app).tasks().delete(task) }
        backup.edit().clear().commit()
        compose.runOnUiThread { de.luma.calendar.reminders.Notices.refresh(app) }
    }

    private fun click(tag: String) = compose.onNodeWithTag(tag).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick) { it() }
    private fun back() { compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }; settle() }
    private fun notch(dir: File, left: Boolean) {
        val px = compose.activity.resources.displayMetrics.density
        val cutout = (32 * px).toInt()
        val insets = androidx.core.view.WindowInsetsCompat.Builder()
            .setInsets(androidx.core.view.WindowInsetsCompat.Type.statusBars(), androidx.core.graphics.Insets.of(0, (24 * px).toInt(), 0, 0))
            .setInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars(), androidx.core.graphics.Insets.of(0, 0, if (left) (48 * px).toInt() else 0, if (left) 0 else (16 * px).toInt()))
            .setInsets(androidx.core.view.WindowInsetsCompat.Type.displayCutout(), androidx.core.graphics.Insets.of(if (left) cutout else 0, 0, if (left) 0 else cutout, 0)).build()
        val side = if (left) "links" else "rechts"
        compose.runOnUiThread { androidx.core.view.ViewCompat.dispatchApplyWindowInsets(compose.activity.window.decorView, insets) }
        click("nav-calendar"); click("view-MONTH"); capture("30-notch-$side-monat", dir)
        click("nav-notes"); capture("31-notch-$side-notizen", dir)
        click("nav-settings"); capture("32-notch-$side-einstellungen", dir)
        click("nav-calendar"); click(if (compose.onAllNodesWithTag("rail-create").fetchSemanticsNodes().isNotEmpty()) "rail-create" else "nav-create")
        compose.runOnUiThread { androidx.core.view.ViewCompat.dispatchApplyWindowInsets(org.robolectric.shadows.ShadowDialog.getLatestDialog().window!!.decorView, insets) }
        captureDialog("33-notch-$side-termin", dir); back()
    }
    private fun landscapeTour(dir: File) {
        click("nav-overview"); capture("01-heute", dir)
        click("nav-calendar"); click("view-MONTH"); capture("02-monat", dir)
        click("toggle-filters"); capture("03-monat-filter", dir); click("toggle-filters")
        model.settings(model.state.value.settings.copy(monthList = false)); await { !model.state.value.settings.monthList }; capture("04-monat-ohne-liste", dir)
        model.settings(model.state.value.settings.copy(monthList = true)); await { model.state.value.settings.monthList }
        click("view-WEEK"); capture("05-woche", dir)
        click("view-DAY"); capture("06-tag", dir)
        click("nav-agenda"); capture("07-agenda", dir)
        compose.onAllNodesWithText("Mittagspause").onFirst().performClick(); captureDialog("08-termin-details", dir); back()
        click("view-YEAR"); capture("09-jahr", dir)
        model.settings(model.state.value.settings.copy(yearLarge = true)); await { model.state.value.settings.yearLarge }; capture("10-jahr-gross", dir)
        model.settings(model.state.value.settings.copy(yearLarge = false)); await { !model.state.value.settings.yearLarge }
        click("view-MONTH")
        click("nav-search"); compose.onNodeWithText("Titel, Ort oder Notiz suchen").performTextInput("e"); capture("11-suche", dir); back()
        click(if (compose.onAllNodesWithTag("rail-create").fetchSemanticsNodes().isNotEmpty()) "rail-create" else "nav-create"); captureDialog("12-termin-neu", dir); back()
        click("nav-notes"); capture("13-notizen", dir)
        compose.onAllNodesWithText("Einkauf").onFirst().performClick(); captureDialog("14-notiz", dir); back()
        click("nav-tasks"); capture("15-aufgaben", dir)
        click("nav-settings"); capture("17-einstellungen", dir)
        click("settings-group-look"); capture("18-einstellungen-darstellung", dir); click("settings-group-look")
        model.saveShiftPlan(ShiftPresets.plan(1, ShiftPresets.models[0], today.minusDays(4), { compose.activity.text(it) }, "Team A"))
        await { !model.state.value.busy && model.state.value.shifts.isNotEmpty() }
        compose.onNodeWithTag("settings-list").performScrollToNode(hasTestTag("settings-group-shifts")); click("settings-group-shifts"); compose.waitForIdle(); compose.onNodeWithText(s("Schichtpläne verwalten", "Manage shift plans")).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick) { it() }; capture("19-schichtplan", dir)
        click("nav-calendar"); click("view-MONTH"); capture("20-monat-schichten", dir)
        click("view-WEEK"); capture("21-woche-schichten", dir)
        notch(dir, left = true); notch(dir, left = false)
        click("nav-tasks"); click("task-add"); captureDialog("16-aufgabe-neu", dir)
    }
    @Test fun capture() {
        compose.activity.getSharedPreferences("ui", 0).edit().putBoolean("setup-hidden", true).commit()
        if (landscape) { landscapeTour(File("build/preview/quer-$variant")); return }
        capture("01-month")
        compose.onAllNodesWithText(s("Woche", "Week")).onFirst().performClick()
        compose.waitForIdle()
        val events = androidx.compose.ui.test.SemanticsMatcher("week event") { androidx.compose.ui.semantics.SemanticsProperties.TestTag in it.config && it.config[androidx.compose.ui.semantics.SemanticsProperties.TestTag].startsWith("week-event-") }
        compose.onAllNodes(events).fetchSemanticsNodes().maxByOrNull { it.positionInRoot.y }?.let { last -> compose.onNode(androidx.compose.ui.test.SemanticsMatcher("last") { it.id == last.id }).performScrollTo() }
        compose.waitForIdle()
        compose.onAllNodes(events).fetchSemanticsNodes().minByOrNull { it.positionInRoot.y }?.let { first -> compose.onNode(androidx.compose.ui.test.SemanticsMatcher("first") { it.id == first.id }).performScrollTo() }
        capture("02-week")
        compose.onNodeWithTag("nav-calendar").performClick(); compose.onNodeWithTag("nav-agenda").performClick()
        capture("03-agenda")
        compose.onNodeWithTag("nav-overview").performClick()
        capture("04-overview")
        compose.onNodeWithTag("nav-notes").performClick()
        model.settings(model.state.value.settings.copy(notesGrid = true, noteColumns = 2)); await { model.state.value.settings.notesGrid }
        settle(); Thread.sleep(600); capture("05-notes")
        val ideas = model.state.value.notes.first { it.title == s("Projekt-Ideen", "Project ideas") }.id
        click("note-menu-$ideas"); settle(); click("note-transfer-$ideas"); captureOver("14-note-transfer"); closeDialog()
        model.settings(model.state.value.settings.copy(notesGrid = false, noteColumns = 0)); await { !model.state.value.settings.notesGrid }
        compose.onNodeWithTag("nav-tasks").performClick()
        capture("06-tasks")
        compose.onNodeWithTag("nav-calendar").performClick()
        compose.onNodeWithTag("view-YEAR").performClick()
        capture("07-year")
        compose.onNodeWithTag("view-MONTH").performClick()
        model.saveShiftPlan(ShiftPresets.plan(1, ShiftPresets.models[0], today.minusDays(40), { compose.activity.text(it) }, s("Team A", "Team A")))
        await { !model.state.value.busy && model.state.value.shifts.isNotEmpty() }
        compose.onNodeWithTag("nav-settings").performClick()
        compose.onNodeWithTag("settings-list").performScrollToNode(hasTestTag("settings-group-shifts"))
        compose.onNodeWithTag("settings-group-shifts").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick) { it() }
        compose.waitForIdle(); compose.onNodeWithText(s("Schichtpläne verwalten", "Manage shift plans")).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick) { it() }
        capture("08-shifts")
        val planId = model.state.value.shifts.single().id
        click("shift-menu"); settle(); click("shift-view"); captureOver("12-shift-view"); closeDialog()
        click("shift-edit-$planId"); capture("10-shift-edit")
        compose.onNodeWithTag("shift-editor").performScrollToNode(hasTestTag("shift-row-rhythm")); click("shift-row-rhythm"); capture("11-shift-rhythm")
        back(); back()
        model.settings(model.state.value.settings.copy(currency = "EUR")); await { !model.state.value.busy && model.state.value.settings.currency == "EUR" }
        model.setShiftPay(planId) { it.copy(from = today.withDayOfMonth(1).toString(), target = 176 * 60, pay = ShiftPay(settled = listOf("net", "bonus", "average"), wage = 2_150, night = 2_500, sunday = 5_000, tax = PayTax(PayLand.DE, extra = 290), items = listOf(PayItem(1, PayKind.BONUS, java.time.YearMonth.from(today).toString(), 25_000)))) }
        await { !model.state.value.busy && model.state.value.shifts.single().pay.active }
        compose.onNodeWithTag("shift-hours-$planId").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick) { it() }
        await { compose.onAllNodesWithTag("shift-net").fetchSemanticsNodes().isNotEmpty() }
        capture("09-pay")
        click("shift-account-menu"); settle(); click("shift-export"); captureOver("13-shift-export"); closeDialog()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }; compose.waitForIdle()
        compose.onNodeWithTag("nav-calendar").performClick()
        if (english) return
        val preview = File("build/preview")
        compose.onNodeWithTag("nav-calendar").performClick()
        compose.onNodeWithTag("view-MONTH").performClick()
        compose.onNodeWithTag("toggle-filters").performClick()
        capture("p1-filter", preview)
        compose.activity.getSharedPreferences("ui", 0).edit().putBoolean("setup-hidden", false).commit()
        compose.onNodeWithTag("nav-overview").performClick()
        capture("p2-heute-einrichten", preview)
        compose.onNodeWithTag("nav-calendar").performClick()
        compose.onNodeWithTag("nav-settings").performClick()
        capture("p3-einstellungen", preview)
        compose.onNodeWithTag("nav-calendar").performClick()
        compose.runOnUiThread { Updater.state = UpdateState.Available(UpdateInfo("2.26.0", "https://example.invalid/a.apk", 1, emptyList())) }
        compose.waitForIdle(); capture("p12-update-hinweis", preview)
        compose.onNodeWithTag("nav-settings").performClick(); compose.waitForIdle(); capture("p13-update-einstellungen", preview)
        compose.onNodeWithTag("settings-group-about").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick) { it() }
        val fixes = Changelog.load(compose.activity, !english).first().fixes.isNotEmpty()
        if (fixes) { compose.onNodeWithTag("settings-list").performScrollToNode(hasTestTag("changelog-fixes")); compose.onNodeWithTag("changelog-fixes").performClick() }
        compose.onNodeWithTag("settings-list").performScrollToNode(hasTestTag("update-keep-file")); compose.waitForIdle(); capture("p31-update-datei", preview)
        if (fixes) { compose.onNodeWithTag("settings-list").performScrollToNode(hasTestTag("changelog-fixes")); compose.onNodeWithTag("settings-list").performTouchInput { swipeUp(durationMillis = 600) }; compose.waitForIdle(); capture("p32-fehlerbehebungen", preview) }
        compose.onNodeWithTag("settings-group-about").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick) { it() }
        compose.onNodeWithTag("settings-list").performScrollToNode(hasTestTag("settings-group-tasks"))
        compose.onNodeWithTag("settings-group-tasks").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick) { it() }
        compose.onNodeWithTag("settings-list").performScrollToNode(hasTestTag("gesture-task-left")); compose.waitForIdle(); capture("p33-gesten", preview)
        compose.runOnUiThread { Updater.state = UpdateState.Idle }
        compose.onNodeWithTag("nav-calendar").performClick(); compose.onNodeWithTag("view-YEAR").performClick(); capture("p9-jahr", preview)
        model.settings(model.state.value.settings.copy(yearLarge = true)); await { model.state.value.settings.yearLarge }
        capture("p9b-jahr-gross", preview)
        model.settings(model.state.value.settings.copy(yearLarge = false)); await { !model.state.value.settings.yearLarge }
        compose.onNodeWithTag("view-MONTH").performClick()
        noticePreviews(preview)
        notebookPreviews()
        val look = model.state.value.settings
        compose.runOnUiThread { compose.activity.setContent { de.luma.calendar.ui.GimboTheme(look) { de.luma.calendar.ui.PermissionSetupDialog(listOf("notifications", "precise"), {}, {}) } } }
        compose.waitForIdle()
        val dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog().window!!.decorView
        val shot = Bitmap.createBitmap(dialog.width, dialog.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { dialog.draw(android.graphics.Canvas(shot)) }
        File(preview, "p14-einrichten.png").outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return
        compose.onNodeWithTag("nav-calendar").performClick(); compose.onNodeWithTag("nav-settings").performClick()
        for (group in listOf("look", "calendar")) {
            compose.onNodeWithTag("settings-list").performScrollToNode(hasTestTag("settings-group-$group"))
            compose.onNodeWithTag("settings-group-$group").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick) { it() }
            compose.onNodeWithTag("settings-list").performScrollToNode(hasTestTag(if (group == "look") "month-entries-2" else "week-days-7"))
            capture("p11-darstellung-$group", preview)
            compose.onNodeWithTag("settings-list").performScrollToNode(hasTestTag("settings-group-$group"))
            compose.onNodeWithTag("settings-group-$group").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick) { it() }
        }
        compose.onNodeWithTag("settings-list").performScrollToNode(hasTestTag("settings-group-about"))
        compose.onNodeWithTag("settings-group-about").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick) { it() }
        capture("p4-update", preview)
        compose.onNodeWithTag("settings-list").performScrollToNode(hasTestTag("settings-group-backup"))
        compose.onNodeWithTag("settings-group-backup").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick) { it() }
        capture("p5-sichern", preview)
        compose.onNodeWithTag("nav-calendar").performClick()
        compose.onNodeWithTag("view-YEAR").performClick()
        capture("p9-jahr", preview)
        compose.onNodeWithTag("view-MONTH").performClick()
        compose.onNodeWithTag("nav-search").performClick()
        compose.onNodeWithTag("search-scope-1").performClick()
        capture("p10-suche", preview)
        compose.onNodeWithTag("nav-calendar").performClick()
        model.settings(model.state.value.settings.copy(theme = ThemeMode.LIGHT))
        await { model.state.value.settings.theme == ThemeMode.LIGHT }
        compose.onNodeWithTag("nav-calendar").performClick()
        capture("p6-hell-monat", preview)
        compose.onNodeWithTag("view-WEEK").performClick()
        capture("p7-hell-woche", preview)
        compose.onNodeWithTag("nav-overview").performClick()
        capture("p8-hell-heute", preview)
    }
}

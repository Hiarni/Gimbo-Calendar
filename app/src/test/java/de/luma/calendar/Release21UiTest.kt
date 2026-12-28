package de.luma.calendar

import androidx.activity.compose.setContent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import de.luma.calendar.data.*
import de.luma.calendar.i18n.Formats
import de.luma.calendar.model.*
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*
import java.time.*
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = CalendarApplication::class, qualifiers = "de-rDE")
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Release21UiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val model get() = androidx.lifecycle.ViewModelProvider(compose.activity)[CalendarViewModel::class.java]
    private fun await(block: () -> Boolean) { compose.waitUntil(10000) { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); compose.waitForIdle(); block() } }
    @Before fun clear() {
        await { !model.state.value.loading && model.state.value.holidaysLoaded }
        model.settings(AppSettings()); await { model.state.value.settings == AppSettings() && !model.state.value.busy }
        while (model.state.value.shifts.isNotEmpty()) { val id = model.state.value.shifts.first().id; model.removeShiftPlan(id); await { !model.state.value.busy && model.state.value.shifts.none { it.id == id } } }
        val db = CalendarDatabase.get(compose.activity)
        runBlocking { db.tasks().all().forEach { db.tasks().delete(it.id) }; db.events().all().forEach { db.events().delete(it.id) } }
        await { model.state.value.shifts.isEmpty() && model.state.value.events.isEmpty() && model.state.value.tasks.isEmpty() && !model.state.value.busy }
    }
    @After fun cleanup() { (compose.activity.application as CalendarApplication).scope.coroutineContext[Job]?.cancel() }

    @Test fun shiftsCanShowAsCodeAreHiddenInAgendaAndSitOnTopOfTheWeek() {
        val today = LocalDate.now()
        model.saveShiftPlan(ShiftPresets.plan(1, ShiftPresets.models[0], today, { it }, "Werk"))
        await { model.state.value.shifts.size == 1 && !model.state.value.busy }
        model.settings(model.state.value.settings.copy(shiftStyle = ShiftStyle.CODE))
        compose.onNodeWithTag("nav-calendar").performClick()
        await { compose.onAllNodesWithTag("view-MONTH").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("view-MONTH").performClick()
        await { compose.onAllNodesWithTag("shift-code-$today", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("nav-agenda").performSemanticsAction(SemanticsActions.OnClick) { it() }
        compose.waitForIdle()
        assertTrue(compose.onAllNodesWithText("Früh", substring = true).fetchSemanticsNodes().isEmpty())
        model.settings(model.state.value.settings.copy(shiftsInLists = true))
        await { compose.onAllNodesWithText("Früh", substring = true).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("view-WEEK").performSemanticsAction(SemanticsActions.OnClick) { it() }
        await { compose.onAllNodesWithTag("week-shift-$today", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        model.settings(model.state.value.settings.copy(shiftStyle = ShiftStyle.CHIP, shiftsInLists = false))
    }

    @Test fun dueTaskCanBeScheduledAsAnEventToday() {
        val today = LocalDate.now()
        model.saveTask(CalendarTask(title = "Steuer machen", due = today.toString(), calendarId = 1))
        model.settings(model.state.value.settings.copy(defaultCalendarId = 999))
        await { model.state.value.tasks.size == 1 && !model.state.value.busy && model.state.value.settings.defaultCalendarId == 999L }
        compose.onNodeWithTag("nav-overview").performClick()
        val task = model.state.value.tasks.single()
        compose.onNodeWithTag("planning-overview").performScrollToNode(hasTestTag("day-plan-${task.id}"))
        compose.onNodeWithTag("day-plan-${task.id}").performSemanticsAction(SemanticsActions.OnClick) { it() }
        compose.onNodeWithTag("day-plan-confirm").performClick()
        await { !model.state.value.busy && model.state.value.events.any { it.title == "Steuer machen" } }
        val event = model.state.value.events.single { it.title == "Steuer machen" }
        assertEquals(1L, event.calendarId)
        assertEquals(today, LocalDateTime.parse(event.start).toLocalDate())
        assertEquals(60L, Duration.between(LocalDateTime.parse(event.start), LocalDateTime.parse(event.end)).toMinutes())
    }

    @Test fun aSecondActionWhileTheFirstRunsIsQueuedInsteadOfDropped() {
        model.saveTask(CalendarTask(title = "Erste", calendarId = 1))
        model.saveTask(CalendarTask(title = "Zweite", calendarId = 1))
        await { !model.state.value.busy && model.state.value.tasks.size == 2 }
    }

    @Test fun undoAfterDeletingAnImportedTaskKeepsItsIdAndOrigin() {
        val db = CalendarDatabase.get(compose.activity)
        val id = runBlocking { db.tasks().insert(CalendarTask(title = "Aus ICS", calendarId = 1)) }
        runBlocking { db.integrations().origin(de.luma.calendar.model.TaskOrigin("uid-1", id, "{}")) }
        val task = runBlocking { db.tasks().find(id)!! }
        model.deleteTask(task)
        await { !model.state.value.busy }
        await { compose.onAllNodesWithText("Rückgängig").fetchSemanticsNodes().isNotEmpty() }; compose.onNodeWithText("Rückgängig").performClick()
        await { !model.state.value.busy && model.state.value.tasks.any { it.id == id } }
        assertEquals(id, runBlocking { db.integrations().origin("uid-1")?.taskId })
    }

    @Test fun removingACalendarMovesWidgetFiltersToTheTarget() {
        val store = de.luma.calendar.widget.WidgetSettingsStore(compose.activity)
        store.write(5, de.luma.calendar.widget.WidgetSettings(calendars = setOf(3L)))
        model.removeCalendar(3, 1)
        await { !model.state.value.busy && model.state.value.calendars.none { it.id == 3L } }
        assertEquals(setOf(1L), store.read(5).calendars)
    }

    private fun header(day: LocalDate) = day.format(Formats.mediumDate(Locale.GERMANY))
    private fun weekHeader(day: LocalDate) = "KW " + day.get(java.time.temporal.IsoFields.WEEK_OF_WEEK_BASED_YEAR) + " · "
    private fun swipeWeek(left: Boolean) = compose.onNodeWithTag("week-swipe").performTouchInput { if (left) swipeLeft() else swipeRight() }

    @Test fun weekViewSwipesBetweenWeeks() {
        val today = LocalDate.now()
        compose.onNodeWithTag("nav-calendar").performClick()
        compose.onNodeWithTag("view-WEEK").performClick()
        swipeWeek(left = true)
        await { compose.onAllNodesWithText(substring = true, text = weekHeader(today.plusWeeks(1))).fetchSemanticsNodes().isNotEmpty() }
        swipeWeek(left = false); swipeWeek(left = false)
        await { compose.onAllNodesWithText(substring = true, text = weekHeader(today.minusWeeks(1))).fetchSemanticsNodes().isNotEmpty() }
    }

    @Config(qualifiers = "de-rDE-w411dp-h891dp")
    @Test fun threeDayWeekViewSwipesByThreeDays() {
        val today = LocalDate.now()
        model.settings(model.state.value.settings.copy(weekDays = 3, weekNumbers = false))
        await { model.state.value.settings.weekDays == 3 && !model.state.value.busy }
        compose.onNodeWithTag("nav-calendar").performClick()
        compose.onNodeWithTag("view-WEEK").performClick()
        swipeWeek(left = true)
        await { compose.onAllNodesWithText(substring = true, text = header(today.plusDays(3))).fetchSemanticsNodes().isNotEmpty() }
        model.settings(model.state.value.settings.copy(weekDays = 7, weekNumbers = true))
        await { model.state.value.settings.weekDays == 7 && !model.state.value.busy }
    }

    @Test fun weekDaysAndDayStartAreStoredAndCheckedOnRead() {
        val store = SettingsStore(compose.activity)
        store.write(AppSettings(weekDays = 5, dayStart = 9))
        assertEquals(5, store.read().weekDays); assertEquals(9, store.read().dayStart)
        compose.activity.getSharedPreferences("calendar-settings", android.content.Context.MODE_PRIVATE).edit().putInt("week-days", 4).putInt("day-start", 30).commit()
        assertEquals(7, store.read().weekDays); assertEquals(12, store.read().dayStart)
        store.write(AppSettings())
        assertEquals(d("2026-03-04"), de.luma.calendar.ui.move(d("2026-03-01"), CalendarView.WEEK, 1, 3))
        assertEquals(d("2026-03-08"), de.luma.calendar.ui.move(d("2026-03-01"), CalendarView.WEEK, 1))
        assertEquals(d("2026-02-01"), de.luma.calendar.ui.move(d("2026-01-31"), CalendarView.MONTH, 1, today = d("2026-06-15")))
        assertEquals(d("2026-06-15"), de.luma.calendar.ui.move(d("2026-05-31"), CalendarView.MONTH, 1, today = d("2026-06-15")))
        assertEquals(d("2027-01-01"), de.luma.calendar.ui.move(d("2026-12-17"), CalendarView.AGENDA, 1))
        store.write(AppSettings(dayGrid = true, monthEntries = 4, monthTimes = true, dimPast = true, timelineZoom = 1.8f))
        store.read().let { assertTrue(it.dayGrid && it.monthTimes && it.dimPast); assertEquals(4, it.monthEntries); assertEquals(1.8f, it.timelineZoom, .001f) }
        compose.activity.getSharedPreferences("calendar-settings", android.content.Context.MODE_PRIVATE).edit().putInt("month-entries", 9).putFloat("timeline-zoom", 7f).commit()
        assertEquals(4, store.read().monthEntries); assertEquals(2.5f, store.read().timelineZoom, .001f)
        store.write(AppSettings())
    }

    @Test fun backReturnsFromDayToWeekInsteadOfClosing() {
        compose.onNodeWithTag("nav-calendar").performClick()
        compose.onNodeWithTag("view-WEEK").performClick()
        compose.onNode(hasText(LocalDate.now().dayOfMonth.toString()) and hasAnyAncestor(hasTestTag("week-timeline")), useUnmergedTree = true).performClick()
        await { compose.onAllNodesWithTag("week-swipe").fetchSemanticsNodes().isEmpty() }
        compose.activity.onBackPressedDispatcher.onBackPressed()
        await { compose.onAllNodesWithTag("week-swipe").fetchSemanticsNodes().isNotEmpty() }
        assertFalse(compose.activity.isFinishing)
    }

    @Config(qualifiers = "de-rDE-w411dp-h891dp")
    @Test fun agendaSwipesByMonthFromTheFirst() {
        compose.onNodeWithTag("nav-calendar").performClick()
        await { compose.onAllNodesWithTag("nav-agenda").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("nav-agenda").performSemanticsAction(SemanticsActions.OnClick) { it() }
        await { compose.onAllNodesWithTag("agenda-swipe").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("agenda-swipe").performTouchInput { swipeLeft() }
        val next = LocalDate.now().plusMonths(1).withDayOfMonth(1)
        await { compose.onAllNodesWithText(next.format(Formats.monthTitle(Locale.GERMANY))).fetchSemanticsNodes().isNotEmpty() }
    }

    @Config(qualifiers = "de-rDE-w411dp-h891dp")
    @Test fun dayGridShowsTheTimeGridInDayView() {
        model.settings(model.state.value.settings.copy(dayGrid = true))
        await { model.state.value.settings.dayGrid && !model.state.value.busy }
        compose.onNodeWithTag("nav-calendar").performClick()
        await { compose.onAllNodesWithTag("view-DAY").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("view-DAY").performClick()
        await { compose.onAllNodesWithTag("day-grid").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("day-grid").performTouchInput { swipeLeft() }
        await { compose.onAllNodesWithText(substring = true, text = header(LocalDate.now().plusDays(1))).fetchSemanticsNodes().isNotEmpty() }
        model.settings(model.state.value.settings.copy(dayGrid = false))
        await { !model.state.value.settings.dayGrid && !model.state.value.busy }
    }
    @Test fun updateBadgeOpensSettingsWithUpdateFirstButCollapsed() {
        compose.onNodeWithTag("nav-calendar").performClick()
        compose.onNodeWithTag("nav-settings").performClick(); compose.onNodeWithTag("nav-calendar").performClick()
        assertTrue(compose.onAllNodesWithTag("update-badge", useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
        compose.runOnUiThread { Updater.state = UpdateState.Available(UpdateInfo("9.9.9", "https://example.invalid/a.apk", 1, emptyList())) }
        try {
            await { compose.onAllNodesWithTag("update-badge", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("nav-settings").performClick()
            await { compose.onAllNodesWithText("v9.9.9 verfügbar").fetchSemanticsNodes().isNotEmpty() }
            assertTrue(compose.onAllNodesWithText("Jetzt aktualisieren").fetchSemanticsNodes().isEmpty())
            compose.onNodeWithText("v9.9.9 verfügbar").performClick()
            await { compose.onAllNodesWithText("Jetzt aktualisieren").fetchSemanticsNodes().isNotEmpty() }
        } finally { compose.runOnUiThread { Updater.state = UpdateState.Idle } }
    }
    @Test fun settingsSearchFiltersGroupsAndOpensMatchesAndStartCollapsed() {
        compose.onNodeWithTag("nav-calendar").performClick()
        compose.onNodeWithTag("nav-settings").performClick()
        await { compose.onAllNodesWithTag("settings-search").fetchSemanticsNodes().isNotEmpty() }
        assertTrue(compose.onAllNodesWithText("Tiefschwarz für OLED-Displays").fetchSemanticsNodes().isEmpty())
        compose.onNodeWithTag("settings-search").performTextInput("tiefschwarz")
        await { compose.onAllNodesWithText("Tiefschwarz für OLED-Displays").fetchSemanticsNodes().isNotEmpty() }
        assertTrue(compose.onAllNodesWithText("Sicherung").fetchSemanticsNodes().isEmpty())
        listOf("Jahresansicht" to "year-large", "Update-Datei" to null, "verspäten" to null).forEach { (word, tag) ->
            compose.onNodeWithTag("settings-search").performTextClearance(); compose.onNodeWithTag("settings-search").performTextInput(word)
            if (tag != null) await { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
            else assertTrue(compose.onAllNodesWithText("Keine Einstellung gefunden").fetchSemanticsNodes().isEmpty())
        }
        compose.onNodeWithTag("settings-search").performTextClearance(); compose.onNodeWithTag("settings-search").performTextInput("xyzxyz")
        await { compose.onAllNodesWithText("Keine Einstellung gefunden").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("settings-search").performTextClearance()
        await { compose.onAllNodesWithText("Ansichten").fetchSemanticsNodes().isNotEmpty() }
        assertTrue(compose.onAllNodesWithText("Tiefschwarz für OLED-Displays").fetchSemanticsNodes().isEmpty())
        compose.onNodeWithTag("settings-group-look").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick) { it() }
        await { compose.onAllNodesWithText("Tiefschwarz für OLED-Displays").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("nav-calendar").performClick()
        compose.onNodeWithTag("nav-settings").performClick()
        await { compose.onAllNodesWithTag("settings-search").fetchSemanticsNodes().isNotEmpty() }
        assertTrue(compose.onAllNodesWithText("Tiefschwarz für OLED-Displays").fetchSemanticsNodes().isEmpty())
    }
    @Test fun leftoverUpdateFilesAreRemovedOnStart() {
        val dir = java.io.File(compose.activity.cacheDir, "update").apply { mkdirs() }
        java.io.File(dir, "Gimbo-Calendar.apk").writeText("x")
        Updater.checkIfDue(compose.activity)
        assertFalse(dir.exists())
    }
    @Test fun permissionSetupListsOnlyMissingPermissions() {
        val app = org.robolectric.Shadows.shadowOf(compose.activity.application)
        org.robolectric.shadows.ShadowAlarmManager.setCanScheduleExactAlarms(true)
        val power = org.robolectric.Shadows.shadowOf(compose.activity.getSystemService(android.os.PowerManager::class.java))
        power.setIgnoringBatteryOptimizations(compose.activity.packageName, false)
        assertEquals(listOf("battery"), permissionSetupItems(compose.activity).filter { it == "battery" })
        power.setIgnoringBatteryOptimizations(compose.activity.packageName, true)
        app.denyPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        assertEquals(listOf("notifications"), permissionSetupItems(compose.activity))
        app.grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        assertEquals(emptyList<String>(), permissionSetupItems(compose.activity))
        compose.runOnUiThread { compose.activity.setContent { de.luma.calendar.ui.GimboTheme(AppSettings()) { de.luma.calendar.ui.PermissionSetupDialog(listOf("notifications", "precise", "battery"), {}, {}) } } }
        compose.onNodeWithText("Genaue Alarme für pünktliche Erinnerungen", substring = true).assertExists()
        compose.onNodeWithText("Tiefschlaf", substring = true).assertExists()
        compose.onNodeWithTag("permission-allow").assertExists()
    }
    private fun d(value: String) = LocalDate.parse(value)
}

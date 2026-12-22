package de.luma.calendar

import android.Manifest
import android.provider.CalendarContract
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.*
import androidx.lifecycle.ViewModelProvider
import de.luma.calendar.data.CalendarDatabase
import de.luma.calendar.integrations.*
import de.luma.calendar.model.Event
import de.luma.calendar.ui.*
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*
import org.robolectric.shadows.ShadowContentResolver
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = CalendarApplication::class, qualifiers = "de-rDE-w411dp-h891dp")
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AuditRound18UiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val model get() = ViewModelProvider(compose.activity)[CalendarViewModel::class.java]
    private val db get() = CalendarDatabase.get(compose.activity)
    private fun await(test: () -> Boolean) { compose.waitUntil(15000) { Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); compose.waitForIdle(); test() } }
    @Before fun setup() {
        await { !model.state.value.loading && model.state.value.holidaysLoaded && !model.state.value.sourcesLoading }
        runBlocking { db.events().all().forEach { db.events().delete(it.id) } }
        Shadows.shadowOf(compose.activity.application).grantPermissions(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
    }
    @After fun cleanup() { runBlocking { db.events().all().forEach { db.events().delete(it.id) } }; (compose.activity.application as CalendarApplication).scope.coroutineContext[Job]?.cancel() }
    private fun connect(): WritableCalendarProvider {
        val provider = WritableCalendarProvider(); ShadowContentResolver.registerProviderInternal(CalendarContract.AUTHORITY, provider)
        DeviceCalendarLinksStore(compose.activity).connect(provider.calendars.single()); model.refreshDeviceSources()
        await { !model.state.value.sourcesLoading && model.state.value.deviceSources.events.size == 1 }
        return provider
    }

    @Test fun aNewDeviceEventStartsToday() {
        connect(); val source = model.state.value.deviceSources.sources.single()
        compose.runOnUiThread { model.beginProviderEdit(source.calendar, null) }
        await { model.state.value.providerEditor != null }
        assertEquals(LocalDate.now().toString(), model.state.value.providerEditor!!.draft.start.take(10))
    }

    @Test fun typedTextOfADeviceEventSurvivesAProcessRestart() {
        val provider = connect(); val source = model.state.value.deviceSources.sources.single(); val eventId = model.state.value.deviceSources.providerIds.values.single()
        compose.runOnUiThread { model.beginProviderEdit(source.calendar, eventId) }
        await { model.state.value.providerEditor != null }
        compose.onNode(hasSetTextAction() and hasText("Connected meeting")).performTextReplacement("Neuer Titel")
        provider.calendars[0] = provider.calendars[0].copy(color = 0xFF112233)
        compose.activity.viewModelStore.clear(); compose.activityRule.scenario.recreate()
        await { model.state.value.providerEditor?.eventId == eventId }
        compose.onNode(hasSetTextAction() and hasText("Neuer Titel")).assertExists()
    }

    @Test fun aDeviceEventChangedMeanwhileOpensWithItsNewValues() {
        val provider = connect(); val source = model.state.value.deviceSources.sources.single(); val eventId = model.state.value.deviceSources.providerIds.values.single()
        compose.runOnUiThread { model.beginProviderEdit(source.calendar, eventId) }
        await { model.state.value.providerEditor != null }
        compose.onNode(hasSetTextAction() and hasText("Connected meeting")).performTextReplacement("Neuer Titel")
        provider.rows[0] = provider.rows[0].copy(title = "Vom Konto verschoben")
        compose.activity.viewModelStore.clear(); compose.activityRule.scenario.recreate()
        await { model.state.value.providerEditor?.eventId == eventId }
        compose.onNode(hasSetTextAction() and hasText("Vom Konto verschoben")).assertExists()
    }

    @Test fun theDayGridShowsEveryAllDayEvent() {
        val day = LocalDate.now()
        runBlocking { listOf("Feiertag", "Geburtstag").forEach { db.events().insert(Event(title = it, start = day.atStartOfDay().toString(), end = day.plusDays(1).atStartOfDay().toString(), allDay = true)) } }
        model.settings(model.state.value.settings.copy(dayGrid = true))
        await { model.state.value.settings.dayGrid && !model.state.value.busy && model.state.value.events.size == 2 }
        compose.onNodeWithTag("nav-calendar").performClick(); compose.onNodeWithTag("view-DAY").performClick()
        await { compose.onAllNodesWithText("Geburtstag").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Feiertag").assertIsDisplayed(); compose.onNodeWithText("Geburtstag").assertIsDisplayed().performClick()
        await { compose.onAllNodesWithText("Bearbeiten").fetchSemanticsNodes().isNotEmpty() }
        model.settings(model.state.value.settings.copy(dayGrid = false)); await { !model.state.value.settings.dayGrid && !model.state.value.busy }
    }

    @Test @Config(fontScale = 2f, qualifiers = "de-rDE-w360dp-h800dp") fun searchFiltersWrapWithLargeText() {
        compose.onNodeWithTag("nav-search").performClick()
        await { compose.onAllNodesWithTag("search-scope-2").fetchSemanticsNodes().isNotEmpty() }
        val chips = (0..2).map { compose.onNodeWithTag("search-scope-$it").fetchSemanticsNode().boundsInRoot }
        assertTrue("$chips", chips[2].width > chips[1].width * .7f && chips[2].right <= compose.onRoot().fetchSemanticsNode().boundsInRoot.right)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "de-rDE-w740dp-h360dp-land")
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AuditRound18LandscapeTest {
    @get:Rule val compose = createComposeRule()

    @Test fun theLastWeekOfTheDatePickerCanBeReached() {
        compose.setContent { DatePickerDialog(LocalDate.of(2026, 12, 22), {}, {}) }
        val last = compose.onNode(hasText("31", substring = true) and hasText("Dezember", substring = true) and hasClickAction())
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).onFirst().performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 3000f) }
        compose.waitForIdle(); last.assertIsDisplayed()
    }

    @Test @Config(fontScale = 2f) fun deviceCalendarsStayReachableWithLargeText() {
        var chosen: DeviceCalendar? = null
        compose.setContent { DeviceCalendarPicker(listOf(DeviceCalendar(1, "Arbeit", "a", 0xFF112233)), false, {}, { chosen = it }, connect = true) }
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Arbeit"))
        compose.onNodeWithText("Arbeit").assertIsDisplayed().performSemanticsAction(SemanticsActions.OnClick) { it() }
        assertEquals("Arbeit", chosen?.name)
    }
}

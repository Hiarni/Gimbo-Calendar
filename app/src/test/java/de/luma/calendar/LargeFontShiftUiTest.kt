package de.luma.calendar

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import de.luma.calendar.model.*
import androidx.compose.ui.unit.sp
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.*
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = CalendarApplication::class, qualifiers = "de-rDE-w411dp-h891dp", fontScale = 2.0f)
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LargeFontShiftUiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val model get() = ViewModelProvider(compose.activity)[CalendarViewModel::class.java]
    private fun await(block: () -> Boolean) { compose.waitUntil(10000) { Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); compose.waitForIdle(); block() } }
    @Test fun shiftCodesStayInsideTheirCellsWithLargestFont() {
        await { !model.state.value.loading && model.state.value.holidaysLoaded && !model.state.value.sourcesLoading }
        model.saveShiftPlan(ShiftPresets.plan(1, ShiftPresets.models[0], LocalDate.now(), { it }, "Werk"))
        await { model.state.value.shifts.size == 1 && !model.state.value.busy }
        compose.onNodeWithTag("nav-overview").performClick()
        await { compose.onAllNodes(hasScrollToNodeAction()).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasTestTag("day-planner"))
        compose.onNodeWithTag("day-planner").onChildren().filter(hasClickAction() and !hasText("Kalender")).onFirst().performClick()
        await { compose.onAllNodesWithTag("shift-plan-1").fetchSemanticsNodes().isNotEmpty() }
        fun fits(tag: String, vararg lines: Int) { val cell = compose.onNodeWithTag(tag).fetchSemanticsNode(); val needed = with(cell.layoutInfo.density) { lines.map { it.sp.toPx() }.sum() }
            Assert.assertTrue("$tag ${cell.size.height} needed $needed", cell.layoutInfo.density.fontScale >= 1.5f && cell.size.height >= needed) }
        fits("shift-strip-1-${LocalDate.now()}", 13, 17)
        model.settings(model.state.value.settings.copy(shiftView = ShiftView(cells = ShiftCells.TIME))); await { model.state.value.settings.shiftView.cells == ShiftCells.TIME }; fits("shift-strip-1-${LocalDate.now()}", 13, 17, 11)
        compose.onNodeWithTag("shift-list").performScrollToNode(hasTestTag("shift-plan-1")); compose.onNodeWithTag("shift-edit-1").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick) { it() }
        await { compose.onAllNodesWithTag("shift-preview-${LocalDate.now()}").fetchSemanticsNodes().isNotEmpty() }; fits("shift-preview-${LocalDate.now()}", 13, 17)
    }
}

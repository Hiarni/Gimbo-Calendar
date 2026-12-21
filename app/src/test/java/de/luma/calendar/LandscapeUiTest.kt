package de.luma.calendar

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import kotlinx.coroutines.Job
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = CalendarApplication::class, qualifiers = "de-rDE-w740dp-h360dp-land-420dpi")
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LandscapeUiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val model get() = androidx.lifecycle.ViewModelProvider(compose.activity)[CalendarViewModel::class.java]
    private fun await(block: () -> Boolean) { compose.waitUntil(15000) { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); compose.waitForIdle(); block() } }
    private fun click(tag: String) = compose.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick) { it() }
    private fun top(tag: String) = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.top
    @Before fun ready() {
        compose.activity.getSharedPreferences("ui", 0).edit().putBoolean("setup-hidden", true).commit()
        await { !model.state.value.loading && model.state.value.holidaysLoaded }
    }
    @After fun cleanup() { (compose.activity.application as CalendarApplication).scope.coroutineContext[Job]?.cancel() }

    @Test fun inputDialogsOpenOnLowScreens() {
        click("nav-tasks"); click("notebook-tasks-tab"); click("task-add")
        await { compose.onAllNodesWithText("Titel").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Titel").assertExists()
    }

    @Test fun monthFitsTheHeightAndRailStaysInPlace() {
        click("nav-calendar"); click("view-MONTH")
        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val days = compose.onAllNodes(SemanticsMatcher("day cell") { node -> node.config.getOrElseNullable(SemanticsProperties.TestTag) { null }?.startsWith("calendar-day-") == true }).fetchSemanticsNodes()
        assertTrue(days.size >= 28)
        assertTrue(days.maxOf { it.boundsInRoot.bottom } <= root.bottom)
        val calendar = top("nav-overview")
        click("nav-tasks"); assertEquals(calendar, top("nav-overview"), 0.5f)
        click("nav-settings"); assertEquals(calendar, top("nav-overview"), 0.5f)
    }

    @Test fun contentStaysOutOfTheCameraCutout() {
        val cutout = (32 * compose.activity.resources.displayMetrics.density).toInt()
        fun apply(left: Boolean) {
            val insets = WindowInsetsCompat.Builder().setInsets(WindowInsetsCompat.Type.displayCutout(), Insets.of(if (left) cutout else 0, 0, if (left) 0 else cutout, 0)).build()
            compose.runOnUiThread { ViewCompat.dispatchApplyWindowInsets(compose.activity.window.decorView, insets) }
            compose.waitForIdle()
        }
        click("nav-calendar")
        apply(left = true)
        assertTrue(compose.onNodeWithTag("rail-create").fetchSemanticsNode().boundsInRoot.left >= cutout)
        apply(left = false)
        val width = compose.onRoot().fetchSemanticsNode().boundsInRoot.right
        assertTrue(compose.onNodeWithTag("nav-search").fetchSemanticsNode().boundsInRoot.right <= width - cutout)
    }
}

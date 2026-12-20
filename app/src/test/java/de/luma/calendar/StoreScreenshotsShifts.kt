package de.luma.calendar

import android.graphics.Bitmap
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import de.luma.calendar.i18n.text
import de.luma.calendar.model.*
import de.luma.calendar.ui.*
import kotlinx.coroutines.Job
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import java.io.File
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = CalendarApplication::class, qualifiers = "de-rDE-w411dp-h891dp-night-420dpi")
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StoreScreenshotsShifts {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val model get() = ViewModelProvider(compose.activity)[CalendarViewModel::class.java]
    private val today = LocalDate.now()
    private val output = File("build/preview")
    private fun await(block: () -> Boolean) { compose.waitUntil(15000) { Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); compose.waitForIdle(); block() } }
    private fun settle() { repeat(4) { compose.mainClock.advanceTimeBy(1000); Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); compose.waitForIdle() } }
    private fun capture(name: String, view: android.view.View = compose.activity.window.decorView) {
        settle(); output.mkdirs()
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(android.graphics.Canvas(bitmap)) }
        File(output, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    @After fun cleanup() { (compose.activity.application as CalendarApplication).scope.coroutineContext[Job]?.cancel() }

    private fun plans(): List<ShiftPlan> {
        await { !model.state.value.loading }
        val translate = { s: String -> compose.activity.text(s) }
        val regie = ShiftBreak(translate("Regie"), today.minusDays(today.dayOfWeek.value - 1L).plusWeeks(2).toString(), 3, ShiftEvery.MONTHS, 21, listOf("R", "R", "R", "R", "R", "X", "X"), byWeekday = true, position = 3)
        val base = ShiftPresets.plan(1, ShiftPresets.models[0], today.minusDays(4), translate, "Team A")
        val team = base.copy(types = base.types + ShiftPresets.types.getValue("R").copy(name = translate("Regie")), breaks = listOf(regie), target = 160 * 60)
            .withDays(today.plusDays(1), today.plusDays(1), "U", translate).checked()
        return listOf(team, ShiftPresets.plan(2, ShiftPresets.models[4], today.minusDays(2), translate, "Partner"))
    }

    private fun show(plans: List<ShiftPlan>, dark: Boolean) {
        val look = model.state.value.settings.copy(theme = if (dark) ThemeMode.DARK else ThemeMode.LIGHT)
        compose.runOnUiThread { compose.activity.setContent { GimboTheme(look) { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { val state by model.state.collectAsState(); ShiftPlanner(state.copy(shifts = plans), model) {} } } } }
        compose.waitForIdle()
    }

    @Test fun shiftPages() {
        val plans = plans()
        show(plans, true); capture("s1-schicht-uebersicht")
        compose.onNodeWithTag("shift-strip-1-$today").performSemanticsAction(SemanticsActions.OnClick) { it() }
        settle(); capture("s5-schicht-tag", org.robolectric.shadows.ShadowDialog.getLatestDialog().window!!.decorView)
        compose.onNodeWithText("Schließen").performSemanticsAction(SemanticsActions.OnClick) { it() }
        compose.onNodeWithTag("shift-edit-1").performSemanticsAction(SemanticsActions.OnClick) { it() }
        compose.waitForIdle(); capture("s2-schicht-editor")
        compose.onNodeWithTag("shift-editor").performScrollToNode(hasTestTag("shift-fold-types"))
        compose.onNodeWithTag("shift-fold-types").performSemanticsAction(SemanticsActions.OnClick) { it() }
        capture("s3-schicht-editor-unten")
        show(plans, false); capture("s4-schicht-hell")
    }

    @Config(qualifiers = "de-rDE-w891dp-h411dp-land-420dpi")
    @Test fun shiftEditorLandscape() {
        show(plans(), false)
        compose.onNodeWithTag("shift-edit-1").performSemanticsAction(SemanticsActions.OnClick) { it() }
        compose.waitForIdle(); capture("s6-schicht-quer")
    }
}

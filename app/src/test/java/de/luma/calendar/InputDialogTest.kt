package de.luma.calendar

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
import de.luma.calendar.model.AppSettings
import de.luma.calendar.ui.*
import org.junit.Assert.*
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "de-rDE-w411dp-h891dp-port")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class InputDialogTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Composable private fun Content() = GimboTheme(AppSettings()) {
        InputDialog({}, title = { Text("Lohnänderung eintragen") }, text = {
            var text by rememberSaveable { mutableStateOf("") }
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Gilt ab dem gewählten Tag. Frühere Monate behalten ihren Lohn."); AssistChip({}, { Text("Gilt ab 1. Jan. 2027") })
                OutlinedTextField(text, { text = it }, Modifier.testTag("field"), label = { Text("Stundenlohn") }, singleLine = true)
            }
        }, confirmButton = { TextButton({}) { Text("Übernehmen") } }, dismissButton = { TextButton({}) { Text("Abbrechen") } })
    }

    private fun show() { compose.runOnUiThread { compose.activity.setContent { Content() } }; compose.waitForIdle() }

    private fun keyboard(height: Int) {
        compose.runOnUiThread {
            val view = ShadowDialog.getLatestDialog().window!!.decorView
            val pixels = (height * view.resources.displayMetrics.density).toInt()
            view.dispatchApplyWindowInsets(WindowInsetsCompat.Builder().setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, pixels)).setVisible(WindowInsetsCompat.Type.ime(), pixels > 0).build().toWindowInsets())
        }
        compose.waitForIdle()
    }

    private fun turn(to: String) { RuntimeEnvironment.setQualifiers(to); compose.activityRule.scenario.recreate(); show() }

    @Test fun rotatingKeepsWhatWasTyped() {
        show(); compose.onNodeWithTag("field").performTextInput("21")
        try {
            turn("+w891dp-h411dp-land"); assertEquals(411, compose.activity.resources.configuration.screenHeightDp)
            compose.onNodeWithTag("field").assertTextContains("21")
            turn("+w411dp-h891dp-port"); compose.onNodeWithTag("field").assertTextContains("21")
        } finally { RuntimeEnvironment.setQualifiers("+w411dp-h891dp-port") }
    }

    @Test @Config(qualifiers = "de-rDE-w891dp-h411dp-land") fun fieldAndButtonsStayAboveTheKeyboardInLandscape() {
        show(); compose.onNodeWithText("Lohnänderung eintragen").assertIsDisplayed()
        compose.onNodeWithTag("field").performScrollTo().performClick(); compose.onNodeWithTag("field").performTextInput("21")
        keyboard(250)
        compose.onNodeWithText("Lohnänderung eintragen").assertDoesNotExist()
        val field = compose.onNodeWithTag("field").assertIsFocused().assertTextContains("21").getBoundsInRoot(); assertTrue("$field", field.bottom - field.top >= 48.dp)
        listOf("Übernehmen", "Abbrechen").forEach { compose.onNodeWithText(it).assertIsDisplayed() }
        keyboard(0); compose.onNodeWithText("Lohnänderung eintragen").assertIsDisplayed(); compose.onNodeWithTag("field").assertTextContains("21")
    }

    private fun places(own: Boolean, field: Dp, save: String): List<DpRect> {
        val title: @Composable () -> Unit = { Text("Eigene Erinnerung") }
        val text: @Composable () -> Unit = { OutlinedTextField("5", {}, Modifier.width(field).testTag("field"), label = { Text("Vorlauf") }) }
        val confirm: @Composable () -> Unit = { TextButton({}, Modifier.testTag("save")) { Text(save) } }
        val dismiss: @Composable () -> Unit = { TextButton({}, Modifier.testTag("cancel")) { Text("Abbrechen") } }
        compose.runOnUiThread { compose.activity.setContent { key(own, field, save) { GimboTheme(AppSettings()) {
            if (own) InputDialog({}, title = title, text = text, confirmButton = confirm, dismissButton = dismiss)
            else AlertDialog({}, confirm, Modifier.safeDrawingPadding().padding(24.dp).widthIn(max = 560.dp), dismiss, title = title, text = text, properties = FieldDialog)
        } } } }
        compose.waitForIdle()
        return listOf(compose.onNodeWithText("Eigene Erinnerung"), compose.onNodeWithTag("field"), compose.onNodeWithTag("save"), compose.onNodeWithTag("cancel")).map { it.getBoundsInRoot() }
    }

    private fun same() = listOf(200.dp to "Hinzufügen", 2000.dp to "Hinzufügen", 200.dp to "Alle gewählten Erinnerungen jetzt hinzufügen").forEach { (field, save) ->
        val before = places(false, field, save); val now = places(true, field, save)
        before.zip(now).forEachIndexed { i, (a, b) -> assertTrue("$field $save $i: $a $b", listOf(a.left - b.left, a.top - b.top, a.right - b.right, a.bottom - b.bottom).all { it.value in -1f..1f }) }
    }

    @Test fun phoneLooksLikeTheStandardDialog() = same()

    @Test @Config(qualifiers = "de-rDE-w1280dp-h800dp-land") fun tabletLooksLikeTheStandardDialog() = same()

    @Test fun uprightKeepsTheTitleAndTheButtonOrder() {
        show(); keyboard(300); compose.onNodeWithText("Lohnänderung eintragen").assertIsDisplayed()
        val save = compose.onNodeWithText("Übernehmen").getBoundsInRoot(); val cancel = compose.onNodeWithText("Abbrechen").getBoundsInRoot()
        assertTrue("$cancel $save", cancel.right < save.left && cancel.top == save.top)
    }
}

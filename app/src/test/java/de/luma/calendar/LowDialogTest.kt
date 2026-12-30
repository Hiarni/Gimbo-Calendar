package de.luma.calendar

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import de.luma.calendar.model.AppSettings
import de.luma.calendar.ui.*
import org.junit.Assert.*
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "de-rDE-w891dp-h411dp-land")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LowDialogTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun fieldAndButtonsStayVisibleAboveTheKeyboardInLandscape() {
        var typing by mutableStateOf(false); var scale by mutableFloatStateOf(1f)
        compose.setContent { GimboTheme(AppSettings()) { CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, scale)) {
            var text by remember { mutableStateOf("") }
            Box(Modifier.size(608.dp, if (typing) 165.dp else 360.dp)) {
                LowDialog(typing, { Text("Lohnänderung eintragen") }, {
                    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Gilt ab dem gewählten Tag. Frühere Monate behalten ihren Lohn."); AssistChip({}, { Text("Gilt ab 1. Jan. 2027") })
                        OutlinedTextField(text, { text = it }, Modifier.testTag("field"), label = { Text("Stundenlohn") }, singleLine = true)
                    }
                }, { TextButton({}) { Text("Übernehmen") } }, { TextButton({}) { Text("Abbrechen") } })
            }
        } } }
        compose.onNodeWithText("Lohnänderung eintragen").assertIsDisplayed()
        compose.onNodeWithTag("field").performScrollTo().performClick(); compose.onNodeWithTag("field").performTextInput("21")
        listOf(1f, 1.3f, 1.6f).forEach { size ->
            compose.runOnIdle { scale = size; typing = false }; compose.waitForIdle(); compose.onNodeWithTag("field").performScrollTo().performClick()
            compose.runOnIdle { typing = true }; compose.waitForIdle()
            compose.onNodeWithText("Lohnänderung eintragen").assertDoesNotExist()
            compose.onNodeWithTag("field").assertIsFocused().assertTextContains("21")
            val shown = compose.onNodeWithTag("field").getBoundsInRoot(); assertTrue("$size: $shown", (shown.bottom - shown.top) >= 48.dp)
            listOf("Übernehmen", "Abbrechen").forEach { label -> val button = compose.onNodeWithText(label).assertIsDisplayed().getUnclippedBoundsInRoot(); assertTrue("$size $label: $button", button.bottom <= 165.dp) }
        }
        compose.runOnIdle { scale = 1f; typing = false }; compose.onNodeWithText("Lohnänderung eintragen").assertIsDisplayed(); compose.onNodeWithTag("field").assertTextContains("21")
    }
}

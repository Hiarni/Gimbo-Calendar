package de.luma.calendar

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.lifecycle.Lifecycle
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ZoneResumeUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val original = TimeZone.getDefault()
    @After fun reset() { TimeZone.setDefault(original) }

    @Test fun returningToTheAppPicksUpANewTimeZone() {
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Berlin"))
        compose.setContent { Text(de.luma.calendar.ui.rememberZone().id) }
        compose.onNodeWithText("Europe/Berlin").assertExists()
        compose.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        compose.waitForIdle()
        compose.onNodeWithText("America/New_York").assertExists()
    }
}

package de.luma.calendar

import android.Manifest
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import de.luma.calendar.reminders.Notices
import de.luma.calendar.ui.settingsRequest
import kotlinx.coroutines.Job
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = CalendarApplication::class, qualifiers = "de-rDE")
class NoticesUiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private fun await(block: () -> Boolean) { compose.waitUntil(10000) { compose.waitForIdle(); block() } }
    private fun shown(tag: String) = compose.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private val backup get() = compose.activity.getSharedPreferences("auto-backup", 0)

    @Before fun setUp() {
        Shadows.shadowOf(compose.activity.application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        compose.activity.getSharedPreferences("notices", 0).edit().clear().commit()
    }
    @After fun cleanup() {
        backup.edit().clear().commit()
        compose.runOnUiThread { Notices.refresh(compose.activity) }
        (compose.activity.application as CalendarApplication).scope.coroutineContext[Job]?.cancel()
    }

    @Test fun aProblemShowsARedDotOnTheGearAndItsGroupAndANoticeTapOpensTheGroup() {
        compose.onNodeWithTag("nav-calendar").performClick()
        compose.runOnUiThread { Notices.refresh(compose.activity) }
        assertTrue(!shown("problem-badge"))
        backup.edit().putString("folder", "content://com.android.externalstorage.documents/tree/primary%3ABackup").putBoolean("failed", true).commit()
        compose.runOnUiThread { Notices.refresh(compose.activity) }
        await { shown("problem-badge") }
        compose.onNodeWithTag("nav-settings").performClick()
        await { shown("attention-backup") }
        assertTrue(!shown("attention-look"))
        compose.onNodeWithText("Letzte automatische Sicherung fehlgeschlagen").assertExists()
        compose.onNodeWithTag("nav-calendar").performClick()
        compose.runOnUiThread { settingsRequest.value = "reminders" }
        compose.onNodeWithTag("nav-settings").performClick()
        compose.onNodeWithTag("settings-list").performScrollToNode(hasTestTag("notice-update"))
        Notices.Kind.entries.forEach { compose.onNodeWithTag("notice-${it.key}").assertExists() }
    }

    @Test fun everySettingHasOnePlaceAndRequestedGroupsScrollIntoView() {
        compose.runOnUiThread { settingsRequest.value = "about" }
        compose.onNodeWithTag("nav-settings").performClick()
        await { compose.onAllNodesWithTag("update-keep-file").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("settings-group-about").assertIsDisplayed()
        listOf("Schulferien anzeigen" to "holidays", "ZIP-Sicherung mit Anhängen speichern" to "backup", "Aufgaben exportieren (.ics)" to "transfer", "Schichten auch in Agenda und Suche" to "shifts", "Nach rechts wischen" to "tasks").forEach { (label, group) ->
            compose.runOnUiThread { settingsRequest.value = group }
            await { compose.onAllNodesWithText(label).fetchSemanticsNodes().size == 1 }
            compose.onNodeWithTag("settings-group-$group").assertIsDisplayed()
        }
    }

    @Test fun settingsAskForThePasswordWhenTheBackupKeyIsMissing() {
        backup.edit().putString("folder", "content://com.android.externalstorage.documents/tree/primary%3ABackup").putBoolean("failed", true).putBoolean("key-missing", true).commit()
        compose.runOnUiThread { settingsRequest.value = Notices.Kind.BACKUP.section }
        compose.onNodeWithTag("nav-settings").performClick()
        await { compose.onAllNodesWithText("Bitte das Passwort neu setzen", substring = true).fetchSemanticsNodes().isNotEmpty() }
        assertTrue(compose.onAllNodesWithText("Bitte den Ordner neu wählen", substring = true).fetchSemanticsNodes().isEmpty())
    }
}

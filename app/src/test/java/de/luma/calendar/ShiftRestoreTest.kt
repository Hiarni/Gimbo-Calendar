package de.luma.calendar

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ApplicationProvider
import de.luma.calendar.data.*
import de.luma.calendar.model.*
import kotlinx.coroutines.cancel
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = CalendarApplication::class, qualifiers = "de-rAT-w411dp-h891dp")
@LooperMode(LooperMode.Mode.PAUSED)
class ShiftRestoreTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<CalendarApplication>()
    private val today = LocalDate.now()
    private fun wait(block: () -> Unit) { var tries = 0; while (true) try { Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); block(); return } catch (e: Throwable) { if (tries++ > 200) throw e; Thread.sleep(50) } }
    private fun click(tag: String, list: String? = null) { wait { list?.let { compose.onNodeWithTag(it).performScrollToNode(hasTestTag(tag)) }; compose.onNodeWithTag(tag).assertExists() }; compose.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick) { it() }; compose.waitForIdle() }
    private fun plan(id: Long, name: String) = ShiftPlan(id, name, listOf(ShiftType("F", "Früh", "F", 0xFFF2B33D, "06:00", "14:00")), listOf("F"), today.minusDays(4100).toString(), pay = ShiftPay(wage = 2000))
    @After fun cleanup() { app.scope.cancel(); ShiftStore(app).write(emptyList()); SettingsStore(app).write(AppSettings()) }

    @Test fun aHugePlanFitsTheSavedStateAndItsHelpStaysWithIt() {
        val days = (0L until 4000).associate { today.minusDays(it).toString() to ShiftRecord("06:00", "14:00", note = "Notiz zu diesem Tag mit etwas mehr Text $it") }
        ShiftStore(app).write(listOf(plan(1, "Werk").copy(records = days), plan(2, "Zweitjob"))); SettingsStore(app).write(AppSettings(shiftNav = true))
        val first = Robolectric.buildActivity(MainActivity::class.java).setup(); click("nav-shifts"); click("shift-edit-1", "shift-list")
        click("shift-fold-pay", "shift-editor"); click("shift-pay-guide", "shift-editor"); wait { compose.onNodeWithTag("shift-guide-next").assertExists() }
        val bundle = android.os.Bundle(); first.pause().stop().saveInstanceState(bundle); val parcel = android.os.Parcel.obtain(); parcel.writeBundle(bundle); assertTrue("${parcel.dataSize()}", parcel.dataSize() in 1_000..400_000)
        parcel.setDataPosition(0); val stored = parcel.readBundle(javaClass.classLoader); parcel.recycle(); first.destroy()
        val second = Robolectric.buildActivity(MainActivity::class.java).setup(stored); click("shift-edit-2", "shift-list"); wait { compose.onNodeWithTag("shift-editor").assertExists() }; compose.onNodeWithTag("shift-guide-next").assertDoesNotExist()
        second.pause().stop().destroy()
    }
}

package de.luma.calendar

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import de.luma.calendar.data.*
import de.luma.calendar.model.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class BackupMissingAttachmentTest {
    private lateinit var db: CalendarDatabase
    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    @Before fun setup() { db = CalendarDatabase.memoryBuilder(context).build() }
    @After fun close() { db.close() }

    @Test fun aMissingAttachmentFileIsLeftOutInsteadOfStoppingTheBackup() = runBlocking {
        val id = db.events().insert(Event(title = "Arzt", start = "2027-01-12T09:00", end = "2027-01-12T10:00"))
        db.integrations().attach(EventAttachment(java.util.UUID.randomUUID().toString(), id, "gone.pdf", "application/pdf", 6))
        val out = ByteArrayOutputStream()
        assertEquals(1, AttachmentArchive.write(context, out, db))
        val read = AttachmentArchive.read(ByteArrayInputStream(out.toByteArray()))
        try { assertEquals(0, read.attachments.size) } finally { read.discard() }
    }
}

class ShiftTypeUseTest {
    @Test fun aTypeUsedOnlyInDayChangesCountsAsUsed() {
        val early = ShiftType("F", "Früh", "F", 0xFF4C8BF5, "06:00", "14:00"); val leave = ShiftType("U", "Urlaub", "U", 0xFF7BC67B, null, null, off = true)
        val plan = ShiftPlan(1, "Plan", listOf(early, leave), listOf("F"), "2027-01-04", overrides = mapOf("2027-01-05" to "U", "2027-01-06" to "U"))
        assertEquals(2, de.luma.calendar.ui.shiftTypeDays(plan, "U"))
        assertEquals(0, de.luma.calendar.ui.shiftTypeDays(plan, "F"))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class AlarmBudgetStarvedTest {
    @Test fun eventsLeftWithoutSlotsAreNoticedOnceTasksFreeThem() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val now = java.time.Instant.now(); val budget = de.luma.calendar.reminders.AlarmBudget
        budget.plan(context, "extras", List(460) { now.plusSeconds(3600L * (it + 1)) }) { it }
        assertEquals(0, budget.plan(context, "events", listOf(now.plusSeconds(3600L * 600))) { it }.size)
        assertFalse(budget.starved(context, "events", now))
        budget.plan(context, "extras", List(440) { now.plusSeconds(3600L * (it + 1)) }) { it }
        assertTrue(budget.starved(context, "events", now))
    }
}

class SourceReloadTest {
    @Test fun deviceCalendarsAreReadAgainOnlyWhileTheAppIsShown() {
        val day = java.time.LocalDate.of(2027, 1, 12)
        assertTrue(sourceReloadNeeded(null, null, 1L, day, false))
        assertFalse(sourceReloadNeeded(day, 1L, 2L, day, false))
        assertTrue(sourceReloadNeeded(day, 1L, 2L, day, true))
        assertFalse(sourceReloadNeeded(day, 2L, 2L, day.plusMonths(1), true))
        assertTrue(sourceReloadNeeded(day, 2L, 2L, day.plusMonths(3), true))
    }
}

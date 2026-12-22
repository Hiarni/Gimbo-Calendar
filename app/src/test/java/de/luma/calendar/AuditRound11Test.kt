package de.luma.calendar

import android.app.AlarmManager
import android.app.Application
import androidx.test.core.app.ApplicationProvider
import de.luma.calendar.data.CalendarDatabase
import de.luma.calendar.model.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class AuditRound11Test {
    @Test fun departureRemindersAreScheduledAfterASubscriptionSync() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val db = CalendarDatabase.get(context)
        val next = ZonedDateTime.now().plusDays(1).withHour(10).truncatedTo(ChronoUnit.HOURS)
        val id = db.events().insert(Event(title = "Abo-Termin", start = next.toLocalDateTime().toString(), end = next.plusHours(1).toLocalDateTime().toString(), zone = next.zone.id))
        db.integrations().travel(TravelPlan(id, 30, 10))
        de.luma.calendar.integrations.synced(context)
        @Suppress("DEPRECATION") val travel = Shadows.shadowOf(context.getSystemService(AlarmManager::class.java)).scheduledAlarms
            .filter { Shadows.shadowOf(it.operation).savedIntent.getStringExtra("kind") == "travel" }
        assertEquals(listOf(next.toInstant().minusSeconds(2400).toEpochMilli()), travel.map { it.triggerAtTime })
    }
}

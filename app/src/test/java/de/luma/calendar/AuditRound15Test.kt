package de.luma.calendar

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import de.luma.calendar.data.CalendarDatabase
import de.luma.calendar.model.Event
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = CalendarApplication::class)
class AuditRound15Test {
    private val context get() = ApplicationProvider.getApplicationContext<Application>()

    @Test fun savingAnEventQueuesARebuildThatSurvivesTheProcess(): Unit = runBlocking {
        val work = androidx.work.WorkManager.getInstance(context)
        fun queued() = work.getWorkInfosForUniqueWork(de.luma.calendar.reminders.ReminderRepair.SOON).get().any { !it.state.isFinished }
        assertFalse(queued())
        val day = LocalDate.now().plusDays(1)
        kotlinx.coroutines.withTimeout(15000) {
            var round = 0
            while (!queued()) {
                if (round++ % 50 == 0) CalendarDatabase.get(context).events().insert(Event(title = "Zahnarzt", start = day.atTime(10, 0).toString(), end = day.atTime(11, 0).toString(), reminderMinutes = 30))
                Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); kotlinx.coroutines.delay(20)
            }
        }
        (context as CalendarApplication).scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
    }
}

package de.luma.calendar

import android.content.Intent
import android.os.Bundle
import android.os.Parcel
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29, 35], application = CalendarApplication::class)
class AuditRound14Test {
    @Test fun aFailedUpdateCheckDoesNotPostponeTheNextAutomaticCheck() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        Updater.check(app) { throw java.io.IOException("offline") }
        assertEquals(0L, Updater.lastChecked(app))
        assertTrue(Updater.state is UpdateState.Failed)
        Updater.check(app) { null }
        assertTrue(Updater.lastChecked(app) > 0)
        assertEquals(UpdateState.UpToDate, Updater.state)
    }
}

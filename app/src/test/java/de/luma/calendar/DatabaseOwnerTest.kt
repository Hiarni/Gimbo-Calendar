package de.luma.calendar

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import androidx.test.core.app.ApplicationProvider
import de.luma.calendar.data.CalendarDatabase
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = CalendarApplication::class)
class DatabaseOwnerTest {
    @Test fun aLateCallFromAnotherAppInstanceDoesNotReplaceTheDatabase() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val database = CalendarDatabase.get(app)
        val stranger = object : ContextWrapper(app) { override fun getApplicationContext(): Context = this }
        val other = CalendarDatabase.get(stranger)
        assertNotSame(database, other)
        other.close()
        assertSame(database, CalendarDatabase.get(app))
    }
}

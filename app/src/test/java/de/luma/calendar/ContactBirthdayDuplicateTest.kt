package de.luma.calendar

import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.ContactsContract
import androidx.test.core.app.ApplicationProvider
import de.luma.calendar.integrations.ContactBirthdays
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ContactBirthdayDuplicateTest {
    private class Provider(val rows: List<Pair<Long, String>>) : ContentProvider() {
        override fun onCreate() = true
        override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor =
            MatrixCursor(projection!!).apply { rows.forEach { (id, date) -> val values = mapOf<String, Any>(ContactsContract.Data.CONTACT_ID to id, ContactsContract.Data.DISPLAY_NAME to "Anna", ContactsContract.CommonDataKinds.Event.START_DATE to date); addRow(projection.map { values[it] }.toTypedArray<Any?>()) } }
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = error("Read-only")
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = error("Read-only")
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = error("Read-only")
    }

    @Test fun sameContactWithAndWithoutYearGivesOneBirthdayWithAge() {
        ShadowContentResolver.registerProviderInternal(ContactsContract.AUTHORITY, Provider(listOf(12L to "--05-12", 12L to "1980-05-12", 13L to "--05-12")))
        val events = ContactBirthdays.read(ApplicationProvider.getApplicationContext<Application>().contentResolver).events
        assertEquals(listOf(1980, null), events.map { it.birthYear })
        assertEquals(listOf(1L, 2L), events.map { it.id })
    }
}

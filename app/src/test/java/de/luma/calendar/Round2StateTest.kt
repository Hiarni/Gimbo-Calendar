package de.luma.calendar

import android.Manifest
import android.accounts.Account
import android.app.Application
import android.content.*
import de.luma.calendar.integrations.SyncRequest
import android.database.*
import android.net.Uri
import android.provider.CalendarContract
import android.provider.OpenableColumns
import androidx.test.core.app.ApplicationProvider
import de.luma.calendar.integrations.*
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*
import org.robolectric.shadows.ShadowContentResolver
import java.time.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
@LooperMode(LooperMode.Mode.PAUSED)
class Round2StateTest {
    private val context: Application get() = ApplicationProvider.getApplicationContext()
    private class ShareProvider : ContentProvider() {
        val files = mapOf("photo" to ("image/jpeg" to 5L * 1024 * 1024), "camera" to ("image/jpeg" to 20L * 1024 * 1024), "bitmap" to ("image/bmp" to 1000L), "unknown" to (null to 1000L), "unsized" to ("application/pdf" to null))
        override fun onCreate() = true
        override fun getType(uri: Uri) = files[uri.lastPathSegment]?.first
        override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor =
            MatrixCursor(arrayOf(OpenableColumns.SIZE)).apply { addRow(arrayOf<Any?>(files[uri.lastPathSegment]?.second)) }
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
    }
    private class StatusProvider : ContentProvider() {
        data class Row(val id: Long, val title: String, val status: Int?, val self: Int?)
        val rows = listOf(Row(1, "Confirmed", CalendarContract.Events.STATUS_CONFIRMED, CalendarContract.Attendees.ATTENDEE_STATUS_ACCEPTED), Row(2, "Cancelled", CalendarContract.Events.STATUS_CANCELED, null),
            Row(3, "Declined", CalendarContract.Events.STATUS_CONFIRMED, CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED), Row(4, "Without status", null, null), Row(5, "Tentative", CalendarContract.Events.STATUS_TENTATIVE, CalendarContract.Attendees.ATTENDEE_STATUS_TENTATIVE))
        override fun onCreate() = true
        override fun getType(uri: Uri): String? = null
        override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
            val p = projection!!; val cursor = MatrixCursor(p)
            val start = LocalDate.now().atTime(9, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            rows.forEach { r ->
                val values = mapOf(CalendarContract.Instances.EVENT_ID to r.id, CalendarContract.Instances.TITLE to r.title, CalendarContract.Instances.BEGIN to start, CalendarContract.Instances.END to start + 3600000,
                    CalendarContract.Instances.ALL_DAY to 0, CalendarContract.Instances.EVENT_TIMEZONE to ZoneId.systemDefault().id, CalendarContract.Instances.STATUS to r.status, CalendarContract.Instances.SELF_ATTENDEE_STATUS to r.self)
                cursor.addRow(p.map { values[it] }.toTypedArray<Any?>())
            }
            return cursor
        }
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
    }
    @Before fun setup() {
        context.getSharedPreferences("device-calendar-links", 0).edit().clear().commit()
        context.getSharedPreferences("shared-calendar-settings", 0).edit().clear().commit()
        Shadows.shadowOf(context).grantPermissions(Manifest.permission.READ_CALENDAR)
    }
    @Test fun sharedFilesAreCheckedForTypeAndSizeBeforeTheEditorKeepsThem() {
        ShadowContentResolver.registerProviderInternal("test.share", ShareProvider())
        fun problem(name: String) = sharedFileProblem(context, Uri.parse("content://test.share/$name"))
        assertNull(problem("photo"))
        assertEquals("Die Datei ist zu groß.", problem("camera"))
        assertEquals("Nur Bilder, PDF und Textdateien sind erlaubt.", problem("bitmap"))
        assertEquals("Nicht unterstützter Dateityp.", problem("unknown"))
        assertNull(problem("unsized"))
    }
    @Test fun cancelledAndDeclinedProviderEventsAreSkipped() {
        ShadowContentResolver.registerProviderInternal(CalendarContract.AUTHORITY, StatusProvider())
        val calendar = DeviceCalendar(7, "Work", "work@example.test", 0xFF9DCBEA, "calendar.test")
        val today = LocalDate.now()
        assertEquals(listOf("Confirmed", "Without status", "Tentative"), DeviceCalendars.snapshot(context.contentResolver, calendar, today, today.plusDays(2)).events.map { it.title })
        assertEquals(3, DeviceCalendars.read(context.contentResolver, calendar, today, today.plusDays(2)).first.size)
    }
    @Test fun backgroundSyncIsNotManualAndRespectsTheAccountAutoSyncSetting() {
        val provider = MutableCalendarProvider()
        ShadowContentResolver.registerProviderInternal(CalendarContract.AUTHORITY, provider)
        val calendar = provider.calendars.single()
        val account = Account(calendar.account, calendar.accountType)
        ShadowContentResolver.setSyncAdapterTypes(arrayOf(SyncAdapterType(CalendarContract.AUTHORITY, calendar.accountType, true, true)))
        ContentResolver.setMasterSyncAutomatically(true)
        ContentResolver.setSyncAutomatically(account, CalendarContract.AUTHORITY, false)
        assertEquals(SyncRequest.UNAVAILABLE, SharedCalendars.requestSync(context, calendar, manual = false))
        assertEquals(0, ShadowContentResolver.getStatus(account, CalendarContract.AUTHORITY, true).syncRequests)
        assertEquals(SyncRequest.REQUESTED, SharedCalendars.requestSync(context, calendar))
        assertTrue(ShadowContentResolver.getStatus(account, CalendarContract.AUTHORITY).syncExtras.getBoolean(ContentResolver.SYNC_EXTRAS_MANUAL))
        ContentResolver.setSyncAutomatically(account, CalendarContract.AUTHORITY, true)
        assertEquals(SyncRequest.REQUESTED, SharedCalendars.requestSync(context, calendar, manual = false))
        val status = ShadowContentResolver.getStatus(account, CalendarContract.AUTHORITY)
        assertEquals(2, status.syncRequests)
        assertFalse(status.syncExtras.getBoolean(ContentResolver.SYNC_EXTRAS_MANUAL)); assertFalse(status.syncExtras.getBoolean(ContentResolver.SYNC_EXTRAS_EXPEDITED))
    }
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test fun returningToForegroundOnlyReloadsWhenTheObserverRegistrationChanges() = runTest {
        val provider = MutableCalendarProvider()
        ShadowContentResolver.registerProviderInternal(CalendarContract.AUTHORITY, provider)
        var widgetUpdates = 0
        val connections = DeviceCalendarConnections(context, backgroundScope) { widgetUpdates++ }
        try {
            connections.connect(provider.calendars.single()); runCurrent()
            val revision = connections.revision.value; val updates = widgetUpdates
            connections.foreground(true)
            advanceTimeBy(95000); runCurrent()
            assertEquals(revision, connections.revision.value); assertEquals(updates, widgetUpdates)
            Shadows.shadowOf(context).denyPermissions(Manifest.permission.READ_CALENDAR)
            advanceTimeBy(95000); runCurrent()
            assertEquals(revision, connections.revision.value)
            connections.foreground(false); connections.foreground(true); runCurrent()
            assertEquals(revision + 1, connections.revision.value)
            connections.foreground(false); connections.foreground(true); runCurrent()
            assertEquals(revision + 1, connections.revision.value)
            connections.foreground(false)
        } finally { connections.close() }
    }
}

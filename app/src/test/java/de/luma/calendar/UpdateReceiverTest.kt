package de.luma.calendar

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = CalendarApplication::class)
class UpdateReceiverTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val manager get() = context.getSystemService(NotificationManager::class.java)
    private val info = UpdateInfo("9.9.9", "https://github.com/Hiarni/Gimbo-Calendar/releases/download/v9.9.9/Gimbo-Calendar-9.9.9.apk", 1, emptyList())
    private fun receive(status: Int, confirm: Intent? = null, session: Int = -1) =
        Updater.UpdateReceiver().onReceive(context, Intent().putExtra(PackageInstaller.EXTRA_STATUS, status).putExtra(PackageInstaller.EXTRA_SESSION_ID, session).apply { confirm?.let { putExtra(Intent.EXTRA_INTENT, it) } })

    @Before fun setUp() {
        (context.applicationContext as CalendarApplication).scope.cancel()
        Shadows.shadowOf(context.applicationContext as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        manager.cancelAll()
        Updater.session = -1
    }

    @Test fun confirmationAlsoArrivesAsNotificationWhenTheAppIsInTheBackground() {
        Updater.state = UpdateState.Installing(info)
        receive(PackageInstaller.STATUS_PENDING_USER_ACTION, Intent("android.content.pm.action.CONFIRM_INSTALL"))
        assertEquals(UpdateState.Available(info), Updater.state)
        assertNotNull(Shadows.shadowOf(manager).getNotification("luma://notice/update", 2))
    }

    @Test fun abortedInstallationReportsFailureAndKeepsTheUpdate() {
        Updater.state = UpdateState.Installing(info)
        receive(PackageInstaller.STATUS_PENDING_USER_ACTION, Intent("android.content.pm.action.CONFIRM_INSTALL"))
        Updater.state = UpdateState.Installing(info)
        receive(PackageInstaller.STATUS_FAILURE_ABORTED)
        val state = Updater.state
        assertTrue(state is UpdateState.Failed && state.info == info)
        org.junit.Assert.assertNull(Shadows.shadowOf(manager).getNotification("luma://notice/update", 2))
    }

    @Test fun successLeavesTheStateAlone() {
        Updater.state = UpdateState.Installing(info)
        receive(PackageInstaller.STATUS_SUCCESS)
        assertEquals(UpdateState.Installing(info), Updater.state)
    }

    @Test fun abortOfAnOlderSessionDoesNotStopTheCurrentInstallation() {
        Updater.session = 12
        Updater.state = UpdateState.Installing(info)
        receive(PackageInstaller.STATUS_FAILURE_ABORTED, session = 11)
        assertEquals(UpdateState.Installing(info), Updater.state)
    }

    @Test fun realFailuresAreNotCalledCancelled() {
        Updater.state = UpdateState.Installing(info)
        receive(PackageInstaller.STATUS_FAILURE_CONFLICT)
        val state = Updater.state
        assertTrue(state is UpdateState.Failed && state.message == "Installation failed")
    }

    @Test fun updatesCanInstallWithoutAskingEachTime() {
        val requested = context.packageManager.getPackageInfo(context.packageName, android.content.pm.PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty()
        assertTrue("android.permission.UPDATE_PACKAGES_WITHOUT_USER_ACTION" in requested)
    }
}

package de.luma.calendar

import androidx.test.core.app.ApplicationProvider
import de.luma.calendar.integrations.AttachmentStore
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class AuditRound4Test {
    @Test fun decryptedLeftoversOfAKilledImportAreRemovedAtStart() {
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        val dead = listOf(File.createTempFile("unlock", ".bin", context.cacheDir), File.createTempFile("backup", ".zip", context.cacheDir))
        val kept = File(context.cacheDir, "restore-123").apply { mkdirs() }
        AttachmentStore.dropDeadTemps(context)
        assertTrue(dead.none { it.exists() })
        assertTrue(kept.exists())
    }
}

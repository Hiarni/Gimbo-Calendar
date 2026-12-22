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

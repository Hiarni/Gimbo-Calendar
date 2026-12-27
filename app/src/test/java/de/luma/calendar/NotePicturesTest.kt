package de.luma.calendar

import android.content.*
import android.database.Cursor
import android.graphics.Bitmap
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import de.luma.calendar.data.*
import de.luma.calendar.integrations.*
import de.luma.calendar.model.*
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*
import org.robolectric.shadows.ShadowContentResolver
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = CalendarApplication::class, qualifiers = "de-rDE-w411dp-h891dp")
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NotePicturesTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val context: Context get() = compose.activity.applicationContext
    private val model get() = ViewModelProvider(compose.activity)[CalendarViewModel::class.java]
    private val state get() = model.state.value
    private fun await(block: () -> Boolean) { compose.waitUntil(20000) { Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); compose.waitForIdle(); block() } }
    private fun shown(tag: String) = compose.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun stored(image: NoteImage) = File(File(context.filesDir, "attachments"), image.id)
    @Before fun ready() { await { !state.loading && state.holidaysLoaded && !state.sourcesLoading } }
    private val original = NoteImages.open
    @After fun cleanup() {
        NoteImages.open = original
        await { !state.busy }
        (compose.activity.application as CalendarApplication).scope.cancel()
        runBlocking { val db = CalendarDatabase.get(compose.activity); db.notes().all().forEach { db.notes().delete(it.id) }; db.trash().clear() }
        SettingsStore(compose.activity).write(AppSettings())
    }

    @Test fun photosShrink() {
        val source = File(context.cacheDir, "foto.jpg")
        source.outputStream().use { Bitmap.createBitmap(2400, 1200, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF336699.toInt()) }.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        val place = "Exif\u0000\u0000GPS-WIEN".toByteArray(Charsets.ISO_8859_1); val plain = source.readBytes()
        source.writeBytes(plain.copyOfRange(0, 2) + byteArrayOf(0xFF.toByte(), 0xE1.toByte(), 0, (place.size + 2).toByte()) + place + plain.copyOfRange(2, plain.size))
        val provider = object : ContentProvider() {
            override fun onCreate() = true
            override fun getType(uri: Uri) = "image/jpeg"
            override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, order: String?): Cursor? = null
            override fun openFile(uri: Uri, mode: String) = ParcelFileDescriptor.open(source, ParcelFileDescriptor.MODE_READ_ONLY)
            override fun insert(uri: Uri, v: ContentValues?): Uri? = null
            override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
            override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
        }
        provider.attachInfo(context, android.content.pm.ProviderInfo().apply { authority = "test.photos"; exported = true })
        ShadowContentResolver.registerProviderInternal("test.photos", provider)
        assertThrows(IllegalArgumentException::class.java) { NoteImages.take(context, Uri.fromFile(source)) }
        NoteImages.open = { context, uri ->
            val bitmap = context.contentResolver.openInputStream(uri)!!.use(android.graphics.BitmapFactory::decodeStream) ?: throw java.io.IOException()
            val (width, height) = NoteImages.scaled(bitmap.width, bitmap.height, NoteImages.MAX_SIDE); Bitmap.createScaledBitmap(bitmap, width, height, true)
        }
        val image = NoteImages.take(context, Uri.parse("content://test.photos/1"))
        assertEquals(1600 to 800, image.width to image.height); assertEquals("image/jpeg", image.mime)
        val file = NoteImages.file(context, image.id)!!; assertEquals(image.bytes, file.length())
        assertTrue("GPS-WIEN" in source.readText(Charsets.ISO_8859_1)); assertFalse("GPS-WIEN" in file.readText(Charsets.ISO_8859_1))
        source.writeText("kein Bild")
        assertThrows(IllegalArgumentException::class.java) { NoteImages.take(context, Uri.parse("content://test.photos/1")) }
    }

    @Test fun picturesOpenAndGo() {
        val images = List(2) { NoteImages.stage(context, Bitmap.createBitmap(60, 40, Bitmap.Config.ARGB_8888).apply { setHasAlpha(false); eraseColor(0xFF336699.toInt()) }) }
        model.saveNote(CalendarNote(title = "Rezept", images = images)); await { state.notes.size == 1 && !state.busy }
        val id = state.notes.single().id; assertTrue(images.all { stored(it).isFile })
        compose.onNodeWithTag("nav-notes").performClick(); await { shown("note-pictures-$id") }
        compose.onNodeWithTag("note-$id").performTouchInput { click(androidx.compose.ui.geometry.Offset(60f, 24f)) }; await { shown("note-pictures") }
        compose.onNodeWithTag("note-picture-1").performClick(); await { shown("picture-viewer") }; compose.onNodeWithText("2/2").assertExists()
        compose.onNodeWithTag("picture-close").performClick(); await { !shown("picture-viewer") }
        compose.onNodeWithTag("note-picture-remove-0").performClick(); compose.onNodeWithText("Speichern").performClick()
        await { !state.busy && state.notes.single().images == listOf(images[1]) }
        assertTrue(stored(images[1]).isFile); assertTrue(runBlocking { CalendarDatabase.get(context).storedFiles() }.map { it.first } == listOf(images[1].id))
    }

    @Test fun removedFilesGo() = runBlocking {
        val images = List(2) { NoteImages.stage(context, Bitmap.createBitmap(6, 4, Bitmap.Config.ARGB_8888)) }
        val store = AttachmentStore(context); val id = store.saveNote(CalendarNote(title = "Rezept", images = images))
        assertTrue(images.all { stored(it).isFile })
        store.saveNote(CalendarNote(id = id, title = "Rezept", images = images.drop(1))); store.collectGarbage()
        assertFalse(stored(images[0]).exists()); assertTrue(stored(images[1]).isFile)
    }

    @Test fun aNewPictureWithoutItsFileStopsTheSave() = runBlocking {
        val images = List(2) { NoteImages.stage(context, Bitmap.createBitmap(6, 4, Bitmap.Config.ARGB_8888)) }
        val store = AttachmentStore(context); val id = store.saveNote(CalendarNote(title = "Rezept", images = images.take(1)))
        File(NoteImages.staging(context), images[1].id).delete()
        val failure = runCatching { store.saveNote(CalendarNote(id = id, title = "Neu", images = images)) }.exceptionOrNull()
        assertTrue("$failure", failure is IllegalArgumentException); assertEquals("Rezept", CalendarDatabase.get(context).notes().find(id)!!.title)
        stored(images[0]).delete(); store.saveNote(CalendarNote(id = id, title = "Neu", images = images.take(1)))
        assertEquals(emptyList<NoteImage>(), CalendarDatabase.get(context).notes().find(id)!!.images)
    }

    @Test fun pickedPicturesArriveAfterARotationAndSharingWaitsForTheSave() {
        model.saveNote(CalendarNote(title = "Rezept")); await { state.notes.size == 1 && !state.busy }
        compose.onNodeWithTag("nav-notes").performClick(); compose.onNodeWithTag("note-${state.notes.single().id}").performClick(); await { shown("note-editor") }
        val gate = java.util.concurrent.CountDownLatch(1); val before = model; val app = context
        before.pictures.read = { gate.await(20, java.util.concurrent.TimeUnit.SECONDS); NoteImages.stage(app, Bitmap.createBitmap(6, 4, Bitmap.Config.ARGB_8888)) }
        compose.runOnUiThread { before.pictures.take(List(3) { Uri.parse("content://x/$it") }, 2) }
        compose.onNodeWithText("Speichern").assertIsNotEnabled()
        compose.onNodeWithTag("note-more").performClick(); compose.onNodeWithTag("note-archive").assertIsNotEnabled(); compose.onNodeWithTag("note-transfer").assertIsNotEnabled()
        compose.onNode(isPopup()).performKeyPress(androidx.compose.ui.input.key.KeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_ESCAPE))); compose.waitForIdle()
        compose.onAllNodesWithContentDescription("Zurück").onLast().performClick(); compose.waitForIdle(); assertTrue(shown("note-editor"))
        compose.onNodeWithText("Weiter bearbeiten").performClick(); compose.waitForIdle()
        compose.activityRule.scenario.recreate(); await { shown("note-editor") }; assertSame(before, model)
        gate.countDown(); await { shown("note-pictures") }
        compose.onNodeWithText("Höchstens 10 Bilder je Notiz.").assertExists()
        assertTrue(shown("note-picture-1")); assertFalse(shown("note-picture-2")); assertFalse(model.pictures.busy)
        compose.onNodeWithTag("note-more").performClick(); compose.onNodeWithTag("note-share").assertIsNotEnabled()
        compose.onNode(isPopup()).performKeyPress(androidx.compose.ui.input.key.KeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_ESCAPE))); compose.waitForIdle()
        compose.onNodeWithText("Speichern").performClick(); await { !state.busy && state.notes.single().images.size == 2 }
    }

    @Test fun picturesOnly() {
        val image = NoteImages.stage(context, Bitmap.createBitmap(6, 4, Bitmap.Config.ARGB_8888))
        val note = CalendarNote(images = listOf(image)); assertEquals("Bild", note.checked().untitled); assertEquals("image/png", image.mime)
        assertThrows(IllegalArgumentException::class.java) { note.copy(images = List(11) { image.copy(id = java.util.UUID.randomUUID().toString()) }).checked() }
        assertThrows(IllegalArgumentException::class.java) { note.copy(images = listOf(image.copy(id = "../x"))).checked() }
        assertNotNull(NoteImages.thumbnail(context, note, 16)); assertNull(NoteImages.thumbnail(context, note.copy(locked = true), 16))
    }
}

package app.vela.wallpaper.data

import android.content.ContentValues
import android.net.Uri
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import app.vela.wallpaper.R
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 29)
class VideoImporterTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext
    private val resolver = app.contentResolver
    private val importer = VideoImporter(app)

    @Test
    fun nonPersistableSourceCanBePlayedAndForgottenWithoutDeletingOriginal() = runBlocking<Unit> {
        withVideo(write = { output ->
            app.resources.openRawResource(R.raw.moonrise).use { it.copyTo(output) }
        }) { uri, title ->
            val clip = importer.importVideo(uri)
            try {
                assertEquals(title, clip.title)
                assertTrue(clip.width > 0 && clip.height > clip.width)
                assertTrue(clip.durationMs > 0)
                val poster = requireNotNull(importer.thumbnail(clip))
                assertTrue(poster.width in 1..384 && poster.height in 1..384)
                poster.recycle()
            } finally {
                importer.forget(clip)
            }
            val source = Uri.parse(clip.uri)
            if (source.scheme == "file") {
                assertFalse(File(requireNotNull(source.path)).exists())
            } else {
                assertFalse(resolver.persistedUriPermissions.any { it.uri == uri })
            }
            assertTrue(resolver.openInputStream(uri)?.use { it.read() != -1 } == true)
        }
    }

    @Test
    fun invalidVideoLeavesNoCopyOrGrant() = runBlocking<Unit> {
        val directory = File(app.noBackupFilesDir, "clips")
        val before = directory.list().orEmpty().toSet()
        withVideo(write = { it.write(byteArrayOf(0, 1, 2, 3)) }) { uri, _ ->
            try {
                importer.importVideo(uri)
                fail("Corrupt file accepted as a video")
            } catch (expected: IOException) {
                assertFalse(expected.message.isNullOrBlank())
            }
            assertEquals(before, directory.list().orEmpty().toSet())
            assertFalse(resolver.persistedUriPermissions.any { it.uri == uri })
        }
    }

    // An app-owned, pending MediaStore row needs no gallery permission or picker grant.
    private suspend fun withVideo(write: (OutputStream) -> Unit, test: suspend (Uri, String) -> Unit) {
        val title = "vela-test-${UUID.randomUUID()}"
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, "$title.mp4")
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val uri = requireNotNull(resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values))
        try {
            requireNotNull(resolver.openOutputStream(uri)).use(write)
            test(uri, title)
        } finally {
            resolver.delete(uri, null, null)
        }
    }
}

package app.vela.wallpaper.data

import android.content.ContentValues
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.exifinterface.media.ExifInterface
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import app.vela.wallpaper.R
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.util.UUID
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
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
            app.resources.openRawResource(R.raw.meadow).use { it.copyTo(output) }
        }) { uri, title ->
            val clip = importer.importVideo(uri)
            try {
                assertEquals(title, clip.title)
                assertTrue(clip.width > 0 && clip.height > clip.width)
                assertTrue(clip.durationMs > 0)
                assertFalse(clip.photo)
                assertTrue(clip.bytes > 0)
                assertTrue(clip.fingerprint.isNotBlank())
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

    @Test
    fun photosAndThumbnailsRespectCameraOrientationAndDecodeLimits() = runBlocking<Unit> {
        withPhoto(rotatedPhoto()) { uri ->
            val clip = importer.importVideo(uri)
            try {
                assertTrue(clip.photo)
                assertEquals(480, clip.width)
                assertEquals(960, clip.height)
                assertEquals(12_000L, clip.durationMs)
                val bitmap = loadPhoto(app, clip, 300)
                assertEquals(150, bitmap.width)
                assertEquals(300, bitmap.height)
                assertTrue(Color.red(bitmap.getPixel(75, 40)) > 220)
                assertTrue(Color.blue(bitmap.getPixel(75, 260)) > 220)
                bitmap.recycle()
                val thumbnail = requireNotNull(importer.thumbnail(clip))
                assertEquals(192, thumbnail.width)
                assertEquals(384, thumbnail.height)
            } finally {
                importer.forget(clip)
            }
        }
    }

    @Test
    fun batchReportsRepeatedAndRenamedDuplicatesWithoutExtraCopies() = runBlocking<Unit> {
        val bytes = rotatedPhoto()
        val before = importer.copiedBytes()
        val saved = mutableListOf<Clip>()
        val progress = mutableListOf<Int>()
        withPhoto(bytes) { first ->
            withPhoto(bytes) { renamed ->
                withPhoto(byteArrayOf(0, 1, 2)) { invalid ->
                    try {
                        val report = importer.importMedia(
                            listOf(first, first, invalid, renamed), null, emptyList(),
                            { done, total -> assertEquals(4, total); progress.add(done) }, { saved.add(it) },
                        )
                        val photo = saved.single()
                        assertEquals(1, report.added)
                        assertEquals(2, report.duplicates)
                        assertEquals(1, report.failed)
                        assertEquals(photo, report.firstDuplicate)
                        assertEquals(listOf(0, 1, 2, 3, 4), progress)
                        val legacy = photo.copy(fingerprint = "")
                        val again = importer.importMedia(
                            listOf(renamed), null, listOf(legacy), { _, _ -> }, { saved.add(it) },
                        )
                        assertEquals(legacy, again.firstDuplicate)
                        assertEquals(1, saved.size)
                        val cost = if (photo.uri.startsWith("file:")) photo.bytes else 0L
                        assertEquals(before + cost, importer.copiedBytes())
                    } finally {
                        saved.forEach { importer.forget(it) }
                    }
                    assertEquals(before, importer.copiedBytes())
                }
            }
        }
    }

    @Test
    fun missingSourceDoesNotBlockReimportOfTheSameContent() = runBlocking<Unit> {
        val before = importer.copiedBytes()
        withPhoto(rotatedPhoto()) { source ->
            val first = importer.importVideo(source)
            importer.forget(first)
            val missing = first.copy(uri = Uri.fromFile(File(app.cacheDir, "missing-${UUID.randomUUID()}")).toString())
            val saved = mutableListOf<Clip>()
            try {
                val report = importer.importMedia(listOf(source), null, listOf(missing), { _, _ -> }, { saved.add(it) })
                assertEquals(1, report.added)
                assertEquals(0, report.duplicates)
                assertEquals(missing.fingerprint, saved.single().fingerprint)
                assertTrue(importer.thumbnail(saved.single()) != null)
            } finally {
                saved.forEach { importer.forget(it) }
            }
            assertEquals(before, importer.copiedBytes())
        }
    }

    @Test
    fun cancelledBatchKeepsCompletedFilesAndDoesNotStartTheNextFile() = runBlocking<Unit> {
        val saved = mutableListOf<Clip>()
        val before = importer.copiedBytes()
        withPhoto(rotatedPhoto()) { first ->
            withPhoto(rotatedPhoto()) { second ->
                try {
                    val job = launch {
                        importer.importMedia(
                            listOf(first, second), null, emptyList(),
                            { done, _ -> if (done == 1) cancel() },
                            { saved.add(it) },
                        )
                    }
                    job.join()
                    assertTrue(job.isCancelled)
                    assertTrue(saved.single().photo)
                    assertTrue(importer.thumbnail(saved.single()) != null)
                } finally {
                    saved.forEach { importer.forget(it) }
                }
                assertEquals(before, importer.copiedBytes())
            }
        }
    }

    @Test
    fun folderTraversalHandlesAliasesCyclesUnrelatedFilesAndRevocation() = runBlocking<Unit> {
        val dir = DocumentsContract.Document.MIME_TYPE_DIR
        val tree = DocumentsContract.buildTreeDocumentUri("example.provider", "root")
        val visited = mutableListOf<String>()
        val result = mediaFromFolder(tree) { uri, columns ->
            val id = DocumentsContract.getDocumentId(uri)
            visited.add(id)
            if (id == "gone") throw SecurityException()
            MatrixCursor(columns).apply {
                if (id == "root") {
                    addRow(arrayOf("folder", dir, "Trips", null))
                    addRow(arrayOf("gone", dir, "Private", null))
                    addRow(arrayOf<Any>("video", "video/mp4", "River.mp4", 500))
                    addRow(arrayOf<Any>("text", "text/plain", "Diary.txt", 8))
                } else {
                    addRow(arrayOf("root", dir, "Root", null))
                    addRow(arrayOf<Any>("video", "video/mp4", "River.mp4", 500))
                    addRow(arrayOf<Any>("photo", "image/jpeg", "Lake.jpg", 222))
                }
            }
        }
        assertEquals(listOf("root", "folder", "gone"), visited)
        assertEquals(1, result.failed)
        assertEquals(listOf("Lake", "River"), result.files.map { it.title })
        assertEquals(listOf(true, false), result.files.map { it.photo })
    }

    private fun rotatedPhoto(): ByteArray {
        val photo = File.createTempFile("vela-", ".jpg", app.cacheDir)
        try {
            val image = Bitmap.createBitmap(960, 480, Bitmap.Config.ARGB_8888)
            Canvas(image).apply {
                drawColor(Color.RED)
                drawRect(480f, 0f, 960f, 480f, Paint().apply { color = Color.BLUE })
            }
            photo.outputStream().use { check(image.compress(Bitmap.CompressFormat.JPEG, 90, it)) }
            image.recycle()
            ExifInterface(photo.path).apply {
                setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
                saveAttributes()
            }
            return photo.readBytes()
        } finally {
            photo.delete()
        }
    }

    private suspend fun withPhoto(bytes: ByteArray, test: suspend (Uri) -> Unit) {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "vela-test-${UUID.randomUUID()}.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = requireNotNull(resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values))
        try {
            requireNotNull(resolver.openOutputStream(uri)).use { it.write(bytes) }
            test(uri)
        } finally {
            resolver.delete(uri, null, null)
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

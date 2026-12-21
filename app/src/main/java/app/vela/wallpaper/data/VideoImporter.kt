package app.vela.wallpaper.data

import android.content.ContentResolver
import android.content.Context
import android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Point
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.util.LruCache
import androidx.annotation.DrawableRes
import androidx.core.net.toUri
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class VideoImporter(context: Context) {
    private val app = context.applicationContext
    private val resolver = app.contentResolver
    private val thumbnailCache = LruCache<Clip, Bitmap>(8)
    private val copies get() = File(app.noBackupFilesDir, "clips")

    // Serialize imports so a cancelled import cannot revoke a second import's grant.
    suspend fun importVideo(uri: Uri): Clip = imports.withLock {
        var tookGrant = false
        var copy: File? = null
        try {
            withContext(Dispatchers.IO) {
                if (uri.scheme != ContentResolver.SCHEME_CONTENT) {
                    throw ImportFailure("Choose a video from the system file picker.")
                }
                val document = describe(uri)
                val existing = resolver.persistedUriPermissions.any {
                    it.uri == uri && it.isReadPermission
                }
                if (!existing) {
                    tookGrant = try {
                        resolver.takePersistableUriPermission(uri, FLAG_GRANT_READ_URI_PERMISSION)
                        true
                    } catch (_: SecurityException) {
                        false
                    }
                }
                val source = if (existing || tookGrant) uri else {
                    val dir = copies
                    dir.mkdirs()
                    checkSpace(dir, document.size)
                    val file = File.createTempFile("clip-", ".video", dir)
                    copy = file
                    copyDocument(uri, file)
                    Uri.fromFile(file)
                }
                ensureActive()
                inspect(source, document.title).also { thumbnailCache.remove(it) }
            }
        } catch (error: Throwable) {
            // Also covers cancellation in the dispatch back to the caller.
            withContext(NonCancellable + Dispatchers.IO) {
                copy?.delete()
                if (tookGrant) releaseGrant(uri)
            }
            currentCoroutineContext().ensureActive()
            throw when (error) {
                is ImportFailure, is CancellationException -> error
                is SecurityException, is FileNotFoundException ->
                    IOException("Video unavailable. Download it and select it again.", error)
                is IOException -> IOException("Couldn’t read the video. Try a local file.", error)
                is Exception -> IOException("Can’t open this video. Try another file.", error)
                else -> error
            }
        }
    }

    private fun inspect(uri: Uri, title: String) = withMetadata(uri) {
        val width = extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
        val height = extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
        val duration = extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        if (width <= 0 || height <= 0 || duration <= 0L) {
            throw ImportFailure("No playable video found. Try another file.")
        }
        val rotation = extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
        val sideways = rotation == 90 || rotation == 270
        Clip(
            uri = uri.toString(),
            title = title,
            width = if (sideways) height else width,
            height = if (sideways) width else height,
            durationMs = duration,
            rotation = rotation,
        )
    }

    // Share small stills across the strip, the library and the five look choices.
    fun cachedThumbnail(clip: Clip) = thumbnailCache.get(clip)?.takeUnless { it.isRecycled }

    suspend fun thumbnail(clip: Clip, @DrawableRes poster: Int? = null): Bitmap? = thumbnails.withLock {
        cachedThumbnail(clip) ?: withContext(Dispatchers.IO) {
            val uri = clip.uri.toUri()
            try {
                if (poster != null) {
                    BitmapFactory.decodeResource(app.resources, poster, BitmapFactory.Options().apply { inSampleSize = 4 })
                } else if (Build.VERSION.SDK_INT >= 27) {
                    withMetadata(uri) {
                        getScaledFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, EDGE, EDGE)
                    }
                } else if (DocumentsContract.isDocumentUri(app, uri)) {
                    // Android 8.0 lacks scaled frame extraction. Never allocate a full 4K bitmap.
                    DocumentsContract.getDocumentThumbnail(resolver, uri, Point(EDGE, EDGE), null)
                } else null
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }?.also { thumbnailCache.put(clip, it) }
    }

    /** Call on an IO thread only after removing the last reference to this URI. */
    fun forget(clip: Clip) {
        thumbnailCache.remove(clip)
        val uri = clip.uri.toUri()
        when (uri.scheme) {
            ContentResolver.SCHEME_CONTENT -> releaseGrant(uri)
            ContentResolver.SCHEME_FILE -> {
                val file = File(uri.path ?: return)
                if (file.parentFile == copies && file.name.startsWith("clip-") && file.extension == "video") {
                    file.delete()
                }
            }
        }
    }

    private fun releaseGrant(uri: Uri) {
        try {
            resolver.releasePersistableUriPermission(uri, FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: SecurityException) {
            // The grant was already revoked.
        }
    }

    private inline fun <T> withMetadata(uri: Uri, read: MediaMetadataRetriever.() -> T): T {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(app, uri)
            return retriever.read()
        } finally {
            retriever.release()
        }
    }

    private fun describe(uri: Uri): Document {
        val columns = arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        try {
            resolver.query(uri, columns, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val name = cursor.getColumnIndex(columns[0]).takeIf { it >= 0 }?.let(cursor::getString)
                    val size = cursor.getColumnIndex(columns[1]).takeIf { it >= 0 && !cursor.isNull(it) }
                        ?.let(cursor::getLong)
                    val title = name?.substringBeforeLast('.')?.trim().orEmpty().ifBlank { "My video" }
                    return Document(title, size)
                }
            }
        } catch (_: IllegalArgumentException) {
            // Some providers do not expose the optional display name and size.
        }
        return Document("My video", null)
    }

    private suspend fun copyDocument(uri: Uri, destination: File) {
        val input = resolver.openInputStream(uri) ?: throw FileNotFoundException()
        input.use {
            destination.outputStream().use { output ->
                val buffer = ByteArray(128 * 1024)
                var sinceCheck = 0
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val count = input.read(buffer)
                    if (count < 0) break
                    output.write(buffer, 0, count)
                    sinceCheck += count
                    if (sinceCheck >= 4 * 1024 * 1024) {
                        checkSpace(destination, null)
                        sinceCheck = 0
                    }
                }
            }
        }
    }

    private fun checkSpace(file: File, required: Long?) {
        if ((required ?: 0L) > file.usableSpace - 16L * 1024 * 1024) {
            throw ImportFailure("Not enough space for a copy. Free up storage and try again.")
        }
    }

    private data class Document(val title: String, val size: Long?)
    private class ImportFailure(message: String) : IOException(message)

    private companion object {
        const val EDGE = 384
        val imports = Mutex()
        val thumbnails = Mutex()
    }
}

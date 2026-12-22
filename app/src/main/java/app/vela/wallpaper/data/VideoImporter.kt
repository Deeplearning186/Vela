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
import android.util.Base64
import android.util.LruCache
import androidx.annotation.DrawableRes
import androidx.core.net.toUri
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.security.MessageDigest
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
        prepare(uri, folderFile = null, index = null).clip
    }

    /** Callbacks run in the caller's context. Cancelling keeps only already committed files. */
    suspend fun importMedia(
        uris: List<Uri>,
        folder: Uri?,
        existing: List<Clip>,
        onProgress: (done: Int, total: Int) -> Unit,
        onImported: suspend (Clip) -> Unit,
    ): ImportReport = imports.withLock {
        val scan = if (folder == null) FolderContents(emptyList(), 0) else {
            onProgress(0, 0)
            withContext(Dispatchers.IO) {
                mediaFromFolder(folder) { uri, columns -> resolver.query(uri, columns, null, null, null) }
            }
        }
        val index = DuplicateIndex(existing)
        val total = uris.size + scan.files.size
        var added = 0
        var duplicates = 0
        var failed = scan.failed
        var firstDuplicate: Clip? = null
        var error = if (failed > 0) "Some folders couldn’t be read." else null
        onProgress(0, total)
        repeat(total) { i ->
            currentCoroutineContext().ensureActive()
            val file = scan.files.getOrNull(i - uris.size)
            val uri = file?.uri ?: uris[i]
            val known = index.byUri[uri.toString()]?.takeIf {
                withContext(Dispatchers.IO) { readable(it, renew = file == null && it.uri == uri.toString()) }
            }
            val item = try {
                if (known != null) Prepared(known, duplicate = true) else prepare(uri, file, index)
            } catch (e: IOException) {
                failed++
                if (error == null) error = e.message
                null
            }
            if (item != null) {
                if (item.duplicate) {
                    duplicates++
                    if (firstDuplicate == null) firstDuplicate = item.clip
                } else {
                    onImported(item.clip)
                    index.byDigest[item.clip.fingerprint] = item.clip
                    added++
                }
                index.byUri[uri.toString()] = item.clip
            }
            onProgress(i + 1, total)
        }
        ImportReport(added, duplicates, failed, firstDuplicate, error)
    }

    private data class Prepared(val clip: Clip, val duplicate: Boolean)
    private class DuplicateIndex(existing: List<Clip>) {
        val byUri = existing.associateBy { it.uri }.toMutableMap()
        val byDigest = existing.filter { it.fingerprint.isNotEmpty() }.associateBy { it.fingerprint }.toMutableMap()
        val legacy = existing.filter { it.fingerprint.isEmpty() }.toMutableList()
    }

    // A missing linked file must not prevent the user from importing another copy of it.
    private fun readable(clip: Clip, renew: Boolean = false): Boolean {
        val uri = clip.uri.toUri()
        return try {
            if (resolver.openInputStream(uri)?.use { it.read() >= 0 } != true) return false
            if (uri.scheme == ContentResolver.SCHEME_CONTENT) {
                val grants = resolver.persistedUriPermissions
                if (grants.none { it.uri == uri && it.isReadPermission }) {
                    return renew && takeGrant(uri, grants.size)
                }
            }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    private suspend fun findDuplicate(index: DuplicateIndex, candidate: Clip): Clip? {
        index.byDigest[candidate.fingerprint]?.takeIf { readable(it) }?.let { return it }
        // Older installations didn't store fingerprints. Only read plausible matches once per batch.
        val pending = index.legacy.iterator()
        while (pending.hasNext()) {
            val old = pending.next()
            if (old.photo != candidate.photo || old.width != candidate.width || old.height != candidate.height ||
                old.durationMs != candidate.durationMs) continue
            pending.remove()
            if (!readable(old)) continue
            val key = try {
                readContent(old.uri.toUri(), null).fingerprint
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                continue
            }
            index.byDigest[key] = old
            if (key == candidate.fingerprint) return old
        }
        return null
    }

    private suspend fun prepare(uri: Uri, folderFile: MediaFile?, index: DuplicateIndex?): Prepared {
        var tookGrant = false
        var copy: File? = null
        fun discard() {
            copy?.delete()
            if (tookGrant) releaseGrant(uri)
        }
        try {
            return withContext(Dispatchers.IO) {
                if (uri.scheme != ContentResolver.SCHEME_CONTENT) {
                    throw ImportFailure("Choose media from the system file picker.")
                }
                val document = folderFile ?: describe(uri)
                // Don't retain access to an entire tree. Copy only the media selected for import.
                val grants = if (folderFile == null) resolver.persistedUriPermissions else emptyList()
                val existing = grants.any { it.uri == uri && it.isReadPermission }
                if (!existing && folderFile == null) {
                    tookGrant = takeGrant(uri, grants.size)
                }
                val source = if (existing || tookGrant) uri else {
                    val dir = copies
                    dir.mkdirs()
                    checkSpace(dir, document.size)
                    val file = File.createTempFile("clip-", if (document.photo) ".photo" else ".video", dir)
                    copy = file
                    Uri.fromFile(file)
                }
                // Hash while copying so even a renamed file can be recognized in a later batch.
                val stamp = readContent(uri, copy)
                ensureActive()
                val media = if (document.photo) resolver.inspectPhoto(source, document.title)
                    else inspect(source, document.title)
                val clip = media.copy(bytes = stamp.bytes, fingerprint = stamp.fingerprint)
                val other = index?.let { findDuplicate(it, clip) }
                ensureActive()
                if (other != null) {
                    discard()
                    tookGrant = false
                    copy = null
                    Prepared(other, duplicate = true)
                } else {
                    thumbnailCache.remove(clip)
                    Prepared(clip, duplicate = false)
                }
            }
        } catch (error: Throwable) {
            // Also covers cancellation in the dispatch back to the caller.
            withContext(NonCancellable + Dispatchers.IO) { discard() }
            currentCoroutineContext().ensureActive()
            throw when (error) {
                is ImportFailure, is CancellationException -> error
                is SecurityException, is FileNotFoundException ->
                    IOException("File unavailable. Download it and select it again.", error)
                is IOException -> IOException("Couldn’t read the file. Try a local photo or video.", error)
                is Exception -> IOException("Can’t open this file. Try another photo or video.", error)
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
        val frames = if (Build.VERSION.SDK_INT >= 28) {
            extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)?.toLongOrNull()
        } else null
        val sideways = rotation == 90 || rotation == 270
        Clip(
            uri = uri.toString(),
            title = title,
            width = if (sideways) height else width,
            height = if (sideways) width else height,
            durationMs = duration,
            rotation = rotation,
            frameRate = frames?.takeIf { it > 0 }?.let { it * 1000f / duration } ?: 0f,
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
                } else if (clip.photo) {
                    loadPhoto(app, clip, EDGE)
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

    /** Never release a grant claimed by a newer import while this cleanup was queued. */
    suspend fun forget(clip: Clip) = imports.withLock {
        withContext(Dispatchers.IO) {
            if (WallpaperStore(app).library().any { it.clip.uri == clip.uri }) return@withContext
            thumbnailCache.remove(clip)
            val uri = clip.uri.toUri()
            when (uri.scheme) {
                ContentResolver.SCHEME_CONTENT -> releaseGrant(uri)
                ContentResolver.SCHEME_FILE -> {
                    val file = File(uri.path ?: return@withContext)
                    if (isManagedCopy(file)) file.delete()
                }
            }
            Unit
        }
    }

    private fun isManagedCopy(file: File) = file.parentFile == copies && file.name.startsWith("clip-") &&
        (file.extension == "video" || file.extension == "photo")

    suspend fun copiedBytes(): Long = withContext(Dispatchers.IO) {
        copies.listFiles().orEmpty().filter(::isManagedCopy).sumOf { it.length() }
    }

    private fun takeGrant(uri: Uri, held: Int): Boolean {
        // Older Android versions evict the oldest persisted grant past the per-app budget.
        // Fall back to a private copy so bulk imports cannot displace existing documents.
        if (held >= 128) return false
        return try {
            resolver.takePersistableUriPermission(uri, FLAG_GRANT_READ_URI_PERMISSION)
            true
        } catch (_: SecurityException) {
            false
        } catch (_: IllegalArgumentException) {
            false
        }
    }

    private fun releaseGrant(uri: Uri) {
        try {
            resolver.releasePersistableUriPermission(uri, FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: SecurityException) {
            // The grant was already revoked.
        } catch (_: IllegalArgumentException) {
            // The provider no longer exposes this document.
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

    private fun describe(uri: Uri): MediaFile {
        val columns = arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        val type = resolver.getType(uri)
        try {
            resolver.query(uri, columns, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val name = cursor.getColumnIndex(columns[0]).takeIf { it >= 0 }?.let(cursor::getString)
                    val size = cursor.getColumnIndex(columns[1]).takeIf { it >= 0 && !cursor.isNull(it) }
                        ?.let(cursor::getLong)
                    return requireNotNull(mediaFile(uri, name, size, type, folder = false))
                }
            }
        } catch (_: IllegalArgumentException) {
            // Some providers do not expose the optional display name and size.
        }
        return requireNotNull(mediaFile(uri, uri.lastPathSegment, null, type, folder = false))
    }

    private data class Stamp(val bytes: Long, val fingerprint: String)

    private suspend fun readContent(uri: Uri, destination: File?): Stamp {
        val digest = MessageDigest.getInstance("SHA-256")
        val input = resolver.openInputStream(uri) ?: throw FileNotFoundException()
        var bytes = 0L
        input.use {
            destination?.outputStream().use { output ->
                val buffer = ByteArray(128 * 1024)
                var sinceCheck = 0
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val count = input.read(buffer)
                    if (count < 0) break
                    digest.update(buffer, 0, count)
                    bytes += count
                    output?.write(buffer, 0, count)
                    sinceCheck += count
                    if (destination != null && sinceCheck >= 4 * 1024 * 1024) {
                        checkSpace(destination, null)
                        sinceCheck = 0
                    }
                }
            }
        }
        return Stamp(bytes, Base64.encodeToString(digest.digest(), Base64.NO_WRAP))
    }

    private fun checkSpace(file: File, required: Long?) {
        if ((required ?: 0L) > file.usableSpace - 16L * 1024 * 1024) {
            throw ImportFailure("Not enough space for a copy. Free up storage and try again.")
        }
    }

    private class ImportFailure(message: String) : IOException(message)

    private companion object {
        const val EDGE = 384
        val imports = Mutex()
        val thumbnails = Mutex()
    }
}

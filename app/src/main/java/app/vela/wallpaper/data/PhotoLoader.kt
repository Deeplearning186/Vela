package app.vela.wallpaper.data

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import android.net.Uri
import androidx.core.net.toUri
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private data class PhotoInfo(val width: Int, val height: Int, val degrees: Int, val mirror: Boolean)

// The editor and both wallpaper engines share one process. A native decode may still
// be running after its owner is cancelled, so limit concurrent full-size allocations.
private val photoDecode = Mutex()

private fun ContentResolver.info(uri: Uri): PhotoInfo {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("Unsupported image.")

    // BitmapFactory doesn't apply camera orientation. Some readable formats have no EXIF support.
    val orientation = try {
        openInputStream(uri)?.use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }
    } catch (_: IOException) { null }
    val degrees = when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90, ExifInterface.ORIENTATION_TRANSPOSE -> 90
        ExifInterface.ORIENTATION_ROTATE_180, ExifInterface.ORIENTATION_FLIP_VERTICAL -> 180
        ExifInterface.ORIENTATION_ROTATE_270, ExifInterface.ORIENTATION_TRANSVERSE -> 270
        else -> 0
    }
    val mirror = orientation == ExifInterface.ORIENTATION_FLIP_HORIZONTAL ||
        orientation == ExifInterface.ORIENTATION_FLIP_VERTICAL ||
        orientation == ExifInterface.ORIENTATION_TRANSPOSE || orientation == ExifInterface.ORIENTATION_TRANSVERSE
    return PhotoInfo(bounds.outWidth, bounds.outHeight, degrees, mirror)
}

internal fun ContentResolver.inspectPhoto(uri: Uri, title: String): Clip {
    val info = info(uri)
    val sideways = info.degrees % 180 != 0
    return Clip(
        uri.toString(), title,
        if (sideways) info.height else info.width,
        if (sideways) info.width else info.height,
        durationMs = 12_000L, photo = true,
    )
}

internal inline fun <T> decodeSampledPhoto(width: Int, height: Int, limit: Int, decode: (Int) -> T): T {
    val longest = maxOf(width, height)
    var sample = 1
    while (longest / 2 / sample >= limit || width.toLong() * height / sample / sample > 8_388_608) {
        sample *= 2
    }
    // One retry at a quarter of the pixel count. An unreadable file is never retried here.
    var retried = false
    while (true) {
        try {
            return decode(sample)
        } catch (e: OutOfMemoryError) {
            if (retried || sample >= longest || sample > Int.MAX_VALUE / 2) {
                throw IOException("Not enough memory to decode this photo.", e)
            }
            retried = true
            sample *= 2
        }
    }
}

private fun Bitmap.oriented(info: PhotoInfo, limit: Int): Bitmap {
    val scale = (limit.toFloat() / maxOf(width, height)).coerceAtMost(1f)
    if (scale == 1f && info.degrees == 0 && !info.mirror) return this
    val transform = Matrix().apply {
        setRotate(info.degrees.toFloat())
        postScale(if (info.mirror) -scale else scale, scale)
    }
    return Bitmap.createBitmap(this, 0, 0, width, height, transform, true)
}

/** Decode off the main thread. The caller owns a display-oriented, bounded bitmap. */
suspend fun loadPhoto(context: Context, clip: Clip, maxEdge: Int): Bitmap = withContext(Dispatchers.IO) {
    val resolver = context.contentResolver
    val uri = clip.uri.toUri()
    try {
        // A linked source may have been replaced since import. Check the actual dimensions.
        val info = resolver.info(uri)
        val limit = maxEdge.coerceIn(1, 4096)
        photoDecode.withLock {
            decodeSampledPhoto(info.width, info.height, limit) { sample ->
                ensureActive()
                val options = BitmapFactory.Options().apply { inSampleSize = sample }
                val image = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
                    ?: throw IOException("Can’t decode this photo.")
                var output: Bitmap? = null
                try {
                    ensureActive()
                    output = image.oriented(info, limit)
                    output
                } finally {
                    if (output !== image) image.recycle()
                }
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        throw IOException("Photo unavailable. Choose the file again.", e)
    }
}

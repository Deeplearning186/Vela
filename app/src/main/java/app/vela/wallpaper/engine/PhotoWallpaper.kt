package app.vela.wallpaper.engine

import android.content.Context
import android.graphics.Bitmap
import android.os.Parcel
import android.view.MotionEvent
import android.view.Surface
import android.view.SurfaceHolder
import app.vela.wallpaper.data.Selection
import app.vela.wallpaper.data.loadPhoto
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** One visible wallpaper engine owns the decoder, its bitmap and the frame callback. */
internal class PhotoWallpaper(
    context: Context,
    private val holder: SurfaceHolder,
    selection: Selection,
    fps: Int,
    private var onFirstFrame: (() -> Unit)? = null,
    private val onFailure: () -> Unit,
) {
    private val scope = CoroutineScope(Dispatchers.Main)
    private val settings = selection.settings
    private val ticker = SceneTicker(fps, ::drawFrame)
    private val motion = SceneMotion(context, ticker::request)
    private val renderer = SceneRenderer(context, motion)
    private var image: Bitmap? = null
    private var released = false

    // Android keeps a hardware canvas producer attached until its Surface is released.
    // Take a separate handle so a subsequent video decoder can use this same holder.
    private val output = Parcel.obtain().let { parcel ->
        try {
            holder.surface.writeToParcel(parcel, 0)
            parcel.setDataPosition(0)
            requireNotNull(Surface.CREATOR.createFromParcel(parcel))
        } finally {
            parcel.recycle()
        }
    }

    init {
        scope.launch {
            val maxEdge = when {
                fps <= 15 -> 1280
                fps <= 30 -> 2048
                else -> 2880
            }
            try {
                image = loadPhoto(context, selection.clip, maxEdge)
                if (!released) ticker.request()
            } catch (_: IOException) {
                if (!released) onFailure()
            }
        }
    }

    fun play(playing: Boolean) {
        if (released) return
        motion.play(playing, settings.scene.parallax)
        if (!playing) ticker.stop()
        if (image != null) ticker.request()
    }

    fun touch(event: MotionEvent) {
        val bounds = holder.surfaceFrame
        if (!released) motion.touch(event, bounds.width(), bounds.height(), settings.scene)
    }

    fun fadeIn(durationMs: Long) {
        if (released) return
        renderer.fadeIn(durationMs)
        ticker.request()
    }

    fun fadeOut(durationMs: Long) {
        if (released) return
        renderer.fadeOut(durationMs)
        ticker.request()
    }

    private fun drawFrame(): Boolean {
        val bitmap = image ?: return false
        if (released || !output.isValid || !holder.surface.isValid) return false
        try {
            val canvas = output.lockHardwareCanvas()
            try {
                renderer.draw(canvas, settings, bitmap)
            } finally {
                output.unlockCanvasAndPost(canvas)
            }
        } catch (_: RuntimeException) {
            if (!released && holder.surface.isValid) onFailure()
            return false
        }
        onFirstFrame?.invoke()
        onFirstFrame = null
        return renderer.active(settings.scene)
    }

    fun release() {
        if (released) return
        released = true
        scope.cancel()
        ticker.stop()
        motion.play(false, false)
        output.release()
        image = null
    }
}

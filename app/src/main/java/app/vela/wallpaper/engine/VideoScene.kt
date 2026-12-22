package app.vela.wallpaper.engine

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.PorterDuff
import android.os.SystemClock
import android.util.Size
import android.view.MotionEvent
import androidx.annotation.OptIn
import androidx.media3.common.Effect
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.CanvasOverlay
import androidx.media3.effect.MatrixTransformation
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.StaticOverlaySettings
import app.vela.wallpaper.data.Selection
import kotlin.math.max
import kotlin.math.roundToInt

/** Media3 renders these effects after presentation, so touch space matches the screen. */
@OptIn(UnstableApi::class)
internal class VideoScene(
    context: Context,
    selection: Selection,
    private val size: Size,
    private val fps: Int,
) {
    private val settings = selection.settings
    private val motion = SceneMotion(context)
    private val renderer = SceneRenderer(context, motion)
    @Volatile private var released = false

    fun play(playing: Boolean) {
        if (!released) motion.play(playing, settings.scene.parallax)
    }

    fun touch(event: MotionEvent) {
        if (!released) motion.touch(event, size.width, size.height, settings.scene)
    }

    fun fadeIn(durationMs: Long) = renderer.fadeIn(durationMs)
    fun fadeOut(durationMs: Long) = renderer.fadeOut(durationMs)

    fun release() {
        released = true
        motion.play(false, false)
        // ExoPlayer releases OverlayEffect's bitmap and GL texture on its own GL thread.
    }

    fun effects(): List<Effect> = buildList {
        if (settings.scene.parallax) {
            val tilt = Matrix()
            add(MatrixTransformation {
                tilt.setScale(OVERSCAN, OVERSCAN)
                // Media3 uses normalized device coordinates, with positive Y pointing up.
                tilt.postTranslate(2f * motion.dx, -2f * motion.dy)
                tilt
            })
        }

        // Bound the transparent layer rather than repeatedly uploading a screen-sized bitmap.
        // Parallax runs independently as a matrix, and unchanged overlays reuse their texture.
        val overlay = object : CanvasOverlay(false) {
            private val maxEdge = when {
                fps <= 15 -> 640
                settings.scene.clock -> 1440
                else -> 1024
            }
            private var layout = StaticOverlaySettings.Builder().build()
            private var redraw = true
            private var nextFrame = 0L
            private val period = 1_000_000_000L / fps.coerceIn(1, 60)

            override fun configure(videoSize: androidx.media3.common.util.Size) {
                super.configure(videoSize)
                val width = videoSize.width
                val height = videoSize.height
                val ratio = minOf(1f, maxEdge.toFloat() / max(width, height))
                val w = (width * ratio).roundToInt().coerceAtLeast(1)
                val h = (height * ratio).roundToInt().coerceAtLeast(1)
                setCanvasSize(w, h)
                layout = StaticOverlaySettings.Builder().setScale(width.toFloat() / w, height.toFloat() / h).build()
                redraw = true
                nextFrame = 0L
            }

            override fun getOverlaySettings(presentationTimeUs: Long) = layout

            override fun onDraw(canvas: Canvas, presentationTimeUs: Long) {
                if (released) return
                val now = SystemClock.elapsedRealtimeNanos()
                if (now + 500_000L < nextFrame || (!redraw && !renderer.active(settings.scene))) return
                nextFrame = (if (now - nextFrame > period) now else nextFrame) + period
                canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
                renderer.draw(canvas, settings)
                // Redraw once more when an effect ends so no last sparkle or fade remains.
                redraw = renderer.active(settings.scene)
            }
        }
        add(OverlayEffect(listOf(overlay)))
    }
}

package app.vela.wallpaper.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.vela.wallpaper.data.Selection
import app.vela.wallpaper.data.loadPhoto
import app.vela.wallpaper.engine.OVERSCAN
import app.vela.wallpaper.engine.SceneMotion
import app.vela.wallpaper.engine.SceneRenderer
import app.vela.wallpaper.engine.SceneTicker
import java.io.IOException
import kotlin.math.roundToInt

@Composable
internal fun ScenePreview(selection: Selection, state: PreviewState, hold: Boolean, fps: Int) {
    val context = LocalContext.current
    val scene = selection.settings.scene
    val photo = selection.clip.photo
    var bitmap by remember(selection.clip, state.retry) { mutableStateOf<Bitmap?>(null) }
    if (photo) {
        LaunchedEffect(selection.clip, state.retry) {
            state.ready = false
            state.error = null
            try {
                bitmap = loadPhoto(context, selection.clip, 2048)
                state.ready = true
            } catch (_: IOException) {
                state.error = "Photo unavailable. Choose the file again."
            }
        }
    }

    var resumed by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        resumed = true
        onPauseOrDispose { resumed = false }
    }
    val playing = resumed && state.ready && state.playing && !hold && state.error == null
    val latest by rememberUpdatedState(scene)
    var frame by remember { mutableIntStateOf(0) }
    val renderer = remember(state, fps) {
        lateinit var ticker: SceneTicker
        val motion = SceneMotion(context) { ticker.request() }
        val renderer = SceneRenderer(context, motion)
        ticker = SceneTicker(fps) {
            val options = latest
            state.videoView?.let { view ->
                val zoom = if (options.parallax) OVERSCAN else 1f
                view.scaleX = zoom
                view.scaleY = zoom
                view.translationX = motion.dx * view.width
                view.translationY = motion.dy * view.height
            }
            frame++
            renderer.active(options)
        }
        renderer to ticker
    }
    val (painter, ticker) = renderer
    val motion = painter.motion
    DisposableEffect(motion) {
        onDispose {
            ticker.stop()
            motion.play(false, false)
            state.videoView?.apply {
                scaleX = 1f
                scaleY = 1f
                translationX = 0f
                translationY = 0f
            }
        }
    }
    // Switching a look or dragging an intensity slider shouldn't recalibrate the gyro.
    LaunchedEffect(motion, playing, scene) {
        motion.play(playing, scene.parallax)
        ticker.request()
    }

    // Observe the initial pass without consuming gestures used by controls or tap-to-hide.
    val touches = if (playing && (scene.interactive || scene.ripple)) Modifier.pointerInput(motion) {
        awaitPointerEventScope {
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull() ?: continue
                if (change.pressed) {
                    motion.touch(change.position.x / size.width.coerceAtLeast(1),
                        change.position.y / size.height.coerceAtLeast(1), !change.previousPressed, latest)
                }
            }
        }
    } else Modifier
    Canvas(Modifier.fillMaxSize().then(touches).graphicsLayer()) {
        // Observe the tick only during drawing, keeping recomposition out of the playback path.
        @Suppress("UNUSED_EXPRESSION")
        frame
        if (!photo || bitmap != null) {
            painter.draw(drawContext.canvas.nativeCanvas, selection.settings, bitmap,
                size.width.roundToInt(), size.height.roundToInt())
        }
    }
}

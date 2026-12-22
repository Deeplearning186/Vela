package app.vela.wallpaper.engine

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.os.SystemClock
import android.view.Choreographer
import android.view.Display
import android.view.MotionEvent
import android.view.Surface
import app.vela.wallpaper.data.SceneSettings
import kotlin.math.abs

/** Only schedule a frame while something can change. Preserve the cadence across missed vsyncs. */
internal class SceneTicker(fps: Int, private val render: () -> Boolean) : Choreographer.FrameCallback {
    private val clock = Choreographer.getInstance()
    private val period = 1_000_000_000L / fps.coerceIn(1, 60)
    private var deadline = 0L
    private var pending = false

    fun request() {
        if (!pending) {
            pending = true
            clock.postFrameCallback(this)
        }
    }

    override fun doFrame(frameTimeNanos: Long) {
        pending = false
        if (frameTimeNanos + 500_000L < deadline) {
            request()
            return
        }
        deadline = (if (frameTimeNanos - deadline > period) frameTimeNanos else deadline) + period
        if (render()) request()
    }

    fun stop() {
        clock.removeFrameCallback(this)
        pending = false
        deadline = 0L
    }
}

internal data class SceneTap(val x: Float, val y: Float, val time: Long)

/**
 * Sensor and touch events arrive on the main thread. Media3 samples these values from
 * its GL thread, while the photo engine and editor draw on the UI thread.
 */
internal class SceneMotion(context: Context, private val invalidate: () -> Unit = {}) : SensorEventListener {
    private val sensors = context.getSystemService(SensorManager::class.java)
    private val display = context.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)
    private val sensor = sensors?.run {
        getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
            ?: getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
            ?: getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    }
    private val rotation = FloatArray(9)
    private var centerX = 0f
    private var centerY = 0f
    private var upright = false
    private var centered = false
    private var listening = false
    @Volatile var dx = 0f
        private set
    @Volatile var dy = 0f
        private set
    @Volatile var tap: SceneTap? = null
        private set
    @Volatile private var elapsed = 0L
    @Volatile private var start = 0L
    val playing get() = start != 0L
    fun time(now: Long = SystemClock.uptimeMillis()): Long {
        val since = start
        return if (since == 0L) elapsed else elapsed + (now - since).coerceAtLeast(0)
    }

    fun play(playing: Boolean, parallax: Boolean) {
        if (playing != this.playing) {
            if (playing) start = SystemClock.uptimeMillis()
            else {
                elapsed = time()
                start = 0L
            }
        }
        if (playing && parallax && !listening && sensor != null) {
            centered = false
            listening = try {
                sensors?.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME) == true
            } catch (_: RuntimeException) {
                // Tilt is optional. Some devices deny sensor access in the background.
                false
            }
        } else if ((!playing || !parallax) && listening) {
            listening = false
            try {
                sensors?.unregisterListener(this)
            } catch (_: RuntimeException) {
                // Events are ignored once listening is false.
            }
        }
        if (!parallax) {
            dx = 0f
            dy = 0f
        }
    }

    fun touch(x: Float, y: Float, down: Boolean, scene: SceneSettings) {
        if (!playing || (!scene.interactive && !scene.ripple)) return
        val t = time()
        // A long drag should leave a series of expanding rings, not reset one on every sample.
        if (!down && t - (tap?.time ?: -1000L) < 190L) return
        tap = SceneTap(x.coerceIn(0f, 1f), y.coerceIn(0f, 1f), t)
        invalidate()
    }

    fun touch(event: MotionEvent, width: Int, height: Int, scene: SceneSettings) {
        if (event.actionMasked == MotionEvent.ACTION_DOWN || event.actionMasked == MotionEvent.ACTION_MOVE) {
            touch(event.x / width.coerceAtLeast(1), event.y / height.coerceAtLeast(1),
                event.actionMasked == MotionEvent.ACTION_DOWN, scene)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun onSensorChanged(event: SensorEvent) {
        if (!listening) return
        val v = event.values
        val vector = event.sensor.type == Sensor.TYPE_GAME_ROTATION_VECTOR ||
            event.sensor.type == Sensor.TYPE_ROTATION_VECTOR
        if (vector) SensorManager.getRotationMatrixFromVector(rotation, v)
        val gx = if (vector) rotation[6] else v[0] / SensorManager.GRAVITY_EARTH
        val gy = if (vector) rotation[7] else v[1] / SensorManager.GRAVITY_EARTH
        val gz = if (vector) rotation[8] else v[2] / SensorManager.GRAVITY_EARTH
        val orientation = display?.rotation
        val x = when (orientation) {
            Surface.ROTATION_90 -> -gy
            Surface.ROTATION_180 -> -gx
            Surface.ROTATION_270 -> gy
            else -> gx
        }
        val y = when (orientation) {
            Surface.ROTATION_90 -> gx
            Surface.ROTATION_180 -> -gy
            Surface.ROTATION_270 -> -gx
            else -> gy
        }
        if (!centered) {
            centered = true
            upright = abs(y) > .68f
            centerX = x
            centerY = if (upright) -gz else y
        }
        // The background moves within a 4% overscan margin. Smooth the signal and
        // suppress tiny changes so a phone sitting flat does not redraw constantly.
        val tx = ((centerX - x) * .105f).coerceIn(-.038f, .038f)
        val ty = (((if (upright) -gz else y) - centerY) * .105f).coerceIn(-.038f, .038f)
        if (abs(dx - tx) < .0007f && abs(dy - ty) < .0007f) return
        dx += (tx - dx) * .22f
        dy += (ty - dy) * .22f
        invalidate()
    }
}

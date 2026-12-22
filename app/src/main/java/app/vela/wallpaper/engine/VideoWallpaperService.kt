package app.vela.wallpaper.engine

import android.app.wallpaper.WallpaperDescription
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.service.wallpaper.WallpaperService
import android.util.Log
import android.util.Size
import android.view.SurfaceHolder
import android.view.GestureDetector
import android.view.MotionEvent
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import app.vela.wallpaper.data.Quality
import app.vela.wallpaper.data.QueueStore
import app.vela.wallpaper.data.Selection
import app.vela.wallpaper.data.WallpaperStore

private const val TAG = "VelaWallpaper"

class VideoWallpaperService : WallpaperService() {
    private val store by lazy { WallpaperStore(this) }
    private val queue by lazy { QueueStore(this) }
    private val battery by lazy { getSystemService(BatteryManager::class.java)!! }
    private val power by lazy { getSystemService(PowerManager::class.java)!! }

    override fun onCreateEngine(): Engine =
        if (Build.VERSION.SDK_INT >= 36) PreviewAwareEngine() else VideoEngine()

    @RequiresApi(36)
    private inner class PreviewAwareEngine : VideoEngine() {
        override fun onApplyWallpaper(which: Int): WallpaperDescription? {
            if (isPreview) store.acceptPreview()
            return null
        }
    }

    // Android can run a preview alongside an applied wallpaper, each with its own surface.
    private open inner class VideoEngine : Engine() {
        private val main = Handler(Looper.getMainLooper())
        private lateinit var selection: Selection
        private var unsubscribe: (() -> Unit)? = null
        private var unsubscribeQueue: (() -> Unit)? = null
        private var photo: PhotoWallpaper? = null
        private var scene: VideoScene? = null
        private var quality = Quality.BALANCED
        private var warm = false
        private var running = false
        private var skipOnTap = false
        private var touchEffects = false
        private var transitions = false
        private var fading = false
        private val refresh = Runnable { updatePlayback() }
        private val handoff = Runnable {
            releasePlayer()
            fading = false
            updatePlayback()
        }
        private val gestures by lazy {
            GestureDetector(this@VideoWallpaperService, object : GestureDetector.SimpleOnGestureListener() {
                override fun onDown(e: MotionEvent) = true
                override fun onDoubleTap(e: MotionEvent): Boolean {
                    if (running && skipOnTap) {
                        queue.resolve(store.current(isPreview), store.library(), store.favorites, skip = true)
                        return true
                    }
                    return false
                }
            }, main)
        }
        private var stopThermalMonitor: (() -> Unit)? = null
        private var overheated = false
        private var destroyed = false
        private var visible = false
        private var size: Size? = null
        private var player: ExoPlayer? = null
        private var positionMs = 0L
        private var screenOff = false
        private var settingsChanged = true
        private var reapply = false
        private var attempt = 0L
        private val recovery = PlaybackRecovery()
        private val retry = Runnable {
            recovery.retry()
            updatePlayback()
        }
        private val powerReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                when (intent.action) {
                    Intent.ACTION_SCREEN_OFF -> screenOff = true
                    Intent.ACTION_SCREEN_ON -> screenOff = false
                }
                updatePlayback()
            }
        }

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            selection = store.current(isPreview)
            // Android can synchronously dispatch onSurfaceChanged when these flags are set.
            setOffsetNotificationsEnabled(false)
            setTouchEventsEnabled(true)
            unsubscribe = store.observe(onApplied = {
                reapply = true
                scheduleRefresh()
            }) { scheduleRefresh() }
            unsubscribeQueue = queue.observe { if (visible) scheduleRefresh() }
            val events = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_BATTERY_CHANGED)
                addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
                addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
            }
            ContextCompat.registerReceiver(
                this@VideoWallpaperService, powerReceiver, events, ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            if (Build.VERSION.SDK_INT >= 29) {
                try {
                    stopThermalMonitor = monitorHeat()
                } catch (_: RuntimeException) {
                    Log.w(TAG, "Thermal monitoring unavailable")
                }
            }
        }

        @RequiresApi(29)
        private fun monitorHeat(): () -> Unit {
            val initial = power.currentThermalStatus
            val listener = PowerManager.OnThermalStatusChangedListener { status ->
                warm = status >= PowerManager.THERMAL_STATUS_MODERATE
                overheated = status >= PowerManager.THERMAL_STATUS_SEVERE
                updatePlayback()
            }
            power.addThermalStatusListener(listener)
            warm = initial >= PowerManager.THERMAL_STATUS_MODERATE
            overheated = initial >= PowerManager.THERMAL_STATUS_SEVERE
            return { power.removeThermalStatusListener(listener) }
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            val next = if (height > 0 && width > 0) Size(width, height) else null
            if (next != size) {
                resetSession()
                size = next
            }
            updatePlayback()
        }

        override fun onVisibilityChanged(visible: Boolean) {
            this.visible = visible
            updatePlayback()
        }

        override fun onTouchEvent(event: MotionEvent) {
            if (!running) return
            if (skipOnTap) gestures.onTouchEvent(event)
            if (!touchEffects) return
            scene?.touch(event)
            photo?.touch(event)
        }

        private fun scheduleRefresh() {
            settingsChanged = true
            main.removeCallbacks(refresh)
            main.post(refresh)
        }

        private fun updatePlayback() {
            if (destroyed) return
            main.removeCallbacks(refresh)
            val mode = playbackMode(
                hasSurface = size != null && surfaceHolder.surface.isValid,
                visible = visible, interactive = !screenOff && power.isInteractive, overheated = overheated,
                powerSave = power.isPowerSaveMode, pauseOnSaver = store.pauseOnSaver,
            )
            if (mode == PlaybackMode.RELEASE) {
                running = false
                resetSession()
                return
            }
            val play = mode == PlaybackMode.PLAY
            // Battery and clock broadcasts must not advance a frozen playlist, restart
            // the decoder at a different quality or force an effect change as we dim.
            if (!play && !settingsChanged && !fading && (player != null || photo != null)) {
                if (running) {
                    try {
                        setPlaying(false)
                    } catch (error: RuntimeException) {
                        onFailure(error.javaClass.simpleName)
                    }
                }
                return
            }
            if (fading && play && !reapply) return
            settingsChanged = false
            val config = queue.playlist
            val fallback = store.current(isPreview)
            val result = if (config.enabled) queue.resolve(fallback, store.library(), store.favorites) else null
            val next = result?.selection ?: fallback
            val profile = effectiveQuality(store.profile, store.automatic, power.isPowerSaveMode,
                battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY),
                store.threshold, battery.isCharging, warm)
            val fade = config.enabled && store.motion && android.animation.ValueAnimator.areAnimatorsEnabled()
            // Let the outgoing scene dim before recycling its one decoder.
            if (running && play && transitions && fade && !reapply &&
                selection.clip.uri != next.clip.uri && (photo != null || scene != null)) {
                fading = true
                scene?.fadeOut(220)
                photo?.fadeOut(220)
                main.postDelayed(handoff, 225)
                return
            }
            if (reapply || fading || selection != next || quality != profile || transitions != fade) {
                resetSession()
                if (reapply || selection.clip.uri != next.clip.uri ||
                    selection.settings.startMs != next.settings.startMs ||
                    selection.settings.endMs != next.settings.endMs) positionMs = 0L
                selection = next
                quality = profile
                transitions = fade
                reapply = false
            }
            val style = selection.settings.scene
            skipOnTap = config.enabled && config.doubleTap
            touchEffects = style.ripple || style.interactive
            if (play) result?.delayMs?.let { main.postDelayed(refresh, it.coerceAtLeast(1L)) }
            if (!recovery.canPrepare) return
            try {
                if (player == null && photo == null) preparePlayer(play)
                setPlaying(play)
            } catch (error: RuntimeException) {
                onFailure(error.javaClass.simpleName)
            }
        }

        private fun setPlaying(play: Boolean) {
            running = play
            player?.playWhenReady = play
            scene?.play(play)
            photo?.play(play)
        }

        private fun preparePlayer(play: Boolean) {
            val target = size ?: return
            val (clip, settings) = selection
            val token = ++attempt
            recovery.started(SystemClock.uptimeMillis())
            // Media3 can dispatch multiple errors during teardown. Only the owning
            // attempt may schedule recovery, and never from inside a player callback.
            fun failed(reason: String) {
                main.post { if (!destroyed && token == attempt) onFailure(reason) }
            }
            if (clip.photo) {
                val fps = if (recovery.direct) Quality.ECO.fps else quality.fps
                val image = PhotoWallpaper(this@VideoWallpaperService, surfaceHolder, selection, fps,
                    onFirstFrame = { if (!isPreview && token == attempt) PlaybackNotice.ready(false) }) {
                    failed("photo unavailable")
                }
                photo = image
                if (transitions && play) image.fadeIn(340)
                return
            }
            if (!recovery.direct && (settings.scene.enabled || transitions)) {
                scene = VideoScene(this@VideoWallpaperService, selection, target, quality.fps)
                if (transitions && play) scene?.fadeIn(340)
            }
            val video = createVideoPlayer(this@VideoWallpaperService, clip, settings, target,
                targetFps = quality.fps, overlays = scene?.effects().orEmpty(),
                directPlayback = recovery.direct, onFailure = ::failed)
            player = video
            if (!isPreview) {
                video.addListener(object : Player.Listener {
                    override fun onRenderedFirstFrame() {
                        if (token == attempt) PlaybackNotice.ready(recovery.direct)
                    }
                })
            }
            video.setVideoSurfaceHolder(surfaceHolder)
            if (positionMs in 1 until selection.lengthMs) video.seekTo(positionMs)
            video.prepare()
        }

        private fun onFailure(reason: String) {
            val handoffDue = fading
            releasePlayer()
            positionMs = 0L
            // Never substitute Meadow for a missing file, a busy decoder or a lost
            // surface. On repeated failures bypass GL, keeping the URI, trim and speed.
            if (handoffDue) return
            if (!visible || screenOff || !power.isInteractive || !surfaceHolder.surface.isValid) {
                resetSession()
                return
            }
            val delay = recovery.failed(SystemClock.uptimeMillis())
            if (delay != null) {
                Log.w(TAG, "Retrying selected wallpaper in ${delay}ms ($reason)")
                main.postDelayed(retry, delay)
            } else {
                Log.w(TAG, "Wallpaper unavailable after retries ($reason)")
                if (!isPreview) PlaybackNotice.unavailable()
            }
        }

        private fun resetSession() {
            main.removeCallbacks(handoff)
            main.removeCallbacks(retry)
            fading = false
            recovery.reset()
            releasePlayer()
        }

        private inline fun cleanup(action: () -> Unit) {
            try {
                action()
            } catch (error: RuntimeException) {
                Log.w(TAG, "Cleanup failed: ${error.javaClass.simpleName}")
            }
        }

        private fun releasePlayer() {
            ++attempt
            val image = photo
            val video = player
            val effects = scene
            photo = null
            player = null
            scene = null
            cleanup { image?.release() }
            if (video != null) {
                cleanup { positionMs = video.currentPosition.coerceAtLeast(0L) }
                cleanup { video.release() }
            }
            cleanup { effects?.release() }
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            size = null
            updatePlayback()
            super.onSurfaceDestroyed(holder)
        }

        override fun onDestroy() {
            destroyed = true
            unsubscribe?.invoke()
            unsubscribeQueue?.invoke()
            cleanup { stopThermalMonitor?.invoke() }
            cleanup { unregisterReceiver(powerReceiver) }
            releasePlayer()
            main.removeCallbacksAndMessages(null)
            super.onDestroy()
        }
    }
}

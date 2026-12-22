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
import android.service.wallpaper.WallpaperService
import android.util.Size
import android.view.SurfaceHolder
import android.view.GestureDetector
import android.view.MotionEvent
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import androidx.media3.exoplayer.ExoPlayer
import app.vela.wallpaper.data.PlaybackSettings
import app.vela.wallpaper.data.Quality
import app.vela.wallpaper.data.QueueStore
import app.vela.wallpaper.data.Selection
import app.vela.wallpaper.data.WallpaperStore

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
        private var usingDemo = false
        private var failed = false
        private val powerReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = updatePlayback()
        }

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            setOffsetNotificationsEnabled(false)
            selection = store.current(isPreview)
            // Android can synchronously dispatch onSurfaceChanged when this flag is set.
            // Register once, then gate the handlers as the playlist and scene change.
            setTouchEventsEnabled(true)
            unsubscribe = store.observe { scheduleRefresh() }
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
            if (Build.VERSION.SDK_INT >= 29) stopThermalMonitor = monitorHeat()
        }

        @RequiresApi(29)
        private fun monitorHeat(): () -> Unit {
            warm = power.currentThermalStatus >= PowerManager.THERMAL_STATUS_MODERATE
            overheated = power.currentThermalStatus >= PowerManager.THERMAL_STATUS_SEVERE
            val listener = PowerManager.OnThermalStatusChangedListener { status ->
                warm = status >= PowerManager.THERMAL_STATUS_MODERATE
                overheated = status >= PowerManager.THERMAL_STATUS_SEVERE
                updatePlayback()
            }
            power.addThermalStatusListener(listener)
            return { power.removeThermalStatusListener(listener) }
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            val next = if (height > 0 && width > 0) Size(width, height) else null
            if (next != size) {
                releasePlayer()
                size = next
            }
            updatePlayback()
        }

        override fun onVisibilityChanged(visible: Boolean) {
            // A temporary decoder shortage may have sent the last session to fallback.
            if (visible && !this.visible && (usingDemo || failed)) {
                usingDemo = false
                failed = false
                positionMs = 0L
            }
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
            main.removeCallbacks(refresh)
            main.post(refresh)
        }

        private fun updatePlayback() {
            if (destroyed) return
            main.removeCallbacks(refresh)
            val mode = playbackMode(
                hasSurface = size != null && surfaceHolder.surface.isValid,
                visible = visible, interactive = power.isInteractive, overheated = overheated,
                powerSave = power.isPowerSaveMode, pauseOnSaver = store.pauseOnSaver,
            )
            if (mode == PlaybackMode.RELEASE) {
                running = false
                main.removeCallbacks(handoff)
                fading = false
                releasePlayer()
                return
            }
            val play = mode == PlaybackMode.PLAY
            val config = queue.playlist
            val fallback = store.current(isPreview)
            val result = if (config.enabled) queue.resolve(fallback, store.library(), store.favorites) else null
            val next = result?.selection ?: fallback
            val profile = effectiveQuality(store.profile, store.automatic, power.isPowerSaveMode,
                battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY),
                store.threshold, battery.isCharging, warm)
            val fade = config.enabled && store.motion && android.animation.ValueAnimator.areAnimatorsEnabled()
            // Let the outgoing scene dim before recycling its one decoder.
            if (fading && play) return
            if (running && play && transitions && fade && !usingDemo &&
                selection.clip.uri != next.clip.uri && (photo != null || scene != null)) {
                fading = true
                scene?.fadeOut(220)
                photo?.fadeOut(220)
                main.postDelayed(handoff, 225)
                return
            }
            if (fading) {
                main.removeCallbacks(handoff)
                fading = false
                releasePlayer()
            }
            if (selection != next || quality != profile || transitions != fade) {
                releasePlayer()
                if (usingDemo || selection.clip.uri != next.clip.uri ||
                    selection.settings.startMs != next.settings.startMs ||
                    selection.settings.endMs != next.settings.endMs) positionMs = 0L
                selection = next
                quality = profile
                transitions = fade
                usingDemo = false
                failed = false
            }
            running = play
            val style = selection.settings.scene
            skipOnTap = config.enabled && config.doubleTap
            touchEffects = style.ripple || style.interactive
            if (play) result?.delayMs?.let { main.postDelayed(refresh, it.coerceAtLeast(1L)) }
            if (failed) return
            if (player == null && photo == null) preparePlayer()
            player?.playWhenReady = play
            scene?.play(play)
            photo?.play(play)
        }

        private fun preparePlayer() {
            val clip = if (usingDemo) store.demo() else selection.clip
            val settings = if (usingDemo) PlaybackSettings() else selection.settings
            try {
                val target = size ?: return
                if (clip.photo) {
                    lateinit var image: PhotoWallpaper
                    image = PhotoWallpaper(this@VideoWallpaperService, surfaceHolder, selection, quality.fps) {
                        main.post { if (photo === image) onFailure() }
                    }
                    photo = image
                    if (transitions && running) image.fadeIn(340)
                    return
                }
                if (!usingDemo && (settings.scene.enabled || transitions)) {
                    scene = VideoScene(this@VideoWallpaperService, selection, target, quality.fps).also {
                        it.play(running)
                        if (transitions && running) it.fadeIn(340)
                    }
                }
                lateinit var created: ExoPlayer
                created = createVideoPlayer(this@VideoWallpaperService, clip, settings, target,
                    targetFps = if (usingDemo) null else quality.fps, overlays = scene?.effects().orEmpty()) {
                    // Don't release a player while Media3 is dispatching its events.
                    main.post { if (player === created) onFailure() }
                }
                player = created
                created.setVideoSurfaceHolder(surfaceHolder)
                if (positionMs > 0L) created.seekTo(positionMs)
                created.prepare()
            } catch (_: RuntimeException) {
                onFailure()
            }
        }

        private fun onFailure() {
            releasePlayer()
            positionMs = 0L
            // A file can disappear or lose its URI grant. Do not overwrite the user's
            // selection, and never spin retrying a decoder that is unavailable.
            if (usingDemo) {
                failed = true
                return
            }
            usingDemo = true
            updatePlayback()
        }

        private fun releasePlayer() {
            photo?.release()
            photo = null
            player?.let {
                player = null
                positionMs = it.currentPosition.coerceAtLeast(0L)
                it.release()
            }
            scene?.release()
            scene = null
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            size = null
            updatePlayback()
            failed = false
            super.onSurfaceDestroyed(holder)
        }

        override fun onDestroy() {
            destroyed = true
            unsubscribe?.invoke()
            unsubscribeQueue?.invoke()
            stopThermalMonitor?.invoke()
            unregisterReceiver(powerReceiver)
            releasePlayer()
            main.removeCallbacksAndMessages(null)
            super.onDestroy()
        }
    }
}

package app.vela.wallpaper.engine

import android.app.wallpaper.WallpaperDescription
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.service.wallpaper.WallpaperService
import android.util.Size
import android.view.SurfaceHolder
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import androidx.media3.exoplayer.ExoPlayer
import app.vela.wallpaper.data.PlaybackSettings
import app.vela.wallpaper.data.Selection
import app.vela.wallpaper.data.WallpaperStore

class VideoWallpaperService : WallpaperService() {
    private val store by lazy { WallpaperStore(this) }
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
            unsubscribe = store.observe {
                val next = store.current(isPreview)
                if (next != selection) {
                    releasePlayer()
                    if (usingDemo || selection.clip.uri != next.clip.uri ||
                        selection.settings.startMs != next.settings.startMs ||
                        selection.settings.endMs != next.settings.endMs
                    ) {
                        positionMs = 0L
                    }
                    selection = next
                    usingDemo = false
                    failed = false
                    updatePlayback()
                }
            }
            val events = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
            }
            ContextCompat.registerReceiver(
                this@VideoWallpaperService, powerReceiver, events, ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            if (Build.VERSION.SDK_INT >= 29) stopThermalMonitor = monitorHeat()
        }

        @RequiresApi(29)
        private fun monitorHeat(): () -> Unit {
            overheated = power.currentThermalStatus >= PowerManager.THERMAL_STATUS_SEVERE
            val listener = PowerManager.OnThermalStatusChangedListener { status ->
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

        private fun updatePlayback() {
            if (destroyed || failed) return
            val mode = playbackMode(
                hasSurface = size != null && surfaceHolder.surface.isValid,
                visible = visible,
                interactive = power.isInteractive,
                overheated = overheated,
                powerSave = power.isPowerSaveMode,
                pauseOnSaver = selection.settings.pauseOnSaver,
            )
            if (mode == PlaybackMode.RELEASE) {
                releasePlayer()
                return
            }
            // In HOLD a newly prepared player displays one frame. An existing one freezes
            // in place. No timers, wake locks or callbacks per video frame are needed.
            if (player == null) preparePlayer()
            player?.playWhenReady = mode == PlaybackMode.PLAY
        }

        private fun preparePlayer() {
            val clip = if (usingDemo) store.demo() else selection.clip
            val settings = if (usingDemo) PlaybackSettings() else selection.settings
            try {
                lateinit var created: ExoPlayer
                created = createVideoPlayer(this@VideoWallpaperService, clip, settings, size) {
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
            if (usingDemo || (selection.clip.uri == store.demo().uri && selection.settings == PlaybackSettings())) {
                failed = true
                return
            }
            usingDemo = true
            updatePlayback()
        }

        private fun releasePlayer() {
            val old = player ?: return
            player = null
            positionMs = old.currentPosition.coerceAtLeast(0L)
            old.release()
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            size = null
            releasePlayer()
            failed = false
            super.onSurfaceDestroyed(holder)
        }

        override fun onDestroy() {
            destroyed = true
            unsubscribe?.invoke()
            stopThermalMonitor?.invoke()
            unregisterReceiver(powerReceiver)
            releasePlayer()
            main.removeCallbacksAndMessages(null)
            super.onDestroy()
        }
    }
}

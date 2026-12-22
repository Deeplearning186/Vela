package app.vela.wallpaper.engine

import android.graphics.Rect
import android.graphics.SurfaceTexture
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.vela.wallpaper.data.Look
import app.vela.wallpaper.data.PlaybackSettings
import app.vela.wallpaper.data.WallpaperStore
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VideoPlayerTest {
    @Test
    fun pausedPlayerRendersOneFrameOfTheMutedTrimmedLoop() {
        verifyPausedFrame(PlaybackSettings(speed = 0.5f, startMs = 1_000L, endMs = 3_000L))
    }

    @Test
    fun pausedWallpaperRendersWithLookAndDimming() {
        verifyPausedFrame(PlaybackSettings(speed = 0.5f, startMs = 1_000L, endMs = 3_000L, look = Look.DUSK, dim = 30))
    }

    @Test
    fun directRecoveryPreservesTrimSpeedAndUriWhenEffectsAreDisabled() {
        verifyPausedFrame(PlaybackSettings(speed = 0.5f, startMs = 1_000L, endMs = 3_000L,
            fit = true, look = Look.DUSK, dim = 30), direct = true)
    }

    private fun verifyPausedFrame(settings: PlaybackSettings, direct: Boolean = false) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = instrumentation.targetContext
        val clip = WallpaperStore(app).demo()
        val texture = SurfaceTexture(false).apply { setDefaultBufferSize(360, 640) }
        val outputSurface = Surface(texture)
        val firstFrame = CountDownLatch(1)
        var failure: String? = null
        var player: ExoPlayer? = null
        try {
            instrumentation.runOnMainSync {
                val video = createVideoPlayer(app, clip, settings, android.util.Size(360, 640),
                    directPlayback = direct) {
                    failure = it
                    firstFrame.countDown()
                }
                player = video
                video.addListener(object : Player.Listener {
                    override fun onRenderedFirstFrame() = firstFrame.countDown()
                })
                // As in WallpaperService, report the output size. A bare Surface has
                // no dimensions and Media3 will drop frames that need a GPU pass.
                val holder = object : SurfaceHolder by SurfaceView(app).holder {
                    override fun getSurface(): Surface = outputSurface
                    override fun getSurfaceFrame() = Rect(0, 0, 360, 640)
                }
                video.setVideoSurfaceHolder(holder)
                video.prepare()
            }
            assertTrue("Timed out waiting for a decoded frame", firstFrame.await(20, TimeUnit.SECONDS))
            assertNull(failure)
            instrumentation.runOnMainSync {
                val video = checkNotNull(player)
                assertEquals(clip.uri, video.currentMediaItem?.localConfiguration?.uri.toString())
                if (direct) assertEquals(C.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING, video.videoScalingMode)
                assertFalse(video.playWhenReady)
                assertEquals(0L, video.currentPosition)
                assertEquals(2_000L, video.duration)
                assertEquals(0.5f, video.playbackParameters.speed, 0f)
                assertEquals(Player.REPEAT_MODE_ONE, video.repeatMode)
                assertTrue(C.TRACK_TYPE_AUDIO in video.trackSelectionParameters.disabledTrackTypes)
                assertEquals(0f, video.volume, 0f)
            }
        } finally {
            instrumentation.runOnMainSync { player?.release() }
            outputSurface.release()
            texture.release()
        }
    }
}

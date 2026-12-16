package app.vela.wallpaper.engine

import android.graphics.SurfaceTexture
import android.view.Surface
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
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
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = instrumentation.targetContext
        val clip = WallpaperStore(app).demo()
        val settings = PlaybackSettings(speed = 0.5f, startMs = 1_000L, endMs = 3_000L)
        val texture = SurfaceTexture(false).apply { setDefaultBufferSize(360, 640) }
        val surface = Surface(texture)
        val firstFrame = CountDownLatch(1)
        var failure: String? = null
        var player: ExoPlayer? = null
        try {
            instrumentation.runOnMainSync {
                val video = createVideoPlayer(app, clip, settings, android.util.Size(360, 640)) {
                    failure = it
                    firstFrame.countDown()
                }
                player = video
                video.addListener(object : Player.Listener {
                    override fun onRenderedFirstFrame() = firstFrame.countDown()
                })
                video.setVideoSurface(surface)
                video.prepare()
            }
            assertTrue("Timed out waiting for a decoded frame", firstFrame.await(20, TimeUnit.SECONDS))
            assertNull(failure)
            instrumentation.runOnMainSync {
                val video = checkNotNull(player)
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
            surface.release()
            texture.release()
        }
    }
}

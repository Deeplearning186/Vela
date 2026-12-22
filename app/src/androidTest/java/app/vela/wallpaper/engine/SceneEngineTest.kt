package app.vela.wallpaper.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.graphics.SurfaceTexture
import android.net.Uri
import android.util.Size
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.vela.wallpaper.data.*
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SceneEngineTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext

    @Test fun effectsClockAndTouchRenderOnTransparentOverlay() {
        val target = Bitmap.createBitmap(360, 640, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(target)
        val pixels = IntArray(target.width * target.height)
        val motion = SceneMotion(app)
        val renderer = SceneRenderer(app, motion)
        fun visible(scene: SceneSettings): Boolean {
            target.eraseColor(Color.TRANSPARENT)
            renderer.draw(canvas, PlaybackSettings(scene = scene))
            target.getPixels(pixels, 0, 360, 0, 0, 360, 640)
            return pixels.any { it != 0 }
        }
        assertFalse(visible(SceneSettings()))
        SceneEffect.entries.filter { it != SceneEffect.NONE }.forEach { effect ->
            assertTrue(effect.title, visible(SceneSettings(effect = effect)))
            assertFalse(visible(SceneSettings(effect = effect, intensity = 0)))
        }
        assertTrue(visible(SceneSettings(clock = true)))
        val touch = SceneSettings(ripple = true, interactive = true)
        assertFalse(visible(touch))
        motion.play(true, false)
        motion.touch(.5f, .5f, true, touch)
        motion.play(false, false)
        assertTrue(visible(touch))
        assertFalse(renderer.active(touch))
    }

    @Test fun staticPhotoCanHandTheSameSurfaceToVideoWithOverlays() {
        val file = File.createTempFile("test-garden", ".png", app.cacheDir)
        val texture = SurfaceTexture(false).apply { setDefaultBufferSize(360, 640) }
        val output = Surface(texture)
        var photo: PhotoWallpaper? = null
        var overlay: VideoScene? = null
        var player: ExoPlayer? = null
        val photoFrame = CountDownLatch(1)
        val videoFrame = CountDownLatch(1)
        var failure: String? = null
        try {
            val image = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GREEN) }
            file.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
            val clip = Clip(Uri.fromFile(file).toString(), "Garden", 64, 64, 12_000, photo = true)
            val settings = PlaybackSettings(scene = SceneSettings(SceneEffect.LEAVES, parallax = true, clock = true))
            lateinit var holder: SurfaceHolder
            instrumentation.runOnMainSync {
                holder = object : SurfaceHolder by SurfaceView(app).holder {
                    override fun getSurface(): Surface = output
                    override fun getSurfaceFrame() = Rect(0, 0, 360, 640)
                }
                texture.setOnFrameAvailableListener { photoFrame.countDown() }
                photo = PhotoWallpaper(app, holder, Selection(clip, settings), 15) {
                    failure = "Photo could not be drawn"
                    photoFrame.countDown()
                }.apply { play(false) }
            }
            assertTrue("Photo frame timed out", photoFrame.await(15, TimeUnit.SECONDS))
            assertNull(failure)
            instrumentation.runOnMainSync {
                photo?.release()
                val meadow = WallpaperStore(app).demo()
                val size = Size(360, 640)
                val scene = VideoScene(app, Selection(meadow, settings), size, 15)
                overlay = scene
                val video = createVideoPlayer(app, meadow, settings, size, 15, scene.effects()) {
                    failure = it
                    videoFrame.countDown()
                }
                player = video
                video.addListener(object : Player.Listener {
                    override fun onRenderedFirstFrame() = videoFrame.countDown()
                })
                video.setVideoSurfaceHolder(holder)
                video.prepare()
            }
            assertTrue("Video frame timed out", videoFrame.await(20, TimeUnit.SECONDS))
            assertNull(failure)
        } finally {
            instrumentation.runOnMainSync {
                photo?.release()
                overlay?.release()
                player?.release()
            }
            output.release()
            texture.release()
            file.delete()
        }
    }
}

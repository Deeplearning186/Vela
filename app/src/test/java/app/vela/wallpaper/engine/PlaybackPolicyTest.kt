package app.vela.wallpaper.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackPolicyTest {
    @Test
    fun missingSurfaceHiddenAndScreenOffAlwaysReleaseTheDecoder() {
        for (surface in listOf(false, true)) {
            for (visible in listOf(false, true)) {
                for (interactive in listOf(false, true)) {
                    if (surface && visible && interactive) continue
                    assertEquals(
                        PlaybackMode.RELEASE,
                        playbackMode(surface, visible, interactive, true, true, true),
                    )
                    assertEquals(
                        PlaybackMode.RELEASE,
                        playbackMode(surface, visible, interactive, false, false, false),
                    )
                }
            }
        }
    }

    @Test
    fun visiblePlaybackHonorsBatteryPreferencesButAlwaysStopsForHeat() {
        fun visible(hot: Boolean, saver: Boolean, pause: Boolean) =
            playbackMode(true, true, true, hot, saver, pause)

        assertEquals(PlaybackMode.PLAY, visible(hot = false, saver = false, pause = true))
        assertEquals(PlaybackMode.PLAY, visible(hot = false, saver = true, pause = false))
        assertEquals(PlaybackMode.HOLD, visible(hot = false, saver = true, pause = true))
        assertEquals(PlaybackMode.HOLD, visible(hot = true, saver = false, pause = false))
    }

    @Test
    fun fitAndFillPreserveTheSourceAspectAcrossOrientations() {
        val aspects = listOf(3840f / 2160f, 2160f / 3840f, 1f, 9f / 20f, 21f / 9f)
        for (source in aspects) {
            for (view in aspects) {
                for (fit in listOf(true, false)) {
                    val scale = previewScale(source, view, fit)
                    assertEquals(source, view * scale.x / scale.y, 0.00001f)
                    assertTrue(scale.x == 1f || scale.y == 1f)
                    if (fit) assertTrue(scale.x <= 1f && scale.y <= 1f)
                    else assertTrue(scale.x >= 1f && scale.y >= 1f)
                }
            }
        }
    }
}

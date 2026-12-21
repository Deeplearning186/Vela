package app.vela.wallpaper.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class SelectionTest {
    private val video = Selection(Clip("content://clip", "UHD", 3840, 2160, 10_000))

    @Test
    fun fullRangeUsesEndOfSource() {
        val whole = video.withLoop(-1L, Long.MAX_VALUE)
        assertEquals(video, whole)
        assertFalse(whole.trimmed)
    }

    @Test
    fun invalidBoundsCannotCreateAnEmptyLoop() {
        assertEquals(1_000L, video.withLoop(3_000L, 200L).lengthMs)
        assertEquals(9_000L, video.withLoop(25_000L, 0L).settings.startMs)
        val short = video.copy(clip = video.clip.copy(durationMs = 300L))
        assertEquals(short, short.withLoop(123L, 145L))
    }

    @Test
    fun displaysDurationAndSpeed() {
        assertEquals("0:04.2", durationText(4_250, true))
        assertEquals("2:04:07", durationText(7_447_000))
        assertEquals("1×", speedText(1f))
        assertEquals("0.75×", speedText(0.75f))
    }

    @Test
    fun playbackTimeReflectsBothTrimAndSpeed() {
        val loop = video.withLoop(1_000, 4_000)
        assertEquals(3_000L, loop.lengthMs)
        assertEquals(6_000L, loop.copy(settings = loop.settings.copy(speed = .5f)).playTimeMs)
        assertEquals(2_400L, loop.copy(settings = loop.settings.copy(speed = 1.25f)).playTimeMs)
    }
}

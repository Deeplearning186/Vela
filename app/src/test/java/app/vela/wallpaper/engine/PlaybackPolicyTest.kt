package app.vela.wallpaper.engine

import app.vela.wallpaper.data.Quality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackPolicyTest {
    @Test
    fun oldImportsDoNotRequireAFrameDropShaderForMissingFps() {
        for (tier in Quality.entries) {
            assertNull(frameDropTarget(0f, 1f, tier.fps))
        }
        assertNull(frameDropTarget(24f, 1f, 30))
        assertNull(frameDropTarget(60f, .5f, 30))
        assertNull(frameDropTarget(120f, 1f, null))
        assertEquals(15f, frameDropTarget(24f, 2f, 30))
        assertEquals(30f, frameDropTarget(60f, 1f, 30))
    }

    @Test
    fun recoveryCannotSpinOnBatteryBroadcastsOrPermanentFailures() {
        val state = PlaybackRecovery()
        for (i in 0..2) {
            assertTrue(state.canPrepare)
            state.started(0)
            assertTrue(checkNotNull(state.failed(10)) > 0)
            assertFalse(state.canPrepare)
            assertNull(state.failed(20))
            state.retry()
            assertEquals(i >= 1, state.direct)
        }
        state.started(0)
        assertNull(state.failed(10))
        assertFalse(state.canPrepare)
        state.retry()
        assertFalse(state.canPrepare)
        state.reset()
        assertTrue(state.canPrepare)
        assertFalse(state.direct)
    }

    @Test
    fun newSurfaceCancelsBackoffAndStablePlaybackRenewsRetryBudget() {
        val state = PlaybackRecovery()
        state.started(0)
        val firstDelay = state.failed(10)
        state.reset()
        assertTrue(state.canPrepare)
        repeat(2) {
            state.started(0)
            state.failed(10)
            state.retry()
        }
        state.started(50)
        assertEquals(firstDelay, state.failed(65_000))
        assertTrue(state.direct)
    }

    @Test
    fun lowBatteryUsesEcoOnlyWhenUnpluggedAndTheRuleIsEnabled() {
        fun profile(percent: Int, threshold: Int = 15, charging: Boolean = false) =
            effectiveQuality(Quality.ULTRA, true, false, percent, threshold, charging, false)

        assertEquals(Quality.ECO, profile(15))
        assertEquals(Quality.ULTRA, profile(16))
        assertEquals(Quality.ULTRA, profile(8, charging = true))
        assertEquals(Quality.ULTRA, profile(0, threshold = 0))
        assertEquals(Quality.ULTRA, profile(Int.MIN_VALUE))
    }

    @Test
    fun adaptiveQualityLeavesTheChosenProfileIntact() {
        for (tier in Quality.entries) {
            assertEquals(tier, effectiveQuality(tier, false, true, 6, 15, false, true))
            assertEquals(Quality.ECO, effectiveQuality(tier, true, false, 90, 15, true, true))
            assertEquals(Quality.ECO, effectiveQuality(tier, true, true, 90, 15, true, false))
            assertEquals(tier, effectiveQuality(tier, true, false, 90, 15, false, false))
        }
    }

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

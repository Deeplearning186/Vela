package app.vela.wallpaper.engine

import app.vela.wallpaper.data.Quality

internal fun effectiveQuality(
    profile: Quality,
    automatic: Boolean,
    powerSave: Boolean,
    battery: Int,
    threshold: Int,
    charging: Boolean,
    warm: Boolean,
): Quality = when {
    !automatic -> profile
    warm || powerSave || (!charging && threshold > 0 && battery in 0..threshold) -> Quality.ECO
    else -> profile
}

internal enum class PlaybackMode { RELEASE, HOLD, PLAY }

// Older imports don't have an FPS measurement. Forcing them through a frame-drop
// shader can break otherwise playable clips and is unnecessary for normal Fill.
internal fun frameDropTarget(sourceFps: Float, speed: Float, targetFps: Int?): Float? {
    val cap = (targetFps ?: return null) / speed
    return cap.takeIf { sourceFps > cap + .1f }
}

internal fun playbackMode(
    hasSurface: Boolean,
    visible: Boolean,
    interactive: Boolean,
    overheated: Boolean,
    powerSave: Boolean,
    pauseOnSaver: Boolean,
): PlaybackMode = when {
    !visible || !interactive || !hasSurface -> PlaybackMode.RELEASE
    overheated || (powerSave && pauseOnSaver) -> PlaybackMode.HOLD
    else -> PlaybackMode.PLAY
}

internal data class Scale(val x: Float, val y: Float)

/** A TextureView initially stretches both axes. Undo the stretch around the center. */
internal fun previewScale(videoAspect: Float, viewAspect: Float, fit: Boolean): Scale {
    val ratio = videoAspect / viewAspect
    return if ((ratio > 1f) != fit) Scale(ratio, 1f) else Scale(1f, 1f / ratio)
}

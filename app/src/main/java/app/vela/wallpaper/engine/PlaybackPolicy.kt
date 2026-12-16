package app.vela.wallpaper.engine

internal enum class PlaybackMode { RELEASE, HOLD, PLAY }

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

package app.vela.wallpaper.data

import kotlin.math.roundToLong

data class Clip(
    val uri: String,
    val title: String,
    val width: Int,
    val height: Int,
    val durationMs: Long,
    val rotation: Int = 0,
)

data class PlaybackSettings(
    val speed: Float = 1f,
    val fit: Boolean = false,
    val pauseOnSaver: Boolean = true,
    val startMs: Long = 0L,
    val endMs: Long = 0L, // Zero follows the end of the file.
    val look: Look = Look.ORIGINAL,
    val dim: Int = 0,
)

data class Selection(val clip: Clip, val settings: PlaybackSettings = PlaybackSettings()) {
    val endMs get() = settings.endMs.takeIf { it > 0 } ?: clip.durationMs
    val lengthMs get() = endMs - settings.startMs
    val playTimeMs get() = (lengthMs / settings.speed.toDouble()).roundToLong()
    val trimmed get() = lengthMs < clip.durationMs

    fun withLoop(start: Long, end: Long): Selection {
        val duration = clip.durationMs
        val minLength = minOf(1_000L, duration)
        val from = start.coerceIn(0, duration - minLength)
        val to = end.coerceIn(from + minLength, duration)
        return copy(settings = settings.copy(startMs = from, endMs = if (to == duration) 0 else to))
    }
}

fun durationText(ms: Long, precise: Boolean = false): String {
    val seconds = ms.coerceAtLeast(0) / 1000
    fun Long.two() = toString().padStart(2, '0')
    val prefix = if (seconds < 3600) "${seconds / 60}" else "${seconds / 3600}:${(seconds / 60 % 60).two()}"
    val tenths = if (precise) ".${ms.coerceAtLeast(0) / 100 % 10}" else ""
    return "$prefix:${(seconds % 60).two()}$tenths"
}

fun speedText(speed: Float) = speed.toString().removeSuffix(".0") + "×"

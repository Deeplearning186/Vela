package app.vela.wallpaper.engine

/**
 * One retry budget per visible surface and selection. A failed decoder never chooses
 * a different wallpaper. Ordinary refreshes must respect both the backoff and the limit.
 */
internal class PlaybackRecovery {
    private var failures = 0
    private var waiting = false
    private var startedAt = 0L
    var direct = false
        private set

    val canPrepare get() = !waiting && failures <= delays.size

    fun started(now: Long) {
        startedAt = now
    }

    fun failed(now: Long): Long? {
        if (!canPrepare) return null
        // A long-running decoder failing later gets a fresh budget. Keep the lighter
        // path for the rest of this session if we already had to switch to it.
        if (now - startedAt >= 60_000L) failures = 0
        failures++
        val delay = delays.getOrNull(failures - 1) ?: return null
        direct = direct || failures >= 2
        waiting = true
        return delay
    }

    fun retry() {
        waiting = false
    }

    fun reset() {
        failures = 0
        waiting = false
        direct = false
    }

    private companion object {
        val delays = longArrayOf(400L, 1_500L, 4_000L)
    }
}

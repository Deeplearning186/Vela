package app.vela.wallpaper.engine

/** The editor and wallpaper run in one process. Only report actual playback, never a picker preview. */
internal object PlaybackNotice {
    private var message: String? = null

    fun ready(direct: Boolean) {
        message = if (direct) {
            "Video playing in Fill without effects. Tap Reapply wallpaper to retry your settings."
        } else null
    }

    fun unavailable() {
        message = "Wallpaper unavailable. Try Reapply wallpaper or import the original file again."
    }

    fun consume(): String? = message.also { message = null }
}

package app.vela.wallpaper.engine

import android.content.Context
import android.graphics.Matrix
import android.util.Size
import android.view.TextureView
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.FrameDropEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.RgbMatrix
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import app.vela.wallpaper.data.Clip
import app.vela.wallpaper.data.Look
import app.vela.wallpaper.data.PlaybackSettings

/** Pass the actual wallpaper surface size, or null for a self-scaling TextureView. */
@OptIn(UnstableApi::class)
fun createVideoPlayer(
    context: Context,
    clip: Clip,
    settings: PlaybackSettings,
    wallpaperSize: Size?,
    targetFps: Int? = null,
    overlays: List<Effect> = emptyList(),
    onFailure: (String) -> Unit,
): ExoPlayer {
    val app = context.applicationContext
    val renderers = DefaultRenderersFactory(app)
        .setMediaCodecSelector { mime, secure, tunneled ->
            MediaCodecSelector.DEFAULT.getDecoderInfos(mime, secure, tunneled)
                .sortedByDescending { it.hardwareAccelerated }
        }
        .setEnableDecoderFallback(true)
    // Local clips don't need a streaming player's 50-second read-ahead.
    val loadControl = DefaultLoadControl.Builder()
        .setBufferDurationsMs(1_000, 3_000, 120, 300)
        .setTargetBufferBytes(16 * 1024 * 1024)
        .build()

    // Preserve the direct codec path for ordinary Fill. The editor applies its own
    // transform and color filter so that dragging the dim slider never restarts playback.
    val adjustColor = settings.look != Look.ORIGINAL || settings.dim != 0
    val sourceFps = if (clip.uri.endsWith("/raw/meadow") && clip.uri.startsWith("android.resource:")) 24f else clip.frameRate
    val cap = targetFps?.let { it / settings.speed }
    val limit = cap != null && (sourceFps == 0f || sourceFps > cap + .1f)
    val needsPresentation = wallpaperSize != null &&
        (settings.fit || clip.rotation % 180 != 0 || adjustColor || limit || overlays.isNotEmpty())
    val scaling = if (wallpaperSize != null && !needsPresentation) {
        C.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING
    } else {
        C.VIDEO_SCALING_MODE_SCALE_TO_FIT
    }
    val player = ExoPlayer.Builder(app, renderers)
        .setVideoScalingMode(scaling)
        .setLoadControl(loadControl)
        .build()
    try {
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            .setTrackTypeDisabled(C.TRACK_TYPE_METADATA, true)
            .build()
        player.volume = 0f
        player.repeatMode = Player.REPEAT_MODE_ONE
        player.setPlaybackSpeed(settings.speed)
        if (wallpaperSize != null && needsPresentation) {
            val layout = if (settings.fit) Presentation.LAYOUT_SCALE_TO_FIT
            else Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP
            // Letterboxing a 4K landscape source to a portrait aspect alone would specify
            // an 8K+ output height. Bound the render target to the actual surface.
            val effects = mutableListOf<Effect>()
            if (limit) effects.add(
                if (sourceFps > 0f) FrameDropEffect.createSimpleFrameDropEffect(sourceFps, cap)
                else FrameDropEffect.createDefaultFrameDropEffect(cap)
            )
            effects.add(Presentation.createForWidthAndHeight(wallpaperSize.width, wallpaperSize.height, layout))
            if (adjustColor) {
                // Media3 combines both matrices in one shader. Allocate once per player.
                val sdr = settings.look.glMatrix(settings.dim, hdr = false)
                val hdr = settings.look.glMatrix(settings.dim, hdr = true)
                effects.add(RgbMatrix { _, useHdr -> if (useHdr) hdr else sdr })
            }
            effects.addAll(overlays)
            player.setVideoEffects(effects)
        }
        player.addListener(object : Player.Listener {
            override fun onTracksChanged(tracks: Tracks) {
                if (!tracks.isEmpty && !tracks.isTypeSelected(C.TRACK_TYPE_VIDEO)) {
                    onFailure("This device can’t decode the video. Try an H.264 MP4.")
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                onFailure(
                    when (error.errorCode) {
                        PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
                        PlaybackException.ERROR_CODE_IO_NO_PERMISSION ->
                            "Video unavailable. Choose the file again."
                        PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES ->
                            "This device can’t decode this resolution or frame rate."
                        else -> "Can’t play this video. Try an H.264 MP4."
                    },
                )
            }
        })
        // The clipped timeline loops by itself. Seeks and currentPosition are relative
        // to its start, including after the service releases and reopens the file.
        val bounds = MediaItem.ClippingConfiguration.Builder()
            .setStartPositionMs(settings.startMs)
            .setEndPositionMs(if (settings.endMs == 0L) C.TIME_END_OF_SOURCE else settings.endMs)
            .build()
        player.setMediaItem(MediaItem.Builder().setUri(clip.uri).setClippingConfiguration(bounds).build())
        return player
    } catch (error: RuntimeException) {
        player.release()
        throw error
    }
}

/** Bind once per preview player. Compose may resize this view as the window changes. */
fun bindVideoPreview(
    player: ExoPlayer,
    view: TextureView,
    clip: Clip,
    settings: PlaybackSettings,
) {
    var aspect = clip.width.toFloat() / clip.height
    fun updateTransform() {
        val width = view.width.toFloat()
        val height = view.height.toFloat()
        if (width <= 0 || height <= 0) return
        val scale = previewScale(aspect, width / height, settings.fit)
        view.setTransform(Matrix().apply {
            setScale(scale.x, scale.y, width / 2f, height / 2f)
        })
    }
    view.isOpaque = !settings.fit
    player.addListener(object : Player.Listener {
        override fun onSurfaceSizeChanged(width: Int, height: Int) = updateTransform()

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            if (videoSize.width <= 0 || videoSize.height <= 0) return
            aspect = videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
            updateTransform()
        }
    })
    player.setVideoTextureView(view)
    updateTransform()
}

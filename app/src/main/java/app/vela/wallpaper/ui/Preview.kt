package app.vela.wallpaper.ui

import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.view.TextureView
import android.widget.TextClock
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.res.ResourcesCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import app.vela.wallpaper.R
import app.vela.wallpaper.data.Look
import app.vela.wallpaper.data.Selection
import app.vela.wallpaper.data.durationText
import app.vela.wallpaper.engine.bindVideoPreview
import app.vela.wallpaper.engine.createVideoPlayer
import kotlinx.coroutines.delay

@Stable
class PreviewState(autoplay: Boolean) {
    var videoView: TextureView? = null
    var playing by mutableStateOf(autoplay)
    var ready by mutableStateOf(false)
    var advancing by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var player by mutableStateOf<ExoPlayer?>(null)
    var bounds: Pair<Long, Long>? = null
    var position = 0L
    var retry by mutableIntStateOf(0)
}

@Composable
private fun VideoSurface(selection: Selection, state: PreviewState, hold: Boolean) {
    val (clip, settings) = selection
    var surface by remember { mutableStateOf<TextureView?>(null) }
    val filterPaint = remember(settings.look, settings.dim) {
        if (settings.look == Look.ORIGINAL && settings.dim == 0) null else Paint().apply {
            colorFilter = ColorMatrixColorFilter(settings.look.colorMatrix(settings.dim))
        }
    }
    AndroidView(factory = { TextureView(it).also { view -> surface = view } },
        modifier = Modifier.fillMaxSize(), update = { it.setLayerPaint(filterPaint) })
    val view = surface ?: return
    // Release during onPause, before the wallpaper picker needs the hardware decoder.
    LifecycleResumeEffect(view, state, settings.fit, settings.startMs, settings.endMs, state.retry) {
        state.videoView = view
        val bounds = settings.startMs to settings.endMs
        if (state.bounds != bounds) {
            state.bounds = bounds
            state.position = 0L
        }
        state.error = null
        state.ready = false
        var current: ExoPlayer? = null
        try {
            val player = createVideoPlayer(
                view.context, clip, settings, wallpaperSize = null,
            ) { message -> state.error = message }
            current = player
            bindVideoPreview(player, view, clip, settings)
            player.addListener(object : Player.Listener {
                override fun onRenderedFirstFrame() { state.ready = true }
                override fun onIsPlayingChanged(isPlaying: Boolean) { state.advancing = isPlaying }
            })
            if (state.position > 0L) player.seekTo(state.position)
            player.prepare()
            state.player = player
        } catch (_: RuntimeException) {
            current?.release()
            current = null
            state.error = "Can’t start the preview on this device."
        }
        onPauseOrDispose {
            if (state.videoView === view) state.videoView = null
            state.advancing = false
            state.ready = false
            state.player = null
            current?.let {
                state.position = it.currentPosition.coerceAtLeast(0L)
                it.release()
            }
        }
    }
    val player = state.player
    LaunchedEffect(player, state.playing, settings.speed, hold, state.error) {
        if (state.player !== player) return@LaunchedEffect
        player?.setPlaybackSpeed(settings.speed)
        player?.playWhenReady = state.playing && !hold && state.error == null
    }
}

@Composable
fun Preview(
    selection: Selection,
    state: PreviewState,
    full: Boolean,
    hold: Boolean,
    fps: Int,
    favorite: Boolean,
    onFavorite: () -> Unit,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var controls by remember(full) { mutableStateOf(true) }
    var clock by remember(full) { mutableStateOf(false) }
    val error = state.error
    val shape = RoundedCornerShape(if (full) 0.dp else 28.dp)
    BoxWithConstraints(
        modifier.clip(shape).background(Color.Black)
            .then(if (full) Modifier.clickable(onClickLabel = if (controls) "Hide controls" else "Show controls") {
                controls = !controls
            } else Modifier.border(1.dp, Hairline, shape)),
    ) {
        val compact = maxHeight < 320.dp
        val inset = if (compact) 14.dp else 20.dp
        val overlays = if (full) Modifier.safeDrawingPadding() else Modifier
        if (!selection.clip.photo) VideoSurface(selection, state, hold)
        if (selection.clip.photo || selection.settings.scene.enabled) {
            ScenePreview(selection, state, hold, fps)
        }
        if (!state.ready && error == null) {
            val poster = selection.clip.poster
            if (poster != null) {
                Still(painterResource(poster), selection.settings.look, selection.settings.dim, selection.settings.fit)
            } else {
                CircularProgressIndicator(Modifier.size(32.dp).align(Alignment.Center), color = Cream, strokeWidth = 3.dp)
            }
        }
        if (error != null) {
            Column(
                Modifier.fillMaxSize().background(Panel).padding(horizontal = 30.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(error, fontSize = 15.sp, textAlign = TextAlign.Center)
                TextButton({ state.retry++ }) { Text("Try again") }
            }
        }
        if (full) {
            val short = maxHeight < 500.dp
            Reveal(clock && !selection.settings.scene.clock && error == null, Modifier.align(Alignment.TopCenter).safeDrawingPadding()
                .padding(top = if (short) 52.dp else maxHeight * .12f)) {
                ClockOverlay(Modifier, short)
            }
            Spacer(Modifier.align(Alignment.TopCenter).fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars)
                .background(Brush.verticalGradient(listOf(Glass, Color.Transparent))))
        }
        Reveal(controls) {
            Box(Modifier.fillMaxSize()) {
                if (error == null) {
                    Spacer(Modifier.fillMaxWidth().fillMaxHeight(if (compact) .58f else .4f)
                        .align(Alignment.BottomCenter).background(Brush.verticalGradient(
                            listOf(Color.Transparent, Color(0x800E261E), Color(0xEF071E18)),
                        )))
                }
                Row(
                    overlays.align(Alignment.TopCenter).fillMaxWidth()
                        .padding(start = inset - 4.dp, end = inset - 10.dp, top = inset - 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (full && !selection.settings.scene.clock && error == null) {
                        Row(Modifier.clip(CircleShape).background(tint(if (clock) Cream else Glass))
                            .clickable(role = Role.Button) { clock = !clock }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Glyph(R.drawable.ic_clock, size = 18, tint = if (clock) Pine else Cream)
                            Text(if (clock) "Hide clock" else "Show clock", fontSize = 14.sp,
                                color = if (clock) Pine else Cream, fontWeight = FontWeight.Bold)
                        }
                    } else if (!full && error == null) {
                        Row(
                            Modifier.background(Glass, CircleShape).border(1.dp, Cream.copy(.23f), CircleShape)
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            Spacer(Modifier.size(7.dp).background(tint(if (state.playing) Color(0xFFC7F29D) else Sunlight), CircleShape))
                            Swap(state.playing) {
                                Text(if (it) "LIVE" else "PAUSED", color = Cream, fontSize = 11.sp,
                                    letterSpacing = 1.1.sp, fontWeight = FontWeight.ExtraBold)
                            }
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    if (!full) FavoriteButton(favorite, overlay = true, onClick = onFavorite)
                    RoundButton(
                        if (full) R.drawable.ic_close else R.drawable.ic_expand,
                        if (full) "Close preview" else "Full screen preview", Glass, 38, 21, tint = Cream, onClick = onExpand,
                    )
                }
                if (error == null) {
                    Column(overlays.align(Alignment.BottomCenter).fillMaxWidth()
                        .padding(horizontal = inset).padding(bottom = if (compact) 0.dp else 2.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f).padding(end = 10.dp)) {
                                Text(
                                    selection.clip.title, fontSize = if (compact) 25.sp else 32.sp,
                                    fontFamily = DisplayFace, fontWeight = FontWeight.Bold, color = Cream,
                                    letterSpacing = (-0.85).sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                                if (this@BoxWithConstraints.maxHeight >= 215.dp) {
                                    Spacer(Modifier.height(3.dp))
                                    val time = selection.playTimeMs
                                    val resolution = if (this@BoxWithConstraints.maxWidth < 277.dp * LocalDensity.current.fontScale) ""
                                        else "${selection.clip.width} × ${selection.clip.height}   •   "
                                    val caption = if (selection.clip.photo) "Photo" else "${durationText(time, time % 1000 != 0L)} loop"
                                    Text("$resolution$caption", color = Cream,
                                        fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                            RoundButton(
                                if (state.playing) R.drawable.ic_pause else R.drawable.ic_play,
                                if (state.playing) "Pause preview" else "Play preview",
                                Cream, 46, 23, tint = Pine,
                            ) { state.playing = !state.playing }
                        }
                        if (selection.clip.photo) Spacer(Modifier.height(22.dp)) else Scrubber(state, selection.lengthMs)
                    }
                }
            }
        }
    }
}

@Composable
private fun ClockOverlay(modifier: Modifier, compact: Boolean) {
    // Android handles time format, time zone changes and minute ticks while attached.
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        AndroidView(factory = { context ->
            TextClock(context).apply {
                format12Hour = "EEEE, MMMM d"
                format24Hour = format12Hour
                typeface = ResourcesCompat.getFont(context, R.font.manrope)
                fontVariationSettings = "'wght' 700"
                setTextColor(Cream.toArgb())
                setShadowLayer(8f, 0f, 3f, Color(0xF00C2419).toArgb())
                textSize = 18f
            }
        })
        AndroidView(factory = { context ->
            TextClock(context).apply {
                format12Hour = "h:mm"
                format24Hour = "HH:mm"
                typeface = ResourcesCompat.getFont(context, R.font.fraunces)
                fontVariationSettings = "'wght' 630, 'opsz' 64, 'SOFT' 60"
                setTextColor(Cream.toArgb())
                setShadowLayer(12f, 0f, 4f, Color(0xCB0C2419).toArgb())
                letterSpacing = -.045f
                gravity = android.view.Gravity.CENTER
                maxLines = 1
                includeFontPadding = false
            }
        }, modifier = Modifier.fillMaxWidth().height(if (compact) 72.dp else 100.dp), update = {
            it.setAutoSizeTextTypeUniformWithConfiguration(36, if (compact) 60 else 86, 2,
                android.util.TypedValue.COMPLEX_UNIT_SP)
        })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Scrubber(state: PreviewState, duration: Long) {
    val player = state.player
    var progress by remember(state) { mutableFloatStateOf(0f) }
    var dragging by remember(state) { mutableStateOf(false) }
    LaunchedEffect(player, dragging, state.advancing, state.ready) {
        if (player == null || dragging || !state.ready) return@LaunchedEffect
        do {
            progress = (player.currentPosition.toFloat() / duration).coerceIn(0f, 1f)
            delay(110)
        } while (state.advancing)
    }
    Slider(
        value = progress,
        onValueChange = { dragging = true; progress = it },
        onValueChangeFinished = {
            player?.seekTo((duration * progress).toLong().coerceAtMost(duration - 1))
            dragging = false
        },
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Preview position" },
        thumb = {
            Spacer(Modifier.size(if (dragging) 19.dp else 14.dp).enamel(Sunlight, depth = 2.dp)
                .border(1.5.dp, Cream, CircleShape))
        },
        track = {
            Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(Color(0x55FFFFFF))) {
                Spacer(Modifier.fillMaxWidth(progress).fillMaxHeight().background(Sunlight))
            }
        },
    )
}

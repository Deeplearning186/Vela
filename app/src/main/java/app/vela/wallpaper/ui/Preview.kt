package app.vela.wallpaper.ui

import android.view.TextureView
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import app.vela.wallpaper.R
import app.vela.wallpaper.data.Selection
import app.vela.wallpaper.data.durationText
import app.vela.wallpaper.engine.bindVideoPreview
import app.vela.wallpaper.engine.createVideoPlayer
import kotlinx.coroutines.delay

@Stable
class PreviewState(autoplay: Boolean) {
    var playing by mutableStateOf(autoplay)
    var ready by mutableStateOf(false)
    var advancing by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var player by mutableStateOf<ExoPlayer?>(null)
    var position = 0L
    var retry by mutableIntStateOf(0)
}

@Composable
private fun VideoSurface(selection: Selection, state: PreviewState, hold: Boolean) {
    val (clip, settings) = selection
    var surface by remember { mutableStateOf<TextureView?>(null) }
    AndroidView(factory = { TextureView(it).also { view -> surface = view } }, modifier = Modifier.fillMaxSize())
    val view = surface ?: return
    // Release during onPause, before the wallpaper picker needs the hardware decoder.
    LifecycleResumeEffect(view, state, settings.fit, state.retry) {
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
    onExpand: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var controls by remember(full) { mutableStateOf(true) }
    val error = state.error
    BoxWithConstraints(
        modifier.clip(RoundedCornerShape(if (full) 0.dp else 30.dp)).background(Color.Black)
            .then(if (full) Modifier.clickable { controls = !controls } else Modifier),
    ) {
        val compact = maxHeight < 300.dp
        val inset = if (compact) 14.dp else 22.dp
        VideoSurface(selection, state, hold)
        if (!state.ready && error == null) {
            if (selection.clip.uri.startsWith("android.resource:")) {
                Image(
                    painterResource(R.drawable.moonrise), null, Modifier.fillMaxSize(),
                    contentScale = if (selection.settings.fit) ContentScale.Fit else ContentScale.Crop,
                )
            } else {
                CircularProgressIndicator(Modifier.size(32.dp).align(Alignment.Center), strokeWidth = 3.dp)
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
        if (controls) {
            val overlays = if (full) Modifier.safeDrawingPadding() else Modifier
            if (error == null) {
                Spacer(Modifier.fillMaxWidth().fillMaxHeight(if (compact) 0.62f else 0.38f)
                    .align(Alignment.BottomCenter).background(Brush.verticalGradient(
                        listOf(Color.Transparent, Color(0x61080118), Color(0xE510091D)),
                    )))
            }
            Row(
                overlays.align(Alignment.TopCenter).fillMaxWidth()
                    .padding(start = inset - 4.dp, end = inset - 8.dp, top = inset - 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (error == null && !full) {
                    Row(
                        Modifier.background(Glass, CircleShape).padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Spacer(Modifier.size(7.dp).background(if (state.playing) Color(0xFF95F6CE) else Soft, CircleShape))
                        Text(if (state.playing) "LIVE" else "PAUSED", color = Color.White, fontSize = 11.sp,
                            letterSpacing = 1.1.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }
                Spacer(Modifier.weight(1f))
                RoundButton(
                    if (full) R.drawable.ic_close else R.drawable.ic_expand,
                    if (full) "Close preview" else "Full screen preview", Glass, 40, 21, onExpand,
                )
            }
            if (error == null) {
                Column(overlays.align(Alignment.BottomCenter).fillMaxWidth()
                    .padding(horizontal = inset).padding(bottom = if (compact) 0.dp else 4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(end = 10.dp)) {
                            Text(
                                selection.clip.title, fontSize = if (compact) 22.sp else 28.sp,
                                fontWeight = FontWeight.ExtraBold, color = Color.White,
                                letterSpacing = (-0.8).sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                            if (this@BoxWithConstraints.maxHeight >= 215.dp) {
                                Spacer(Modifier.height(3.dp))
                                val info = "${selection.clip.width} × ${selection.clip.height}  •  " +
                                    durationText(selection.lengthMs, selection.lengthMs < 1_000L)
                                Text(info, color = Color(0xFFE4DFED), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        RoundButton(
                            if (state.playing) R.drawable.ic_pause else R.drawable.ic_play,
                            if (state.playing) "Pause preview" else "Play preview",
                            Color(0x44FFFFFF), 48, 25,
                        ) { state.playing = !state.playing }
                    }
                    Scrubber(state, selection.lengthMs)
                }
            }
        }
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
        thumb = { Spacer(Modifier.size(11.dp).background(Color.White, CircleShape)) },
        track = {
            Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(Color(0x47FFFFFF))) {
                Spacer(Modifier.fillMaxWidth(progress).fillMaxHeight().background(Accent))
            }
        },
    )
}

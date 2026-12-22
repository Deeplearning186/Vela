package app.vela.wallpaper.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.vela.wallpaper.EditTool
import app.vela.wallpaper.R
import app.vela.wallpaper.data.*
import kotlin.math.roundToInt
import kotlin.math.roundToLong

internal fun toolArtwork(tool: EditTool): Int = when (tool) {
    EditTool.EFFECTS -> R.drawable.studio_tool_effects
    EditTool.TRIM -> R.drawable.studio_tool_trim
    EditTool.FRAME -> R.drawable.studio_tool_frame
    EditTool.SPEED -> R.drawable.studio_tool_speed
    EditTool.LOOKS -> R.drawable.studio_tool_looks
    EditTool.DIM -> R.drawable.studio_tool_dim
}

@Composable
internal fun Adjustments(
    tool: EditTool,
    selection: Selection,
    importer: VideoImporter,
    change: (PlaybackSettings) -> Unit,
    finish: (Boolean) -> Unit,
    small: Boolean,
) {
    if (tool == EditTool.EFFECTS) {
        EffectsPanel(selection.settings, change, finish, small)
        return
    }
    val settings = selection.settings
    val (title, original) = when (tool) {
        EditTool.EFFECTS -> return
        EditTool.TRIM -> "Trim loop" to settings.copy(startMs = 0L, endMs = 0L)
        EditTool.FRAME -> "Framing" to settings.copy(fit = false)
        EditTool.SPEED -> "Playback speed" to settings.copy(speed = 1f)
        EditTool.LOOKS -> "Color looks" to settings.copy(look = Look.ORIGINAL)
        EditTool.DIM -> "Dim wallpaper" to settings.copy(dim = 0)
    }
    Column(Modifier.fillMaxWidth().heightIn(min = panelHeight(small))
        .padding(vertical = if (small) 6.dp else 12.dp), verticalArrangement = Arrangement.SpaceBetween) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val compact = maxWidth < 300.dp * LocalDensity.current.fontScale
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!compact || title.length < 12) {
                    Image(painterResource(toolArtwork(tool)), null, Modifier.size(if (small) 32.dp else 36.dp))
                    Spacer(Modifier.width(9.dp))
                }
                Text(title, Modifier.weight(1f), fontFamily = DisplayFace, fontWeight = FontWeight.Bold,
                    fontSize = if (compact) 20.sp else 23.sp, letterSpacing = (-.45).sp)
                TextButton({ change(original) }, enabled = settings != original) { Text("Reset") }
            }
        }
        when (tool) {
            EditTool.EFFECTS -> Unit
            EditTool.TRIM -> Trim(selection, change)
            EditTool.FRAME -> {
                Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Choice("Fill screen", !settings.fit, R.drawable.ic_crop) { change(settings.copy(fit = false)) }
                    Choice(if (selection.clip.photo) "Fit photo" else "Fit video", settings.fit, R.drawable.ic_fit) {
                        change(settings.copy(fit = true))
                    }
                }
                Hint(if (settings.fit) "Show the whole picture with black bars as needed."
                    else "Crop the edges to fill your screen.")
            }
            EditTool.SPEED -> {
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val perRow = if (maxWidth < 324.dp * LocalDensity.current.fontScale) 3 else 6
                    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(.5f, .75f, 1f, 1.25f, 1.5f, 2f).chunked(perRow).forEach { options ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                options.forEach { speed ->
                                    Choice(speedText(speed), settings.speed == speed) { change(settings.copy(speed = speed)) }
                                }
                            }
                        }
                    }
                }
                Hint("One loop takes ${durationText(selection.playTimeMs, precise = true)} at ${speedText(settings.speed)}.")
            }
            EditTool.LOOKS -> {
                val painter = thumbnail(selection.clip, importer)
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val width = ((maxWidth - 8.dp) / 5).coerceAtLeast(58.dp * LocalDensity.current.fontScale)
                    LookOptions(painter, settings, small, width, change)
                }
            }
            EditTool.DIM -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Glyph(R.drawable.ic_dim, tint = Leaf)
                    StudioSlider("Dim wallpaper", settings.dim.toFloat(), 0f..MAX_DIM.toFloat(),
                        Modifier.weight(1f).padding(horizontal = 14.dp)) {
                        change(settings.copy(dim = it.roundToInt()))
                    }
                    Text("${settings.dim}%", Modifier.widthIn(min = 46.dp),
                        fontWeight = FontWeight.Bold, fontSize = 17.sp, textAlign = TextAlign.End)
                }
                Hint("Darken your wallpaper to make icons and text easier to read.")
            }
        }
        EditorFooter(small, finish)
    }
}

@Composable
internal fun EditorFooter(small: Boolean, finish: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = if (small) 4.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.weight(1f)) {
            ActionButton("Cancel", null, primary = false, height = 52) { finish(false) }
        }
        Box(Modifier.weight(1.2f)) {
            val check = if (LocalDensity.current.fontScale > 1.3f) null else R.drawable.ic_check
            ActionButton("Done", check, height = 52) { finish(true) }
        }
    }
}

@Composable
private fun LookOptions(
    painter: Painter?,
    settings: PlaybackSettings,
    small: Boolean,
    width: Dp,
    change: (PlaybackSettings) -> Unit,
) {
    Row(Modifier.horizontalScroll(rememberScrollState()).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        Look.entries.forEach { look ->
            val selected = settings.look == look
            val source = remember { MutableInteractionSource() }
            Column(
                Modifier.width(width).pressFeedback(source)
                    .selectable(selected, source, ripple(), role = Role.RadioButton) {
                    change(settings.copy(look = look))
                },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.fillMaxWidth().height(if (small) 72.dp else 92.dp)
                    .selectionFrame(selected, radius = 16), contentAlignment = Alignment.Center) {
                    Still(painter, look, settings.dim)
                }
                Spacer(Modifier.height(5.dp))
                Text(look.title, fontWeight = FontWeight.Bold, fontSize = 12.sp,
                    color = if (selected) Leaf else Soft)
            }
        }
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, color = Soft, fontSize = 13.sp, lineHeight = 18.sp)
}

@Composable
internal fun Modifier.studioKey(selected: Boolean): Modifier {
    val edge = RoundedCornerShape(17.dp)
    return enamel(tint(if (selected) Accent else Panel), edge, depth = 2.dp).clip(edge)
}

@Composable
private fun RowScope.Choice(label: String, selected: Boolean, icon: Int? = null, select: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val foreground = tint(if (selected) Cream else Ink)
    Row(
        Modifier.weight(1f).heightIn(min = if (icon != null) 64.dp else 48.dp)
            .pressFeedback(source).studioKey(selected)
            .selectable(selected, source, ripple(), role = Role.RadioButton, onClick = select),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Glyph(icon, size = 20, tint = foreground)
            Spacer(Modifier.width(6.dp))
        }
        Text(label, color = foreground, fontSize = if (icon != null) 14.sp else 13.sp,
            textAlign = TextAlign.Center, fontWeight = FontWeight.ExtraBold)
    }
}

// Leave dragging, stepping and accessibility to the Material sliders. Both controls
// share a small gold bead and the same two-tone track so the handles stay legible.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StudioSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    steps: Int = 0,
    update: (Float) -> Unit,
) {
    Slider(value = value, onValueChange = update, valueRange = range, steps = steps, enabled = enabled,
        modifier = modifier.semantics { contentDescription = label },
        thumb = { Bead(enabled) },
        track = { StudioTrack(enabled, 0f, (value - range.start) / (range.endInclusive - range.start), steps) })
}

@Composable
private fun Bead(enabled: Boolean) {
    val top = if (enabled) Color(0xFFFFEEAD) else Raised
    val bottom = if (enabled) Color(0xFFE9A841) else Hairline
    Spacer(Modifier.size(22.dp).shadow(3.dp, CircleShape)
        .background(Brush.verticalGradient(listOf(top, bottom)), CircleShape)
        .border(1.dp, if (enabled) Color(0xFFA46B29) else Hairline, CircleShape))
}

@Composable
private fun StudioTrack(enabled: Boolean, start: Float, end: Float, steps: Int = 0) {
    val well = Hairline
    val active = if (enabled) Leaf else Soft.copy(alpha = .34f)
    val tick = Panel
    Canvas(Modifier.fillMaxWidth().height(7.dp)) {
        fun at(ratio: Float) = Offset(
            size.width * (if (layoutDirection == LayoutDirection.Rtl) 1f - ratio else ratio), center.y,
        )
        drawLine(well, at(0f), at(1f), size.height, StrokeCap.Round)
        drawLine(active, at(start), at(end), size.height, StrokeCap.Round)
        if (enabled) for (i in 1..steps) {
            val x = i.toFloat() / (steps + 1)
            drawCircle(if (x in start..end) tick else active, 1.dp.toPx(), at(x))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Trim(selection: Selection, change: (PlaybackSettings) -> Unit) {
    val duration = selection.clip.durationMs
    // Update the readouts during a drag and rebuild the clipped timeline only on release.
    var range by remember(selection) { mutableStateOf(selection.settings.startMs.toFloat()..selection.endMs.toFloat()) }
    val loop = selection.withLoop(range.start.roundToLong(), range.endInclusive.roundToLong())
    Column {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val compact = maxWidth < 344.dp * LocalDensity.current.fontScale || duration >= 3_600_000L
            Row(Modifier.fillMaxWidth().background(Raised.copy(.7f), RoundedCornerShape(18.dp))
                .padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                Time("Start", loop.settings.startMs, compact)
                Time("Length", loop.lengthMs, compact, highlight = true)
                Time("End", loop.endMs, compact)
            }
        }
        RangeSlider(range, modifier = Modifier.systemGestureExclusion(), onValueChange = { next ->
            val gap = minOf(1_000L, duration).toFloat()
            range = when {
                next.endInclusive - next.start >= gap -> next
                next.start != range.start -> (next.endInclusive - gap).coerceAtLeast(0f)..next.endInclusive
                else -> next.start..(next.start + gap).coerceAtMost(duration.toFloat())
            }
        }, onValueChangeFinished = {
            change(selection.withLoop(range.start.roundToLong(), range.endInclusive.roundToLong()).settings)
        }, enabled = duration > 1_000, valueRange = 0f..duration.toFloat(),
            startThumb = { Bead(duration > 1_000) },
            endThumb = { Bead(duration > 1_000) },
            track = { StudioTrack(duration > 1_000, range.start / duration, range.endInclusive / duration) })
        Hint(if (duration <= 1_000) "This clip plays in full." else "Drag to trim. Minimum 1s.")
    }
}

@Composable
private fun Time(label: String, timeMs: Long, compact: Boolean, highlight: Boolean = false) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, fontSize = 12.sp, color = Soft)
        Text(durationText(timeMs, true), fontWeight = FontWeight.ExtraBold,
            fontSize = if (compact) 14.sp else 17.sp, color = if (highlight) Leaf else Ink)
    }
}

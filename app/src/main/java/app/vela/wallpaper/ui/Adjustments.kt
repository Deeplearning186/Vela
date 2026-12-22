package app.vela.wallpaper.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.vela.wallpaper.EditTool
import app.vela.wallpaper.R
import app.vela.wallpaper.data.*
import kotlin.math.roundToInt
import kotlin.math.roundToLong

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
        .padding(vertical = if (small) 6.dp else 16.dp), verticalArrangement = Arrangement.SpaceBetween) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), fontFamily = DisplayFace, fontWeight = FontWeight.Bold, fontSize = 23.sp,
                letterSpacing = (-0.45).sp)
            TextButton({ change(original) }, enabled = settings != original) { Text("Reset", fontFamily = Typeface) }
        }
        when (tool) {
            EditTool.EFFECTS -> Unit
            EditTool.TRIM -> Trim(selection, change)
            EditTool.FRAME -> {
                Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Choice("Fill screen", !settings.fit, R.drawable.ic_crop) { change(settings.copy(fit = false)) }
                    Choice("Fit video", settings.fit, R.drawable.ic_fit) { change(settings.copy(fit = true)) }
                }
                Hint(if (settings.fit) "Keep the whole video with black bars where needed."
                    else "Crop the edges to cover your screen.")
            }
            EditTool.SPEED -> {
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val perRow = if (maxWidth < 316.dp * LocalDensity.current.fontScale) 3 else 6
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
                    val width = ((maxWidth - 8.dp) / 5).coerceAtLeast(54.dp * LocalDensity.current.fontScale)
                    LookOptions(painter, settings, small, width, change)
                }
            }
            EditTool.DIM -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Glyph(R.drawable.ic_dim, tint = Leaf)
                    Slider(value = settings.dim.toFloat(), valueRange = 0f..MAX_DIM.toFloat(),
                        onValueChange = { change(settings.copy(dim = it.roundToInt())) },
                        modifier = Modifier.weight(1f).padding(horizontal = 14.dp)
                            .semantics { contentDescription = "Dim wallpaper" })
                    Text("${settings.dim}%", Modifier.widthIn(min = 46.dp),
                        fontWeight = FontWeight.Bold, fontSize = 17.sp, textAlign = TextAlign.End)
                }
                Hint("Darken the video to make icons and text easier to read.")
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = if (small) 6.dp else 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.weight(1f)) {
                ActionButton("Cancel", null, primary = false, height = 52) { finish(false) }
            }
            Box(Modifier.weight(1.2f)) {
                ActionButton("Done", if (LocalDensity.current.fontScale > 1.3f) null else R.drawable.ic_check, height = 52) { finish(true) }
            }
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
    Text(text, color = Soft, fontSize = 14.sp, lineHeight = 20.sp)
}

@Composable
private fun RowScope.Choice(label: String, selected: Boolean, icon: Int? = null, select: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    val source = remember { MutableInteractionSource() }
    val foreground = tint(if (selected) Cream else Ink)
    Row(
        Modifier.weight(1f).heightIn(min = if (icon != null) 64.dp else 52.dp)
            .pressFeedback(source).clip(shape).background(tint(if (selected) Accent else Panel))
            .border(1.dp, tint(if (selected) Accent else Hairline), shape)
            .selectable(selected, source, ripple(), role = Role.RadioButton, onClick = select),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Glyph(icon, tint = foreground)
            Spacer(Modifier.width(8.dp))
        }
        Text(label, color = foreground, fontSize = if (icon != null) 15.sp else 13.sp,
            textAlign = TextAlign.Center, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun Trim(selection: Selection, change: (PlaybackSettings) -> Unit) {
    val duration = selection.clip.durationMs
    // Update the readouts during a drag and rebuild the clipped timeline only on release.
    var range by remember(selection) { mutableStateOf(selection.settings.startMs.toFloat()..selection.endMs.toFloat()) }
    val loop = selection.withLoop(range.start.roundToLong(), range.endInclusive.roundToLong())
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Time("Start", loop.settings.startMs)
            Time("Length", loop.lengthMs, highlight = true)
            Time("End", loop.endMs)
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
        }, enabled = duration > 1_000, valueRange = 0f..duration.toFloat())
        Hint(if (duration <= 1_000) "This clip plays in full." else "Drag to trim. Minimum 1s.")
    }
}

@Composable
private fun Time(label: String, timeMs: Long, highlight: Boolean = false) {
    Column {
        Text(label, fontSize = 13.sp, color = Soft)
        Text(durationText(timeMs, true), fontWeight = FontWeight.ExtraBold, fontSize = 17.sp,
            color = if (highlight) Leaf else Ink)
    }
}

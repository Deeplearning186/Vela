package app.vela.wallpaper.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.vela.wallpaper.EditorModel
import app.vela.wallpaper.R
import app.vela.wallpaper.data.Clip
import app.vela.wallpaper.data.Selection
import app.vela.wallpaper.data.durationText
import app.vela.wallpaper.data.speedText
import kotlin.math.roundToLong

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Options(sheet: Sheet, model: EditorModel, close: () -> Unit, choose: () -> Unit, screens: () -> Unit) {
    val selection = model.selection
    val settings = selection.settings
    ModalBottomSheet(onDismissRequest = close, containerColor = Panel,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp).padding(bottom = 22.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(sheet.title, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.6).sp)
                Spacer(Modifier.weight(1f))
                RoundButton(R.drawable.ic_close, "Close", Raised, 34, 18, close)
            }
            Spacer(Modifier.height(14.dp))
            if (sheet == Sheet.LIBRARY) {
                Library(model, close, choose)
            } else {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    when (sheet) {
                        Sheet.TRIM -> Trim(selection) { model.edit(it); close() }
                        Sheet.SPEED -> listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f).forEach { speed ->
                            Choice(if (speed == 1f) "1×   Normal" else speedText(speed), settings.speed == speed) {
                                model.edit(selection.copy(settings = settings.copy(speed = speed)))
                                close()
                            }
                        }
                        Sheet.FIT -> {
                            Choice("Fill screen", !settings.fit, "Crop the edges to fill the wallpaper.") {
                                model.edit(selection.copy(settings = settings.copy(fit = false)))
                                close()
                            }
                            Choice("Fit video", settings.fit, "Keep the full frame with black bars.") {
                                model.edit(selection.copy(settings = settings.copy(fit = true)))
                                close()
                            }
                        }
                        Sheet.SETTINGS -> Settings(model, screens)
                        Sheet.LIBRARY -> Unit
                    }
                }
            }
        }
    }
}

@Composable
private fun Settings(model: EditorModel, screens: () -> Unit) {
    Setting("Pause in Battery Saver", "Show a still frame while Android’s Battery Saver is on.",
        model.selection.settings.pauseOnSaver, model::batterySaver)
    Setting("Autoplay previews", "Play videos when you open them in Vela.", model.autoplay, model::autoplay)
    if (model.active) {
        Spacer(Modifier.height(8.dp))
        ActionButton("Choose wallpaper screens", R.drawable.ic_wallpaper, primary = false, onClick = screens)
    }
    Spacer(Modifier.height(16.dp))
    HorizontalDivider(color = Raised)
    Spacer(Modifier.height(20.dp))
    Detail("Playback", "Wallpapers loop silently and stop when hidden or when your screen is off. Use Fill for the lowest power use with most videos.")
    Spacer(Modifier.height(14.dp))
    Detail("Video quality", "Vela plays the original video, including 4K when your device supports it. Keep the file on your device so it stays available.")
    Spacer(Modifier.height(14.dp))
    Detail("Privacy", "Only videos you choose are accessible. If a provider can’t keep access, Vela saves a private copy on your device.")
}

@Composable
private fun Detail(title: String, subtitle: String? = null) {
    Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = White)
    if (subtitle != null) {
        Spacer(Modifier.height(4.dp))
        Text(subtitle, fontSize = 14.sp, color = Soft, lineHeight = 21.sp)
    }
}

@Composable
private fun Setting(title: String, subtitle: String, enabled: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Switch) { change(!enabled) }.padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) { Detail(title, subtitle) }
        Switch(enabled, change)
    }
}

@Composable
private fun Choice(title: String, selected: Boolean, subtitle: String? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
        .background(if (selected) Raised else Color.Transparent)
        .clickable(role = Role.RadioButton, onClick = onClick).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Detail(title, subtitle) }
        if (selected) Glyph(R.drawable.ic_check, "Selected", tint = Accent)
    }
}

@Composable
private fun Trim(selection: Selection, save: (Selection) -> Unit) {
    val duration = selection.clip.durationMs
    var range by remember { mutableStateOf(selection.settings.startMs.toFloat()..selection.endMs.toFloat()) }
    val loop = selection.withLoop(range.start.roundToLong(), range.endInclusive.roundToLong())
    Text("Choose where the video starts and repeats. Your original stays unchanged.",
        fontSize = 14.sp, lineHeight = 21.sp, color = Soft)
    Spacer(Modifier.height(20.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Column { Detail("Start", durationText(loop.settings.startMs, true)) }
        Column { Detail("Length", durationText(loop.lengthMs, true)) }
        Column { Detail("End", durationText(loop.endMs, true)) }
    }
    RangeSlider(range, onValueChange = { next ->
        val gap = minOf(1_000L, duration).toFloat()
        range = when {
            next.endInclusive - next.start >= gap -> next
            next.start != range.start -> (next.endInclusive - gap).coerceAtLeast(0f)..next.endInclusive
            else -> next.start..(next.start + gap).coerceAtMost(duration.toFloat())
        }
    }, enabled = duration > 1_000, valueRange = 0f..duration.toFloat())
    TextButton({ range = 0f..duration.toFloat() }) { Text("Reset to full video") }
    Spacer(Modifier.height(12.dp))
    ActionButton("Save loop", R.drawable.ic_check) { save(loop) }
}

@Composable
private fun ColumnScope.Library(model: EditorModel, close: () -> Unit, choose: () -> Unit) {
    var removing by remember { mutableStateOf<Clip?>(null) }
    val applied = model.store.current(false).clip
    LazyColumn(Modifier.weight(1f, fill = false)) {
        items(model.library, key = { it.clip.uri }) { saved ->
            val clip = saved.clip
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                .clickable { model.edit(saved); close() }.padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Thumbnail(clip, model)
                Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                    Text(clip.title, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(3.dp))
                    Text(if (model.active && applied.uri == clip.uri) "Current wallpaper"
                        else "${clip.width} × ${clip.height}  •  ${durationText(clip.durationMs)}",
                        fontSize = 13.sp, color = Soft)
                }
                if (clip.uri == model.selection.clip.uri) Glyph(R.drawable.ic_check, "Selected", tint = Accent)
                if (clip != model.store.demo() && (!model.active || clip.uri != applied.uri)) {
                    RoundButton(R.drawable.ic_bin, "Remove ${clip.title}", iconSize = 19) { removing = clip }
                }
            }
        }
    }
    Spacer(Modifier.height(20.dp))
    ActionButton("Choose video", R.drawable.ic_add, onClick = choose)
    removing?.let { clip ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("Remove video?") },
            text = { Text("This removes the video from Vela. Your original file stays on your device.") },
            confirmButton = { TextButton({ model.remove(clip); removing = null }) { Text("Remove") } },
            dismissButton = { TextButton({ removing = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Thumbnail(clip: Clip, model: EditorModel) {
    Box(Modifier.size(56.dp, 66.dp).clip(RoundedCornerShape(12.dp)).background(Raised),
        contentAlignment = Alignment.Center) {
        if (clip == model.store.demo()) {
            Image(painterResource(R.drawable.moonrise), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            val bitmap by produceState<android.graphics.Bitmap?>(null, clip) { value = model.importer.thumbnail(clip) }
            bitmap?.let {
                Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            } ?: Glyph(R.drawable.ic_play, size = 18)
        }
    }
}

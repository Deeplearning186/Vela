package app.vela.wallpaper.ui

import android.text.format.Formatter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.vela.wallpaper.EditorModel
import app.vela.wallpaper.R
import app.vela.wallpaper.data.Quality
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Options(
    sheet: Sheet,
    model: EditorModel,
    close: () -> Unit,
    navigate: (Sheet) -> Unit,
    choose: (Boolean) -> Unit,
    screens: () -> Unit,
    backup: (Boolean) -> Unit,
    apply: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = close, containerColor = Panel,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        // Modal sheets have a separate edge-to-edge window, including when the theme
        // changes with the Settings sheet still open.
        val view = LocalView.current
        val dark = model.darkMode
        SideEffect {
            val provider = generateSequence(view) { it.parent as? android.view.View }
                .filterIsInstance<DialogWindowProvider>().firstOrNull()
            provider?.window?.let { window ->
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !dark
                controller.isAppearanceLightNavigationBars = !dark
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 16.dp)) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val showArt = maxWidth >= (if (sheet == Sheet.LIBRARY) 310.dp else 220.dp) * LocalDensity.current.fontScale
                SheetHeader(sheet, showArt, navigate, close)
            }
            Spacer(Modifier.height(10.dp))
            when (sheet) {
                Sheet.LIBRARY -> Library(model, close) { navigate(Sheet.IMPORT) }
                Sheet.PLAYLIST -> Playlists(model, close, { navigate(Sheet.LIBRARY) }, apply)
                Sheet.SETTINGS -> Column(Modifier.verticalScroll(rememberScrollState())) {
                    Settings(model, screens, backup)
                }
                Sheet.IMPORT -> Column(Modifier.verticalScroll(rememberScrollState())) {
                    Option(R.drawable.ic_media, "Photos and videos", "Select one or more files. Photos open with falling leaves.") {
                        choose(false)
                    }
                    Option(R.drawable.ic_folder, "Import a folder", "Copy photos and videos into Vela. Duplicate files are skipped.") {
                        choose(true)
                    }
                }
            }
        }
    }
}

@Composable
private fun SheetHeader(sheet: Sheet, showArt: Boolean, navigate: (Sheet) -> Unit, close: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        val art = when (sheet) {
            Sheet.PLAYLIST -> R.drawable.studio_clock
            Sheet.LIBRARY -> R.drawable.studio_cat
            Sheet.SETTINGS -> R.drawable.studio_sprout
            Sheet.IMPORT -> R.drawable.studio_tool_frame
        }
        if (showArt) {
            Image(painterResource(art), null, Modifier.width(if (sheet == Sheet.LIBRARY) 58.dp else 40.dp)
                .height(40.dp).restingShadow())
            Spacer(Modifier.width(10.dp))
        }
        Text(sheet.title, Modifier.weight(1f), fontFamily = DisplayFace,
            fontSize = 26.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp)
        if (sheet == Sheet.LIBRARY) RoundButton(R.drawable.ic_playlist, "Playlists", Raised, 34, 20) {
            navigate(Sheet.PLAYLIST)
        }
        RoundButton(R.drawable.ic_close, "Close", Raised, 34, 18, onClick = close)
    }
}

@Composable
private fun Settings(model: EditorModel, screens: () -> Unit, backup: (Boolean) -> Unit) {
    ForestSwitch(model.darkMode, model::dark)
    Setting("Interface animations", "Animate the miniatures, controls and playlist transitions.", model.motion, model::motion)
    Setting("Autoplay previews", "Start motion when you open a wallpaper.", model.autoplay, model::autoplay)
    if (model.active) {
        Spacer(Modifier.height(8.dp))
        if (model.lockOnly) {
            Text("Vela is on your lock screen only.", color = Soft, fontSize = 14.sp)
            Spacer(Modifier.height(8.dp))
        }
        ActionButton("Choose wallpaper screens", R.drawable.ic_wallpaper, primary = false, onClick = screens)
    }
    Section("Playback & power")
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (quality in Quality.entries) {
            FilterChip(model.profile == quality, { model.quality(quality) }, { Text(quality.title) }, shape = CircleShape,
                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Accent, selectedLabelColor = Cream))
        }
    }
    Text("Target up to ${model.profile.fps} fps. Video playback also depends on the source and device.",
        color = Soft, fontSize = 14.sp, lineHeight = 20.sp)
    Setting("Automatic quality", "Use Eco when the phone runs warm, Battery Saver is on or the battery is low.",
        model.automatic, model::adaptive)
    if (model.automatic) {
        var threshold by remember(model.threshold) { mutableIntStateOf(model.threshold) }
        Text(if (threshold == 0) "Low battery rule off" else "Use Eco at $threshold% or below when unplugged",
            fontSize = 14.sp, fontWeight = FontWeight.Bold)
        Slider(threshold.toFloat(), { threshold = (it / 5).roundToInt() * 5 },
            Modifier.semantics { contentDescription = "Low battery threshold" }, valueRange = 0f..50f,
            steps = 9, onValueChangeFinished = { model.lowBattery(threshold) })
    }
    Setting("Pause in Battery Saver", "Freeze the wallpaper while Android’s Battery Saver is on.",
        model.selection.settings.pauseOnSaver, model::batterySaver)
    Section("Storage & backup")
    val bytes by produceState<Long?>(null, model.library) { value = model.importer.copiedBytes() }
    val context = LocalContext.current
    val size = bytes?.let { Formatter.formatFileSize(context, it) } ?: "…"
    Detail("$size of private copies", "Remove items from My library to free space. Your originals stay on your device.")
    Spacer(Modifier.height(10.dp))
    Option(R.drawable.ic_backup, "Export settings", "Save playlists, collections, favorites and edits. Media files stay on this device.") {
        backup(true)
    }
    var confirm by remember { mutableStateOf(false) }
    Option(R.drawable.ic_restore, "Restore settings", "Import your media first, then choose a Vela backup.") { confirm = true }
    if (confirm) {
        AlertDialog(onDismissRequest = { confirm = false }, title = { Text("Restore from a file?") },
            text = { Text("Restoring replaces settings, playlists and collections and updates edits for matching files. Missing media will be skipped.") },
            confirmButton = { TextButton({ confirm = false; backup(false) }) { Text("Choose backup") } },
            dismissButton = { TextButton({ confirm = false }) { Text("Cancel") } })
    }
    Section("Privacy")
    Text("Vela works offline. Wallpapers are silent and stop when hidden. Keep linked files on your device.",
        fontSize = 14.sp, color = Soft, lineHeight = 21.sp)
}

@Composable
private fun Section(label: String) {
    HorizontalDivider(Modifier.padding(vertical = 16.dp), color = Hairline)
    Text(label, fontFamily = DisplayFace, fontWeight = FontWeight.Bold, fontSize = 21.sp)
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun Detail(title: String, subtitle: String) {
    Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Ink)
    Spacer(Modifier.height(3.dp))
    Text(subtitle, fontSize = 14.sp, color = Soft, lineHeight = 20.sp)
}

@Composable
private fun Option(icon: Int, title: String, subtitle: String, click: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp).enamel(Raised, shape, 2.dp).clip(shape)
        .clickable(role = Role.Button, onClick = click).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Glyph(icon, tint = Leaf)
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) { Detail(title, subtitle) }
        Glyph(R.drawable.ic_arrow, size = 16, tint = Leaf)
    }
}

@Composable
private fun Setting(title: String, subtitle: String, enabled: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(enabled, role = Role.Switch, onValueChange = change).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) { Detail(title, subtitle) }
        Switch(enabled, null)
    }
}


/** Daylight rolls into the trees as the lamp switches on. Single toggle target for TalkBack. */
@Composable
private fun ForestSwitch(dark: Boolean, change: (Boolean) -> Unit) {
    val source = remember { MutableInteractionSource() }
    val animate = LocalMotion.current
    val night by animateFloatAsState(if (dark) 1f else 0f,
        if (animate) spring(1f, 135f) else snap(), label = "Nightfall")
    val shape = RoundedCornerShape(23.dp)
    val paper = lerp(Color(0xFFFAEDBE), Color(0xFF233B47), night)
    val leaves = lerp(Color(0xFFD9EBC3), Color(0xFF25463B), night)
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp).pressFeedback(source, .98f)
        .clip(shape).background(Brush.horizontalGradient(listOf(paper, leaves)))
        .border(1.dp, Hairline, shape).toggleable(dark, source, ripple(), role = Role.Switch, onValueChange = change)
        .padding(end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(88.dp, 92.dp)) {
            Image(painterResource(R.drawable.studio_trees), null, Modifier.align(Alignment.BottomStart)
                .width(80.dp).offset(x = (-10).dp, y = 7.dp).graphicsLayer { alpha = .68f - .28f * night })
            Image(painterResource(R.drawable.studio_tool_dim), null, Modifier.size(41.dp)
                .align(Alignment.Center).graphicsLayer {
                    translationY = (-19 + night * 60).dp.toPx()
                    translationX = 8.dp.toPx()
                    alpha = 1f - night
                })
            Image(painterResource(R.drawable.studio_lamp), null, Modifier.height(57.dp)
                .align(Alignment.BottomCenter).offset(x = 8.dp, y = (-6).dp).graphicsLayer {
                    translationY = (1f - night) * 70.dp.toPx()
                    rotationZ = (1f - night) * -17f
                    alpha = night
                }.drawWithCache {
                    val glow = Brush.radialGradient(listOf(Sunlight.copy(.75f), Color.Transparent),
                        center = Offset(size.width/2, size.height/2), radius = size.height*.88f)
                    onDrawBehind {
                        drawCircle(glow, size.height*.89f)
                        glint(Offset(-6.dp.toPx(), -3.dp.toPx()), 3.dp.toPx(), Sunlight)
                        glint(Offset(size.width, -11.dp.toPx()), 2.dp.toPx(), Cream)
                    }
                })
        }
        Column(Modifier.weight(1f).padding(horizontal = 8.dp, vertical = 12.dp)) {
            Text("Dark mode", color = Ink, fontSize = 18.sp, fontFamily = DisplayFace, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(3.dp))
            Text(if (dark) "Moonlit forest" else "Morning meadow", color = Soft, fontSize = 14.sp)
        }
        Switch(dark, null)
    }
}

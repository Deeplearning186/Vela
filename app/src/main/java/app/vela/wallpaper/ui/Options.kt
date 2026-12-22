package app.vela.wallpaper.ui

import android.text.format.Formatter
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(sheet.title, Modifier.weight(1f), fontFamily = DisplayFace,
                    fontSize = 26.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp)
                if (sheet == Sheet.LIBRARY) RoundButton(R.drawable.ic_playlist, "Playlists", Raised, 34, 20) {
                    navigate(Sheet.PLAYLIST)
                }
                RoundButton(R.drawable.ic_close, "Close", Raised, 34, 18, onClick = close)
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
private fun Settings(model: EditorModel, screens: () -> Unit, backup: (Boolean) -> Unit) {
    Setting("Dark mode", "Use deep forest greens throughout Vela.", model.darkMode, model::dark, R.drawable.ic_moon)
    Setting("Interface animations", "Animate the garden, controls and playlist transitions.", model.motion, model::motion)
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
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(20.dp))
        .background(Raised).clickable(role = Role.Button, onClick = click).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Glyph(icon, tint = Leaf)
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) { Detail(title, subtitle) }
        Glyph(R.drawable.ic_arrow, size = 16, tint = Leaf)
    }
}

@Composable
private fun Setting(title: String, subtitle: String, enabled: Boolean, change: (Boolean) -> Unit, icon: Int? = null) {
    Row(Modifier.fillMaxWidth().toggleable(enabled, role = Role.Switch, onValueChange = change).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) {
            Glyph(icon, tint = Leaf)
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f).padding(end = 16.dp)) { Detail(title, subtitle) }
        Switch(enabled, null)
    }
}

package app.vela.wallpaper.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.vela.wallpaper.EditorModel
import app.vela.wallpaper.R

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Options(sheet: Sheet, model: EditorModel, close: () -> Unit, choose: () -> Unit, screens: () -> Unit) {
    ModalBottomSheet(onDismissRequest = close, containerColor = Panel,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 20.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(sheet.title, Modifier.weight(1f), fontFamily = DisplayFace,
                    fontSize = 26.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp)
                RoundButton(R.drawable.ic_close, "Close", Raised, 34, 18, onClick = close)
            }
            Spacer(Modifier.height(14.dp))
            when (sheet) {
                Sheet.LIBRARY -> Library(model, close, choose)
                Sheet.SETTINGS -> Column(Modifier.verticalScroll(rememberScrollState())) { Settings(model, screens) }
            }
        }
    }
}

@Composable
private fun Settings(model: EditorModel, screens: () -> Unit) {
    Setting("Pause in Battery Saver", "Show a still frame while Android’s Battery Saver is on.",
        model.selection.settings.pauseOnSaver, model::batterySaver)
    Setting("Autoplay previews", "Play videos when you open them in Vela.", model.autoplay, model::autoplay)
    Setting("Interface animations", "Animate the garden and editor controls. Wallpaper playback stays the same.",
        model.motion, model::motion)
    if (model.active) {
        Spacer(Modifier.height(8.dp))
        ActionButton("Choose wallpaper screens", R.drawable.ic_wallpaper, primary = false, onClick = screens)
    }
    Spacer(Modifier.height(16.dp))
    HorizontalDivider(color = Raised)
    Spacer(Modifier.height(20.dp))
    Detail("Playback", "Wallpapers loop silently and stop when hidden or when your screen is off. For lower power use, try Fill with the Original look and no dimming.")
    Spacer(Modifier.height(14.dp))
    Detail("Video quality", "Vela plays the original video, including 4K when your device supports it. Keep the file on your device so it stays available.")
    Spacer(Modifier.height(14.dp))
    Detail("Privacy", "Only videos you choose are accessible. If a provider can’t keep access, Vela saves a private copy on your device.")
}

@Composable
private fun Detail(title: String, subtitle: String? = null) {
    Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Ink)
    if (subtitle != null) {
        Spacer(Modifier.height(4.dp))
        Text(subtitle, fontSize = 14.sp, color = Soft, lineHeight = 21.sp)
    }
}

@Composable
private fun Setting(title: String, subtitle: String, enabled: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(enabled, role = Role.Switch, onValueChange = change).padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) { Detail(title, subtitle) }
        Switch(enabled, null)
    }
}

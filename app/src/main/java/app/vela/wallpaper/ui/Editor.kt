package app.vela.wallpaper.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import app.vela.wallpaper.EditorModel
import app.vela.wallpaper.R
import app.vela.wallpaper.data.Selection
import app.vela.wallpaper.data.speedText

internal enum class Sheet(val title: String) {
    LIBRARY("My videos"), SETTINGS("Settings"), TRIM("Trim loop"),
    FIT("Framing"), SPEED("Playback speed"),
}

@Composable
fun Editor(model: EditorModel, choose: () -> Unit, apply: () -> Unit, screens: () -> Unit) {
    var sheet by rememberSaveable { mutableStateOf<Sheet?>(null) }
    var full by rememberSaveable { mutableStateOf(false) }
    val selection = model.selection
    val settings = selection.settings
    val preview = remember(selection.clip.uri, settings.startMs, settings.endMs) { PreviewState(model.autoplay) }
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(model) { model.messages.collect { snack.showSnackbar(it) } }
    BackHandler(full) { full = false }

    val open: (Sheet) -> Unit = { sheet = it }
    val video: @Composable (Modifier) -> Unit = { modifier ->
        Preview(selection, preview, full, sheet != null || model.loading, { full = !full }, modifier)
    }
    val actions: @Composable (Boolean) -> Unit = { small ->
        Actions(selection, preview.ready && preview.error == null, model.active, small, open, choose, apply)
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(Background)) {
        val wide = maxWidth > 620.dp && (maxWidth > maxHeight || maxWidth > 850.dp)
        when {
            full -> video(Modifier.fillMaxSize())
            wide -> Row(Modifier.safeDrawingPadding().fillMaxSize().padding(18.dp),
                horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                video(Modifier.weight(1f).fillMaxHeight())
                Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.Center) {
                    Header(open, true)
                    Spacer(Modifier.height(12.dp))
                    actions(this@BoxWithConstraints.maxHeight < 460.dp)
                }
            }
            else -> {
                val small = maxHeight < 730.dp
                Column(
                    Modifier.safeDrawingPadding().align(Alignment.Center)
                        .widthIn(max = 550.dp).fillMaxSize().padding(horizontal = if (small) 16.dp else 20.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    val insets = WindowInsets.safeDrawing.asPaddingValues()
                    val available = this@BoxWithConstraints.maxHeight - insets.calculateTopPadding() - insets.calculateBottomPadding()
                    val header = if (small) 60.dp else 76.dp
                    val bottom = if (small) 194.dp else 226.dp
                    Header(open, small)
                    video(Modifier.fillMaxWidth().height((available - header - bottom).coerceAtLeast(215.dp)))
                    actions(small)
                }
            }
        }
        SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(12.dp))
    }

    sheet?.let { active ->
        Options(active, model, close = { sheet = null }, choose = {
            sheet = null
            choose()
        }, screens = {
            sheet = null
            screens()
        })
    }
    if (model.loading) {
        Dialog(onDismissRequest = model::cancelOpen) {
            Column(Modifier.background(Panel, RoundedCornerShape(26.dp)).padding(26.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(Modifier.size(32.dp), strokeWidth = 3.dp)
                Spacer(Modifier.height(18.dp))
                Text("Opening video…", fontWeight = FontWeight.Bold)
                TextButton(model::cancelOpen) { Text("Cancel") }
            }
        }
    }
}

@Composable
private fun Header(open: (Sheet) -> Unit, small: Boolean) {
    Row(Modifier.height(if (small) 60.dp else 76.dp).fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
            Image(painterResource(R.drawable.ic_mark), null, Modifier.requiredSize(72.dp))
        }
        Spacer(Modifier.width(7.dp))
        Text("Vela", fontWeight = FontWeight.ExtraBold, fontSize = 28.sp, letterSpacing = (-1.1).sp)
        Spacer(Modifier.weight(1f))
        RoundButton(R.drawable.ic_library, "My videos", iconSize = 24) { open(Sheet.LIBRARY) }
        RoundButton(R.drawable.ic_settings, "Settings", iconSize = 24) { open(Sheet.SETTINGS) }
    }
}

@Composable
private fun Actions(
    selection: Selection,
    enabled: Boolean,
    active: Boolean,
    small: Boolean,
    open: (Sheet) -> Unit,
    choose: () -> Unit,
    apply: () -> Unit,
) {
    val height = if (small) 50 else 56
    val settings = selection.settings
    Row(Modifier.fillMaxWidth().height(if (small) 68.dp else 80.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Tool(R.drawable.ic_trim, "Trim", selection.trimmed) { open(Sheet.TRIM) }
        DividerLine()
        Tool(if (settings.fit) R.drawable.ic_fit else R.drawable.ic_crop,
            if (settings.fit) "Fit" else "Fill", settings.fit) { open(Sheet.FIT) }
        DividerLine()
        Tool(R.drawable.ic_speed, speedText(settings.speed), settings.speed != 1f) { open(Sheet.SPEED) }
    }
    ActionButton(if (active) "Update wallpaper" else "Set wallpaper", R.drawable.ic_wallpaper,
        enabled = enabled, height = height, onClick = apply)
    Spacer(Modifier.height(if (small) 10.dp else 12.dp))
    ActionButton("Choose video", R.drawable.ic_add, primary = false, height = height, onClick = choose)
    Spacer(Modifier.height(if (small) 16.dp else 22.dp))
}

@Composable
private fun DividerLine() {
    Spacer(Modifier.width(1.dp).height(20.dp).background(Color(0xFF35343C)))
}

@Composable
private fun RowScope.Tool(icon: Int, label: String, edited: Boolean, click: () -> Unit) {
    Row(Modifier.weight(1f).height(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = click),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        Glyph(icon, size = 21, tint = if (edited) Accent else Soft)
        Spacer(Modifier.width(8.dp))
        Text(label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = if (edited) Accent else White)
    }
}

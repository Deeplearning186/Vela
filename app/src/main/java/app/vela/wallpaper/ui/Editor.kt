package app.vela.wallpaper.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.view.WindowCompat
import app.vela.wallpaper.EditTool
import app.vela.wallpaper.EditorModel
import app.vela.wallpaper.R
import app.vela.wallpaper.data.Look
import app.vela.wallpaper.data.Selection
import app.vela.wallpaper.data.durationText
import app.vela.wallpaper.data.speedText

internal enum class Sheet(val title: String) { LIBRARY("My wallpapers"), SETTINGS("Settings") }

@Composable
fun Editor(model: EditorModel, choose: () -> Unit, apply: () -> Unit, screens: () -> Unit) {
    var sheet by rememberSaveable { mutableStateOf<Sheet?>(null) }
    var full by rememberSaveable { mutableStateOf(false) }
    val window = LocalActivity.current?.window
    DisposableEffect(window, full) {
        // Full-screen videos use light icons over their own scrim.
        val bars = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        bars?.isAppearanceLightStatusBars = !full
        bars?.isAppearanceLightNavigationBars = !full
        onDispose {
            bars?.isAppearanceLightStatusBars = true
            bars?.isAppearanceLightNavigationBars = true
        }
    }
    val selection = model.adjustment ?: model.selection
    val preview = remember(selection.clip.uri) { PreviewState(model.autoplay) }
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(model) { model.messages.collect { snack.showSnackbar(it) } }
    BackHandler(model.tool != null || full) {
        if (full) full = false else model.finish(false)
    }

    val video: @Composable (Modifier) -> Unit = { modifier ->
        Preview(selection, preview, full, sheet != null || model.loading,
            favorite = selection.clip.uri in model.favorites,
            onFavorite = { model.toggleFavorite(selection.clip) },
            onExpand = { full = !full }, modifier = modifier)
    }
    val header: @Composable (Boolean) -> Unit = { small ->
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val tight = maxWidth < 280.dp * LocalDensity.current.fontScale
            Header(model, small, tight, choose) { sheet = Sheet.SETTINGS }
        }
    }
    val actions: @Composable (Boolean) -> Unit = { small ->
        val tool = model.tool
        if (tool != null) {
            Adjustments(tool, selection, model.importer, model::adjust, model::finish, small)
        } else {
            Tools(selection, small, model::begin)
            SceneStrip(model, small) { sheet = Sheet.LIBRARY }
            Spacer(Modifier.height(if (small) 12.dp else 18.dp))
            val applied = model.active && model.applied == selection
            ActionButton(
                when {
                    applied -> "Change screens"
                    model.active -> "Update wallpaper"
                    else -> "Set wallpaper"
                },
                R.drawable.ic_wallpaper,
                enabled = preview.ready && preview.error == null,
                height = if (small) 50 else 56,
                onClick = if (applied) screens else apply,
            )
            Spacer(Modifier.height(if (small) 12.dp else 18.dp))
        }
    }

    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
        listOf(Background, Color(0xFFF8F8EB), Color(0xFFECF2E2)),
    ))) {
        if (full) {
            video(Modifier.fillMaxSize())
        } else {
            BoxWithConstraints(Modifier.safeDrawingPadding().fillMaxSize()) {
                val wide = maxWidth >= 600.dp && (maxWidth > maxHeight || maxWidth > 850.dp)
                val small = maxHeight < 715.dp
                if (wide) {
                    Row(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                        video(Modifier.weight(1f).fillMaxHeight())
                        Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.Center) {
                            header(small)
                            actions(small)
                        }
                    }
                } else {
                    val available = maxHeight
                    Column(
                        Modifier.align(Alignment.Center).widthIn(max = 560.dp).fillMaxSize()
                            .padding(horizontal = if (small) 16.dp else 20.dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        header(small)
                        // Keep the video steady when opening a tool. On short windows allow scrolling.
                        val chrome = if (small) 56.dp + 76.dp + 42.dp + 78.dp + 74.dp
                            else 70.dp + 84.dp + 48.dp + 98.dp + 92.dp
                        video(Modifier.fillMaxWidth().height((available - chrome).coerceAtLeast(232.dp)))
                        actions(small)
                    }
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
private fun Header(model: EditorModel, small: Boolean, tight: Boolean, choose: () -> Unit, settings: () -> Unit) {
    Row(Modifier.height(if (small) 56.dp else 70.dp).fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
            Image(painterResource(R.drawable.ic_mark), null, Modifier.requiredSize(70.dp))
        }
        Spacer(Modifier.width(7.dp))
        Text("Vela", fontFamily = DisplayFace, fontWeight = FontWeight.Bold, fontSize = if (tight) 25.sp else 32.sp,
            letterSpacing = (-1.3).sp, maxLines = 1)
        Spacer(Modifier.weight(1f))
        if (model.tool == null) {
            if (model.previous != null) {
                RoundButton(R.drawable.ic_undo, "Undo last edit", iconSize = 21, onClick = model::undo)
            }
            if (tight && model.previous != null) {
                RoundButton(R.drawable.ic_plus, "Import video", Raised, 38, 22, tint = Accent, onClick = choose)
            } else Row(Modifier.heightIn(min = 48.dp).clip(CircleShape)
                .clickable(role = Role.Button, onClick = choose).semantics { contentDescription = "Import video" },
                verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.background(Raised, CircleShape)
                    .padding(start = 11.dp, end = 15.dp, top = 8.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Glyph(R.drawable.ic_plus, size = 18)
                    Text("Import", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.width(6.dp))
            RoundButton(R.drawable.ic_settings, "Settings", Raised, 38, 22, onClick = settings)
        } else {
            Text("Editing", color = Soft, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun Tools(selection: Selection, small: Boolean, edit: (EditTool) -> Unit) {
    val settings = selection.settings
    Row(Modifier.fillMaxWidth().height(if (small) 76.dp else 84.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Tool(R.drawable.ic_trim, "Trim", selection.trimmed, durationText(selection.lengthMs, true)) { edit(EditTool.TRIM) }
        Tool(R.drawable.ic_crop, "Frame", settings.fit, if (settings.fit) "Fit" else "Fill") { edit(EditTool.FRAME) }
        Tool(R.drawable.ic_speed, "Speed", settings.speed != 1f, speedText(settings.speed)) { edit(EditTool.SPEED) }
        Tool(R.drawable.ic_looks, "Looks", settings.look != Look.ORIGINAL, settings.look.title) { edit(EditTool.LOOKS) }
        Tool(R.drawable.ic_dim, "Dim", settings.dim != 0, "${settings.dim}%") { edit(EditTool.DIM) }
    }
    HorizontalDivider(color = Hairline)
}

@Composable
private fun RowScope.Tool(icon: Int, label: String, edited: Boolean, value: String, click: () -> Unit) {
    Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp))
        .clickable(role = Role.Button, onClick = click).semantics { stateDescription = value }
        .padding(vertical = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.size(37.dp).background(if (edited) Accent else Raised, CircleShape),
            contentAlignment = Alignment.Center) {
            Glyph(icon, size = 22, tint = if (edited) Cream else Ink)
        }
        Text(label, fontSize = if (LocalDensity.current.fontScale > 1.2f) 12.sp else 13.sp,
            fontWeight = if (edited) FontWeight.ExtraBold else FontWeight.SemiBold, color = if (edited) Accent else Ink)
    }
}

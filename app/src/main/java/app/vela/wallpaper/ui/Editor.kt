package app.vela.wallpaper.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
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

internal enum class Sheet(val title: String) {
    LIBRARY("My library"), SETTINGS("Settings"), IMPORT("Import"), PLAYLIST("Playlists")
}

@Composable
fun Editor(model: EditorModel, choose: (Boolean) -> Unit, apply: () -> Unit,
    screens: () -> Unit, backup: (Boolean) -> Unit) {
    EditorMotion(model.motion) { Workspace(model, choose, apply, screens, backup) }
}

@Composable
private fun Workspace(model: EditorModel, choose: (Boolean) -> Unit, apply: () -> Unit,
    screens: () -> Unit, backup: (Boolean) -> Unit) {
    var sheet by rememberSaveable { mutableStateOf<Sheet?>(null) }
    var full by rememberSaveable { mutableStateOf(false) }
    val window = LocalActivity.current?.window
    val dark = model.darkMode
    DisposableEffect(window, full, dark) {
        // Full-screen videos use light icons over their own scrim.
        val bars = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        bars?.isAppearanceLightStatusBars = !full && !dark
        bars?.isAppearanceLightNavigationBars = !full && !dark
        onDispose {
            bars?.isAppearanceLightStatusBars = true
            bars?.isAppearanceLightNavigationBars = true
        }
    }
    val selection = model.adjustment ?: model.selection
    val preview = remember(selection.clip, model.previewGeneration) { PreviewState(model.autoplay) }
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(model) { model.messages.collect { snack.showSnackbar(it) } }
    BackHandler(model.tool != null || full) {
        if (full) full = false else model.finish(false)
    }

    val video: @Composable (Modifier) -> Unit = { modifier ->
        Preview(selection, preview, full, sheet != null || model.loading,
            fps = model.profile.fps,
            favorite = selection.clip.uri in model.favorites,
            onFavorite = { model.toggleFavorite(selection.clip) },
            onExpand = { full = !full }, modifier = if (full) modifier else modifier.studioFrame(dark))
    }
    val header: @Composable (Boolean) -> Unit = { small ->
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val tight = maxWidth < (if (model.previous == null) 331.dp else 375.dp) * LocalDensity.current.fontScale
            Header(model, small, tight, { sheet = Sheet.IMPORT }, { sheet = Sheet.PLAYLIST }) { sheet = Sheet.SETTINGS }
        }
    }
    val actions: @Composable (Boolean) -> Unit = { small ->
        EditorPanel(model.tool) { tool ->
            if (tool != null) {
                Adjustments(tool, selection, model.importer, model::adjust, model::finish, small)
            } else {
                Column {
                    Tools(selection, small, model::begin)
                    Spacer(Modifier.height(12.dp))
                    LibraryCard(model, small, sheet == null && !model.loading && model.tool == null) {
                        sheet = Sheet.LIBRARY
                    }
                    Spacer(Modifier.height(18.dp))
                    val applied = model.active && !model.playlist.enabled && model.applied == selection
                    ActionButton(
                        when {
                            model.playlist.enabled -> "Use only this wallpaper"
                            applied -> "Reapply wallpaper"
                            model.active -> "Update wallpaper"
                            else -> "Set wallpaper"
                        },
                        R.drawable.ic_wallpaper,
                        enabled = preview.ready && preview.error == null,
                        height = if (small) 50 else 56,
                        onClick = {
                            if (model.playlist.enabled) model.stopPlaylist()
                            apply()
                        },
                    )
                    Spacer(Modifier.height(18.dp))
                }
            }
        }
    }

    Box(Modifier.fillMaxSize().background(Background)) {
        if (!full) ForestLight(dark, sheet == null && !model.loading)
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
                        val chrome = (if (small) 56.dp else 70.dp) + panelHeight(small)
                        video(Modifier.fillMaxWidth().height((available - chrome).coerceAtLeast(232.dp)))
                        actions(small)
                    }
                }
            }
        }
        SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(12.dp))
    }

    sheet?.let { active ->
        Options(active, model, close = { sheet = null }, navigate = { sheet = it },
            choose = { sheet = null; choose(it) }, screens = { sheet = null; screens() },
            backup = { sheet = null; backup(it) }, apply = apply)
    }
    if (model.loading || model.checkingPicker) {
        Dialog(onDismissRequest = model::cancelOpen) {
            Column(Modifier.background(Panel, RoundedCornerShape(26.dp)).padding(26.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(Modifier.size(32.dp), strokeWidth = 3.dp)
                Spacer(Modifier.height(18.dp))
                Text(if (model.checkingPicker) "Checking wallpaper…" else model.progress, fontWeight = FontWeight.Bold)
                if (model.loading) TextButton(model::cancelOpen) { Text("Cancel") }
            }
        }
    }
}

// Keep the player out of AnimatedContent so a panel change never creates a second decoder.
internal fun panelHeight(small: Boolean) = if (small) 90.dp + 12.dp + 88.dp + 86.dp
    else 96.dp + 12.dp + 108.dp + 92.dp

@Composable
private fun EditorPanel(tool: EditTool?, content: @Composable (EditTool?) -> Unit) {
    if (!LocalMotion.current) {
        content(tool)
        return
    }
    AnimatedContent(tool, transitionSpec = {
        val direction = if (targetState == null) -1 else 1
        (fadeIn(tween(175, 65)) + slideInHorizontally(tween(265, easing = LinearOutSlowInEasing)) {
            direction * it / 7
        }) togetherWith (fadeOut(tween(115)) + slideOutHorizontally(tween(140)) { -direction * it / 9 })
    }, label = "Editing tools") { content(it) }
}

@Composable
private fun Header(model: EditorModel, small: Boolean, tight: Boolean, choose: () -> Unit, playlists: () -> Unit, settings: () -> Unit) {
    Row(Modifier.height(if (small) 56.dp else 70.dp).fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically) {
        Sprout(small || tight)
        Spacer(Modifier.width(5.dp))
        Text("Vela", fontFamily = DisplayFace, fontWeight = FontWeight.Bold, fontSize = if (tight) 27.sp else 35.sp,
            letterSpacing = (-1.3).sp, maxLines = 1)
        Spacer(Modifier.weight(1f))
        if (model.tool == null) {
            if (model.previous != null) {
                RoundButton(R.drawable.ic_undo, "Undo last edit", iconSize = 21, onClick = model::undo)
            }
            if (tight) {
                RoundButton(R.drawable.ic_plus, "Import photos or videos", Raised, 38, 22, tint = Leaf, onClick = choose)
            } else Row(Modifier.heightIn(min = 48.dp)
                .clickable(role = Role.Button, onClick = choose).semantics { contentDescription = "Import photos or videos" },
                verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.enamel(Accent)
                    .padding(start = 12.dp, end = 15.dp, top = 9.dp, bottom = 9.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Glyph(R.drawable.ic_plus, size = 18, tint = Cream)
                    Text("Import", color = Cream, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
            }
            if (!tight) Spacer(Modifier.width(4.dp))
            RoundButton(R.drawable.ic_playlist, if (model.playlist.enabled) "Playlists, active" else "Playlists",
                if (model.playlist.enabled) Accent else Raised, 38, 22,
                tint = if (model.playlist.enabled) Cream else Ink, onClick = playlists)
            RoundButton(R.drawable.ic_settings, "Settings", Raised, 38, 22, onClick = settings)
        } else {
            Text("Editing", Modifier.padding(end = 12.dp), color = Soft, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun Tools(selection: Selection, small: Boolean, edit: (EditTool) -> Unit) {
    val settings = selection.settings
    Row(Modifier.fillMaxWidth().height(if (small) 90.dp else 96.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Tool(EditTool.EFFECTS, small, "Effects", settings.scene.enabled, settings.scene.effect.title) { edit(EditTool.EFFECTS) }
        if (!selection.clip.photo) Tool(EditTool.TRIM, small, "Trim", selection.trimmed, durationText(selection.lengthMs, true)) { edit(EditTool.TRIM) }
        Tool(EditTool.FRAME, small, "Frame", settings.fit, if (settings.fit) "Fit" else "Fill") { edit(EditTool.FRAME) }
        if (!selection.clip.photo) Tool(EditTool.SPEED, small, "Speed", settings.speed != 1f, speedText(settings.speed)) { edit(EditTool.SPEED) }
        Tool(EditTool.LOOKS, small, "Looks", settings.look != Look.ORIGINAL, settings.look.title) { edit(EditTool.LOOKS) }
        Tool(EditTool.DIM, small, "Dim", settings.dim != 0, "${settings.dim}%") { edit(EditTool.DIM) }
    }
}

@Composable
private fun RowScope.Tool(tool: EditTool, small: Boolean, label: String, edited: Boolean, value: String, click: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    Column(Modifier.weight(1f).pressFeedback(source, .87f).clip(RoundedCornerShape(14.dp))
        .clickable(source, ripple(), role = Role.Button, onClick = click).semantics { stateDescription = value }
        .padding(vertical = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        val broad = tool == EditTool.LOOKS || tool == EditTool.SPEED || tool == EditTool.FRAME
        val side = if (small) 42 else 46
        val reveal = remember { Animatable(1f) }
        val animate = LocalMotion.current
        LaunchedEffect(animate) {
            if (!animate) {
                reveal.snapTo(1f)
                return@LaunchedEffect
            }
            reveal.snapTo(.80f)
            kotlinx.coroutines.delay(35L * tool.ordinal)
            reveal.animateTo(1f, spring(.5f, 380f))
        }
        Box(Modifier.size(side.dp), contentAlignment = Alignment.Center) {
            Image(painterResource(toolArtwork(tool)), null,
                Modifier.size((if (broad) side - 3 else side).dp).graphicsLayer {
                    scaleX = reveal.value
                    scaleY = scaleX
                    rotationY = (1f - scaleX) * 140f
                    cameraDistance = 10 * density
                }.restingShadow(.38f))
            if (edited) {
                Box(Modifier.align(Alignment.BottomEnd).size(15.dp).background(Accent, CircleShape)
                    .border(1.dp, Cream, CircleShape), contentAlignment = Alignment.Center) {
                    Glyph(R.drawable.ic_check, size = 10, tint = Cream)
                }
            }
        }
        Text(label, fontSize = if (LocalDensity.current.fontScale > 1.2f) 11.sp else 12.sp,
            maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            fontWeight = if (edited) FontWeight.ExtraBold else FontWeight.SemiBold, color = if (edited) Leaf else Ink)
    }
}

package app.vela.wallpaper.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.vela.wallpaper.EditTool
import app.vela.wallpaper.R
import app.vela.wallpaper.data.PlaybackSettings
import app.vela.wallpaper.data.SceneEffect
import app.vela.wallpaper.data.SceneSettings
import app.vela.wallpaper.data.speedText
import kotlin.math.roundToInt

@Composable
internal fun EffectsPanel(
    settings: PlaybackSettings,
    change: (PlaybackSettings) -> Unit,
    finish: (Boolean) -> Unit,
    small: Boolean,
) {
    var touch by rememberSaveable { mutableStateOf(false) }
    val scene = settings.scene
    fun update(next: SceneSettings) = change(settings.copy(scene = next))
    Column(Modifier.fillMaxWidth().heightIn(min = panelHeight(small))
        .padding(vertical = if (small) 4.dp else 12.dp), verticalArrangement = Arrangement.SpaceBetween) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val showWand = maxWidth >= 268.dp * LocalDensity.current.fontScale + 42.dp
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (showWand) {
                    Image(painterResource(toolArtwork(EditTool.EFFECTS)), null, Modifier.size(34.dp))
                    Spacer(Modifier.width(8.dp))
                }
                Row(Modifier.weight(1f).selectableGroup().background(Raised, CircleShape)) {
                    EffectTab("Effects", !touch, 1f) { touch = false }
                    EffectTab("Touch & clock", touch, 1.6f) { touch = true }
                }
                TextButton({ update(SceneSettings()) }, enabled = scene != SceneSettings()) { Text("Reset") }
            }
        }
        if (touch) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SwitchTile("Tilt depth", scene.parallax) { update(scene.copy(parallax = it)) }
                    SwitchTile("Clock", scene.clock) { update(scene.copy(clock = it)) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SwitchTile("Ripples", scene.ripple) { update(scene.copy(ripple = it)) }
                    SwitchTile("Particles", scene.interactive) { update(scene.copy(interactive = it)) }
                }
            }
            Text("Tilt or tap the preview to try it.", fontSize = 13.sp, color = Soft)
        } else {
            EffectSwatches(scene.effect) { update(scene.copy(effect = it)) }
            Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                val enabled = scene.effect != SceneEffect.NONE
                Column(Modifier.weight(1f)) {
                    EffectLabel("Intensity", "${scene.intensity}%")
                    StudioSlider("Effect intensity", scene.intensity.toFloat(), 0f..100f, enabled = enabled) {
                        update(scene.copy(intensity = it.roundToInt()))
                    }
                }
                Column(Modifier.weight(1f)) {
                    EffectLabel("Speed", speedText(scene.speed))
                    StudioSlider("Effect speed", scene.speed, .25f..2f, enabled = enabled, steps = 6) {
                        update(scene.copy(speed = (it * 4).roundToInt() / 4f))
                    }
                }
            }
        }
        EditorFooter(small, finish)
    }
}

@Composable
private fun RowScope.EffectTab(label: String, selected: Boolean, width: Float, click: () -> Unit) {
    Box(Modifier.weight(width).heightIn(min = 48.dp).clip(CircleShape)
        .selectable(selected, role = Role.Tab, onClick = click).padding(4.dp)
        .background(tint(if (selected) Accent else Color.Transparent), CircleShape)
        .heightIn(min = 40.dp), contentAlignment = Alignment.Center) {
        Text(label, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp, color = tint(if (selected) Cream else Ink))
    }
}

@Composable
private fun EffectLabel(text: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f), fontSize = 13.sp, color = Soft, fontWeight = FontWeight.Bold)
        Text(value, fontSize = 13.sp, color = Leaf, fontWeight = FontWeight.ExtraBold)
    }
}

@Composable
private fun RowScope.SwitchTile(label: String, on: Boolean, change: (Boolean) -> Unit) {
    BoxWithConstraints(Modifier.weight(1f)) {
        val compact = maxWidth < 132.dp * LocalDensity.current.fontScale
        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).studioKey(false)
            .toggleable(on, role = Role.Switch, onValueChange = change).padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), fontSize = 13.sp, fontWeight = FontWeight.Bold)
            if (compact) Checkbox(on, null) else {
                Switch(on, null, colors = SwitchDefaults.colors(checkedTrackColor = Accent, checkedThumbColor = Sunlight))
            }
        }
    }
}

@Composable
private fun EffectSwatches(current: SceneEffect, select: (SceneEffect) -> Unit) {
    val effects = SceneEffect.entries
    val state = rememberLazyListState(initialFirstVisibleItemIndex = (current.ordinal - 1).coerceAtLeast(0))
    val motion = LocalMotion.current
    LaunchedEffect(current) {
        // Bring a partially tapped item or the reset selection fully into view.
        val layout = state.layoutInfo
        val item = layout.visibleItemsInfo.find { it.index == current.ordinal }
        if (item == null || item.offset < 0 || item.offset + item.size > layout.viewportEndOffset) {
            val start = (current.ordinal - 1).coerceAtLeast(0)
            if (motion) state.animateScrollToItem(start) else state.scrollToItem(start)
        }
    }
    LazyRow(Modifier.fillMaxWidth().selectableGroup(), state = state, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        items(effects.size, key = { effects[it].name }) { index ->
            val effect = effects[index]
            val selected = effect == current
            val source = remember { MutableInteractionSource() }
            Column(Modifier.width(66.dp * LocalDensity.current.fontScale.coerceAtLeast(1f))
                .pressFeedback(source, .9f).clip(RoundedCornerShape(14.dp))
                .selectable(selected, source, ripple(), role = Role.RadioButton) { select(effect) }
                .padding(vertical = 3.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                WeatherTile(effect, selected)
                Text(effect.title, fontSize = 12.sp, fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                    color = if (selected) Leaf else Ink)
            }
        }
    }
}

@Composable
private fun WeatherTile(effect: SceneEffect, selected: Boolean) {
    val sky = when (effect) {
        SceneEffect.NONE -> Color(0xFFEEE9D9)
        SceneEffect.LEAVES -> Color(0xFFCCE397)
        SceneEffect.BLOSSOMS -> Color(0xFFF9D7C7)
        SceneEffect.RAIN -> Color(0xFF85B6CF)
        SceneEffect.SNOW -> Color(0xFF9DCADC)
        SceneEffect.FIREFLIES -> Color(0xFF174D46)
        SceneEffect.CLOUDS -> Color(0xFF89C6D8)
        SceneEffect.SUNLIGHT -> Color(0xFFFAD38A)
    }
    val rim = RoundedCornerShape(17.dp)
    val target = if (selected) 1f else 0f
    val lift = if (LocalMotion.current) animateFloatAsState(target,
        spring(dampingRatio = .5f, stiffness = 390f), label = "Lift effect") else null
    Box(Modifier.size(54.dp, 50.dp)) {
        Box(Modifier.fillMaxSize().border(2.dp, tint(if (selected) Leaf else Color.Transparent), rim)
            .padding(4.dp).enamel(sky, RoundedCornerShape(13.dp), depth = 2.dp)) {
            Canvas(Modifier.size(42.dp).align(Alignment.Center).graphicsLayer {
                val fraction = lift?.value ?: target
                scaleX = .9f + fraction * .1f
                scaleY = scaleX
                rotationZ = -5f * (1f - fraction)
            }) {
                scale(size.width / 42f, pivot = Offset.Zero) { drawWeather(effect) }
            }
        }
        if (selected) Box(Modifier.align(Alignment.BottomEnd).size(16.dp).background(Accent, CircleShape),
            contentAlignment = Alignment.Center) {
            Glyph(R.drawable.ic_check, size = 12, tint = Cream)
        }
    }
}

// All coordinates are in a 42-unit square. Only the small rasterized symbol lifts
// when selected, so moving a slider doesn't restart an animation or redraw the sky.
private fun DrawScope.drawWeather(effect: SceneEffect) {
    val white = Color(0xFFFFFEED)
    val gold = Color(0xFFFFCC55)
    val shade = Color(0x33314338)
    val middle = Offset(21f, 21f)
    fun line(color: Color, x: Float, y: Float, u: Float, v: Float, thickness: Float) {
        drawLine(color, Offset(x, y), Offset(u, v), thickness, StrokeCap.Round)
    }
    fun bead(x: Float, y: Float, r: Float, light: Color, dark: Color) {
        drawCircle(shade, r, Offset(x + .55f, y + 1.4f))
        drawCircle(Brush.radialGradient(listOf(light, dark), Offset(x - r * .42f, y - r * .55f), r * 1.55f),
            r, Offset(x, y))
    }
    fun cloud(y: Float) {
        line(shade, 11f, y + 2, 31f, y + 2, 11f)
        line(Color(0xFFDBE7E7), 11f, y, 31f, y, 11f)
        val fill = Brush.verticalGradient(listOf(white, Color(0xFFD3E5EA)), y - 12, y + 5)
        drawCircle(fill, 6.6f, Offset(12f, y - 1))
        drawCircle(fill, 9.6f, Offset(21f, y - 5))
        drawCircle(fill, 7.3f, Offset(30f, y - 1.5f))
    }
    when (effect) {
        SceneEffect.NONE -> {
            val ink = Color(0xFF918772)
            drawCircle(ink, 12f, middle, style = Stroke(3.3f))
            line(ink, 13f, 13f, 29f, 29f, 3.3f)
        }
        SceneEffect.LEAVES -> {
            fun leaf(x: Float, y: Float, angle: Float, light: Color, dark: Color) {
                rotate(angle, Offset(x, y)) {
                    val oval = Size(14f, 25f)
                    drawOval(shade, Offset(x - 6f, y - 11f), oval)
                    drawOval(Brush.linearGradient(listOf(light, dark), Offset(x - 5, y - 9), Offset(x + 5, y + 9)),
                        Offset(x - 7, y - 13), oval)
                    line(dark, x, y + 15, x, y - 6, 2f)
                    line(dark, x, y + 5, x - 4, y, 1.4f)
                }
            }
            leaf(13f, 22f, -33f, Color(0xFFA7CD42), Color(0xFF538038))
            leaf(26f, 17f, 38f, Color(0xFF89CB48), Color(0xFF286443))
        }
        SceneEffect.BLOSSOMS -> {
            repeat(5) {
                rotate(it * 72f, middle) {
                    bead(21f, 11.5f, 7.3f, Color(0xFFFFF0E7), Color(0xFFE86A81))
                }
            }
            bead(21f, 21f, 5.8f, Color(0xFFFFE890), Color(0xFFE68B33))
        }
        SceneEffect.RAIN -> {
            for (i in 0..2) line(Color(0xFF296394), 14f + i * 9, 27f, 11f + i * 9, 33f, 3.6f)
            cloud(20f)
        }
        SceneEffect.SNOW -> {
            repeat(6) {
                rotate(it * 60f, middle) {
                    line(shade, 21f, 22f, 21f, 6f, 4f)
                    line(white, 21f, 21f, 21f, 5f, 3.4f)
                    line(white, 21f, 14f, 17f, 10f, 2.4f)
                    line(white, 21f, 14f, 25f, 10f, 2.4f)
                }
            }
            bead(21f, 21f, 4f, white, Color(0xFFABE4F4))
        }
        SceneEffect.FIREFLIES -> {
            fun glow(x: Float, y: Float, r: Float) {
                drawCircle(Brush.radialGradient(listOf(gold, gold.copy(0f)), Offset(x, y), r * 2.5f),
                    r * 2.5f, Offset(x, y))
                drawCircle(Color(0xFFFFF695), r, Offset(x, y))
            }
            glow(9f, 11f, 2f)
            glow(33f, 30f, 2.4f)
            rotate(23f, middle) {
                line(white.copy(.8f), 20f, 21f, 12f, 16f, 6.8f)
                line(white.copy(.8f), 22f, 21f, 30f, 16f, 6.8f)
                glow(21f, 25f, 5f)
                drawCircle(Pine, 3.8f, Offset(21f, 17f))
            }
        }
        SceneEffect.CLOUDS -> cloud(25f)
        SceneEffect.SUNLIGHT -> {
            repeat(8) {
                rotate(it * 45f, middle) { line(Color(0xFFE39127), 21f, 4f, 21f, 7f, 3.5f) }
            }
            bead(21f, 21f, 10.5f, Color(0xFFFFF9AB), Color(0xFFEB9217))
        }
    }
}

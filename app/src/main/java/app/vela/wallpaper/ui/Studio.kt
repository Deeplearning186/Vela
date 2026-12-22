package app.vela.wallpaper.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.vela.wallpaper.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// Rim and inset stay on the existing preview. No additional video surfaces.
internal fun Modifier.studioFrame(dark: Boolean): Modifier {
    val shape = RoundedCornerShape(32.dp)
    val rim = if (dark) listOf(Color(0xFF537564), Color(0xFF264C3D), Color(0xFF132D21))
        else listOf(Color(0xFFFFFEF4), Color(0xFFFFF8DF), Color(0xFFE0C89E))
    return shadow(9.dp, shape, clip = false, spotColor = Color(0xFF3B250D))
        .background(Brush.verticalGradient(rim), shape)
        .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(.65f), Color(0x52805729))), shape)
        .padding(4.dp)
}

@Composable
internal fun BoxScope.ForestLight(dark: Boolean, active: Boolean) {
    val backdrop = if (dark) listOf(Color(0xFF1E3E33), Color(0xFF132C26), Color(0xFF0F211C))
        else listOf(Color(0xFFE1EBCD), Color(0xFFFEF7E4), Color(0xFFF7F0D6), Color(0xFFD9E8C4))
    val time = breeze(active && LocalMotion.current)
    Spacer(Modifier.matchParentSize().background(Brush.verticalGradient(backdrop))
        .drawWithCache {
            val glow = Brush.radialGradient(listOf(
                if (dark) Color(0x172E9886) else Color(0xFFFFFAE8), Color.Transparent),
                Offset(size.width * .32f, 0f), size.width * .8f)
            val haze = Brush.radialGradient(listOf(
                if (dark) Color(0x18349886) else Color(0xAFFFF2D0), Color.Transparent),
                Offset(size.width * .84f, size.height), size.width * .47f)
            onDrawBehind { drawRect(glow); drawRect(haze) }
        })
    // Keep foliage below system icons and outside the header controls.
    for (left in listOf(true, false)) {
        Image(painterResource(R.drawable.studio_branch), null,
            Modifier.align(if (left) Alignment.TopStart else Alignment.TopEnd)
                .windowInsetsPadding(WindowInsets.statusBars.only(WindowInsetsSides.Top))
                .offset(x = (if (left) -42 else 42).dp, y = 2.dp).width(62.dp)
                .graphicsLayer {
                    scaleX = if (left) 1f else -1f
                    val phase = (time?.value ?: 0) * (PI.toFloat() / 144f)
                    rotationZ = (if (left) -28f else 28f) + sin(phase * 2f) * 3.3f
                    alpha = if (dark) .54f else .88f
                })
    }
}

@Composable
internal fun Sprout(small: Boolean) {
    val animated = LocalMotion.current
    var taps by remember { mutableIntStateOf(0) }
    val hop = remember { Animatable(1f) }
    LaunchedEffect(animated, taps) {
        if (animated) {
            hop.snapTo(0f)
            hop.animateTo(1f, tween(1050, easing = LinearEasing))
        } else hop.snapTo(1f)
    }
    val react = if (animated) Modifier
        .clickable(remember { MutableInteractionSource() }, null, role = Role.Button) { taps++ }
        .semantics { contentDescription = "Make the sprout jump" } else Modifier
    Box(Modifier.size(48.dp).then(react).graphicsLayer().drawWithCache {
        val colors = listOf(Color(0xFFFAA924), Color(0xFFFF7654), Color(0xFF9ABE38))
        onDrawBehind {
            val t = hop.value
            if (t >= 1f) return@onDrawBehind
            repeat(9) {
                val angle = it * .66f + .29f
                val x = center.x + cos(angle) * (12 + 23*t).dp.toPx()
                val y = center.y - sin(angle) * (12 + 22*t).dp.toPx() - (15*t).dp.toPx()
                glint(Offset(x,y), (4f * sin(t * PI).toFloat()).dp.toPx(), colors[it%3])
            }
        }
    }, contentAlignment = Alignment.Center) {
        Image(painterResource(R.drawable.studio_sprout), null,
            Modifier.size(if (small) 41.dp else 48.dp).graphicsLayer {
                val t = hop.value
                val wave = sin(t * PI * 3).toFloat() * (1f - t)
                translationY = -9.dp.toPx() * sin(t * PI).toFloat() * (1f-t) * 2f
                rotationZ = wave * if (taps % 2 == 0) 17f else -17f
                rotationY = wave * 22f
                scaleX = 1f - .07f * wave
                scaleY = 1f + .08f * wave
                transformOrigin = TransformOrigin(.5f, .93f)
            }.restingShadow(.4f))
    }
}

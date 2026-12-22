package app.vela.wallpaper.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import app.vela.wallpaper.R
import kotlin.math.PI
import kotlin.math.sin

private const val LOOP = 12_000
private const val FRAMES = 288
private const val TAU = (2 * PI).toFloat()

// A common 24 fps clock for the scenery. Reading it only in drawing and layer
// callbacks keeps the editor and the video free of per-frame recomposition.
@Composable
internal fun breeze(animated: Boolean): State<Int>? = if (animated) {
    rememberInfiniteTransition(label = "Forest").animateValue(
        0, FRAMES, Int.VectorConverter, infiniteRepeatable(tween(LOOP, easing = LinearEasing)),
        label = "Breeze",
    )
} else null

private val State<Int>?.phase: Float get() = (this?.value ?: 0) * (TAU / FRAMES)

internal fun DrawScope.glint(at: Offset, r: Float, tint: Color) {
    if (r <= 0f) return
    drawOval(tint, at - Offset(r, r * .22f), Size(2 * r, r * .44f))
    drawOval(tint, at - Offset(r * .22f, r * 1.25f), Size(.44f * r, r * 2.5f))
}

internal fun Modifier.restingShadow(opacity: Float = .28f) = drawWithCache {
    val floor = Brush.radialGradient(listOf(Color(0xFF302611).copy(opacity), Color.Transparent))
    onDrawBehind {
        drawContext.canvas.save()
        drawContext.canvas.translate(0f, size.height * .93f)
        drawContext.canvas.scale(1f, .115f)
        drawContext.canvas.translate(0f, -size.height * .5f)
        drawRect(floor)
        drawContext.canvas.restore()
    }
}

@Composable
internal fun Garden(modifier: Modifier, animated: Boolean, dark: Boolean, lean: State<Float>) {
    val phase = breeze(animated)
    BoxWithConstraints(modifier) {
        val w = maxWidth
        val h = maxHeight
        val cat = minOf(h * 1.30f, w * .75f)
        // The back hills move less than the branches and foreground models.
        Spacer(Modifier.matchParentSize().graphicsLayer {
            translationX = -lean.value * size.width * .014f
        }.drawWithCache {
            val width = size.width
            val height = size.height
            val sun = Offset(.215f * width, .267f * height)
            val gold = if (dark) Color(0xFFFFEDAC) else Color(0xFFFFBC41)
            val haze = Brush.radialGradient(listOf(gold.copy(.54f), Color.Transparent), sun, height * .48f)
            val hills = listOf(
                if (dark) Color(0xFF356560) else Color(0xFFACC986),
                if (dark) Color(0xFF254B42) else Color(0xFF7EA851),
                if (dark) Color(0xFF1F392F) else Color(0xFF598546),
            ).mapIndexed { i, color ->
                val rise = height * (.3f + i * .21f)
                val path = Path().apply {
                    moveTo(0f, height)
                    cubicTo(.26f*width, rise - height*.35f, .46f*width, rise + height*.55f, 1.08f*width, rise - height*.26f)
                    lineTo(width*1.08f, height*1.1f)
                    close()
                }
                path to Brush.horizontalGradient(listOf(Color.Transparent, color, color))
            }
            onDrawBehind {
                drawCircle(haze, height * .48f, sun)
                drawCircle(gold, height * .125f, sun)
                if (dark) drawCircle(Color(0xFF29485B), height*.111f, sun + Offset(height*.049f, -height*.036f))
                hills.forEach { (path, brush) -> drawPath(path, brush) }
            }
        })
        Image(painterResource(R.drawable.studio_trees), null, Modifier.align(Alignment.BottomEnd)
            .width(h * .94f).offset(x = h * .19f, y = -h * .058f)
            .graphicsLayer {
                alpha = if (dark) .67f else .93f
                translationX = lean.value * 2.dp.toPx()
            })
        Image(painterResource(R.drawable.studio_cat), null, Modifier.align(Alignment.BottomEnd)
            .offset(x = -w * .105f, y = -h * .05f)
            .width(cat).aspectRatio(660f/410f)
            .graphicsLayer {
                transformOrigin = TransformOrigin(.5f, 1f)
                scaleY = 1f + .012f * sin(phase.phase * 3f)
                translationX = lean.value * 5.dp.toPx()
            }.restingShadow(.54f))
        Image(painterResource(R.drawable.studio_mushrooms), null, Modifier.align(Alignment.BottomEnd)
            .width(w * .31f).offset(x = w * .038f, y = 2.dp)
            .graphicsLayer {
                transformOrigin = TransformOrigin(.52f, 1f)
                rotationZ = sin(phase.phase * 2f) * 1.6f
                translationX = 9.dp.toPx() * lean.value
            }.restingShadow())
        if (dark) {
            Image(painterResource(R.drawable.studio_lamp), null, Modifier.align(Alignment.BottomStart)
                .height(h * .41f).offset(x = w * .128f, y = -h * .045f)
                .graphicsLayer { translationX = lean.value * 8.dp.toPx() }
                .drawWithCache {
                    val glow = Brush.radialGradient(listOf(Sunlight.copy(.68f), Color.Transparent),
                        Offset(size.width * .5f, size.height * .55f), size.height)
                    onDrawBehind { drawCircle(glow, size.height, alpha = .85f + .12f * sin(phase.phase * 5)) }
                })
        } else {
            Image(painterResource(R.drawable.studio_branch), null, Modifier.align(Alignment.BottomStart)
                .width(w * .28f).offset(x = w * .048f, y = h * .058f)
                .graphicsLayer {
                    rotationZ = -26f + 2f * sin(phase.phase * 2)
                    translationX = lean.value * 8.dp.toPx()
                })
        }
        Spacer(Modifier.matchParentSize().graphicsLayer().drawWithCache {
            val wisp = if (dark) Sunlight else Color(0xFFFFFCDA)
            val lights = listOf(.105f to .52f, .41f to .092f, .767f to .235f, .881f to .115f, .159f to .811f)
            onDrawBehind {
                val t = phase.phase
                for (i in lights.indices) {
                    val (x, y) = lights[i]
                    val at = Offset(size.width * x + sin(t + i) * 4.dp.toPx(), size.height*y + sin(t * 2 + i)*3.dp.toPx())
                    val radius = (2f + 1.65f * sin(3 * t + 2 * i)).dp.toPx()
                    glint(at, radius, wisp)
                }
            }
        })
    }
}

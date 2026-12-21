package app.vela.wallpaper.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateValue
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import kotlin.math.PI
import kotlin.math.sin

// 24 drawings per second for the garden. Controls still animate at the display's refresh rate.
private const val FRAMES = 12 * 24

@Composable
internal fun Garden(modifier: Modifier, animated: Boolean) {
    val frame = if (animated) {
        rememberInfiniteTransition(label = "Garden").animateValue(
            0, FRAMES, Int.VectorConverter,
            infiniteRepeatable(tween(12_000, easing = LinearEasing)), label = "Breeze",
        )
    } else null
    val art = remember { GardenArt() }
    // Isolate redraws from the preview and only observe the frame while drawing this layer.
    Spacer(modifier.graphicsLayer().drawWithCache {
        val unit = minOf(size.width / 196f, size.height / 108f)
        val left = (size.width - unit * 196f) / 2
        val top = size.height - unit * 108f
        onDrawBehind {
            withTransform({
                translate(left, top)
                scale(unit, unit, Offset.Zero)
            }) { art.paint(this, (frame?.value ?: 0) * (2 * PI / FRAMES).toFloat()) }
        }
    })
}

private fun shape(data: String) = PathParser().parsePathString(data).toPath()

/** The paths, gradients and pen strokes are shared across frames and size changes. */
private class GardenArt {
    private val ink = Color(0xFF76422B)
    private val stripe = Color(0xFFBB592C)
    private val white = Color(0xFFFFF4D7)
    private val pink = Color(0xFFFFAE87)
    private val dark = Color(0xFF355E3A)
    private val green = Color(0xFF638C42)
    private val light = Color(0xFFA7C865)
    private val line = Stroke(1.65f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    private val whisker = Stroke(1.15f, cap = StrokeCap.Round)
    private val ginger = Brush.verticalGradient(
        listOf(Color(0xFFFFCD69), Color(0xFFF99D45), Color(0xFFDC7135)), 31f, 81f,
    )
    private val grass = Brush.horizontalGradient(
        0f to light.copy(alpha = 0f), 0.28f to light, 0.8f to green, startX = 0f, endX = 195f,
    )
    private val shadow = Brush.horizontalGradient(
        listOf(dark.copy(alpha = 0f), dark.copy(alpha = 0.5f)), 12f, 95f,
    )
    private val hill = shape("M0 108 Q55 62 111 72 T206 58 L300 53 V109 H0Z")
    private val verge = shape("M14 109 Q52 85 93 93 T190 81 L278 67 V109Z")
    private val blades = shape(
        "M50 105 L48 97 L53 102 L59 96 L55 105Z M111 108 Q109 103 101 99 Q109 99 112 104 " +
            "L114 99 L115 104 Q120 99 126 99 L118 108Z M188 72 L185 63 L191 68 L195 60 L194 72Z",
    )
    private val leaf = shape("M0 0 Q-15 -11 -6 -26 Q4 -15 0 0")
    private val sprig = shape("M0 0 Q-1 -17 3 -30 M0 -5 Q-20 -11 -13 -22 Q-3 -19 0 -5 M0 -9 Q7 -26 14 -20 Q14 -13 0 -9")
    private val blossom = shape(
        "M0 -2 C-6 -10 6 -10 1 -2 C9 -9 11 2 2 1 C11 6 0 12 0 2 C-3 12 -11 4 -2 0 C-12 1 -6 -10 0 -2",
    )
    private val flash = shape("M0 -6 Q1 -1 4 0 Q1 1 0 6 Q-1 1 -4 0 Q-1 -1 0 -6")
    private val wing = shape("M0 0 C-12 -17 -15 0 -7 0 C-12 5 -4 9 0 1")
    private val body = shape("M71 66 C76 29 131 15 153 46 C173 73 153 94 124 93 L78 90Z")
    private val bars = shape(
        "M107 33 Q109 49 115 52 L115 31 Q111 31 107 33 M122 31 Q119 49 125 56 L132 33 Q127 31 122 31 " +
            "M139 35 Q133 45 136 52 L146 40 Q144 37 139 35",
    )
    private val sunlight = shape("M109 33 Q132 28 146 43 Q132 33 109 37Z")
    private val tail = shape(
        "M147 59 C151 81 128 76 109 76 C92 75 92 92 106 94 C147 99 169 89 167 66 C166 58 158 53 154 51",
    )
    private val rings = shape(
        "M118 77 Q113 86 120 94 L128 94 Q121 86 126 77Z M136 76 Q132 84 142 92 L150 89 Q140 83 143 72Z " +
            "M146 67 Q152 79 163 77 L165 70 Q155 73 148 61Z",
    )
    private val ear = shape("M49 57 Q46 41 49 28 Q51 24 69 41Z")
    private val innerEar = shape("M52 51 L52 33 Q57 36 63 42Z")
    private val head = shape(
        "M49 51 Q43 57 45 66 L42 68 L46 69 C50 90 100 90 109 69 L113 68 L110 65 Q112 57 106 51 " +
            "L92 40 Q76 35 63 40Z",
    )
    private val chin = shape("M46 66 Q61 70 68 62 Q77 53 86 62 Q93 70 109 66 C106 90 49 90 46 66")
    private val stripes = shape(
        "M64 40 Q68 51 71 50 L70 39Z M73 38 Q77 66 82 38Z M85 39 L84 50 Q87 51 91 40Z " +
            "M46 57 L55 60 L45 61Z M109 57 L100 60 L110 61Z",
    )
    private val face = shape("M58 59 Q63 65 68 59 M86 59 Q91 65 96 59 M71 69 Q74 72 77 68 Q80 72 83 69")
    private val nose = shape("M74 65 Q77 63 80 65 Q77 71 74 65")
    private val whiskers = shape("M55 68 L37 65 M56 71 L40 75 M99 68 L117 65 M98 71 L114 75")
    private val paw = shape("M0 0 C0 -12 20 -11 20 0 C20 7 0 7 0 0Z")

    fun paint(canvas: DrawScope, t: Float) = with(canvas) {
        val breeze = 5 * sin(4 * t) + 2 * sin(7 * t)
        drawPath(hill, grass)
        flower(39f, 93f, -22 + breeze, 1.1f)
        flower(166f, 81f, 6 + breeze, 1.4f)
        flower(181f, 90f, 26 + breeze, 1.1f)
        drawOval(Color(0x55334322), Offset(39f, 74f), Size(136f, 25f))

        val breath = sin(t * 3)
        scale(1f, 1f + breath * 0.035f, Offset(126f, 88f)) {
            drawPath(body, ginger)
            drawPath(bars, stripe)
            drawPath(sunlight, white, alpha = 0.4f)
            drawPath(body, ink, style = line)
        }
        rotate(3 * sin(2 * t), Offset(156f, 60f)) {
            drawPath(tail, ginger)
            drawPath(rings, stripe)
            drawOval(white, Offset(97f, 77f), Size(16f, 16f))
            drawPath(tail, ink, style = line)
        }
        foot(53f)
        foot(78f)
        translate(top = -breath) {
            drawEar()
            val twitch = ((sin(t * 2) - 0.8f) * 5).coerceAtLeast(0f)
            rotate(twitch * sin(t * 24) * 10, Offset(97f, 49f)) {
                scale(-1f, 1f, Offset(77.5f, 50f)) { drawEar() }
            }
            drawPath(head, ginger)
            drawPath(chin, white)
            drawPath(stripes, stripe)
            drawPath(head, ink, style = line)
            drawOval(pink, Offset(53f, 63f), Size(10f, 5f))
            drawOval(pink, Offset(91f, 63f), Size(10f, 5f))
            drawPath(face, ink, style = line)
            drawPath(nose, ink)
            drawPath(whiskers, ink, style = whisker)
        }
        drawPath(verge, shadow)
        drawPath(blades, light)
        leaves(70f, 112f, breeze, 0.74f)
        leaves(145f, 111f, breeze, 0.68f)
        flower(20f, 111f, -15 + breeze, 0.77f)
        flower(38f, 112f, 8 + breeze, 0.91f)
        flower(175f, 112f, -24 + breeze, 0.83f)
        leaves(188f, 107f, breeze, 1.25f)

        translate(32f, 29f) { drawPath(flash, Color.White, alpha = 0.6f + 0.4f * sin(3 * t)) }
        translate(155f, 31f) { drawPath(flash, Color.White, alpha = 0.6f - 0.4f * sin(4 * t)) }
        translate(141 + 21 * sin(t), 16 + 5 * sin(2 * t) + 2 * sin(7 * t)) {
            rotate(-18 + 16 * sin(3 * t), Offset.Zero) {
                val flap = 0.7f + 0.3f * sin(35 * t)
                scale(flap, 1f, Offset.Zero) { drawPath(wing, Color(0xFFE89028)) }
                scale(-flap, 1f, Offset.Zero) { drawPath(wing, Color(0xFFFFBD29)) }
                drawLine(ink, Offset(0f, -3f), Offset(0f, 2f), 1.5f, StrokeCap.Round)
            }
        }
    }

    private fun DrawScope.drawEar() {
        drawPath(ear, ginger)
        drawPath(innerEar, pink)
        drawPath(ear, ink, style = line)
    }

    private fun DrawScope.foot(x: Float) = translate(x, 85f) {
        drawPath(paw, white)
        drawPath(paw, ink, style = line)
        drawLine(ink, Offset(7f, 2f), Offset(7f, 4f), 1f)
        drawLine(ink, Offset(12f, 2f), Offset(12f, 4f), 1f)
    }

    private fun DrawScope.flower(x: Float, y: Float, angle: Float, size: Float) {
        withTransform({
            translate(x, y)
            rotate(angle, Offset.Zero)
            scale(size, size, Offset.Zero)
        }) {
            drawPath(sprig, green)
            drawPath(sprig, dark, style = whisker)
            translate(3f, -31f) {
                drawPath(blossom, Color(0xFFFFFDF2))
                drawCircle(Color(0xFFFFBE38), 2.8f, Offset.Zero)
            }
        }
    }

    private fun DrawScope.leaves(x: Float, y: Float, angle: Float, size: Float) {
        withTransform({
            translate(x, y)
            rotate(angle, Offset.Zero)
            scale(size, size, Offset.Zero)
        }) {
            rotate(-42f, Offset.Zero) { drawPath(leaf, green) }
            drawPath(leaf, dark)
            rotate(49f, Offset.Zero) { drawPath(leaf, light) }
        }
    }
}

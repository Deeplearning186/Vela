package app.vela.wallpaper.engine

import android.content.Context
import android.graphics.*
import android.os.SystemClock
import android.text.format.DateFormat
import androidx.core.content.res.ResourcesCompat
import app.vela.wallpaper.R
import app.vela.wallpaper.data.Look
import app.vela.wallpaper.data.PlaybackSettings
import app.vela.wallpaper.data.SceneEffect
import app.vela.wallpaper.data.SceneSettings
import java.util.Date
import kotlin.math.*
import kotlin.random.Random

internal const val OVERSCAN = 1.08f
private const val TOUCH_MS = 1100L

/** Shared by photo canvases, the editor and Media3. Positions are in units of 1/390 of the short edge. */
internal class SceneRenderer(context: Context, val motion: SceneMotion) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private val photo = Paint(Paint.FILTER_BITMAP_FLAG)
    private var lastLook = Look.ORIGINAL
    private var lastDim = 0
    private var previousTime = 0L
    private var driftSeconds = 0.0
    private val leaf = Path().apply {
        moveTo(-7f, 2f)
        cubicTo(-5f, -4f, 1f, -6f, 8f, -3f)
        cubicTo(5f, 3f, -1f, 5f, -7f, 2f)
    }
    private val petal = Path().apply {
        moveTo(-5f, 5f)
        cubicTo(-6f, -2f, -2f, -8f, 4f, -7f)
        lineTo(3f, -4f)
        lineTo(6f, -5f)
        cubicTo(8f, 1f, 2f, 6f, -5f, 5f)
    }
    private val glint = Path().apply {
        moveTo(-4f, 0f)
        quadTo(0f, -.4f, 0f, -6f)
        quadTo(.4f, 0f, 4f, 0f)
        quadTo(.4f, 0f, 0f, 6f)
        quadTo(0f, .4f, -4f, 0f)
    }
    private val cloud = Path().apply {
        moveTo(-84f, 14f)
        cubicTo(-74f, 2f, -65f, 6f, -55f, 4f)
        cubicTo(-52f, -11f, -40f, -16f, -27f, -12f)
        cubicTo(-15f, -45f, 20f, -46f, 30f, -18f)
        cubicTo(49f, -20f, 53f, -6f, 52f, 1f)
        cubicTo(69f, 1f, 78f, 7f, 85f, 14f)
        quadTo(16f, 22f, -84f, 14f)
    }
    private val cloudMist = LinearGradient(0f, -38f, 0f, 22f, 0xdfffffed.toInt(), 0x22ffeed5,
        Shader.TileMode.CLAMP)
    private val glow = RadialGradient(0f, 0f, 16f, 0xffffed76.toInt(), 0x00ffcb40, Shader.TileMode.CLAMP)
    private val sun = RadialGradient(0f, 0f, 500f, 0xffffe397.toInt(), 0x00ffd451, Shader.TileMode.CLAMP)
    private val ray = Path().apply {
        moveTo(-1f, 0f)
        lineTo(-36f, 500f)
        lineTo(36f, 500f)
        lineTo(1f, 0f)
        close()
    }
    private val greens = intArrayOf(0xffc6de69.toInt(), 0xff679348.toInt(), 0xffffc75c.toInt(), 0xff95bd51.toInt())
    private val pinks = intArrayOf(0xffffa6ba.toInt(), 0xffffe4d7.toInt(), 0xffffd3df.toInt(), 0xffffc3b7.toInt())
    private val clock by lazy { ClockFace(context.applicationContext) }

    private class Seed(random: Random) {
        val x = random.nextFloat()
        val y = random.nextFloat()
        val scale = .45f + random.nextFloat() * .85f
        val angle = random.nextFloat() * 6.283f
        val wind = random.nextFloat()
    }

    private val seeds = Random(86).let { rng -> Array(120) { Seed(rng) } }
    private val transition = Paint().apply { color = 0xff12261f.toInt() }
    private class Fade(val duration: Long, val incoming: Boolean, var start: Long)
    @Volatile private var fade: Fade? = null

    fun fadeIn(duration: Long) { fade = Fade(duration.coerceAtLeast(1L), true, 0L) }
    fun fadeOut(duration: Long) { fade = Fade(duration.coerceAtLeast(1L), false, SystemClock.uptimeMillis()) }

    fun active(scene: SceneSettings): Boolean {
        val end = fade
        if (end != null && (end.start == 0L || SystemClock.uptimeMillis() - end.start < end.duration)) return true
        if (!motion.playing) return false
        if (scene.clock || (scene.effect != SceneEffect.NONE && scene.intensity > 0)) return true
        return motion.tap?.let { motion.time() - it.time < TOUCH_MS } ?: false
    }

    fun draw(canvas: Canvas, settings: PlaybackSettings, bitmap: Bitmap? = null,
             width: Int = canvas.width, height: Int = canvas.height) {
        if (width <= 0 || height <= 0) return
        val scene = settings.scene
        if (bitmap != null) background(canvas, bitmap, settings, width, height)
        if (scene.enabled) {
            val scale = min(width, height) / 390f
            val w = width / scale
            val h = height / scale
            val time = motion.time()
            // Integrate speed so live slider changes do not jump to a different particle position.
            driftSeconds += (time - previousTime).coerceAtLeast(0) * .001 * scene.speed
            previousTime = time
            canvas.save()
            canvas.scale(scale, scale)
            atmosphere(canvas, scene, w, h, driftSeconds.toFloat(), time)
            motion.tap?.let { tap ->
                val phase = (time - tap.time) / TOUCH_MS.toFloat()
                if (phase in 0f..1f) touch(canvas, scene, tap.x * w, tap.y * h, phase)
            }
            if (scene.clock) clock.draw(canvas, w, h, time * .001f)
            canvas.restore()
        }
        fade?.let {
            val now = SystemClock.uptimeMillis()
            if (it.start == 0L) it.start = now
            val progress = ((now - it.start).toFloat() / it.duration).coerceIn(0f, 1f)
            val eased = progress * progress * (3f - 2f * progress)
            transition.alpha = ((if (it.incoming) 1f - eased else eased) * 255).roundToInt()
            if (transition.alpha != 0) canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), transition)
        }
    }

    private fun background(c: Canvas, bitmap: Bitmap, settings: PlaybackSettings, w: Int, h: Int) {
        if (lastLook != settings.look || lastDim != settings.dim) {
            lastDim = settings.dim
            lastLook = settings.look
            photo.colorFilter = if (lastLook == Look.ORIGINAL && lastDim == 0) null
                else ColorMatrixColorFilter(lastLook.colorMatrix(lastDim))
        }
        val sx = w.toFloat() / bitmap.width
        val sy = h.toFloat() / bitmap.height
        val zoom = if (settings.scene.parallax) OVERSCAN else 1f
        val scale = if (settings.fit) min(sx, sy) / zoom else max(sx, sy) * zoom
        if (settings.fit || bitmap.hasAlpha()) c.drawColor(Color.BLACK)
        c.save()
        c.translate((w - bitmap.width * scale) * .5f + motion.dx * w,
            (h - bitmap.height * scale) * .5f + motion.dy * h)
        c.scale(scale, scale)
        c.drawBitmap(bitmap, 0f, 0f, photo)
        c.restore()
    }

    private fun atmosphere(c: Canvas, scene: SceneSettings, w: Float, h: Float, t: Float, ms: Long) {
        if (scene.effect == SceneEffect.NONE || scene.intensity <= 0) return
        val strength = scene.intensity / 100f
        if (scene.effect == SceneEffect.SUNLIGHT) {
            c.save()
            c.translate(w * .85f, -30f)
            paint.shader = sun
            paint.alpha = (135f * strength).toInt()
            c.drawCircle(0f, 0f, 500f, paint)
            repeat(7) { i ->
                c.save()
                c.rotate(8f + 11f * i + 3f * sin(t * .35f + i))
                paint.alpha = (strength * (60f + 31f * sin(i * 12f + t * .5f))).toInt()
                c.drawPath(ray, paint)
                c.restore()
            }
            paint.shader = null
            c.restore()
        }
        val count = (strength * when (scene.effect) {
            SceneEffect.CLOUDS -> 8
            SceneEffect.RAIN -> 120
            SceneEffect.SNOW -> 90
            else -> 48
        }).roundToInt().coerceIn(1, seeds.size)
        val tap = motion.tap
        val reaction = if (scene.interactive && tap != null)
            sin(PI.toFloat() * ((ms - tap.time) / TOUCH_MS.toFloat()).coerceIn(0f, 1f)) else 0f

        for (i in 0 until count) {
            val p = seeds[i]
            val z = p.scale
            val sway = sin(t * (.6f + p.wind) + p.angle)
            var x = p.x * w - motion.dx * w * z
            var y = p.y * h - motion.dy * h * z
            when (scene.effect) {
                SceneEffect.CLOUDS -> {
                    x = (p.x * (w + 260f) + t * (4f + z * 5f)) % (w + 260f) - 130f
                    y = h * (.06f + p.y * .34f) + sway * 4f
                }
                SceneEffect.FIREFLIES, SceneEffect.SUNLIGHT -> {
                    x += sway * 19f + 18f * sin(.27f * t + p.angle)
                    y += 24f * cos(t * .57f + p.angle)
                }
                SceneEffect.RAIN -> {
                    y = (p.y * (h + 40) + t * (350 + z * 370)) % (h + 40) - 20f
                    x = (p.x * w + w - .19f * y % w) % w
                }
                else -> {
                    x += sway * 23f + 8f * sin(t * 1.7f + i)
                    y = (p.y * (h + 42) + t * (18 + z * 32)) % (h + 42) - 21f
                }
            }
            if (tap != null && reaction > 0f) {
                val dx = x - tap.x * w
                val dy = y - tap.y * h
                val distance = sqrt(dx * dx + dy * dy)
                val force = reaction * max(0f, 120f - distance) / (distance + 12f)
                x += dx * force
                y += dy * force
            }

            when (scene.effect) {
                SceneEffect.LEAVES, SceneEffect.BLOSSOMS -> {
                    val blossom = scene.effect == SceneEffect.BLOSSOMS
                    c.save()
                    c.translate(x, y)
                    c.rotate(75f * sway + p.angle * 52f)
                    c.scale(z, z * (.25f + .75f * abs(cos(t * 1.4f + p.angle))))
                    paint.color = (if (blossom) pinks else greens)[i % 4]
                    paint.alpha = (125 + 90 * z).toInt()
                    c.drawPath(if (blossom) petal else leaf, paint)
                    paint.color = 0x98fff7cf.toInt()
                    paint.strokeWidth = .8f
                    c.drawLine(-5f, 2f, 3f, -1f, paint)
                    c.restore()
                }
                SceneEffect.RAIN -> {
                    paint.color = Color.WHITE
                    paint.alpha = (z * 110).toInt()
                    paint.strokeWidth = .85f * z
                    c.drawLine(x, y, x + 3f * z, y - 16f * z, paint)
                }
                SceneEffect.SNOW -> {
                    paint.color = 0xcdfffef7.toInt()
                    c.drawCircle(x, y, z * 2.35f, paint)
                }
                SceneEffect.CLOUDS -> {
                    c.save()
                    c.translate(x, y)
                    c.scale(z, z)
                    paint.shader = cloudMist
                    paint.alpha = (strength * 165).toInt()
                    c.drawPath(cloud, paint)
                    paint.shader = null
                    c.restore()
                }
                SceneEffect.SUNLIGHT, SceneEffect.FIREFLIES -> {
                    val pulse = .56f + .44f * sin(p.angle + t * (.9f + p.wind))
                    c.save()
                    c.translate(x, y)
                    c.scale(z, z)
                    if (scene.effect == SceneEffect.FIREFLIES) {
                        paint.shader = glow
                        paint.alpha = (pulse * 162).toInt()
                        c.drawCircle(0f, 0f, 16f, paint)
                        paint.shader = null
                    }
                    paint.color = 0xfffffdcf.toInt()
                    paint.alpha = (pulse * 255).toInt()
                    c.drawCircle(0f, 0f, 1.7f, paint)
                    c.restore()
                }
                SceneEffect.NONE -> Unit
            }
        }
    }

    private fun touch(c: Canvas, scene: SceneSettings, x: Float, y: Float, progress: Float) {
        val remaining = 1f - progress
        if (scene.ripple) {
            paint.style = Paint.Style.STROKE
            paint.color = Color.WHITE
            paint.strokeWidth = .8f + remaining * 1.8f
            paint.alpha = (190 * remaining).toInt()
            val radius = 108f * (1f - remaining * remaining)
            c.drawCircle(x, y, radius, paint)
            paint.alpha /= 2
            c.drawCircle(x, y, radius * .7f, paint)
            paint.style = Paint.Style.FILL
        }
        if (scene.interactive) repeat(15) { i ->
            val p = seeds[i]
            val distance = 14f + p.scale * 86f * (1f - remaining * remaining)
            c.save()
            c.translate(x + distance * sin(p.angle), y + distance * cos(p.angle) + 66f * progress * progress)
            c.scale(p.scale * remaining, p.scale * remaining)
            paint.color = if (i % 2 == 0) 0xffffd672.toInt() else Color.WHITE
            paint.alpha = (255 * remaining).toInt()
            c.drawPath(glint, paint)
            c.restore()
        }
    }

    private class ClockFace(private val context: Context) {
        private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xfffffced.toInt()
            typeface = ResourcesCompat.getFont(context, R.font.fraunces)
            setFontVariationSettings("'wght' 650")
            textAlign = Paint.Align.CENTER
            textSize = 68f
            setShadowLayer(6f, 0f, 2f, 0xce0f2014.toInt())
        }
        private var minute = -1L
        private var label = ""
        fun draw(canvas: Canvas, width: Float, height: Float, t: Float) {
            val now = System.currentTimeMillis()
            if (now / 60_000 != minute) {
                minute = now / 60_000
                label = DateFormat.getTimeFormat(context).format(Date(now))
                text.textSize = 68f
                text.textSize *= min(1f, width * .8f / text.measureText(label))
            }
            canvas.drawText(label, width * .5f, height * .25f + 2.5f * sin(t * .85f), text)
        }
    }
}

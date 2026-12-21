package app.vela.wallpaper.data

import kotlin.math.pow

const val MAX_DIM = 70

/** Three RGB channel mixes per look. Keeping black at zero also keeps Fit bars black. */
enum class Look(val title: String, private val rgb: FloatArray) {
    ORIGINAL("Original", floatArrayOf(
        1f, 0f, 0f,
        0f, 1f, 0f,
        0f, 0f, 1f,
    )),
    DUSK("Dusk", floatArrayOf(
        1.02f, 0.00f, 0.14f,
        0.04f, 0.68f, 0.04f,
        0.12f, 0.03f, 0.76f,
    )),
    LAGOON("Lagoon", floatArrayOf(
        0.33f, 0.20f, 0.07f,
        0.08f, 0.59f, 0.48f,
        0.08f, 0.25f, 0.66f,
    )),
    EMBER("Ember", floatArrayOf(
        0.95f, 0.05f, 0.26f,
        0.22f, 0.60f, 0.09f,
        0.15f, 0.17f, 0.22f,
    )),
    NOIR("Noir", floatArrayOf(
        0.2126f, 0.7152f, 0.0722f,
        0.2126f, 0.7152f, 0.0722f,
        0.2126f, 0.7152f, 0.0722f,
    ));

    /** Android ColorMatrix uses a row-major 4 × 5 layout with an unchanged alpha channel. */
    fun colorMatrix(dim: Int = 0): FloatArray {
        val gain = 1f - dim.coerceIn(0, MAX_DIM) / 100f
        val result = FloatArray(20)
        for (row in 0..2) {
            for (col in 0..2) result[row * 5 + col] = rgb[row * 3 + col] * gain
        }
        result[18] = 1f
        return result
    }

    /** Media3 1.8 uses encoded SDR by default and expects a column-major 4 × 4 matrix. */
    internal fun glMatrix(dim: Int, hdr: Boolean): FloatArray {
        val source = colorMatrix(dim)
        val result = FloatArray(16)
        for (row in 0..2) {
            val i = row * 5
            // HDR output is linear. Approximate the preview's brightness by raising
            // each channel's total gain to gamma 2.2 while preserving its mix.
            val scale = if (hdr) (source[i] + source[i + 1] + source[i + 2]).pow(1.2f) else 1f
            for (col in 0..2) result[col * 4 + row] = source[i + col] * scale
        }
        result[15] = 1f
        return result
    }
}

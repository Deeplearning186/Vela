package app.vela.wallpaper.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class LookTest {
    @Test fun originalOnlyDimsRgbAndLimitsDarkness() {
        assertArrayEquals(
            floatArrayOf(
                1f, 0f, 0f, 0f, 0f,
                0f, 1f, 0f, 0f, 0f,
                0f, 0f, 1f, 0f, 0f,
                0f, 0f, 0f, 1f, 0f,
            ),
            Look.ORIGINAL.colorMatrix(-10), 0f,
        )
        assertEquals(0.30f, Look.ORIGINAL.colorMatrix(100)[0], 0.0001f)
        assertEquals(1f, Look.ORIGINAL.colorMatrix(100)[18], 0f)
        assertEquals(0.2176f, Look.ORIGINAL.glMatrix(50, hdr = true)[0], 0.0001f)
    }

    @Test fun wallpaperMatchesPreviewAcrossPresetsAndDimmingLevels() {
        for (look in Look.entries) {
            for (dim in listOf(0, 35, MAX_DIM)) {
                val preview = look.colorMatrix(dim)
                val gl = look.glMatrix(dim, hdr = false)
                for (row in 0..3) {
                    for (col in 0..3) assertEquals(preview[row * 5 + col], gl[col * 4 + row], 0f)
                    assertEquals(0f, preview[row * 5 + 4], 0f)
                }
            }
        }
    }
}

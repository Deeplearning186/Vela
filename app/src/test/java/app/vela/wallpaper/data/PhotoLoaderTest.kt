package app.vela.wallpaper.data

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class PhotoLoaderTest {
    @Test fun largeDecodesAreBoundedBeforeAllocationAndRetryAtHalfResolution() {
        val samples = mutableListOf<Int>()
        val result = decodeSampledPhoto(8000, 6000, 4096) { sample ->
            samples += sample
            if (samples.size == 1) throw OutOfMemoryError()
            sample
        }
        assertEquals(listOf(4, 8), samples)
        assertEquals(8, result)
    }

    @Test fun memoryPressureRetriesOnlyOnceAndMissingFilesSkipThatRetry() {
        var attempts = 0
        assertThrows(IOException::class.java) {
            decodeSampledPhoto(1080, 1920, 2048) {
                attempts++
                throw OutOfMemoryError()
            }
        }
        assertEquals(2, attempts)
        attempts = 0
        assertThrows(IOException::class.java) {
            decodeSampledPhoto(1080, 1920, 2048) {
                attempts++
                throw IOException()
            }
        }
        assertEquals(1, attempts)
    }
}

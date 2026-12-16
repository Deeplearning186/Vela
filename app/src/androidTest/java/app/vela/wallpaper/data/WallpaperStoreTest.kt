package app.vela.wallpaper.data

import android.content.Context
import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WallpaperStoreTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext
    private val isolated = object : ContextWrapper(app) {
        override fun getApplicationContext(): Context = this
        override fun getSharedPreferences(name: String, mode: Int) = app.getSharedPreferences("test-store", mode)
    }
    private val store = WallpaperStore(isolated)
    private val custom = Selection(Clip("content://docs/1", "Lake", 3840, 2160, 5_000),
        PlaybackSettings(speed = 0.75f, fit = true)).withLoop(1500, 4000)

    @After fun cleanup() {
        app.deleteSharedPreferences("test-store")
    }

    @Test fun editingAndCancellingKeepTheAppliedVideo() {
        val active = store.current(false)
        store.edit(custom)
        store.stage(custom)
        assertEquals(custom, store.current(true))
        assertEquals(active, store.current(false))
        assertFalse(store.remove(custom.clip))
        store.cancelPreview()
        assertEquals(active, store.current(true))
        assertEquals(custom, WallpaperStore(isolated).draft())
        assertTrue(store.remove(custom.clip))
        assertEquals(active, store.draft())
    }

    @Test fun acceptedVideoPersistsAndSaverIsGlobal() {
        store.edit(custom)
        store.stage(custom)
        store.acceptPreview()
        store.acceptPreview()
        assertEquals(custom, WallpaperStore(isolated).current(false))
        assertFalse(store.remove(custom.clip))
        store.pauseOnSaver = false
        assertFalse(store.current(false).settings.pauseOnSaver)
        assertFalse(store.library().first().settings.pauseOnSaver)
    }
}

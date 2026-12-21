package app.vela.wallpaper.data

import android.content.Context
import android.content.ContextWrapper
import android.media.MediaMetadataRetriever
import android.net.Uri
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
        PlaybackSettings(speed = 0.75f, fit = true, look = Look.LAGOON, dim = 35)).withLoop(1500, 4000)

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
        assertEquals(custom, WallpaperStore(isolated).library().first())
        assertTrue(store.remove(custom.clip))
        assertEquals(active, store.draft())
    }

    @Test fun legacyOrUnknownLooksKeepTheSavedClipAndUseSafeDefaults() {
        val prefs = isolated.getSharedPreferences("vela", Context.MODE_PRIVATE)
        val legacy = """{"uri":"content://docs/1","title":"Lake","width":3840,"height":2160,"duration":5000}"""
        prefs.edit().putString("draft", legacy).apply()
        assertEquals(Selection(custom.clip), store.draft())
        val unknown = org.json.JSONObject(legacy).put("look", "unknown").put("dim", 200)
        prefs.edit().putString("draft", unknown.toString()).apply()
        assertEquals(Selection(custom.clip, PlaybackSettings(dim = MAX_DIM)), store.draft())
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

    @Test fun scenesKeepTheirOrderAndEditsWhenSwitchingClips() {
        val scenes = store.library()
        assertEquals(listOf("Meadow", "Moonrise", "Aurora", "Solstice"), scenes.map { it.clip.title })
        val edit = scenes[1].copy(settings = PlaybackSettings(look = Look.EMBER, dim = 15))
        store.edit(edit)
        store.edit(custom)
        store.edit(scenes.last())
        val reopened = WallpaperStore(isolated)
        assertEquals(listOf(custom, scenes.first(), edit, scenes[2], scenes.last()), reopened.library())
        assertEquals(scenes.last(), reopened.draft())
        scenes.forEach { assertFalse(reopened.remove(it.clip, protectApplied = false)) }
    }

    @Test fun addingMeadowPreservesThePreviousWallpaperAndDraft() {
        val moonrise = store.library().single { it.clip.title == "Moonrise" }
        val active = moonrise.withLoop(1_000, 9_000)
        val draft = active.copy(settings = active.settings.copy(dim = 25))
        store.stage(active)
        store.acceptPreview()
        store.edit(draft)
        val prefs = isolated.getSharedPreferences("vela", Context.MODE_PRIVATE)
        val oldLibrary = org.json.JSONArray(prefs.getString("library", null))
        oldLibrary.remove(0) // Simulate the pre-Meadow library.
        prefs.edit().putString("library", oldLibrary.toString()).apply()
        val reopened = WallpaperStore(isolated)
        assertEquals(active, reopened.current(false))
        assertEquals(draft, reopened.draft())
        assertEquals(draft, reopened.library()[1])
        assertEquals("Meadow", reopened.library().first().clip.title)
    }

    @Test fun builtInVideosMatchTheLibraryMetadata() {
        for ((clip) in store.library()) {
            val video = MediaMetadataRetriever()
            try {
                video.setDataSource(app, Uri.parse(clip.uri))
                assertEquals(clip.width.toString(), video.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH))
                assertEquals(clip.height.toString(), video.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT))
                assertEquals(clip.durationMs.toString(), video.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION))
            } finally {
                video.release()
            }
        }
    }

    @Test fun favoritesSurviveEditingAndAreClearedOnRemoval() {
        store.edit(custom)
        store.favorites = setOf(custom.clip.uri, store.demo().uri)
        store.edit(custom.withLoop(0, 1_500))
        assertEquals(store.favorites, WallpaperStore(isolated).favorites)
        assertTrue(store.remove(custom.clip))
        assertEquals(setOf(store.demo().uri), WallpaperStore(isolated).favorites)
    }

    @Test fun deletingAnImportRestoresTheSavedSceneWithoutApplyingItsEdits() {
        val original = store.current(false)
        val edited = original.copy(settings = PlaybackSettings(dim = 18))
        store.edit(edited)
        store.edit(custom)
        assertTrue(store.remove(custom.clip))
        assertEquals(edited, store.draft())
        assertEquals(original, store.current(false))
    }
}

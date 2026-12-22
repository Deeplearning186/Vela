package app.vela.wallpaper.data

import android.content.Context
import android.content.ContextWrapper
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.json.JSONObject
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
    private val store by lazy { WallpaperStore(isolated) }
    private val custom = Selection(Clip("content://docs/1", "Lake", 3840, 2160, 5_000),
        PlaybackSettings(speed = 0.75f, fit = true, look = Look.LAGOON, dim = 35)).withLoop(1500, 4000)

    @After fun cleanup() {
        // Wait for queued apply() writes before deleting the file, including the migration flag.
        assertTrue(app.getSharedPreferences("test-store", Context.MODE_PRIVATE).edit().clear().commit())
        app.deleteSharedPreferences("test-store")
    }

    @Test fun editingAndCancellingKeepTheAppliedVideo() {
        val active = store.current(false)
        store.edit(custom)
        store.stage(custom)
        assertTrue(store.hasPendingPreview())
        assertEquals(custom, store.current(true))
        assertEquals(active, store.current(false))
        assertFalse(store.remove(custom.clip))
        store.cancelPreview()
        assertFalse(store.hasPendingPreview())
        assertEquals(active, store.current(true))
        assertEquals(custom, WallpaperStore(isolated).draft())
        assertEquals(custom, WallpaperStore(isolated).library().first())
        assertTrue(store.remove(custom.clip))
        assertEquals(active, store.draft())
    }

    @Test fun bufferedImportsPreservePickerOrderAndOnlySelectTheFirstItem() {
        store.edit(custom)
        store.stage(custom)
        store.acceptPreview()
        val original = store.library()
        val photos = List(29) { i ->
            Selection(Clip("content://photos/$i", "Photo $i", 800, 1600, 12_000, photo = true,
                fingerprint = "photo-$i", bytes = 2500L), PlaybackSettings(scene = SceneSettings(SceneEffect.LEAVES)))
        }
        store.addImports(photos.take(24), 0)
        assertEquals(photos.first(), store.draft())
        store.addImports(photos.drop(24) + photos.first() + custom, 24)
        val reopened = WallpaperStore(isolated)
        assertEquals(photos + original, reopened.library())
        assertEquals(photos.first(), reopened.draft())
        assertEquals(custom, reopened.current(false))
    }

    @Test fun legacyOrUnknownLooksKeepTheSavedClipAndUseSafeDefaults() {
        val prefs = isolated.getSharedPreferences("vela", Context.MODE_PRIVATE)
        val legacy = """{"uri":"content://docs/1","title":"Lake","width":3840,"height":2160,"duration":5000}"""
        prefs.edit().putString("draft", legacy).apply()
        assertEquals(Selection(custom.clip), store.draft())
        val unknown = JSONObject(legacy).put("look", "unknown").put("dim", 200)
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

    @Test fun reapplyingTheSameClipSignalsRetryOnceAndCancelDoesNot() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            store.edit(custom)
            var retries = 0
            var changes = 0
            val stop = store.observe(onApplied = { retries++ }) { changes++ }
            try {
                store.stage(custom)
                store.acceptPreview()
                assertFalse(store.hasPendingPreview())
                store.stage(custom)
                store.acceptPreview()
                store.acceptPreview()
                store.stage(custom)
                store.cancelPreview()
                assertEquals(2, retries)
                val before = changes
                store.motion = false
                assertEquals(before + 1, changes)
                assertEquals(2, retries)
            } finally {
                stop()
            }
        }
    }

    @Test fun deletingTheAppliedClipRequiresAnExistingReplacementAndRespectsPendingMedia() {
        val other = custom.copy(clip = custom.clip.copy(uri = "content://docs/2", title = "Stream"))
        store.edit(custom)
        store.stage(custom)
        store.acceptPreview()
        assertFalse(store.remove(custom.clip, replacement = custom))
        assertFalse(store.remove(custom.clip, replacement = other))
        store.edit(other)
        store.edit(custom)
        store.stage(custom)
        assertFalse(store.remove(custom.clip, replacement = other))
        store.cancelPreview()
        assertEquals(custom, store.current(false))
        assertTrue(store.remove(custom.clip, replacement = other))
        val reopened = WallpaperStore(isolated)
        assertEquals(other, reopened.current(false))
        assertEquals(other, reopened.draft())
        assertEquals(listOf(other, Selection(store.demo())), reopened.library())
    }

    @Test fun motionPreferenceIsIndependentOfPlayback() {
        val before = store.current(false)
        assertTrue(store.motion)
        store.motion = false
        val reopened = WallpaperStore(isolated)
        assertFalse(reopened.motion)
        assertTrue(reopened.autoplay)
        assertEquals(before, reopened.current(false))
    }

    @Test fun meadowIsTheOnlyBundledSceneAndKeepsItsEdits() {
        val meadow = store.library().single()
        assertEquals("Meadow", meadow.clip.title)
        val edit = meadow.copy(settings = PlaybackSettings(look = Look.EMBER, dim = 15))
        store.edit(edit)
        store.edit(custom)
        val reopened = WallpaperStore(isolated)
        assertEquals(listOf(custom, edit), reopened.library())
        assertEquals(custom, reopened.draft())
        assertFalse(reopened.remove(meadow.clip, protectApplied = false))
    }

    private fun savedClip(title: String, uri: String = "android.resource://${app.packageName}/raw/${title.lowercase()}") =
        JSONObject().put("uri", uri).put("title", title)
            .put("width", 1080).put("height", 1920).put("duration", 8_000)

    @Test fun upgradeRetiresBundledScenesButKeepsMatchingImportsAndMeadowEdits() {
        val names = listOf("Moonrise", "Aurora", "Solstice")
        val retired = names.map { savedClip(it) }
        val imports = names.map { savedClip(it, "content://docs/${it.lowercase()}").put("dim", 30) }
        val meadow = savedClip("Meadow").put("look", "EMBER").put("start", 1000).put("end", 4000)
        val oldLibrary = imports + retired + meadow
        val prefs = isolated.getSharedPreferences("vela", Context.MODE_PRIVATE)
        prefs.edit()
            .putString("library", JSONArray(oldLibrary).toString())
            .putStringSet("favorites", oldLibrary.map { it.getString("uri") }.toSet())
            .putString("active", retired[0].toString())
            .putString("draft", retired[1].toString())
            .putString("pending", retired[2].toString())
            .apply()

        val edited = Selection(store.demo(), PlaybackSettings(look = Look.EMBER)).withLoop(1000, 4000)
        val expected = imports.map {
            Selection(Clip(it.getString("uri"), it.getString("title"), 1080, 1920, 8_000), PlaybackSettings(dim = 30))
        } + edited
        assertEquals(expected, store.library())
        assertEquals(expected.map { it.clip.uri }.toSet(), store.favorites)
        assertEquals(edited, store.draft())
        assertEquals(Selection(store.demo()), store.current(false))
        assertFalse(prefs.contains("pending"))
        assertEquals(expected.size, JSONArray(prefs.getString("library", null)).length())
        store.acceptPreview()
        val reopened = WallpaperStore(isolated)
        assertEquals(Selection(store.demo()), reopened.current(true))
        assertEquals(expected, reopened.library())
        assertEquals(edited, reopened.draft())
    }

    @Test fun upgradeFromBeforeMeadowKeepsActiveAndPendingImportsWhenDraftIsRetired() {
        val active = savedClip("Aurora", "content://docs/aurora").put("speed", 0.75)
        val pending = savedClip("Solstice", "file:///clips/solstice.mp4").put("dim", 20)
        val retired = savedClip("Moonrise")
        isolated.getSharedPreferences("vela", Context.MODE_PRIVATE).edit()
            .putString("library", JSONArray(listOf(active, pending, retired)).toString())
            .putString("active", active.toString())
            .putString("pending", pending.toString())
            .putString("draft", retired.toString())
            .apply()

        val library = store.library()
        assertEquals(3, library.size)
        assertEquals(Selection(store.demo()), store.draft())
        assertEquals(library[0], store.current(false))
        assertEquals(library[1], store.current(true))
        store.acceptPreview()
        assertEquals(library[1], store.current(false))
    }

    @Test fun upgradeKeepsAnImportedDraftAndClearsIncompleteRetiredSelections() {
        val draft = savedClip("Moonrise", "content://docs/moonrise").put("dim", 25)
        val retired = savedClip("Moonrise").apply { remove("duration") }
        val prefs = isolated.getSharedPreferences("vela", Context.MODE_PRIVATE)
        prefs.edit()
            .putString("library", JSONArray(listOf(draft, retired)).toString())
            .putString("active", retired.toString())
            .putString("pending", retired.toString())
            .putString("draft", draft.toString())
            .apply()

        assertEquals("content://docs/moonrise", store.draft().clip.uri)
        assertEquals(25, store.draft().settings.dim)
        assertFalse(prefs.contains("active"))
        assertFalse(prefs.contains("pending"))
        assertEquals(Selection(store.demo()), store.current(false))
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

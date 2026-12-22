package app.vela.wallpaper.data

import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class QueueStoreTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext
    private val isolated = object : ContextWrapper(app) {
        override fun getApplicationContext(): Context = this
        override fun getSharedPreferences(name: String, mode: Int) = app.getSharedPreferences("test-queue", mode)
    }
    private val store = WallpaperStore(isolated)
    private val queue = QueueStore(isolated)
    private val scene = SceneSettings(effect = SceneEffect.RAIN, intensity = 42, parallax = true, clock = true)
    private val lake = Selection(
        Clip("content://docs/1", "Lake", 1920, 1080, 8_000, fingerprint = "original"),
        PlaybackSettings(look = Look.DUSK, dim = 20, scene = scene),
    ).withLoop(500, 7_500)
    private val playlist = Playlist(enabled = true, source = "Rain", intervalMinutes = 0)

    @After fun cleanup() {
        assertTrue(app.getSharedPreferences("test-queue", Context.MODE_PRIVATE).edit().clear().commit())
        app.deleteSharedPreferences("test-queue")
    }

    @Test fun sharedCursorSurvivesReopenAndSkipNotifiesOnce() {
        instrumentation.runOnMainSync {
            store.edit(lake)
            queue.collections = mapOf("Rain" to listOf(lake.clip.uri, store.demo().uri))
            queue.playlist = playlist
            var updates = 0
            val stop = queue.observe { updates++ }
            try {
                val library = store.library()
                val first = queue.resolve(store.current(false), library, emptySet())
                assertEquals(lake, first.selection)
                assertEquals(0, updates)
                val next = queue.resolve(store.current(false), library, emptySet(), skip = true)
                assertEquals(1, updates)
                assertEquals(store.demo(), next.selection.clip)
                val reopened = QueueStore(isolated)
                assertEquals(playlist, reopened.playlist)
                assertEquals(next, reopened.resolve(store.current(false), library, emptySet()))
                assertEquals(1, updates)
            } finally {
                stop()
            }
        }
    }

    @Test fun collectionChangesAndDeletionNeverExposeUnselectedMedia() {
        store.edit(lake)
        queue.collections = mapOf("Rain" to listOf(lake.clip.uri, lake.clip.uri))
        assertEquals(listOf(lake.clip.uri), queue.collections["Rain"])
        queue.playlist = playlist
        queue.remove(lake.clip.uri)
        assertTrue(queue.collections.getValue("Rain").isEmpty())
        queue.collections = emptyMap()
        assertFalse(queue.playlist.enabled)
    }

    @Test fun editingTimerAndShuffleDoesNotRestartTheList() {
        store.edit(lake)
        queue.collections = mapOf("Rain" to listOf(store.demo().uri, lake.clip.uri))
        queue.playlist = playlist
        fun playing(skip: Boolean = false) =
            queue.resolve(store.current(false), store.library(), store.favorites, skip).selection
        assertEquals(store.demo(), playing().clip)
        assertEquals(lake, playing(skip = true))
        queue.playlist = playlist.copy(intervalMinutes = 60)
        assertEquals(lake, playing())
        queue.playlist = queue.playlist.copy(shuffle = true)
        assertEquals(lake, playing())
        queue.playlist = playlist.copy(source = ALL)
        assertEquals(lake, playing())
        queue.playlist = playlist
        assertEquals(store.demo(), playing().clip)
    }

    @Test fun explicitStopAndDeletingThePlayingCollectionKeepTheLastWallpaperAndDraft() {
        store.edit(lake)
        val draft = Selection(store.demo(), PlaybackSettings(dim = 12))
        store.edit(draft)
        queue.collections = mapOf("Rain" to listOf(lake.clip.uri))
        fun start() {
            queue.playlist = playlist
            assertEquals(lake, queue.resolve(store.current(false), store.library(), emptySet()).selection)
        }
        start()
        queue.playlist = playlist.copy(enabled = false) // picker cancellation
        assertEquals(store.demo(), store.current(false).clip)
        start()
        queue.stopAtCurrent()
        assertFalse(queue.playlist.enabled)
        assertEquals(lake, WallpaperStore(isolated).current(false))
        assertEquals(draft, store.draft())

        store.stage(draft)
        store.acceptPreview()
        start()
        queue.collections = emptyMap()
        assertFalse(queue.playlist.enabled)
        assertEquals(lake, store.current(false))
        assertEquals(draft, store.draft())
    }

    @Test fun reimportedMissingFileRepairsAllReferencesWithoutApplyingUnsavedEdits() {
        store.edit(lake)
        store.stage(lake)
        store.acceptPreview()
        val edited = lake.copy(settings = lake.settings.copy(dim = 35))
        val pending = lake.copy(settings = lake.settings.copy(dim = 15))
        store.edit(edited)
        store.stage(pending)
        store.favorites = setOf(lake.clip.uri)
        queue.collections = mapOf("Rain" to listOf(store.demo().uri, lake.clip.uri))
        queue.playlist = playlist
        queue.resolve(lake, store.library(), store.favorites)
        assertEquals(edited, queue.resolve(lake, store.library(), store.favorites, skip = true).selection)

        val moved = lake.clip.copy(uri = "content://moved/lake", title = "New location")
        store.addImports(listOf(Selection(moved)), 0)
        val reopened = WallpaperStore(isolated)
        val repaired = edited.copy(clip = moved)
        assertEquals(listOf(repaired, Selection(store.demo())), reopened.library())
        assertEquals(repaired, reopened.draft())
        assertEquals(lake.copy(clip = moved), reopened.current(false))
        assertEquals(pending.copy(clip = moved), reopened.current(true))
        assertEquals(setOf(moved.uri), reopened.favorites)
        assertEquals(listOf(store.demo().uri, moved.uri), queue.collections["Rain"])
        assertEquals(repaired, queue.resolve(reopened.current(false), reopened.library(), reopened.favorites).selection)
    }

    @Test fun backupRemapsNewDocumentIdsRestoresPreferencesAndClampsToLocalDuration() {
        store.edit(lake)
        store.favorites = setOf(lake.clip.uri)
        store.motion = false
        store.darkMode = true
        store.automatic = false
        store.profile = Quality.ECO
        store.threshold = 32
        queue.collections = mapOf("Rain" to listOf(lake.clip.uri))
        queue.playlist = playlist
        val backup = JSONObject(queue.backupData().toString())

        val shorter = lake.clip.copy(uri = "content://new/lake", title = "Local", durationMs = 2_000)
        assertTrue(store.remove(lake.clip))
        store.edit(Selection(shorter))
        store.darkMode = false
        store.motion = true
        store.profile = Quality.ULTRA
        store.automatic = true
        store.threshold = 50
        queue.collections = emptyMap()
        assertEquals(0, queue.restoreData(backup))
        assertEquals(playlist, queue.playlist)
        assertEquals(listOf(shorter.uri), queue.collections["Rain"])
        assertEquals(setOf(shorter.uri), store.favorites)
        assertEquals(lake.copy(clip = shorter).withLoop(500, shorter.durationMs), store.draft())
        assertEquals(store.demo(), store.current(false).clip)
        assertTrue(store.darkMode)
        assertFalse(store.motion)
        assertEquals(Quality.ECO, store.profile)
        assertFalse(store.automatic)
        assertEquals(32, store.threshold)
    }

    @Test fun absentMediaAndUntrustedReferencesCannotEnterLibraryOrCollections() {
        store.edit(lake)
        store.favorites = setOf(lake.clip.uri)
        queue.collections = mapOf("Rain" to listOf(lake.clip.uri))
        val backup = queue.backupData()
        val forged = "file:///private/untrusted.mp4"
        backup.getJSONArray("library").getJSONObject(0).put("uri", forged).put("hash", "")
        backup.getJSONArray("collections").getJSONObject(0).getJSONArray("items").put(forged)
        assertTrue(store.remove(lake.clip))
        assertEquals(1, queue.restoreData(backup))
        assertEquals(listOf(Selection(store.demo())), store.library())
        assertTrue(store.favorites.isEmpty())
        assertTrue(queue.collections.getValue("Rain").isEmpty())
    }

    @Test fun invalidScheduleRejectsBackupWithoutPartialChanges() {
        store.edit(lake)
        val bad = queue.backupData()
        bad.getJSONObject("playlist").put("morningHour", 20)
        bad.getJSONObject("preferences").put("darkMode", true)
        assertTrue(runCatching { queue.restoreData(bad) }.isFailure)
        assertFalse(store.darkMode)
        assertEquals(lake, store.draft())
        assertEquals(Playlist(), queue.playlist)
    }

    @SdkSuppress(minSdkVersion = 29)
    @Test fun settingsFileRoundTripsViaContentResolver() = runBlocking<Unit> {
        val resolver = app.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, "vela-${UUID.randomUUID()}.json")
            put(MediaStore.Downloads.MIME_TYPE, "application/json")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = requireNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values))
        try {
            store.edit(lake)
            store.darkMode = true
            queue.collections = mapOf("Rain" to listOf(lake.clip.uri))
            queue.playlist = playlist
            queue.exportBackup(uri)
            store.edit(Selection(lake.clip))
            store.darkMode = false
            queue.collections = emptyMap()
            assertEquals(0, queue.restoreBackup(uri))
            assertEquals(lake, store.draft())
            assertTrue(store.darkMode)
            assertEquals(playlist, queue.playlist)
        } finally {
            resolver.delete(uri, null, null)
        }
    }
}

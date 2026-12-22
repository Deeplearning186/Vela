package app.vela.wallpaper.ui

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.vela.wallpaper.EditorModel
import app.vela.wallpaper.data.Clip
import app.vela.wallpaper.data.FAVORITES
import app.vela.wallpaper.data.Playlist
import app.vela.wallpaper.data.Selection
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EditorModelTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext
    private val prefs = "test-editor-${UUID.randomUUID()}"
    private val isolated = object : ContextWrapper(app) {
        override fun getApplicationContext(): Context = this
        override fun getSharedPreferences(name: String, mode: Int) = app.getSharedPreferences(prefs, mode)
    }
    private val application = object : Application() {
        init { attachBaseContext(isolated) }
    }
    private val item = Selection(Clip("content://test-editor/video", "River", 1080, 1920, 8_000))

    @After fun cleanup() {
        assertTrue(app.getSharedPreferences(prefs, Context.MODE_PRIVATE).edit().clear().commit())
        app.deleteSharedPreferences(prefs)
    }

    @Test fun lateWallpaperInfoCommitsChosenClipAfterCanceledResult() = runBlocking(Dispatchers.Main) {
        val editor = EditorModel(application)
        editor.select(item)
        editor.stagePreview()
        var checks = 0
        editor.finishPicker(confirmed = false) { ++checks == 2 }.join()
        assertTrue(editor.active)
        assertFalse(editor.store.hasPendingPreview())
        assertEquals(item, EditorModel(application).applied)
    }

    @Test fun canceledPickerPreservesPreviousWallpaperAndNewDraft() = runBlocking(Dispatchers.Main) {
        val editor = EditorModel(application)
        val original = editor.applied
        editor.select(item)
        editor.stagePreview()
        editor.finishPicker(confirmed = false) { false }.join()
        assertFalse(editor.active)
        assertFalse(editor.store.hasPendingPreview())
        assertEquals(original, editor.store.current(false))
        assertEquals(item, editor.store.draft())
    }

    @Test fun serviceCommitKeepsPlaylistAndUsesItsItemInsteadOfUnrelatedDraft() = runBlocking(Dispatchers.Main) {
        val editor = EditorModel(application)
        val meadow = editor.selection
        editor.select(item)
        editor.toggleFavorite(item.clip)
        editor.select(meadow)
        editor.savePlaylist(Playlist(enabled = true, source = FAVORITES))
        editor.stagePreview()
        assertEquals(item, editor.store.current(true))
        editor.store.acceptPreview()
        editor.finishPicker(confirmed = false) { false }.join()
        assertTrue(editor.playlist.enabled)
        assertEquals(item, editor.applied)
        editor.toggleFavorite(item.clip)
        editor.nextInPlaylist()
        assertEquals(meadow, editor.selection)
    }

    @Test fun reselectingActiveClipRestartsPreviewAndReappliesIt() = runBlocking(Dispatchers.Main) {
        val editor = EditorModel(application)
        editor.select(item)
        editor.stagePreview()
        editor.accept()
        val reopened = EditorModel(application)
        val generation = reopened.previewGeneration
        reopened.select(reopened.library.first { it.clip == item.clip })
        assertTrue(reopened.previewGeneration > generation)
        reopened.stagePreview()
        reopened.accept()
        assertEquals(item, reopened.applied)
        assertEquals(item, reopened.selection)
    }
}

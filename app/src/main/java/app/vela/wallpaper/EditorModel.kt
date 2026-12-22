package app.vela.wallpaper

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.vela.wallpaper.data.*
import kotlinx.coroutines.CancellationException
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class EditTool { EFFECTS, TRIM, FRAME, SPEED, LOOKS, DIM }

class EditorModel(app: Application) : AndroidViewModel(app) {
    val store = WallpaperStore(app)
    val importer = VideoImporter(app)
    val queue = QueueStore(app)
    var playlist by mutableStateOf(queue.playlist)
        private set
    var collections by mutableStateOf(queue.collections)
        private set
    var darkMode by mutableStateOf(store.darkMode)
        private set
    var profile by mutableStateOf(store.profile)
        private set
    var automatic by mutableStateOf(store.automatic)
        private set
    var threshold by mutableIntStateOf(store.threshold)
        private set
    var progress by mutableStateOf("")
        private set
    var selection by mutableStateOf(store.draft())
        private set
    var previewGeneration by mutableIntStateOf(0)
        private set
    var library by mutableStateOf(store.library())
        private set
    var favorites by mutableStateOf(store.favorites)
        private set
    var tool by mutableStateOf<EditTool?>(null)
        private set
    var adjustment by mutableStateOf<Selection?>(null)
        private set
    var previous by mutableStateOf<Selection?>(null)
        private set
    var active by mutableStateOf(false)
    var lockOnly by mutableStateOf(false)
    var checkingPicker by mutableStateOf(false)
        private set
    var applied by mutableStateOf(store.current(false))
        private set
    var autoplay by mutableStateOf(store.autoplay)
        private set
    var motion by mutableStateOf(store.motion)
        private set
    var loading by mutableStateOf(false)
        private set
    private var opening: Job? = null
    private val notices = Channel<String>(Channel.CONFLATED)
    val messages = notices.receiveAsFlow()

    fun message(text: String) { notices.trySend(text) }

    fun open(uris: List<Uri> = emptyList(), folder: Uri? = null) {
        if (uris.isEmpty() && folder == null) return
        work(if (folder == null) "Opening media…" else "Scanning folder…") {
            val pending = ArrayList<Selection>(24)
            val saver = store.pauseOnSaver
            var added = 0
            var updated = library
            suspend fun flush() {
                if (pending.isEmpty()) return
                // Keep the final partial batch even when a user cancels a large folder import.
                withContext(kotlinx.coroutines.NonCancellable) {
                    updated = withContext(Dispatchers.IO) { store.addImports(pending, added) }
                    added += pending.size
                    pending.clear()
                }
            }
            val result = try {
                importer.importMedia(uris, folder, library.map { it.clip }, { done, total ->
                    if (total > 0) progress = "Importing $done of $total"
                }) { clip ->
                    val scene = if (clip.photo) SceneSettings(effect = SceneEffect.LEAVES) else SceneSettings()
                    pending.add(Selection(clip, PlaybackSettings(scene = scene, pauseOnSaver = saver)))
                    if (pending.size == 24) flush()
                }
            } finally {
                flush()
                // One preview change for the entire batch, even if multiple batches were saved.
                if (added > 0) {
                    previous = null
                    val retained = updated.mapTo(hashSetOf()) { it.clip.uri }
                    val removed = library.filterNot { it.clip.uri in retained }
                    if (removed.isNotEmpty()) viewModelScope.launch {
                        removed.forEach { importer.forget(it.clip) }
                    }
                    library = updated
                    selection = store.draft()
                    favorites = store.favorites
                    collections = queue.collections
                    applied = store.current(false)
                    previewGeneration++
                }
            }
            if (added == 0) result.firstDuplicate?.let { duplicate ->
                library.find { it.clip.uri == duplicate.uri }?.let { select(it) }
            }
            when {
                result.added == 0 && result.failed == 0 && result.duplicates == 0 ->
                    message("No photos or videos found.")
                result.failed > 0 && result.added == 0 -> message(result.error ?: "Couldn’t read those files.")
                result.duplicates > 0 || result.failed > 0 || result.added > 1 ->
                    message(listOfNotNull(
                        "${result.added} added",
                        if (result.duplicates == 1) "1 duplicate" else if (result.duplicates > 0) "${result.duplicates} duplicates" else null,
                        if (result.failed > 0) "${result.failed} skipped" else null,
                    ).joinToString(" · "))
            }
        }
    }

    private fun work(label: String, task: suspend () -> Unit) {
        if (loading) return
        opening = viewModelScope.launch {
            loading = true
            progress = label
            try {
                task()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: IOException) {
                message(error.message ?: "Couldn’t read this file.")
            } catch (_: SecurityException) {
                message("Access denied. Choose another file or location.")
            } finally {
                loading = false
            }
        }
    }

    fun backup(uri: Uri) = work("Saving backup…") {
        queue.exportBackup(uri)
        message("Settings and library backup saved")
    }

    fun restore(uri: Uri) = work("Restoring backup…") {
        val missing = queue.restoreBackup(uri)
        selection = store.draft()
        previous = null
        library = store.library()
        favorites = store.favorites
        collections = queue.collections
        playlist = queue.playlist
        darkMode = store.darkMode
        motion = store.motion
        autoplay = store.autoplay
        automatic = store.automatic
        profile = store.profile
        threshold = store.threshold
        applied = store.current(false)
        message(if (missing == 0) "Backup restored" else "Restored settings · $missing missing")
    }

    fun cancelOpen() { opening?.cancel() }

    // A tool previews its changes before either the saved draft or the wallpaper changes.
    fun begin(tool: EditTool) {
        this.tool = tool
        adjustment = selection
    }

    fun adjust(settings: PlaybackSettings) {
        adjustment = selection.copy(settings = settings)
    }

    fun finish(save: Boolean) {
        if (save) adjustment?.let { if (it != selection) edit(it) }
        tool = null
        adjustment = null
    }

    fun undo() {
        previous?.let { edit(it) }
        previous = null
    }

    fun toggleFavorite(clip: Clip) {
        favorites = if (clip.uri in favorites) favorites - clip.uri else favorites + clip.uri
        store.favorites = favorites
    }

    fun select(saved: Selection) {
        if (selection != saved) edit(saved)
        // Re-selecting a clip can renew its document grant or retry a failed decoder.
        previewGeneration++
    }

    fun edit(next: Selection) {
        previous = selection.takeIf { it.clip == next.clip && it.settings != next.settings }
        selection = next.copy(settings = next.settings.copy(pauseOnSaver = store.pauseOnSaver))
        store.edit(selection)
        library = store.library()
    }

    fun autoplay(enabled: Boolean) {
        store.autoplay = enabled
        autoplay = enabled
    }

    fun motion(enabled: Boolean) {
        store.motion = enabled
        motion = enabled
    }

    fun dark(enabled: Boolean) {
        store.darkMode = enabled
        darkMode = enabled
    }

    fun quality(value: Quality) {
        store.profile = value
        profile = value
    }

    fun adaptive(enabled: Boolean) {
        store.automatic = enabled
        automatic = enabled
    }

    fun lowBattery(percent: Int) {
        store.threshold = percent
        threshold = store.threshold
    }

    fun savePlaylist(value: Playlist) {
        queue.playlist = value
        playlist = queue.playlist
    }

    fun stopPlaylist() = savePlaylist(playlist.copy(enabled = false))

    fun keepCurrentWallpaper() {
        queue.stopAtCurrent()
        playlist = queue.playlist
        applied = store.current(false)
    }

    fun nextInPlaylist() {
        val result = queue.resolve(applied, library, favorites, skip = true)
        if (result.count > 0) select(result.selection)
    }

    fun collection(name: String, members: Set<String>) {
        queue.collections = if (members.isEmpty()) collections - name
            else collections + (name to members.toList())
        collections = queue.collections
        playlist = queue.playlist
        applied = store.current(false)
    }

    fun copyStyle(uris: Set<String>) {
        val style = selection.settings
        val targets = library.filter { it.clip.uri in uris }
        store.editBatch(targets.map { item ->
            item.copy(settings = item.settings.copy(fit = style.fit, look = style.look, dim = style.dim,
                speed = if (item.clip.photo || selection.clip.photo) item.settings.speed else style.speed,
                scene = style.scene))
        })
        library = store.library()
        previous = null
        message("Style applied to ${targets.size} wallpapers")
    }

    fun batterySaver(enabled: Boolean) {
        store.pauseOnSaver = enabled
        applied = store.current(false)
        selection = store.draft()
        library = store.library()
    }

    fun stagePreview() {
        val preview = if (playlist.enabled) queue.resolve(applied, library, favorites).selection else selection
        store.stage(preview)
    }

    fun finishPicker(confirmed: Boolean, isActive: () -> Boolean) = viewModelScope.launch {
        // Some launchers report cancellation before WallpaperManager reflects the new
        // service. On API 36+ the engine may already have committed this preview.
        fun appliedBySystem() = confirmed || !store.hasPendingPreview() || isActive()
        checkingPicker = true
        try {
            for (wait in listOf(0L, 100L, 250L, 500L)) {
                delay(wait)
                if (appliedBySystem()) {
                    accept()
                    return@launch
                }
            }
            store.cancelPreview()
            if (playlist.enabled) stopPlaylist()
            active = false
        } finally {
            checkingPicker = false
        }
    }

    fun accept() {
        store.acceptPreview()
        applied = store.current(false)
        message(if (active) "Wallpaper updated" else "Wallpaper set")
        active = true
    }

    fun remove(clip: Clip, replacement: Selection? = null) {
        if (!store.remove(clip, protectApplied = active, replacement = replacement)) {
            message("Choose a different wallpaper before removing this wallpaper.")
            return
        }
        queue.remove(clip.uri)
        collections = queue.collections
        playlist = queue.playlist
        selection = store.draft()
        library = store.library()
        favorites = store.favorites
        applied = store.current(false)
        if (previous?.clip == clip) previous = null
        viewModelScope.launch { withContext(Dispatchers.IO) { importer.forget(clip) } }
    }
}

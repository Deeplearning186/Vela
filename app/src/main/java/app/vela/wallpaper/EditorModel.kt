package app.vela.wallpaper

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.vela.wallpaper.data.Clip
import app.vela.wallpaper.data.Selection
import app.vela.wallpaper.data.VideoImporter
import app.vela.wallpaper.data.WallpaperStore
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class EditorModel(app: Application) : AndroidViewModel(app) {
    val store = WallpaperStore(app)
    val importer = VideoImporter(app)
    var selection by mutableStateOf(store.draft())
        private set
    var library by mutableStateOf(store.library())
        private set
    var active by mutableStateOf(false)
    var genericChooser = false
    var autoplay by mutableStateOf(store.autoplay)
        private set
    var loading by mutableStateOf(false)
        private set
    private var opening: Job? = null
    private val notices = Channel<String>(Channel.CONFLATED)
    val messages = notices.receiveAsFlow()

    fun message(text: String) { notices.trySend(text) }

    fun open(uri: Uri) {
        if (loading) return
        opening = viewModelScope.launch {
            loading = true
            try {
                val clip = importer.importVideo(uri)
                val saved = library.find { it.clip.uri == clip.uri && it.clip.durationMs == clip.durationMs }
                edit(saved?.copy(clip = clip) ?: Selection(clip))
            } catch (error: IOException) {
                message(error.message ?: "Couldn’t open this video.")
            } finally {
                loading = false
            }
        }
    }

    fun cancelOpen() { opening?.cancel() }

    fun edit(next: Selection) {
        selection = next.copy(settings = next.settings.copy(pauseOnSaver = store.pauseOnSaver))
        store.edit(selection)
        library = store.library()
    }

    fun autoplay(enabled: Boolean) {
        store.autoplay = enabled
        autoplay = enabled
    }

    fun batterySaver(enabled: Boolean) {
        store.pauseOnSaver = enabled
        selection = store.draft()
        library = store.library()
    }

    fun accept() {
        store.acceptPreview()
        message(if (active) "Wallpaper updated" else "Wallpaper set")
        active = true
    }

    fun remove(clip: Clip) {
        if (!store.remove(clip, protectApplied = active)) {
            message("Choose a different wallpaper before removing this video.")
            return
        }
        selection = store.draft()
        library = store.library()
        viewModelScope.launch { withContext(Dispatchers.IO) { importer.forget(clip) } }
    }
}

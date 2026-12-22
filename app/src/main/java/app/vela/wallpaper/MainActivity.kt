package app.vela.wallpaper

import android.app.Activity
import android.app.WallpaperManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import app.vela.wallpaper.engine.VideoWallpaperService
import app.vela.wallpaper.ui.Editor
import app.vela.wallpaper.ui.VelaTheme

class MainActivity : ComponentActivity() {
    private val model by viewModels<EditorModel>()
    private val wallpaper by lazy { WallpaperManager.getInstance(this) }
    private val component by lazy { ComponentName(this, VideoWallpaperService::class.java) }

    private val picker = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) {
        model.open(it)
    }
    private val folder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) {
        if (it != null) model.open(folder = it)
    }
    private val backup = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) {
        if (it != null) model.backup(it)
    }
    private val restore = registerForActivityResult(ActivityResultContracts.OpenDocument()) {
        if (it != null) model.restore(it)
    }
    private val systemPreview = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        // Some launchers return RESULT_CANCELED even when a new wallpaper was set.
        val active = isVelaActive()
        if (active || (!model.genericChooser && it.resultCode == Activity.RESULT_OK)) {
            model.accept()
        } else {
            model.store.cancelPreview()
            if (!active && model.playlist.enabled) model.stopPlaylist()
        }
        model.active = active
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(getColor(R.color.paper), getColor(R.color.fern)),
        )
        setContent {
            VelaTheme(model.darkMode) {
                Editor(model, choose = { directory ->
                    pick { if (directory) folder.launch(null) else picker.launch(arrayOf("video/*", "image/*")) }
                }, apply = { applyVideo() }, screens = { openScreens() }, backup = { exporting ->
                    pick {
                        if (exporting) backup.launch("Vela-settings.json")
                        else restore.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
                    }
                })
            }
        }
    }

    private fun pick(launch: () -> Unit) {
        try {
            launch()
        } catch (_: ActivityNotFoundException) {
            model.message("No file picker is available on this device.")
        }
    }

    override fun onResume() {
        super.onResume()
        model.active = isVelaActive()
    }

    private fun isVelaActive() = runCatching {
        wallpaper.wallpaperInfo?.component == component ||
            (Build.VERSION.SDK_INT >= 34 &&
                wallpaper.getWallpaperInfo(WallpaperManager.FLAG_LOCK)?.component == component)
    }.getOrDefault(false)

    private fun pickerIntent() = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
        .putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, component)

    // Reopen Android's destination picker for the applied video, leaving any draft alone.
    private fun openScreens() {
        try {
            startActivity(pickerIntent())
        } catch (_: ActivityNotFoundException) {
            unavailable()
        } catch (_: SecurityException) {
            unavailable()
        }
    }

    private fun applyVideo() {
        if (!wallpaper.isWallpaperSupported || !wallpaper.isSetWallpaperAllowed) {
            if (!model.active && model.playlist.enabled) model.stopPlaylist()
            model.message("Wallpaper changes are disabled on this device.")
            return
        }
        model.store.stage(model.selection)
        if (isVelaActive()) {
            model.accept()
            return
        }
        model.genericChooser = false
        try {
            systemPreview.launch(pickerIntent())
        } catch (_: ActivityNotFoundException) {
            try {
                model.genericChooser = true
                systemPreview.launch(Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER))
                model.message("Select Vela in the live wallpaper picker.")
            } catch (_: ActivityNotFoundException) {
                unavailable()
            } catch (_: SecurityException) {
                unavailable()
            }
        } catch (_: SecurityException) {
            unavailable()
        }
    }

    private fun unavailable() {
        model.store.cancelPreview()
        if (!model.active && model.playlist.enabled) model.stopPlaylist()
        model.message("This device couldn’t open the live wallpaper picker.")
    }
}

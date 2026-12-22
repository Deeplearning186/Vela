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
import app.vela.wallpaper.engine.PlaybackNotice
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
        finishPicker(it.resultCode == Activity.RESULT_OK)
    }
    // A generic chooser can report success after setting a different service. Separate
    // launchers preserve this distinction even if Android recreates the editor mid-pick.
    private val genericChooser = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        finishPicker(false)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Recover a lost result only if Android actually activated Vela. During
        // normal activity recreation the result registry still owns the pending pick.
        if ((savedInstanceState == null || savedInstanceState.getBoolean("checkingPicker")) &&
            !model.checkingPicker && model.store.hasPendingPreview()) finishPicker(false)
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

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("checkingPicker", model.checkingPicker)
        super.onSaveInstanceState(outState)
    }

    private fun finishPicker(confirmed: Boolean) {
        val manager = wallpaper
        val service = component
        model.finishPicker(confirmed) { manager.destination(service) != null }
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
        val destination = wallpaper.destination(component)
        model.active = destination != null
        val lockOnly = destination == WallpaperManager.FLAG_LOCK
        if (lockOnly && !model.lockOnly) {
            model.message("Vela is on your lock screen only. To add it to Home, open Settings → Choose wallpaper screens.")
        }
        model.lockOnly = lockOnly
        PlaybackNotice.consume()?.let { model.message(it) }
    }

    private fun pickerIntent() = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
        .putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, component)

    // Reopen Android's destination picker for the applied video, leaving any draft alone.
    private fun openScreens() {
        model.store.cancelPreview()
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
        model.stagePreview()
        if (wallpaper.destination(component) != null) {
            model.accept()
            return
        }
        try {
            systemPreview.launch(pickerIntent())
        } catch (_: ActivityNotFoundException) {
            try {
                genericChooser.launch(Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER))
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

private fun WallpaperManager.destination(component: ComponentName): Int? = when {
    runCatching { wallpaperInfo?.component }.getOrNull() == component -> WallpaperManager.FLAG_SYSTEM
    Build.VERSION.SDK_INT >= 34 && runCatching {
        getWallpaperInfo(WallpaperManager.FLAG_LOCK)?.component
    }.getOrNull() == component -> WallpaperManager.FLAG_LOCK
    else -> null
}

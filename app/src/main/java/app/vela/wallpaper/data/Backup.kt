package app.vela.wallpaper.data

import android.content.ContentResolver
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

private const val FORMAT = "app.vela.wallpaper.settings"
private const val LIMIT = 8 * 1024 * 1024

/** Only configuration is exported. The selected media and their access grants stay on the device. */
suspend fun QueueStore.exportBackup(uri: Uri) = withContext(Dispatchers.IO) {
    try {
        require(uri.scheme == ContentResolver.SCHEME_CONTENT)
        val bytes = backupData().toString().toByteArray()
        if (bytes.size > LIMIT) throw IOException("Settings exceed the 8 MB backup limit.")
        val output = app.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("Cannot create backup.")
        output.use { it.write(bytes) }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        throw IOException("Couldn’t save this backup. Check the destination and available space.", e)
    }
}

/** Returns the number of backed-up media items that are unavailable in this library. */
suspend fun QueueStore.restoreBackup(uri: Uri): Int = withContext(Dispatchers.IO) {
    try {
        require(uri.scheme == ContentResolver.SCHEME_CONTENT)
        val input = app.contentResolver.openInputStream(uri) ?: throw IOException("Cannot open backup.")
        val bytes = ByteArrayOutputStream()
        input.use {
            val buffer = ByteArray(8 * 1024)
            while (true) {
                val count = it.read(buffer)
                if (count < 0) break
                require(bytes.size() + count <= LIMIT)
                bytes.write(buffer, 0, count)
            }
        }
        val json = try {
            JSONObject(bytes.toString("UTF-8"))
        } catch (e: StackOverflowError) {
            throw IOException("Invalid nested data in backup.", e)
        }
        restoreData(json)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        throw IOException("Couldn’t restore this file. Choose a valid Vela settings backup.", e)
    }
}

internal fun QueueStore.backupData(): JSONObject {
    val store = WallpaperStore(app)
    val favorites = store.favorites
    val items = JSONArray()
    store.library().forEach {
        items.put(store.encode(it).put("favorite", it.clip.uri in favorites))
    }
    return JSONObject().put("format", FORMAT).put("version", 1)
        .put("playlist", playlist.json()).put("collections", collections.json())
        .put("library", items)
        .put("preferences", JSONObject()
            .put("motion", store.motion).put("darkMode", store.darkMode)
            .put("autoplay", store.autoplay).put("pauseOnSaver", store.pauseOnSaver)
            .put("profile", store.profile.name).put("threshold", store.threshold)
            .put("automatic", store.automatic))
}

internal fun QueueStore.restoreData(data: JSONObject): Int {
    // Validate the whole document before changing preferences. Never open a URI found in a backup.
    require(data.getString("format") == FORMAT && data.getInt("version") == 1)
    val groups = decodeCollections(data.getJSONArray("collections"))
    val plan = decodePlaylist(data.getJSONObject("playlist"))
    require(plan.valid(groups.keys))
    val prefs = data.getJSONObject("preferences")
    val motion = prefs.getBoolean("motion")
    val dark = prefs.getBoolean("darkMode")
    val autoplay = prefs.getBoolean("autoplay")
    val saver = prefs.getBoolean("pauseOnSaver")
    val profile = Quality.valueOf(prefs.getString("profile"))
    val threshold = prefs.getInt("threshold")
    require(threshold in 0..50)
    val automatic = prefs.getBoolean("automatic")

    val store = WallpaperStore(app)
    val library = store.library()
    val byUri = library.associateBy { it.clip.uri }
    val byHash = library.filter { it.clip.fingerprint.isNotBlank() }.associateBy { it.clip.fingerprint }
    val remap = mutableMapOf<String, String>()
    val items = data.getJSONArray("library")
    require(items.length() > 0)
    val edits = mutableListOf<Selection>()
    val favorites = store.favorites.toMutableSet()
    repeat(items.length()) { index ->
        val item = items.getJSONObject(index)
        val saved = requireNotNull(store.decode(item))
        val favorite = item.getBoolean("favorite")
        val hash = saved.clip.fingerprint
        // A document ID may be recycled by a different phone. Reject conflicting fingerprints.
        val target = byUri[saved.clip.uri]?.takeIf {
            hash.isBlank() || it.clip.fingerprint.isBlank() || it.clip.fingerprint == hash
        } ?: byHash[hash] ?: return@repeat
        val uri = target.clip.uri
        remap[saved.clip.uri] = uri
        if (favorite) favorites.add(uri) else favorites.remove(uri)
        val settings = saved.settings
        require(settings.speed.isFinite() && settings.scene.speed.isFinite())
        edits += target.copy(settings = settings.copy(pauseOnSaver = saver)).withLoop(
            settings.startMs, settings.endMs.takeIf { it > 0 } ?: target.clip.durationMs,
        )
    }
    val matched = groups.mapValues { (_, members) -> members.mapNotNull { remap[it] }.distinct() }

    store.darkMode = dark
    store.motion = motion
    store.autoplay = autoplay
    store.pauseOnSaver = saver
    store.profile = profile
    store.threshold = threshold
    store.automatic = automatic
    store.editBatch(edits)
    store.favorites = favorites
    restore(matched, plan)
    return items.length() - edits.size
}

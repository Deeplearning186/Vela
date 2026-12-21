package app.vela.wallpaper.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/** One process hosts both the editor and the wallpaper engines. */
class WallpaperStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("vela", Context.MODE_PRIVATE)
    private val meadow = Clip("android.resource://${context.packageName}/raw/meadow", "Meadow", 1080, 1920, 8_000L)

    init {
        if (!prefs.getBoolean(RETIRED_SCENES_REMOVED, false)) removeRetiredScenes(context.packageName)
    }

    fun demo() = meadow

    fun isBuiltIn(clip: Clip) = clip.uri == meadow.uri

    var favorites: Set<String>
        get() = prefs.getStringSet(FAVORITES, emptySet()).orEmpty().toSet()
        set(value) { prefs.edit().putStringSet(FAVORITES, value).apply() }

    var autoplay: Boolean
        get() = prefs.getBoolean("autoplay", true)
        set(value) { prefs.edit().putBoolean("autoplay", value).apply() }

    var motion: Boolean
        get() = prefs.getBoolean("motion", true)
        set(value) { prefs.edit().putBoolean("motion", value).apply() }

    var pauseOnSaver: Boolean
        get() = prefs.getBoolean(SAVER, true)
        set(value) { prefs.edit().putBoolean(SAVER, value).apply() }

    fun current(preview: Boolean): Selection {
        val pending = if (preview) read(PENDING) else null
        return pending ?: read(ACTIVE) ?: Selection(demo(), PlaybackSettings(pauseOnSaver = pauseOnSaver))
    }

    fun draft() = read(DRAFT) ?: current(false)

    fun library(): List<Selection> {
        val items = savedLibrary()
        val selections = (0 until items.length()).mapNotNull { index -> decode(items.optJSONObject(index)) }
        val settings = selections.find { isBuiltIn(it.clip) }?.settings ?: PlaybackSettings(pauseOnSaver = pauseOnSaver)
        return selections.filterNot { isBuiltIn(it.clip) } + Selection(meadow, settings)
    }

    fun edit(selection: Selection) {
        val updated = library().toMutableList()
        val index = updated.indexOfFirst { it.clip.uri == selection.clip.uri }
        if (index == -1) updated.add(0, selection) else updated[index] = selection
        prefs.edit().putString(DRAFT, selection.json().toString())
            .putString(LIBRARY, serialize(updated)).apply()
    }

    /** Only remove a library item once no staged or active selection points to it. */
    fun remove(clip: Clip, protectApplied: Boolean = true): Boolean {
        val applied = read(ACTIVE)?.clip?.uri == clip.uri
        if (isBuiltIn(clip) || read(PENDING)?.clip?.uri == clip.uri || (applied && protectApplied)) return false
        val remaining = library().filterNot { it.clip.uri == clip.uri }
        val update = prefs.edit().putString(LIBRARY, serialize(remaining))
            .putStringSet(FAVORITES, favorites - clip.uri)
        if (applied) update.remove(ACTIVE)
        if (draft().clip.uri == clip.uri) {
            val fallback = if (applied) demo() else current(false).clip
            val restored = remaining.find { it.clip.uri == fallback.uri }
            if (restored == null) update.remove(DRAFT)
            else update.putString(DRAFT, restored.json().toString())
        }
        update.apply()
        return true
    }

    fun stage(selection: Selection) {
        prefs.edit().putString(PENDING, selection.json().toString()).apply()
    }

    fun acceptPreview() {
        val pending = prefs.getString(PENDING, null) ?: return
        prefs.edit().putString(ACTIVE, pending).remove(PENDING).apply()
    }

    fun cancelPreview() {
        prefs.edit().remove(PENDING).apply()
    }

    fun observe(onChanged: () -> Unit): () -> Unit {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == ACTIVE || key == PENDING || key == SAVER) onChanged()
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        return { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    private fun savedLibrary() =
        runCatching { JSONArray(prefs.getString(LIBRARY, "[]")) }.getOrElse { JSONArray() }

    /** Match resource URIs exactly so imports with the same names keep all their edits. */
    private fun removeRetiredScenes(packageName: String) {
        val retired = listOf("moonrise", "aurora", "solstice").map { "android.resource://$packageName/raw/$it" }
        val update = prefs.edit()
        val items = savedLibrary()
        val size = items.length()
        for (index in size - 1 downTo 0) {
            if (items.optJSONObject(index)?.optString("uri") in retired) items.remove(index)
        }
        if (items.length() != size) update.putString(LIBRARY, items.toString())
        val savedFavorites = favorites
        if (savedFavorites.any { it in retired }) update.putStringSet(FAVORITES, savedFavorites - retired)
        if (savedSelection(PENDING)?.optString("uri") in retired) update.remove(PENDING)
        // Use the default Meadow for playback. Keep any unapplied Meadow edits in the editor.
        if (savedSelection(ACTIVE)?.optString("uri") in retired) update.remove(ACTIVE)
        if (savedSelection(DRAFT)?.optString("uri") in retired) {
            val restored = library().first { isBuiltIn(it.clip) }
            update.putString(DRAFT, restored.json().toString())
        }
        update.putBoolean(RETIRED_SCENES_REMOVED, true).apply()
    }

    private fun read(key: String) = decode(savedSelection(key))

    private fun savedSelection(key: String): JSONObject? {
        val raw = prefs.getString(key, null) ?: return null
        return runCatching { JSONObject(raw) }.getOrNull()
    }

    private fun decode(value: JSONObject?): Selection? {
        value ?: return null
        return runCatching {
            val clip = Clip(
                value.getString("uri"), value.getString("title"), value.getInt("width"),
                value.getInt("height"), value.getLong("duration"), value.optInt("rotation"),
            )
            require(clip.width > 0 && clip.height > 0 && clip.durationMs > 0)
            val settings = PlaybackSettings(
                speed = value.optDouble("speed", 1.0).toFloat().coerceIn(0.5f, 2f),
                fit = value.optBoolean("fit"),
                pauseOnSaver = pauseOnSaver,
                look = Look.entries.firstOrNull { it.name == value.optString("look") } ?: Look.ORIGINAL,
                dim = value.optInt("dim").coerceIn(0, MAX_DIM),
            )
            Selection(clip, settings).withLoop(
                value.optLong("start"), value.optLong("end").takeIf { it > 0 } ?: clip.durationMs,
            )
        }.getOrNull()
    }

    private fun serialize(items: List<Selection>) =
        JSONArray().apply { items.forEach { put(it.json()) } }.toString()

    private fun Selection.json() = JSONObject()
        .put("uri", clip.uri).put("title", clip.title)
        .put("width", clip.width).put("height", clip.height)
        .put("duration", clip.durationMs).put("rotation", clip.rotation)
        .put("speed", settings.speed.toDouble()).put("fit", settings.fit)
        .put("start", settings.startMs).put("end", settings.endMs)
        .put("look", settings.look.name).put("dim", settings.dim)

    private companion object {
        const val LIBRARY = "library"
        const val FAVORITES = "favorites"
        const val DRAFT = "draft"
        const val ACTIVE = "active"
        const val PENDING = "pending"
        const val SAVER = "pauseOnSaver"
        const val RETIRED_SCENES_REMOVED = "retiredScenesRemoved"
    }
}

package app.vela.wallpaper.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/** One process hosts both the editor and the wallpaper engines. */
class WallpaperStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("vela", Context.MODE_PRIVATE)
    private val scenes = listOf(
        Clip("android.resource://${context.packageName}/raw/meadow", "Meadow", 1080, 1920, 8_000L),
        Clip("android.resource://${context.packageName}/raw/moonrise", "Moonrise", 1080, 1920, 10_000L),
        Clip("android.resource://${context.packageName}/raw/aurora", "Aurora", 1080, 1920, 8_000L),
        Clip("android.resource://${context.packageName}/raw/solstice", "Solstice", 1080, 1920, 8_000L),
    )

    fun demo() = scenes.first()

    fun isBuiltIn(clip: Clip) = scenes.any { it.uri == clip.uri }

    var favorites: Set<String>
        get() = prefs.getStringSet(FAVORITES, emptySet()).orEmpty().toSet()
        set(value) { prefs.edit().putStringSet(FAVORITES, value).apply() }

    var autoplay: Boolean
        get() = prefs.getBoolean("autoplay", true)
        set(value) { prefs.edit().putBoolean("autoplay", value).apply() }

    var pauseOnSaver: Boolean
        get() = prefs.getBoolean(SAVER, true)
        set(value) { prefs.edit().putBoolean(SAVER, value).apply() }

    fun current(preview: Boolean): Selection {
        val pending = if (preview) read(PENDING) else null
        return pending ?: read(ACTIVE) ?: Selection(demo(), PlaybackSettings(pauseOnSaver = pauseOnSaver))
    }

    fun draft() = read(DRAFT) ?: current(false)

    fun library(): List<Selection> {
        val items = runCatching { JSONArray(prefs.getString(LIBRARY, "[]")) }.getOrElse { JSONArray() }
        val selections = (0 until items.length()).mapNotNull { index -> decode(items.optJSONObject(index)) }
        // Merge newly bundled scenes into existing libraries without moving or resetting saved edits.
        return selections.filterNot { isBuiltIn(it.clip) } + scenes.map { scene ->
            val settings = selections.find { it.clip.uri == scene.uri }?.settings
            Selection(scene, settings ?: PlaybackSettings(pauseOnSaver = pauseOnSaver))
        }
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

    private fun read(key: String): Selection? {
        val raw = prefs.getString(key, null) ?: return null
        return decode(runCatching { JSONObject(raw) }.getOrNull())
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
    }
}

package app.vela.wallpaper.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/** One process hosts both the editor and the wallpaper engines. */
class WallpaperStore(context: Context) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("vela", Context.MODE_PRIVATE)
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
        get() = prefs.getBoolean(MOTION, true)
        set(value) { prefs.edit().putBoolean(MOTION, value).apply() }

    var darkMode: Boolean
        get() = prefs.getBoolean("dark", false)
        set(value) { prefs.edit().putBoolean("dark", value).apply() }

    var profile: Quality
        get() = Quality.entries.firstOrNull { it.name == prefs.getString(PROFILE, null) } ?: Quality.BALANCED
        set(value) { prefs.edit().putString(PROFILE, value.name).apply() }

    var automatic: Boolean
        get() = prefs.getBoolean(AUTO, true)
        set(value) { prefs.edit().putBoolean(AUTO, value).apply() }

    var threshold: Int
        get() = prefs.getInt(THRESHOLD, 15).coerceIn(0, 50)
        set(value) { prefs.edit().putInt(THRESHOLD, value.coerceIn(0, 50)).apply() }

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

    /** Append another batch from the importer in picker order. */
    internal fun addImports(items: List<Selection>, offset: Int): List<Selection> {
        val updated = library().toMutableList()
        val known = updated.mapTo(mutableSetOf()) { it.clip.uri }
        // The importer skips readable duplicates. A matching hash here means the old
        // document could no longer be opened, e.g. the user moved it and picked it again.
        val byHash = updated.filter { it.clip.fingerprint.isNotBlank() }.associateBy { it.clip.fingerprint }
        val repairs = mutableMapOf<String, Clip>()
        val added = items.filter { known.add(it.clip.uri) }.map { item ->
            val old = byHash[item.clip.fingerprint] ?: return@map item
            repairs[old.clip.uri] = item.clip
            old.relinked(item.clip)
        }
        if (added.isEmpty()) return updated
        if (repairs.isNotEmpty()) updated.removeAll { it.clip.uri in repairs }
        updated.addAll(offset.coerceIn(0, updated.lastIndex), added)
        val editor = prefs.edit().putString(LIBRARY, serialize(updated))
        if (repairs.isNotEmpty()) {
            // Keep each version's own settings. Library edits may not have been applied yet.
            for (key in listOf(ACTIVE, PENDING, DRAFT)) {
                val saved = read(key) ?: continue
                val replacement = repairs[saved.clip.uri] ?: continue
                editor.putString(key, saved.relinked(replacement).json().toString())
            }
            editor.putStringSet(FAVORITES, favorites.mapTo(mutableSetOf()) { repairs[it]?.uri ?: it })
            QueueStore(app).relink(editor, repairs)
        }
        if (offset == 0) editor.putString(DRAFT, added.first().json().toString())
        editor.apply()
        return updated
    }

    private fun Selection.relinked(newClip: Clip) = copy(clip = newClip).withLoop(
        settings.startMs, settings.endMs.takeIf { it > 0 } ?: newClip.durationMs,
    )

    // Batch operations must never turn an untrusted backup URI into a playable file.
    fun editBatch(items: List<Selection>) {
        val edits = items.associateBy { it.clip.uri }
        val updated = library().map { saved ->
            val settings = edits[saved.clip.uri]?.settings ?: return@map saved
            saved.copy(settings = settings).withLoop(settings.startMs,
                settings.endMs.takeIf { it > 0 } ?: saved.clip.durationMs)
        }
        val editor = prefs.edit().putString(LIBRARY, serialize(updated))
        val currentDraft = draft().clip.uri
        if (currentDraft in edits) updated.find { it.clip.uri == currentDraft }?.let {
            editor.putString(DRAFT, it.json().toString())
        }
        editor.apply()
    }

    /** Persist a replacement and remove the old item together, before its media is released. */
    fun remove(clip: Clip, protectApplied: Boolean = true, replacement: Selection? = null): Boolean {
        val applied = read(ACTIVE)?.clip?.uri == clip.uri
        if (isBuiltIn(clip) || read(PENDING)?.clip?.uri == clip.uri) return false
        val remaining = library().filterNot { it.clip.uri == clip.uri }
        if (replacement != null && replacement !in remaining) return false
        if (applied && protectApplied && replacement == null) return false
        val update = prefs.edit().putString(LIBRARY, serialize(remaining))
            .putStringSet(FAVORITES, favorites - clip.uri)
        if (applied) update.putString(ACTIVE, replacement?.json()?.toString())
        if (draft().clip.uri == clip.uri) {
            val fallback = if (applied) replacement?.clip ?: demo() else current(false).clip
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

    fun hasPendingPreview() = prefs.contains(PENDING)

    internal fun pin(update: SharedPreferences.Editor, uri: String) {
        val current = library().find { it.clip.uri == uri } ?: return
        update.putString(ACTIVE, current.json().toString())
    }

    fun acceptPreview() {
        val pending = prefs.getString(PENDING, null) ?: return
        // Re-applying identical settings is an explicit retry, e.g. after renewing a URI grant.
        prefs.edit().putString(ACTIVE, pending).remove(PENDING)
            .putInt(APPLY_REVISION, prefs.getInt(APPLY_REVISION, 0) + 1).apply()
    }

    fun cancelPreview() {
        prefs.edit().remove(PENDING).apply()
    }

    fun observe(onApplied: () -> Unit = {}, onChanged: () -> Unit): () -> Unit {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            when (key) {
                APPLY_REVISION -> onApplied()
                ACTIVE, PENDING, SAVER, PROFILE, AUTO, THRESHOLD, MOTION -> onChanged()
            }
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

    fun encode(selection: Selection): JSONObject = selection.json()

    fun decode(value: JSONObject?): Selection? {
        value ?: return null
        return runCatching {
            val clip = Clip(
                value.getString("uri"), value.getString("title"), value.getInt("width"),
                value.getInt("height"), value.getLong("duration"), value.optInt("rotation"),
                value.optBoolean("photo"), value.optString("hash"), value.optLong("bytes").coerceAtLeast(0L),
                value.optDouble("fps", 0.0).toFloat().coerceIn(0f, 1000f),
            )
            require(clip.width > 0 && clip.height > 0 && clip.durationMs > 0)
            val settings = PlaybackSettings(
                speed = value.optDouble("speed", 1.0).toFloat().coerceIn(0.5f, 2f),
                fit = value.optBoolean("fit"),
                pauseOnSaver = pauseOnSaver,
                look = Look.entries.firstOrNull { it.name == value.optString("look") } ?: Look.ORIGINAL,
                dim = value.optInt("dim").coerceIn(0, MAX_DIM),
                scene = SceneSettings(
                    effect = SceneEffect.entries.firstOrNull { it.name == value.optString("effect") } ?: SceneEffect.NONE,
                    intensity = value.optInt("intensity", 60).coerceIn(0, 100),
                    speed = value.optDouble("drift", 1.0).toFloat().coerceIn(.25f, 2f),
                    parallax = value.optBoolean("parallax"),
                    ripple = value.optBoolean("ripple"),
                    interactive = value.optBoolean("interactive"),
                    clock = value.optBoolean("clock"),
                ),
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
        .put("photo", clip.photo).put("hash", clip.fingerprint).put("bytes", clip.bytes)
        .put("fps", clip.frameRate.toDouble())
        .put("effect", settings.scene.effect.name).put("intensity", settings.scene.intensity)
        .put("drift", settings.scene.speed.toDouble()).put("parallax", settings.scene.parallax)
        .put("ripple", settings.scene.ripple).put("interactive", settings.scene.interactive)
        .put("clock", settings.scene.clock)

    private companion object {
        const val LIBRARY = "library"
        const val FAVORITES = "favorites"
        const val DRAFT = "draft"
        const val ACTIVE = "active"
        const val APPLY_REVISION = "applyRevision"
        const val PENDING = "pending"
        const val MOTION = "motion"
        const val PROFILE = "quality"
        const val AUTO = "automatic"
        const val THRESHOLD = "threshold"
        const val SAVER = "pauseOnSaver"
        const val RETIRED_SCENES_REMOVED = "retiredScenesRemoved"
    }
}

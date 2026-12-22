package app.vela.wallpaper.data

import android.content.Context
import android.content.SharedPreferences
import java.time.ZoneId
import org.json.JSONArray
import org.json.JSONObject

/** Both wallpaper engines and the editor see the same cursor, including after a process restart. */
class QueueStore(context: Context) {
    internal val app: Context = context.applicationContext
    private val prefs = app.getSharedPreferences("vela", Context.MODE_PRIVATE)

    var playlist: Playlist
        get() = prefs.getString(PLAYLIST, null)?.let {
            runCatching { decodePlaylist(JSONObject(it)) }.getOrNull()
        } ?: Playlist()
        set(value) {
            require(value.valid(collections.keys))
            val previous = playlist
            if (previous == value) return
            val update = prefs.edit().putString(PLAYLIST, value.json().toString())
            if (previous.copy(doubleTap = value.doubleTap) != value) {
                update.remove(CURRENT).remove(SINCE)
            }
            update.apply()
        }

    var collections: Map<String, List<String>>
        get() = prefs.getString(COLLECTIONS, null)?.let {
            runCatching { decodeCollections(JSONArray(it)) }.getOrNull()
        } ?: emptyMap()
        set(value) {
            require(value.keys.all(::validCollectionName))
            val next = value.mapValues { it.value.distinct() }
            val current = playlist
            val update = prefs.edit().putString(COLLECTIONS, next.json().toString())
            // Never silently expand a deleted private collection to the whole library.
            if (!current.valid(next.keys)) {
                fun present(id: String) = id == ALL || id == FAVORITES || id in next
                val required = if (current.scheduled) listOf(current.morning, current.afternoon, current.night)
                    else listOf(current.source)
                val cleaned = current.copy(
                    enabled = current.enabled && required.all(::present),
                    source = current.source.takeIf(::present) ?: ALL,
                    morning = current.morning.takeIf(::present) ?: ALL,
                    afternoon = current.afternoon.takeIf(::present) ?: ALL,
                    night = current.night.takeIf(::present) ?: ALL,
                )
                update.putString(PLAYLIST, cleaned.json().toString())
                if (!cleaned.enabled) update.remove(CURRENT).remove(SINCE)
            }
            update.apply()
        }

    fun remove(uri: String) {
        val groups = collections
        if (groups.values.any { uri in it }) collections = groups.mapValues { it.value - uri }
    }

    fun resolve(
        fallback: Selection,
        library: List<Selection>,
        favorites: Set<String>,
        skip: Boolean = false,
    ): QueueResult {
        val settings = playlist
        if (!settings.enabled) return QueueResult(fallback, null, 0)
        val previous = prefs.getString(CURRENT, null)?.let { QueueCursor(it, prefs.getLong(SINCE, -1L)) }
        val (result, cursor) = settings.rotate(
            fallback, library, favorites, collections, previous, skip,
            System.currentTimeMillis(), ZoneId.systemDefault(),
        )
        if (previous != cursor || skip) {
            val update = prefs.edit().putString(CURRENT, cursor?.uri)
            if (cursor == null) update.remove(SINCE) else update.putLong(SINCE, cursor.since)
            if (skip) update.putInt(SKIP, prefs.getInt(SKIP, 0) + 1)
            update.apply()
        }
        return result
    }

    fun observe(onChanged: () -> Unit): () -> Unit {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            // Do not observe CURRENT or SINCE. Resolving a timer must not notify itself.
            when (key) {
                PLAYLIST, COLLECTIONS, SKIP, "library", "favorites" -> onChanged()
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        return { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    internal fun restore(groups: Map<String, List<String>>, settings: Playlist) {
        require(settings.valid(groups.keys) && groups.keys.all(::validCollectionName))
        prefs.edit().putString(COLLECTIONS, groups.json().toString())
            .putString(PLAYLIST, settings.json().toString())
            .remove(CURRENT).remove(SINCE)
            .putInt(SKIP, prefs.getInt(SKIP, 0) + 1).apply()
    }

    private companion object {
        const val PLAYLIST = "playlist.config"
        const val COLLECTIONS = "playlist.collections"
        const val CURRENT = "playlist.current"
        const val SINCE = "playlist.since"
        const val SKIP = "playlist.skip"
    }
}

internal fun Playlist.json(): JSONObject = JSONObject()
    .put("enabled", enabled).put("source", source).put("scheduled", scheduled)
    .put("morning", morning).put("afternoon", afternoon).put("night", night)
    .put("interval", intervalMinutes).put("shuffle", shuffle).put("doubleTap", doubleTap)
    .put("morningHour", morningHour).put("afternoonHour", afternoonHour).put("nightHour", nightHour)

internal fun decodePlaylist(value: JSONObject) = Playlist(
    enabled = value.getBoolean("enabled"), source = value.getString("source"),
    scheduled = value.getBoolean("scheduled"), morning = value.getString("morning"),
    afternoon = value.getString("afternoon"), night = value.getString("night"),
    intervalMinutes = value.getInt("interval"), shuffle = value.getBoolean("shuffle"),
    doubleTap = value.getBoolean("doubleTap"), morningHour = value.getInt("morningHour"),
    afternoonHour = value.getInt("afternoonHour"), nightHour = value.getInt("nightHour"),
)

internal fun Map<String, List<String>>.json(): JSONArray = JSONArray().apply {
    this@json.forEach { (name, items) ->
        put(JSONObject().put("name", name).put("items", JSONArray(items)))
    }
}

internal fun decodeCollections(array: JSONArray): Map<String, List<String>> {
    val groups = linkedMapOf<String, List<String>>()
    repeat(array.length()) { index ->
        val group = array.getJSONObject(index)
        val name = group.getString("name")
        require(validCollectionName(name) && name !in groups)
        val values = group.getJSONArray("items")
        groups[name] = List(values.length()) { values.getString(it) }.distinct()
    }
    return groups
}

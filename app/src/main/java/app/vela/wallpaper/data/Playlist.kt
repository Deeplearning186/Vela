package app.vela.wallpaper.data

import java.time.Instant
import java.time.ZoneId
import kotlin.random.Random

const val ALL = "*"
const val FAVORITES = "♥"
val INTERVALS = listOf(0, 1, 5, 15, 30, 60, 180, 360, 720, 1440)
private val reservedNames = setOf(ALL, FAVORITES, "all", "all wallpapers", "favorites", "imported")

fun validCollectionName(name: String): Boolean =
    name.length in 1..64 && name.trim() == name && name.none { it.isISOControl() } &&
        name.lowercase() !in reservedNames

data class Playlist(
    val enabled: Boolean = false,
    val source: String = ALL,
    val scheduled: Boolean = false,
    val morning: String = ALL,
    val afternoon: String = ALL,
    val night: String = ALL,
    val intervalMinutes: Int = 60,
    val shuffle: Boolean = false,
    val doubleTap: Boolean = true,
    val morningHour: Int = 6,
    val afternoonHour: Int = 12,
    val nightHour: Int = 18,
) {
    internal fun valid(names: Set<String>): Boolean =
        intervalMinutes in INTERVALS && morningHour in 0..21 &&
            afternoonHour in (morningHour + 1)..22 && nightHour in (afternoonHour + 1)..23 &&
            listOf(source, morning, afternoon, night).all { it == ALL || it == FAVORITES || it in names }

    fun sourceAt(hour: Int): String = when {
        !scheduled -> source
        hour in morningHour until afternoonHour -> morning
        hour in afternoonHour until nightHour -> afternoon
        else -> night
    }
}

data class QueueResult(val selection: Selection, val delayMs: Long?, val count: Int)

internal data class QueueCursor(val uri: String, val since: Long)
internal data class Rotation(val result: QueueResult, val cursor: QueueCursor?)

// Resolve the next local clock boundary, including days shorter or longer than 24 hours.
private fun Playlist.boundaries(now: Long, zone: ZoneId): Pair<Long, Long> {
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val times = (-1L..1L).flatMap { day ->
        listOf(morningHour, afternoonHour, nightHour).map { hour ->
            today.plusDays(day).atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()
        }
    }
    return times.last { it <= now } to times.first { it > now }
}

/** Resolve at visibility, schedule changes, manual skips and timer expiry. No background alarms. */
internal fun Playlist.rotate(
    fallback: Selection,
    library: List<Selection>,
    favorites: Set<String>,
    collections: Map<String, List<String>>,
    previous: QueueCursor?,
    skip: Boolean,
    now: Long,
    zone: ZoneId,
): Rotation {
    if (!enabled) return Rotation(QueueResult(fallback, null, 0), null)
    val source = sourceAt(Instant.ofEpochMilli(now).atZone(zone).hour)
    val members = when (source) {
        ALL -> library
        FAVORITES -> library.filter { it.clip.uri in favorites }
        else -> {
            val byUri = library.associateBy { it.clip.uri }
            collections[source].orEmpty().mapNotNull { byUri[it] }
        }
    }
    val period = if (scheduled) boundaries(now, zone) else null
    val untilBoundary = period?.second?.minus(now)
    if (members.isEmpty()) return Rotation(QueueResult(fallback, untilBoundary, 0), null)

    val last = members.indexOfFirst { it.clip.uri == previous?.uri }
    val interval = intervalMinutes * 60_000L
    val since = previous?.since?.takeIf { it in 0..now && last >= 0 }
    val newPeriod = period != null && since != null && since < period.first
    // Time spent with the display off advances the sequence, without replaying missed callbacks.
    val anchor = when {
        skip || since == null -> now
        period != null && newPeriod -> period.first
        else -> since
    }
    val ticks = if (interval == 0L) 0L else (now - anchor) / interval
    val advances = ticks + if (skip || newPeriod) 1 else 0
    val count = members.size
    val index = when {
        count == 1 -> 0
        shuffle && last < 0 -> Random.nextInt(count)
        shuffle && advances > 0 -> (last + Random.nextInt(1, count)) % count
        else -> ((last.coerceAtLeast(0) + advances) % count).toInt()
    }
    val current = members[index]
    val started = anchor + ticks * interval
    val untilRotation = if (interval > 0 && count > 1) started + interval - now else null
    val delay = listOfNotNull(untilRotation, untilBoundary).minOrNull()
    return Rotation(QueueResult(current, delay, count), QueueCursor(current.clip.uri, started))
}

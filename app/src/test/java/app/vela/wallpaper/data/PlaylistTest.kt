package app.vela.wallpaper.data

import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class PlaylistTest {
    private val library = listOf("Forest", "Valley", "Coast").map {
        Selection(Clip("content://clips/$it", it, 720, 1280, 8_000))
    }
    private val forest = library[0]
    private val valley = library[1]
    private val coast = library[2]
    private val favorites = setOf(valley.clip.uri, coast.clip.uri)
    private val groups = mapOf("Hills" to listOf(valley.clip.uri, forest.clip.uri), "Empty" to emptyList())
    private val start = Instant.parse("2026-06-01T10:45:00Z").toEpochMilli()
    private val minute = 60_000L
    private val active = Playlist(enabled = true)

    private fun Playlist.at(
        millis: Long = start,
        previous: Rotation? = null,
        skip: Boolean = false,
    ) = rotate(forest, library, favorites, groups, previous?.cursor, skip, millis, ZoneId.of("UTC"))

    @Test fun inactiveAndEmptyQueuesNeverSpin() {
        assertEquals(QueueResult(forest, null, 0), Playlist().at().result)
        assertEquals(QueueResult(forest, null, 0), active.copy(source = "Empty").at().result)
        val emptyMorning = active.copy(scheduled = true, morning = "Empty").at()
        assertEquals(QueueResult(forest, 75 * minute, 0), emptyMorning.result)
    }

    @Test fun skippingResetsIntervalAndVisibilityCatchesUp() {
        val plan = active.copy(intervalMinutes = 5)
        val first = plan.at()
        assertEquals(forest, first.result.selection)
        assertEquals(first, plan.at(previous = first))
        val next = plan.at(start + 2 * minute, first, skip = true)
        assertEquals(valley, next.result.selection)
        assertEquals(5 * minute, next.result.delayMs)
        assertEquals(2 * minute, plan.at(start + 5 * minute, next).result.delayMs)
        val resumed = plan.at(start + 16 * minute, next)
        assertEquals(forest, resumed.result.selection)
        assertEquals(minute, resumed.result.delayMs)
        val afterClockReset = plan.at(start - minute, resumed)
        assertEquals(5 * minute, afterClockReset.result.delayMs)
    }

    @Test fun collectionsKeepCustomOrderAndManualModeHasNoTimer() {
        val plan = active.copy(source = "Hills", intervalMinutes = 0)
        val first = plan.at()
        assertEquals(QueueResult(valley, null, 2), first.result)
        assertEquals(first, plan.at(start + 24 * 60 * minute, first))
        assertEquals(forest, plan.at(previous = first, skip = true).result.selection)
    }

    @Test fun shuffleNeverRepeatsTheCurrentFavoriteOrChangesOnRead() {
        val plan = active.copy(source = FAVORITES, shuffle = true)
        var current = plan.at()
        repeat(50) {
            val next = plan.at(previous = current, skip = true)
            assertTrue(next.result.selection.clip.uri in favorites)
            assertNotEquals(current.result.selection, next.result.selection)
            assertEquals(next, plan.at(previous = next))
            current = next
        }
    }

    @Test fun localScheduleChangesSourceAtCustomHoursIncludingOvernight() {
        val plan = active.copy(scheduled = true, morning = "Hills", afternoon = FAVORITES,
            night = ALL, morningHour = 7, afternoonHour = 11, nightHour = 20, intervalMinutes = 0)
        val morning = plan.at()
        assertEquals(QueueResult(valley, 15 * minute, 2), morning.result)
        val noon = plan.at(start + 15 * minute, morning)
        assertEquals(QueueResult(coast, 9 * 60 * minute, 2), noon.result)
        val midnight = plan.at(start + (13 * 60 + 15) * minute, noon)
        assertEquals(QueueResult(forest, 7 * 60 * minute, 3), midnight.result)
    }

    @Test fun nextLocalMorningRespectsDaylightSaving() {
        // 00:30 in New York. The clock jumps directly from 01:59 to 03:00.
        val now = Instant.parse("2026-03-08T05:30:00Z").toEpochMilli()
        val plan = active.copy(scheduled = true, intervalMinutes = 0)
        val next = plan.rotate(forest, library, favorites, groups, null, false, now, ZoneId.of("America/New_York"))
        assertEquals(270 * minute, next.result.delayMs)
    }

    @Test fun invalidScheduleAndReservedNamesAreRejected() {
        assertTrue(active.copy(source = "Hills").valid(groups.keys))
        assertFalse(active.copy(afternoonHour = 18).valid(groups.keys))
        assertFalse(active.copy(morningHour = -1).valid(groups.keys))
        assertFalse(active.copy(intervalMinutes = 9).valid(groups.keys))
        assertFalse(active.copy(night = "Unknown").valid(groups.keys))
        listOf(ALL, FAVORITES, "ALL", "All wallpapers", "Imported", "Favorites", " ", " Hill", "A\nB", "a".repeat(65)).forEach {
            assertFalse(validCollectionName(it))
        }
        assertTrue(validCollectionName("Quiet evenings"))
    }
}

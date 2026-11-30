package ir.mariaplayer.data

import ir.mariaplayer.comparatorFor
import ir.mariaplayer.i18n.ArabicStrings
import ir.mariaplayer.i18n.EnglishStrings
import ir.mariaplayer.i18n.PersianStrings
import ir.mariaplayer.i18n.TurkishStrings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CollectionFeaturesTest {

    private fun track(
        id: Long,
        title: String = "Track $id",
        artist: String? = "Artist $id",
        album: String? = "Album $id",
        durationMs: Long = 180_000L,
        folder: String = "Music",
        filename: String = "song_$id.mp3",
        sizeBytes: Long = 3_000_000L,
        dateAddedSec: Long = 1_700_000_000L,
    ) = Track(
        id = id,
        title = title,
        artist = artist,
        album = album,
        durationMs = durationMs,
        contentUri = "content://media/$id",
        folder = folder,
        filename = filename,
        sizeBytes = sizeBytes,
        dateAddedSec = dateAddedSec,
    )

    @Test
    fun parametricCollectionSupportsPinnedAndExcludedOverrides() {
        val shortTrack = track(1L, durationMs = 60_000L) // matches rule (< 3m)
        val longForcedIn = track(2L, durationMs = 600_000L) // pinned override
        val shortForcedOut = track(3L, durationMs = 90_000L) // excluded override
        val otherLong = track(4L, durationMs = 500_000L) // neither

        val coll = Collection(
            id = "smart_short",
            label = "Short",
            rule = CollectionRule.Duration(maxMs = 180_000L),
            pinnedTrackIds = setOf(2L),
            excludedTrackIds = setOf(3L),
        )

        val resolved = CollectionRepository.resolveTracks(
            allTracks = listOf(shortTrack, longForcedIn, shortForcedOut, otherLong),
            collection = coll,
        )

        assertEquals(listOf(1L, 2L), resolved.map { it.id })
        assertTrue(coll.matchesWithOverrides(shortTrack))
        assertTrue(coll.matchesWithOverrides(longForcedIn))
        assertFalse(coll.matchesWithOverrides(shortForcedOut))
        assertFalse(coll.matchesWithOverrides(otherLong))
    }

    @Test
    fun sortModesWorkAscendingAndReversed() {
        val a = track(1L, title = "Beta", filename = "z_file.mp3", folder = "Podcasts", sizeBytes = 500L, dateAddedSec = 20L, durationMs = 120_000L)
        val b = track(2L, title = "Alpha", filename = "a_file.mp3", folder = "Audio", sizeBytes = 1500L, dateAddedSec = 50L, durationMs = 60_000L)

        assertEquals(listOf(2L, 1L), listOf(a, b).sortedWith(comparatorFor(SortMode.TITLE, ascending = true)).map { it.id })
        assertEquals(listOf(1L, 2L), listOf(a, b).sortedWith(comparatorFor(SortMode.TITLE, ascending = false)).map { it.id })

        assertEquals(listOf(2L, 1L), listOf(a, b).sortedWith(comparatorFor(SortMode.FILENAME, ascending = true)).map { it.id })
        assertEquals(listOf(2L, 1L), listOf(a, b).sortedWith(comparatorFor(SortMode.FOLDER, ascending = true)).map { it.id })
        assertEquals(listOf(1L, 2L), listOf(a, b).sortedWith(comparatorFor(SortMode.SIZE, ascending = true)).map { it.id })
        assertEquals(listOf(2L, 1L), listOf(a, b).sortedWith(comparatorFor(SortMode.SIZE, ascending = false)).map { it.id })
        assertEquals(listOf(2L, 1L), listOf(a, b).sortedWith(comparatorFor(SortMode.RECENT, ascending = false)).map { it.id })
        assertEquals(listOf(2L, 1L), listOf(a, b).sortedWith(comparatorFor(SortMode.DURATION, ascending = true)).map { it.id })
    }

    @Test
    fun allLanguagesExposeNonBlankSortLabels() {
        val packs = listOf(EnglishStrings, PersianStrings, TurkishStrings, ArabicStrings)
        for (pack in packs) {
            for (mode in SortMode.entries) {
                assertTrue(mode.localizedLabel(pack).isNotBlank())
            }
        }
    }
}

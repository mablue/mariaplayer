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

    @Test
    fun allCollectionAlwaysShowsAllNonTrashedTracksAndLocalizesDefaultLabel() {
        val t1 = track(1L, durationMs = 60_000L)
        val t2 = track(2L, durationMs = 120_000L)
        val t3 = track(3L, durationMs = 180_000L)

        // Even if corrupted rule or excludedTrackIds exist on ALL_ID, resolveTracks ignores them and excludeIds
        val allColl = Collection(
            id = CollectionRepository.ALL_ID,
            label = "All",
            rule = CollectionRule.Manual(emptyList()),
            isSystem = true,
            excludeFromOthers = true,
            excludedTrackIds = setOf(1L),
        )
        val resolved = CollectionRepository.resolveTracks(
            allTracks = listOf(t1, t2, t3),
            collection = allColl,
            trashedIds = setOf(3L),
            excludeIds = setOf(1L, 2L),
        )
        assertEquals(listOf(1L, 2L), resolved.map { it.id })
        assertEquals("همه", allColl.displayLabel(PersianStrings))
        assertEquals("All", allColl.displayLabel(EnglishStrings))

        val renamed = allColl.copy(label = "کل موزیک‌ها")
        assertEquals("کل موزیک‌ها", renamed.displayLabel(PersianStrings))
    }

    @Test
    fun userExplicitInclusionAndManualPlaylistsOverrideExcludeFromOthers() {
        val t1 = track(1L, durationMs = 60_000L)
        val t2 = track(2L, durationMs = 60_000L)
        val tracks = listOf(t1, t2)

        val partition = Collection(
            id = "music",
            label = "🎵",
            rule = CollectionRule.Duration(maxMs = 300_000L),
            excludeFromOthers = true,
        )
        val excluded = CollectionRepository.computeExcludedIds(tracks, listOf(partition))
        assertEquals(setOf(1L, 2L), excluded)

        // Smart playlist with t2 pinned by user -> t2 appears, auto-matched t1 stays excluded
        val smartWithPin = Collection(
            id = "user_smart",
            label = "Short",
            rule = CollectionRule.Duration(maxMs = 300_000L),
            pinnedTrackIds = setOf(2L),
        )
        assertEquals(
            listOf(2L),
            CollectionRepository.resolveTracks(tracks, smartWithPin, excludeIds = excluded).map { it.id },
        )

        // Manual playlist with t1 added by user -> t1 appears despite partition's excludeFromOthers
        val manual = Collection(
            id = "user_manual",
            label = "My Mix",
            rule = CollectionRule.Manual(listOf(1L)),
        )
        assertEquals(
            listOf(1L),
            CollectionRepository.resolveTracks(tracks, manual, excludeIds = excluded).map { it.id },
        )

        // Removing t1 from manual/excludedTrackIds hides it even if pinned or matched
        val excludedLocal = smartWithPin.copy(excludedTrackIds = setOf(2L))
        assertTrue(
            CollectionRepository.resolveTracks(tracks, excludedLocal, excludeIds = excluded).isEmpty()
        )
    }

    @Test
    fun scrollKeysDistinguishCollectionsAndFolders() {
        val allTracksKey = LibraryPrefs.trackScrollKey("all", folderViewEnabled = false, openFolderName = null)
        val favTracksKey = LibraryPrefs.trackScrollKey("favorites", folderViewEnabled = false, openFolderName = null)
        val folderTracksKey = LibraryPrefs.trackScrollKey("all", folderViewEnabled = true, openFolderName = "Rock")
        val allFoldersKey = LibraryPrefs.folderScrollKey("all")
        val favFoldersKey = LibraryPrefs.folderScrollKey("favorites")

        assertEquals("t:all", allTracksKey)
        assertEquals("t:favorites", favTracksKey)
        assertEquals("t:all:Rock", folderTracksKey)
        assertEquals("f:all", allFoldersKey)
        assertEquals("f:favorites", favFoldersKey)
        assertEquals(
            allTracksKey,
            LibraryPrefs.trackScrollKey("all", folderViewEnabled = true, openFolderName = null),
        )
    }

    @Test
    fun moveTracksFromAndToFavoritesNeverStripsSourcePlaylist() {
        assertFalse(
            CollectionRepository.shouldMoveRemoveFromSource(
                sourceId = "music",
                targetId = CollectionRepository.FAVORITES_ID,
            )
        )
        assertFalse(
            CollectionRepository.shouldMoveRemoveFromSource(
                sourceId = CollectionRepository.FAVORITES_ID,
                targetId = "user_1",
            )
        )
        assertFalse(
            CollectionRepository.shouldMoveRemoveFromSource(
                sourceId = CollectionRepository.ALL_ID,
                targetId = "user_1",
            )
        )
        assertFalse(
            CollectionRepository.shouldMoveRemoveFromSource(
                sourceId = "music",
                targetId = CollectionRepository.TRASH_ID,
            )
        )
        assertFalse(
            CollectionRepository.shouldMoveRemoveFromSource(
                sourceId = "music",
                targetId = "music",
            )
        )
        assertFalse(
            CollectionRepository.shouldMoveRemoveFromSource(
                sourceId = null,
                targetId = "user_1",
            )
        )
        assertTrue(
            CollectionRepository.shouldMoveRemoveFromSource(
                sourceId = "music",
                targetId = "user_1",
            )
        )
    }

    @Test
    fun smartAudioAndMetadataRulesFilterCorrectly() {
        val flac = Track(
            id = 10L,
            title = "باران عشق",
            artist = "همایون شجریان",
            album = "آلبوم اول",
            durationMs = 240_000L,
            contentUri = "content://media/10",
            folder = "Lossless",
            filename = "track.flac",
            sizeBytes = 25_000_000L,
            dateAddedSec = 1_700_000_000L,
            bitrateKbps = 960,
            mimeType = "audio/flac",
            year = 2022,
            trackNumber = 3,
            genre = "Traditional Persian",
        )
        val lowMp3 = Track(
            id = 11L,
            title = "Summer Remix",
            artist = null,
            album = null,
            durationMs = 150_000L,
            contentUri = "content://media/11",
            folder = "Downloads",
            filename = "summer.mp3",
            sizeBytes = 1_800_000L,
            dateAddedSec = 1_600_000_000L,
            bitrateKbps = 96,
            mimeType = "audio/mpeg",
            year = 2005,
            trackNumber = 0,
            genre = "Electronic",
        )

        val hiRes = CollectionRule.Bitrate(minKbps = 320)
        assertTrue(hiRes.matches(flac))
        assertFalse(hiRes.matches(lowMp3))

        val lossless = CollectionRule.Format(setOf(CollectionRule.Format.AudioFormat.FLAC_LOSSLESS))
        assertTrue(lossless.matches(flac))
        assertFalse(lossless.matches(lowMp3))

        val persian = CollectionRule.Script(setOf(CollectionRule.Script.TextScript.PERSIAN_ARABIC))
        assertTrue(persian.matches(flac))
        assertFalse(persian.matches(lowMp3))

        val modernYear = CollectionRule.Year(minYear = 2020)
        assertTrue(modernYear.matches(flac))
        assertFalse(modernYear.matches(lowMp3))

        val genreRule = CollectionRule.Genre("persian|rock")
        assertTrue(genreRule.matches(flac))
        assertFalse(genreRule.matches(lowMp3))

        val excludeDownloads = CollectionRule.Folder(setOf("Downloads"), exclude = true)
        assertTrue(excludeDownloads.matches(flac))
        assertFalse(excludeDownloads.matches(lowMp3))

        assertTrue(CollectionRule.compileRegex("remix|live").isSuccess)
        assertTrue(CollectionRule.compileRegex("[unclosed").isFailure)
    }

    @Test
    fun statefulTrackRulesUseEvalContextAccurately() {
        val tPlayed = track(1L, dateAddedSec = 1_700_000_000L)
        val tSkipped = track(2L, artist = null, album = null, dateAddedSec = 1_699_900_000L)
        val tRecent = track(3L, dateAddedSec = 1_700_050_000L)

        val ctx = RuleEvalContext(
            playedIds = setOf(1L),
            playCounts = mapOf(1L to 4, 2L to 0),
            skipCounts = mapOf(2L to 3),
            savedPositions = mapOf(2L to 25_000L),
            favoriteIds = setOf(1L),
            bookmarkedIds = setOf(1L),
            anyLyricsIds = setOf(1L, 3L),
            syncedLyricsIds = setOf(1L),
            manualPlaylistTrackIds = setOf(1L),
            nowEpochSec = 1_700_100_000L,
        )

        assertFalse(CollectionRule.TrackState(CollectionRule.TrackState.StateKind.UNPLAYED).matches(tPlayed, ctx))
        assertTrue(CollectionRule.TrackState(CollectionRule.TrackState.StateKind.UNPLAYED).matches(tSkipped, ctx))
        assertTrue(CollectionRule.TrackState(CollectionRule.TrackState.StateKind.MOST_PLAYED).matches(tPlayed, ctx))
        assertTrue(CollectionRule.TrackState(CollectionRule.TrackState.StateKind.HIGH_SKIP).matches(tSkipped, ctx))
        assertTrue(CollectionRule.TrackState(CollectionRule.TrackState.StateKind.IN_PROGRESS).matches(tSkipped, ctx))
        assertTrue(CollectionRule.TrackState(CollectionRule.TrackState.StateKind.HAS_LYRICS_SYNCED).matches(tPlayed, ctx))
        assertFalse(CollectionRule.TrackState(CollectionRule.TrackState.StateKind.HAS_LYRICS_SYNCED).matches(tRecent, ctx))
        assertTrue(CollectionRule.TrackState(CollectionRule.TrackState.StateKind.HAS_ANY_LYRICS).matches(tRecent, ctx))
        assertTrue(CollectionRule.TrackState(CollectionRule.TrackState.StateKind.NO_LYRICS).matches(tSkipped, ctx))
        assertTrue(CollectionRule.TrackState(CollectionRule.TrackState.StateKind.MISSING_TAGS).matches(tSkipped, ctx))
        assertTrue(CollectionRule.TrackState(CollectionRule.TrackState.StateKind.UNORGANIZED).matches(tRecent, ctx))
        assertFalse(CollectionRule.TrackState(CollectionRule.TrackState.StateKind.UNORGANIZED).matches(tPlayed, ctx))
        assertTrue(CollectionRule.TrackState(CollectionRule.TrackState.StateKind.RECENT_30_DAYS).matches(tRecent, ctx))
    }

    @Test
    fun compoundAndOrRulesEvaluateNestedCombinationsCorrectly() {
        val favLowBitrate = Track(
            id = 100L, title = "Old Classic", artist = "A", album = "B",
            durationMs = 200_000L, contentUri = "content://media/100",
            folder = "Music", filename = "old.mp3", sizeBytes = 1_000_000L,
            dateAddedSec = 1_700_000_000L, bitrateKbps = 96,
        )
        val nonFavLowBitrate = favLowBitrate.copy(id = 101L, title = "Junk Clip")
        val highSkipHiRes = favLowBitrate.copy(id = 102L, title = "Skipped Track", bitrateKbps = 320)

        val ctx = RuleEvalContext(
            favoriteIds = setOf(100L),
            skipCounts = mapOf(102L to 4),
            playCounts = mapOf(102L to 1),
        )

        // (Bitrate <= 127 AND NOT Favorite) OR HighSkip
        val smartCleanup = CollectionRule.Or(
            listOf(
                CollectionRule.TrackState(CollectionRule.TrackState.StateKind.HIGH_SKIP),
                CollectionRule.And(
                    listOf(
                        CollectionRule.Bitrate(maxKbps = 127),
                        CollectionRule.Not(CollectionRule.TrackState(CollectionRule.TrackState.StateKind.IS_FAVORITE)),
                    )
                ),
            )
        )

        assertFalse(smartCleanup.matches(favLowBitrate, ctx))
        assertTrue(smartCleanup.matches(nonFavLowBitrate, ctx))
        assertTrue(smartCleanup.matches(highSkipHiRes, ctx))

        assertTrue(EnglishStrings.studio.presetTexts.containsKey("unplayed"))
        assertTrue(PersianStrings.studio.presetTexts.containsKey("road"))
        assertEquals("unplayed", CollectionRepository.UNPLAYED_ID)
    }
}

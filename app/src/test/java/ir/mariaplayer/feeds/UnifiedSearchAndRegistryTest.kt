package ir.mariaplayer.feeds

import ir.mariaplayer.comparatorFor
import ir.mariaplayer.data.SortMode
import ir.mariaplayer.data.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UnifiedSearchAndRegistryTest {

    private fun track(
        id: Long,
        title: String,
        artist: String? = null,
        album: String? = null,
        filename: String = "",
        folder: String = "",
        durationMs: Long = 180_000L,
        dateAddedSec: Long = 0L,
        sizeBytes: Long = 0L,
    ) = Track(
        id = id,
        title = title,
        artist = artist,
        album = album,
        durationMs = durationMs,
        contentUri = "content://media/external/audio/media/$id",
        filename = filename,
        folder = folder,
        dateAddedSec = dateAddedSec,
        sizeBytes = sizeBytes,
    )

    @Test
    fun registry_detectsSourceTypesAccurately() {
        assertEquals(FeedSourceType.TELEGRAM_CHANNEL, FeedFetcherRegistry.detectSourceType("@radiogeek"))
        assertEquals(FeedSourceType.TELEGRAM_CHANNEL, FeedFetcherRegistry.detectSourceType("https://t.me/s/jadi"))
        assertEquals(FeedSourceType.SOUNDCLOUD, FeedFetcherRegistry.detectSourceType("https://soundcloud.com/artist/track"))
        assertEquals(FeedSourceType.GITHUB_MEDIA, FeedFetcherRegistry.detectSourceType("https://github.com/org/repo"))
        assertEquals(FeedSourceType.WEB_AUDIO, FeedFetcherRegistry.detectSourceType("https://mymp3.ir/song.mp3"))
        assertEquals(FeedSourceType.PODCAST_RSS, FeedFetcherRegistry.detectSourceType("https://example.com/feed.xml"))
    }

    @Test
    fun registry_normalizesAndDeduplicatesInputUrls() {
        val urls = FeedFetcherRegistry.normalizeInputUrls(
            rawText = "  @channelA \n\n @channelA \r\n https://t.me/channelB  ",
            sourceType = FeedSourceType.TELEGRAM_CHANNEL,
        )
        assertEquals(
            listOf("https://t.me/s/channelA", "https://t.me/s/channelB"),
            urls,
        )
    }

    @Test
    fun coordinator_filtersLocalTracksAcrossMetadataFields() {
        val tracks = listOf(
            track(1, title = "Shajarian", artist = "Homayoun", album = "Live", filename = "track01.mp3", folder = "Persian"),
            track(2, title = "Midnight City", artist = "M83", album = "Hurry Up", filename = "m83.flac", folder = "Synth"),
            track(3, title = "Episode 10", artist = "Jadi", album = "Radio Geek", filename = "geek10.mp3", folder = "Podcasts"),
        )

        assertTrue(UnifiedSearchCoordinator.filterLocalTracks(tracks, "   ").isEmpty())
        assertEquals(listOf(1L), UnifiedSearchCoordinator.filterLocalTracks(tracks, "homayoun").map { it.id })
        assertEquals(listOf(2L), UnifiedSearchCoordinator.filterLocalTracks(tracks, "synth").map { it.id })
        assertEquals(listOf(3L), UnifiedSearchCoordinator.filterLocalTracks(tracks, "geek10").map { it.id })
    }

    @Test
    fun coordinator_filtersRemoteEntriesByScope() {
        val podcast = PodcastDirectoryEntry(
            id = "p1",
            title = "Tech Pod",
            emoji = "🎙️",
            author = "Host",
            description = "Podcast",
            category = PodcastCategory.TECH,
            language = CatalogLanguage.EN,
            sourceType = FeedSourceType.PODCAST_RSS,
            urls = listOf("https://example.com/rss"),
            searchSourceBadge = "Apple",
        )
        val scMusic = PodcastDirectoryEntry(
            id = "m1",
            title = "Ambient Mix",
            emoji = "☁️",
            author = "DJ",
            description = "Music",
            category = PodcastCategory.MUSIC_ARTS,
            language = CatalogLanguage.MULTI,
            sourceType = FeedSourceType.SOUNDCLOUD,
            urls = listOf("https://soundcloud.com/dj/mix"),
            searchSourceBadge = "SoundCloud",
        )
        val direct = PodcastDirectoryEntry(
            id = "d1",
            title = "@demo",
            emoji = "🏛️",
            author = "TELEGRAM",
            description = "https://t.me/s/demo",
            category = PodcastCategory.TELEGRAM_GITHUB,
            language = CatalogLanguage.MULTI,
            sourceType = FeedSourceType.TELEGRAM_CHANNEL,
            urls = listOf("https://t.me/s/demo"),
            searchSourceBadge = "Direct",
        )
        val all = listOf(podcast, scMusic, direct)

        assertEquals(3, UnifiedSearchCoordinator.filterRemoteByScope(all, UnifiedSearchScope.ALL).size)
        assertTrue(UnifiedSearchCoordinator.filterRemoteByScope(all, UnifiedSearchScope.LOCAL).isEmpty())
        assertEquals(
            listOf("p1", "d1"),
            UnifiedSearchCoordinator.filterRemoteByScope(all, UnifiedSearchScope.PODCASTS).map { it.id },
        )
        assertEquals(
            listOf("m1", "d1"),
            UnifiedSearchCoordinator.filterRemoteByScope(all, UnifiedSearchScope.MUSIC_RADIO).map { it.id },
        )
    }

    @Test
    fun coordinator_buildSmartDirectEntryDetectsLinksAndHandles() {
        assertNull(UnifiedSearchCoordinator.buildSmartDirectEntry("ordinary search query"))

        val tg = UnifiedSearchCoordinator.buildSmartDirectEntry("@my_channel")
        assertNotNull(tg)
        assertEquals(FeedSourceType.TELEGRAM_CHANNEL, tg!!.sourceType)
        assertEquals(listOf("https://t.me/s/my_channel"), tg.urls)
        assertEquals("Direct", tg.searchSourceBadge)

        val sc = UnifiedSearchCoordinator.buildSmartDirectEntry("https://soundcloud.com/foo/bar")
        assertNotNull(sc)
        assertEquals(FeedSourceType.SOUNDCLOUD, sc!!.sourceType)
        assertEquals("Direct", sc.searchSourceBadge)
    }

    @Test
    fun comparatorFor_sortsTitleAndRecentCorrectly() {
        val a = track(1, title = "Alpha", dateAddedSec = 100L)
        val b = track(2, title = "beta", dateAddedSec = 300L)
        val c = track(3, title = "Gamma", dateAddedSec = 200L)

        assertEquals(
            listOf(1L, 2L, 3L),
            listOf(c, b, a).sortedWith(comparatorFor(SortMode.TITLE, ascending = true)).map { it.id },
        )
        assertEquals(
            listOf(2L, 3L, 1L),
            listOf(a, c, b).sortedWith(comparatorFor(SortMode.RECENT, ascending = false)).map { it.id },
        )
    }
}

package ir.mariaplayer.feeds

import androidx.media3.common.PlaybackException
import ir.mariaplayer.comparatorFor
import ir.mariaplayer.data.Collection
import ir.mariaplayer.data.CollectionRepository
import ir.mariaplayer.data.CollectionRule
import ir.mariaplayer.data.LibraryPrefs
import ir.mariaplayer.data.SortMode
import ir.mariaplayer.playback.PlaybackService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedParsersAndModelsTest {

    @Test
    fun parseRssOrAtom_handlesPersianCdataAndDurations() {
        val rss = """
            <?xml version="1.0" encoding="UTF-8"?>
            <rss version="2.0" xmlns:itunes="http://www.itunes.com/dtds/podcast-1.0.dtd">
              <channel>
                <title><![CDATA[رادیو جادی]]></title>
                <description>پادکست گیک‌ها</description>
                <itunes:author>جادی</itunes:author>
                <itunes:image href="https://example.com/radiogeek.jpg"/>
                <item>
                  <title><![CDATA[شماره ۱۵۰: لینوکس و آزادی]]></title>
                  <pubDate>Mon, 10 Feb 2025 18:30:00 +0000</pubDate>
                  <itunes:duration>01:05:30</itunes:duration>
                  <enclosure url="https://cdn.example.com/ep150.mp3" length="52428800" type="audio/mpeg"/>
                </item>
                <item>
                  <title>Episode 149 &amp; Bonus</title>
                  <itunes:duration>42:15</itunes:duration>
                  <enclosure url="https://cdn.example.com/ep149.m4a" length="1200000" type="audio/mp4"/>
                </item>
              </channel>
            </rss>
        """.trimIndent()

        val res = FeedParsersAndFetcher.parseRssOrAtom("feed_radiogeek", rss)
        assertEquals(2, res.episodes.size)
        assertEquals("رادیو جادی", res.title)
        assertEquals("https://example.com/radiogeek.jpg", res.artworkUrl)

        val ep1 = res.episodes[0]
        assertEquals("شماره ۱۵۰: لینوکس و آزادی", ep1.title)
        assertEquals("جادی", ep1.artist)
        assertEquals(3930_000L, ep1.durationMs)
        assertTrue(ep1.id < 0L)
        assertTrue(ep1.pubDateSec > 1_700_000_000L)

        val ep2 = res.episodes[1]
        assertEquals("Episode 149 & Bonus", ep2.title)
        assertEquals(2535_000L, ep2.durationMs)
        assertEquals("audio/mp4", ep2.mimeType)
    }

    @Test
    fun telegramNormalizationAndHtmlParser_extractsAudioPosts() {
        assertEquals(
            "https://t.me/s/masoudsoftpodcast",
            FeedParsersAndFetcher.normalizeTelegramUrl("@masoudsoftpodcast"),
        )
        assertEquals(
            "https://t.me/s/masoudsoftpodcast",
            FeedParsersAndFetcher.normalizeTelegramUrl("https://t.me/masoudsoftpodcast"),
        )
        assertEquals(FeedSourceType.TELEGRAM_CHANNEL, FeedParsersAndFetcher.detectSourceType("@masoudsoftpodcast"))

        val html = """
            <html>
              <head>
                <meta property="og:title" content="masoudsoftpodcast"/>
                <meta property="og:image" content="https://cdn.t.me/avatar.jpg"/>
              </head>
              <body>
                <div class="tgme_widget_message_wrap">
                  <div class="tgme_widget_message_audio_title">اپیزود اول: معماری</div>
                  <div class="tgme_widget_message_audio_performer">مسعود</div>
                  <div class="tgme_widget_message_audio_duration">12:30</div>
                  <audio src="https://cdn.t.me/audio/ep1.ogg"></audio>
                  <time datetime="2025-01-15T10:00:00Z"></time>
                </div>
                <div class="tgme_widget_message_wrap">
                  <div class="tgme_widget_message_text">اپیزود دوم جدید</div>
                  <a href="https://files.example.com/talk_02.mp3">download</a>
                </div>
              </body>
            </html>
        """.trimIndent()

        val res = FeedParsersAndFetcher.parseTelegramPublicHtml("feed_masoudsoft", html, "https://t.me/s/masoudsoftpodcast")
        assertEquals("masoudsoftpodcast", res.title)
        assertEquals("https://cdn.t.me/avatar.jpg", res.artworkUrl)
        assertEquals(2, res.episodes.size)
        // Reversed -> newest first
        assertEquals("اپیزود دوم جدید", res.episodes[0].title)
        assertEquals("https://files.example.com/talk_02.mp3", res.episodes[0].audioUrl)
        assertEquals("اپیزود اول: معماری", res.episodes[1].title)
        assertEquals("مسعود", res.episodes[1].artist)
        assertEquals(750_000L, res.episodes[1].durationMs)
    }

    @Test
    fun gitHubTreeParser_handlesMablueDirectories() {
        val podUrl = "https://github.com/mablue/mablue.github.io/tree/main/media/podcast"
        val loc = FeedParsersAndFetcher.parseGitHubTreeUrl(podUrl)
        assertNotNull(loc)
        assertEquals("mablue", loc!!.owner)
        assertEquals("mablue.github.io", loc.repo)
        assertEquals("main", loc.branch)
        assertEquals("media/podcast", loc.path)
        assertEquals(FeedSourceType.GITHUB_MEDIA, FeedParsersAndFetcher.detectSourceType(podUrl))

        val html = """
            <a href="/mablue/mablue.github.io/blob/main/media/podcast/01_intro_talk.mp3">01</a>
            <a href="/mablue/mablue.github.io/blob/main/media/podcast/readme.md">readme</a>
            <a href="/mablue/mablue.github.io/blob/main/media/podcast/02_song.m4a">02</a>
        """.trimIndent()
        val eps = FeedParsersAndFetcher.parseGitHubTreeHtml("feed_mablue", html, loc, "Mablue")
        assertEquals(2, eps.size)
        assertEquals(
            "https://raw.githubusercontent.com/mablue/mablue.github.io/main/media/podcast/01_intro_talk.mp3",
            eps[0].audioUrl,
        )
        assertEquals("01 intro talk", eps[0].title)
        assertEquals("audio/mp4", eps[1].mimeType)
    }

    @Test
    fun parseM3uPlaylist_resolvesRelativeAndAbsoluteEntries() {
        val m3u = """
            #EXTM3U
            #EXTINF:185,First Track
            tracks/one.mp3
            #EXTINF:240,Second Track
            https://cdn.example.com/two.opus
        """.trimIndent()

        val res = FeedParsersAndFetcher.parseWebAudioOrM3u("f1", m3u, "https://example.com/mix/list.m3u", "Mix")
        assertEquals(2, res.episodes.size)
        assertEquals("https://example.com/mix/tracks/one.mp3", res.episodes[0].audioUrl)
        assertEquals(185_000L, res.episodes[0].durationMs)
        assertEquals("First Track", res.episodes[0].title)
        assertEquals("audio/opus", res.episodes[1].mimeType)
    }

    @Test
    fun syncPolicy_enforcesIntervalWithoutRetrySpam() {
        val t0 = 1_700_000_000_000L
        val freshFeed = FeedSubscription(
            id = "f1",
            label = "Test",
            sourceType = FeedSourceType.PODCAST_RSS,
            urls = listOf("https://example.com/rss"),
        )
        assertTrue(FeedSyncPolicy.shouldAutoSync(freshFeed, globalHours = 12, nowMs = t0))

        // Failed attempt at t0: must NOT retry at +10s, +1h, or +11h59m!
        val failedOnce = freshFeed.copy(lastAttemptMs = t0, lastError = "Offline / DNS unavailable")
        assertFalse(FeedSyncPolicy.shouldAutoSync(failedOnce, globalHours = 12, nowMs = t0 + 10_000L))
        assertFalse(FeedSyncPolicy.shouldAutoSync(failedOnce, globalHours = 12, nowMs = t0 + 11 * 3_600_000L))
        assertTrue(FeedSyncPolicy.shouldAutoSync(failedOnce, globalHours = 12, nowMs = t0 + 12 * 3_600_000L))

        // Manual-only never auto-syncs
        assertFalse(FeedSyncPolicy.shouldAutoSync(freshFeed.copy(autoSyncHours = -1), globalHours = 12, nowMs = t0))
        assertFalse(FeedSyncPolicy.shouldAutoSync(freshFeed, globalHours = -1, nowMs = t0))
    }

    @Test
    fun feedJsonAndCollectionResolution_roundTripAndFilterCorrectly() {
        val sub = FeedSubscription(
            id = "feed_custom",
            label = "🐧 جادی",
            sourceType = FeedSourceType.PODCAST_RSS,
            urls = listOf("https://anchor.fm/s/6048890/podcast/rss"),
            autoSyncHours = 6,
            lastAttemptMs = 1000L,
            lastSuccessMs = 1000L,
        )
        val ep1 = FeedEpisode(
            id = stableFeedTrackId("https://cdn.example.com/1.mp3"),
            feedId = "feed_custom",
            title = "Ep 1",
            audioUrl = "https://cdn.example.com/1.mp3",
            durationMs = 600_000L,
        )
        val ep2 = FeedEpisode(
            id = stableFeedTrackId("https://cdn.example.com/2.mp3"),
            feedId = "feed_custom",
            title = "Ep 2",
            audioUrl = "https://cdn.example.com/2.mp3",
            durationMs = 700_000L,
        )
        val cfg = FeedConfig(
            globalSyncIntervalHours = 12,
            feeds = listOf(sub),
            cachedEpisodes = mapOf("feed_custom" to listOf(ep1, ep2)),
            deletedDefaultIds = setOf(FeedRepository.DEFAULT_MABLUE_ID),
        )
        val decoded = FeedJson.decodeConfig(FeedJson.encodeConfig(cfg))
        assertEquals(cfg, decoded)

        val feedTracks = decoded.cachedEpisodes["feed_custom"]!!.map { it.toTrack(sub.label, sub.sourceType) }
        val coll = Collection(
            id = "col_custom",
            label = sub.label,
            rule = CollectionRule.Feed("feed_custom"),
        )
        val resolvedAll = CollectionRepository.resolveTracks(
            allTracks = emptyList(),
            collection = coll,
            feedTracksByFeedId = mapOf("feed_custom" to feedTracks),
        )
        assertEquals(2, resolvedAll.size)

        val resolvedFiltered = CollectionRepository.resolveTracks(
            allTracks = emptyList(),
            collection = coll,
            trashedIds = setOf(ep1.id),
            feedTracksByFeedId = mapOf("feed_custom" to feedTracks),
        )
        assertEquals(listOf(ep2.id), resolvedFiltered.map { it.id })
    }

    @Test
    fun podcastDirectory_containsRequiredDefaultsAndLanguages() {
        val list = PodcastDirectory.curated
        assertTrue(list.any { it.urls.any { u -> "anchor.fm/s/6048890" in u } })
        assertTrue(list.any { it.id == "cat_mymp3" && it.urls.any { u -> "mymp3.ir" in u } })
        assertTrue(list.any { it.urls.any { u -> "mablue/mablue.github.io/tree/main/media/podcast" in u } })
        assertTrue(list.any { it.urls.any { u -> "mablue/mablue.github.io/tree/main/media/music" in u } })
        assertTrue(list.count { it.language == CatalogLanguage.FA } >= 10)
        assertTrue(list.count { it.language == CatalogLanguage.EN } >= 10)
        assertTrue(list.any { it.language == CatalogLanguage.AR })
        assertTrue(list.any { it.language == CatalogLanguage.TR })
    }

    @Test
    fun parseRssOrAtom_cleansEntitiesBidiMarksSelfClosingTitleAndAtomAuthor() {
        val lrm = "\u200E"
        val zwnj = "\u200C"
        val atom = """
            <?xml version="1.0" encoding="UTF-8"?>
            <feed xmlns="http://www.w3.org/2005/Atom" xmlns:itunes="http://www.itunes.com/dtds/podcast-1.0.dtd">
              <title>${lrm}طبقه${zwnj}۱۶ &ndash; فصل دوم</title>
              <author><name>سهیل &amp; دوستان</name></author>
              <entry>
                <title/>
                <itunes:title>&lt;b&gt;What&amp;#39;s&lt;/b&gt; New &rsquo;25 &laquo;سلام${lrm} دنیا&raquo;</itunes:title>
                <published>2025-03-01T12:00:00Z</published>
                <link rel="enclosure" type="audio/mpeg" href="https://cdn.example.com/e1.mp3"/>
              </entry>
            </feed>
        """.trimIndent()

        val res = FeedParsersAndFetcher.parseRssOrAtom("f_atom", atom)
        assertEquals("طبقه\u200C۱۶ – فصل دوم", res.title)
        assertEquals(1, res.episodes.size)
        val ep = res.episodes[0]
        assertEquals("What's New ’25 «سلام دنیا»", ep.title)
        assertEquals("سهیل & دوستان", ep.artist)
        assertTrue(ep.pubDateSec > 1_700_000_000L)
    }

    @Test
    fun parseWebAudioOrM3u_extractsEmbeddedJsonEpisodesAndPreservesPlus() {
        val html = """
            <html>
              <head><title>MasoudSoft Podcast</title></head>
              <body>
                <script>
                  const PODCASTS = [
                    {"title":"MasoudSoft E000 (Intro)","file":"./media/podcast/MasoudSoft_E000.opus"},
                    {"title":"MasoudSoft E112 (C++)","file":"./media/podcast/MasoudSoft_E112_C++.opus"}
                  ];
                </script>
              </body>
            </html>
        """.trimIndent()

        val res = FeedParsersAndFetcher.parseWebAudioOrM3u(
            feedId = FeedRepository.DEFAULT_MASOUDSOFT_ID,
            body = html,
            baseUrl = "https://masoudsoft.ir/",
            albumLabel = "🛸 masoudsoftpodcast",
        )
        assertEquals(2, res.episodes.size)
        assertEquals("MasoudSoft E000 (Intro)", res.episodes[0].title)
        assertEquals("https://masoudsoft.ir/media/podcast/MasoudSoft_E000.opus", res.episodes[0].audioUrl)
        assertEquals("https://masoudsoft.ir/media/podcast/MasoudSoft_E112_C++.opus", res.episodes[1].audioUrl)
        assertEquals("MasoudSoft_E112_C++.opus", FeedEpisode.extractFilename(res.episodes[1].audioUrl))
        assertEquals("audio/opus", res.episodes[1].mimeType)
    }

    @Test
    fun parseWebAudioOrM3u_extractsMyMp3TrackCardsWithMetadataAndDeduplicates() {
        val html = """
            <html>
              <head>
                <title>New Persian Music &amp; MP3 Downloads | MyMP3</title>
              </head>
              <body>
                <article class="track-row" data-title="Del Del" data-artist="Siavash Kazemi" data-cover="https://mymp3.ir/wp-content/uploads/2026/12/Siavash%20Kazemi%20-%20Del%20Del.webp" data-audio="https://dl.mymp3.ir/artist/Siavash%20Kazemi/Siavash%20Kazemi%20-%20Del%20Del.mp3">
                  <div class="track-info">
                    <a class="track-title" href="https://mymp3.ir/songs/siavash-kazemi-del-del/">Listen to Del Del by Siavash Kazemi</a>
                    <span class="track-date">Dec 17, 2026</span>
                  </div>
                  <div class="track-actions">
                    <button class="play-action" data-audio="https://dl.mymp3.ir/artist/Siavash%20Kazemi/Siavash%20Kazemi%20-%20Del%20Del.mp3" data-title="Del Del">Play</button>
                    <a class="download-btn" href="https://dl.mymp3.ir/artist/Siavash%20Kazemi/Siavash%20Kazemi%20-%20Del%20Del.mp3">Download</a>
                  </div>
                </article>
                <article class="track-row" data-title="Gelin Qizim" data-artist="Afshin Azari" data-cover="https://mymp3.ir/wp-content/uploads/2026/12/Afshin Azari - Gelin Qizim.webp" data-audio="https://dl.mymp3.ir/artist/Afshin%20Azari/Afshin%20Azari%20-%20Gelin%20Qizim.mp3">
                  <span class="track-date">Dec 16, 2026</span>
                </article>
              </body>
            </html>
        """.trimIndent()

        val res = FeedParsersAndFetcher.parseWebAudioOrM3u(
            feedId = FeedRepository.DEFAULT_MASOUDSOFT_ID,
            body = html,
            baseUrl = "https://mymp3.ir/",
            albumLabel = "🎧 موزیک ایرانی",
        )
        assertEquals(2, res.episodes.size)
        val first = res.episodes[0]
        assertEquals("Del Del", first.title)
        assertEquals("Siavash Kazemi", first.artist)
        assertEquals("https://dl.mymp3.ir/artist/Siavash%20Kazemi/Siavash%20Kazemi%20-%20Del%20Del.mp3", first.audioUrl)
        assertEquals("https://mymp3.ir/wp-content/uploads/2026/12/Siavash%20Kazemi%20-%20Del%20Del.webp", first.artworkUrl)
        assertTrue(first.pubDateSec > 1_790_000_000L)

        val second = res.episodes[1]
        assertEquals("Gelin Qizim", second.title)
        assertEquals("Afshin Azari", second.artist)
        assertEquals("https://mymp3.ir/wp-content/uploads/2026/12/Afshin%20Azari%20-%20Gelin%20Qizim.webp", second.artworkUrl)
        assertTrue(first.pubDateSec > second.pubDateSec)
    }

    @Test
    fun telegramParser_extractsVoiceDurationFromTimeTag() {
        val html = """
            <html>
              <head><meta property="og:title" content="Radio Sample"/></head>
              <body>
                <div class="tgme_widget_message_wrap" data-post="radiosample/42">
                  <div class="tgme_widget_message_text">Voice Episode 42</div>
                  <audio class="tgme_widget_message_voice" src="https://cdn1.telesco.pe/file/voice42.ogg"></audio>
                  <time class="tgme_widget_message_voice_duration">04:15</time>
                  <time datetime="2025-04-01T08:00:00Z"></time>
                </div>
              </body>
            </html>
        """.trimIndent()

        val res = FeedParsersAndFetcher.parseTelegramPublicHtml("f_tg", html, "https://t.me/s/radiosample")
        assertEquals(1, res.episodes.size)
        assertEquals("Voice Episode 42", res.episodes[0].title)
        assertEquals(255_000L, res.episodes[0].durationMs)
    }

    @Test
    fun libraryPrefs_feedsDefaultToRecentDescendingAndRespectUserOverride() {
        val feedColl = Collection(
            id = "col_feed_jadi",
            label = "🐧 رادیو جادی",
            rule = CollectionRule.Feed("feed_jadi"),
        )
        val localColl = Collection(
            id = CollectionRepository.ALL_ID,
            label = "All",
            rule = CollectionRule.All,
        )

        val encoded = LibraryPrefs.encodeFeedSortOverrides(
            mapOf("col_feed_other" to (SortMode.TITLE to true)),
        )
        val overrides = LibraryPrefs.parseFeedSortOverrides(encoded)

        // Feed without override defaults to RECENT descending (newest first)
        assertEquals(
            SortMode.RECENT to false,
            LibraryPrefs.effectiveSortFor(feedColl, SortMode.TITLE, true, overrides),
        )
        // Local tab keeps global sort
        assertEquals(
            SortMode.TITLE to true,
            LibraryPrefs.effectiveSortFor(localColl, SortMode.TITLE, true, overrides),
        )
        // Feed with explicit user override keeps user choice
        val feedCollOverridden = feedColl.copy(id = "col_feed_other")
        assertEquals(
            SortMode.TITLE to true,
            LibraryPrefs.effectiveSortFor(feedCollOverridden, SortMode.RECENT, false, overrides),
        )

        // Un-dated feed tracks tie-break descending so E112 precedes E000 under RECENT desc
        val e000 = FeedEpisode(
            id = -1L, feedId = "f", title = "MasoudSoft E000",
            audioUrl = "https://masoudsoft.ir/0.opus", pubDateSec = 0L,
        ).toTrack("MasoudSoft", FeedSourceType.WEB_AUDIO)
        val e112 = FeedEpisode(
            id = -2L, feedId = "f", title = "MasoudSoft E112",
            audioUrl = "https://masoudsoft.ir/112.opus", pubDateSec = 0L,
        ).toTrack("MasoudSoft", FeedSourceType.WEB_AUDIO)
        val sorted = listOf(e000, e112).sortedWith(comparatorFor(SortMode.RECENT, ascending = false))
        assertEquals(listOf("MasoudSoft E112", "MasoudSoft E000"), sorted.map { it.title })
    }

    @Test
    fun networkStatus_and_playbackErrorClassification() {
        assertTrue(NetworkStatus.isRemoteHttpUri("https://masoudsoft.ir/media/podcast/E112.opus"))
        assertTrue(NetworkStatus.isRemoteHttpUri("  HTTP://cdn.example.com/a.mp3  "))
        assertFalse(NetworkStatus.isRemoteHttpUri("content://media/external/audio/media/42"))
        assertFalse(NetworkStatus.isRemoteHttpUri("file:///sdcard/Music/song.mp3"))
        assertFalse(NetworkStatus.isRemoteHttpUri(null))
        assertFalse(NetworkStatus.isRemoteHttpUri("   "))

        assertTrue(PlaybackService.isNetworkPlaybackError(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED))
        assertTrue(PlaybackService.isNetworkPlaybackError(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT))
        assertTrue(PlaybackService.isNetworkPlaybackError(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS))
        assertTrue(PlaybackService.isNetworkPlaybackError(PlaybackException.ERROR_CODE_IO_UNSPECIFIED))
        assertFalse(PlaybackService.isNetworkPlaybackError(PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND))
        assertFalse(PlaybackService.isNetworkPlaybackError(PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED))
        assertFalse(PlaybackService.isNetworkPlaybackError(PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED))

        val nestedUnknownHost = RuntimeException("outer", java.io.IOException("inner", java.net.UnknownHostException("no network")))
        assertTrue(PlaybackService.isUnresolvableHostError(nestedUnknownHost))
        assertFalse(PlaybackService.isUnresolvableHostError(java.io.FileNotFoundException("missing.mp3")))
        assertFalse(PlaybackService.isUnresolvableHostError(null))
    }

    @Test
    fun directoryAndDetection_supportSoundCloudArchiveHearThisAndRokhTelegram() {
        val list = PodcastDirectory.curated
        assertTrue(list.any { it.id == "cat_rokh_tg" && it.urls.any { u -> "t.me/s/rokhpodcast" in u } })
        assertTrue(list.any { it.id == "cat_radiojavan_tg" && it.urls.any { u -> "t.me/s/radiojavan" in u } })
        assertTrue(list.any { it.id == "cat_sc_persian_jazz" && it.sourceType == FeedSourceType.SOUNDCLOUD })

        assertEquals(FeedSourceType.SOUNDCLOUD, FeedParsersAndFetcher.detectSourceType("https://soundcloud.com/shajarian/sets/homayoun"))
        assertEquals(FeedSourceType.SOUNDCLOUD, FeedParsersAndFetcher.detectSourceType("https://snd.sc/abc123"))
        assertEquals(FeedSourceType.WEB_AUDIO, FeedParsersAndFetcher.detectSourceType("https://archive.org/details/sample_audio"))
        assertEquals(FeedSourceType.WEB_AUDIO, FeedParsersAndFetcher.detectSourceType("https://hearthis.at/dj-sample/"))
        assertEquals(FeedSourceType.WEB_AUDIO, FeedParsersAndFetcher.detectSourceType("https://mymp3.ir/"))
        assertEquals("application/x-mpegURL", FeedEpisode.guessMimeFromUrl("https://soundcloud.com/artist/track"))
        assertEquals("application/x-mpegURL", FeedEpisode.guessMimeFromUrl("https://cdn.example.com/stream/playlist.m3u8"))
    }

    @Test
    fun soundCloudTrackJson_parsesHlsProgressiveAndRoundTripsConfig() {
        val hlsJson = org.json.JSONObject(
            """
            {
              "kind": "track",
              "id": 987654,
              "title": "Nava in Dashti",
              "permalink_url": "https://soundcloud.com/ostad/nava-dashti",
              "duration": 215000,
              "created_at": "2024-06-15T12:00:00Z",
              "artwork_url": "https://i1.sndcdn.com/artworks-abc-large.jpg",
              "user": { "username": "Ostad Ensemble" },
              "media": {
                "transcodings": [
                  { "url": "https://api-v2.soundcloud.com/media/1/hls", "format": { "protocol": "hls", "mime_type": "audio/mp4; codecs=\"mp4a.40.2\"" } }
                ]
              }
            }
            """.trimIndent(),
        )
        val hlsEp = ExternalAudioSources.parseSoundCloudTrack("feed_sc", hlsJson, "Jazz")
        assertNotNull(hlsEp)
        assertEquals("Nava in Dashti", hlsEp!!.title)
        assertEquals("Ostad Ensemble", hlsEp.artist)
        assertEquals("application/x-mpegURL", hlsEp.mimeType)
        assertEquals("https://i1.sndcdn.com/artworks-abc-t500x500.jpg", hlsEp.artworkUrl)
        assertEquals(215_000L, hlsEp.durationMs)

        val progJson = org.json.JSONObject(
            """
            {
              "kind": "track",
              "id": 112233,
              "title": "Direct Prog Track",
              "permalink_url": "https://soundcloud.com/artist/prog-track",
              "duration": 180000,
              "user": { "username": "ArtistX" },
              "media": {
                "transcodings": [
                  { "url": "https://api-v2.soundcloud.com/media/2/prog", "format": { "protocol": "progressive", "mime_type": "audio/mpeg" } }
                ]
              }
            }
            """.trimIndent(),
        )
        val progEp = ExternalAudioSources.parseSoundCloudTrack("feed_sc", progJson, "Mix")
        assertNotNull(progEp)
        assertEquals("audio/mpeg", progEp!!.mimeType)

        val scSub = FeedSubscription(
            id = "feed_sc",
            label = "☁️ Persian Jazz",
            sourceType = FeedSourceType.SOUNDCLOUD,
            urls = listOf("https://soundcloud.com/step-one-muscat/sets/persian-jazz"),
        )
        val cfg = FeedConfig(feeds = listOf(scSub), cachedEpisodes = mapOf("feed_sc" to listOf(hlsEp, progEp)))
        val decoded = FeedJson.decodeConfig(FeedJson.encodeConfig(cfg))
        assertEquals(FeedSourceType.SOUNDCLOUD, decoded.feeds.first().sourceType)
        assertEquals(2, decoded.cachedEpisodes["feed_sc"]?.size)
    }

    @Test
    fun telegramParser_cleansLeadingPunctuationAndIndexesMultiAudioLinks() {
        val html = """
            <html>
              <head><meta property="og:title" content="پادکست رخ"/></head>
              <body>
                <div class="tgme_widget_message_wrap" data-post="rokhpodcast/901">
                  <div class="tgme_widget_message_text">. داستان زندگی امیرکبیر - بخش اول</div>
                  <a href="https://open.acast.com/public/streams/rokh/ep1.mp3">لینک مستقیم اول</a>
                  <a href="https://open.acast.com/public/streams/rokh/ep2.mp3">لینک مستقیم دوم</a>
                  <time datetime="2025-05-01T10:00:00Z"></time>
                </div>
              </body>
            </html>
        """.trimIndent()

        val res = FeedParsersAndFetcher.parseTelegramPublicHtml("feed_rokh_telegram", html, "https://t.me/s/rokhpodcast")
        assertEquals(2, res.episodes.size)
        assertEquals("داستان زندگی امیرکبیر - بخش اول (1)", res.episodes[0].title)
        assertEquals("داستان زندگی امیرکبیر - بخش اول (2)", res.episodes[1].title)
    }
}

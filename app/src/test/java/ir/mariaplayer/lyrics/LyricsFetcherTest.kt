package ir.mariaplayer.lyrics

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.ConcurrentLinkedQueue

class LyricsFetcherTest {

    @Test
    fun parseLrclibSearchJsonCollectsValidEntriesAndRespectsBatchLimit() {
        val json = """
            [
              {"trackName":"Empty","artistName":"A","plainLyrics":"","syncedLyrics":""},
              {"trackName":"Song One","artistName":"Artist A","albumName":"Alb","duration":205,"plainLyrics":"Line 1\nLine 2\nLine 3\nLong enough lyrics body for testing purposes here","syncedLyrics":"[00:01.00] Line 1"},
              {"trackName":"Song Two","artistName":"Artist B","duration":180,"plainLyrics":"Plain two body text long enough for test","syncedLyrics":""},
              {"trackName":"Song Three","artistName":"Artist C","duration":190,"plainLyrics":"Plain three body text long enough for test","syncedLyrics":""}
            ]
        """.trimIndent()

        val out = ConcurrentLinkedQueue<LyricsResult>()
        LyricsFetcher.parseLrclibSearchJson(json, source = "lrclib-search", out = out, maxPerBatch = 2)

        val list = out.toList()
        assertEquals(2, list.size)
        assertEquals("Song One", list[0].title)
        assertEquals("Artist A", list[0].artist)
        assertEquals("Alb", list[0].album)
        assertEquals(205, list[0].durationSec)
        assertEquals("lrclib-search", list[0].source)
        assertEquals("Song Two", list[1].title)
    }

    @Test
    fun parseNeteaseSearchSongsParsesArtistsAndSortsByDurationProximity() {
        val json = """
            {
              "code": 200,
              "result": {
                "songs": [
                  {
                    "id": 101,
                    "name": "Track Far",
                    "artists": [{"name": "Alpha"}],
                    "album": {"name": "Album Far"},
                    "duration": 300000
                  },
                  {
                    "id": 202,
                    "name": "Track Close",
                    "ar": [{"name": "Beta"}, {"name": "Gamma"}],
                    "al": {"name": "Album Close"},
                    "dt": 201000
                  }
                ]
              }
            }
        """.trimIndent()

        val candidates = LyricsFetcher.parseNeteaseSearchSongs(json, targetDurationSec = 200)
        assertEquals(2, candidates.size)
        assertEquals(202L, candidates[0].id)
        assertEquals("Track Close", candidates[0].title)
        assertEquals("Beta, Gamma", candidates[0].artist)
        assertEquals("Album Close", candidates[0].album)
        assertEquals(201, candidates[0].durationSec)
    }

    @Test
    fun parseNeteaseLyricResponseParsesSyncedLrcAndDerivesPlainText() {
        val cand = LyricsFetcher.NeteaseCandidate(
            id = 202L,
            title = "Track Close",
            artist = "Beta",
            album = "Album Close",
            durationSec = 201,
        )
        val lrcBody = """
            {
              "code": 200,
              "lrc": {
                "lyric": "[00:05.10] First lyric line is long enough\n[00:10.25] Second lyric line continues here\n[00:15.50] Third lyric line finishes the verse"
              }
            }
        """.trimIndent()

        val res = LyricsFetcher.parseNeteaseLyricResponse(lrcBody, cand)
        assertNotNull(res)
        assertEquals("netease", res!!.source)
        assertEquals("Track Close", res.title)
        assertNotNull(res.syncedLyrics)
        assertTrue(res.plainLyrics!!.contains("First lyric line"))
        assertTrue(res.plainLyrics!!.contains("Third lyric line"))
    }

    @Test
    fun parseNeteaseLyricResponseRejectsNon200OrTooShort() {
        val cand = LyricsFetcher.NeteaseCandidate(1L, "T", "A", null, null)
        assertNull(LyricsFetcher.parseNeteaseLyricResponse("""{"code":404}""", cand))
        assertNull(LyricsFetcher.parseNeteaseLyricResponse("""{"code":200,"lrc":{"lyric":"[00:01.00] hi"}}""", cand))
    }

    @Test
    fun parseLyristResponseHandlesValidJsonAndRejectsHtmlOrShortResponses() {
        val body = """
            {
              "title": "Yellow",
              "artist": "Coldplay",
              "lyrics": "Look at the stars\nLook how they shine for you\nAnd everything you do\nYeah, they were all yellow"
            }
        """.trimIndent()
        val parsed = LyricsFetcher.parseLyristResponse(body, "fallbackTitle", "fallbackArtist")
        assertNotNull(parsed)
        assertEquals("lyrist", parsed!!.source)
        assertEquals("Yellow", parsed.title)
        assertEquals("Coldplay", parsed.artist)
        assertNull(parsed.syncedLyrics)

        val htmlFake = """{"lyrics":"<!DOCTYPE html><html><body>Access denied error page with lots of characters to pad length beyond sixty chars</body></html>"}"""
        assertNull(LyricsFetcher.parseLyristResponse(htmlFake, "T", "A"))
        assertNull(LyricsFetcher.parseLyristResponse("<html>error</html>", "T", "A"))
    }

    @Test
    fun parseTextylResponseBuildsSyncedLrcFromMillisecondsAndSeconds() {
        val json = """
            [
              {"seconds": 4.25, "lyrics": "First line of the song starts right here"},
              {"time": 12340, "line": "Second line comes in at twelve seconds"},
              {"time": 65080, "line": "Third line crosses the one minute mark cleanly"}
            ]
        """.trimIndent()

        val parsed = LyricsFetcher.parseTextylResponse(json, title = "Demo", artist = "Tester")
        assertNotNull(parsed)
        assertEquals("textyl", parsed!!.source)
        val synced = parsed.syncedLyrics!!
        assertTrue(synced.contains("[00:04.25] First line"))
        assertTrue(synced.contains("[00:12.34] Second line"))
        assertTrue(synced.contains("[01:05.08] Third line"))
    }

    @Test
    fun fetchAllReturnsEmptyImmediatelyOnBlankTitle() = runBlocking {
        val fetcher = LyricsFetcher()
        assertTrue(fetcher.fetchAll(title = "   ", artist = "Artist", durationSec = 200).isEmpty())
    }
}

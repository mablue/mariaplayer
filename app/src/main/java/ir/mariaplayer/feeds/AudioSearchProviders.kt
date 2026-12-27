package ir.mariaplayer.feeds

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.net.URLEncoder
import java.util.Locale

/**
 * Independent AudioSearchProvider implementations for podcasts, Persian music,
 * independent streams, audiobooks/archives, and live internet radio.
 */
object ApplePodcastSearchProvider : AudioSearchProvider {
    override val id = "apple_podcasts"
    override val badge = "Apple"

    override suspend fun search(query: String, languageFilter: CatalogLanguage): List<PodcastDirectoryEntry> {
        val enc = URLEncoder.encode(query, "UTF-8")
        val resp = FeedHttpClient.safeHttpGet(
            "https://itunes.apple.com/search?media=podcast&entity=podcast&limit=24&term=$enc"
        )
        if (resp.code !in 200..299 || resp.body.isBlank()) return emptyList()
        val arr = JSONObject(resp.body).optJSONArray("results") ?: return emptyList()
        val out = ArrayList<PodcastDirectoryEntry>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val feedUrl = o.optString("feedUrl", "").trim().takeIf { it.isNotEmpty() } ?: continue
            val title = o.optString("collectionName", "").ifBlank { o.optString("trackName", "Podcast") }
            val artist = o.optString("artistName", "")
            val genre = o.optString("primaryGenreName", "")
            val art = o.optString("artworkUrl600", "").ifBlank { o.optString("artworkUrl100", "") }
                .takeIf { it.isNotBlank() }
            out += PodcastDirectoryEntry(
                id = "apple_${o.optLong("collectionId", feedUrl.hashCode().toLong())}",
                title = title,
                emoji = "🎙️",
                author = artist,
                description = genre,
                category = PodcastDirectory.guessCategory(title, genre),
                language = PodcastDirectory.guessLanguageFromText("$title $artist"),
                sourceType = FeedSourceType.PODCAST_RSS,
                urls = listOf(feedUrl),
                artworkUrl = art,
                searchSourceBadge = badge,
            )
        }
        return out
    }
}

object FyydSearchProvider : AudioSearchProvider {
    override val id = "fyyd"
    override val badge = "Fyyd"

    override suspend fun search(query: String, languageFilter: CatalogLanguage): List<PodcastDirectoryEntry> {
        val enc = URLEncoder.encode(query, "UTF-8")
        val resp = FeedHttpClient.safeHttpGet("https://api.fyyd.de/0.2/search/podcast?count=18&term=$enc")
        if (resp.code !in 200..299 || resp.body.isBlank()) return emptyList()
        val arr = JSONObject(resp.body).optJSONArray("data") ?: return emptyList()
        val out = ArrayList<PodcastDirectoryEntry>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val feedUrl = o.optString("xmlURL", "").trim().takeIf { it.isNotEmpty() } ?: continue
            val title = o.optString("title", "Podcast")
            val desc = o.optString("description", "").take(140)
            val art = o.optString("smallImageURL", "").ifBlank { o.optString("imgURL", "") }.takeIf { it.isNotBlank() }
            val langCode = o.optString("language", "").lowercase()
            out += PodcastDirectoryEntry(
                id = "fyyd_${o.optLong("id", feedUrl.hashCode().toLong())}",
                title = title,
                emoji = "📻",
                author = o.optString("author", ""),
                description = desc,
                category = PodcastDirectory.guessCategory(title, desc),
                language = when {
                    langCode.startsWith("fa") -> CatalogLanguage.FA
                    langCode.startsWith("ar") -> CatalogLanguage.AR
                    langCode.startsWith("tr") -> CatalogLanguage.TR
                    langCode.startsWith("en") -> CatalogLanguage.EN
                    else -> PodcastDirectory.guessLanguageFromText("$title $desc")
                },
                sourceType = FeedSourceType.PODCAST_RSS,
                urls = listOf(feedUrl),
                artworkUrl = art,
                searchSourceBadge = badge,
            )
        }
        return out
    }
}

object GpodderSearchProvider : AudioSearchProvider {
    override val id = "gpodder"
    override val badge = "gpodder"

    override suspend fun search(query: String, languageFilter: CatalogLanguage): List<PodcastDirectoryEntry> {
        val enc = URLEncoder.encode(query, "UTF-8")
        val resp = FeedHttpClient.safeHttpGet("https://gpodder.net/search.json?q=$enc")
        if (resp.code !in 200..299 || resp.body.isBlank()) return emptyList()
        val trimmed = resp.body.trimStart()
        if (!trimmed.startsWith("[")) return emptyList()
        val arr = JSONArray(trimmed)
        val out = ArrayList<PodcastDirectoryEntry>(minOf(arr.length(), 15))
        for (i in 0 until minOf(arr.length(), 15)) {
            val o = arr.optJSONObject(i) ?: continue
            val feedUrl = o.optString("url", "").trim().takeIf { it.isNotEmpty() } ?: continue
            val title = o.optString("title", "Podcast")
            val desc = o.optString("description", "").take(140)
            val art = o.optString("logo_url", "").takeIf { it.isNotBlank() }
            out += PodcastDirectoryEntry(
                id = "gpod_${feedUrl.hashCode()}",
                title = title,
                emoji = "🌐",
                author = "",
                description = desc,
                category = PodcastDirectory.guessCategory(title, desc),
                language = PodcastDirectory.guessLanguageFromText("$title $desc"),
                sourceType = FeedSourceType.PODCAST_RSS,
                urls = listOf(feedUrl),
                artworkUrl = art,
                searchSourceBadge = badge,
            )
        }
        return out
    }
}

object MyMp3SearchProvider : AudioSearchProvider {
    override val id = "mymp3"
    override val badge = "MyMP3"

    override suspend fun search(query: String, languageFilter: CatalogLanguage): List<PodcastDirectoryEntry> {
        val enc = URLEncoder.encode(query, "UTF-8")
        val searchUrl = "https://mymp3.ir/?s=$enc"
        val resp = runCatching { FeedHttpClient.safeHttpGet(searchUrl) }.getOrNull() ?: return emptyList()
        if (resp.code !in 200..299 || resp.body.isBlank()) return emptyList()
        val parsed = WebAudioFeedProvider.parseWebAudioOrM3u("search_mymp3", resp.body, resp.finalUrl, "MyMP3")
        if (parsed.episodes.isEmpty()) return emptyList()

        val out = ArrayList<PodcastDirectoryEntry>(parsed.episodes.size.coerceAtMost(10) + 1)
        out += PodcastDirectoryEntry(
            id = "mymp3_search_${query.hashCode()}",
            title = "MyMP3: $query (${parsed.episodes.size})",
            emoji = "🎧",
            author = "mymp3.ir",
            description = "پلی‌لیست آهنگ‌های فارسی برای «$query»",
            category = PodcastCategory.MUSIC_ARTS,
            language = CatalogLanguage.FA,
            sourceType = FeedSourceType.WEB_AUDIO,
            urls = listOf(searchUrl),
            artworkUrl = parsed.artworkUrl,
            searchSourceBadge = badge,
        )
        for (ep in parsed.episodes.take(10)) {
            out += PodcastDirectoryEntry(
                id = "mymp3_tr_${ep.id}",
                title = ep.title,
                emoji = "🎵",
                author = ep.artist ?: "MyMP3",
                description = "آهنگ فارسی · ${ep.artist ?: "mymp3.ir"}",
                category = PodcastCategory.MUSIC_ARTS,
                language = CatalogLanguage.FA,
                sourceType = FeedSourceType.WEB_AUDIO,
                urls = listOf(ep.audioUrl),
                artworkUrl = ep.artworkUrl,
                searchSourceBadge = badge,
                directAudioUrl = ep.audioUrl,
                durationMs = ep.durationMs,
            )
        }
        return out
    }
}

object HearThisSearchProvider : AudioSearchProvider {
    override val id = "hearthis"
    override val badge = "HearThis"

    override suspend fun search(query: String, languageFilter: CatalogLanguage): List<PodcastDirectoryEntry> {
        val enc = URLEncoder.encode(query, "UTF-8")
        val resp = runCatching {
            FeedHttpClient.safeHttpGet("https://api-v2.hearthis.at/search/?t=$enc&count=10")
        }.getOrNull() ?: return emptyList()
        if (resp.code !in 200..299 || !resp.body.trimStart().startsWith("[")) return emptyList()
        val arr = runCatching { JSONArray(resp.body) }.getOrNull() ?: return emptyList()
        val out = ArrayList<PodcastDirectoryEntry>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val stream = o.optString("stream_url", "").trim().takeIf { it.startsWith("http") } ?: continue
            val title = o.optString("title", "").trim().takeIf { it.isNotBlank() } ?: continue
            val user = o.optJSONObject("user")
            val artist = user?.optString("username", "")?.trim().orEmpty()
            val artistFeedUrl = user?.optString("permalink_url", "")?.trim().takeIf { !it.isNullOrBlank() }
            val art = o.optString("artwork_url", "").ifBlank { o.optString("thumb", "") }.takeIf { it.startsWith("http") }
            val durMs = (o.optString("duration", "0").toLongOrNull() ?: 0L) * 1000L
            out += PodcastDirectoryEntry(
                id = "ht_${o.optString("id", stream.hashCode().toString())}",
                title = title,
                emoji = "🎚️",
                author = artist.ifBlank { "HearThis.at" },
                description = o.optString("genre", "").ifBlank { "HearThis.at Set / Track" },
                category = PodcastCategory.MUSIC_ARTS,
                language = PodcastDirectory.guessLanguageFromText("$title $artist"),
                sourceType = FeedSourceType.WEB_AUDIO,
                urls = listOf(artistFeedUrl ?: stream),
                artworkUrl = art,
                searchSourceBadge = badge,
                directAudioUrl = stream,
                durationMs = durMs,
            )
        }
        return out
    }

    fun fetchArtistFeed(feedId: String, rawUrl: String, fallbackAlbum: String): FeedFetchResult {
        val uri = runCatching { URI(rawUrl.trim().replace(" ", "%20")) }.getOrNull()
        val user = uri?.path?.split('/')?.firstOrNull { it.isNotBlank() }
            ?: return FeedFetchResult(emptyList(), error = "Invalid HearThis URL")
        val resp = runCatching {
            FeedHttpClient.safeHttpGet("https://api-v2.hearthis.at/$user/?type=tracks&count=25")
        }.getOrNull() ?: return FeedFetchResult(emptyList(), error = "HearThis unreachable")
        if (resp.code !in 200..299 || !resp.body.trimStart().startsWith("[")) {
            return FeedFetchResult(emptyList(), error = "HearThis HTTP ${resp.code}")
        }
        val arr = runCatching { JSONArray(resp.body) }.getOrNull() ?: JSONArray()
        val eps = ArrayList<FeedEpisode>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val stream = o.optString("stream_url", "").trim().takeIf { it.startsWith("http") } ?: continue
            val title = o.optString("title", "").trim().ifBlank { "Track" }
            val artist = o.optJSONObject("user")?.optString("username", "")?.trim().orEmpty()
            val art = o.optString("artwork_url", "").ifBlank { o.optString("thumb", "") }.takeIf { it.startsWith("http") }
            val durMs = (o.optString("duration", "0").toLongOrNull() ?: 0L) * 1000L
            val pubSec = o.optLong("release_timestamp", 0L)
            eps += FeedEpisode(
                id = stableFeedTrackId(stream),
                feedId = feedId,
                title = title,
                artist = artist.ifBlank { null },
                album = fallbackAlbum.ifBlank { artist },
                audioUrl = stream,
                durationMs = durMs,
                pubDateSec = pubSec,
                mimeType = "audio/mpeg",
                artworkUrl = art,
            )
        }
        return FeedFetchResult(
            episodes = eps,
            title = eps.firstOrNull()?.artist ?: fallbackAlbum.ifBlank { user },
            artworkUrl = eps.firstOrNull()?.artworkUrl,
            error = if (eps.isEmpty()) "No HearThis tracks found" else null,
        )
    }
}

object AudiusSearchProvider : AudioSearchProvider {
    override val id = "audius"
    override val badge = "Audius"

    override suspend fun search(query: String, languageFilter: CatalogLanguage): List<PodcastDirectoryEntry> {
        val enc = URLEncoder.encode(query, "UTF-8")
        val resp = runCatching {
            FeedHttpClient.safeHttpGet("https://discoveryprovider.audius.co/v1/tracks/search?query=$enc&limit=8")
        }.getOrNull() ?: return emptyList()
        if (resp.code !in 200..299 || resp.body.isBlank()) return emptyList()
        val arr = runCatching { JSONObject(resp.body).optJSONArray("data") }.getOrNull() ?: return emptyList()
        val out = ArrayList<PodcastDirectoryEntry>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val tid = o.optString("id", "").trim().takeIf { it.isNotEmpty() } ?: continue
            val title = o.optString("title", "").trim().takeIf { it.isNotBlank() } ?: continue
            val stream = "https://discoveryprovider.audius.co/v1/tracks/$tid/stream"
            val artist = o.optJSONObject("user")?.optString("name", "")?.trim().orEmpty()
            val artObj = o.optJSONObject("artwork")
            val art = artObj?.optString("480x480", "")?.ifBlank { artObj.optString("150x150", "") }
                ?.takeIf { it.startsWith("http") }
            val durMs = o.optLong("duration", 0L) * 1000L
            out += PodcastDirectoryEntry(
                id = "audius_$tid",
                title = title,
                emoji = "🎧",
                author = artist.ifBlank { "Audius" },
                description = o.optString("genre", "").ifBlank { "Audius Audio" },
                category = PodcastCategory.MUSIC_ARTS,
                language = PodcastDirectory.guessLanguageFromText("$title $artist"),
                sourceType = FeedSourceType.WEB_AUDIO,
                urls = listOf(stream),
                artworkUrl = art,
                searchSourceBadge = badge,
                directAudioUrl = stream,
                durationMs = durMs,
            )
        }
        return out
    }
}

object ArchiveOrgSearchProvider : AudioSearchProvider {
    override val id = "archive_org"
    override val badge = "Archive"

    override suspend fun search(query: String, languageFilter: CatalogLanguage): List<PodcastDirectoryEntry> {
        val enc = URLEncoder.encode(query, "UTF-8")
        val resp = runCatching {
            FeedHttpClient.safeHttpGet(
                "https://archive.org/advancedsearch.php?q=mediatype%3Aaudio+AND+($enc)&fl[]=identifier,title,creator&sort[]=downloads+desc&rows=8&output=json"
            )
        }.getOrNull() ?: return emptyList()
        if (resp.code !in 200..299 || resp.body.isBlank()) return emptyList()
        val docs = runCatching {
            JSONObject(resp.body).optJSONObject("response")?.optJSONArray("docs")
        }.getOrNull() ?: return emptyList()
        val out = ArrayList<PodcastDirectoryEntry>(docs.length())
        for (i in 0 until docs.length()) {
            val d = docs.optJSONObject(i) ?: continue
            val ident = d.optString("identifier", "").trim().takeIf { it.isNotEmpty() } ?: continue
            val title = d.optString("title", "").trim().ifBlank { ident }
            val creator = d.optString("creator", "").trim()
            out += PodcastDirectoryEntry(
                id = "arch_$ident",
                title = title,
                emoji = "🏛️",
                author = creator.ifBlank { "Internet Archive" },
                description = "مجموعه صوتی / کتاب صوتی Archive.org",
                category = PodcastCategory.STORY_HISTORY,
                language = PodcastDirectory.guessLanguageFromText("$title $creator"),
                sourceType = FeedSourceType.WEB_AUDIO,
                urls = listOf("https://archive.org/details/$ident"),
                artworkUrl = "https://archive.org/services/img/$ident",
                searchSourceBadge = badge,
            )
        }
        return out
    }

    fun fetchItemFeed(feedId: String, rawUrl: String, fallbackAlbum: String): FeedFetchResult {
        val ident = rawUrl.substringAfter("archive.org/details/", "")
            .substringBefore('?').substringBefore('/').trim()
        if (ident.isBlank()) return FeedFetchResult(emptyList(), error = "Invalid Archive.org URL")

        val metaResp = runCatching {
            FeedHttpClient.safeHttpGet("https://archive.org/metadata/$ident")
        }.getOrNull() ?: return FeedFetchResult(emptyList(), error = "Archive.org unreachable")
        if (metaResp.code !in 200..299 || metaResp.body.isBlank()) {
            return FeedFetchResult(emptyList(), error = "Archive.org HTTP ${metaResp.code}")
        }
        val root = runCatching { JSONObject(metaResp.body) }.getOrNull()
            ?: return FeedFetchResult(emptyList(), error = "Invalid Archive.org JSON")
        val meta = root.optJSONObject("metadata")
        val itemTitle = meta?.optString("title", "")?.trim()?.takeIf { it.isNotBlank() } ?: fallbackAlbum.ifBlank { ident }
        val creator = meta?.optString("creator", "")?.trim()?.takeIf { it.isNotBlank() }
        val thumb = "https://archive.org/services/img/$ident"

        val files = root.optJSONArray("files") ?: JSONArray()
        val episodes = ArrayList<FeedEpisode>()
        for (i in 0 until files.length()) {
            val f = files.optJSONObject(i) ?: continue
            val name = f.optString("name", "").trim()
            if (!FeedHttpClient.hasAudioExtension(name)) continue
            if (name.endsWith(".ogg", ignoreCase = true) && episodes.any {
                    it.audioUrl.substringBeforeLast('.') == "https://archive.org/download/$ident/${name.substringBeforeLast('.')}"
                }
            ) continue
            val encName = name.split('/').joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
            val dlUrl = "https://archive.org/download/$ident/$encName"
            val title = f.optString("title", "").trim().ifBlank {
                FeedHttpClient.humanizeFilename(name.substringAfterLast('/'))
            }
            val durSec = f.optString("length", "").toDoubleOrNull() ?: 0.0
            episodes += FeedEpisode(
                id = stableFeedTrackId(dlUrl),
                feedId = feedId,
                title = title,
                artist = f.optString("artist", "").trim().ifBlank { creator },
                album = itemTitle,
                audioUrl = dlUrl,
                durationMs = if (durSec > 0) (durSec * 1000.0).toLong() else 0L,
                sizeBytes = f.optString("size", "").toLongOrNull() ?: 0L,
                mimeType = FeedEpisode.guessMimeFromUrl(dlUrl),
                artworkUrl = thumb,
            )
            if (episodes.size >= 150) break
        }
        return FeedFetchResult(
            episodes = episodes,
            title = itemTitle,
            artworkUrl = thumb,
            error = if (episodes.isEmpty()) "No audio files in Archive.org item" else null,
        )
    }
}

object RadioBrowserSearchProvider : AudioSearchProvider {
    override val id = "radio_browser"
    override val badge = "Radio"

    override suspend fun search(query: String, languageFilter: CatalogLanguage): List<PodcastDirectoryEntry> {
        val enc = URLEncoder.encode(query, "UTF-8")
        val resp = runCatching {
            FeedHttpClient.safeHttpGet(
                "https://de1.api.radio-browser.info/json/stations/search?name=$enc&limit=8&hidebroken=true&order=clickcount&reverse=true"
            )
        }.getOrNull() ?: return emptyList()
        if (resp.code !in 200..299 || !resp.body.trimStart().startsWith("[")) return emptyList()
        val arr = runCatching { JSONArray(resp.body) }.getOrNull() ?: return emptyList()
        val out = ArrayList<PodcastDirectoryEntry>(arr.length())
        for (i in 0 until arr.length()) {
            val s = arr.optJSONObject(i) ?: continue
            val stream = s.optString("url_resolved", "").ifBlank { s.optString("url", "") }.trim()
            if (!stream.startsWith("http", ignoreCase = true)) continue
            val name = s.optString("name", "").trim().takeIf { it.isNotBlank() } ?: continue
            val country = s.optString("country", "").trim()
            val tags = s.optString("tags", "").trim().take(60)
            val langStr = s.optString("language", "").lowercase(Locale.ROOT)
            val lang = when {
                "persian" in langStr || "farsi" in langStr -> CatalogLanguage.FA
                "arabic" in langStr -> CatalogLanguage.AR
                "turkish" in langStr -> CatalogLanguage.TR
                "english" in langStr -> CatalogLanguage.EN
                else -> PodcastDirectory.guessLanguageFromText("$name $tags")
            }
            out += PodcastDirectoryEntry(
                id = "radio_${s.optString("stationuuid", stream.hashCode().toString())}",
                title = name,
                emoji = "📡",
                author = country.ifBlank { "Live Radio" },
                description = tags.ifBlank { "پخش زنده رادیو آنلاین" },
                category = PodcastCategory.NEWS_CULTURE,
                language = lang,
                sourceType = FeedSourceType.WEB_AUDIO,
                urls = listOf(stream),
                artworkUrl = s.optString("favicon", "").takeIf { it.startsWith("http") },
                searchSourceBadge = badge,
                directAudioUrl = stream,
            )
        }
        return out
    }
}

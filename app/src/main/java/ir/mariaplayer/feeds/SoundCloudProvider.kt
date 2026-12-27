package ir.mariaplayer.feeds

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.net.URLEncoder

/**
 * Independent SoundCloud provider implementing both feed subscription fetching
 * (track, playlist/set, artist profile, live search feed) and multi-source directory search,
 * plus on-demand ExoPlayer progressive/HLS stream URL resolution.
 */
object SoundCloudProvider : FeedSourceProvider, AudioSearchProvider {

    private const val SC_WIDGET_PROBE_URL =
        "https://w.soundcloud.com/player/?url=https%3A//api.soundcloud.com/tracks/293"
    private const val SC_STREAM_CACHE_TTL_MS = 20 * 60_000L

    override val sourceType: FeedSourceType = FeedSourceType.SOUNDCLOUD
    override val id: String = "soundcloud"
    override val badge: String = "SoundCloud"

    @Volatile
    private var cachedClientId: String? = null

    private val streamCache = object : LinkedHashMap<String, Pair<String, Long>>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<String, Long>>?): Boolean =
            size > 48
    }

    override fun matchesInput(rawInput: String): Boolean = isSoundCloudUrl(rawInput)

    fun isSoundCloudUrl(url: String?): Boolean {
        val low = url?.lowercase().orEmpty()
        return "soundcloud.com/" in low || "snd.sc/" in low
    }

    fun getClientId(forceRefresh: Boolean = false): String? {
        if (!forceRefresh) {
            cachedClientId?.takeIf { it.isNotBlank() }?.let { return it }
        }
        val widgetResp = runCatching { FeedHttpClient.safeHttpGet(SC_WIDGET_PROBE_URL) }.getOrNull() ?: return null
        if (widgetResp.code !in 200..299 || widgetResp.body.isBlank()) return null

        val scriptRx = Regex("""src=["'](https://widget\.sndcdn\.com/widget-[^"']+\.js)["']""", RegexOption.IGNORE_CASE)
        val scripts = scriptRx.findAll(widgetResp.body).map { it.groupValues[1] }.toList().asReversed()
        val cidRx = Regex("""client_id\s*[:=]\s*(?:[a-zA-Z0-9_$.]+\s*\?\s*)?["']([A-Za-z0-9]{20,40})["']""")
        for (jsUrl in scripts.take(3)) {
            val jsResp = runCatching { FeedHttpClient.safeHttpGet(jsUrl) }.getOrNull() ?: continue
            if (jsResp.code !in 200..299) continue
            val cid = cidRx.find(jsResp.body)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }
            if (cid != null) {
                cachedClientId = cid
                return cid
            }
        }
        return null
    }

    private fun apiGet(baseApiUrl: String): FeedHttpClient.HttpResponse? {
        var cid = getClientId(forceRefresh = false) ?: return null
        val sep = if ('?' in baseApiUrl) '&' else '?'
        var resp = runCatching {
            FeedHttpClient.safeHttpGet("${baseApiUrl}${sep}client_id=${URLEncoder.encode(cid, "UTF-8")}")
        }.getOrNull() ?: return null

        if (resp.code == 401 || resp.code == 403) {
            cid = getClientId(forceRefresh = true) ?: return resp
            resp = runCatching {
                FeedHttpClient.safeHttpGet("${baseApiUrl}${sep}client_id=${URLEncoder.encode(cid, "UTF-8")}")
            }.getOrNull() ?: return resp
        }
        return resp
    }

    fun resolveStreamUrl(trackPermalinkUrl: String): String? {
        val key = trackPermalinkUrl.trim().substringBefore('#')
        val now = System.currentTimeMillis()
        synchronized(streamCache) {
            streamCache[key]?.let { (cachedUrl, ts) ->
                if (now - ts < SC_STREAM_CACHE_TTL_MS) return cachedUrl
            }
        }
        val enc = URLEncoder.encode(key, "UTF-8")
        val resolved = apiGet("https://api-v2.soundcloud.com/resolve?url=$enc") ?: return null
        if (resolved.code !in 200..299 || resolved.body.isBlank()) return null
        val obj = runCatching { JSONObject(resolved.body) }.getOrNull() ?: return null
        val transcodings = obj.optJSONObject("media")?.optJSONArray("transcodings") ?: return null
        val auth = obj.optString("track_authorization", "").trim()

        var progressiveUrl: String? = null
        var hlsMp4Url: String? = null
        var hlsFallbackUrl: String? = null
        for (i in 0 until transcodings.length()) {
            val t = transcodings.optJSONObject(i) ?: continue
            val u = t.optString("url", "").trim().takeIf { it.startsWith("http") } ?: continue
            val fmt = t.optJSONObject("format")
            val proto = fmt?.optString("protocol", "")?.lowercase().orEmpty()
            val mime = fmt?.optString("mime_type", "")?.lowercase().orEmpty()
            when {
                proto == "progressive" && progressiveUrl == null -> progressiveUrl = u
                proto == "hls" && "mp4" in mime && hlsMp4Url == null -> hlsMp4Url = u
                proto == "hls" && hlsFallbackUrl == null -> hlsFallbackUrl = u
            }
        }

        val candidates = listOfNotNull(progressiveUrl, hlsMp4Url, hlsFallbackUrl).distinct()
        for (transUrl in candidates) {
            val withAuth = if (auth.isNotEmpty()) {
                val s = if ('?' in transUrl) '&' else '?'
                "${transUrl}${s}track_authorization=${URLEncoder.encode(auth, "UTF-8")}"
            } else transUrl
            val mediaResp = apiGet(withAuth) ?: continue
            if (mediaResp.code !in 200..299 || mediaResp.body.isBlank()) continue
            val streamUrl = runCatching { JSONObject(mediaResp.body).optString("url", "").trim() }
                .getOrNull()?.takeIf { it.startsWith("http") } ?: continue
            synchronized(streamCache) { streamCache[key] = streamUrl to now }
            return streamUrl
        }
        return null
    }

    override fun fetch(feedId: String, normalizedUrl: String, fallbackAlbum: String): FeedFetchResult {
        val uri = runCatching { URI(normalizedUrl.trim().replace(" ", "%20")) }.getOrNull()
        val path = uri?.path?.lowercase().orEmpty()
        if (path.startsWith("/search")) {
            val q = FeedHttpClient.extractQueryParam(uri?.rawQuery, "q")
            if (q.isNotBlank()) {
                val resp = apiGet(
                    "https://api-v2.soundcloud.com/search/tracks?q=${URLEncoder.encode(q, "UTF-8")}&limit=30"
                ) ?: return FeedFetchResult(emptyList(), error = "SoundCloud unavailable")
                if (resp.code !in 200..299) return FeedFetchResult(emptyList(), error = "SoundCloud HTTP ${resp.code}")
                val col = runCatching { JSONObject(resp.body).optJSONArray("collection") }.getOrNull()
                    ?: return FeedFetchResult(emptyList(), error = "Invalid SoundCloud response")
                val album = fallbackAlbum.ifBlank { "SoundCloud: $q" }
                val eps = parseTrackArray(feedId, col, album)
                return FeedFetchResult(
                    episodes = eps,
                    title = album,
                    artworkUrl = eps.firstOrNull { !it.artworkUrl.isNullOrBlank() }?.artworkUrl,
                    error = if (eps.isEmpty()) "No playable SoundCloud tracks found" else null,
                )
            }
        }

        val encUrl = URLEncoder.encode(normalizedUrl, "UTF-8")
        val resResp = apiGet("https://api-v2.soundcloud.com/resolve?url=$encUrl")
            ?: return FeedFetchResult(emptyList(), error = "SoundCloud client unavailable")
        if (resResp.code !in 200..299 || resResp.body.isBlank()) {
            return FeedFetchResult(emptyList(), error = "SoundCloud HTTP ${resResp.code}")
        }
        val obj = runCatching { JSONObject(resResp.body) }.getOrNull()
            ?: return FeedFetchResult(emptyList(), error = "Invalid SoundCloud JSON")

        return when (obj.optString("kind", "").lowercase()) {
            "track" -> {
                val ep = parseSoundCloudTrack(feedId, obj, fallbackAlbum.ifBlank { "SoundCloud" })
                FeedFetchResult(
                    episodes = listOfNotNull(ep),
                    title = ep?.title ?: fallbackAlbum.ifBlank { null },
                    artworkUrl = ep?.artworkUrl,
                    error = if (ep == null) "Track not streamable" else null,
                )
            }
            "playlist" -> {
                val plTitle = obj.optString("title", "").trim().ifBlank { fallbackAlbum.ifBlank { "SoundCloud" } }
                val plArt = upgradeArt(obj.optString("artwork_url", ""))
                val rawTracks = obj.optJSONArray("tracks") ?: JSONArray()
                val fullObjects = ArrayList<JSONObject>(rawTracks.length())
                val stubIds = ArrayList<Long>()
                for (i in 0 until minOf(rawTracks.length(), 80)) {
                    val item = rawTracks.optJSONObject(i) ?: continue
                    if (item.has("media") && item.has("permalink_url")) {
                        fullObjects += item
                    } else {
                        val tid = item.optLong("id", 0L)
                        if (tid > 0L) stubIds += tid
                    }
                }
                if (stubIds.isNotEmpty()) {
                    val idsParam = stubIds.take(45).joinToString(",")
                    val batch = apiGet("https://api-v2.soundcloud.com/tracks?ids=$idsParam")
                    if (batch != null && batch.code in 200..299 && batch.body.trimStart().startsWith("[")) {
                        runCatching { JSONArray(batch.body) }.getOrNull()?.let { arr ->
                            for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { fullObjects += it }
                        }
                    }
                }
                val eps = fullObjects.mapNotNull { parseSoundCloudTrack(feedId, it, plTitle, plArt) }
                FeedFetchResult(
                    episodes = eps,
                    title = plTitle,
                    artworkUrl = plArt ?: eps.firstOrNull { !it.artworkUrl.isNullOrBlank() }?.artworkUrl,
                    error = if (eps.isEmpty()) "No streamable tracks in playlist" else null,
                )
            }
            "user" -> {
                val uid = obj.optLong("id", 0L)
                val userTitle = obj.optString("username", "").trim().ifBlank { fallbackAlbum.ifBlank { "SoundCloud" } }
                val userArt = upgradeArt(obj.optString("avatar_url", ""))
                if (uid <= 0L) return FeedFetchResult(emptyList(), error = "Invalid SoundCloud user")
                val tracksResp = apiGet("https://api-v2.soundcloud.com/users/$uid/tracks?limit=40")
                    ?: return FeedFetchResult(emptyList(), error = "Failed to load user tracks")
                if (tracksResp.code !in 200..299) {
                    return FeedFetchResult(emptyList(), error = "SoundCloud HTTP ${tracksResp.code}")
                }
                val col = runCatching { JSONObject(tracksResp.body).optJSONArray("collection") }.getOrNull()
                    ?: JSONArray()
                val eps = parseTrackArray(feedId, col, userTitle, userArt)
                FeedFetchResult(
                    episodes = eps,
                    title = userTitle,
                    artworkUrl = userArt,
                    error = if (eps.isEmpty()) "No public tracks found for $userTitle" else null,
                )
            }
            else -> FeedFetchResult(emptyList(), error = "Unsupported SoundCloud resource")
        }
    }

    override suspend fun search(query: String, languageFilter: CatalogLanguage): List<PodcastDirectoryEntry> {
        val enc = URLEncoder.encode(query, "UTF-8")
        val out = ArrayList<PodcastDirectoryEntry>()

        out += PodcastDirectoryEntry(
            id = "sc_search_${query.hashCode()}",
            title = "SoundCloud: $query",
            emoji = "☁️",
            author = "SoundCloud Search Playlist",
            description = "پلی‌لیست نتایج SoundCloud برای «$query»",
            category = PodcastCategory.MUSIC_ARTS,
            language = PodcastDirectory.guessLanguageFromText(query),
            sourceType = FeedSourceType.SOUNDCLOUD,
            urls = listOf("https://soundcloud.com/search?q=$enc"),
            searchSourceBadge = badge,
        )

        val tracksResp = apiGet("https://api-v2.soundcloud.com/search/tracks?q=$enc&limit=12")
        if (tracksResp != null && tracksResp.code in 200..299) {
            val col = runCatching { JSONObject(tracksResp.body).optJSONArray("collection") }.getOrNull()
            if (col != null) {
                for (i in 0 until col.length()) {
                    val t = col.optJSONObject(i) ?: continue
                    val ep = parseSoundCloudTrack("sc_dir", t, "SoundCloud") ?: continue
                    val durMin = if (ep.durationMs > 0L) " · ${ep.durationMs / 60_000}m" else ""
                    out += PodcastDirectoryEntry(
                        id = "sc_tr_${t.optLong("id", ep.id)}",
                        title = ep.title,
                        emoji = "☁️",
                        author = ep.artist ?: "SoundCloud",
                        description = "${ep.artist ?: "SoundCloud"}$durMin",
                        category = if (ep.durationMs >= 15 * 60_000L) PodcastCategory.TECH else PodcastCategory.MUSIC_ARTS,
                        language = PodcastDirectory.guessLanguageFromText("${ep.title} ${ep.artist.orEmpty()}"),
                        sourceType = FeedSourceType.SOUNDCLOUD,
                        urls = listOf(ep.audioUrl),
                        artworkUrl = ep.artworkUrl,
                        searchSourceBadge = badge,
                        directAudioUrl = ep.audioUrl,
                        durationMs = ep.durationMs,
                        mimeType = ep.mimeType,
                    )
                }
            }
        }

        val playlistsResp = apiGet("https://api-v2.soundcloud.com/search/playlists?q=$enc&limit=5")
        if (playlistsResp != null && playlistsResp.code in 200..299) {
            val col = runCatching { JSONObject(playlistsResp.body).optJSONArray("collection") }.getOrNull()
            if (col != null) {
                for (i in 0 until col.length()) {
                    val p = col.optJSONObject(i) ?: continue
                    val link = p.optString("permalink_url", "").trim().takeIf { it.startsWith("http") } ?: continue
                    val title = p.optString("title", "").trim().takeIf { it.isNotBlank() } ?: continue
                    val count = p.optInt("track_count", 0)
                    val user = p.optJSONObject("user")?.optString("username", "").orEmpty()
                    out += PodcastDirectoryEntry(
                        id = "sc_pl_${p.optLong("id", link.hashCode().toLong())}",
                        title = title,
                        emoji = "💿",
                        author = user.ifBlank { "SoundCloud Set" },
                        description = "Playlist · $count tracks",
                        category = PodcastCategory.MUSIC_ARTS,
                        language = PodcastDirectory.guessLanguageFromText("$title $user"),
                        sourceType = FeedSourceType.SOUNDCLOUD,
                        urls = listOf(link),
                        artworkUrl = upgradeArt(p.optString("artwork_url", "")),
                        searchSourceBadge = badge,
                    )
                }
            }
        }

        val usersResp = apiGet("https://api-v2.soundcloud.com/search/users?q=$enc&limit=5")
        if (usersResp != null && usersResp.code in 200..299) {
            val col = runCatching { JSONObject(usersResp.body).optJSONArray("collection") }.getOrNull()
            if (col != null) {
                for (i in 0 until col.length()) {
                    val u = col.optJSONObject(i) ?: continue
                    val link = u.optString("permalink_url", "").trim().takeIf { it.startsWith("http") } ?: continue
                    val name = u.optString("username", "").trim().takeIf { it.isNotBlank() } ?: continue
                    val count = u.optInt("track_count", 0)
                    if (count <= 0) continue
                    out += PodcastDirectoryEntry(
                        id = "sc_usr_${u.optLong("id", link.hashCode().toLong())}",
                        title = name,
                        emoji = "🎤",
                        author = "SoundCloud Artist · $count tracks",
                        description = "همه آثار $name در SoundCloud",
                        category = PodcastCategory.MUSIC_ARTS,
                        language = PodcastDirectory.guessLanguageFromText(name),
                        sourceType = FeedSourceType.SOUNDCLOUD,
                        urls = listOf(link),
                        artworkUrl = upgradeArt(u.optString("avatar_url", "")),
                        searchSourceBadge = badge,
                    )
                }
            }
        }
        return out
    }

    fun parseTrackArray(
        feedId: String,
        arr: JSONArray,
        album: String,
        fallbackArt: String? = null,
    ): List<FeedEpisode> {
        val out = ArrayList<FeedEpisode>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            parseSoundCloudTrack(feedId, obj, album, fallbackArt)?.let { out += it }
        }
        return out
    }

    fun parseSoundCloudTrack(
        feedId: String,
        t: JSONObject,
        album: String,
        fallbackArt: String? = null,
    ): FeedEpisode? {
        val permalink = t.optString("permalink_url", "").trim().takeIf { it.startsWith("http") } ?: return null
        val title = t.optString("title", "").trim().takeIf { it.isNotEmpty() } ?: return null
        val transcodings = t.optJSONObject("media")?.optJSONArray("transcodings") ?: return null
        if (transcodings.length() == 0) return null

        var hasProgressive = false
        for (i in 0 until transcodings.length()) {
            val proto = transcodings.optJSONObject(i)?.optJSONObject("format")?.optString("protocol", "")
            if (proto.equals("progressive", ignoreCase = true)) {
                hasProgressive = true
                break
            }
        }
        val user = t.optJSONObject("user")
        val artist = user?.optString("username", "")?.trim()?.takeIf { it.isNotBlank() }
        val art = upgradeArt(t.optString("artwork_url", ""))
            ?: upgradeArt(user?.optString("avatar_url", "").orEmpty())
            ?: fallbackArt
        val durationMs = t.optLong("duration", 0L).coerceAtLeast(0L)
        val pubSec = FeedHttpClient.parseDateEpochSec(t.optString("created_at", ""))

        return FeedEpisode(
            id = stableFeedTrackId(permalink),
            feedId = feedId,
            title = title,
            artist = artist,
            album = album.ifBlank { artist },
            audioUrl = permalink,
            durationMs = durationMs,
            pubDateSec = pubSec,
            mimeType = if (hasProgressive) "audio/mpeg" else "application/x-mpegURL",
            artworkUrl = art,
        )
    }

    private fun upgradeArt(raw: String): String? {
        val clean = raw.trim().takeIf { it.startsWith("http") } ?: return null
        return clean.replace("-large.", "-t500x500.").replace("-t50x50.", "-t500x500.")
    }
}

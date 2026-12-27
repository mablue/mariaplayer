package ir.mariaplayer.feeds

import ir.mariaplayer.data.Track
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI

enum class FeedSourceType(val wireId: String) {
    PODCAST_RSS("rss"),
    TELEGRAM_CHANNEL("telegram"),
    GITHUB_MEDIA("github"),
    SOUNDCLOUD("soundcloud"),
    WEB_AUDIO("web");

    companion object {
        fun fromWireId(id: String?): FeedSourceType =
            entries.firstOrNull { it.wireId.equals(id, ignoreCase = true) } ?: PODCAST_RSS
    }
}

data class FeedSubscription(
    val id: String,
    val label: String,
    val sourceType: FeedSourceType,
    val urls: List<String>,
    /**
     * 0 = inherit global interval, -1 = manual refresh only, >0 = interval in hours (6, 12, 24, 168).
     */
    val autoSyncHours: Int = 0,
    val enabled: Boolean = true,
    val lastAttemptMs: Long = 0L,
    val lastSuccessMs: Long = 0L,
    val lastError: String? = null,
    val artworkUrl: String? = null,
    val description: String? = null,
    val isSystemDefault: Boolean = false,
)

data class FeedEpisode(
    val id: Long,
    val feedId: String,
    val title: String,
    val artist: String? = null,
    val album: String? = null,
    val audioUrl: String,
    val durationMs: Long = 0L,
    val pubDateSec: Long = 0L,
    val sizeBytes: Long = 0L,
    val mimeType: String = "audio/mpeg",
    val artworkUrl: String? = null,
) {
    fun toTrack(feedLabel: String, sourceType: FeedSourceType): Track {
        val cleanName = extractFilename(audioUrl)
        return Track(
            id = id,
            title = title.ifBlank { cleanName.ifBlank { "Episode" } },
            artist = artist?.takeIf { it.isNotBlank() } ?: feedLabel,
            album = album?.takeIf { it.isNotBlank() } ?: feedLabel,
            durationMs = durationMs.coerceAtLeast(0L),
            contentUri = audioUrl,
            folder = feedLabel,
            filename = cleanName,
            sizeBytes = sizeBytes.coerceAtLeast(0L),
            dateAddedSec = pubDateSec.coerceAtLeast(0L),
            bitrateKbps = 0,
            mimeType = mimeType.ifBlank { guessMimeFromUrl(audioUrl) },
            year = 0,
            trackNumber = 0,
            genre = sourceType.name,
            artworkUrl = artworkUrl,
        )
    }

    companion object {
        fun extractFilename(url: String): String = runCatching {
            val path = URI(url).rawPath.orEmpty().substringAfterLast('/')
            java.net.URLDecoder.decode(path.replace("+", "%2B"), "UTF-8")
        }.getOrElse { url.substringAfterLast('/').substringBefore('?') }

        fun guessMimeFromUrl(url: String): String {
            val clean = url.substringBefore('?').substringBefore('#').lowercase()
            return when {
                clean.endsWith(".m3u8") || "soundcloud.com/" in clean -> "application/x-mpegURL"
                clean.endsWith(".m4a") || clean.endsWith(".m4b") -> "audio/mp4"
                clean.endsWith(".aac") -> "audio/aac"
                clean.endsWith(".ogg") || clean.endsWith(".oga") -> "audio/ogg"
                clean.endsWith(".opus") -> "audio/opus"
                clean.endsWith(".flac") -> "audio/flac"
                clean.endsWith(".wav") -> "audio/wav"
                else -> "audio/mpeg"
            }
        }
    }
}

data class FeedConfig(
    /**
     * Global auto-sync interval in hours. Default = 12 hours. -1 = manual refresh only.
     */
    val globalSyncIntervalHours: Int = 12,
    val feeds: List<FeedSubscription> = emptyList(),
    val cachedEpisodes: Map<String, List<FeedEpisode>> = emptyMap(),
    val deletedDefaultIds: Set<String> = emptySet(),
)

/**
 * Deterministic negative Track ID for remote feed episodes so they never collide
 * with positive Android MediaStore track IDs.
 */
fun stableFeedTrackId(audioUrl: String): Long {
    val norm = audioUrl.trim()
    var h = -0x340d631b7bdddcdbL
    for (ch in norm) {
        h = h xor ch.code.toLong()
        h *= 0x100000001b3L
    }
    val mag = (h and 0x7FFF_FFFF_FFFFL).let { if (it == 0L) 1L else it }
    return -mag
}

object FeedSyncPolicy {
    val INTERVAL_OPTIONS_HOURS = listOf(-1, 6, 12, 24, 168)

    fun effectiveIntervalHours(feed: FeedSubscription, globalHours: Int): Int = when {
        feed.autoSyncHours < 0 -> -1
        feed.autoSyncHours > 0 -> feed.autoSyncHours
        else -> globalHours
    }

    /**
     * Single-attempt non-spammy sync check:
     * Never auto-retries when offline or after a failure until the full configured
     * interval (default 12 hours) has elapsed since [FeedSubscription.lastAttemptMs].
     */
    fun shouldAutoSync(
        feed: FeedSubscription,
        globalHours: Int,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean {
        if (!feed.enabled || feed.urls.isEmpty()) return false
        val intervalHours = effectiveIntervalHours(feed, globalHours)
        if (intervalHours <= 0) return false
        if (feed.lastAttemptMs <= 0L) return true
        val elapsedMs = nowMs - feed.lastAttemptMs
        if (elapsedMs < 0L) return true
        return elapsedMs >= intervalHours * 3_600_000L
    }
}

object FeedJson {
    fun encodeConfig(cfg: FeedConfig): String = JSONObject().apply {
        put("globalSyncIntervalHours", cfg.globalSyncIntervalHours)
        put("deletedDefaultIds", JSONArray(cfg.deletedDefaultIds.toList()))
        put("feeds", JSONArray().apply {
            cfg.feeds.forEach { put(encodeSubscription(it)) }
        })
        put("episodes", JSONObject().apply {
            cfg.cachedEpisodes.forEach { (feedId, list) ->
                put(feedId, JSONArray().apply {
                    list.forEach { put(encodeEpisode(it)) }
                })
            }
        })
    }.toString()

    fun decodeConfig(raw: String): FeedConfig {
        if (raw.isBlank()) return FeedConfig()
        return try {
            val o = JSONObject(raw)
            val globalHours = o.optInt("globalSyncIntervalHours", 12)
            val deletedDefaults = HashSet<String>().apply {
                val arr = o.optJSONArray("deletedDefaultIds")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val s = arr.optString(i, "")
                        if (s.isNotBlank()) add(s)
                    }
                }
            }
            val feeds = mutableListOf<FeedSubscription>()
            val feedsArr = o.optJSONArray("feeds")
            if (feedsArr != null) {
                for (i in 0 until feedsArr.length()) {
                    decodeSubscription(feedsArr.optJSONObject(i) ?: continue)?.let { feeds += it }
                }
            }
            val epMap = LinkedHashMap<String, List<FeedEpisode>>()
            val epObj = o.optJSONObject("episodes")
            if (epObj != null) {
                val keys = epObj.keys()
                while (keys.hasNext()) {
                    val fid = keys.next()
                    val arr = epObj.optJSONArray(fid) ?: continue
                    val list = ArrayList<FeedEpisode>(arr.length())
                    for (i in 0 until arr.length()) {
                        decodeEpisode(arr.optJSONObject(i) ?: continue)?.let { list += it }
                    }
                    epMap[fid] = list
                }
            }
            FeedConfig(
                globalSyncIntervalHours = globalHours,
                feeds = feeds,
                cachedEpisodes = epMap,
                deletedDefaultIds = deletedDefaults,
            )
        } catch (_: Exception) {
            FeedConfig()
        }
    }

    private fun encodeSubscription(f: FeedSubscription): JSONObject = JSONObject().apply {
        put("id", f.id)
        put("label", f.label)
        put("sourceType", f.sourceType.wireId)
        put("urls", JSONArray(f.urls))
        put("autoSyncHours", f.autoSyncHours)
        put("enabled", f.enabled)
        put("lastAttemptMs", f.lastAttemptMs)
        put("lastSuccessMs", f.lastSuccessMs)
        putOpt("lastError", f.lastError)
        putOpt("artworkUrl", f.artworkUrl)
        putOpt("description", f.description)
        put("isSystemDefault", f.isSystemDefault)
    }

    private fun decodeSubscription(o: JSONObject): FeedSubscription? {
        val id = o.optString("id", "").takeIf { it.isNotBlank() } ?: return null
        val urlsArr = o.optJSONArray("urls") ?: JSONArray()
        val urls = (0 until urlsArr.length()).mapNotNull {
            urlsArr.optString(it, "").trim().takeIf { u -> u.isNotEmpty() }
        }
        return FeedSubscription(
            id = id,
            label = o.optString("label", "Podcast"),
            sourceType = FeedSourceType.fromWireId(o.optString("sourceType", "rss")),
            urls = urls,
            autoSyncHours = o.optInt("autoSyncHours", 0),
            enabled = o.optBoolean("enabled", true),
            lastAttemptMs = o.optLong("lastAttemptMs", 0L),
            lastSuccessMs = o.optLong("lastSuccessMs", 0L),
            lastError = o.optString("lastError", "").takeIf { it.isNotBlank() },
            artworkUrl = o.optString("artworkUrl", "").takeIf { it.isNotBlank() },
            description = o.optString("description", "").takeIf { it.isNotBlank() },
            isSystemDefault = o.optBoolean("isSystemDefault", false),
        )
    }

    private fun encodeEpisode(e: FeedEpisode): JSONObject = JSONObject().apply {
        put("id", e.id)
        put("feedId", e.feedId)
        put("title", e.title)
        putOpt("artist", e.artist)
        putOpt("album", e.album)
        put("audioUrl", e.audioUrl)
        put("durationMs", e.durationMs)
        put("pubDateSec", e.pubDateSec)
        put("sizeBytes", e.sizeBytes)
        put("mimeType", e.mimeType)
        putOpt("artworkUrl", e.artworkUrl)
    }

    private fun decodeEpisode(o: JSONObject): FeedEpisode? {
        val url = o.optString("audioUrl", "").takeIf { it.isNotBlank() } ?: return null
        val fid = o.optString("feedId", "").takeIf { it.isNotBlank() } ?: return null
        val id = o.optLong("id", 0L).let { if (it < 0L) it else stableFeedTrackId(url) }
        return FeedEpisode(
            id = id,
            feedId = fid,
            title = o.optString("title", "Episode"),
            artist = o.optString("artist", "").takeIf { it.isNotBlank() },
            album = o.optString("album", "").takeIf { it.isNotBlank() },
            audioUrl = url,
            durationMs = o.optLong("durationMs", 0L),
            pubDateSec = o.optLong("pubDateSec", 0L),
            sizeBytes = o.optLong("sizeBytes", 0L),
            mimeType = o.optString("mimeType", "audio/mpeg"),
            artworkUrl = o.optString("artworkUrl", "").takeIf { it.isNotBlank() },
        )
    }
}

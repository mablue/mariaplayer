package ir.mariaplayer.lyrics

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * PR-L44: return-all fetcher. No auto-picking, no dictionary, no heuristics.
 *
 * The user edits title/artist in the form, taps Search, and sees every
 * result from every source. They pick what fits. That is the design.
 *
 * Sources queried in parallel (all keyless HTTPS, strictly budget-bounded so
 * sanctioned/filtered hosts never hang the app):
 *   - LRCLIB /api/get     (with duration ±2s)
 *   - LRCLIB /api/search  (track_name + artist_name, plus ?q= fallback)
 *   - Genius              (search + page scrape, strict filter)
 *   - NetEase Music       (search + synced LRC API)
 *   - lyrics.ovh          (single request, timeout 3s)
 *   - Lyrist              (keyless REST lyrics)
 *   - Textyl              (keyless synced timestamps -> LRC)
 *
 * Results sorted by fuzzy score via [LyricsScorer] but NEVER rejected.
 * Empty-text results are dropped. Duplicates across (source, title, artist)
 * are removed.
 */
class LyricsFetcher(
    private val lrclibTimeoutMs: Int = 5000,
    private val geniusTimeoutMs: Int = 6000,
    private val ovhTimeoutMs: Int = 3000,
    private val totalBudgetMs: Long = 12_000L,
    private val userAgent: String = "MariaPlayer/1.0 (lyrics PR-L44)",
    private val neteaseTimeoutMs: Int = 4500,
    private val lyristTimeoutMs: Int = 3500,
    private val textylTimeoutMs: Int = 3500,
) {
    private data class CooldownEntry(val failures: Int = 0, val blockedUntilMs: Long = 0L)

    private sealed class HttpOutcome {
        data class Ok(val body: String) : HttpOutcome()
        data class ClientOrNotFound(val code: Int) : HttpOutcome()
        data object NetworkOrBlocked : HttpOutcome()
    }

    suspend fun fetchAll(
        title: String,
        artist: String,
        durationSec: Int,
        respectCooldown: Boolean = false,
    ): List<LyricsResult> {
        if (title.isBlank()) return emptyList()

        val collected = ConcurrentLinkedQueue<LyricsResult>()
        val activeConnections = ConcurrentHashMap.newKeySet<HttpURLConnection>()
        val cancelled = AtomicBoolean(false)
        val allDone = CompletableDeferred<Unit>()

        val tasks = mutableListOf<suspend () -> Unit>()
        if (!respectCooldown || !isHostCoolingDown("lrclib")) {
            tasks += { tryLrclibGet(title, artist, durationSec, collected, activeConnections, cancelled) }
            tasks += { tryLrclibSearch(title, artist, collected, activeConnections, cancelled) }
            tasks += { tryLrclibQuerySearch(title, artist, collected, activeConnections, cancelled) }
        }
        if (!respectCooldown || !isHostCoolingDown("genius")) {
            tasks += { tryGenius(title, artist, collected, activeConnections, cancelled) }
        }
        if (!respectCooldown || !isHostCoolingDown("netease")) {
            tasks += { tryNetease(title, artist, durationSec, collected, activeConnections, cancelled) }
        }
        if (!respectCooldown || !isHostCoolingDown("lyrics.ovh")) {
            tasks += { tryLyricsOvh(title, artist, collected, activeConnections, cancelled) }
        }
        if (!respectCooldown || !isHostCoolingDown("lyrist")) {
            tasks += { tryLyrist(title, artist, collected, activeConnections, cancelled) }
        }
        if (!respectCooldown || !isHostCoolingDown("textyl")) {
            tasks += { tryTextyl(title, artist, collected, activeConnections, cancelled) }
        }

        if (tasks.isEmpty()) return emptyList()

        val remaining = AtomicInteger(tasks.size)
        val jobs = ArrayList<Job>(tasks.size)

        try {
            for (task in tasks) {
                jobs += fetchScope.launch {
                    try {
                        if (!cancelled.get()) task()
                    } catch (_: CancellationException) {
                    } catch (_: Exception) {
                    } finally {
                        if (remaining.decrementAndGet() == 0) {
                            allDone.complete(Unit)
                        }
                    }
                }
            }
            withTimeoutOrNull(totalBudgetMs) {
                allDone.await()
            }
        } finally {
            cancelled.set(true)
            for (j in jobs) j.cancel()
            val toClose = activeConnections.toList()
            if (toClose.isNotEmpty()) {
                fetchScope.launch {
                    for (conn in toClose) {
                        try { conn.disconnect() } catch (_: Exception) {}
                    }
                }
            }
        }

        val seen = mutableSetOf<String>()
        val unique = mutableListOf<LyricsResult>()
        for (r in collected) {
            if (r.plainLyrics.isNullOrBlank() && r.syncedLyrics.isNullOrBlank()) continue
            val key = "${r.source}|${r.title.lowercase().trim()}|${r.artist.lowercase().trim()}"
            if (seen.add(key)) unique.add(r)
        }

        return unique.map { r ->
            r.copy(
                syncedLyrics = ir.mariaplayer.util.sanitizeJsonString(r.syncedLyrics),
                plainLyrics = ir.mariaplayer.util.sanitizeJsonString(r.plainLyrics),
            )
        }.filter { !it.plainLyrics.isNullOrBlank() || !it.syncedLyrics.isNullOrBlank() }
            .map { r ->
                r.copy(score = LyricsScorer.score(
                    targetTitle = title,
                    targetArtist = artist,
                    targetDurationSec = durationSec,
                    candidateTitle = r.title,
                    candidateArtist = r.artist,
                    candidateDurationSec = r.durationSec,
                ))
            }.sortedByDescending { it.score }
    }

    // ─── LRCLIB /api/get ───
    private fun tryLrclibGet(
        title: String,
        artist: String,
        durationSec: Int,
        out: ConcurrentLinkedQueue<LyricsResult>,
        activeConns: MutableSet<HttpURLConnection>,
        cancelled: AtomicBoolean,
    ) {
        try {
            val deltas = if (durationSec > 0) listOf(0, -2) else listOf(0)
            for (d in deltas) {
                if (cancelled.get()) return
                val dur = if (durationSec > 0) (durationSec + d).coerceAtLeast(0) else -1
                val urlStr = buildString {
                    append("https://lrclib.net/api/get?track_name=")
                        .append(URLEncoder.encode(title, "UTF-8"))
                    if (artist.isNotBlank()) {
                        append("&artist_name=").append(URLEncoder.encode(artist, "UTF-8"))
                    }
                    if (dur > 0) append("&duration=").append(dur)
                }
                val body = httpGetHost("lrclib", urlStr, lrclibTimeoutMs, activeConns, cancelled) ?: continue
                val o = try { JSONObject(body) } catch (_: Exception) { continue }
                val r = LyricsResult(
                    title = o.optString("trackName", ""),
                    artist = o.optString("artistName", ""),
                    album = o.optString("albumName", "").ifBlank { null },
                    durationSec = if (o.has("duration"))
                        o.optInt("duration", -1).takeIf { it >= 0 } else null,
                    syncedLyrics = o.optString("syncedLyrics", "").ifBlank { null },
                    plainLyrics = o.optString("plainLyrics", "").ifBlank { null },
                    source = "lrclib",
                    score = 0,
                )
                if (!r.plainLyrics.isNullOrBlank() || !r.syncedLyrics.isNullOrBlank()) {
                    out.add(r)
                    return
                }
            }
        } catch (_: Exception) {}
    }

    // ─── LRCLIB /api/search (structured track_name + artist_name) ───
    private fun tryLrclibSearch(
        title: String,
        artist: String,
        out: ConcurrentLinkedQueue<LyricsResult>,
        activeConns: MutableSet<HttpURLConnection>,
        cancelled: AtomicBoolean,
    ) {
        try {
            val urlStr = buildString {
                append("https://lrclib.net/api/search?track_name=")
                    .append(URLEncoder.encode(title, "UTF-8"))
                if (artist.isNotBlank()) {
                    append("&artist_name=").append(URLEncoder.encode(artist, "UTF-8"))
                }
            }
            val body = httpGetHost("lrclib", urlStr, lrclibTimeoutMs, activeConns, cancelled) ?: return
            parseLrclibSearchJson(body, source = "lrclib-search", out = out, maxPerBatch = 5)
        } catch (_: Exception) {}
    }

    // ─── LRCLIB /api/search?q= fallback (helps when artist tag is blank/merged) ───
    private fun tryLrclibQuerySearch(
        title: String,
        artist: String,
        out: ConcurrentLinkedQueue<LyricsResult>,
        activeConns: MutableSet<HttpURLConnection>,
        cancelled: AtomicBoolean,
    ) {
        try {
            val query = "$artist $title".trim()
            if (query.length < 3) return
            val urlStr = "https://lrclib.net/api/search?q=" + URLEncoder.encode(query, "UTF-8")
            val body = httpGetHost("lrclib", urlStr, lrclibTimeoutMs, activeConns, cancelled) ?: return
            parseLrclibSearchJson(body, source = "lrclib-search", out = out, maxPerBatch = 3)
        } catch (_: Exception) {}
    }

    // ─── Genius (delegate to existing GeniusProvider) ───
    private suspend fun tryGenius(
        title: String,
        artist: String,
        out: ConcurrentLinkedQueue<LyricsResult>,
        activeConns: MutableSet<HttpURLConnection>,
        cancelled: AtomicBoolean,
    ) {
        try {
            val r = GeniusProvider.fetch(
                title = title,
                artist = artist,
                timeoutMs = geniusTimeoutMs,
                onConnection = { conn -> activeConns.add(conn) },
                isCancelled = { cancelled.get() },
            )
            if (r is LyricsFetchResult.Found) {
                recordHostSuccess("genius")
                val res = r.result
                if (!res.plainLyrics.isNullOrBlank() || !res.syncedLyrics.isNullOrBlank()) {
                    out.add(res)
                }
            }
        } catch (_: CancellationException) {
            throw CancellationException()
        } catch (_: Exception) {
            recordHostFailure("genius")
        }
    }

    // ─── NetEase Cloud Music (keyless HTTPS, non-US-sanctioned, synced LRC) ───
    private fun tryNetease(
        title: String,
        artist: String,
        durationSec: Int,
        out: ConcurrentLinkedQueue<LyricsResult>,
        activeConns: MutableSet<HttpURLConnection>,
        cancelled: AtomicBoolean,
    ) {
        try {
            val q = "$artist $title".trim()
            if (q.length < 2) return
            val searchUrl = "https://music.163.com/api/search/get/web?s=" +
                URLEncoder.encode(q, "UTF-8") + "&type=1&offset=0&limit=3"
            val headers = mapOf(
                "Referer" to "https://music.163.com",
                "Origin" to "https://music.163.com",
            )
            val searchBody = httpGetHost(
                hostKey = "netease",
                url = searchUrl,
                timeoutMs = neteaseTimeoutMs,
                activeConns = activeConns,
                cancelled = cancelled,
                extraHeaders = headers,
            ) ?: return

            val candidates = parseNeteaseSearchSongs(searchBody, durationSec)
            for (cand in candidates.take(2)) {
                if (cancelled.get()) return
                val lyricUrl = "https://music.163.com/api/song/lyric?id=${cand.id}&lv=-1&tv=-1&os=pc"
                val lyricBody = httpGetHost(
                    hostKey = "netease",
                    url = lyricUrl,
                    timeoutMs = neteaseTimeoutMs,
                    activeConns = activeConns,
                    cancelled = cancelled,
                    extraHeaders = headers,
                ) ?: continue
                val res = parseNeteaseLyricResponse(lyricBody, cand) ?: continue
                out.add(res)
                return
            }
        } catch (_: Exception) {}
    }

    // ─── lyrics.ovh ───
    private fun tryLyricsOvh(
        title: String,
        artist: String,
        out: ConcurrentLinkedQueue<LyricsResult>,
        activeConns: MutableSet<HttpURLConnection>,
        cancelled: AtomicBoolean,
    ) {
        if (artist.isBlank()) return
        try {
            val urlStr = "https://api.lyrics.ovh/v1/" +
                URLEncoder.encode(artist, "UTF-8") + "/" +
                URLEncoder.encode(title, "UTF-8")
            val body = httpGetHost("lyrics.ovh", urlStr, ovhTimeoutMs, activeConns, cancelled) ?: return
            val o = try { JSONObject(body) } catch (_: Exception) { return }
            val lyrics = o.optString("lyrics", "").trim()
            if (lyrics.length < 60) return
            out.add(LyricsResult(
                title = title,
                artist = artist,
                album = null,
                durationSec = null,
                syncedLyrics = null,
                plainLyrics = lyrics,
                source = "lyrics.ovh",
                score = 0,
            ))
        } catch (_: Exception) {}
    }

    // ─── Lyrist (keyless REST JSON) ───
    private fun tryLyrist(
        title: String,
        artist: String,
        out: ConcurrentLinkedQueue<LyricsResult>,
        activeConns: MutableSet<HttpURLConnection>,
        cancelled: AtomicBoolean,
    ) {
        if (title.trim().length < 2) return
        try {
            val encTitle = encodePathSegment(title.trim())
            val urlStr = if (artist.isNotBlank()) {
                "https://lyrist.vercel.app/api/$encTitle/${encodePathSegment(artist.trim())}"
            } else {
                "https://lyrist.vercel.app/api/$encTitle"
            }
            val body = httpGetHost("lyrist", urlStr, lyristTimeoutMs, activeConns, cancelled) ?: return
            val parsed = parseLyristResponse(body, fallbackTitle = title, fallbackArtist = artist) ?: return
            out.add(parsed)
        } catch (_: Exception) {}
    }

    // ─── Textyl (keyless synced JSON -> LRC) ───
    private fun tryTextyl(
        title: String,
        artist: String,
        out: ConcurrentLinkedQueue<LyricsResult>,
        activeConns: MutableSet<HttpURLConnection>,
        cancelled: AtomicBoolean,
    ) {
        if (title.trim().length < 3) return
        try {
            val q = "$artist $title".trim()
            val urlStr = "https://api.textyl.co/api/lyrics?q=" + URLEncoder.encode(q, "UTF-8")
            val body = httpGetHost("textyl", urlStr, textylTimeoutMs, activeConns, cancelled) ?: return
            val parsed = parseTextylResponse(body, title = title, artist = artist) ?: return
            out.add(parsed)
        } catch (_: Exception) {}
    }

    private fun httpGetHost(
        hostKey: String,
        url: String,
        timeoutMs: Int,
        activeConns: MutableSet<HttpURLConnection>,
        cancelled: AtomicBoolean,
        extraHeaders: Map<String, String> = emptyMap(),
    ): String? {
        if (cancelled.get()) return null
        return when (val outcome = httpGetText(url, timeoutMs, activeConns, extraHeaders)) {
            is HttpOutcome.Ok -> {
                recordHostSuccess(hostKey)
                outcome.body
            }
            is HttpOutcome.ClientOrNotFound -> {
                // 403/429 indicates blocking/rate-limiting; 404 means reachable but missing track.
                if (outcome.code == 403 || outcome.code == 429) {
                    recordHostFailure(hostKey)
                } else {
                    recordHostSuccess(hostKey)
                }
                null
            }
            HttpOutcome.NetworkOrBlocked -> {
                if (!cancelled.get()) recordHostFailure(hostKey)
                null
            }
        }
    }

    private fun httpGetText(
        url: String,
        timeoutMs: Int,
        activeConns: MutableSet<HttpURLConnection>,
        extraHeaders: Map<String, String> = emptyMap(),
    ): HttpOutcome {
        val conn = try {
            (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = minOf(timeoutMs, 2500)
                readTimeout = timeoutMs
                requestMethod = "GET"
                setRequestProperty("User-Agent", userAgent)
                setRequestProperty("Accept", "application/json,text/html")
                extraHeaders.forEach { (k, v) -> setRequestProperty(k, v) }
            }
        } catch (_: Exception) {
            return HttpOutcome.NetworkOrBlocked
        }
        activeConns.add(conn)
        return try {
            val code = conn.responseCode
            if (code == 200) {
                HttpOutcome.Ok(conn.inputStream.bufferedReader().use { it.readText() })
            } else {
                HttpOutcome.ClientOrNotFound(code)
            }
        } catch (_: Exception) {
            HttpOutcome.NetworkOrBlocked
        } finally {
            activeConns.remove(conn)
            try { conn.disconnect() } catch (_: Exception) {}
        }
    }

    internal data class NeteaseCandidate(
        val id: Long,
        val title: String,
        val artist: String,
        val album: String?,
        val durationSec: Int?,
    )

    companion object {
        private val fetchScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val hostCooldowns = ConcurrentHashMap<String, CooldownEntry>()
        private const val COOLDOWN_MS = 90_000L

        private fun isHostCoolingDown(hostKey: String): Boolean {
            val entry = hostCooldowns[hostKey] ?: return false
            return entry.blockedUntilMs > System.currentTimeMillis()
        }

        private fun recordHostSuccess(hostKey: String) {
            hostCooldowns.remove(hostKey)
        }

        private fun recordHostFailure(hostKey: String) {
            val prev = hostCooldowns[hostKey]
            val failures = (prev?.failures ?: 0) + 1
            val blockedUntil = if (failures >= 2) System.currentTimeMillis() + COOLDOWN_MS else 0L
            hostCooldowns[hostKey] = CooldownEntry(failures = failures, blockedUntilMs = blockedUntil)
        }

        private fun encodePathSegment(raw: String): String =
            URLEncoder.encode(raw, "UTF-8").replace("+", "%20")

        internal fun parseLrclibSearchJson(
            body: String,
            source: String,
            out: ConcurrentLinkedQueue<LyricsResult>,
            maxPerBatch: Int,
        ) {
            val arr = try { JSONArray(body) } catch (_: Exception) { return }
            var added = 0
            for (i in 0 until arr.length()) {
                val o = try { arr.getJSONObject(i) } catch (_: Exception) { continue }
                val plain = o.optString("plainLyrics", "").ifBlank { null }
                val synced = o.optString("syncedLyrics", "").ifBlank { null }
                if (plain == null && synced == null) continue
                out.add(LyricsResult(
                    title = o.optString("trackName", ""),
                    artist = o.optString("artistName", ""),
                    album = o.optString("albumName", "").ifBlank { null },
                    durationSec = if (o.has("duration"))
                        o.optInt("duration", -1).takeIf { it >= 0 } else null,
                    syncedLyrics = synced,
                    plainLyrics = plain,
                    source = source,
                    score = 0,
                ))
                added++
                if (added >= maxPerBatch) return
            }
        }

        internal fun parseNeteaseSearchSongs(
            body: String,
            targetDurationSec: Int,
        ): List<NeteaseCandidate> {
            val root = try { JSONObject(body) } catch (_: Exception) { return emptyList() }
            if (root.optInt("code", -1) != 200) return emptyList()
            val songs = root.optJSONObject("result")?.optJSONArray("songs") ?: return emptyList()
            val list = ArrayList<NeteaseCandidate>(songs.length())
            for (i in 0 until songs.length()) {
                val s = songs.optJSONObject(i) ?: continue
                val id = s.optLong("id", -1L)
                if (id <= 0L) continue
                val title = s.optString("name", "").trim()
                if (title.isEmpty()) continue
                val artistsArr = s.optJSONArray("artists") ?: s.optJSONArray("ar")
                val artistNames = buildList {
                    if (artistsArr != null) {
                        for (j in 0 until artistsArr.length()) {
                            val name = artistsArr.optJSONObject(j)?.optString("name", "")?.trim()
                            if (!name.isNullOrEmpty()) add(name)
                        }
                    }
                }.joinToString(", ")
                val album = (s.optJSONObject("album") ?: s.optJSONObject("al"))
                    ?.optString("name", "")?.trim()?.ifBlank { null }
                val durMs = when {
                    s.has("duration") -> s.optLong("duration", -1L)
                    s.has("dt") -> s.optLong("dt", -1L)
                    else -> -1L
                }
                val durSec = if (durMs > 0L) (durMs / 1000L).toInt() else null
                list.add(NeteaseCandidate(id, title, artistNames, album, durSec))
            }
            if (targetDurationSec <= 0) return list
            return list.sortedBy { c ->
                c.durationSec?.let { kotlin.math.abs(it - targetDurationSec) } ?: 9999
            }
        }

        internal fun parseNeteaseLyricResponse(
            body: String,
            candidate: NeteaseCandidate,
        ): LyricsResult? {
            val root = try { JSONObject(body) } catch (_: Exception) { return null }
            if (root.optInt("code", -1) != 200) return null
            val rawLrc = root.optJSONObject("lrc")?.optString("lyric", "")?.trim().orEmpty()
            if (rawLrc.isBlank()) return null

            val parsed = LrcParser.parse(rawLrc)
            val nonEmptyLines = parsed.map { it.text.trim() }.filter { it.isNotEmpty() }
            if (nonEmptyLines.size >= 3) {
                val joinedPlain = nonEmptyLines.joinToString("\n")
                if (joinedPlain.length < 40) return null
                return LyricsResult(
                    title = candidate.title,
                    artist = candidate.artist,
                    album = candidate.album,
                    durationSec = candidate.durationSec,
                    syncedLyrics = rawLrc,
                    plainLyrics = joinedPlain,
                    source = "netease",
                    score = 0,
                )
            }
            val plainFallback = rawLrc.lines()
                .map { it.trim() }
                .filter { it.isNotEmpty() && !it.startsWith("[") }
                .joinToString("\n")
            if (plainFallback.length < 60) return null
            return LyricsResult(
                title = candidate.title,
                artist = candidate.artist,
                album = candidate.album,
                durationSec = candidate.durationSec,
                syncedLyrics = null,
                plainLyrics = plainFallback,
                source = "netease",
                score = 0,
            )
        }

        internal fun parseLyristResponse(
            body: String,
            fallbackTitle: String,
            fallbackArtist: String,
        ): LyricsResult? {
            val trimmed = body.trim()
            if (!trimmed.startsWith("{")) return null
            val o = try { JSONObject(trimmed) } catch (_: Exception) { return null }
            val lyrics = o.optString("lyrics", "").trim()
            if (lyrics.length < 60) return null
            if (lyrics.startsWith("<!DOCTYPE", ignoreCase = true) ||
                lyrics.startsWith("<html", ignoreCase = true)
            ) return null
            val resTitle = o.optString("title", "").trim().ifBlank { fallbackTitle }
            val resArtist = o.optString("artist", "").trim().ifBlank { fallbackArtist }
            return LyricsResult(
                title = resTitle,
                artist = resArtist,
                album = null,
                durationSec = null,
                syncedLyrics = null,
                plainLyrics = lyrics,
                source = "lyrist",
                score = 0,
            )
        }

        internal fun parseTextylResponse(
            body: String,
            title: String,
            artist: String,
        ): LyricsResult? {
            val trimmed = body.trim()
            if (!trimmed.startsWith("[")) return null
            val arr = try { JSONArray(trimmed) } catch (_: Exception) { return null }
            if (arr.length() < 3) return null

            val lrcSb = StringBuilder()
            val plainSb = StringBuilder()
            var lineCount = 0
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val text = (obj.optString("line", "").ifBlank { obj.optString("lyrics", "") }).trim()
                if (text.isEmpty()) continue
                val ms: Long = when {
                    obj.has("time") -> obj.optLong("time", -1L)
                    obj.has("seconds") -> (obj.optDouble("seconds", -1.0) * 1000.0).toLong()
                    else -> -1L
                }
                if (ms < 0L) continue
                val min = ms / 60_000L
                val sec = (ms % 60_000L) / 1000L
                val cs = (ms % 1000L) / 10L
                lrcSb.append(String.format(Locale.US, "[%02d:%02d.%02d] %s\n", min, sec, cs, text))
                plainSb.append(text).append('\n')
                lineCount++
            }
            val plain = plainSb.toString().trim()
            if (lineCount < 3 || plain.length < 60) return null
            return LyricsResult(
                title = title,
                artist = artist,
                album = null,
                durationSec = null,
                syncedLyrics = lrcSb.toString().trim(),
                plainLyrics = plain,
                source = "textyl",
                score = 0,
            )
        }
    }
}

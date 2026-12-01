package ir.mariaplayer.translate

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object OnlineTranslator {

    private const val UA_CHROME =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/120.0"
    private const val UA_ANDROID_TRANSLATE =
        "AndroidTranslate/5.3.0.RC02.130475354-53000263 5.1 phone TRANSLATE_OPM5_TEST_1"

    internal enum class Backend(val displayName: String) {
        GOOGLE_GTX_T("Google gtx"),
        MS_EDGE("MS Edge"),
        GOOGLE_CLIENTS5_T("Google clients5"),
        GOOGLE_AT_T("Google Mobile"),
        GOOGLE_SINGLE("Google single"),
    }

    internal data class HttpResult(
        val code: Int,
        val body: String?,
        val error: String? = null,
    )

    internal data class ChunkOutcome(
        val index: Int,
        val lines: List<String>?,
    )

    @Volatile
    private var preferredBackend: Backend = Backend.GOOGLE_GTX_T

    suspend fun translateBatch(
        lines: List<String>,
        targetLang: String,
        timeoutMs: Int = 3500,
    ): List<String>? = withContext(Dispatchers.IO) {
        if (lines.isEmpty()) return@withContext emptyList()
        val target = targetLang.lowercase().trim()
        if (target.isBlank()) return@withContext null

        val nonBlankIndices = ArrayList<Int>(lines.size)
        val nonBlankLines = ArrayList<String>(lines.size)
        lines.forEachIndexed { idx, line ->
            if (line.isNotBlank()) {
                nonBlankIndices.add(idx)
                nonBlankLines.add(line)
            }
        }
        if (nonBlankLines.isEmpty()) {
            return@withContext List(lines.size) { "" }
        }

        val chunks = chunkLines(nonBlankLines, maxLines = 25, maxChars = 1200)
        val ordered = orderedBackends()
        val deadBackends = HashSet<Backend>()

        // Translate the first chunk sequentially across tiers to discover the fastest
        // working backend on the current network and avoid repeating dead timeouts.
        var winningBackend: Backend? = null
        var firstTranslated: List<String>? = null
        for (backend in ordered) {
            val res = translateChunkWith(backend, chunks[0], target, timeoutMs)
            if (res.lines != null) {
                winningBackend = backend
                preferredBackend = backend
                firstTranslated = res.lines
                break
            } else {
                deadBackends.add(backend)
            }
        }
        if (firstTranslated == null || winningBackend == null) {
            return@withContext null
        }

        val translatedNonBlank = ArrayList<String>(nonBlankLines.size)
        translatedNonBlank.addAll(firstTranslated)

        if (chunks.size > 1) {
            val semaphore = Semaphore(3)
            val remainingOrder = listOf(winningBackend) +
                ordered.filter { it != winningBackend && it !in deadBackends } +
                ordered.filter { it in deadBackends }

            val restResults: List<ChunkOutcome> = coroutineScope {
                (1 until chunks.size).map { chunkIdx ->
                    async {
                        semaphore.withPermit {
                            val chunk = chunks[chunkIdx]
                            var out: List<String>? = null
                            for (backend in remainingOrder) {
                                val res = translateChunkWith(backend, chunk, target, timeoutMs)
                                if (res.lines != null) {
                                    out = res.lines
                                    break
                                }
                            }
                            ChunkOutcome(chunkIdx, out)
                        }
                    }
                }.awaitAll()
            }

            for (outcome in restResults.sortedBy { it.index }) {
                val part = outcome.lines ?: return@withContext null
                translatedNonBlank.addAll(part)
            }
        }

        if (translatedNonBlank.size != nonBlankLines.size) return@withContext null

        val result = MutableList(lines.size) { "" }
        nonBlankIndices.forEachIndexed { pos, origIdx ->
            result[origIdx] = translatedNonBlank[pos]
        }
        result
    }

    internal suspend fun probeSingle(
        backend: Backend,
        text: String,
        targetLang: String,
        timeoutMs: Int,
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val target = targetLang.lowercase().trim()
        val attempt = translateChunkWith(backend, listOf(text), target, timeoutMs)
        val line = attempt.lines?.firstOrNull()
        if (!line.isNullOrBlank()) {
            true to line
        } else {
            false to (attempt.error ?: "empty")
        }
    }

    private fun orderedBackends(): List<Backend> {
        val pref = preferredBackend
        val all = Backend.entries
        return listOf(pref) + all.filter { it != pref }
    }

    private data class AttemptResult(
        val lines: List<String>?,
        val error: String? = null,
    )

    private fun translateChunkWith(
        backend: Backend,
        batch: List<String>,
        target: String,
        timeoutMs: Int,
    ): AttemptResult = try {
        when (backend) {
            Backend.GOOGLE_GTX_T -> callGoogleTranslateAT(
                url = "https://translate.googleapis.com/translate_a/t?client=gtx&sl=auto&tl=$target",
                ua = UA_CHROME,
                batch = batch,
                timeoutMs = timeoutMs,
            )
            Backend.MS_EDGE -> callMSEdge(batch, target, timeoutMs)
            Backend.GOOGLE_CLIENTS5_T -> callGoogleTranslateAT(
                url = "https://clients5.google.com/translate_a/t?client=dict-chrome-ex&sl=auto&tl=$target",
                ua = UA_CHROME,
                batch = batch,
                timeoutMs = timeoutMs,
            )
            Backend.GOOGLE_AT_T -> callGoogleTranslateAT(
                url = "https://translate.googleapis.com/translate_a/t?client=at&sl=auto&tl=$target",
                ua = UA_ANDROID_TRANSLATE,
                batch = batch,
                timeoutMs = timeoutMs,
            )
            Backend.GOOGLE_SINGLE -> callGoogleSingle(batch, target, timeoutMs)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        AttemptResult(null, e.message?.take(40) ?: "error")
    }

    private fun callGoogleTranslateAT(
        url: String,
        ua: String,
        batch: List<String>,
        timeoutMs: Int,
    ): AttemptResult {
        val formBody = batch.joinToString("&") {
            "q=${URLEncoder.encode(it, "UTF-8")}"
        }
        val res = httpPost(
            url = url,
            body = formBody,
            contentType = "application/x-www-form-urlencoded; charset=UTF-8",
            ua = ua,
            timeoutMs = timeoutMs,
        )
        val body = res.body ?: return AttemptResult(null, res.error ?: "HTTP ${res.code}")
        val parsed = parseGoogleTranslateAT(body, batch.size)
            ?: return AttemptResult(null, "parse error")
        return AttemptResult(parsed)
    }

    private fun callMSEdge(
        batch: List<String>,
        target: String,
        timeoutMs: Int,
    ): AttemptResult {
        val payload = JSONArray(batch).toString()
        val headers = mapOf(
            "Origin" to "https://edge.microsoft.com",
            "Referer" to "https://edge.microsoft.com/translate/",
        )
        var res = httpPost(
            url = "https://edge.microsoft.com/translate/translatetext?to=$target&isEnterpriseClient=false",
            body = payload,
            contentType = "application/json; charset=UTF-8",
            ua = UA_CHROME,
            timeoutMs = timeoutMs,
            extraHeaders = headers,
        )
        if (res.code == 400) {
            val from = detectSource(batch.joinToString("\n"))
            res = httpPost(
                url = "https://edge.microsoft.com/translate/translatetext?from=$from&to=$target&isEnterpriseClient=false",
                body = payload,
                contentType = "application/json; charset=UTF-8",
                ua = UA_CHROME,
                timeoutMs = timeoutMs,
                extraHeaders = headers,
            )
        }
        val body = res.body ?: return AttemptResult(null, res.error ?: "HTTP ${res.code}")
        val parsed = parseMSEdgeResponse(body, batch.size)
            ?: return AttemptResult(null, "parse error")
        return AttemptResult(parsed)
    }

    private fun callGoogleSingle(
        batch: List<String>,
        target: String,
        timeoutMs: Int,
    ): AttemptResult {
        val formBody = "q=${URLEncoder.encode(batch.joinToString("\n"), "UTF-8")}"
        val res = httpPost(
            url = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=$target&dt=t",
            body = formBody,
            contentType = "application/x-www-form-urlencoded; charset=UTF-8",
            ua = UA_CHROME,
            timeoutMs = timeoutMs,
        )
        val body = res.body ?: return AttemptResult(null, res.error ?: "HTTP ${res.code}")
        val parsed = parseGoogleSingleResponse(body, batch.size)
            ?: return AttemptResult(null, "parse error")
        return AttemptResult(parsed)
    }

    internal fun chunkLines(
        lines: List<String>,
        maxLines: Int = 25,
        maxChars: Int = 1200,
    ): List<List<String>> {
        if (lines.isEmpty()) return emptyList()
        val chunks = ArrayList<List<String>>()
        var current = ArrayList<String>()
        var chars = 0
        for (line in lines) {
            val len = line.length
            if (current.isNotEmpty() && (current.size >= maxLines || chars + len > maxChars)) {
                chunks.add(current)
                current = ArrayList()
                chars = 0
            }
            current.add(line)
            chars += len
        }
        if (current.isNotEmpty()) chunks.add(current)
        return chunks
    }

    internal fun cleanTranslatedLine(raw: String?): String? {
        val s = ir.mariaplayer.util.sanitizeJsonString(raw) ?: return null
        val singleLine = s.replace('\r', ' ').replace('\n', ' ').trim()
        return singleLine.ifBlank { null }
    }

    internal fun parseMSEdgeResponse(body: String, expectedCount: Int): List<String>? {
        val trimmed = body.trim()
        if (trimmed.isEmpty() || expectedCount <= 0) return null
        return try {
            if (trimmed.startsWith("[")) {
                val arr = JSONArray(trimmed)
                if (arr.length() != expectedCount) return null
                val out = ArrayList<String>(expectedCount)
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: return null
                    val trs = item.optJSONArray("translations") ?: return null
                    if (trs.length() == 0) return null
                    val text = cleanTranslatedLine(trs.optJSONObject(0)?.optString("text", ""))
                        ?: return null
                    out.add(text)
                }
                out
            } else if (trimmed.startsWith("{") && expectedCount == 1) {
                val trs = JSONObject(trimmed).optJSONArray("translations") ?: return null
                if (trs.length() == 0) return null
                val text = cleanTranslatedLine(trs.optJSONObject(0)?.optString("text", ""))
                    ?: return null
                listOf(text)
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    internal fun parseGoogleTranslateAT(body: String, expectedCount: Int): List<String>? {
        val trimmed = body.trim()
        if (!trimmed.startsWith("[") || expectedCount <= 0) return null
        return try {
            val outer = JSONArray(trimmed)
            if (outer.length() != expectedCount) return null
            val out = ArrayList<String>(expectedCount)
            for (i in 0 until outer.length()) {
                val elem = outer.opt(i) ?: return null
                val rawText = when (elem) {
                    is String -> elem
                    is JSONArray -> {
                        when (elem.opt(0)) {
                            is String -> elem.optString(0, "")
                            is JSONArray -> buildString {
                                for (j in 0 until elem.length()) {
                                    val seg = elem.optJSONArray(j) ?: continue
                                    if (seg.length() > 0) append(seg.optString(0, ""))
                                }
                            }
                            else -> ""
                        }
                    }
                    else -> ""
                }
                val cleaned = cleanTranslatedLine(rawText) ?: return null
                out.add(cleaned)
            }
            out
        } catch (_: Exception) {
            null
        }
    }

    internal fun parseGoogleSingleResponse(body: String, expectedCount: Int): List<String>? {
        val trimmed = body.trim()
        if (!trimmed.startsWith("[") || expectedCount <= 0) return null
        return try {
            val outer = JSONArray(trimmed)
            val inner = outer.optJSONArray(0) ?: return null
            val sb = StringBuilder()
            for (i in 0 until inner.length()) {
                val seg = inner.optJSONArray(i) ?: continue
                if (seg.length() > 0) sb.append(seg.optString(0, ""))
            }
            val rawSplit = sb.toString().split("\n").toMutableList()
            if (rawSplit.size == expectedCount + 1 && rawSplit.last().isBlank()) {
                rawSplit.removeAt(rawSplit.lastIndex)
            }
            if (rawSplit.size != expectedCount) return null
            val out = ArrayList<String>(expectedCount)
            for (line in rawSplit) {
                val cleaned = cleanTranslatedLine(line) ?: return null
                out.add(cleaned)
            }
            out
        } catch (_: Exception) {
            null
        }
    }

    private fun detectSource(text: String): String {
        for (ch in text) {
            if (ch in '\u0600'..'\u06FF' || ch in '\uFB50'..'\uFDFF' || ch in '\uFE70'..'\uFEFF') {
                return "fa"
            }
        }
        return "en"
    }

    private fun httpPost(
        url: String,
        body: String,
        contentType: String,
        ua: String,
        timeoutMs: Int,
        extraHeaders: Map<String, String> = emptyMap(),
    ): HttpResult {
        val conn = try {
            (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("User-Agent", ua)
                setRequestProperty("Content-Type", contentType)
                setRequestProperty("Accept", "application/json, text/plain, */*")
                extraHeaders.forEach { (k, v) -> setRequestProperty(k, v) }
            }
        } catch (e: Exception) {
            return HttpResult(-1, null, e.javaClass.simpleName)
        }
        return try {
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            if (code == 200) {
                val text = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                HttpResult(code, text)
            } else {
                HttpResult(code, null, "HTTP $code")
            }
        } catch (e: Exception) {
            HttpResult(-1, null, e.message?.take(32) ?: e.javaClass.simpleName)
        } finally {
            try { conn.disconnect() } catch (_: Exception) {}
        }
    }
}

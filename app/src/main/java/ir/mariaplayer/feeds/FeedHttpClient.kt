package ir.mariaplayer.feeds

import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLDecoder
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.TimeZone

/**
 * Shared single-shot HTTP transport and tolerant XML/HTML/date/filename parsing utilities.
 * Keeps platform-independent networking and text sanitization in one cohesive module.
 */
object FeedHttpClient {

    const val CONNECT_TIMEOUT_MS = 10_000
    const val READ_TIMEOUT_MS = 12_000
    const val MAX_BYTES = 4 * 1024 * 1024
    const val MAX_EPISODES_PER_FEED = 250
    const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

    private val AUDIO_EXTENSIONS = setOf(
        "mp3", "m4a", "m4b", "aac", "ogg", "oga", "opus", "flac", "wav",
    )

    data class HttpResponse(
        val code: Int,
        val body: String,
        val finalUrl: String,
        val contentType: String,
    )

    fun normalizeHttpUrl(raw: String): String {
        val t = raw.trim()
        return if (t.startsWith("http://", true) || t.startsWith("https://", true)) t
        else "https://$t"
    }

    fun safeHttpGet(urlString: String, accept: String = "*/*"): HttpResponse {
        var current = urlString
        for (hop in 0..4) {
            val url = URL(current)
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", accept)
                setRequestProperty("Accept-Language", "fa,en;q=0.9")
            }
            try {
                val code = conn.responseCode
                if (code in 300..399) {
                    val loc = conn.getHeaderField("Location")?.trim()
                    if (!loc.isNullOrEmpty()) {
                        current = resolveUrl(current, loc)
                        continue
                    }
                }
                val contentType = conn.contentType.orEmpty()
                val ctLow = contentType.lowercase()
                if (ctLow.startsWith("audio/") || ctLow.startsWith("video/") ||
                    ctLow.startsWith("application/ogg") || ctLow == "application/octet-stream"
                ) {
                    return HttpResponse(
                        code = code,
                        body = "",
                        finalUrl = current,
                        contentType = contentType,
                    )
                }
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val body = stream?.use { input ->
                    val out = ByteArrayOutputStream()
                    val buf = ByteArray(8192)
                    var total = 0
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        total += n
                        if (total > MAX_BYTES) break
                        out.write(buf, 0, n)
                    }
                    out.toString("UTF-8")
                }.orEmpty()
                return HttpResponse(
                    code = code,
                    body = body,
                    finalUrl = current,
                    contentType = contentType,
                )
            } finally {
                conn.disconnect()
            }
        }
        return HttpResponse(code = 310, body = "", finalUrl = current, contentType = "")
    }

    fun resolveUrl(baseUrl: String, ref: String): String {
        val safeRef = ref.trim().replace(" ", "%20")
        return runCatching {
            URI(baseUrl).resolve(safeRef).toString()
        }.getOrElse { safeRef }
    }

    fun extractQueryParam(rawQuery: String?, key: String): String {
        if (rawQuery.isNullOrBlank()) return ""
        for (part in rawQuery.split('&')) {
            val eq = part.indexOf('=')
            val k = if (eq >= 0) part.substring(0, eq) else part
            if (k == key && eq >= 0) {
                return runCatching { URLDecoder.decode(part.substring(eq + 1), "UTF-8").trim() }
                    .getOrDefault("")
            }
        }
        return ""
    }

    fun classifyNetworkError(e: Exception): String = when (e) {
        is java.net.UnknownHostException -> "Offline / DNS unavailable"
        is java.net.SocketTimeoutException -> "Connection timed out"
        is javax.net.ssl.SSLException -> "TLS/SSL handshake failed"
        else -> e.message?.take(80) ?: "Network error"
    }

    fun hasAudioExtension(urlOrName: String): Boolean {
        val clean = urlOrName.substringBefore('?').substringBefore('#').lowercase()
        val ext = clean.substringAfterLast('.', "")
        return ext in AUDIO_EXTENSIONS
    }

    fun humanizeFilename(name: String): String {
        val decoded = runCatching {
            URLDecoder.decode(name.replace("+", "%2B"), "UTF-8")
        }.getOrElse { name }
        val base = decoded.substringBefore('?').substringBeforeLast('.')
            .replace('_', ' ')
            .replace(Regex("[\\u200E\\u200F\\uFEFF]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
        return base.ifBlank { name.ifBlank { "Audio" } }
    }

    fun parseDurationMs(raw: String?): Long {
        val s = raw?.trim().orEmpty()
        if (s.isEmpty()) return 0L
        s.toDoubleOrNull()?.let { return (it * 1000.0).toLong().coerceAtLeast(0L) }
        val parts = s.split(':').mapNotNull { it.trim().toLongOrNull() }
        return when (parts.size) {
            2 -> ((parts[0] * 60L) + parts[1]) * 1000L
            3 -> ((parts[0] * 3600L) + (parts[1] * 60L) + parts[2]) * 1000L
            else -> {
                val h = Regex("(\\d+)H", RegexOption.IGNORE_CASE).find(s)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
                val m = Regex("(\\d+)M", RegexOption.IGNORE_CASE).find(s)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
                val sec = Regex("(\\d+)S", RegexOption.IGNORE_CASE).find(s)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
                ((h * 3600L) + (m * 60L) + sec) * 1000L
            }
        }
    }

    fun parseDateEpochSec(raw: String?): Long {
        val s = raw?.trim().orEmpty()
        if (s.isEmpty()) return 0L
        runCatching { return OffsetDateTime.parse(s).toEpochSecond().coerceAtLeast(0L) }
        runCatching { return Instant.parse(s).epochSecond.coerceAtLeast(0L) }
        runCatching { return ZonedDateTime.parse(s, DateTimeFormatter.RFC_1123_DATE_TIME).toEpochSecond().coerceAtLeast(0L) }
        val formats = arrayOf(
            "EEE, dd MMM yyyy HH:mm:ss Z",
            "EEE, d MMM yyyy HH:mm:ss Z",
            "EEE, dd MMM yyyy HH:mm:ss z",
            "EEE, d MMM yyyy HH:mm:ss z",
            "dd MMM yyyy HH:mm:ss Z",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
            "yyyy-MM-dd",
            "MMM d, yyyy",
            "MMM dd, yyyy",
            "MMMM d, yyyy",
            "MMMM dd, yyyy",
            "d MMM yyyy",
            "dd MMM yyyy",
        )
        for (fmt in formats) {
            runCatching {
                val sdf = SimpleDateFormat(fmt, Locale.ENGLISH).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }
                val d = sdf.parse(s)
                if (d != null) return (d.time / 1000L).coerceAtLeast(0L)
            }
        }
        return 0L
    }

    fun cleanText(raw: String): String {
        var s = raw.trim()
        if (s.startsWith("<![CDATA[") && s.endsWith("]]>")) {
            s = s.removePrefix("<![CDATA[").removeSuffix("]]>")
        } else {
            s = s.replace("<![CDATA[", "").replace("]]>", "")
        }
        if ("&lt;" in s && "&gt;" in s) {
            s = decodeEntities(s)
        }
        s = s.replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
        s = s.replace(Regex("</?[a-zA-Z][^>]*>"), " ")
        s = decodeEntities(s)
        s = s.replace(Regex("[\u200E\u200F\u202A-\u202E\u2066-\u2069\uFEFF]"), "")
        return s.replace(Regex("[ \\t\\x0B\\f\\r]+"), " ").replace(Regex("\n+"), "\n").trim()
    }

    fun decodeEntities(input: String): String {
        var s = input
        if ("&amp;" in s) {
            s = s.replace("&amp;", "&")
        }
        s = s.replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&#39;", "'")
            .replace("&nbsp;", " ")
            .replace("&ndash;", "–")
            .replace("&mdash;", "—")
            .replace("&rsquo;", "’")
            .replace("&lsquo;", "‘")
            .replace("&rdquo;", "”")
            .replace("&ldquo;", "“")
            .replace("&hellip;", "…")
            .replace("&laquo;", "«")
            .replace("&raquo;", "»")
            .replace("&bull;", "•")
            .replace("&middot;", "·")
            .replace("&copy;", "©")
            .replace("&reg;", "®")
            .replace("&trade;", "™")
            .replace("&zwnj;", "\u200C")
            .replace("&zwj;", "\u200D")
            .replace("&lrm;", "")
            .replace("&rlm;", "")
        val decRx = Regex("&#(\\d+);")
        s = decRx.replace(s) { m ->
            val cp = m.groupValues[1].toIntOrNull()
            if (cp != null && cp in 32..0x10FFFF) String(Character.toChars(cp)) else ""
        }
        val hexRx = Regex("&#[xX]([0-9a-fA-F]+);")
        s = hexRx.replace(s) { m ->
            val cp = m.groupValues[1].toIntOrNull(16)
            if (cp != null && cp in 32..0x10FFFF) String(Character.toChars(cp)) else ""
        }
        return s.replace("&amp;", "&")
    }

    fun extractTagText(xml: String, tagName: String): String? {
        val escaped = Regex.escape(tagName)
        val rx = Regex(
            "<$escaped(?:\\s+[^>]*(?<!/))?>(.*?)</$escaped>",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
        )
        return rx.find(xml)?.groupValues?.getOrNull(1)
    }

    fun extractAuthorName(xml: String): String? {
        val raw = extractTagText(xml, "author") ?: return null
        return extractTagText(raw, "name") ?: raw
    }

    fun extractAttr(xml: String, tagName: String, attrName: String): String? {
        val escaped = Regex.escape(tagName)
        val rx = Regex("<$escaped\\b([^>]+)>", RegexOption.IGNORE_CASE)
        val attrs = rx.find(xml)?.groupValues?.getOrNull(1) ?: return null
        return attrVal(attrs, attrName)?.let(::decodeEntities)
    }

    fun extractNestedImageUrl(xml: String): String? {
        val imgBlock = extractTagText(xml, "image") ?: return null
        return extractTagText(imgBlock, "url")?.let(::cleanText)
    }

    fun attrVal(attrs: String, name: String): String? {
        val rx = Regex("""\b${Regex.escape(name)}\s*=\s*(?:"([^"]*)"|'([^']*)')""", RegexOption.IGNORE_CASE)
        val m = rx.find(attrs) ?: return null
        return (m.groupValues[1].ifEmpty { m.groupValues[2] }).trim().takeIf { it.isNotEmpty() }
    }

    fun extractMetaContent(html: String, prop: String): String? {
        val rx = Regex(
            """<meta\b[^>]+(?:property|name)=["']${Regex.escape(prop)}["'][^>]*content=["']([^"']*)["']""",
            RegexOption.IGNORE_CASE,
        )
        return rx.find(html)?.groupValues?.getOrNull(1)?.let(::cleanText)?.takeIf { it.isNotBlank() }
    }

    fun extractClassText(html: String, cls: String): String? {
        val rx = Regex(
            """<(div|span|time|a)\b[^>]*class=["'][^"']*${Regex.escape(cls)}[^"']*["'][^>]*>(.*?)</\1>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
        )
        return rx.find(html)?.groupValues?.getOrNull(2)?.let(::cleanText)?.takeIf { it.isNotBlank() }
    }

    fun extractImgSrc(html: String): String? {
        val rx = Regex("""<img\b[^>]*\bsrc=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        return rx.find(html)?.groupValues?.getOrNull(1)?.let(::decodeEntities)?.takeIf { it.isNotBlank() }
    }

    fun extractClassImageSrc(html: String, cls: String): String? {
        val rx = Regex(
            """class=["'][^"']*${Regex.escape(cls)}[^"']*["'][^>]*>.*?<img\b[^>]*src=["']([^"']+)["']""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
        )
        return rx.find(html)?.groupValues?.getOrNull(1)?.let(::decodeEntities)?.takeIf { it.isNotBlank() }
    }
}

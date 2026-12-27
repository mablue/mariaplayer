package ir.mariaplayer.feeds

import java.net.URI

/**
 * Independent Telegram public channel/group web preview provider (`https://t.me/s/<channel>`).
 * Supports single-shot page + up to 2 paginated `?before=` pages without retry loops.
 */
object TelegramFeedProvider : FeedSourceProvider {

    override val sourceType: FeedSourceType = FeedSourceType.TELEGRAM_CHANNEL

    override fun matchesInput(rawInput: String): Boolean {
        val low = rawInput.trim().lowercase()
        return (low.startsWith("@") && !low.contains(" ")) ||
            "t.me/" in low ||
            "telegram.me/" in low ||
            "telegram.dog/" in low
    }

    override fun normalizeUrl(rawUrl: String): String {
        val t = rawUrl.trim()
        if (t.startsWith("@")) {
            val handle = t.removePrefix("@").substringBefore('/').substringBefore('?').trim()
            return "https://t.me/s/$handle"
        }
        val withScheme = FeedHttpClient.normalizeHttpUrl(t)
        val uri = runCatching { URI(withScheme) }.getOrNull() ?: return withScheme
        val host = uri.host?.lowercase().orEmpty()
        if (host.endsWith("t.me") || host.endsWith("telegram.me") || host.endsWith("telegram.dog")) {
            val segs = uri.path.orEmpty().split('/').filter { it.isNotBlank() }
            if (segs.isEmpty()) return withScheme
            return when {
                segs[0].equals("s", ignoreCase = true) && segs.size >= 2 ->
                    "https://t.me/s/${segs[1]}"
                segs[0].startsWith("+") || segs[0].equals("joinchat", ignoreCase = true) ->
                    "https://t.me/${segs.joinToString("/")}"
                else -> "https://t.me/s/${segs[0]}"
            }
        }
        return withScheme
    }

    override fun fetch(feedId: String, normalizedUrl: String, fallbackAlbum: String): FeedFetchResult {
        val resp = FeedHttpClient.safeHttpGet(normalizedUrl)
        if (resp.code !in 200..299) {
            return FeedFetchResult(emptyList(), error = "Telegram HTTP ${resp.code}")
        }
        val finalPath = runCatching { URI(resp.finalUrl).path.orEmpty() }.getOrDefault("")
        if ("/s/" !in finalPath && "tgme_widget_message_wrap" !in resp.body) {
            val handle = normalizedUrl.substringAfterLast('/').substringBefore('?').ifBlank { "channel" }
            return FeedFetchResult(
                episodes = emptyList(),
                error = "Telegram group or private channel (@$handle) has no public t.me/s/ web preview",
            )
        }
        val first = parseTelegramPublicHtml(feedId, resp.body, resp.finalUrl)
        if (first.episodes.size >= 15) return first

        val allEpisodes = ArrayList(first.episodes)
        val seenUrls = first.episodes.mapTo(HashSet()) { it.audioUrl }
        var curBody = resp.body
        var hasAudioDocuments = "tgme_widget_message_document_icon" in curBody && "audio" in curBody
        val basePreviewUrl = resp.finalUrl.substringBefore('?')
        val postIdRx = Regex("""data-post=["'][^/"']+/(\d+)["']""")
        for (page in 0 until 2) {
            val minId = postIdRx.findAll(curBody)
                .mapNotNull { it.groupValues[1].toLongOrNull() }
                .minOrNull() ?: break
            if (minId <= 1L) break
            val nextResp = FeedHttpClient.safeHttpGet("$basePreviewUrl?before=$minId")
            if (nextResp.code !in 200..299 || "tgme_widget_message_wrap" !in nextResp.body) break
            if ("tgme_widget_message_document_icon" in nextResp.body && "audio" in nextResp.body) {
                hasAudioDocuments = true
            }
            val nextParsed = parseTelegramPublicHtml(feedId, nextResp.body, nextResp.finalUrl)
            for (ep in nextParsed.episodes) {
                if (seenUrls.add(ep.audioUrl)) {
                    allEpisodes += ep
                }
            }
            if (allEpisodes.size >= 25) break
            curBody = nextResp.body
        }

        val sorted = allEpisodes
            .sortedWith(compareByDescending<FeedEpisode> { it.pubDateSec })
            .take(FeedHttpClient.MAX_EPISODES_PER_FEED)
        return first.copy(
            episodes = sorted,
            error = when {
                sorted.isNotEmpty() -> null
                hasAudioDocuments ->
                    "Channel posts Telegram audio attachments omitted from t.me/s/ web preview; add its RSS/web URL if available"
                else -> first.error
            },
        )
    }

    fun parseTelegramPublicHtml(feedId: String, html: String, channelUrl: String): FeedFetchResult {
        if (html.isBlank()) return FeedFetchResult(emptyList(), error = "Empty Telegram response")

        val titleMeta = FeedHttpClient.extractMetaContent(html, "og:title")
            ?: FeedHttpClient.extractClassText(html, "tgme_channel_info_header_title")
            ?: channelUrl.substringAfterLast('/')
        val descMeta = FeedHttpClient.extractMetaContent(html, "og:description")
        val artMeta = FeedHttpClient.extractClassImageSrc(html, "tgme_page_photo_image")
            ?: FeedHttpClient.extractMetaContent(html, "og:image")
                ?.takeIf { !it.contains("telegram.org/img/t_logo", true) }

        val msgSplit = html.split("tgme_widget_message_wrap")
        val episodes = ArrayList<FeedEpisode>()
        val seenUrls = HashSet<String>()

        val audioSrcRx = Regex(
            """<(?:audio|source)\b[^>]*\bsrc=["']([^"']+)["']""",
            RegexOption.IGNORE_CASE,
        )
        val audioHrefRx = Regex(
            """href=["'](https?://[^"']+\.(?:mp3|m4a|m4b|aac|ogg|oga|opus|flac|wav)(?:\?[^"']*)?)["']""",
            RegexOption.IGNORE_CASE,
        )
        val timeRx = Regex("""<time\b[^>]*datetime=["']([^"']+)["']""", RegexOption.IGNORE_CASE)

        for (i in (msgSplit.size - 1) downTo 1) {
            if (episodes.size >= FeedHttpClient.MAX_EPISODES_PER_FEED) break
            val block = msgSplit[i]
            val widgetTitle = FeedHttpClient.extractClassText(block, "tgme_widget_message_audio_title")?.let(FeedHttpClient::cleanText)
            val widgetPerformer = FeedHttpClient.extractClassText(block, "tgme_widget_message_audio_performer")?.let(FeedHttpClient::cleanText)
            val widgetDur = (FeedHttpClient.extractClassText(block, "tgme_widget_message_audio_duration")
                ?: FeedHttpClient.extractClassText(block, "tgme_widget_message_voice_duration"))
                ?.let(FeedHttpClient::parseDurationMs) ?: 0L
            val captionText = FeedHttpClient.extractClassText(block, "tgme_widget_message_text")?.let(FeedHttpClient::cleanText)
            val pubSec = timeRx.find(block)?.groupValues?.getOrNull(1)?.let(FeedHttpClient::parseDateEpochSec) ?: 0L

            val candidateUrls = LinkedHashSet<String>()
            for (m in audioSrcRx.findAll(block)) {
                val u = FeedHttpClient.decodeEntities(m.groupValues[1]).trim()
                if (u.startsWith("http", true)) candidateUrls += u
            }
            for (m in audioHrefRx.findAll(block)) {
                val u = FeedHttpClient.decodeEntities(m.groupValues[1]).trim()
                if (u.startsWith("http", true)) candidateUrls += u
            }

            val cleanCaptionFirstLine = captionText?.lineSequence()
                ?.map { it.trimStart('.', '•', '·', '-', '–', ':', ' ') }
                ?.firstOrNull { it.isNotBlank() && !it.startsWith("@") && !it.startsWith("#") }
                ?.take(110)

            val multi = candidateUrls.size > 1
            for ((partIdx, audioUrl) in candidateUrls.withIndex()) {
                if (episodes.size >= FeedHttpClient.MAX_EPISODES_PER_FEED) break
                if (!seenUrls.add(audioUrl)) continue
                val baseTitle = widgetTitle?.takeIf { it.isNotBlank() }
                    ?: cleanCaptionFirstLine
                    ?: FeedHttpClient.humanizeFilename(FeedEpisode.extractFilename(audioUrl))
                val bestTitle = if (multi) "$baseTitle (${partIdx + 1})" else baseTitle
                episodes += FeedEpisode(
                    id = stableFeedTrackId(audioUrl),
                    feedId = feedId,
                    title = bestTitle,
                    artist = widgetPerformer ?: titleMeta,
                    album = titleMeta,
                    audioUrl = audioUrl,
                    durationMs = widgetDur,
                    pubDateSec = pubSec,
                    mimeType = FeedEpisode.guessMimeFromUrl(audioUrl),
                    artworkUrl = artMeta,
                )
            }
        }

        return FeedFetchResult(
            episodes = episodes,
            title = titleMeta,
            description = descMeta,
            artworkUrl = artMeta,
            error = if (episodes.isEmpty()) {
                "No direct audio/voice posts exposed in Telegram web preview"
            } else null,
        )
    }
}

package ir.mariaplayer.feeds

/**
 * Independent RSS 2.0 / Atom XML podcast feed provider (with HTML <link rel="alternate"> RSS discovery).
 */
object RssFeedProvider : FeedSourceProvider {

    override val sourceType: FeedSourceType = FeedSourceType.PODCAST_RSS

    override fun matchesInput(rawInput: String): Boolean = true

    override fun fetch(feedId: String, normalizedUrl: String, fallbackAlbum: String): FeedFetchResult {
        val resp = FeedHttpClient.safeHttpGet(normalizedUrl)
        if (resp.code !in 200..299) {
            return FeedFetchResult(emptyList(), error = "HTTP ${resp.code}")
        }
        val trimmed = resp.body.trimStart()
        if (trimmed.contains("<rss", ignoreCase = true) ||
            trimmed.contains("<feed", ignoreCase = true) ||
            trimmed.contains("<channel", ignoreCase = true)
        ) {
            return parseRssOrAtom(feedId, resp.body)
        }
        val altRss = discoverRssLinkInHtml(resp.body, resp.finalUrl)
        val rssParsed = if (altRss != null && altRss != resp.finalUrl) {
            val r2 = FeedHttpClient.safeHttpGet(altRss)
            if (r2.code in 200..299) parseRssOrAtom(feedId, r2.body) else null
        } else null
        return if (rssParsed != null && rssParsed.episodes.isNotEmpty()) {
            rssParsed
        } else {
            WebAudioFeedProvider.parseWebAudioOrM3u(feedId, resp.body, resp.finalUrl, fallbackAlbum)
        }
    }

    fun parseRssOrAtom(feedId: String, xml: String): FeedFetchResult {
        if (xml.isBlank()) return FeedFetchResult(emptyList(), error = "Empty feed")
        val cleanXml = xml.removePrefix("\uFEFF")

        val isAtom = cleanXml.contains("<feed", ignoreCase = true) && !cleanXml.contains("<channel", ignoreCase = true)
        val itemTag = if (isAtom) "entry" else "item"

        val firstItemIdx = cleanXml.indexOf("<$itemTag", ignoreCase = true)
        val header = if (firstItemIdx > 0) cleanXml.substring(0, firstItemIdx) else cleanXml

        val feedTitle = (FeedHttpClient.extractTagText(header, "title")
            ?: FeedHttpClient.extractTagText(header, "itunes:title"))?.let(FeedHttpClient::cleanText)
        val feedDesc = (FeedHttpClient.extractTagText(header, "itunes:summary")
            ?: FeedHttpClient.extractTagText(header, "description")
            ?: FeedHttpClient.extractTagText(header, "subtitle"))?.let(FeedHttpClient::cleanText)
        val feedAuthor = (FeedHttpClient.extractTagText(header, "itunes:author")
            ?: FeedHttpClient.extractAuthorName(header))?.let(FeedHttpClient::cleanText)
        val feedArt = FeedHttpClient.extractAttr(header, "itunes:image", "href")
            ?: FeedHttpClient.extractNestedImageUrl(header)

        val itemBlockRegex = Regex(
            "<$itemTag(?:\\s+[^>]*(?<!/))?>(.*?)</$itemTag>",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
        )

        val episodes = ArrayList<FeedEpisode>()
        val seen = HashSet<String>()
        for (match in itemBlockRegex.findAll(cleanXml)) {
            if (episodes.size >= FeedHttpClient.MAX_EPISODES_PER_FEED) break
            val block = match.groupValues[1]

            val audioPair = extractEnclosureAudio(block) ?: continue
            val audioUrl = audioPair.first.trim()
            if (audioUrl.isBlank() || !seen.add(audioUrl)) continue

            val title = (FeedHttpClient.extractTagText(block, "title")?.let(FeedHttpClient::cleanText)?.takeIf { it.isNotBlank() }
                ?: FeedHttpClient.extractTagText(block, "itunes:title")?.let(FeedHttpClient::cleanText)?.takeIf { it.isNotBlank() }
                ?: FeedHttpClient.humanizeFilename(FeedEpisode.extractFilename(audioUrl)))
            val author = (FeedHttpClient.extractTagText(block, "itunes:author")
                ?: FeedHttpClient.extractTagText(block, "dc:creator")
                ?: FeedHttpClient.extractAuthorName(block))?.let(FeedHttpClient::cleanText)?.takeIf { it.isNotBlank() }
                ?: feedAuthor
            val durationMs = FeedHttpClient.parseDurationMs(
                FeedHttpClient.extractTagText(block, "itunes:duration")
                    ?: FeedHttpClient.extractAttr(block, "media:content", "duration")
            )
            val pubDateSec = FeedHttpClient.parseDateEpochSec(
                FeedHttpClient.extractTagText(block, "pubDate")
                    ?: FeedHttpClient.extractTagText(block, "published")
                    ?: FeedHttpClient.extractTagText(block, "updated")
                    ?: FeedHttpClient.extractTagText(block, "dc:date")
            )
            val epArt = FeedHttpClient.extractAttr(block, "itunes:image", "href")
                ?: FeedHttpClient.extractAttr(block, "media:thumbnail", "url")
                ?: feedArt
            val sizeBytes = audioPair.second
            val mime = audioPair.third.ifBlank { FeedEpisode.guessMimeFromUrl(audioUrl) }

            episodes += FeedEpisode(
                id = stableFeedTrackId(audioUrl),
                feedId = feedId,
                title = title,
                artist = author,
                album = feedTitle,
                audioUrl = audioUrl,
                durationMs = durationMs,
                pubDateSec = pubDateSec,
                sizeBytes = sizeBytes,
                mimeType = mime,
                artworkUrl = epArt,
            )
        }
        return FeedFetchResult(
            episodes = episodes,
            title = feedTitle,
            description = feedDesc,
            artworkUrl = feedArt,
            error = if (episodes.isEmpty()) "No playable audio enclosures found" else null,
        )
    }

    private fun discoverRssLinkInHtml(html: String, baseUrl: String): String? {
        val linkRx = Regex("""<link\b[^>]+>""", RegexOption.IGNORE_CASE)
        for (m in linkRx.findAll(html)) {
            val tag = m.value
            if ("application/rss+xml" in tag.lowercase() || "application/atom+xml" in tag.lowercase()) {
                val href = Regex("""href=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                    .find(tag)?.groupValues?.getOrNull(1)
                if (!href.isNullOrBlank()) return FeedHttpClient.resolveUrl(baseUrl, FeedHttpClient.decodeEntities(href))
            }
        }
        return null
    }

    private fun extractEnclosureAudio(block: String): Triple<String, Long, String>? {
        val encRx = Regex("""<(?:enclosure|media:content)\b([^>]+)>""", RegexOption.IGNORE_CASE)
        for (m in encRx.findAll(block)) {
            val attrs = m.groupValues[1]
            val url = FeedHttpClient.attrVal(attrs, "url") ?: continue
            val type = FeedHttpClient.attrVal(attrs, "type").orEmpty()
            val len = (FeedHttpClient.attrVal(attrs, "length") ?: FeedHttpClient.attrVal(attrs, "fileSize"))
                ?.toLongOrNull() ?: 0L
            if (type.isBlank() || type.startsWith("audio/", true) ||
                type.contains("mpeg", true) || type.contains("ogg", true) ||
                FeedHttpClient.hasAudioExtension(url)
            ) {
                return Triple(FeedHttpClient.decodeEntities(url), len, type)
            }
        }
        val atomLinkRx = Regex("""<link\b([^>]+)>""", RegexOption.IGNORE_CASE)
        for (m in atomLinkRx.findAll(block)) {
            val attrs = m.groupValues[1]
            val rel = FeedHttpClient.attrVal(attrs, "rel").orEmpty()
            val href = FeedHttpClient.attrVal(attrs, "href") ?: continue
            val type = FeedHttpClient.attrVal(attrs, "type").orEmpty()
            val len = FeedHttpClient.attrVal(attrs, "length")?.toLongOrNull() ?: 0L
            if (rel.equals("enclosure", true) || type.startsWith("audio/", true) ||
                FeedHttpClient.hasAudioExtension(href)
            ) {
                return Triple(FeedHttpClient.decodeEntities(href), len, type)
            }
        }
        return null
    }
}

package ir.mariaplayer.feeds

/**
 * Independent Web Audio / M3U / Archive.org / HearThis / Audius feed provider.
 */
object WebAudioFeedProvider : FeedSourceProvider {

    override val sourceType: FeedSourceType = FeedSourceType.WEB_AUDIO

    override fun matchesInput(rawInput: String): Boolean {
        val low = rawInput.trim().lowercase()
        return low.endsWith(".m3u") ||
            low.endsWith(".m3u8") ||
            FeedHttpClient.hasAudioExtension(low) ||
            "mymp3.ir" in low ||
            "archive.org/" in low ||
            "hearthis.at/" in low ||
            "hearthis.app/" in low ||
            "audius.co" in low
    }

    override fun fetch(feedId: String, normalizedUrl: String, fallbackAlbum: String): FeedFetchResult {
        val lowUrl = normalizedUrl.lowercase()
        return when {
            "archive.org/details/" in lowUrl ->
                ExternalAudioSources.fetchArchiveOrgItem(feedId, normalizedUrl, fallbackAlbum)
            "hearthis.at/" in lowUrl && "/listen/" !in lowUrl ->
                ExternalAudioSources.fetchHearThisArtist(feedId, normalizedUrl, fallbackAlbum)
            FeedHttpClient.hasAudioExtension(normalizedUrl) ||
                (("hearthis.at/" in lowUrl || "hearthis.app/" in lowUrl) && "/listen/" in lowUrl) ||
                ("audius.co/" in lowUrl && "/stream" in lowUrl) -> {
                val ep = FeedEpisode(
                    id = stableFeedTrackId(normalizedUrl),
                    feedId = feedId,
                    title = fallbackAlbum.ifBlank {
                        FeedHttpClient.humanizeFilename(FeedEpisode.extractFilename(normalizedUrl))
                    },
                    album = fallbackAlbum.ifBlank { null },
                    audioUrl = normalizedUrl,
                    mimeType = FeedEpisode.guessMimeFromUrl(normalizedUrl),
                )
                FeedFetchResult(listOf(ep))
            }
            else -> {
                val resp = FeedHttpClient.safeHttpGet(normalizedUrl)
                val ctLow = resp.contentType.lowercase()
                when {
                    resp.code !in 200..299 -> FeedFetchResult(emptyList(), error = "HTTP ${resp.code}")
                    ctLow.startsWith("audio/") || ctLow.startsWith("application/ogg") ||
                        ctLow == "application/octet-stream" -> {
                        val ep = FeedEpisode(
                            id = stableFeedTrackId(normalizedUrl),
                            feedId = feedId,
                            title = fallbackAlbum.ifBlank {
                                FeedHttpClient.humanizeFilename(FeedEpisode.extractFilename(normalizedUrl))
                            },
                            album = fallbackAlbum.ifBlank { null },
                            audioUrl = normalizedUrl,
                            mimeType = ctLow.substringBefore(';').ifBlank { "audio/mpeg" },
                        )
                        FeedFetchResult(listOf(ep))
                    }
                    else -> parseWebAudioOrM3u(feedId, resp.body, resp.finalUrl, fallbackAlbum)
                }
            }
        }
    }

    fun parseWebAudioOrM3u(
        feedId: String,
        body: String,
        baseUrl: String,
        albumLabel: String,
    ): FeedFetchResult {
        val episodes = ArrayList<FeedEpisode>()
        val seen = HashSet<String>()

        if (body.contains("#EXTM3U", ignoreCase = true) || body.contains("#EXTINF:", ignoreCase = true)) {
            var pendingTitle: String? = null
            var pendingDurMs = 0L
            for (rawLine in body.lineSequence()) {
                val line = rawLine.trim()
                if (line.isEmpty()) continue
                if (line.startsWith("#EXTINF:", ignoreCase = true)) {
                    val after = line.substringAfter(':')
                    val secs = after.substringBefore(',').trim().toDoubleOrNull() ?: 0.0
                    pendingDurMs = if (secs > 0) (secs * 1000.0).toLong() else 0L
                    pendingTitle = after.substringAfter(',', "").trim().takeIf { it.isNotEmpty() }
                } else if (!line.startsWith("#")) {
                    val resolved = FeedHttpClient.resolveUrl(baseUrl, line)
                    if (seen.add(resolved)) {
                        episodes += FeedEpisode(
                            id = stableFeedTrackId(resolved),
                            feedId = feedId,
                            title = pendingTitle ?: FeedHttpClient.humanizeFilename(FeedEpisode.extractFilename(resolved)),
                            album = albumLabel.ifBlank { null },
                            audioUrl = resolved,
                            durationMs = pendingDurMs,
                            mimeType = FeedEpisode.guessMimeFromUrl(resolved),
                        )
                    }
                    pendingTitle = null
                    pendingDurMs = 0L
                }
            }
            return FeedFetchResult(episodes, albumLabel.ifBlank { null })
        }

        val effectiveAlbum = albumLabel.ifBlank {
            FeedHttpClient.extractMetaContent(body, "og:title")
                ?: FeedHttpClient.extractTagText(body, "title")?.let(FeedHttpClient::cleanText)?.takeIf { it.isNotBlank() }
                ?: ""
        }.ifBlank { null }

        val articleRx = Regex(
            """<article\b([^>]*)>(.*?)</article>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
        )
        val timeDatetimeRx = Regex("""<time\b[^>]*datetime=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        val htmlAudioSrcRx = Regex("""<(?:audio|source)\b([^>]+)>""", RegexOption.IGNORE_CASE)
        for (m in articleRx.findAll(body)) {
            if (episodes.size >= FeedHttpClient.MAX_EPISODES_PER_FEED) break
            val attrs = m.groupValues[1]
            val inner = m.groupValues[2]
            val rawAudio = (FeedHttpClient.attrVal(attrs, "data-audio")
                ?: FeedHttpClient.attrVal(attrs, "data-mp3")
                ?: FeedHttpClient.attrVal(attrs, "data-url")
                ?: FeedHttpClient.attrVal(attrs, "data-src"))?.let(FeedHttpClient::decodeEntities)
                ?: htmlAudioSrcRx.findAll(inner)
                    .mapNotNull { FeedHttpClient.attrVal(it.groupValues[1], "src")?.let(FeedHttpClient::decodeEntities) }
                    .firstOrNull { FeedHttpClient.hasAudioExtension(it) }
                ?: Regex("""href=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                    .findAll(inner)
                    .map { FeedHttpClient.decodeEntities(it.groupValues[1]).trim() }
                    .firstOrNull { FeedHttpClient.hasAudioExtension(it) }
                ?: continue
            if (!FeedHttpClient.hasAudioExtension(rawAudio)) continue
            val resolvedAudio = FeedHttpClient.resolveUrl(baseUrl, rawAudio)
            if (!seen.add(resolvedAudio)) continue

            val title = FeedHttpClient.attrVal(attrs, "data-title")?.let(FeedHttpClient::cleanText)?.takeIf { it.isNotBlank() }
                ?: FeedHttpClient.extractClassText(inner, "track-title")?.let(FeedHttpClient::cleanText)?.takeIf { it.isNotBlank() }
                ?: FeedHttpClient.humanizeFilename(FeedEpisode.extractFilename(resolvedAudio))
            val artist = FeedHttpClient.attrVal(attrs, "data-artist")?.let(FeedHttpClient::cleanText)?.takeIf { it.isNotBlank() }
                ?: FeedHttpClient.extractClassText(inner, "track-artists")?.let(FeedHttpClient::cleanText)?.takeIf { it.isNotBlank() }
                ?: FeedHttpClient.extractClassText(inner, "track-artist-link")?.let(FeedHttpClient::cleanText)?.takeIf { it.isNotBlank() }
            val rawCover = (FeedHttpClient.attrVal(attrs, "data-cover")
                ?: FeedHttpClient.attrVal(attrs, "data-image")
                ?: FeedHttpClient.extractImgSrc(inner))?.let(FeedHttpClient::decodeEntities)
            val artwork = rawCover?.takeIf { it.isNotBlank() }?.let { FeedHttpClient.resolveUrl(baseUrl, it) }
            val pubSec = timeDatetimeRx.find(inner)?.groupValues?.getOrNull(1)?.let(FeedHttpClient::parseDateEpochSec)
                ?: FeedHttpClient.extractClassText(inner, "track-date")?.let(FeedHttpClient::parseDateEpochSec)
                ?: 0L

            episodes += FeedEpisode(
                id = stableFeedTrackId(resolvedAudio),
                feedId = feedId,
                title = title,
                artist = artist,
                album = effectiveAlbum,
                audioUrl = resolvedAudio,
                pubDateSec = pubSec,
                mimeType = FeedEpisode.guessMimeFromUrl(resolvedAudio),
                artworkUrl = artwork,
            )
        }

        val inlinePlayerRx = Regex("""<(?:button|div|li|span|a)\b([^>]*)>""", RegexOption.IGNORE_CASE)
        for (m in inlinePlayerRx.findAll(body)) {
            if (episodes.size >= FeedHttpClient.MAX_EPISODES_PER_FEED) break
            val attrs = m.groupValues[1]
            val rawAudio = (FeedHttpClient.attrVal(attrs, "data-audio")
                ?: FeedHttpClient.attrVal(attrs, "data-mp3")
                ?: FeedHttpClient.attrVal(attrs, "data-src"))?.let(FeedHttpClient::decodeEntities) ?: continue
            if (!FeedHttpClient.hasAudioExtension(rawAudio)) continue
            val resolvedAudio = FeedHttpClient.resolveUrl(baseUrl, rawAudio)
            if (!seen.add(resolvedAudio)) continue

            val title = FeedHttpClient.attrVal(attrs, "data-title")?.let(FeedHttpClient::cleanText)?.takeIf { it.isNotBlank() }
                ?: FeedHttpClient.humanizeFilename(FeedEpisode.extractFilename(resolvedAudio))
            val artist = FeedHttpClient.attrVal(attrs, "data-artist")?.let(FeedHttpClient::cleanText)?.takeIf { it.isNotBlank() }
            val artwork = (FeedHttpClient.attrVal(attrs, "data-cover") ?: FeedHttpClient.attrVal(attrs, "data-image"))
                ?.let(FeedHttpClient::decodeEntities)?.takeIf { it.isNotBlank() }
                ?.let { FeedHttpClient.resolveUrl(baseUrl, it) }

            episodes += FeedEpisode(
                id = stableFeedTrackId(resolvedAudio),
                feedId = feedId,
                title = title,
                artist = artist,
                album = effectiveAlbum,
                audioUrl = resolvedAudio,
                mimeType = FeedEpisode.guessMimeFromUrl(resolvedAudio),
                artworkUrl = artwork,
            )
        }

        if (episodes.isEmpty()) {
            val jsonObjRx = Regex(
                """\{[^{}]*"(?:title|name)"\s*:\s*"([^"]+)"[^{}]*"(?:file|url|src|audio|audioUrl)"\s*:\s*"([^"]+)"[^{}]*\}|\{[^{}]*"(?:file|url|src|audio|audioUrl)"\s*:\s*"([^"]+)"[^{}]*"(?:title|name)"\s*:\s*"([^"]+)"[^{}]*\}""",
                RegexOption.IGNORE_CASE,
            )
            for (m in jsonObjRx.findAll(body)) {
                val rawTitle = (m.groupValues[1].ifEmpty { m.groupValues[4] }).trim()
                val rawFile = (m.groupValues[2].ifEmpty { m.groupValues[3] }).replace("\\/", "/").trim()
                if (!FeedHttpClient.hasAudioExtension(rawFile)) continue
                val resolved = FeedHttpClient.resolveUrl(baseUrl, rawFile)
                if (seen.add(resolved)) {
                    episodes += FeedEpisode(
                        id = stableFeedTrackId(resolved),
                        feedId = feedId,
                        title = FeedHttpClient.cleanText(rawTitle).ifBlank {
                            FeedHttpClient.humanizeFilename(FeedEpisode.extractFilename(resolved))
                        },
                        album = effectiveAlbum,
                        audioUrl = resolved,
                        mimeType = FeedEpisode.guessMimeFromUrl(resolved),
                    )
                }
            }
        }

        for (m in htmlAudioSrcRx.findAll(body)) {
            if (episodes.size >= FeedHttpClient.MAX_EPISODES_PER_FEED) break
            val src = FeedHttpClient.attrVal(m.groupValues[1], "src")?.let(FeedHttpClient::decodeEntities) ?: continue
            if (!FeedHttpClient.hasAudioExtension(src)) continue
            val resolved = FeedHttpClient.resolveUrl(baseUrl, src)
            if (seen.add(resolved)) {
                episodes += FeedEpisode(
                    id = stableFeedTrackId(resolved),
                    feedId = feedId,
                    title = FeedHttpClient.humanizeFilename(FeedEpisode.extractFilename(resolved)),
                    album = effectiveAlbum,
                    audioUrl = resolved,
                    mimeType = FeedEpisode.guessMimeFromUrl(resolved),
                )
            }
        }

        val hrefRx = Regex("""href=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        for (m in hrefRx.findAll(body)) {
            if (episodes.size >= FeedHttpClient.MAX_EPISODES_PER_FEED) break
            val rawHref = FeedHttpClient.decodeEntities(m.groupValues[1]).trim()
            if (FeedHttpClient.hasAudioExtension(rawHref)) {
                val resolved = FeedHttpClient.resolveUrl(baseUrl, rawHref)
                if (seen.add(resolved)) {
                    episodes += FeedEpisode(
                        id = stableFeedTrackId(resolved),
                        feedId = feedId,
                        title = FeedHttpClient.humanizeFilename(FeedEpisode.extractFilename(resolved)),
                        album = effectiveAlbum,
                        audioUrl = resolved,
                        mimeType = FeedEpisode.guessMimeFromUrl(resolved),
                    )
                }
            }
        }

        if (episodes.isEmpty()) {
            for (line in body.lineSequence()) {
                val trimmed = line.trim()
                if ((trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) &&
                    FeedHttpClient.hasAudioExtension(trimmed) && seen.add(trimmed)
                ) {
                    episodes += FeedEpisode(
                        id = stableFeedTrackId(trimmed),
                        feedId = feedId,
                        title = FeedHttpClient.humanizeFilename(FeedEpisode.extractFilename(trimmed)),
                        album = effectiveAlbum,
                        audioUrl = trimmed,
                        mimeType = FeedEpisode.guessMimeFromUrl(trimmed),
                    )
                }
            }
        }

        val pageTitle = FeedHttpClient.extractMetaContent(body, "og:title")
            ?: FeedHttpClient.extractTagText(body, "title")?.let(FeedHttpClient::cleanText)?.takeIf { it.isNotBlank() }
        val pageArt = FeedHttpClient.extractMetaContent(body, "og:image")
            ?.let { FeedHttpClient.resolveUrl(baseUrl, it) }
            ?: episodes.firstOrNull { !it.artworkUrl.isNullOrBlank() }?.artworkUrl
        return FeedFetchResult(
            episodes = episodes.take(FeedHttpClient.MAX_EPISODES_PER_FEED),
            title = albumLabel.ifBlank { pageTitle },
            artworkUrl = pageArt,
            error = if (episodes.isEmpty()) "No audio links found" else null,
        )
    }
}

package ir.mariaplayer.feeds

/**
 * Central registry routing feed detection, normalization, and single-shot fetching
 * across independent [FeedSourceProvider] strategies.
 */
object FeedFetcherRegistry {

    private val detectionOrder: List<FeedSourceProvider> = listOf(
        TelegramFeedProvider,
        SoundCloudProvider,
        GitHubFeedProvider,
        WebAudioFeedProvider,
        RssFeedProvider,
    )

    private val byType: Map<FeedSourceType, FeedSourceProvider> =
        detectionOrder.associateBy { it.sourceType }

    fun providerFor(sourceType: FeedSourceType): FeedSourceProvider =
        byType[sourceType] ?: RssFeedProvider

    fun detectSourceType(rawInput: String): FeedSourceType {
        val trimmed = rawInput.trim()
        return detectionOrder.firstOrNull { it.matchesInput(trimmed) }?.sourceType
            ?: FeedSourceType.PODCAST_RSS
    }

    fun normalizeInputUrls(rawText: String, sourceType: FeedSourceType): List<String> {
        val provider = providerFor(sourceType)
        return rawText.split('\n', '\r')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .map { provider.normalizeUrl(it) }
    }

    fun fetchSingleSource(
        feedId: String,
        sourceType: FeedSourceType,
        rawUrl: String,
        fallbackAlbum: String = "",
    ): FeedFetchResult {
        return try {
            val provider = providerFor(sourceType)
            val normalized = provider.normalizeUrl(rawUrl)
            provider.fetch(feedId, normalized, fallbackAlbum)
        } catch (e: Exception) {
            FeedFetchResult(emptyList(), error = FeedHttpClient.classifyNetworkError(e))
        }
    }

    fun fetchSubscription(sub: FeedSubscription): FeedFetchResult {
        if (sub.urls.isEmpty()) return FeedFetchResult(emptyList(), error = "No feed URL configured")
        val allEpisodes = ArrayList<FeedEpisode>()
        val seenUrls = HashSet<String>()
        var metaTitle: String? = null
        var metaDesc: String? = null
        var metaArt: String? = null
        var lastErr: String? = null

        for (rawUrl in sub.urls) {
            val res = fetchSingleSource(
                feedId = sub.id,
                sourceType = sub.sourceType,
                rawUrl = rawUrl,
                fallbackAlbum = sub.label,
            )
            if (metaTitle == null && !res.title.isNullOrBlank()) metaTitle = res.title
            if (metaDesc == null && !res.description.isNullOrBlank()) metaDesc = res.description
            if (metaArt == null && !res.artworkUrl.isNullOrBlank()) metaArt = res.artworkUrl
            for (ep in res.episodes) {
                if (seenUrls.add(ep.audioUrl)) {
                    allEpisodes += ep
                }
            }
            if (res.error != null) lastErr = res.error
        }

        val sorted = allEpisodes
            .sortedWith(compareByDescending<FeedEpisode> { it.pubDateSec }.thenByDescending { it.title.lowercase() })
            .take(FeedHttpClient.MAX_EPISODES_PER_FEED)

        return FeedFetchResult(
            episodes = sorted,
            title = metaTitle,
            description = metaDesc,
            artworkUrl = metaArt,
            error = if (sorted.isEmpty()) lastErr ?: "No audio episodes found" else null,
        )
    }
}

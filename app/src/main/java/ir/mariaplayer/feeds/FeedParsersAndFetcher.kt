package ir.mariaplayer.feeds

/**
 * Compatibility facade delegating to modular [FeedSourceProvider] strategies
 * registered in [FeedFetcherRegistry].
 */
object FeedParsersAndFetcher {

    fun detectSourceType(rawInput: String): FeedSourceType =
        FeedFetcherRegistry.detectSourceType(rawInput)

    fun normalizeInputUrls(rawText: String, sourceType: FeedSourceType): List<String> =
        FeedFetcherRegistry.normalizeInputUrls(rawText, sourceType)

    fun normalizeHttpUrl(raw: String): String =
        FeedHttpClient.normalizeHttpUrl(raw)

    fun normalizeTelegramUrl(raw: String): String =
        TelegramFeedProvider.normalizeUrl(raw)

    fun fetchSubscription(sub: FeedSubscription): FeedFetchResult =
        FeedFetcherRegistry.fetchSubscription(sub)

    fun fetchSingleSource(
        feedId: String,
        sourceType: FeedSourceType,
        rawUrl: String,
        fallbackAlbum: String = "",
    ): FeedFetchResult =
        FeedFetcherRegistry.fetchSingleSource(feedId, sourceType, rawUrl, fallbackAlbum)

    fun parseGitHubTreeUrl(rawUrl: String): GitHubFeedProvider.GitHubLocation? =
        GitHubFeedProvider.parseGitHubTreeUrl(rawUrl)

    fun parseGitHubTreeHtml(
        feedId: String,
        html: String,
        loc: GitHubFeedProvider.GitHubLocation,
        albumLabel: String,
    ): List<FeedEpisode> =
        GitHubFeedProvider.parseGitHubTreeHtml(feedId, html, loc, albumLabel)

    fun parseRssOrAtom(feedId: String, xml: String): FeedFetchResult =
        RssFeedProvider.parseRssOrAtom(feedId, xml)

    fun parseTelegramPublicHtml(feedId: String, html: String, channelUrl: String): FeedFetchResult =
        TelegramFeedProvider.parseTelegramPublicHtml(feedId, html, channelUrl)

    fun parseWebAudioOrM3u(
        feedId: String,
        body: String,
        baseUrl: String,
        albumLabel: String,
    ): FeedFetchResult =
        WebAudioFeedProvider.parseWebAudioOrM3u(feedId, body, baseUrl, albumLabel)

    fun safeHttpGet(urlString: String, accept: String = "*/*"): FeedHttpClient.HttpResponse =
        FeedHttpClient.safeHttpGet(urlString, accept)

    fun parseDurationMs(raw: String?): Long =
        FeedHttpClient.parseDurationMs(raw)

    fun parseDateEpochSec(raw: String?): Long =
        FeedHttpClient.parseDateEpochSec(raw)

    fun hasAudioExtension(urlOrName: String): Boolean =
        FeedHttpClient.hasAudioExtension(urlOrName)

    fun humanizeFilename(name: String): String =
        FeedHttpClient.humanizeFilename(name)
}

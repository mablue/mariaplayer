package ir.mariaplayer.feeds

/**
 * Result of fetching or parsing an external audio source.
 */
data class FeedFetchResult(
    val episodes: List<FeedEpisode>,
    val title: String? = null,
    val description: String? = null,
    val artworkUrl: String? = null,
    val error: String? = null,
)

/**
 * Contract for each external audio/podcast source family (RSS, Telegram, GitHub, SoundCloud, Web/M3U).
 * High-cohesion strategy interface decoupling URL matching, normalization, and fetching from callers.
 */
interface FeedSourceProvider {
    val sourceType: FeedSourceType
    fun matchesInput(rawInput: String): Boolean
    fun normalizeUrl(rawUrl: String): String = FeedHttpClient.normalizeHttpUrl(rawUrl)
    fun fetch(feedId: String, normalizedUrl: String, fallbackAlbum: String): FeedFetchResult
}

/**
 * Contract for an independent audio/podcast/radio search backend.
 */
interface AudioSearchProvider {
    val id: String
    val badge: String
    suspend fun search(query: String, languageFilter: CatalogLanguage): List<PodcastDirectoryEntry>
}

/**
 * Filter scope used by the unified home search bar.
 */
enum class UnifiedSearchScope(val id: String) {
    ALL("all"),
    LOCAL("local"),
    PODCASTS("podcasts"),
    MUSIC_RADIO("music_radio"),
}

/**
 * Unified playlist builder tab modes combining Smart/Manual rules, online links, and catalog discovery.
 */
enum class PlaylistBuilderMode(val id: String) {
    LOCAL_SMART("local_smart"),
    ONLINE_SOURCE("online_source"),
    CATALOG("catalog"),
}

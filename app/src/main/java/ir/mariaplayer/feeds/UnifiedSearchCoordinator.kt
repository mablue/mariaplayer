package ir.mariaplayer.feeds

import ir.mariaplayer.data.Track
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/**
 * Snapshot returned by the unified search pipeline combining instant local matches
 * with multi-source remote audio/podcast/radio discovery.
 */
data class UnifiedSearchSnapshot(
    val query: String = "",
    val localTracks: List<Track> = emptyList(),
    val directEntry: PodcastDirectoryEntry? = null,
    val remoteEntries: List<PodcastDirectoryEntry> = emptyList(),
    val isSearchingRemote: Boolean = false,
)

/**
 * Coordinates search across:
 *  - Local device library tracks (instant in-memory filter)
 *  - Curated multilingual catalog & pasted URL direct-tab detection
 *  - Registered [AudioSearchProvider] backends concurrently & single-shot (zero retry spam)
 */
object UnifiedSearchCoordinator {

    private val remoteProviders: List<AudioSearchProvider> = listOf(
        SoundCloudProvider,
        MyMp3SearchProvider,
        ApplePodcastSearchProvider,
        FyydSearchProvider,
        HearThisSearchProvider,
        AudiusSearchProvider,
        ArchiveOrgSearchProvider,
        RadioBrowserSearchProvider,
        GpodderSearchProvider,
    )

    fun filterLocalTracks(
        allTracks: List<Track>,
        query: String,
    ): List<Track> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        return allTracks.filter { t ->
            t.title.lowercase().contains(q) ||
                t.artist?.lowercase()?.contains(q) == true ||
                t.album?.lowercase()?.contains(q) == true ||
                t.filename.lowercase().contains(q) ||
                t.folder.lowercase().contains(q)
        }
    }

    fun filterRemoteByScope(
        entries: List<PodcastDirectoryEntry>,
        scope: UnifiedSearchScope,
    ): List<PodcastDirectoryEntry> = when (scope) {
        UnifiedSearchScope.ALL -> entries
        UnifiedSearchScope.LOCAL -> emptyList()
        UnifiedSearchScope.PODCASTS -> entries.filter {
            it.sourceType == FeedSourceType.PODCAST_RSS ||
                it.sourceType == FeedSourceType.TELEGRAM_CHANNEL ||
                it.searchSourceBadge == "Apple" ||
                it.searchSourceBadge == "Fyyd" ||
                it.searchSourceBadge == "gpodder" ||
                it.searchSourceBadge == "Archive" ||
                it.searchSourceBadge == "Direct"
        }
        UnifiedSearchScope.MUSIC_RADIO -> entries.filter {
            it.sourceType == FeedSourceType.SOUNDCLOUD ||
                it.category == PodcastCategory.MUSIC_ARTS ||
                it.searchSourceBadge == "MyMP3" ||
                it.searchSourceBadge == "HearThis" ||
                it.searchSourceBadge == "Audius" ||
                it.searchSourceBadge == "Radio" ||
                it.searchSourceBadge == "Direct"
        }
    }

    suspend fun searchRemoteSources(
        query: String,
        languageFilter: CatalogLanguage = CatalogLanguage.ALL,
        runNetworkProviders: Boolean = true,
    ): List<PodcastDirectoryEntry> = coroutineScope {
        val q = query.trim()
        val low = q.lowercase()

        val localCatalog = PodcastDirectory.curated.filter { entry ->
            (languageFilter == CatalogLanguage.ALL || entry.language == languageFilter || entry.language == CatalogLanguage.MULTI) &&
                (q.isEmpty() ||
                    entry.title.lowercase().contains(low) ||
                    entry.author.lowercase().contains(low) ||
                    entry.description.lowercase().contains(low) ||
                    entry.urls.any { it.lowercase().contains(low) })
        }

        if (q.length < 2) return@coroutineScope localCatalog

        val smartUrlMatch = buildSmartDirectEntry(q)
        val providerResults = if (runNetworkProviders) {
            val jobs = remoteProviders.map { provider ->
                async { runCatching { provider.search(q, languageFilter) }.getOrDefault(emptyList()) }
            }
            jobs.flatMap { it.await() }
        } else emptyList()

        val merged = ArrayList<PodcastDirectoryEntry>(localCatalog.size + providerResults.size + 1)
        if (smartUrlMatch != null) merged += smartUrlMatch
        merged += localCatalog
        merged += providerResults

        val seenUrls = HashSet<String>()
        val deduped = ArrayList<PodcastDirectoryEntry>(merged.size)
        for (item in merged) {
            if (languageFilter != CatalogLanguage.ALL &&
                item.language != languageFilter &&
                item.language != CatalogLanguage.MULTI &&
                item.searchSourceBadge != "Catalog" &&
                item.searchSourceBadge != "Direct"
            ) continue
            val key = item.urls.firstOrNull()?.trim()?.trimEnd('/')?.lowercase() ?: item.id
            if (seenUrls.add(key)) {
                deduped += item
            }
        }
        deduped
    }

    fun buildSmartDirectEntry(raw: String): PodcastDirectoryEntry? {
        val t = raw.trim()
        val low = t.lowercase()
        val looksLikeLinkOrHandle = t.startsWith("@") ||
            t.startsWith("http://", true) ||
            t.startsWith("https://", true) ||
            "t.me/" in low ||
            "github.com/" in low ||
            "soundcloud.com/" in low ||
            "archive.org/" in low
        if (!looksLikeLinkOrHandle) return null

        val type = FeedFetcherRegistry.detectSourceType(t)
        val normalized = FeedFetcherRegistry.normalizeInputUrls(t, type)
        if (normalized.isEmpty()) return null
        val emoji = when (type) {
            FeedSourceType.TELEGRAM_CHANNEL -> "🏛️"
            FeedSourceType.GITHUB_MEDIA -> "🎼"
            FeedSourceType.SOUNDCLOUD -> "☁️"
            FeedSourceType.WEB_AUDIO -> "🌐"
            FeedSourceType.PODCAST_RSS -> "🔗"
        }
        val shortName = normalized.first().substringAfter("://").take(38)
        return PodcastDirectoryEntry(
            id = "direct_${normalized.first().hashCode()}",
            title = if (t.startsWith("@")) t else shortName,
            emoji = emoji,
            author = type.wireId.uppercase(),
            description = normalized.first(),
            category = PodcastCategory.TELEGRAM_GITHUB,
            language = CatalogLanguage.MULTI,
            sourceType = type,
            urls = normalized,
            searchSourceBadge = "Direct",
        )
    }
}

package ir.mariaplayer

import android.content.Context
import ir.mariaplayer.data.Collection
import ir.mariaplayer.data.CollectionRepository
import ir.mariaplayer.data.CollectionRule
import ir.mariaplayer.data.LibraryPrefs
import ir.mariaplayer.feeds.FeedConfig
import ir.mariaplayer.feeds.FeedFetchResult
import ir.mariaplayer.feeds.FeedRepository
import ir.mariaplayer.feeds.FeedSourceType
import ir.mariaplayer.feeds.FeedSubscription
import ir.mariaplayer.feeds.FeedSyncPolicy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Coordinates feed subscription persistence, single/batch feed refresh, and auto-sync scheduling.
 */
class FeedSyncCoordinator(
    private val appContext: Context,
    private val scope: CoroutineScope,
    private val onSelectCollectionId: (String) -> Unit,
    private val collectionsProvider: () -> List<Collection>,
) {
    private val _syncingFeedIds = MutableStateFlow<Set<String>>(emptySet())
    val syncingFeedIds: StateFlow<Set<String>> = _syncingFeedIds.asStateFlow()

    fun maybeAutoSyncSingleFeed(feedId: String, feedConfig: FeedConfig) {
        val feed = feedConfig.feeds.firstOrNull { it.id == feedId } ?: return
        if (!FeedSyncPolicy.shouldAutoSync(feed, feedConfig.globalSyncIntervalHours)) return
        if (feedId in _syncingFeedIds.value) return
        scope.launch {
            _syncingFeedIds.value = _syncingFeedIds.value + feedId
            try {
                FeedRepository.syncFeed(appContext, feedId, force = false)
            } finally {
                _syncingFeedIds.value = _syncingFeedIds.value - feedId
            }
        }
    }

    suspend fun syncDueFeedsQuietly() {
        val cfg = FeedRepository.snapshot(appContext)
        val now = System.currentTimeMillis()
        val dueIds = cfg.feeds
            .filter { FeedSyncPolicy.shouldAutoSync(it, cfg.globalSyncIntervalHours, now) }
            .map { it.id }
        if (dueIds.isEmpty()) return
        for (fid in dueIds) {
            _syncingFeedIds.value = _syncingFeedIds.value + fid
            try {
                FeedRepository.syncFeed(appContext, fid, force = false)
            } finally {
                _syncingFeedIds.value = _syncingFeedIds.value - fid
            }
        }
    }

    fun refreshFeed(feedId: String) {
        if (feedId in _syncingFeedIds.value) return
        scope.launch {
            _syncingFeedIds.value = _syncingFeedIds.value + feedId
            try {
                FeedRepository.syncFeed(appContext, feedId, force = true)
            } finally {
                _syncingFeedIds.value = _syncingFeedIds.value - feedId
            }
        }
    }

    fun refreshAllFeeds() {
        scope.launch {
            val cfg = FeedRepository.snapshot(appContext)
            for (feed in cfg.feeds) {
                _syncingFeedIds.value = _syncingFeedIds.value + feed.id
                try {
                    FeedRepository.syncFeed(appContext, feed.id, force = true)
                } finally {
                    _syncingFeedIds.value = _syncingFeedIds.value - feed.id
                }
            }
        }
    }

    fun setGlobalFeedSyncInterval(hours: Int) {
        scope.launch {
            FeedRepository.setGlobalSyncIntervalHours(appContext, hours)
        }
    }

    fun saveFeedPlaylist(
        existingCollectionId: String? = null,
        existingFeedId: String? = null,
        label: String,
        sourceType: FeedSourceType,
        urls: List<String>,
        autoSyncHours: Int = 0,
        preloadedResult: FeedFetchResult? = null,
        artworkUrl: String? = null,
        description: String? = null,
    ) {
        val cleanUrls = urls.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (cleanUrls.isEmpty()) return
        val cleanLabel = label.trim().ifBlank { "🎙️ Podcast" }
        scope.launch {
            val currentCfg = FeedRepository.snapshot(appContext)
            val prevSub = existingFeedId?.let { id -> currentCfg.feeds.firstOrNull { it.id == id } }
            val feedId = existingFeedId?.takeIf { it.isNotBlank() } ?: "feed_${System.currentTimeMillis()}"

            if (existingFeedId == null) {
                val dupSub = currentCfg.feeds.firstOrNull { sub ->
                    sub.urls.any { u -> cleanUrls.any { cu -> cu.equals(u, ignoreCase = true) } }
                }
                if (dupSub != null) {
                    val colId = collectionsProvider().firstOrNull {
                        (it.rule as? CollectionRule.Feed)?.feedId == dupSub.id
                    }?.id ?: FeedRepository.feedCollectionIdFor(dupSub.id)
                    onSelectCollectionId(colId)
                    return@launch
                }
            }

            val urlsChanged = prevSub != null && prevSub.urls != cleanUrls
            val sub = FeedSubscription(
                id = feedId,
                label = cleanLabel,
                sourceType = sourceType,
                urls = cleanUrls,
                autoSyncHours = autoSyncHours,
                enabled = true,
                lastAttemptMs = when {
                    preloadedResult != null -> System.currentTimeMillis()
                    urlsChanged -> 0L
                    else -> prevSub?.lastAttemptMs ?: 0L
                },
                lastSuccessMs = when {
                    preloadedResult != null && preloadedResult.episodes.isNotEmpty() -> System.currentTimeMillis()
                    urlsChanged -> 0L
                    else -> prevSub?.lastSuccessMs ?: 0L
                },
                lastError = if (preloadedResult != null) preloadedResult.error else prevSub?.lastError,
                artworkUrl = preloadedResult?.artworkUrl ?: artworkUrl ?: prevSub?.artworkUrl,
                description = preloadedResult?.description ?: description ?: prevSub?.description,
                isSystemDefault = prevSub?.isSystemDefault ?: false,
            )
            FeedRepository.upsertSubscription(appContext, sub)
            if (preloadedResult != null && preloadedResult.episodes.isNotEmpty()) {
                val fixed = preloadedResult.copy(
                    episodes = preloadedResult.episodes.map { it.copy(feedId = feedId) }
                )
                FeedRepository.cacheFeedResult(appContext, feedId, fixed)
            }

            val colId = existingCollectionId ?: FeedRepository.feedCollectionIdFor(feedId)
            if (existingCollectionId != null) {
                CollectionRepository.update(appContext, existingCollectionId, cleanLabel, CollectionRule.Feed(feedId), false)
            } else {
                CollectionRepository.createFeedCollection(appContext, colId, feedId, cleanLabel)
            }
            onSelectCollectionId(colId)
            LibraryPrefs.saveSelectedCollection(appContext, colId)

            if (preloadedResult == null) {
                refreshFeed(feedId)
            }
        }
    }
}

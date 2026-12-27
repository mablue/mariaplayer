package ir.mariaplayer.feeds

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import ir.mariaplayer.data.CollectionRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private val Context.feedStore by preferencesDataStore(name = "feeds_v1")

object FeedRepository {
    private val KEY = stringPreferencesKey("feeds_config_json")
    private val syncMutex = Mutex()

    const val DEFAULT_RADIOGEEK_ID = "feed_radiogeek"
    const val DEFAULT_MASOUDSOFT_ID = "feed_masoudsoft"
    const val DEFAULT_ROKH_TG_ID = "feed_rokh_telegram"
    const val DEFAULT_MABLUE_ID = "feed_mablue"

    private val DEFAULT_FEED_IDS = setOf(
        DEFAULT_RADIOGEEK_ID,
        DEFAULT_MASOUDSOFT_ID,
        DEFAULT_ROKH_TG_ID,
        DEFAULT_MABLUE_ID,
    )

    fun observe(context: Context): Flow<FeedConfig> =
        context.feedStore.data.map { p ->
            FeedJson.decodeConfig(p[KEY].orEmpty())
        }

    suspend fun snapshot(context: Context): FeedConfig = observe(context).first()

    /**
     * Ensures the 4 default external feed playlists exist (unless explicitly deleted by user):
     * 1. 🐧 رادیو جادی (RadioGeek RSS)
     * 2. 🎧 موزیک ایرانی (MyMP3 Persian Music Web Feed)
     * 3. 🏛️ پادکست رخ (Telegram Channel @rokhpodcast)
     * 4. 🎼 Mablue (GitHub Media: podcast + music directories)
     */
    suspend fun ensureDefaultFeeds(context: Context): List<FeedSubscription> {
        val defaults = listOf(
            FeedSubscription(
                id = DEFAULT_RADIOGEEK_ID,
                label = "🐧 رادیو جادی",
                sourceType = FeedSourceType.PODCAST_RSS,
                urls = listOf("https://anchor.fm/s/6048890/podcast/rss"),
                autoSyncHours = 0,
                enabled = true,
                description = "RadioGeek · رادیو جادی",
                isSystemDefault = true,
            ),
            FeedSubscription(
                id = DEFAULT_MASOUDSOFT_ID,
                label = "🎧 موزیک ایرانی",
                sourceType = FeedSourceType.WEB_AUDIO,
                urls = listOf("https://mymp3.ir/"),
                autoSyncHours = 0,
                enabled = true,
                description = "MyMP3 · تازه‌ترین آهنگ‌های ایرانی (mymp3.ir)",
                isSystemDefault = true,
            ),
            FeedSubscription(
                id = DEFAULT_ROKH_TG_ID,
                label = "🏛️ پادکست رخ",
                sourceType = FeedSourceType.TELEGRAM_CHANNEL,
                urls = listOf("https://t.me/s/rokhpodcast"),
                autoSyncHours = 0,
                enabled = true,
                description = "پادکست رخ (تلگرام) · روایت تاریخ و سرگذشت (@rokhpodcast)",
                isSystemDefault = true,
            ),
            FeedSubscription(
                id = DEFAULT_MABLUE_ID,
                label = "🎼 Mablue",
                sourceType = FeedSourceType.GITHUB_MEDIA,
                urls = listOf(
                    "https://github.com/mablue/mablue.github.io/tree/main/media/podcast",
                    "https://github.com/mablue/mablue.github.io/tree/main/media/music",
                ),
                autoSyncHours = 0,
                enabled = true,
                description = "GitHub Media · mablue.github.io",
                isSystemDefault = true,
            ),
        )

        var added: List<FeedSubscription> = emptyList()
        context.feedStore.edit { p ->
            val cfg = FeedJson.decodeConfig(p[KEY].orEmpty())
            var updatedFeeds = cfg.feeds
            var updatedCache = cfg.cachedEpisodes
            var migrated = false
            updatedFeeds = updatedFeeds.map { f ->
                if (f.id == DEFAULT_MASOUDSOFT_ID &&
                    f.isSystemDefault &&
                    f.urls.any { "masoudsoft" in it.lowercase() }
                ) {
                    migrated = true
                    updatedCache = updatedCache - f.id
                    f.copy(
                        label = "🎧 موزیک ایرانی",
                        sourceType = FeedSourceType.WEB_AUDIO,
                        urls = listOf("https://mymp3.ir/"),
                        description = "MyMP3 · تازه‌ترین آهنگ‌های ایرانی (mymp3.ir)",
                        artworkUrl = null,
                        lastAttemptMs = 0L,
                        lastSuccessMs = 0L,
                        lastError = null,
                    )
                } else f
            }
            val existingIds = updatedFeeds.mapTo(HashSet()) { it.id }
            val toAdd = defaults.filter {
                it.id !in existingIds && it.id !in cfg.deletedDefaultIds
            }
            if (toAdd.isNotEmpty() || migrated) {
                added = toAdd
                p[KEY] = FeedJson.encodeConfig(
                    cfg.copy(feeds = updatedFeeds + toAdd, cachedEpisodes = updatedCache)
                )
            }
        }
        return added
    }

    suspend fun setGlobalSyncIntervalHours(context: Context, hours: Int) {
        context.feedStore.edit { p ->
            val cfg = FeedJson.decodeConfig(p[KEY].orEmpty())
            p[KEY] = FeedJson.encodeConfig(cfg.copy(globalSyncIntervalHours = hours))
        }
    }

    suspend fun upsertSubscription(context: Context, sub: FeedSubscription): FeedSubscription {
        context.feedStore.edit { p ->
            val cfg = FeedJson.decodeConfig(p[KEY].orEmpty())
            val nextFeeds = if (cfg.feeds.any { it.id == sub.id }) {
                cfg.feeds.map { if (it.id == sub.id) sub else it }
            } else {
                cfg.feeds + sub
            }
            p[KEY] = FeedJson.encodeConfig(
                cfg.copy(
                    feeds = nextFeeds,
                    deletedDefaultIds = cfg.deletedDefaultIds - sub.id,
                )
            )
        }
        return sub
    }

    suspend fun deleteSubscription(context: Context, feedId: String) {
        context.feedStore.edit { p ->
            val cfg = FeedJson.decodeConfig(p[KEY].orEmpty())
            val nextDeleted = if (feedId in DEFAULT_FEED_IDS) {
                cfg.deletedDefaultIds + feedId
            } else cfg.deletedDefaultIds
            p[KEY] = FeedJson.encodeConfig(
                cfg.copy(
                    feeds = cfg.feeds.filterNot { it.id == feedId },
                    cachedEpisodes = cfg.cachedEpisodes - feedId,
                    deletedDefaultIds = nextDeleted,
                )
            )
        }
    }

    suspend fun cacheFeedResult(
        context: Context,
        feedId: String,
        result: FeedFetchResult,
        attemptMs: Long = System.currentTimeMillis(),
    ) {
        context.feedStore.edit { p ->
            val cfg = FeedJson.decodeConfig(p[KEY].orEmpty())
            val nextFeeds = cfg.feeds.map { f ->
                if (f.id != feedId) f
                else {
                    val ok = result.error == null && result.episodes.isNotEmpty()
                    f.copy(
                        lastAttemptMs = attemptMs,
                        lastSuccessMs = if (ok) attemptMs else f.lastSuccessMs,
                        lastError = result.error,
                        artworkUrl = result.artworkUrl ?: f.artworkUrl,
                        description = result.description ?: f.description,
                    )
                }
            }
            val nextMap = cfg.cachedEpisodes.toMutableMap()
            if (result.episodes.isNotEmpty()) {
                nextMap[feedId] = result.episodes
            }
            p[KEY] = FeedJson.encodeConfig(cfg.copy(feeds = nextFeeds, cachedEpisodes = nextMap))
        }
    }

    /**
     * Refreshes one feed on explicit user tap (force=true) or only when [FeedSyncPolicy.shouldAutoSync]
     * permits. Records [FeedSubscription.lastAttemptMs] unconditionally so offline/failed runs NEVER
     * enter retry loops.
     */
    suspend fun syncFeed(
        context: Context,
        feedId: String,
        force: Boolean,
    ): FeedFetchResult? = syncMutex.withLock {
        val cfg = snapshot(context)
        val feed = cfg.feeds.firstOrNull { it.id == feedId } ?: return@withLock null
        val now = System.currentTimeMillis()
        if (!force && !FeedSyncPolicy.shouldAutoSync(feed, cfg.globalSyncIntervalHours, now)) {
            return@withLock null
        }
        val result = if (!NetworkStatus.isNetworkAvailable(context)) {
            FeedFetchResult(emptyList(), error = "Offline / DNS unavailable")
        } else {
            withContext(Dispatchers.IO) {
                FeedFetcherRegistry.fetchSubscription(feed)
            }
        }
        cacheFeedResult(context, feedId, result, attemptMs = now)
        result
    }

    /**
     * Checks due feeds in background with strict interval enforcement (no retries on failure).
     */
    suspend fun syncDueFeeds(context: Context, forceAll: Boolean = false) = syncMutex.withLock {
        val cfg = snapshot(context)
        val now = System.currentTimeMillis()
        val due = cfg.feeds.filter { feed ->
            forceAll || FeedSyncPolicy.shouldAutoSync(feed, cfg.globalSyncIntervalHours, now)
        }
        if (due.isEmpty()) return@withLock
        val online = NetworkStatus.isNetworkAvailable(context)
        for (feed in due) {
            val attemptAt = System.currentTimeMillis()
            val result = if (!online) {
                FeedFetchResult(emptyList(), error = "Offline / DNS unavailable")
            } else {
                withContext(Dispatchers.IO) {
                    FeedFetcherRegistry.fetchSubscription(feed)
                }
            }
            cacheFeedResult(context, feed.id, result, attemptMs = attemptAt)
        }
    }

    fun feedCollectionIdFor(feedId: String): String = when (feedId) {
        DEFAULT_RADIOGEEK_ID -> CollectionRepository.FEED_JADI_ID
        DEFAULT_MASOUDSOFT_ID -> CollectionRepository.FEED_MASOUD_ID
        DEFAULT_ROKH_TG_ID -> CollectionRepository.FEED_ROKH_TG_ID
        DEFAULT_MABLUE_ID -> CollectionRepository.FEED_MABLUE_ID
        else -> "feedcol_${feedId.removePrefix("feed_")}"
    }
}

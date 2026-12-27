package ir.mariaplayer.ui

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ir.mariaplayer.R
import ir.mariaplayer.art.AlbumArtCache
import ir.mariaplayer.feeds.CatalogLanguage
import ir.mariaplayer.feeds.FeedConfig
import ir.mariaplayer.feeds.FeedEpisode
import ir.mariaplayer.feeds.FeedRepository
import ir.mariaplayer.feeds.FeedSourceType
import ir.mariaplayer.feeds.FeedSyncPolicy
import ir.mariaplayer.feeds.NetworkStatus
import ir.mariaplayer.feeds.PodcastCategory
import ir.mariaplayer.feeds.PodcastDirectory
import ir.mariaplayer.feeds.PodcastDirectoryEntry
import ir.mariaplayer.feeds.UnifiedSearchCoordinator
import ir.mariaplayer.feeds.stableFeedTrackId
import ir.mariaplayer.i18n.LocalStrings
import ir.mariaplayer.playback.LocalPlaybackRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
fun FeedExplorerSheet(
    feedConfig: FeedConfig,
    isSyncingAny: Boolean,
    onSetGlobalSyncHours: (Int) -> Unit,
    onRefreshAllFeeds: () -> Unit,
    onSubscribeEntry: (PodcastDirectoryEntry) -> Unit,
    onOpenExistingFeedTab: (collectionId: String) -> Unit,
    onCreateCustomFeed: (prefillUrl: String?) -> Unit,
    onDismiss: () -> Unit,
) {
    BackHandler(onBack = onDismiss)

    val s = LocalStrings.current
    var currentQuery by rememberSaveable { mutableStateOf("") }

    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier
            .fillMaxSize()
            .testTag("feed_explorer_sheet"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .imePadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("feed_explorer_close_btn"),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = s.closeLabel,
                    )
                }
                Text(
                    text = s.feeds.finderTitle,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = onRefreshAllFeeds,
                    enabled = !isSyncingAny,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("feed_explorer_refresh_all_btn"),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_replay),
                        contentDescription = s.feeds.refreshAllFeedsBtn,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                FilledTonalButton(
                    onClick = { onCreateCustomFeed(currentQuery.trim().takeIf { it.isNotEmpty() }) },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.testTag("feed_explorer_custom_btn"),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_add),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(s.feeds.addFeedOrPodcastChoice.substringBefore(","), maxLines = 1)
                }
            }

            CatalogDiscoveryContent(
                feedConfig = feedConfig,
                isSyncingAny = isSyncingAny,
                onSetGlobalSyncHours = onSetGlobalSyncHours,
                onSubscribeEntry = onSubscribeEntry,
                onOpenExistingFeedTab = onOpenExistingFeedTab,
                onCreateCustomFeed = onCreateCustomFeed,
                onQueryChanged = { currentQuery = it },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            )
        }
    }
}

@Composable
fun CatalogDiscoveryContent(
    feedConfig: FeedConfig,
    isSyncingAny: Boolean,
    onSetGlobalSyncHours: (Int) -> Unit,
    onSubscribeEntry: (PodcastDirectoryEntry) -> Unit,
    onOpenExistingFeedTab: (collectionId: String) -> Unit,
    onCreateCustomFeed: (prefillUrl: String?) -> Unit,
    onQueryChanged: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val s = LocalStrings.current
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current

    var query by rememberSaveable { mutableStateOf("") }
    var selectedLang by rememberSaveable { mutableStateOf(CatalogLanguage.ALL) }
    var selectedCategory by rememberSaveable { mutableStateOf(PodcastCategory.FEATURED) }
    var searching by remember { mutableStateOf(false) }
    var remoteResults by remember { mutableStateOf<List<PodcastDirectoryEntry>?>(null) }

    LaunchedEffect(query, selectedLang) {
        onQueryChanged(query)
        val q = query.trim()
        if (q.length < 2) {
            searching = false
            remoteResults = null
            return@LaunchedEffect
        }
        delay(420L)
        val online = NetworkStatus.isNetworkAvailable(context)
        searching = online
        val res = withContext(Dispatchers.IO) {
            runCatching {
                UnifiedSearchCoordinator.searchRemoteSources(
                    query = q,
                    languageFilter = selectedLang,
                    runNetworkProviders = online,
                )
            }.getOrNull()
        }
        remoteResults = res
        searching = false
    }

    val displayedItems = remember(query, selectedLang, selectedCategory, remoteResults) {
        val q = query.trim()
        if (q.length >= 2 && remoteResults != null) {
            remoteResults.orEmpty().filter { entry ->
                (selectedCategory == PodcastCategory.FEATURED || entry.category == selectedCategory)
            }
        } else {
            PodcastDirectory.curated.filter { entry ->
                val langOk = selectedLang == CatalogLanguage.ALL ||
                    entry.language == selectedLang ||
                    entry.language == CatalogLanguage.MULTI
                val catOk = selectedCategory == PodcastCategory.FEATURED || entry.category == selectedCategory
                val qOk = q.isEmpty() ||
                    entry.title.contains(q, ignoreCase = true) ||
                    entry.author.contains(q, ignoreCase = true) ||
                    entry.description.contains(q, ignoreCase = true) ||
                    entry.urls.any { it.contains(q, ignoreCase = true) }
                langOk && catOk && qOk
            }
        }
    }

    val subscribedByUrl = remember(feedConfig.feeds) {
        val map = HashMap<String, String>()
        feedConfig.feeds.forEach { feed ->
            feed.urls.forEach { u ->
                map[u.trim().trimEnd('/').lowercase()] = feed.id
            }
        }
        map
    }

    Column(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = s.feeds.syncPolicyLabel,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FeedSyncPolicy.INTERVAL_OPTIONS_HOURS.forEach { hrs ->
                val selected = feedConfig.globalSyncIntervalHours == hrs
                FilterChip(
                    selected = selected,
                    onClick = { onSetGlobalSyncHours(hrs) },
                    label = {
                        Text(
                            text = s.feeds.intervalLabel(hrs),
                            style = MaterialTheme.typography.labelSmall,
                        )
                    },
                    modifier = Modifier.testTag("global_sync_chip_$hrs"),
                )
            }
        }

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            placeholder = {
                Text(
                    s.feeds.finderSearchHint,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            leadingIcon = {
                Icon(
                    painter = painterResource(R.drawable.ic_search),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
            },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(
                        onClick = { query = "" },
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_close),
                            contentDescription = s.clearSearchLabel,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp)
                .testTag("feed_explorer_search_input"),
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            CatalogLanguage.entries.forEach { lang ->
                FilterChip(
                    selected = selectedLang == lang,
                    onClick = { selectedLang = lang },
                    label = { Text(lang.label(s), style = MaterialTheme.typography.labelMedium) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    ),
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            PodcastCategory.entries.forEach { cat ->
                FilterChip(
                    selected = selectedCategory == cat,
                    onClick = { selectedCategory = cat },
                    label = { Text(cat.label(s), style = MaterialTheme.typography.labelSmall) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                    ),
                )
            }
        }

        if (searching || isSyncingAny) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
            )
            if (searching) {
                Text(
                    text = s.feeds.finderSearching,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
        } else {
            HorizontalDivider(modifier = Modifier.padding(top = 4.dp))
        }

        if (displayedItems.isEmpty() && !searching) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = s.feeds.finderNoResults,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(onClick = { onCreateCustomFeed(query.trim().takeIf { it.isNotEmpty() }) }) {
                        Text(s.feeds.addFeedMenu)
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(displayedItems, key = { it.id + "_" + it.urls.firstOrNull().orEmpty() }) { entry ->
                    val matchedFeedId = entry.urls.firstNotNullOfOrNull { u ->
                        subscribedByUrl[u.trim().trimEnd('/').lowercase()]
                    }
                    DirectoryEntryCard(
                        entry = entry,
                        subscribedFeedId = matchedFeedId,
                        onSubscribe = { onSubscribeEntry(entry) },
                        onOpenExisting = { fid ->
                            onOpenExistingFeedTab(FeedRepository.feedCollectionIdFor(fid))
                        },
                    )
                }
            }
        }
    }
}

@Composable
fun DirectoryEntryCard(
    entry: PodcastDirectoryEntry,
    subscribedFeedId: String?,
    onSubscribe: () -> Unit,
    onOpenExisting: (String) -> Unit,
) {
    val s = LocalStrings.current
    val context = LocalContext.current
    val playbackRepo = LocalPlaybackRepository.current
    val playbackSnap by playbackRepo?.state?.collectAsState() ?: remember { mutableStateOf(null) }
    val isSubscribed = subscribedFeedId != null
    val previewTrackId = remember(entry.directAudioUrl) {
        entry.directAudioUrl?.let { stableFeedTrackId(it) }
    }
    val isThisPlaying = previewTrackId != null && playbackSnap?.trackId == previewTrackId
    val isThisBuffering = isThisPlaying && playbackSnap?.isBuffering == true && playbackSnap?.isPlaying != true

    var coverBmp by remember(entry.artworkUrl) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(entry.artworkUrl) {
        val art = entry.artworkUrl?.takeIf { it.isNotBlank() } ?: run {
            coverBmp = null
            return@LaunchedEffect
        }
        coverBmp = AlbumArtCache.get(context, stableFeedTrackId("dir_art_$art"), art)
    }

    val sourceBadge = entry.searchSourceBadge.takeIf { it.isNotBlank() && it != "Catalog" }
        ?: when (entry.sourceType) {
            FeedSourceType.TELEGRAM_CHANNEL -> "Telegram"
            FeedSourceType.GITHUB_MEDIA -> "GitHub"
            FeedSourceType.SOUNDCLOUD -> "SoundCloud"
            FeedSourceType.WEB_AUDIO -> "Web"
            FeedSourceType.PODCAST_RSS -> "RSS"
        }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (isSubscribed || isThisPlaying) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.30f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = BorderStroke(
            width = if (isThisPlaying) 1.4.dp else 1.dp,
            color = if (isSubscribed || isThisPlaying) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
            },
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable {
                when {
                    entry.directAudioUrl != null && playbackRepo != null -> {
                        if (isThisPlaying) playbackRepo.togglePlayPause()
                        else playPreviewEntry(playbackRepo, entry)
                    }
                    subscribedFeedId != null -> onOpenExisting(subscribedFeedId)
                    else -> onSubscribe()
                }
            }
            .testTag("directory_card_${entry.id}"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.size(46.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    val bmp = coverBmp
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = entry.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Text(
                            text = entry.emoji,
                            fontSize = 22.sp,
                        )
                    }
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = entry.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    softWrap = true,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.75f),
                    ) {
                        Text(
                            text = sourceBadge,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                        )
                    }
                    if (entry.author.isNotBlank()) {
                        Text(
                            text = entry.author,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (entry.description.isNotBlank()) {
                    Text(
                        text = entry.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (entry.directAudioUrl != null && playbackRepo != null) {
                IconButton(
                    onClick = {
                        if (isThisPlaying) playbackRepo.togglePlayPause()
                        else playPreviewEntry(playbackRepo, entry)
                    },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("directory_play_${entry.id}"),
                ) {
                    when {
                        isThisBuffering -> CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                        )
                        isThisPlaying && playbackSnap?.isPlaying == true -> Icon(
                            painter = painterResource(R.drawable.ic_pause),
                            contentDescription = s.feeds.quickPlayBtn,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        else -> Icon(
                            painter = painterResource(R.drawable.ic_play_arrow),
                            contentDescription = s.feeds.quickPlayBtn,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
            if (subscribedFeedId != null) {
                OutlinedButton(
                    onClick = { onOpenExisting(subscribedFeedId) },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                    Text(s.feeds.openTabBtn, style = MaterialTheme.typography.labelMedium)
                }
            } else {
                Button(
                    onClick = onSubscribe,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                    Text(s.feeds.subscribeBtn, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

private fun playPreviewEntry(
    playbackRepo: ir.mariaplayer.playback.PlaybackRepository,
    entry: PodcastDirectoryEntry,
) {
    val directUrl = entry.directAudioUrl ?: return
    val track = FeedEpisode(
        id = stableFeedTrackId(directUrl),
        feedId = "preview_${entry.id}",
        title = entry.title,
        artist = entry.author.ifBlank { entry.searchSourceBadge },
        album = entry.searchSourceBadge,
        audioUrl = directUrl,
        durationMs = entry.durationMs,
        mimeType = entry.mimeType.ifBlank { FeedEpisode.guessMimeFromUrl(directUrl) },
        artworkUrl = entry.artworkUrl,
    ).toTrack("${entry.emoji} ${entry.searchSourceBadge}", entry.sourceType)
    playbackRepo.playQueueImmediately(listOf(track), 0)
}

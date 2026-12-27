package ir.mariaplayer.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ir.mariaplayer.FolderInfo
import ir.mariaplayer.MariaUiState
import ir.mariaplayer.R
import ir.mariaplayer.comparatorFor
import ir.mariaplayer.data.Collection
import ir.mariaplayer.data.CollectionRepository
import ir.mariaplayer.data.CollectionRule
import ir.mariaplayer.data.SortMode
import ir.mariaplayer.data.Track
import ir.mariaplayer.feeds.FeedSourceType
import ir.mariaplayer.feeds.FeedSubscription
import ir.mariaplayer.i18n.LocalStrings
import kotlinx.coroutines.launch

@Composable
internal fun TrashBanner(
    onRestoreAll: () -> Unit,
    onEmptyTrash: () -> Unit,
) {
    val s = LocalStrings.current
    Surface(
        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                s.trashBannerHint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f),
                softWrap = true,
            )
            TextButton(onClick = onRestoreAll) {
                Text(s.restoreAllLabel, fontWeight = FontWeight.SemiBold)
            }
            TextButton(onClick = onEmptyTrash) {
                Text(
                    s.emptyTrashAction,
                    color = MaterialTheme.colorScheme.error,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
internal fun CollectionPageContent(
    pageColl: Collection,
    isCurrentPage: Boolean,
    uiState: MariaUiState,
    listState: LazyListState,
    folderListState: LazyListState,
    selectionMode: Boolean,
    selectedIds: Set<Long>,
    onUpdateSelection: (selectionMode: Boolean, selectedIds: Set<Long>) -> Unit,
    onClearQuery: () -> Unit,
    onOpenFolder: (String?) -> Unit,
    onTrackClick: (Track) -> Unit,
    onDeleteRequest: (Track) -> Unit,
    onPermanentDeleteRequest: (Track) -> Unit,
    onRestoreRequest: (Track) -> Unit,
    onToggleFavorite: (Track) -> Unit,
    onFavoriteLongClick: (Track) -> Unit,
    onRefreshFeed: (String) -> Unit,
    onEditFeedCollection: (Collection) -> Unit,
) {
    val s = LocalStrings.current
    val scope = rememberCoroutineScope()

    val pageIsTrash = pageColl.id == CollectionRepository.TRASH_ID
    val pageFeedRule = pageColl.rule as? CollectionRule.Feed
    val pageFeedSub = pageFeedRule?.let { fr ->
        uiState.feedConfig.feeds.firstOrNull { it.id == fr.feedId }
    }
    val pageFeedSyncing = pageFeedRule != null && pageFeedRule.feedId in uiState.syncingFeedIds
    val pageOpenFolder = if (isCurrentPage) uiState.openFolderName else null
    val pageFolderView = uiState.folderViewEnabled && !pageIsTrash

    val previewFeedTracksById = remember(isCurrentPage, pageFeedRule, uiState.feedConfig) {
        if (isCurrentPage || pageFeedRule == null) emptyMap()
        else {
            val fid = pageFeedRule.feedId
            val sub = uiState.feedConfig.feeds.firstOrNull { it.id == fid }
            val lbl = sub?.label ?: pageColl.label
            val st = sub?.sourceType ?: FeedSourceType.PODCAST_RSS
            val eps = uiState.feedConfig.cachedEpisodes[fid].orEmpty()
            mapOf(fid to eps.map { it.toTrack(lbl, st) })
        }
    }

    val previewPool = remember(
        isCurrentPage,
        pageColl,
        uiState.tracks,
        uiState.collections,
        uiState.trashedIds,
        uiState.blacklistedIds,
        uiState.ruleEvalContext,
        previewFeedTracksById,
    ) {
        if (isCurrentPage) null else {
            val all = uiState.tracks ?: return@remember null
            val excludedAll = CollectionRepository.computeExcludedIds(
                all, uiState.collections, uiState.trashedIds, uiState.blacklistedIds, uiState.ruleEvalContext,
            )
            val ownExcl = when {
                pageColl.id == CollectionRepository.ALL_ID -> emptySet()
                pageColl.excludeFromOthers -> {
                    val ownIds = CollectionRepository.resolveTracks(
                        all, pageColl, uiState.trashedIds, uiState.blacklistedIds, emptySet(), uiState.ruleEvalContext, previewFeedTracksById,
                    ).mapTo(HashSet()) { it.id }
                    excludedAll - ownIds
                }
                else -> excludedAll
            }
            CollectionRepository.resolveTracks(
                all, pageColl, uiState.trashedIds, uiState.blacklistedIds, ownExcl, uiState.ruleEvalContext, previewFeedTracksById,
            )
        }
    }

    val pageFolders: List<FolderInfo> = if (isCurrentPage) {
        uiState.folderItems
    } else {
        remember(previewPool, uiState.query) {
            val pool = previewPool ?: return@remember emptyList()
            val q = uiState.query.trim().lowercase()
            pool.asSequence()
                .filter { t ->
                    t.folder.isNotEmpty() && (
                        q.isEmpty() ||
                            t.title.lowercase().contains(q) ||
                            t.artist?.lowercase()?.contains(q) == true ||
                            t.album?.lowercase()?.contains(q) == true ||
                            t.filename.lowercase().contains(q) ||
                            t.folder.lowercase().contains(q)
                        )
                }
                .groupBy { it.folder }
                .map { (name, list) ->
                    FolderInfo(
                        name = name,
                        trackCount = list.size,
                        totalDurationMs = list.sumOf { it.durationMs.coerceAtLeast(0L) },
                        trackIds = list.mapTo(HashSet(list.size)) { it.id },
                    )
                }
                .sortedWith { a, b -> a.name.compareTo(b.name, ignoreCase = true) }
        }
    }

    val (pageSortMode, pageSortAsc) = uiState.sortFor(pageColl)
    val pageTracks: List<Track>? = if (isCurrentPage) {
        uiState.visibleTracks
    } else {
        remember(previewPool, uiState.query, pageSortMode, pageSortAsc) {
            val pool = previewPool ?: return@remember null
            val q = uiState.query.trim().lowercase()
            val cmp = comparatorFor(pageSortMode, pageSortAsc)
            pool.asSequence()
                .filter { t ->
                    q.isEmpty() ||
                        t.title.lowercase().contains(q) ||
                        t.artist?.lowercase()?.contains(q) == true ||
                        t.album?.lowercase()?.contains(q) == true ||
                        t.filename.lowercase().contains(q) ||
                        t.folder.lowercase().contains(q)
                }
                .sortedWith(cmp)
                .toList()
        }
    }

    val pageTrackListState = if (isCurrentPage) listState else rememberLazyListState()
    val pageFolderListState = if (isCurrentPage) folderListState else rememberLazyListState()

    Box(Modifier.fillMaxSize()) {
        when {
            uiState.scanning -> ScanningStateView(s.scanningLibrary)
            pageFolderView && pageOpenFolder == null -> {
                if (pageFolders.isEmpty()) {
                    EmptyStateView(
                        iconRes = if (uiState.query.isNotBlank()) R.drawable.ic_search else R.drawable.ic_folder,
                        message = if (uiState.query.isNotBlank()) {
                            s.noSearchResults(uiState.query)
                        } else {
                            s.noMatchingTracks
                        },
                        actionLabel = if (uiState.query.isNotBlank()) s.clearSearchLabel else null,
                        onAction = if (uiState.query.isNotBlank()) onClearQuery else null,
                    )
                } else {
                    LazyColumn(
                        state = pageFolderListState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 6.dp, bottom = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        items(pageFolders, key = { it.name }) { folder ->
                            val activeTrack = uiState.activeTrack
                            val isActiveFolder = activeTrack != null &&
                                activeTrack.folder.isNotEmpty() &&
                                activeTrack.folder == folder.name &&
                                activeTrack.id in folder.trackIds
                            val folderIsPlaying = isActiveFolder && uiState.playback.isPlaying
                            val folderBg by animateColorAsState(
                                targetValue = if (isActiveFolder) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.68f)
                                },
                                label = "folderCardBg",
                            )
                            val folderBorder by animateColorAsState(
                                targetValue = if (isActiveFolder) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.78f)
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f)
                                },
                                label = "folderCardBorder",
                            )
                            GlassCard(
                                onClick = { onOpenFolder(folder.name) },
                                containerColor = folderBg,
                                borderColor = folderBorder,
                                borderWidth = if (isActiveFolder) 1.3.dp else 0.6.dp,
                                modifier = Modifier.testTag("folder_row_${folder.name}"),
                            ) {
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                                        Box(
                                            Modifier
                                                .size(46.dp)
                                                .clip(MaterialTheme.shapes.medium)
                                                .background(
                                                    if (isActiveFolder) MaterialTheme.colorScheme.primary
                                                    else MaterialTheme.colorScheme.primaryContainer
                                                ),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                painterResource(R.drawable.ic_folder),
                                                contentDescription = null,
                                                tint = if (isActiveFolder) MaterialTheme.colorScheme.onPrimary
                                                else MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.size(22.dp),
                                            )
                                        }
                                        if (isActiveFolder) {
                                            Box(
                                                Modifier
                                                    .align(Alignment.BottomEnd)
                                                    .size(20.dp)
                                                    .clip(CircleShape)
                                                    .background(MaterialTheme.colorScheme.tertiary)
                                                    .border(1.5.dp, MaterialTheme.colorScheme.surface, CircleShape),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Icon(
                                                    painterResource(
                                                        if (folderIsPlaying) R.drawable.ic_pause
                                                        else R.drawable.ic_play_arrow
                                                    ),
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onTertiary,
                                                    modifier = Modifier.size(12.dp),
                                                )
                                            }
                                        }
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            folder.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = if (isActiveFolder) FontWeight.Bold else FontWeight.SemiBold,
                                            color = if (isActiveFolder) MaterialTheme.colorScheme.onPrimaryContainer
                                            else MaterialTheme.colorScheme.onSurface,
                                            softWrap = true,
                                        )
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            "${s.tracksUnit(folder.trackCount)} · ${formatDuration(folder.totalDurationMs)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (isActiveFolder) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.80f)
                                            else MaterialTheme.colorScheme.onSurfaceVariant,
                                            softWrap = true,
                                        )
                                        val folderActiveTitle = if (isActiveFolder) activeTrack?.title else null
                                        if (folderActiveTitle != null) {
                                            Spacer(Modifier.height(3.dp))
                                            Text(
                                                "♪ $folderActiveTitle",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.primary,
                                                softWrap = true,
                                            )
                                        }
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    if (isActiveFolder) {
                                        Box(
                                            Modifier
                                                .size(34.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.primary),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                painterResource(
                                                    if (folderIsPlaying) R.drawable.ic_pause
                                                    else R.drawable.ic_play_arrow
                                                ),
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onPrimary,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    } else {
                                        Icon(
                                            painterResource(R.drawable.ic_play_arrow),
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            pageTracks.isNullOrEmpty() -> {
                val isFavTab = pageColl.id == CollectionRepository.FAVORITES_ID
                val isFeedTab = pageFeedRule != null
                val msg = when {
                    uiState.query.isNotBlank() -> s.noSearchResults(uiState.query)
                    isFeedTab -> if (pageFeedSyncing) s.feeds.refreshingLabel else s.feeds.feedEmptyMessage
                    uiState.tracks.isNullOrEmpty() -> s.noAudioFound
                    isFavTab -> s.noFavoritesYet
                    pageIsTrash -> s.trashEmpty
                    pageOpenFolder != null -> s.noTracksInFolder(pageOpenFolder)
                    else -> s.noMatchingTracks
                }
                val emptyIcon = when {
                    uiState.query.isNotBlank() -> R.drawable.ic_search
                    isFeedTab -> R.drawable.ic_playlist
                    isFavTab -> R.drawable.ic_favorite_border
                    pageIsTrash -> R.drawable.ic_delete
                    pageOpenFolder != null -> R.drawable.ic_folder
                    else -> R.drawable.ic_playlist
                }
                Column(Modifier.fillMaxSize()) {
                    if (pageFeedSub != null) {
                        FeedStatusBanner(
                            subscription = pageFeedSub,
                            isSyncing = pageFeedSyncing,
                            onRefresh = { onRefreshFeed(pageFeedSub.id) },
                            onEdit = { onEditFeedCollection(pageColl) },
                        )
                    }
                    if (pageFolderView && pageOpenFolder != null) {
                        OpenFolderHeader(
                            folderName = pageOpenFolder,
                            trackCount = 0,
                            onBack = { onOpenFolder(null) },
                        )
                    }
                    EmptyStateView(
                        iconRes = emptyIcon,
                        message = msg,
                        actionLabel = when {
                            uiState.query.isNotBlank() -> s.clearSearchLabel
                            isFeedTab && !pageFeedSyncing -> s.feeds.refreshNowBtn
                            else -> null
                        },
                        onAction = when {
                            uiState.query.isNotBlank() -> onClearQuery
                            isFeedTab && !pageFeedSyncing -> { { onRefreshFeed(pageFeedRule.feedId) } }
                            else -> null
                        },
                    )
                }
            }
            else -> {
                Column(Modifier.fillMaxSize()) {
                    if (pageFeedSub != null) {
                        FeedStatusBanner(
                            subscription = pageFeedSub,
                            isSyncing = pageFeedSyncing,
                            onRefresh = { onRefreshFeed(pageFeedSub.id) },
                            onEdit = { onEditFeedCollection(pageColl) },
                        )
                    }
                    if (pageFolderView && pageOpenFolder != null) {
                        OpenFolderHeader(
                            folderName = pageOpenFolder,
                            trackCount = pageTracks.size,
                            onBack = { onOpenFolder(null) },
                        )
                    }

                    Box(Modifier.fillMaxWidth().weight(1f)) {
                        val sections = remember(pageTracks, pageSortMode) {
                            if (pageSortMode in setOf(SortMode.RECENT, SortMode.DURATION, SortMode.SIZE)) {
                                emptyList()
                            } else {
                                val keyOf: (Track) -> Char = when (pageSortMode) {
                                    SortMode.TITLE -> { t -> t.title.firstOrNull()?.uppercaseChar() ?: '#' }
                                    SortMode.ARTIST -> { t -> (t.artist ?: "").firstOrNull()?.uppercaseChar() ?: '#' }
                                    SortMode.ALBUM -> { t -> (t.album ?: "").firstOrNull()?.uppercaseChar() ?: '#' }
                                    SortMode.FILENAME -> { t -> t.filename.ifBlank { t.title }.firstOrNull()?.uppercaseChar() ?: '#' }
                                    SortMode.FOLDER -> { t -> t.folder.firstOrNull()?.uppercaseChar() ?: '#' }
                                    else -> { _ -> '#' }
                                }
                                val firsts = LinkedHashMap<Char, Int>()
                                pageTracks.forEachIndexed { idx, t ->
                                    val c = keyOf(t)
                                    if (!firsts.containsKey(c)) firsts[c] = idx
                                }
                                firsts.entries
                                    .sortedWith(compareBy({ if (it.key == '#') 0 else 1 }, { it.key }))
                                    .map { it.key.toString() to it.value }
                            }
                        }
                        var bubbleLetter by remember { mutableStateOf<String?>(null) }
                        val disp = uiState.listDisplayPrefs

                        LazyColumn(
                            state = pageTrackListState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = 10.dp,
                                end = if (sections.isEmpty()) 10.dp else 28.dp,
                                top = 6.dp,
                                bottom = 18.dp,
                            ),
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            items(pageTracks, key = { it.id }) { t ->
                                val isActive = t.id == uiState.playback.trackId
                                val durationText = remember(t.durationMs, disp.showDuration) {
                                    if (disp.showDuration && t.durationMs > 0L) formatDuration(t.durationMs) else null
                                }
                                val subtitle = remember(t, disp, pageFeedRule) {
                                    buildList {
                                        if (disp.showArtist && !t.artist.isNullOrBlank()) add(t.artist)
                                        if (disp.showAlbum && !t.album.isNullOrBlank()) add(t.album)
                                        if (disp.showFolder && t.folder.isNotBlank() && pageFeedRule == null) add(t.folder)
                                        if (disp.showFilename && t.filename.isNotBlank()) add(t.filename)
                                        if (disp.showSize && t.sizeBytes > 0L) add(formatFileSize(t.sizeBytes))
                                    }.joinToString(" · ")
                                }
                                GlassTrackRow(
                                    title = t.title,
                                    subtitle = subtitle,
                                    isFavorite = t.id in uiState.favorites,
                                    onFavClick = { onToggleFavorite(t) },
                                    onFavLongClick = { onFavoriteLongClick(t) },
                                    onDeleteClick = {
                                        if (pageIsTrash) onPermanentDeleteRequest(t) else onDeleteRequest(t)
                                    },
                                    deleteIsPermanent = pageIsTrash,
                                    restoreMode = pageIsTrash,
                                    onRestoreClick = { onRestoreRequest(t) },
                                    onClick = {
                                        if (selectionMode) {
                                            val next = if (t.id in selectedIds) selectedIds - t.id else selectedIds + t.id
                                            onUpdateSelection(next.isNotEmpty(), next)
                                        } else {
                                            onTrackClick(t)
                                        }
                                    },
                                    onLongClick = {
                                        if (!selectionMode) {
                                            onUpdateSelection(true, setOf(t.id))
                                        } else {
                                            val next = if (t.id in selectedIds) selectedIds - t.id else selectedIds + t.id
                                            onUpdateSelection(next.isNotEmpty(), next)
                                        }
                                    },
                                    isActive = isActive,
                                    isPlaying = isActive && uiState.playback.isPlaying,
                                    isSelected = t.id in selectedIds,
                                    selectionMode = selectionMode,
                                    track = t,
                                    showAlbumArt = disp.showAlbumArt,
                                    savedPositionMs = uiState.savedPositions[t.id] ?: 0L,
                                    durationText = durationText,
                                    wrapText = disp.wrapText,
                                )
                            }
                        }

                        AlphabetIndex(
                            sections = sections,
                            onLetterSelected = { index -> scope.launch { pageTrackListState.scrollToItem(index) } },
                            onLetterChange = { bubbleLetter = it },
                            modifier = Modifier.align(Alignment.CenterEnd),
                        )

                        androidx.compose.animation.AnimatedVisibility(
                            visible = bubbleLetter != null,
                            enter = fadeIn() + scaleIn(initialScale = 0.8f),
                            exit = fadeOut() + scaleOut(targetScale = 0.8f),
                            modifier = Modifier.align(Alignment.Center),
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shadowElevation = 10.dp,
                                border = BorderStroke(
                                    1.5.dp,
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                                ),
                                modifier = Modifier.size(74.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        bubbleLetter.orEmpty(),
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        fontSize = 32.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun FeedStatusBanner(
    subscription: FeedSubscription,
    isSyncing: Boolean,
    onRefresh: () -> Unit,
    onEdit: () -> Unit,
) {
    val s = LocalStrings.current
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.65f),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            width = 0.8.dp,
            color = if (!subscription.lastError.isNullOrBlank() && !isSyncing) {
                MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
            },
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 4.dp)
            .testTag("feed_status_banner_${subscription.id}"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
            ) {
                Text(
                    text = s.feeds.sourceBadge(subscription.sourceType),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                )
            }
            Column(Modifier.weight(1f)) {
                val syncLabel = if (isSyncing) {
                    s.feeds.refreshingLabel
                } else {
                    s.feeds.formatSyncAge(subscription.lastSuccessMs)
                }
                Text(
                    text = syncLabel,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val err = subscription.lastError
                if (!err.isNullOrBlank() && !isSyncing) {
                    Text(
                        text = s.feeds.feedSyncErrorNote(err),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            IconButton(
                onClick = onEdit,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("feed_banner_edit_btn"),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_edit),
                    contentDescription = s.editTabLabel,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
            IconButton(
                onClick = onRefresh,
                enabled = !isSyncing,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("feed_banner_refresh_btn"),
            ) {
                if (isSyncing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                    )
                } else {
                    Icon(
                        painter = painterResource(R.drawable.ic_replay),
                        contentDescription = s.feeds.refreshNowBtn,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

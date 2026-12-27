package ir.mariaplayer.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.media3.session.MediaController
import ir.mariaplayer.MariaUiState
import ir.mariaplayer.R
import ir.mariaplayer.data.Collection
import ir.mariaplayer.data.CollectionRepository
import ir.mariaplayer.data.CollectionRule
import ir.mariaplayer.data.SortMode
import ir.mariaplayer.data.Track
import ir.mariaplayer.feeds.PlaylistBuilderMode
import ir.mariaplayer.feeds.PodcastDirectoryEntry
import ir.mariaplayer.i18n.LocalStrings
import ir.mariaplayer.playback.LocalPlaybackRepository
import ir.mariaplayer.playback.NowPlayingBar
import ir.mariaplayer.playback.NowPlayingSidePanel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    uiState: MariaUiState,
    listState: LazyListState,
    folderListState: LazyListState,
    controller: MediaController?,
    snackbarHostState: SnackbarHostState,
    onSortChange: (SortMode) -> Unit,
    onToggleSortDirection: () -> Unit,
    onQueryChange: (String) -> Unit,
    onToggleFolderView: (Boolean) -> Unit,
    onOpenFolder: (String?) -> Unit,
    onShuffleClick: () -> Unit,
    onTrackClick: (Track) -> Unit,
    onOpenDisplayOptions: () -> Unit,
    onOpenManageTabs: () -> Unit,
    onOpenLanguagePicker: () -> Unit,
    onLyricsClick: () -> Unit,
    onDismissLyricsAlert: () -> Unit,
    onSelfTestClick: () -> Unit,
    onNowPlayingExpand: () -> Unit,
    onSelectCollection: (Collection) -> Unit,
    onAddCollection: () -> Unit,
    onLongPressCollection: (Collection) -> Unit,
    onDeleteRequest: (Track) -> Unit,
    onPermanentDeleteRequest: (Track) -> Unit,
    onRestoreRequest: (Track) -> Unit,
    onRestoreAll: () -> Unit,
    onEmptyTrash: () -> Unit,
    onBulkTrash: (List<Long>) -> Unit,
    onToggleFavorite: (Track) -> Unit,
    onFavoriteLongClick: (Track) -> Unit,
    onActiveTrackFavoriteClick: (Track) -> Unit,
    onActiveTrackFavoriteLongClick: (Track) -> Unit,
    onShareTracks: (List<Track>) -> Unit,
    autoPlayArmed: Boolean = false,
    onOpenAutoPlayHub: () -> Unit = {},
    onOpenCarMode: () -> Unit = {},
    onOpenPlaylistBuilder: (PlaylistBuilderMode) -> Unit = {},
    onPlaySearchTracks: (List<Track>, Track) -> Unit = { _, t -> onTrackClick(t) },
    onSubscribeDirectoryEntry: (PodcastDirectoryEntry) -> Unit = {},
    onOpenFeedCollectionById: (String) -> Unit = {},
    onRefreshFeed: (String) -> Unit = {},
    onEditFeedCollection: (Collection) -> Unit = {},
) {
    val s = LocalStrings.current
    var selectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var showBulkDeleteDialog by remember { mutableStateOf(false) }
    var showEmptyTrashDialog by remember { mutableStateOf(false) }
    var showBulkAddDialog by remember { mutableStateOf(false) }
    var searchActive by rememberSaveable { mutableStateOf(false) }
    var localQuery by rememberSaveable { mutableStateOf(uiState.query) }
    var showAbout by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()
    val visible = uiState.visibleTracks
    val isTrashTab = uiState.selectedCollectionId == CollectionRepository.TRASH_ID

    val trashedCount = remember(uiState.tracks, uiState.trashedIds) {
        uiState.tracks?.count { it.id in uiState.trashedIds } ?: uiState.trashedIds.size
    }

    if (showEmptyTrashDialog) {
        AlertDialog(
            onDismissRequest = { showEmptyTrashDialog = false },
            title = { Text(s.emptyTrashTitle) },
            text = { Text(s.emptyTrashBody(trashedCount)) },
            confirmButton = {
                TextButton(onClick = {
                    showEmptyTrashDialog = false
                    onEmptyTrash()
                }) { Text(s.emptyTrashAction, color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showEmptyTrashDialog = false }) { Text(s.cancelLabel) }
            },
        )
    }

    if (showBulkDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showBulkDeleteDialog = false },
            title = { Text(s.bulkTrashTitle(selectedIds.size)) },
            text = { Text(s.bulkTrashBody) },
            confirmButton = {
                TextButton(onClick = {
                    val ids = visible?.filter { it.id in selectedIds }?.map { it.id } ?: emptyList()
                    onBulkTrash(ids)
                    selectionMode = false
                    selectedIds = emptySet()
                    showBulkDeleteDialog = false
                }) { Text(s.moveAction) }
            },
            dismissButton = {
                TextButton(onClick = { showBulkDeleteDialog = false }) { Text(s.cancelLabel) }
            },
        )
    }

    if (showBulkAddDialog) {
        val selectedTracks = visible?.filter { it.id in selectedIds } ?: emptyList()
        if (selectedTracks.isNotEmpty()) {
            AddToPlaylistSheet(
                tracks = selectedTracks,
                workScope = scope,
                allTracks = uiState.tracks,
                trashedIds = uiState.trashedIds,
                sourceCollectionId = uiState.selectedCollectionId,
            ) {
                showBulkAddDialog = false
                selectionMode = false
                selectedIds = emptySet()
            }
        } else {
            showBulkAddDialog = false
        }
    }

    if (showAbout) {
        AboutDialog { showAbout = false }
    }

    val searchFocusRequester = remember { FocusRequester() }
    LaunchedEffect(searchActive) {
        if (searchActive) searchFocusRequester.requestFocus()
    }

    BackHandler(enabled = searchActive) {
        searchActive = false
        localQuery = ""
        onQueryChange("")
    }

    BackHandler(enabled = selectionMode) {
        selectionMode = false
        selectedIds = emptySet()
    }

    BackHandler(enabled = !searchActive && uiState.folderViewEnabled && uiState.openFolderName != null) {
        onOpenFolder(null)
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .background(
                Brush.verticalGradient(
                    listOf(
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                        Color.Transparent,
                        Color.Transparent,
                    )
                )
            ),
    ) {
        val isLandscape = maxWidth > maxHeight && maxWidth >= 540.dp
        val repoState = LocalPlaybackRepository.current?.state?.collectAsState()?.value
        val hasActivePlayer = controller != null && !repoState?.title.isNullOrEmpty()
        val appBarHeight = if (isLandscape) 52.dp else TopAppBarDefaults.TopAppBarExpandedHeight

        Scaffold(
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onBackground,
            contentWindowInsets = WindowInsets.safeDrawing,
            topBar = {
                LibraryTopBar(
                    uiState = uiState,
                    appBarHeight = appBarHeight,
                    selectionMode = selectionMode,
                    selectedIds = selectedIds,
                    visible = visible,
                    isTrashTab = isTrashTab,
                    searchActive = searchActive,
                    localQuery = localQuery,
                    searchFocusRequester = searchFocusRequester,
                    autoPlayArmed = autoPlayArmed,
                    onExitSelectionMode = {
                        selectionMode = false
                        selectedIds = emptySet()
                    },
                    onToggleSelectAll = {
                        if (!visible.isNullOrEmpty()) {
                            val allSelected = selectedIds.size >= visible.size
                            selectedIds = if (allSelected) emptySet() else visible.mapTo(HashSet()) { it.id }
                        }
                    },
                    onBulkDelete = { showBulkDeleteDialog = true },
                    onBulkAddToPlaylist = { showBulkAddDialog = true },
                    onShareSelected = {
                        val selected = visible?.filter { it.id in selectedIds } ?: emptyList()
                        if (selected.isNotEmpty()) {
                            onShareTracks(selected)
                            selectionMode = false
                            selectedIds = emptySet()
                        }
                    },
                    onOpenAbout = { showAbout = true },
                    onOpenSearch = { searchActive = true },
                    onCloseSearch = {
                        searchActive = false
                        localQuery = ""
                        onQueryChange("")
                    },
                    onSearchInputChange = { next ->
                        localQuery = next
                        onQueryChange(next)
                    },
                    onToggleFolderView = onToggleFolderView,
                    onSortChange = onSortChange,
                    onToggleSortDirection = onToggleSortDirection,
                    onShuffleClick = onShuffleClick,
                    onOpenAutoPlayHub = onOpenAutoPlayHub,
                    onOpenCarMode = onOpenCarMode,
                    onOpenPlaylistBuilder = onOpenPlaylistBuilder,
                    onOpenDisplayOptions = onOpenDisplayOptions,
                    onOpenManageTabs = onOpenManageTabs,
                    onOpenLanguagePicker = onOpenLanguagePicker,
                    onSelfTestClick = onSelfTestClick,
                )
            },
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!isLandscape) {
                    val activeTrack = uiState.activeTrack
                    NowPlayingBar(
                        controller = controller,
                        onLyricsClick = onLyricsClick,
                        onExpand = onNowPlayingExpand,
                        activeArt = uiState.activeArt,
                        isFavorite = activeTrack?.id?.let { it in uiState.favorites } == true,
                        onFavoriteClick = activeTrack?.let { t -> { onActiveTrackFavoriteClick(t) } },
                        onFavoriteLongClick = activeTrack?.let { t -> { onActiveTrackFavoriteLongClick(t) } },
                        onShareClick = activeTrack?.let { t -> { onShareTracks(listOf(t)) } },
                        onDeleteClick = activeTrack?.let { t -> { onDeleteRequest(t) } },
                    )
                }
            },
        ) { inner ->
            val selectedCollIdx = remember(uiState.collections, uiState.selectedCollectionId) {
                uiState.collections.indexOfFirst { it.id == uiState.selectedCollectionId }.coerceAtLeast(0)
            }
            val pagerState = rememberPagerState(
                initialPage = selectedCollIdx,
                pageCount = { uiState.collections.size.coerceAtLeast(1) },
            )
            var syncedCollectionId by remember { mutableStateOf(uiState.selectedCollectionId) }
            var pagerInitialized by remember { mutableStateOf(false) }

            LaunchedEffect(uiState.selectedCollectionId, uiState.collections) {
                if (uiState.collections.isEmpty()) return@LaunchedEffect
                val targetIdx = uiState.collections.indexOfFirst { it.id == uiState.selectedCollectionId }
                if (targetIdx < 0) return@LaunchedEffect
                if (!pagerInitialized || uiState.selectedCollectionId != syncedCollectionId) {
                    syncedCollectionId = uiState.selectedCollectionId
                    if (!pagerInitialized || !uiState.navRestored) {
                        pagerState.scrollToPage(targetIdx)
                    } else if (pagerState.currentPage != targetIdx) {
                        pagerState.animateScrollToPage(targetIdx)
                    }
                    pagerInitialized = true
                }
            }

            LaunchedEffect(pagerState, uiState.collections) {
                snapshotFlow { pagerState.settledPage }.collect { page ->
                    val coll = uiState.collections.getOrNull(page) ?: return@collect
                    if (coll.id != syncedCollectionId) {
                        syncedCollectionId = coll.id
                        onSelectCollection(coll)
                    }
                }
            }

            val clearSearchFn: () -> Unit = {
                localQuery = ""
                onQueryChange("")
            }

            val listContentBlock: @Composable (Modifier) -> Unit = { listContainerModifier ->
                Box(listContainerModifier.fillMaxWidth()) {
                    if (searchActive && localQuery.isNotBlank()) {
                        UnifiedHomeSearchResultsView(
                            query = localQuery,
                            uiState = uiState,
                            onPlayLocalTrack = onPlaySearchTracks,
                            onToggleFavorite = onToggleFavorite,
                            onFavoriteLongClick = onFavoriteLongClick,
                            onDeleteRequest = onDeleteRequest,
                            onSubscribeEntry = { entry ->
                                onSubscribeDirectoryEntry(entry)
                                searchActive = false
                                clearSearchFn()
                            },
                            onOpenExistingFeedTab = { colId ->
                                onOpenFeedCollectionById(colId)
                                searchActive = false
                                clearSearchFn()
                            },
                            onClearSearch = clearSearchFn,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else if (uiState.collections.isEmpty()) {
                        val fallbackColl = Collection(
                            id = uiState.selectedCollectionId,
                            label = s.allTabLabel,
                            rule = CollectionRule.All,
                        )
                        CollectionPageContent(
                            pageColl = fallbackColl,
                            isCurrentPage = true,
                            uiState = uiState,
                            listState = listState,
                            folderListState = folderListState,
                            selectionMode = selectionMode,
                            selectedIds = selectedIds,
                            onUpdateSelection = { mode, ids ->
                                selectionMode = mode
                                selectedIds = ids
                            },
                            onClearQuery = clearSearchFn,
                            onOpenFolder = onOpenFolder,
                            onTrackClick = onTrackClick,
                            onDeleteRequest = onDeleteRequest,
                            onPermanentDeleteRequest = onPermanentDeleteRequest,
                            onRestoreRequest = onRestoreRequest,
                            onToggleFavorite = onToggleFavorite,
                            onFavoriteLongClick = onFavoriteLongClick,
                            onRefreshFeed = onRefreshFeed,
                            onEditFeedCollection = onEditFeedCollection,
                        )
                    } else {
                        HorizontalPager(
                            state = pagerState,
                            userScrollEnabled = !selectionMode,
                            key = { page -> uiState.collections.getOrNull(page)?.id ?: page },
                            modifier = Modifier.fillMaxSize(),
                        ) { page ->
                            val pageColl = uiState.collections.getOrNull(page)
                            if (pageColl != null) {
                                CollectionPageContent(
                                    pageColl = pageColl,
                                    isCurrentPage = pageColl.id == uiState.selectedCollectionId,
                                    uiState = uiState,
                                    listState = listState,
                                    folderListState = folderListState,
                                    selectionMode = selectionMode,
                                    selectedIds = selectedIds,
                                    onUpdateSelection = { mode, ids ->
                                        selectionMode = mode
                                        selectedIds = ids
                                    },
                                    onClearQuery = clearSearchFn,
                                    onOpenFolder = onOpenFolder,
                                    onTrackClick = onTrackClick,
                                    onDeleteRequest = onDeleteRequest,
                                    onPermanentDeleteRequest = onPermanentDeleteRequest,
                                    onRestoreRequest = onRestoreRequest,
                                    onToggleFavorite = onToggleFavorite,
                                    onFavoriteLongClick = onFavoriteLongClick,
                                    onRefreshFeed = onRefreshFeed,
                                    onEditFeedCollection = onEditFeedCollection,
                                )
                            }
                        }
                    }

                    val hasAlphaIndex = !searchActive && uiState.sortMode !in setOf(
                        SortMode.RECENT, SortMode.DURATION, SortMode.SIZE
                    ) && (!uiState.folderViewEnabled || uiState.openFolderName != null) && !visible.isNullOrEmpty()
                    androidx.compose.animation.AnimatedVisibility(
                        visible = uiState.lyricsAlert != null,
                        enter = fadeIn(),
                        exit = fadeOut(),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = if (hasAlphaIndex) 34.dp else 14.dp, bottom = 12.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.96f),
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            border = BorderStroke(
                                1.dp,
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.4f),
                            ),
                            shadowElevation = 6.dp,
                            tonalElevation = 4.dp,
                            onClick = onLyricsClick,
                            modifier = Modifier.testTag("lyrics_found_pill"),
                        ) {
                            Row(
                                Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    painterResource(R.drawable.ic_lyrics),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    s.lyricsFoundPill,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                IconButton(
                                    onClick = onDismissLyricsAlert,
                                    modifier = Modifier.minimumInteractiveComponentSize(),
                                ) {
                                    Icon(
                                        painterResource(R.drawable.ic_close),
                                        contentDescription = s.closeLabel,
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.7f),
                                        modifier = Modifier.size(14.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (isLandscape) {
                Row(
                    Modifier
                        .fillMaxSize()
                        .padding(inner),
                ) {
                    if (hasActivePlayer) {
                        Column(Modifier.weight(1.35f).fillMaxHeight()) {
                            if (!searchActive) {
                                CollectionBar(
                                    collections = uiState.collections,
                                    selectedId = uiState.selectedCollectionId,
                                    onSelect = onSelectCollection,
                                    onAdd = onAddCollection,
                                    onLongPress = onLongPressCollection,
                                    onManageTabs = onOpenManageTabs,
                                    counts = uiState.collectionCounts,
                                )
                                if (isTrashTab && !visible.isNullOrEmpty()) {
                                    TrashBanner(onRestoreAll = onRestoreAll, onEmptyTrash = { showEmptyTrashDialog = true })
                                }
                            }
                            listContentBlock(Modifier.weight(1f))
                        }

                        Box(
                            Modifier
                                .fillMaxHeight()
                                .width(1.dp)
                                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                        )

                        val activeTrack = uiState.activeTrack
                        NowPlayingSidePanel(
                            controller = controller,
                            onLyricsClick = onLyricsClick,
                            onExpand = onNowPlayingExpand,
                            activeArt = uiState.activeArt,
                            isFavorite = activeTrack?.id?.let { it in uiState.favorites } == true,
                            onFavoriteClick = activeTrack?.let { t -> { onActiveTrackFavoriteClick(t) } },
                            onFavoriteLongClick = activeTrack?.let { t -> { onActiveTrackFavoriteLongClick(t) } },
                            onShareClick = activeTrack?.let { t -> { onShareTracks(listOf(t)) } },
                            onDeleteClick = activeTrack?.let { t -> { onDeleteRequest(t) } },
                            modifier = Modifier.weight(0.90f).fillMaxHeight(),
                        )
                    } else {
                        if (!searchActive) {
                            CollectionSidePanel(
                                collections = uiState.collections,
                                selectedId = uiState.selectedCollectionId,
                                onSelect = onSelectCollection,
                                onAdd = onAddCollection,
                                onLongPress = onLongPressCollection,
                                onManageTabs = onOpenManageTabs,
                                counts = uiState.collectionCounts,
                                modifier = Modifier
                                    .weight(0.66f)
                                    .widthIn(min = 190.dp, max = 260.dp)
                                    .fillMaxHeight(),
                            )

                            Box(
                                Modifier
                                    .fillMaxHeight()
                                    .width(1.dp)
                                    .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                            )
                        }

                        Column(Modifier.weight(1.34f).fillMaxHeight()) {
                            if (!searchActive && isTrashTab && !visible.isNullOrEmpty()) {
                                TrashBanner(onRestoreAll = onRestoreAll, onEmptyTrash = { showEmptyTrashDialog = true })
                            }
                            listContentBlock(Modifier.weight(1f))
                        }
                    }
                }
            } else {
                Column(
                    Modifier
                        .fillMaxSize()
                        .padding(inner)
                        .widthIn(max = 720.dp)
                        .align(Alignment.Center),
                ) {
                    if (!searchActive) {
                        CollectionBar(
                            collections = uiState.collections,
                            selectedId = uiState.selectedCollectionId,
                            onSelect = onSelectCollection,
                            onAdd = onAddCollection,
                            onLongPress = onLongPressCollection,
                            onManageTabs = onOpenManageTabs,
                            counts = uiState.collectionCounts,
                        )

                        if (isTrashTab && !visible.isNullOrEmpty()) {
                            TrashBanner(onRestoreAll = onRestoreAll, onEmptyTrash = { showEmptyTrashDialog = true })
                        }
                    }

                    listContentBlock(Modifier.weight(1f))
                }
            }
        }
    }
}

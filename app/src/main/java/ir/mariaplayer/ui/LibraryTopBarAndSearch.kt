package ir.mariaplayer.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ir.mariaplayer.MariaUiState
import ir.mariaplayer.R
import ir.mariaplayer.data.SortMode
import ir.mariaplayer.data.Track
import ir.mariaplayer.feeds.CatalogLanguage
import ir.mariaplayer.feeds.FeedRepository
import ir.mariaplayer.feeds.NetworkStatus
import ir.mariaplayer.feeds.PlaylistBuilderMode
import ir.mariaplayer.feeds.PodcastDirectoryEntry
import ir.mariaplayer.feeds.UnifiedSearchCoordinator
import ir.mariaplayer.feeds.UnifiedSearchScope
import ir.mariaplayer.i18n.LocalStrings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LibraryTopBar(
    uiState: MariaUiState,
    appBarHeight: Dp,
    selectionMode: Boolean,
    selectedIds: Set<Long>,
    visible: List<Track>?,
    isTrashTab: Boolean,
    searchActive: Boolean,
    localQuery: String,
    searchFocusRequester: FocusRequester,
    autoPlayArmed: Boolean,
    onExitSelectionMode: () -> Unit,
    onToggleSelectAll: () -> Unit,
    onBulkDelete: () -> Unit,
    onBulkAddToPlaylist: () -> Unit,
    onShareSelected: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenSearch: () -> Unit,
    onCloseSearch: () -> Unit,
    onSearchInputChange: (String) -> Unit,
    onToggleFolderView: (Boolean) -> Unit,
    onSortChange: (SortMode) -> Unit,
    onToggleSortDirection: () -> Unit,
    onShuffleClick: () -> Unit,
    onOpenAutoPlayHub: () -> Unit,
    onOpenCarMode: () -> Unit,
    onOpenPlaylistBuilder: (PlaylistBuilderMode) -> Unit,
    onOpenDisplayOptions: () -> Unit,
    onOpenManageTabs: () -> Unit,
    onOpenLanguagePicker: () -> Unit,
    onSelfTestClick: () -> Unit,
) {
    val s = LocalStrings.current
    val keyboardController = LocalSoftwareKeyboardController.current
    var sortMenuOpen by remember { mutableStateOf(false) }
    var toolsMenuOpen by remember { mutableStateOf(false) }

    if (selectionMode) {
        TopAppBar(
            expandedHeight = appBarHeight,
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = Color.Transparent,
                navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
                titleContentColor = MaterialTheme.colorScheme.onSurface,
                actionIconContentColor = MaterialTheme.colorScheme.onSurface,
            ),
            title = {
                Text(
                    s.selectedCount(selectedIds.size),
                    color = MaterialTheme.colorScheme.onSurface,
                )
            },
            navigationIcon = {
                IconButton(onClick = onExitSelectionMode) {
                    Icon(
                        painterResource(R.drawable.ic_close),
                        s.cancelLabel,
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
            },
            actions = {
                if (!visible.isNullOrEmpty()) {
                    val allSelected = selectedIds.size >= visible.size
                    IconButton(
                        onClick = onToggleSelectAll,
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_check),
                            s.selectAllLabel,
                            tint = if (allSelected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                IconButton(
                    onClick = onBulkDelete,
                    modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                    Icon(
                        painterResource(R.drawable.ic_delete),
                        s.deleteLabel,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp),
                    )
                }
                IconButton(
                    onClick = onBulkAddToPlaylist,
                    modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                    Icon(
                        painterResource(R.drawable.ic_playlist),
                        s.moveToPlaylistTitle,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp),
                    )
                }
                IconButton(
                    onClick = onShareSelected,
                    modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                    Icon(
                        painterResource(R.drawable.ic_share),
                        s.shareDesc,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp),
                    )
                }
            },
        )
    } else {
        TopAppBar(
            expandedHeight = appBarHeight,
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = Color.Transparent,
                navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
                titleContentColor = MaterialTheme.colorScheme.onSurface,
                actionIconContentColor = MaterialTheme.colorScheme.onSurface,
            ),
            navigationIcon = {
                if (searchActive) {
                    IconButton(
                        onClick = {
                            onCloseSearch()
                            keyboardController?.hide()
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("close_search_button"),
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_arrow_back),
                            s.closeSearchDesc,
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                } else {
                    IconButton(
                        onClick = onOpenAbout,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("about_logo_button"),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Image(
                                painter = painterResource(R.drawable.ic_launcher_foreground),
                                contentDescription = s.aboutMenu,
                                modifier = Modifier.size(32.dp),
                            )
                        }
                    }
                }
            },
            title = {
                if (searchActive) {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        border = BorderStroke(
                            1.dp,
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(end = 10.dp)
                            .height(44.dp),
                    ) {
                        Row(
                            Modifier
                                .fillMaxSize()
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_search),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Box(
                                modifier = Modifier.weight(1f),
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                if (localQuery.isEmpty()) {
                                    Text(
                                        s.feeds.unifiedSearchHint,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                BasicTextField(
                                    value = localQuery,
                                    onValueChange = onSearchInputChange,
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                    keyboardActions = KeyboardActions(
                                        onSearch = { keyboardController?.hide() }
                                    ),
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                                        color = MaterialTheme.colorScheme.onSurface,
                                    ),
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .focusRequester(searchFocusRequester)
                                        .testTag("search_input"),
                                )
                            }
                            if (localQuery.isNotEmpty()) {
                                IconButton(
                                    onClick = { onSearchInputChange("") },
                                    modifier = Modifier.minimumInteractiveComponentSize(),
                                ) {
                                    Icon(
                                        painterResource(R.drawable.ic_close),
                                        contentDescription = s.clearSearchLabel,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Column {
                        Text(
                            s.appName,
                            color = MaterialTheme.colorScheme.onSurface,
                            style = MaterialTheme.typography.titleMedium,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val sub = if (uiState.folderViewEnabled && uiState.openFolderName == null) {
                            s.foldersHeader(uiState.folderItems.size)
                        } else {
                            s.tracksCount(visible?.size ?: 0)
                        }
                        Text(
                            sub,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            },
            actions = {
                if (!searchActive) {
                    val iconSz = Modifier.size(20.dp)
                    if (!uiState.scanning && !isTrashTab) {
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .width(40.dp)
                                .clip(CircleShape)
                                .clickable { onToggleFolderView(!uiState.folderViewEnabled) }
                                .testTag("folder_view_toggle"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (uiState.folderViewEnabled) {
                                            MaterialTheme.colorScheme.primaryContainer
                                        } else {
                                            Color.Transparent
                                        }
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    painterResource(R.drawable.ic_folder),
                                    contentDescription = s.folderViewToggleDesc,
                                    tint = if (uiState.folderViewEnabled) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    modifier = iconSz,
                                )
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .width(40.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onOpenSearch)
                            .testTag("search_button"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_search),
                            s.searchDesc,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = iconSz,
                        )
                    }

                    Box {
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .width(40.dp)
                                .clip(CircleShape)
                                .clickable { sortMenuOpen = true }
                                .testTag("sort_button"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_sort),
                                s.sortDesc,
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = iconSz,
                            )
                        }
                        DropdownMenu(
                            expanded = sortMenuOpen,
                            onDismissRequest = { sortMenuOpen = false },
                            modifier = Modifier.heightIn(max = 460.dp),
                        ) {
                            DropdownMenuItem(
                                text = {
                                    val dirLabel = if (uiState.sortAscending) s.sortAscShort else s.sortDescShort
                                    Text(
                                        "$dirLabel · ${s.sortReverseLabel}",
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                },
                                onClick = {
                                    onToggleSortDirection()
                                    sortMenuOpen = false
                                },
                            )
                            HorizontalDivider()
                            SortMode.entries.forEach { m ->
                                val isActive = m == uiState.sortMode
                                val mark = if (isActive) {
                                    if (uiState.sortAscending) "✓ ↑ " else "✓ ↓ "
                                } else "     "
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            mark + m.localizedLabel(s),
                                            fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                                        )
                                    },
                                    onClick = {
                                        onSortChange(m)
                                        sortMenuOpen = false
                                    },
                                )
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .width(40.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onShuffleClick)
                            .testTag("shuffle_button"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(
                                    if (uiState.playback.shuffleEnabled) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        Color.Transparent
                                    }
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_shuffle),
                                contentDescription = s.shuffleDesc,
                                tint = if (uiState.playback.shuffleEnabled) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                modifier = iconSz,
                            )
                        }
                    }

                    Box {
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .width(40.dp)
                                .clip(CircleShape)
                                .clickable { toolsMenuOpen = true }
                                .testTag("tools_button"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_settings),
                                s.toolsDesc,
                                tint = if (autoPlayArmed) {
                                    MaterialTheme.colorScheme.secondary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                modifier = iconSz,
                            )
                        }
                        DropdownMenu(
                            expanded = toolsMenuOpen,
                            onDismissRequest = { toolsMenuOpen = false },
                        ) {
                            DropdownMenuItem(
                                leadingIcon = {
                                    Icon(
                                        painterResource(R.drawable.ic_bolt),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp),
                                    )
                                },
                                text = {
                                    Text(
                                        text = s.autoPlay.menuAutoPlayTitle,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                },
                                onClick = {
                                    toolsMenuOpen = false
                                    onOpenAutoPlayHub()
                                },
                                modifier = Modifier.testTag("menu_autoplay_hub"),
                            )
                            DropdownMenuItem(
                                leadingIcon = {
                                    Icon(
                                        painterResource(R.drawable.ic_directions_car),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.size(20.dp),
                                    )
                                },
                                text = { Text(s.autoPlay.menuCarModeTitle) },
                                onClick = {
                                    toolsMenuOpen = false
                                    onOpenCarMode()
                                },
                                modifier = Modifier.testTag("menu_car_mode"),
                            )
                            HorizontalDivider()
                            DropdownMenuItem(
                                leadingIcon = {
                                    Icon(
                                        painterResource(R.drawable.ic_add),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp),
                                    )
                                },
                                text = {
                                    Text(
                                        s.feeds.unifiedHubMenu,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                },
                                onClick = {
                                    toolsMenuOpen = false
                                    onOpenPlaylistBuilder(PlaylistBuilderMode.CATALOG)
                                },
                                modifier = Modifier.testTag("menu_unified_builder"),
                            )
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text(s.displayOptionsMenu) },
                                onClick = {
                                    toolsMenuOpen = false
                                    onOpenDisplayOptions()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(s.manageTabsTitle) },
                                onClick = {
                                    toolsMenuOpen = false
                                    onOpenManageTabs()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(s.languageMenu) },
                                onClick = {
                                    toolsMenuOpen = false
                                    onOpenLanguagePicker()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(s.selfTestMenu) },
                                onClick = {
                                    onSelfTestClick()
                                    toolsMenuOpen = false
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(s.aboutMenu) },
                                onClick = {
                                    onOpenAbout()
                                    toolsMenuOpen = false
                                },
                            )
                        }
                    }
                }
            },
        )
    }
}

@Composable
internal fun UnifiedHomeSearchResultsView(
    query: String,
    uiState: MariaUiState,
    onPlayLocalTrack: (List<Track>, Track) -> Unit,
    onToggleFavorite: (Track) -> Unit,
    onFavoriteLongClick: (Track) -> Unit,
    onDeleteRequest: (Track) -> Unit,
    onSubscribeEntry: (PodcastDirectoryEntry) -> Unit,
    onOpenExistingFeedTab: (collectionId: String) -> Unit,
    onClearSearch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val s = LocalStrings.current
    val context = LocalContext.current

    var selectedScope by rememberSaveable { mutableStateOf(UnifiedSearchScope.ALL) }
    var searchingRemote by remember { mutableStateOf(false) }
    var remoteResults by remember { mutableStateOf<List<PodcastDirectoryEntry>>(emptyList()) }
    var offlineHint by remember { mutableStateOf(false) }

    val allSearchableTracks = remember(uiState.tracks, uiState.allFeedTracks, uiState.trashedIds, uiState.blacklistedIds) {
        val local = uiState.tracks.orEmpty()
        (local + uiState.allFeedTracks)
            .filter { it.id !in uiState.trashedIds && it.id !in uiState.blacklistedIds }
            .distinctBy { it.id }
    }

    val matchedLocalTracks = remember(allSearchableTracks, query, selectedScope) {
        if (selectedScope == UnifiedSearchScope.ALL || selectedScope == UnifiedSearchScope.LOCAL) {
            UnifiedSearchCoordinator.filterLocalTracks(allSearchableTracks, query)
        } else emptyList()
    }

    LaunchedEffect(query, selectedScope) {
        val q = query.trim()
        if (q.length < 2 || selectedScope == UnifiedSearchScope.LOCAL) {
            searchingRemote = false
            offlineHint = false
            remoteResults = if (selectedScope == UnifiedSearchScope.LOCAL) emptyList()
            else UnifiedSearchCoordinator.searchRemoteSources(q, CatalogLanguage.ALL, runNetworkProviders = false)
            return@LaunchedEffect
        }
        delay(380L)
        val isOnline = NetworkStatus.isNetworkAvailable(context)
        offlineHint = !isOnline
        searchingRemote = isOnline
        val fetched = withContext(Dispatchers.IO) {
            runCatching {
                UnifiedSearchCoordinator.searchRemoteSources(
                    query = q,
                    languageFilter = CatalogLanguage.ALL,
                    runNetworkProviders = isOnline,
                )
            }.getOrDefault(emptyList())
        }
        remoteResults = fetched
        searchingRemote = false
    }

    val scopedRemoteResults = remember(remoteResults, selectedScope) {
        UnifiedSearchCoordinator.filterRemoteByScope(remoteResults, selectedScope)
    }

    val subscribedByUrl = remember(uiState.feedConfig.feeds) {
        val map = HashMap<String, String>()
        uiState.feedConfig.feeds.forEach { feed ->
            feed.urls.forEach { u ->
                map[u.trim().trimEnd('/').lowercase()] = feed.id
            }
        }
        map
    }

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            UnifiedSearchScope.entries.forEach { scope ->
                FilterChip(
                    selected = selectedScope == scope,
                    onClick = { selectedScope = scope },
                    label = {
                        Text(
                            text = s.feeds.scopeLabel(scope),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    ),
                    modifier = Modifier.testTag("unified_scope_${scope.id}"),
                )
            }
        }

        if (searchingRemote) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(
                text = s.feeds.unifiedSearchSearchingRemote,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
            )
        } else if (offlineHint) {
            Text(
                text = s.feeds.unifiedSearchOfflineHint,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
            )
        }

        val q = query.trim()
        val hasAnyResults = matchedLocalTracks.isNotEmpty() || scopedRemoteResults.isNotEmpty()

        if (q.isNotEmpty() && !hasAnyResults && !searchingRemote) {
            EmptyStateView(
                iconRes = R.drawable.ic_search,
                message = s.feeds.unifiedSearchNoMatches,
                actionLabel = s.clearSearchLabel,
                onAction = onClearSearch,
            )
        } else {
            val disp = uiState.listDisplayPrefs
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (matchedLocalTracks.isNotEmpty()) {
                    item(key = "header_local") {
                        Text(
                            text = "${s.feeds.unifiedSearchLocalHeader} (${matchedLocalTracks.size})",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                        )
                    }
                    items(matchedLocalTracks, key = { "local_${it.id}" }) { t ->
                        val isActive = t.id == uiState.playback.trackId
                        val durationText = if (disp.showDuration && t.durationMs > 0L) formatDuration(t.durationMs) else null
                        val subtitle = buildList {
                            if (disp.showArtist && !t.artist.isNullOrBlank()) add(t.artist)
                            if (disp.showAlbum && !t.album.isNullOrBlank()) add(t.album)
                            if (disp.showFolder && t.folder.isNotBlank()) add(t.folder)
                        }.joinToString(" · ")
                        GlassTrackRow(
                            title = t.title,
                            subtitle = subtitle,
                            isFavorite = t.id in uiState.favorites,
                            onFavClick = { onToggleFavorite(t) },
                            onFavLongClick = { onFavoriteLongClick(t) },
                            onDeleteClick = { onDeleteRequest(t) },
                            onClick = { onPlayLocalTrack(matchedLocalTracks, t) },
                            onLongClick = {},
                            isActive = isActive,
                            isPlaying = isActive && uiState.playback.isPlaying,
                            track = t,
                            showAlbumArt = disp.showAlbumArt,
                            savedPositionMs = uiState.savedPositions[t.id] ?: 0L,
                            durationText = durationText,
                            wrapText = disp.wrapText,
                        )
                    }
                }

                if (scopedRemoteResults.isNotEmpty()) {
                    item(key = "header_remote") {
                        Text(
                            text = "${s.feeds.unifiedSearchOnlineHeader} (${scopedRemoteResults.size})",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                        )
                    }
                    items(
                        items = scopedRemoteResults,
                        key = { "remote_${it.id}_${it.urls.firstOrNull().orEmpty()}" },
                    ) { entry ->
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
}

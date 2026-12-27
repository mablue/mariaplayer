package ir.mariaplayer.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ir.mariaplayer.R
import ir.mariaplayer.data.CollectionRule
import ir.mariaplayer.data.RuleEvalContext
import ir.mariaplayer.data.Track
import ir.mariaplayer.feeds.FeedConfig
import ir.mariaplayer.feeds.FeedFetchResult
import ir.mariaplayer.feeds.FeedSourceType
import ir.mariaplayer.feeds.PlaylistBuilderMode
import ir.mariaplayer.feeds.PodcastDirectoryEntry
import ir.mariaplayer.i18n.LocalStrings

/**
 * Unified 3-mode Playlist & Source Builder Sheet combining:
 * 1) Smart / Manual Local Playlist Rules
 * 2) Custom Online Feed (RSS / Telegram / GitHub / SoundCloud / Web/M3U)
 * 3) Curated Catalog & Multi-source Audio Discovery
 */
@Composable
fun UnifiedPlaylistBuilderSheet(
    initialMode: PlaylistBuilderMode = PlaylistBuilderMode.LOCAL_SMART,
    initialFeedUrl: String? = null,
    allTracks: List<Track>?,
    trashedIds: Set<Long>,
    availableFolders: List<String>,
    evalContext: RuleEvalContext,
    feedConfig: FeedConfig,
    isSyncingAny: Boolean,
    onSetGlobalSyncHours: (Int) -> Unit,
    onRefreshAllFeeds: () -> Unit,
    onCreateLocalCollection: (label: String, rule: CollectionRule, exclude: Boolean) -> Unit,
    onSaveOnlineFeed: (
        label: String,
        sourceType: FeedSourceType,
        urls: List<String>,
        autoSyncHours: Int,
        preloadedResult: FeedFetchResult?,
    ) -> Unit,
    onSubscribeEntry: (PodcastDirectoryEntry) -> Unit,
    onOpenExistingFeedTab: (collectionId: String) -> Unit,
    onDismiss: () -> Unit,
) {
    BackHandler(onBack = onDismiss)

    val s = LocalStrings.current
    var activeMode by rememberSaveable(initialMode) { mutableStateOf(initialMode) }
    var prefillUrl by remember(initialFeedUrl) { mutableStateOf(initialFeedUrl) }

    var localDraft by remember { mutableStateOf(LocalRuleDraft("", CollectionRule.Manual(emptyList()), false, false)) }
    var onlineDraft by remember { mutableStateOf(OnlineFeedDraft()) }

    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier
            .fillMaxSize()
            .testTag("unified_playlist_builder_sheet"),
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
                        .testTag("builder_close_btn"),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = s.closeLabel,
                    )
                }
                Text(
                    text = s.feeds.builderSheetTitle,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                when (activeMode) {
                    PlaylistBuilderMode.LOCAL_SMART -> Button(
                        enabled = localDraft.canSave,
                        onClick = {
                            onCreateLocalCollection(
                                localDraft.label.trim(),
                                localDraft.rule,
                                localDraft.exclude,
                            )
                        },
                        modifier = Modifier.testTag("builder_save_local_btn"),
                    ) {
                        Text(s.createLabel)
                    }
                    PlaylistBuilderMode.ONLINE_SOURCE -> Button(
                        enabled = onlineDraft.canSave,
                        onClick = {
                            onSaveOnlineFeed(
                                onlineDraft.label.trim(),
                                onlineDraft.sourceType,
                                onlineDraft.urls,
                                onlineDraft.autoSyncHours,
                                onlineDraft.preloadedResult,
                            )
                        },
                        modifier = Modifier.testTag("builder_save_online_btn"),
                    ) {
                        Text(s.createLabel)
                    }
                    PlaylistBuilderMode.CATALOG -> IconButton(
                        onClick = onRefreshAllFeeds,
                        enabled = !isSyncingAny,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("builder_refresh_all_btn"),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_replay),
                            contentDescription = s.feeds.refreshAllFeedsBtn,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }

            SingleChoiceSegmentedButtonRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp),
            ) {
                val modes = PlaylistBuilderMode.entries
                modes.forEachIndexed { index, mode ->
                    val label = when (mode) {
                        PlaylistBuilderMode.LOCAL_SMART -> s.feeds.builderTabLocalSmart
                        PlaylistBuilderMode.ONLINE_SOURCE -> s.feeds.builderTabOnlineLink
                        PlaylistBuilderMode.CATALOG -> s.feeds.builderTabCatalog
                    }
                    SegmentedButton(
                        selected = activeMode == mode,
                        onClick = { activeMode = mode },
                        shape = SegmentedButtonDefaults.itemShape(index = index, count = modes.size),
                        modifier = Modifier.testTag("builder_mode_${mode.id}"),
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            HorizontalDivider(modifier = Modifier.padding(top = 4.dp))

            when (activeMode) {
                PlaylistBuilderMode.LOCAL_SMART -> LocalRuleBuilderContent(
                    initialLabel = "",
                    initialRule = CollectionRule.Manual(emptyList()),
                    initialExclude = false,
                    allTracks = allTracks,
                    trashedIds = trashedIds,
                    availableFolders = availableFolders,
                    evalContext = evalContext,
                    onDraftChange = { localDraft = it },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                )
                PlaylistBuilderMode.ONLINE_SOURCE -> OnlineFeedFormContent(
                    initialCollectionId = null,
                    initialSubscription = null,
                    prefillUrl = prefillUrl,
                    globalSyncHours = feedConfig.globalSyncIntervalHours,
                    onDraftChange = { onlineDraft = it },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                )
                PlaylistBuilderMode.CATALOG -> CatalogDiscoveryContent(
                    feedConfig = feedConfig,
                    isSyncingAny = isSyncingAny,
                    onSetGlobalSyncHours = onSetGlobalSyncHours,
                    onSubscribeEntry = onSubscribeEntry,
                    onOpenExistingFeedTab = onOpenExistingFeedTab,
                    onCreateCustomFeed = { url ->
                        prefillUrl = url
                        activeMode = PlaylistBuilderMode.ONLINE_SOURCE
                    },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                )
            }
        }
    }
}

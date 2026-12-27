package ir.mariaplayer.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.CircularProgressIndicator
import ir.mariaplayer.R
import ir.mariaplayer.data.Collection
import ir.mariaplayer.data.CollectionRepository
import ir.mariaplayer.data.CollectionRule
import ir.mariaplayer.feeds.FeedSubscription
import ir.mariaplayer.i18n.LocalStrings

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CollectionBar(
    collections: List<Collection>,
    selectedId: String?,
    onSelect: (Collection) -> Unit,
    onAdd: () -> Unit,
    onLongPress: (Collection) -> Unit,
    onManageTabs: () -> Unit,
    modifier: Modifier = Modifier,
    counts: Map<String, Int> = emptyMap(),
) {
    val strings = LocalStrings.current
    val haptics = LocalHapticFeedback.current
    val rowState = rememberLazyListState()

    LaunchedEffect(selectedId, collections) {
        val idx = collections.indexOfFirst { it.id == selectedId }
        if (idx >= 0) {
            val visible = rowState.layoutInfo.visibleItemsInfo
            val targetItem = visible.firstOrNull { it.index == idx }
            if (targetItem == null) {
                rowState.animateScrollToItem(idx)
            } else {
                val start = rowState.layoutInfo.viewportStartOffset
                val end = rowState.layoutInfo.viewportEndOffset
                if (targetItem.offset < start || targetItem.offset + targetItem.size > end) {
                    rowState.animateScrollToItem(idx)
                }
            }
        }
    }

    val tabPrimaryStyle = MaterialTheme.typography.labelMedium.copy(
        fontSize = 13.sp,
        lineHeight = 16.sp,
        platformStyle = PlatformTextStyle(includeFontPadding = false),
        lineHeightStyle = LineHeightStyle(
            alignment = LineHeightStyle.Alignment.Center,
            trim = LineHeightStyle.Trim.Both,
        ),
    )
    val tabCountStyle = MaterialTheme.typography.labelSmall.copy(
        fontSize = 8.5.sp,
        lineHeight = 9.sp,
        letterSpacing = 0.sp,
        platformStyle = PlatformTextStyle(includeFontPadding = false),
        lineHeightStyle = LineHeightStyle(
            alignment = LineHeightStyle.Alignment.Center,
            trim = LineHeightStyle.Trim.Both,
        ),
    )

    Column(modifier = modifier.fillMaxWidth()) {
        LazyRow(
            state = rowState,
            modifier = Modifier
                .fillMaxWidth()
                .height(35.dp),
            contentPadding = PaddingValues(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.Top,
        ) {
            items(collections, key = { it.id }) { c ->
                val selected = c.id == selectedId
                val contentColor by animateColorAsState(
                    targetValue = if (selected) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    animationSpec = tween(180),
                    label = "tabColor",
                )
                val count = counts[c.id]

                Column(
                    modifier = Modifier
                        .height(35.dp)
                        .width(IntrinsicSize.Max)
                        .clip(RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp))
                        .combinedClickable(
                            onClick = { onSelect(c) },
                            onLongClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                onLongPress(c)
                            },
                        )
                        .padding(horizontal = 9.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Spacer(Modifier.height(2.dp))
                    Box(
                        modifier = Modifier.height(19.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = c.displayLabel(strings),
                            style = tabPrimaryStyle.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            ),
                            color = contentColor,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                    Box(
                        modifier = Modifier.height(10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (count != null && count > 0) {
                            Text(
                                text = count.toString(),
                                style = tabCountStyle.copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                ),
                                color = contentColor.copy(alpha = if (selected) 0.9f else 0.65f),
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp)
                            .clip(RoundedCornerShape(topStart = 2.dp, topEnd = 2.dp))
                            .background(
                                if (selected) MaterialTheme.colorScheme.primary
                                else Color.Transparent
                            ),
                    )
                }
            }

            item(key = "__tab_actions__") {
                Row(
                    modifier = Modifier
                        .height(35.dp)
                        .padding(start = 2.dp, end = 2.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Box(
                        modifier = Modifier
                            .padding(top = 5.dp, end = 4.dp)
                            .width(1.dp)
                            .height(13.dp)
                            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                    )
                    Column(
                        modifier = Modifier
                            .height(35.dp)
                            .clip(RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp))
                            .clickable { onAdd() }
                            .padding(horizontal = 8.dp)
                            .testTag("collection_add_tab"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Spacer(Modifier.height(2.dp))
                        Box(
                            modifier = Modifier.height(19.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_add),
                                contentDescription = strings.newSmartListTitle,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                    Column(
                        modifier = Modifier
                            .height(35.dp)
                            .clip(RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp))
                            .clickable { onManageTabs() }
                            .padding(horizontal = 8.dp)
                            .testTag("collection_manage_tabs"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Spacer(Modifier.height(2.dp))
                        Box(
                            modifier = Modifier.height(19.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_edit),
                                contentDescription = strings.manageTabsTitle,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(14.5.dp),
                            )
                        }
                    }
                }
            }
        }
        HorizontalDivider(
            thickness = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CollectionSidePanel(
    collections: List<Collection>,
    selectedId: String?,
    onSelect: (Collection) -> Unit,
    onAdd: () -> Unit,
    onLongPress: (Collection) -> Unit,
    onManageTabs: () -> Unit,
    modifier: Modifier = Modifier,
    counts: Map<String, Int> = emptyMap(),
) {
    val strings = LocalStrings.current
    val haptics = LocalHapticFeedback.current
    val listState = rememberLazyListState()

    LaunchedEffect(selectedId, collections) {
        val idx = collections.indexOfFirst { it.id == selectedId }
        if (idx >= 0) {
            val visible = listState.layoutInfo.visibleItemsInfo
            val targetItem = visible.firstOrNull { it.index == idx }
            if (targetItem == null) {
                listState.animateScrollToItem(idx)
            } else {
                val start = listState.layoutInfo.viewportStartOffset
                val end = listState.layoutInfo.viewportEndOffset
                if (targetItem.offset < start || targetItem.offset + targetItem.size > end) {
                    listState.animateScrollToItem(idx)
                }
            }
        }
    }

    Column(
        modifier = modifier
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = strings.playlistsHeader,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            IconButton(
                onClick = onAdd,
                modifier = Modifier.minimumInteractiveComponentSize(),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_add),
                    contentDescription = strings.newSmartListTitle,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
            }
            IconButton(
                onClick = onManageTabs,
                modifier = Modifier.minimumInteractiveComponentSize(),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_edit),
                    contentDescription = strings.manageTabsTitle,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        Spacer(Modifier.height(4.dp))

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            contentPadding = PaddingValues(bottom = 12.dp),
        ) {
            items(collections, key = { it.id }) { c ->
                val selected = c.id == selectedId
                val count = counts[c.id]
                val bg by animateColorAsState(
                    targetValue = if (selected) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.85f)
                    },
                    animationSpec = tween(180),
                    label = "sidePlaylistBg",
                )
                val fg by animateColorAsState(
                    targetValue = if (selected) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    animationSpec = tween(180),
                    label = "sidePlaylistFg",
                )
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = bg,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .combinedClickable(
                            onClick = { onSelect(c) },
                            onLongClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                onLongPress(c)
                            },
                        ),
                ) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = c.displayLabel(strings),
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                                lineHeightStyle = LineHeightStyle(
                                    alignment = LineHeightStyle.Alignment.Center,
                                    trim = LineHeightStyle.Trim.Both,
                                ),
                            ),
                            color = fg,
                            softWrap = true,
                            modifier = Modifier.weight(1f),
                        )
                        if (count != null && count > 0) {
                            Spacer(Modifier.width(6.dp))
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                },
                            ) {
                                Text(
                                    text = count.toString(),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                                        lineHeightStyle = LineHeightStyle(
                                            alignment = LineHeightStyle.Alignment.Center,
                                            trim = LineHeightStyle.Trim.Both,
                                        ),
                                    ),
                                    color = fg,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ManageTabsDialog(
    collections: List<Collection>,
    onReorder: (List<String>) -> Unit,
    onEditCollection: (Collection) -> Unit,
    onAddCollection: () -> Unit,
    onDismiss: () -> Unit,
    initialFocusedId: String? = null,
    feedSubscriptions: Map<String, FeedSubscription> = emptyMap(),
    syncingFeedIds: Set<String> = emptySet(),
    onRefreshFeed: (String) -> Unit = {},
) {
    val s = LocalStrings.current
    val fixedFirst = remember(collections) {
        collections.firstOrNull { it.id == CollectionRepository.ALL_ID }
    }
    var movable by remember(collections) {
        mutableStateOf(collections.filter { it.id != CollectionRepository.ALL_ID })
    }
    val listState = rememberLazyListState()

    LaunchedEffect(initialFocusedId) {
        if (initialFocusedId != null) {
            val idx = movable.indexOfFirst { it.id == initialFocusedId }
            if (idx >= 0) {
                val targetIndex = if (fixedFirst != null) idx + 1 else idx
                listState.scrollToItem(targetIndex)
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                s.manageTabsTitle,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Column(Modifier.fillMaxWidth()) {
                FilledTonalButton(
                    onClick = {
                        onDismiss()
                        onAddCollection()
                    },
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_add),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(s.smartListChip)
                }
                Spacer(Modifier.height(10.dp))
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .heightIn(max = 340.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (fixedFirst != null) {
                        item(key = fixedFirst.id) {
                            val isFocused = initialFocusedId == fixedFirst.id
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = if (isFocused) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceContainerHigh,
                                border = if (isFocused) {
                                    BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                                } else null,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        fixedFirst.displayLabel(s),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.weight(1f),
                                    )
                                    IconButton(
                                        onClick = {
                                            onDismiss()
                                            onEditCollection(fixedFirst)
                                        },
                                        modifier = Modifier.minimumInteractiveComponentSize(),
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_edit),
                                            contentDescription = s.editTabLabel,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                    itemsIndexed(movable, key = { _, item -> item.id }) { idx, coll ->
                        val isFocused = initialFocusedId == coll.id
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = if (isFocused) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                            else MaterialTheme.colorScheme.surfaceContainer,
                            border = if (isFocused) {
                                BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                            } else null,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(start = 14.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        coll.displayLabel(s),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = if (isFocused) FontWeight.Bold else FontWeight.Medium,
                                        softWrap = true,
                                    )
                                    val feedRule = coll.rule as? CollectionRule.Feed
                                    val feedSub = feedRule?.let { feedSubscriptions[it.feedId] }
                                    if (feedSub != null) {
                                        Text(
                                            s.feeds.sourceBadge(feedSub.sourceType),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    } else if (coll.isParametric) {
                                        Text(
                                            s.smartPlaylistTag,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.secondary,
                                        )
                                    }
                                }
                                val feedRuleAction = coll.rule as? CollectionRule.Feed
                                if (feedRuleAction != null) {
                                    val isSyncing = feedRuleAction.feedId in syncingFeedIds
                                    IconButton(
                                        onClick = { onRefreshFeed(feedRuleAction.feedId) },
                                        enabled = !isSyncing,
                                        modifier = Modifier.minimumInteractiveComponentSize(),
                                    ) {
                                        if (isSyncing) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(16.dp),
                                                strokeWidth = 2.dp,
                                            )
                                        } else {
                                            Icon(
                                                painter = painterResource(R.drawable.ic_replay),
                                                contentDescription = s.feeds.refreshNowBtn,
                                                tint = MaterialTheme.colorScheme.secondary,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                }
                                IconButton(
                                    onClick = {
                                        if (idx > 0) {
                                            val next = movable.toMutableList().apply {
                                                val tmp = this[idx - 1]
                                                this[idx - 1] = this[idx]
                                                this[idx] = tmp
                                            }
                                            movable = next
                                            onReorder(
                                                listOfNotNull(fixedFirst?.id) + next.map { it.id }
                                            )
                                        }
                                    },
                                    enabled = idx > 0,
                                    modifier = Modifier.minimumInteractiveComponentSize(),
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_arrow_up),
                                        contentDescription = s.moveUpLabel,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        if (idx < movable.lastIndex) {
                                            val next = movable.toMutableList().apply {
                                                val tmp = this[idx + 1]
                                                this[idx + 1] = this[idx]
                                                this[idx] = tmp
                                            }
                                            movable = next
                                            onReorder(
                                                listOfNotNull(fixedFirst?.id) + next.map { it.id }
                                            )
                                        }
                                    },
                                    enabled = idx < movable.lastIndex,
                                    modifier = Modifier.minimumInteractiveComponentSize(),
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_arrow_down),
                                        contentDescription = s.moveDownLabel,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        onDismiss()
                                        onEditCollection(coll)
                                    },
                                    modifier = Modifier.minimumInteractiveComponentSize(),
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_edit),
                                        contentDescription = s.editTabLabel,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(s.closeLabel) }
        },
    )
}

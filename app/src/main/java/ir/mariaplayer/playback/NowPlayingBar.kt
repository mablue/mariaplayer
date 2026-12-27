package ir.mariaplayer.playback

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.session.MediaController
import ir.mariaplayer.R
import ir.mariaplayer.art.AlbumArtCache
import ir.mariaplayer.i18n.LocalStrings
import java.util.Locale

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NowPlayingBar(
    controller: MediaController?,
    onLyricsClick: () -> Unit = {},
    onExpand: (() -> Unit)? = null,
    activeArt: Bitmap? = null,
    isFavorite: Boolean = false,
    onFavoriteClick: (() -> Unit)? = null,
    onFavoriteLongClick: (() -> Unit)? = null,
    onShareClick: (() -> Unit)? = null,
    onDeleteClick: (() -> Unit)? = null,
) {
    if (controller == null) return
    val repository = LocalPlaybackRepository.current ?: return
    val state by repository.state.collectAsState()
    if (state.title.isEmpty()) return
    val strings = LocalStrings.current
    val haptics = LocalHapticFeedback.current

    val fallbackArt = remember(state.trackId) {
        state.trackId?.let { AlbumArtCache.peek(it) }
    }
    val art = activeArt ?: fallbackArt

    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var swipeDeltaX by remember { mutableFloatStateOf(0f) }
    var swipeDeltaY by remember { mutableFloatStateOf(0f) }

    val shownPositionMs: Long =
        if (dragging && state.durationMs > 0)
            (dragFraction * state.durationMs).toLong()
        else state.positionMs

    Box(
        Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.97f),
            contentColor = MaterialTheme.colorScheme.onSurface,
            tonalElevation = 8.dp,
            shadowElevation = 6.dp,
            border = BorderStroke(
                1.dp,
                MaterialTheme.colorScheme.primary.copy(alpha = 0.34f),
            ),
            modifier = Modifier
                .fillMaxWidth()
                .pointerInput(state.trackId) {
                    detectHorizontalDragGestures(
                        onDragStart = { swipeDeltaX = 0f },
                        onHorizontalDrag = { _, dragAmount -> swipeDeltaX += dragAmount },
                        onDragEnd = {
                            if (swipeDeltaX > 110f && state.hasPrev) repository.skipPrevious()
                            else if (swipeDeltaX < -110f && state.hasNext) repository.skipNext()
                            swipeDeltaX = 0f
                        },
                        onDragCancel = { swipeDeltaX = 0f },
                    )
                }
                .pointerInput(onExpand) {
                    if (onExpand != null) {
                        detectVerticalDragGestures(
                            onDragStart = { swipeDeltaY = 0f },
                            onVerticalDrag = { _, dragAmount -> swipeDeltaY += dragAmount },
                            onDragEnd = {
                                if (swipeDeltaY < -70f) onExpand()
                                swipeDeltaY = 0f
                            },
                            onDragCancel = { swipeDeltaY = 0f },
                        )
                    }
                },
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.horizontalGradient(
                            listOf(
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.09f),
                                Color.Transparent,
                                MaterialTheme.colorScheme.secondary.copy(alpha = 0.06f),
                            )
                        )
                    ),
            ) {
                if (onExpand != null) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onExpand() }
                            .padding(top = 6.dp, bottom = 2.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            Modifier
                                .width(32.dp)
                                .height(3.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f))
                        )
                    }
                }

                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable(enabled = onExpand != null) { onExpand?.invoke() }
                        .padding(start = 12.dp, end = 6.dp, top = if (onExpand != null) 2.dp else 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (art != null) {
                            Image(
                                bitmap = art.asImageBitmap(),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Icon(
                                painter = painterResource(R.drawable.ic_playlist),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }

                    Column(
                        Modifier
                            .weight(1f)
                            .padding(horizontal = 10.dp),
                    ) {
                        Text(
                            state.title,
                            color = MaterialTheme.colorScheme.onSurface,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            softWrap = true,
                        )
                        if (state.artist.isNotEmpty()) {
                            Text(
                                state.artist,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                softWrap = true,
                            )
                        }
                    }

                    IconButton(
                        onClick = onLyricsClick,
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_lyrics),
                            contentDescription = "Lyrics",
                            modifier = Modifier.size(21.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                            .clickable { repository.togglePlayPause() },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (state.isBuffering && !state.isPlaying) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                        } else {
                            Icon(
                                painter = painterResource(
                                    if (state.isPlaying) R.drawable.ic_pause
                                    else R.drawable.ic_play_arrow
                                ),
                                contentDescription = if (state.isPlaying) "Pause" else "Play",
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }

                    if (onExpand != null) {
                        IconButton(
                            onClick = onExpand,
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_arrow_up),
                                contentDescription = "Open player",
                                modifier = Modifier.size(21.dp),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }

                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            formatTime(shownPositionMs),
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        SeekPill(
                            positionMs = state.positionMs,
                            durationMs = state.durationMs,
                            dragging = dragging,
                            dragFraction = dragFraction,
                            onDragStart = { f -> dragging = true; dragFraction = f },
                            onDrag = { f -> dragFraction = f },
                            onDragEnd = {
                                if (state.durationMs > 0) {
                                    repository.seekTo((dragFraction * state.durationMs).toLong())
                                }
                                dragging = false
                            },
                            onTap = { ms -> if (state.durationMs > 0) repository.seekTo(ms) },
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 8.dp),
                        )

                        Text(
                            formatTime(state.durationMs),
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(start = 4.dp, end = 4.dp, bottom = 6.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(
                            onClick = { repository.skipPrevious() },
                            enabled = state.hasPrev,
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("mini_prev"),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_skip_previous),
                                contentDescription = "Previous track",
                                tint = MaterialTheme.colorScheme.onSurface.copy(
                                    alpha = if (state.hasPrev) 0.92f else 0.32f
                                ),
                                modifier = Modifier.size(22.dp),
                            )
                        }

                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.Center,
                        ) {
                            SeekStepButton(
                                seconds = -15,
                                compact = false,
                                sizeDp = 38.dp,
                                onClick = { repository.seekRelative(-15_000L) },
                                contentDescription = "Rewind 15 seconds",
                                modifier = Modifier.testTag("mini_rew15"),
                            )
                        }

                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.Center,
                        ) {
                            SeekStepButton(
                                seconds = 30,
                                compact = false,
                                sizeDp = 38.dp,
                                onClick = { repository.seekRelative(30_000L) },
                                contentDescription = "Forward 30 seconds",
                                modifier = Modifier.testTag("mini_fwd30"),
                            )
                        }

                        IconButton(
                            onClick = { repository.skipNext() },
                            enabled = state.hasNext,
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("mini_next"),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_skip_next),
                                contentDescription = "Next track",
                                tint = MaterialTheme.colorScheme.onSurface.copy(
                                    alpha = if (state.hasNext) 0.92f else 0.32f
                                ),
                                modifier = Modifier.size(22.dp),
                            )
                        }

                        Box(
                            Modifier
                                .width(1.dp)
                                .height(20.dp)
                                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                        )

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .clip(CircleShape)
                                .combinedClickable(
                                    enabled = onFavoriteClick != null,
                                    role = Role.Button,
                                    onClick = { onFavoriteClick?.invoke() },
                                    onLongClick = onFavoriteLongClick?.let { cb ->
                                        {
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            cb()
                                        }
                                    },
                                )
                                .testTag("mini_favorite"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(
                                    if (isFavorite) R.drawable.ic_favorite_filled
                                    else R.drawable.ic_favorite_border
                                ),
                                contentDescription = if (isFavorite) strings.swipeDislikeLabel else strings.swipeFavoriteLabel,
                                tint = if (isFavorite) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }

                        IconButton(
                            onClick = { onShareClick?.invoke() },
                            enabled = onShareClick != null,
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("mini_share"),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_share),
                                contentDescription = strings.shareDesc,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }

                        IconButton(
                            onClick = { onDeleteClick?.invoke() },
                            enabled = onDeleteClick != null,
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("mini_trash"),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_delete),
                                contentDescription = strings.trashButton,
                                tint = MaterialTheme.colorScheme.error.copy(alpha = 0.88f),
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NowPlayingSidePanel(
    controller: MediaController?,
    onLyricsClick: () -> Unit = {},
    onExpand: (() -> Unit)? = null,
    activeArt: Bitmap? = null,
    isFavorite: Boolean = false,
    onFavoriteClick: (() -> Unit)? = null,
    onFavoriteLongClick: (() -> Unit)? = null,
    onShareClick: (() -> Unit)? = null,
    onDeleteClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    if (controller == null) return
    val repository = LocalPlaybackRepository.current ?: return
    val state by repository.state.collectAsState()
    if (state.title.isEmpty()) return
    val strings = LocalStrings.current
    val haptics = LocalHapticFeedback.current

    val fallbackArt = remember(state.trackId) {
        state.trackId?.let { AlbumArtCache.peek(it) }
    }
    val art = activeArt ?: fallbackArt

    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var swipeDeltaX by remember { mutableFloatStateOf(0f) }

    val shownPositionMs: Long =
        if (dragging && state.durationMs > 0)
            (dragFraction * state.durationMs).toLong()
        else state.positionMs

    Box(
        modifier = modifier.padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.97f),
            contentColor = MaterialTheme.colorScheme.onSurface,
            tonalElevation = 6.dp,
            shadowElevation = 4.dp,
            border = BorderStroke(
                1.dp,
                MaterialTheme.colorScheme.primary.copy(alpha = 0.34f),
            ),
            modifier = Modifier
                .fillMaxWidth()
                .pointerInput(state.trackId) {
                    detectHorizontalDragGestures(
                        onDragStart = { swipeDeltaX = 0f },
                        onHorizontalDrag = { _, dragAmount -> swipeDeltaX += dragAmount },
                        onDragEnd = {
                            if (swipeDeltaX > 110f && state.hasPrev) repository.skipPrevious()
                            else if (swipeDeltaX < -110f && state.hasNext) repository.skipNext()
                            swipeDeltaX = 0f
                        },
                        onDragCancel = { swipeDeltaX = 0f },
                    )
                },
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.11f),
                                Color.Transparent,
                                MaterialTheme.colorScheme.secondary.copy(alpha = 0.06f),
                            )
                        )
                    ),
            ) {
                val isCompactPanel = maxWidth < 252.dp
                val isSpaciousPanel = maxWidth >= 280.dp
                val artSize = when {
                    isSpaciousPanel -> 60.dp
                    isCompactPanel -> 46.dp
                    else -> 52.dp
                }
                val hPad = if (isCompactPanel) 10.dp else 14.dp
                val vGap = if (isCompactPanel) 8.dp else 10.dp

                Column(
                    Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = hPad, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(vGap),
                ) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable(enabled = onExpand != null) { onExpand?.invoke() },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier
                                .size(artSize)
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (art != null) {
                                Image(
                                    bitmap = art.asImageBitmap(),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                Icon(
                                    painter = painterResource(R.drawable.ic_playlist),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        }

                        Column(
                            Modifier
                                .weight(1f)
                                .padding(horizontal = if (isCompactPanel) 8.dp else 10.dp),
                        ) {
                            Text(
                                state.title,
                                color = MaterialTheme.colorScheme.onSurface,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (state.artist.isNotEmpty()) {
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    state.artist,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        if (onExpand != null) {
                            IconButton(
                                onClick = onExpand,
                                modifier = Modifier.minimumInteractiveComponentSize(),
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_arrow_up),
                                    contentDescription = "Open player",
                                    modifier = Modifier.size(20.dp),
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }

                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Column(Modifier.fillMaxWidth()) {
                            SeekPill(
                                positionMs = state.positionMs,
                                durationMs = state.durationMs,
                                dragging = dragging,
                                dragFraction = dragFraction,
                                onDragStart = { f -> dragging = true; dragFraction = f },
                                onDrag = { f -> dragFraction = f },
                                onDragEnd = {
                                    if (state.durationMs > 0) {
                                        repository.seekTo((dragFraction * state.durationMs).toLong())
                                    }
                                    dragging = false
                                },
                                onTap = { ms -> if (state.durationMs > 0) repository.seekTo(ms) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    formatTime(shownPositionMs),
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    formatTime(state.durationMs),
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .clip(CircleShape)
                                    .clickable(enabled = state.hasPrev) { repository.skipPrevious() }
                                    .testTag("side_prev"),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_skip_previous),
                                    contentDescription = "Previous track",
                                    tint = MaterialTheme.colorScheme.onSurface.copy(
                                        alpha = if (state.hasPrev) 0.92f else 0.32f
                                    ),
                                    modifier = Modifier.size(if (isCompactPanel) 20.dp else 22.dp),
                                )
                            }
                            Box(
                                modifier = Modifier.weight(1f),
                                contentAlignment = Alignment.Center,
                            ) {
                                SeekStepButton(
                                    seconds = -15,
                                    compact = false,
                                    sizeDp = if (isCompactPanel) 34.dp else 38.dp,
                                    onClick = { repository.seekRelative(-15_000L) },
                                    contentDescription = "Rewind 15 seconds",
                                    modifier = Modifier.testTag("side_rew15"),
                                )
                            }
                            Box(
                                modifier = Modifier.weight(1.15f),
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .size(if (isCompactPanel) 44.dp else 48.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary)
                                        .clickable { repository.togglePlayPause() }
                                        .testTag("side_play_pause"),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (state.isBuffering && !state.isPlaying) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(if (isCompactPanel) 18.dp else 20.dp),
                                            strokeWidth = 2.2.dp,
                                            color = MaterialTheme.colorScheme.onPrimary,
                                        )
                                    } else {
                                        Icon(
                                            painter = painterResource(
                                                if (state.isPlaying) R.drawable.ic_pause
                                                else R.drawable.ic_play_arrow
                                            ),
                                            contentDescription = if (state.isPlaying) "Pause" else "Play",
                                            tint = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.size(if (isCompactPanel) 23.dp else 25.dp),
                                        )
                                    }
                                }
                            }
                            Box(
                                modifier = Modifier.weight(1f),
                                contentAlignment = Alignment.Center,
                            ) {
                                SeekStepButton(
                                    seconds = 30,
                                    compact = false,
                                    sizeDp = if (isCompactPanel) 34.dp else 38.dp,
                                    onClick = { repository.seekRelative(30_000L) },
                                    contentDescription = "Forward 30 seconds",
                                    modifier = Modifier.testTag("side_fwd30"),
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .clip(CircleShape)
                                    .clickable(enabled = state.hasNext) { repository.skipNext() }
                                    .testTag("side_next"),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_skip_next),
                                    contentDescription = "Next track",
                                    tint = MaterialTheme.colorScheme.onSurface.copy(
                                        alpha = if (state.hasNext) 0.92f else 0.32f
                                    ),
                                    modifier = Modifier.size(if (isCompactPanel) 20.dp else 22.dp),
                                )
                            }
                        }

                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(
                            onClick = onLyricsClick,
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("side_lyrics"),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_lyrics),
                                contentDescription = "Lyrics",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(21.dp),
                            )
                        }
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(CircleShape)
                                .combinedClickable(
                                    enabled = onFavoriteClick != null,
                                    role = Role.Button,
                                    onClick = { onFavoriteClick?.invoke() },
                                    onLongClick = onFavoriteLongClick?.let { cb ->
                                        {
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            cb()
                                        }
                                    },
                                )
                                .testTag("side_favorite"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(
                                    if (isFavorite) R.drawable.ic_favorite_filled
                                    else R.drawable.ic_favorite_border
                                ),
                                contentDescription = if (isFavorite) strings.swipeDislikeLabel else strings.swipeFavoriteLabel,
                                tint = if (isFavorite) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        IconButton(
                            onClick = { onShareClick?.invoke() },
                            enabled = onShareClick != null,
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("side_share"),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_share),
                                contentDescription = strings.shareDesc,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        IconButton(
                            onClick = { onDeleteClick?.invoke() },
                            enabled = onDeleteClick != null,
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("side_trash"),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_delete),
                                contentDescription = strings.trashButton,
                                tint = MaterialTheme.colorScheme.error.copy(alpha = 0.88f),
                                modifier = Modifier.size(20.dp),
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
private fun SeekPill(
    positionMs: Long,
    durationMs: Long,
    dragging: Boolean,
    dragFraction: Float,
    onDragStart: (Float) -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: () -> Unit,
    onTap: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val primary = MaterialTheme.colorScheme.primary
    val inactive = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.22f)

    Box(
        modifier
            .height(26.dp)
            .pointerInput(durationMs) {
                detectTapGestures { offset ->
                    if (durationMs > 0) {
                        val f = (offset.x / size.width).coerceIn(0f, 1f)
                        onTap((f * durationMs).toLong())
                    }
                }
            }
            .pointerInput(durationMs) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        if (durationMs > 0) {
                            onDragStart((offset.x / size.width).coerceIn(0f, 1f))
                        }
                    },
                    onDragEnd = { onDragEnd() },
                    onDragCancel = { onDragEnd() },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        if (durationMs > 0) {
                            onDrag((change.position.x / size.width).coerceIn(0f, 1f))
                        }
                    },
                )
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val trackH = 3.5.dp.toPx()
            val thumbR = if (dragging) 7.dp.toPx() else 5.dp.toPx()
            val cy = size.height / 2f
            val fraction = when {
                durationMs <= 0 -> 0f
                dragging -> dragFraction.coerceIn(0f, 1f)
                else -> (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
            }
            val activeEnd = size.width * fraction
            val thumbX = activeEnd.coerceIn(thumbR, size.width - thumbR)

            drawRoundRect(
                color = inactive,
                topLeft = Offset(0f, cy - trackH / 2f),
                size = Size(size.width, trackH),
                cornerRadius = CornerRadius(trackH / 2f, trackH / 2f),
            )
            if (activeEnd > 0f) {
                drawRoundRect(
                    color = primary,
                    topLeft = Offset(0f, cy - trackH / 2f),
                    size = Size(activeEnd.coerceAtLeast(trackH / 2f), trackH),
                    cornerRadius = CornerRadius(trackH / 2f, trackH / 2f),
                )
            }
            drawCircle(color = primary, radius = thumbR, center = Offset(thumbX, cy))
        }
    }
}

private fun formatTime(ms: Long): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    return String.format(Locale.US, "%d:%02d", totalSec / 60, totalSec % 60)
}

package ir.mariaplayer.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import ir.mariaplayer.R
import ir.mariaplayer.data.Track
import ir.mariaplayer.data.TrackBookmark
import ir.mariaplayer.i18n.LocalStrings
import ir.mariaplayer.playback.LocalPlaybackRepository
import ir.mariaplayer.playback.PlaybackRepository
import ir.mariaplayer.playback.PlaybackSnapshot
import ir.mariaplayer.playback.SeekBarWithMarkers
import ir.mariaplayer.playback.SeekStepButton
import ir.mariaplayer.playback.formatClockTime
import java.util.Locale
import kotlin.math.abs

@Composable
internal fun LyricsQuickAction(
    @DrawableRes iconRes: Int,
    contentDescription: String,
    badge: String?,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val tint = when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.32f)
        active -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Column(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (active) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                else Color.Transparent
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 6.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            painterResource(iconRes),
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(20.dp),
        )
        if (!badge.isNullOrBlank()) {
            Spacer(Modifier.height(1.dp))
            Text(
                text = badge,
                color = tint,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Clip,
            )
        }
    }
}

@Composable
private fun LyricsSpeedQuickAction(
    speed: Float,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    repository: PlaybackRepository?,
    modifier: Modifier = Modifier,
) {
    val s = LocalStrings.current
    Box(modifier, contentAlignment = Alignment.Center) {
        val speedActive = abs(speed - 1.0f) > 0.02f
        LyricsQuickAction(
            iconRes = R.drawable.ic_speed,
            contentDescription = s.speedLabel(String.format(Locale.US, "%.2gx", speed)),
            badge = if (speedActive) String.format(Locale.US, "%.2gx", speed) else null,
            active = speedActive,
            onClick = { onExpandedChange(true) },
            modifier = Modifier.fillMaxWidth().testTag("lyrics_speed_btn"),
        )
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { onExpandedChange(false) },
        ) {
            listOf(0.75f, 0.9f, 1.0f, 1.15f, 1.25f, 1.5f, 2.0f).forEach { sp ->
                DropdownMenuItem(
                    text = { Text(String.format(Locale.US, "%.2gx", sp)) },
                    onClick = {
                        repository?.setPlaybackSpeed(sp)
                        onExpandedChange(false)
                    },
                )
            }
        }
    }
}

@Composable
private fun LyricsSleepQuickAction(
    sleepRemainingMs: Long?,
    sleepEndOfTrack: Boolean,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    repository: PlaybackRepository?,
    modifier: Modifier = Modifier,
) {
    val s = LocalStrings.current
    Box(modifier, contentAlignment = Alignment.Center) {
        val sleepActive = sleepRemainingMs != null || sleepEndOfTrack
        val sleepBadge = when {
            sleepEndOfTrack -> "1♪"
            sleepRemainingMs != null -> {
                val mins = ((sleepRemainingMs + 59_000L) / 60_000L).coerceAtLeast(1)
                s.sleepMinutesShort(mins.toInt())
            }
            else -> null
        }
        LyricsQuickAction(
            iconRes = R.drawable.ic_sleep_timer,
            contentDescription = s.sleepTimerButton,
            badge = sleepBadge,
            active = sleepActive,
            onClick = { onExpandedChange(true) },
            modifier = Modifier.fillMaxWidth().testTag("lyrics_sleep_btn"),
        )
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { onExpandedChange(false) },
        ) {
            DropdownMenuItem(
                text = { Text(s.sleepOff) },
                onClick = { repository?.setSleepTimerMinutes(null); onExpandedChange(false) },
            )
            DropdownMenuItem(
                text = { Text(s.sleepEndOfTrack) },
                onClick = { repository?.setSleepEndOfTrack(true); onExpandedChange(false) },
            )
            listOf(10, 20, 30, 45, 60).forEach { min ->
                DropdownMenuItem(
                    text = { Text(s.sleepMinutes(min)) },
                    onClick = { repository?.setSleepTimerMinutes(min); onExpandedChange(false) },
                )
            }
        }
    }
}

@Composable
internal fun LyricsControlsBar(
    controller: MediaController,
    repository: PlaybackRepository?,
    snap: PlaybackSnapshot?,
    allTracks: List<Track>,
    currentTrack: Track?,
    bookmarks: List<TrackBookmark>,
    positionMs: Long,
    durationMs: Long,
    playing: Boolean,
    compact: Boolean = false,
    onAddToPlaylist: ((Track) -> Unit)?,
    onShareRequest: ((Track) -> Unit)?,
    onOpenBookmarks: () -> Unit,
    onMenuExpandedChange: (Boolean) -> Unit = {},
) {
    val s = LocalStrings.current
    val onSurface = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    var speedMenuOpen by remember { mutableStateOf(false) }
    var sleepMenuOpen by remember { mutableStateOf(false) }

    LaunchedEffect(speedMenuOpen, sleepMenuOpen) {
        onMenuExpandedChange(speedMenuOpen || sleepMenuOpen)
    }

    val shuffleOn = snap?.shuffleEnabled ?: controller.shuffleModeEnabled
    val repeatMode = snap?.repeatMode ?: controller.repeatMode
    val speed = snap?.playbackSpeed ?: controller.playbackParameters.speed
    val abStartMs = snap?.abStartMs
    val abEndMs = snap?.abEndMs
    val sleepRemainingMs = snap?.sleepRemainingMs
    val sleepEndOfTrack = snap?.sleepEndOfTrack ?: false

    val quickActionsRow: @Composable (Modifier) -> Unit = { rowMod ->
        Row(
            rowMod,
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LyricsQuickAction(
                iconRes = R.drawable.ic_share,
                contentDescription = s.shareDesc,
                badge = null,
                active = false,
                enabled = currentTrack != null && onShareRequest != null,
                onClick = { if (currentTrack != null) onShareRequest?.invoke(currentTrack) },
                modifier = Modifier.weight(1f).testTag("lyrics_share_btn"),
            )
            LyricsQuickAction(
                iconRes = R.drawable.ic_shuffle,
                contentDescription = s.shuffleDesc,
                badge = null,
                active = shuffleOn,
                onClick = { repository?.toggleShuffle(allTracks) },
                modifier = Modifier.weight(1f).testTag("lyrics_shuffle_btn"),
            )
            LyricsQuickAction(
                iconRes = if (repeatMode == Player.REPEAT_MODE_ONE) R.drawable.ic_repeat_one else R.drawable.ic_repeat,
                contentDescription = "Repeat mode",
                badge = null,
                active = repeatMode != Player.REPEAT_MODE_OFF,
                onClick = { repository?.cycleRepeatMode() },
                modifier = Modifier.weight(1f).testTag("lyrics_repeat_btn"),
            )
            LyricsSpeedQuickAction(
                speed = speed,
                expanded = speedMenuOpen,
                onExpandedChange = { speedMenuOpen = it },
                repository = repository,
                modifier = Modifier.weight(1f),
            )
            LyricsSleepQuickAction(
                sleepRemainingMs = sleepRemainingMs,
                sleepEndOfTrack = sleepEndOfTrack,
                expanded = sleepMenuOpen,
                onExpandedChange = { sleepMenuOpen = it },
                repository = repository,
                modifier = Modifier.weight(1f),
            )
            LyricsQuickAction(
                iconRes = R.drawable.ic_ab_loop,
                contentDescription = s.abLoopButton,
                badge = when {
                    abEndMs != null -> "A↔B"
                    abStartMs != null -> "A"
                    else -> null
                },
                active = abStartMs != null,
                onClick = { repository?.toggleAbLoopPoint() },
                modifier = Modifier.weight(1f).testTag("lyrics_ab_btn"),
            )
            LyricsQuickAction(
                iconRes = R.drawable.ic_bookmark,
                contentDescription = s.bookmarksButton,
                badge = if (bookmarks.isNotEmpty()) "${bookmarks.size}" else null,
                active = bookmarks.isNotEmpty(),
                enabled = currentTrack != null,
                onClick = onOpenBookmarks,
                modifier = Modifier.weight(1f).testTag("lyrics_bookmarks_btn"),
            )
        }
    }

    val transportRow: @Composable (Modifier) -> Unit = { rowMod ->
        Row(
            rowMod,
            horizontalArrangement = if (compact) Arrangement.spacedBy(4.dp) else Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = {
                    if (repository != null) repository.skipPrevious()
                    else runCatching { controller.seekToPreviousMediaItem() }
                },
                enabled = controller.hasPreviousMediaItem(),
                modifier = Modifier.minimumInteractiveComponentSize().testTag("lyrics_prev"),
            ) {
                Icon(
                    painterResource(R.drawable.ic_skip_previous),
                    "Previous",
                    tint = onSurface.copy(alpha = if (controller.hasPreviousMediaItem()) 1f else 0.3f),
                    modifier = Modifier.size(if (compact) 26.dp else 30.dp),
                )
            }

            SeekStepButton(
                seconds = -15,
                sizeDp = if (compact) 46.dp else 50.dp,
                onClick = {
                    runCatching {
                        val newPos = (controller.currentPosition - 15_000L).coerceAtLeast(0L)
                        controller.seekTo(newPos)
                    }
                },
                contentDescription = "Rewind 15s",
                modifier = Modifier.testTag("lyrics_rew15"),
            )

            Box(
                Modifier
                    .size(if (compact) 48.dp else 58.dp)
                    .clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.primary)
                    .clickable {
                        if (repository != null) repository.togglePlayPause()
                        else if (playing) controller.pause() else controller.play()
                    }
                    .testTag("lyrics_play_pause"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play_arrow),
                    if (playing) "Pause" else "Play",
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(if (compact) 28.dp else 34.dp),
                )
            }

            SeekStepButton(
                seconds = 30,
                sizeDp = if (compact) 46.dp else 50.dp,
                onClick = {
                    runCatching {
                        val raw = controller.currentPosition + 30_000L
                        val newPos = if (durationMs > 0) raw.coerceAtMost(durationMs) else raw
                        controller.seekTo(newPos)
                    }
                },
                contentDescription = "Forward 30s",
                modifier = Modifier.testTag("lyrics_fwd30"),
            )

            IconButton(
                onClick = {
                    if (repository != null) repository.skipNext()
                    else runCatching { controller.seekToNextMediaItem() }
                },
                enabled = controller.hasNextMediaItem(),
                modifier = Modifier.minimumInteractiveComponentSize().testTag("lyrics_next"),
            ) {
                Icon(
                    painterResource(R.drawable.ic_skip_next),
                    "Next",
                    tint = onSurface.copy(alpha = if (controller.hasNextMediaItem()) 1f else 0.3f),
                    modifier = Modifier.size(if (compact) 26.dp else 30.dp),
                )
            }
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                horizontal = 12.dp,
                vertical = if (compact) 6.dp else 10.dp,
            ),
        shape = RoundedCornerShape(if (compact) 22.dp else 26.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
        tonalElevation = 2.dp,
    ) {
        if (compact) {
            BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
                val wideLandscape = maxWidth >= 600.dp
                Column(Modifier.fillMaxWidth()) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                formatClockTime(positionMs),
                                color = muted,
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            )
                            Box(Modifier.weight(1f)) {
                                SeekBarWithMarkers(
                                    positionMs = positionMs,
                                    durationMs = durationMs,
                                    abStartMs = abStartMs,
                                    abEndMs = abEndMs,
                                    bookmarks = bookmarks,
                                    onSeek = { controller.seekTo(it) },
                                )
                            }
                            if (abStartMs != null) {
                                val abLabel = if (abEndMs != null) "A↔B" else "A:${formatClockTime(abStartMs)}"
                                Text(
                                    abLabel,
                                    color = MaterialTheme.colorScheme.tertiary,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            Text(
                                formatClockTime(durationMs),
                                color = muted,
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            )
                        }
                        if (wideLandscape) {
                            Spacer(Modifier.height(2.dp))
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                transportRow(Modifier)
                                Box(
                                    Modifier
                                        .width(1.dp)
                                        .height(28.dp)
                                        .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                                )
                                quickActionsRow(Modifier.weight(1f))
                            }
                        } else {
                            quickActionsRow(Modifier.fillMaxWidth())
                            Spacer(Modifier.height(2.dp))
                            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                transportRow(Modifier)
                            }
                        }
                    }
                }
            }
        } else {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                quickActionsRow(Modifier.fillMaxWidth())
                Spacer(Modifier.height(4.dp))
                SeekBarWithMarkers(
                    positionMs = positionMs,
                    durationMs = durationMs,
                    abStartMs = abStartMs,
                    abEndMs = abEndMs,
                    bookmarks = bookmarks,
                    onSeek = { controller.seekTo(it) },
                )
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            formatClockTime(positionMs),
                            color = muted,
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        )
                        if (abStartMs != null) {
                            val abLabel = if (abEndMs != null) {
                                "A-B: ${formatClockTime(abStartMs)} ↔ ${formatClockTime(abEndMs)}"
                            } else {
                                s.abSetA(formatClockTime(abStartMs))
                            }
                            Text(
                                abLabel,
                                color = MaterialTheme.colorScheme.tertiary,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        Text(
                            formatClockTime(durationMs),
                            color = muted,
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    transportRow(Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
internal fun LyricsLeftQuickRail(
    controller: MediaController,
    repository: PlaybackRepository?,
    snap: PlaybackSnapshot?,
    allTracks: List<Track>,
    currentTrack: Track?,
    bookmarks: List<TrackBookmark>,
    twoColumn: Boolean = false,
    onShareRequest: ((Track) -> Unit)?,
    onOpenBookmarks: () -> Unit,
    onMenuExpandedChange: (Boolean) -> Unit,
) {
    val s = LocalStrings.current
    var speedMenuOpen by remember { mutableStateOf(false) }
    var sleepMenuOpen by remember { mutableStateOf(false) }

    LaunchedEffect(speedMenuOpen, sleepMenuOpen) {
        onMenuExpandedChange(speedMenuOpen || sleepMenuOpen)
    }

    val shuffleOn = snap?.shuffleEnabled ?: controller.shuffleModeEnabled
    val repeatMode = snap?.repeatMode ?: controller.repeatMode
    val speed = snap?.playbackSpeed ?: controller.playbackParameters.speed
    val abStartMs = snap?.abStartMs
    val abEndMs = snap?.abEndMs
    val sleepRemainingMs = snap?.sleepRemainingMs
    val sleepEndOfTrack = snap?.sleepEndOfTrack ?: false

    val shareBtn: @Composable (Modifier) -> Unit = { mod ->
        LyricsQuickAction(
            iconRes = R.drawable.ic_share,
            contentDescription = s.shareDesc,
            badge = null,
            active = false,
            enabled = currentTrack != null && onShareRequest != null,
            onClick = { if (currentTrack != null) onShareRequest?.invoke(currentTrack) },
            modifier = mod.testTag("lyrics_share_btn"),
        )
    }
    val shuffleBtn: @Composable (Modifier) -> Unit = { mod ->
        LyricsQuickAction(
            iconRes = R.drawable.ic_shuffle,
            contentDescription = s.shuffleDesc,
            badge = null,
            active = shuffleOn,
            onClick = { repository?.toggleShuffle(allTracks) },
            modifier = mod.testTag("lyrics_shuffle_btn"),
        )
    }
    val repeatBtn: @Composable (Modifier) -> Unit = { mod ->
        LyricsQuickAction(
            iconRes = if (repeatMode == Player.REPEAT_MODE_ONE) R.drawable.ic_repeat_one else R.drawable.ic_repeat,
            contentDescription = "Repeat mode",
            badge = null,
            active = repeatMode != Player.REPEAT_MODE_OFF,
            onClick = { repository?.cycleRepeatMode() },
            modifier = mod.testTag("lyrics_repeat_btn"),
        )
    }
    val speedBtn: @Composable (Modifier) -> Unit = { mod ->
        LyricsSpeedQuickAction(
            speed = speed,
            expanded = speedMenuOpen,
            onExpandedChange = { speedMenuOpen = it },
            repository = repository,
            modifier = mod,
        )
    }
    val sleepBtn: @Composable (Modifier) -> Unit = { mod ->
        LyricsSleepQuickAction(
            sleepRemainingMs = sleepRemainingMs,
            sleepEndOfTrack = sleepEndOfTrack,
            expanded = sleepMenuOpen,
            onExpandedChange = { sleepMenuOpen = it },
            repository = repository,
            modifier = mod,
        )
    }
    val abBtn: @Composable (Modifier) -> Unit = { mod ->
        LyricsQuickAction(
            iconRes = R.drawable.ic_ab_loop,
            contentDescription = s.abLoopButton,
            badge = when {
                abEndMs != null -> "A↔B"
                abStartMs != null -> "A"
                else -> null
            },
            active = abStartMs != null,
            onClick = { repository?.toggleAbLoopPoint() },
            modifier = mod.testTag("lyrics_ab_btn"),
        )
    }
    val bookmarkBtn: @Composable (Modifier) -> Unit = { mod ->
        LyricsQuickAction(
            iconRes = R.drawable.ic_bookmark,
            contentDescription = s.bookmarksButton,
            badge = if (bookmarks.isNotEmpty()) "${bookmarks.size}" else null,
            active = bookmarks.isNotEmpty(),
            enabled = currentTrack != null,
            onClick = onOpenBookmarks,
            modifier = mod.testTag("lyrics_bookmarks_btn"),
        )
    }

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
        tonalElevation = 2.dp,
    ) {
        if (twoColumn) {
            Column(
                modifier = Modifier
                    .width(98.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 6.dp, horizontal = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(Modifier.fillMaxWidth()) {
                    shareBtn(Modifier.weight(1f))
                    shuffleBtn(Modifier.weight(1f))
                }
                Row(Modifier.fillMaxWidth()) {
                    repeatBtn(Modifier.weight(1f))
                    speedBtn(Modifier.weight(1f))
                }
                Row(Modifier.fillMaxWidth()) {
                    sleepBtn(Modifier.weight(1f))
                    abBtn(Modifier.weight(1f))
                }
                bookmarkBtn(Modifier.fillMaxWidth())
            }
        } else {
            Column(
                modifier = Modifier
                    .width(50.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 6.dp, horizontal = 3.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                shareBtn(Modifier.fillMaxWidth())
                shuffleBtn(Modifier.fillMaxWidth())
                repeatBtn(Modifier.fillMaxWidth())
                speedBtn(Modifier.fillMaxWidth())
                sleepBtn(Modifier.fillMaxWidth())
                abBtn(Modifier.fillMaxWidth())
                bookmarkBtn(Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
internal fun LyricsLandscapeSideControls(
    controller: MediaController,
    repository: PlaybackRepository?,
    snap: PlaybackSnapshot?,
    allTracks: List<Track>,
    currentTrack: Track?,
    bookmarks: List<TrackBookmark>,
    positionMs: Long,
    durationMs: Long,
    playing: Boolean,
    onShareRequest: ((Track) -> Unit)?,
    onOpenBookmarks: () -> Unit,
    onMenuExpandedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val s = LocalStrings.current
    val onSurface = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    var speedMenuOpen by remember { mutableStateOf(false) }
    var sleepMenuOpen by remember { mutableStateOf(false) }

    LaunchedEffect(speedMenuOpen, sleepMenuOpen) {
        onMenuExpandedChange(speedMenuOpen || sleepMenuOpen)
    }

    val shuffleOn = snap?.shuffleEnabled ?: controller.shuffleModeEnabled
    val repeatMode = snap?.repeatMode ?: controller.repeatMode
    val speed = snap?.playbackSpeed ?: controller.playbackParameters.speed
    val abStartMs = snap?.abStartMs
    val abEndMs = snap?.abEndMs
    val sleepRemainingMs = snap?.sleepRemainingMs
    val sleepEndOfTrack = snap?.sleepEndOfTrack ?: false

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
            tonalElevation = 2.dp,
        ) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(Modifier.fillMaxWidth()) {
                        SeekBarWithMarkers(
                            positionMs = positionMs,
                            durationMs = durationMs,
                            abStartMs = abStartMs,
                            abEndMs = abEndMs,
                            bookmarks = bookmarks,
                            onSeek = { controller.seekTo(it) },
                        )
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                formatClockTime(positionMs),
                                color = muted,
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            )
                            if (abStartMs != null) {
                                Text(
                                    if (abEndMs != null) "A↔B" else "A:${formatClockTime(abStartMs)}",
                                    color = MaterialTheme.colorScheme.tertiary,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            Text(
                                formatClockTime(durationMs),
                                color = muted,
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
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
                                .minimumInteractiveComponentSize()
                                .clip(CircleShape)
                                .clickable(enabled = controller.hasPreviousMediaItem()) {
                                    if (repository != null) repository.skipPrevious()
                                    else runCatching { controller.seekToPreviousMediaItem() }
                                }
                                .testTag("lyrics_prev"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_skip_previous),
                                "Previous",
                                tint = onSurface.copy(alpha = if (controller.hasPreviousMediaItem()) 1f else 0.3f),
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            SeekStepButton(
                                seconds = -15,
                                sizeDp = 36.dp,
                                onClick = {
                                    runCatching {
                                        val newPos = (controller.currentPosition - 15_000L).coerceAtLeast(0L)
                                        controller.seekTo(newPos)
                                    }
                                },
                                contentDescription = "Rewind 15s",
                                modifier = Modifier.testTag("lyrics_rew15"),
                            )
                        }
                        Box(Modifier.weight(1.15f), contentAlignment = Alignment.Center) {
                            Box(
                                Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(46.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary)
                                    .clickable {
                                        if (repository != null) repository.togglePlayPause()
                                        else if (playing) controller.pause() else controller.play()
                                    }
                                    .testTag("lyrics_play_pause"),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    painterResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play_arrow),
                                    if (playing) "Pause" else "Play",
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(24.dp),
                                )
                            }
                        }
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            SeekStepButton(
                                seconds = 30,
                                sizeDp = 36.dp,
                                onClick = {
                                    runCatching {
                                        val raw = controller.currentPosition + 30_000L
                                        val newPos = if (durationMs > 0) raw.coerceAtMost(durationMs) else raw
                                        controller.seekTo(newPos)
                                    }
                                },
                                contentDescription = "Forward 30s",
                                modifier = Modifier.testTag("lyrics_fwd30"),
                            )
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .clip(CircleShape)
                                .clickable(enabled = controller.hasNextMediaItem()) {
                                    if (repository != null) repository.skipNext()
                                    else runCatching { controller.seekToNextMediaItem() }
                                }
                                .testTag("lyrics_next"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_skip_next),
                                "Next",
                                tint = onSurface.copy(alpha = if (controller.hasNextMediaItem()) 1f else 0.3f),
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }

                    Row(Modifier.fillMaxWidth()) {
                        LyricsQuickAction(
                            iconRes = R.drawable.ic_share,
                            contentDescription = s.shareDesc,
                            badge = null,
                            active = false,
                            enabled = currentTrack != null && onShareRequest != null,
                            onClick = { if (currentTrack != null) onShareRequest?.invoke(currentTrack) },
                            modifier = Modifier.weight(1f).testTag("lyrics_share_btn"),
                        )
                        LyricsQuickAction(
                            iconRes = R.drawable.ic_shuffle,
                            contentDescription = s.shuffleDesc,
                            badge = null,
                            active = shuffleOn,
                            onClick = { repository?.toggleShuffle(allTracks) },
                            modifier = Modifier.weight(1f).testTag("lyrics_shuffle_btn"),
                        )
                        LyricsQuickAction(
                            iconRes = if (repeatMode == Player.REPEAT_MODE_ONE) R.drawable.ic_repeat_one else R.drawable.ic_repeat,
                            contentDescription = "Repeat mode",
                            badge = null,
                            active = repeatMode != Player.REPEAT_MODE_OFF,
                            onClick = { repository?.cycleRepeatMode() },
                            modifier = Modifier.weight(1f).testTag("lyrics_repeat_btn"),
                        )
                        LyricsSpeedQuickAction(
                            speed = speed,
                            expanded = speedMenuOpen,
                            onExpandedChange = { speedMenuOpen = it },
                            repository = repository,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    Row(Modifier.fillMaxWidth()) {
                        LyricsSleepQuickAction(
                            sleepRemainingMs = sleepRemainingMs,
                            sleepEndOfTrack = sleepEndOfTrack,
                            expanded = sleepMenuOpen,
                            onExpandedChange = { sleepMenuOpen = it },
                            repository = repository,
                            modifier = Modifier.weight(1f),
                        )
                        LyricsQuickAction(
                            iconRes = R.drawable.ic_ab_loop,
                            contentDescription = s.abLoopButton,
                            badge = when {
                                abEndMs != null -> "A↔B"
                                abStartMs != null -> "A"
                                else -> null
                            },
                            active = abStartMs != null,
                            onClick = { repository?.toggleAbLoopPoint() },
                            modifier = Modifier.weight(1f).testTag("lyrics_ab_btn"),
                        )
                        LyricsQuickAction(
                            iconRes = R.drawable.ic_bookmark,
                            contentDescription = s.bookmarksButton,
                            badge = if (bookmarks.isNotEmpty()) "${bookmarks.size}" else null,
                            active = bookmarks.isNotEmpty(),
                            enabled = currentTrack != null,
                            onClick = onOpenBookmarks,
                            modifier = Modifier.weight(1f).testTag("lyrics_bookmarks_btn"),
                        )
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
internal fun LyricsRightTransportRail(
    controller: MediaController,
    durationMs: Long,
    playing: Boolean,
) {
    val onSurface = MaterialTheme.colorScheme.onSurface
    val repo = LocalPlaybackRepository.current
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
        tonalElevation = 2.dp,
    ) {
        Column(
            modifier = Modifier
                .width(54.dp)
                .verticalScroll(rememberScrollState())
                .padding(vertical = 8.dp, horizontal = 3.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            IconButton(
                onClick = {
                    if (repo != null) repo.skipNext()
                    else runCatching { controller.seekToNextMediaItem() }
                },
                enabled = controller.hasNextMediaItem(),
                modifier = Modifier.minimumInteractiveComponentSize().testTag("lyrics_next"),
            ) {
                Icon(
                    painterResource(R.drawable.ic_skip_next),
                    "Next",
                    tint = onSurface.copy(alpha = if (controller.hasNextMediaItem()) 1f else 0.3f),
                    modifier = Modifier.size(26.dp),
                )
            }
            SeekStepButton(
                seconds = 30,
                sizeDp = 42.dp,
                onClick = {
                    runCatching {
                        val raw = controller.currentPosition + 30_000L
                        val newPos = if (durationMs > 0) raw.coerceAtMost(durationMs) else raw
                        controller.seekTo(newPos)
                    }
                },
                contentDescription = "Forward 30s",
                modifier = Modifier.testTag("lyrics_fwd30"),
            )
            Box(
                Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
                    .clickable {
                        if (repo != null) repo.togglePlayPause()
                        else if (playing) controller.pause() else controller.play()
                    }
                    .testTag("lyrics_play_pause"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play_arrow),
                    if (playing) "Pause" else "Play",
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(26.dp),
                )
            }
            SeekStepButton(
                seconds = -15,
                sizeDp = 42.dp,
                onClick = {
                    runCatching {
                        val newPos = (controller.currentPosition - 15_000L).coerceAtLeast(0L)
                        controller.seekTo(newPos)
                    }
                },
                contentDescription = "Rewind 15s",
                modifier = Modifier.testTag("lyrics_rew15"),
            )
            IconButton(
                onClick = {
                    if (repo != null) repo.skipPrevious()
                    else runCatching { controller.seekToPreviousMediaItem() }
                },
                enabled = controller.hasPreviousMediaItem(),
                modifier = Modifier.minimumInteractiveComponentSize().testTag("lyrics_prev"),
            ) {
                Icon(
                    painterResource(R.drawable.ic_skip_previous),
                    "Previous",
                    tint = onSurface.copy(alpha = if (controller.hasPreviousMediaItem()) 1f else 0.3f),
                    modifier = Modifier.size(26.dp),
                )
            }
        }
    }
}

@Composable
internal fun LyricsSlimSeekPill(
    controller: MediaController,
    snap: PlaybackSnapshot?,
    bookmarks: List<TrackBookmark>,
    positionMs: Long,
    durationMs: Long,
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val abStartMs = snap?.abStartMs
    val abEndMs = snap?.abEndMs

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.60f)),
        tonalElevation = 2.dp,
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                formatClockTime(positionMs),
                color = muted,
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
            )
            Box(Modifier.weight(1f)) {
                SeekBarWithMarkers(
                    positionMs = positionMs,
                    durationMs = durationMs,
                    abStartMs = abStartMs,
                    abEndMs = abEndMs,
                    bookmarks = bookmarks,
                    onSeek = { controller.seekTo(it) },
                )
            }
            if (abStartMs != null) {
                val abLabel = if (abEndMs != null) "A↔B" else "A:${formatClockTime(abStartMs)}"
                Text(
                    abLabel,
                    color = MaterialTheme.colorScheme.tertiary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Text(
                formatClockTime(durationMs),
                color = muted,
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DisplaySettingsSheet(
    prefs: DisplayPrefs,
    onChange: (DisplayPrefs) -> Unit,
    onDismiss: () -> Unit,
) {
    val s = LocalStrings.current
    val isLightBg = MaterialTheme.colorScheme.background.luminance() > 0.5f
    val previewActiveColor = if (prefs.colorActive == 0xFFFFFDF8L) {
        if (isLightBg) MaterialTheme.colorScheme.primary else Color(0xFFFFFDF8L)
    } else {
        Color(prefs.colorActive)
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 8.dp)
                .navigationBarsPadding()
        ) {
            Text(s.lyricsPreviewLabel, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(6.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        "♪  Lyrics preview",
                        color = previewActiveColor,
                        fontSize = prefs.activeFontSize.coerceAtMost(36).sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Next line in queue",
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                        fontSize = prefs.fontSize.coerceAtMost(28).sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            Text(s.lyricsSettingsSize, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            Text(
                s.lyricsInactiveSizeLabel(prefs.fontSize),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Slider(
                value = prefs.fontSize.toFloat(),
                onValueChange = { onChange(prefs.copy(fontSize = it.toInt().coerceIn(14, 40))) },
                valueRange = 14f..40f,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                s.lyricsActiveSizeLabel(prefs.activeFontSize),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Slider(
                value = prefs.activeFontSize.toFloat(),
                onValueChange = { onChange(prefs.copy(activeFontSize = it.toInt().coerceIn(20, 64))) },
                valueRange = 20f..64f,
            )
            Spacer(Modifier.height(14.dp))
            Text(s.lyricsSettingsActiveColor, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                items(
                    listOf(
                        0xFFFFFDF8L, 0xFFF2DCEBL, 0xFF7928F5L, 0xFF2196F3L,
                        0xFF4CAF50L, 0xFFFFC107L, 0xFFFF5722L, 0xFFE91E63L,
                        0xFF00BCD4L, 0xFF9C27B0L, 0xFF8BC34AL, 0xFF607D8BL,
                    )
                ) { argb ->
                    val swatchColor = if (argb == 0xFFFFFDF8L) MaterialTheme.colorScheme.primary else Color(argb)
                    val selected = prefs.colorActive == argb
                    val checkTint = if (swatchColor.luminance() > 0.5f) Color.Black else Color.White
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable { onChange(prefs.copy(colorActive = argb)) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(swatchColor)
                                .then(
                                    if (selected) Modifier.border(
                                        width = 2.5.dp,
                                        color = MaterialTheme.colorScheme.onBackground,
                                        shape = CircleShape,
                                    ) else Modifier
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (selected) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_check),
                                    contentDescription = null,
                                    tint = checkTint,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(s.lyricsSettingsTranslate, style = MaterialTheme.typography.titleMedium)
                    Text(
                        s.lyricsSettingsTranslateHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = prefs.showTranslation,
                    onCheckedChange = { onChange(prefs.copy(showTranslation = it)) },
                )
            }
            if (prefs.showTranslation) {
                Spacer(Modifier.height(10.dp))
                Text(s.lyricsSettingsTargetLang, style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(
                        listOf(
                            "fa" to "فارسی", "en" to "English",
                            "ar" to "العربية", "tr" to "Türkçe",
                            "ru" to "Русский", "de" to "Deutsch",
                            "fr" to "Français", "es" to "Español",
                        )
                    ) { (code, label) ->
                        FilterChip(
                            selected = prefs.translationLang == code,
                            onClick = { onChange(prefs.copy(translationLang = code)) },
                            label = { Text(label) },
                        )
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

package ir.mariaplayer.ui

import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ir.mariaplayer.R
import ir.mariaplayer.art.AlbumArtCache
import ir.mariaplayer.data.Track
import ir.mariaplayer.i18n.LocalStrings
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private enum class SwipeEffectKind {
    NONE,
    HEART_EXPLOSION,
    HEART_DISLIKE,
    SMOKE_VANISH,
    RESTORE_SPARK,
}

private val FavoriteRose = Color(0xFFFF3366)
private val FavoriteGlow = Color(0xFFFF7597)
private val DislikeSlate = Color(0xFF64748B)
private val RestoreEmerald = Color(0xFF10B981)
private val TrashCrimson = Color(0xFFDC2626)
private val SelectBlueDark = Color(0xFF4C8DFF)
private val SelectBlueLight = Color(0xFF1D4ED8)
private val SelectContainerDark = Color(0xFF16294A)
private val SelectContainerLight = Color(0xFFDBEAFE)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TrackSwipeRow(
    title: String,
    subtitle: String,
    isFavorite: Boolean,
    onFavClick: () -> Unit,
    onDeleteClick: (() -> Unit)?,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    isActive: Boolean = false,
    isPlaying: Boolean = false,
    isSelected: Boolean = false,
    selectionMode: Boolean = false,
    track: Track? = null,
    showAlbumArt: Boolean = true,
    savedPositionMs: Long = 0L,
    restoreMode: Boolean = false,
    onRestoreClick: (() -> Unit)? = null,
    deleteIsPermanent: Boolean = false,
) {
    val context = LocalContext.current
    val strings = LocalStrings.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val originalDirection = LocalLayoutDirection.current

    val rowKey = track?.id ?: title
    val offsetX = remember(rowKey) { Animatable(0f) }
    val effectProgress = remember(rowKey) { Animatable(0f) }
    val cardAlpha = remember(rowKey) { Animatable(1f) }
    val cardScale = remember(rowKey) { Animatable(1f) }
    var activeEffect by remember(rowKey) { mutableStateOf(SwipeEffectKind.NONE) }
    var effectTriggerXFraction by remember(rowKey) { mutableStateOf(0.25f) }
    var actionInFlight by remember(rowKey) { mutableStateOf(false) }
    var crossedHaptic by remember(rowKey) { mutableStateOf(false) }

    val latestIsFavorite by rememberUpdatedState(isFavorite)
    val latestRestoreMode by rememberUpdatedState(restoreMode)
    val latestDeleteIsPermanent by rememberUpdatedState(deleteIsPermanent)
    val latestOnFavClick by rememberUpdatedState(onFavClick)
    val latestOnDeleteClick by rememberUpdatedState(onDeleteClick)
    val latestOnRestoreClick by rememberUpdatedState(onRestoreClick)

    val thresholdPx = with(density) { 86.dp.toPx() }
    val maxDragPx = with(density) { 154.dp.toPx() }
    val canSwipeRight = !restoreMode || latestOnRestoreClick != null
    val canSwipeLeft = latestOnDeleteClick != null

    val art by produceState<Bitmap?>(
        initialValue = if (showAlbumArt) track?.let { AlbumArtCache.peek(it.id) } else null,
        key1 = track?.id,
        key2 = showAlbumArt,
    ) {
        if (!showAlbumArt) {
            value = null
            return@produceState
        }
        if (track != null && value == null) {
            value = AlbumArtCache.get(context, track.id, track.contentUri)
        }
    }

    val resumeFraction = if (track != null && track.durationMs > 5_000L && savedPositionMs > 1_000L) {
        (savedPositionMs.toFloat() / track.durationMs.toFloat()).coerceIn(0.03f, 0.97f)
    } else 0f

    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val selectAccent = if (isDark) SelectBlueDark else SelectBlueLight
    val selectContainer = if (isDark) SelectContainerDark else SelectContainerLight

    val targetContainer = when {
        isSelected -> selectContainer.copy(alpha = 0.96f)
        isActive -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.90f)
        isFavorite && !restoreMode ->
            MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.97f)
        else -> MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.96f)
    }
    val targetBorder = when {
        isSelected -> selectAccent
        isActive && isFavorite && !restoreMode -> FavoriteRose.copy(alpha = 0.92f)
        isActive -> MaterialTheme.colorScheme.secondary.copy(alpha = 0.88f)
        isFavorite && !restoreMode -> FavoriteRose.copy(alpha = 0.70f)
        else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.52f)
    }
    val containerColor by animateColorAsState(targetContainer, tween(200), label = "rowBg")
    val borderColor by animateColorAsState(targetBorder, tween(200), label = "rowBorder")
    val cardShape = MaterialTheme.shapes.large

    val dragState = rememberDraggableState { delta ->
        if (actionInFlight) return@rememberDraggableState
        val cur = offsetX.value
        val overThreshold = abs(cur) >= thresholdPx
        val effectiveDelta = if (overThreshold) delta * 0.36f else delta
        var next = cur + effectiveDelta
        if (!canSwipeRight && next > 0f) next = 0f
        if (!canSwipeLeft && next < 0f) next = 0f
        next = next.coerceIn(-maxDragPx, maxDragPx)

        val isNowCrossed = abs(next) >= thresholdPx
        if (isNowCrossed && !crossedHaptic) {
            crossedHaptic = true
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        } else if (!isNowCrossed && crossedHaptic) {
            crossedHaptic = false
        }
        scope.launch { offsetX.snapTo(next) }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
    ) {
        // ─── Swipe-behind reveal track (physical LTR so +x is left edge, -x is right edge) ───
        val curOffset = offsetX.value
        if (curOffset != 0f || activeEffect == SwipeEffectKind.SMOKE_VANISH) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                SwipeRevealBackdrop(
                    offsetX = curOffset,
                    thresholdPx = thresholdPx,
                    isFavorite = isFavorite,
                    restoreMode = restoreMode,
                    deleteIsPermanent = deleteIsPermanent,
                    shape = cardShape,
                    modifier = Modifier.matchParentSize(),
                )
            }
        }

        // ─── Foreground sliding card ───
        Surface(
            shape = cardShape,
            color = containerColor,
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = BorderStroke(
                width = when {
                    isSelected -> 2.dp
                    isActive -> 1.75.dp
                    isFavorite && !restoreMode -> 1.35.dp
                    else -> 1.dp
                },
                color = borderColor,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(offsetX.value.roundToInt(), 0) }
                .graphicsLayer {
                    alpha = cardAlpha.value
                    scaleX = cardScale.value
                    scaleY = cardScale.value
                }
                .clip(cardShape)
                .draggable(
                    state = dragState,
                    orientation = Orientation.Horizontal,
                    enabled = !selectionMode && !actionInFlight,
                    onDragStopped = { velocity ->
                        crossedHaptic = false
                        val cur = offsetX.value
                        val hitRight = canSwipeRight && (cur >= thresholdPx || (cur > thresholdPx * 0.55f && velocity > 900f))
                        val hitLeft = canSwipeLeft && (cur <= -thresholdPx || (cur < -thresholdPx * 0.55f && velocity < -900f))

                        when {
                            hitRight -> {
                                actionInFlight = true
                                scope.launch {
                                    if (latestRestoreMode) {
                                        activeEffect = SwipeEffectKind.RESTORE_SPARK
                                        effectTriggerXFraction = 0.22f
                                        coroutineScope {
                                            launch {
                                                offsetX.animateTo(0f, spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium))
                                            }
                                            launch {
                                                effectProgress.snapTo(0f)
                                                effectProgress.animateTo(1f, tween(450, easing = FastOutSlowInEasing))
                                            }
                                        }
                                        activeEffect = SwipeEffectKind.NONE
                                        actionInFlight = false
                                        latestOnRestoreClick?.invoke()
                                    } else {
                                        val wasFav = latestIsFavorite
                                        activeEffect = if (wasFav) SwipeEffectKind.HEART_DISLIKE else SwipeEffectKind.HEART_EXPLOSION
                                        effectTriggerXFraction = 0.20f
                                        latestOnFavClick()
                                        coroutineScope {
                                            launch {
                                                offsetX.animateTo(0f, spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMedium))
                                            }
                                            launch {
                                                cardScale.animateTo(if (wasFav) 0.97f else 1.03f, tween(130))
                                                cardScale.animateTo(1f, spring(dampingRatio = 0.55f))
                                            }
                                            launch {
                                                effectProgress.snapTo(0f)
                                                effectProgress.animateTo(
                                                    1f,
                                                    tween(if (wasFav) 420 else 560, easing = FastOutSlowInEasing),
                                                )
                                            }
                                        }
                                        activeEffect = SwipeEffectKind.NONE
                                        actionInFlight = false
                                    }
                                }
                            }
                            hitLeft -> {
                                actionInFlight = true
                                scope.launch {
                                    activeEffect = SwipeEffectKind.SMOKE_VANISH
                                    effectTriggerXFraction = 0.72f
                                    coroutineScope {
                                        launch {
                                            offsetX.animateTo(-maxDragPx * 1.45f, tween(310, easing = FastOutSlowInEasing))
                                        }
                                        launch {
                                            cardAlpha.animateTo(0f, tween(290))
                                        }
                                        launch {
                                            cardScale.animateTo(0.93f, tween(290))
                                        }
                                        launch {
                                            effectProgress.snapTo(0f)
                                            effectProgress.animateTo(1f, tween(390, easing = FastOutSlowInEasing))
                                        }
                                    }
                                    latestOnDeleteClick?.invoke()
                                    if (latestDeleteIsPermanent) {
                                        activeEffect = SwipeEffectKind.NONE
                                        offsetX.snapTo(0f)
                                        cardScale.snapTo(1f)
                                        cardAlpha.animateTo(1f, tween(220))
                                        actionInFlight = false
                                    }
                                }
                            }
                            else -> {
                                scope.launch {
                                    offsetX.animateTo(
                                        0f,
                                        spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
                                    )
                                }
                            }
                        }
                    },
                )
                .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .drawBehind {
                        if (isFavorite && !restoreMode && !isSelected) {
                            drawRect(
                                brush = Brush.horizontalGradient(
                                    colors = listOf(
                                        FavoriteRose.copy(alpha = 0.14f),
                                        FavoriteGlow.copy(alpha = 0.04f),
                                        FavoriteRose.copy(alpha = 0.08f),
                                    )
                                )
                            )
                        }
                    }
            ) {
                // ─── Chic atmospheric edge silhouettes (zero layout space consumed) ───
                if (!selectionMode) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Row(
                            modifier = Modifier.matchParentSize(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            // Physical Left edge cue -> Swipe Right (Heart / Dislike / Restore)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(start = 2.dp),
                            ) {
                                Box(
                                    Modifier
                                        .width(3.dp)
                                        .height(26.dp)
                                        .clip(RoundedCornerShape(50))
                                        .background(
                                            when {
                                                restoreMode -> RestoreEmerald.copy(alpha = 0.55f)
                                                isFavorite -> FavoriteRose.copy(alpha = 0.85f)
                                                else -> FavoriteRose.copy(alpha = 0.34f)
                                            }
                                        )
                                )
                                Icon(
                                    painter = painterResource(
                                        when {
                                            restoreMode -> R.drawable.ic_restore
                                            isFavorite -> R.drawable.ic_favorite_filled
                                            else -> R.drawable.ic_favorite_border
                                        }
                                    ),
                                    contentDescription = null,
                                    tint = when {
                                        restoreMode -> RestoreEmerald.copy(alpha = 0.09f)
                                        isFavorite -> FavoriteRose.copy(alpha = 0.14f)
                                        else -> FavoriteRose.copy(alpha = 0.065f)
                                    },
                                    modifier = Modifier
                                        .size(38.dp)
                                        .offset(x = (-2).dp)
                                        .rotate(-14f),
                                )
                            }

                            // Physical Right edge cue -> Swipe Left (Trash)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(end = 2.dp),
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_delete),
                                    contentDescription = null,
                                    tint = TrashCrimson.copy(alpha = 0.065f),
                                    modifier = Modifier
                                        .size(38.dp)
                                        .offset(x = 2.dp)
                                        .rotate(14f),
                                )
                                Box(
                                    Modifier
                                        .width(3.dp)
                                        .height(26.dp)
                                        .clip(RoundedCornerShape(50))
                                        .background(TrashCrimson.copy(alpha = 0.36f))
                                )
                            }
                        }
                    }
                }

                // ─── Main foreground track content (restores original RTL/LTR) ───
                CompositionLocalProvider(LocalLayoutDirection provides originalDirection) {
                    Column(Modifier.fillMaxWidth()) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier.size(50.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    Modifier
                                        .size(48.dp)
                                        .clip(MaterialTheme.shapes.medium)
                                        .background(
                                            Brush.linearGradient(
                                                if (isFavorite && !restoreMode) {
                                                    listOf(
                                                        FavoriteRose.copy(alpha = 0.88f),
                                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.84f),
                                                    )
                                                } else {
                                                    listOf(
                                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.86f),
                                                        MaterialTheme.colorScheme.secondary.copy(alpha = 0.78f),
                                                    )
                                                }
                                            )
                                        )
                                        .then(
                                            if (isFavorite && !restoreMode) {
                                                Modifier.border(
                                                    1.2.dp,
                                                    FavoriteGlow.copy(alpha = 0.85f),
                                                    MaterialTheme.shapes.medium,
                                                )
                                            } else Modifier
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    val bmp = art
                                    if (bmp != null) {
                                        Image(
                                            bitmap = bmp.asImageBitmap(),
                                            contentDescription = null,
                                            modifier = Modifier.fillMaxSize(),
                                            contentScale = ContentScale.Crop,
                                        )
                                    } else {
                                        Text(
                                            title.take(1).uppercase().ifBlank { "♪" },
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 18.sp,
                                        )
                                    }
                                    if (isSelected) {
                                        Box(
                                            Modifier
                                                .fillMaxSize()
                                                .background(selectAccent.copy(alpha = 0.88f)),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                painter = painterResource(R.drawable.ic_check),
                                                contentDescription = null,
                                                tint = Color.White,
                                                modifier = Modifier.size(22.dp),
                                            )
                                        }
                                    } else if (selectionMode) {
                                        Box(
                                            Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(3.dp)
                                                .size(16.dp)
                                                .clip(CircleShape)
                                                .background(Color.Black.copy(alpha = 0.45f))
                                                .border(1.5.dp, selectAccent.copy(alpha = 0.9f), CircleShape)
                                        )
                                    } else if (isActive) {
                                        Box(
                                            Modifier
                                                .fillMaxSize()
                                                .background(MaterialTheme.colorScheme.secondary.copy(alpha = 0.72f)),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                painter = painterResource(
                                                    if (isPlaying) R.drawable.ic_pause else R.drawable.ic_play_arrow
                                                ),
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSecondary,
                                                modifier = Modifier.size(20.dp),
                                            )
                                        }
                                    }
                                }

                                // Glowing heart emblem anchored cleanly to art corner across all playlists
                                if (isFavorite && !restoreMode && !isSelected) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .size(20.dp)
                                            .clip(CircleShape)
                                            .background(FavoriteRose)
                                            .border(1.5.dp, MaterialTheme.colorScheme.surface, CircleShape),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_favorite_filled),
                                            contentDescription = strings.swipeFavoriteLabel,
                                            tint = Color.White,
                                            modifier = Modifier.size(11.dp),
                                        )
                                    }
                                }
                            }

                            Spacer(Modifier.width(12.dp))

                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = title,
                                    color = when {
                                        isSelected -> if (isDark) Color(0xFFDCEBFF) else Color(0xFF1E3A8A)
                                        isActive -> MaterialTheme.colorScheme.onSecondaryContainer
                                        else -> MaterialTheme.colorScheme.onSurface
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = when {
                                        isSelected || isActive -> FontWeight.Bold
                                        isFavorite && !restoreMode -> FontWeight.Bold
                                        else -> FontWeight.SemiBold
                                    },
                                    softWrap = true,
                                )
                                if (subtitle.isNotBlank()) {
                                    Spacer(Modifier.height(3.dp))
                                    Text(
                                        text = subtitle,
                                        color = when {
                                            isSelected -> (if (isDark) Color(0xFFDCEBFF) else Color(0xFF1E3A8A)).copy(alpha = 0.82f)
                                            isActive -> MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.82f)
                                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        softWrap = true,
                                    )
                                }
                                if (resumeFraction > 0f && !isActive) {
                                    val resumeColor = if (resumeFraction >= 0.85f) {
                                        RestoreEmerald
                                    } else {
                                        MaterialTheme.colorScheme.tertiary
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Surface(
                                        color = resumeColor.copy(alpha = 0.16f),
                                        shape = RoundedCornerShape(6.dp),
                                    ) {
                                        Text(
                                            text = strings.resumeLabel((resumeFraction * 100).toInt()),
                                            color = resumeColor,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                                        )
                                    }
                                }
                            }
                        }

                        if (resumeFraction > 0f) {
                            val barHeight = if (isActive) 3.5.dp else 2.5.dp
                            val trackTint = when {
                                isSelected -> selectAccent.copy(alpha = 0.90f)
                                isActive -> MaterialTheme.colorScheme.secondary
                                resumeFraction >= 0.85f -> RestoreEmerald.copy(alpha = 0.80f)
                                else -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.78f)
                            }
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height(barHeight)
                                    .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
                            ) {
                                Box(
                                    Modifier
                                        .fillMaxWidth(resumeFraction)
                                        .height(barHeight)
                                        .background(trackTint)
                                )
                            }
                        }
                    }
                }
            }
        }

        // ─── Particle Explosion / Smoke Vanish Canvas Overlay ───
        if (activeEffect != SwipeEffectKind.NONE) {
            SwipeParticleOverlay(
                effect = activeEffect,
                progress = effectProgress.value,
                originXFraction = effectTriggerXFraction,
                modifier = Modifier.matchParentSize(),
            )
        }
    }
}

@Composable
private fun SwipeRevealBackdrop(
    offsetX: Float,
    thresholdPx: Float,
    isFavorite: Boolean,
    restoreMode: Boolean,
    deleteIsPermanent: Boolean,
    shape: androidx.compose.ui.graphics.Shape,
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current
    val isRightSwipe = offsetX >= 0f
    val progress = (abs(offsetX) / thresholdPx).coerceIn(0f, 1.35f)
    val armed = progress >= 1f
    val iconScale = (0.72f + progress.coerceAtMost(1.1f) * 0.44f) * (if (armed) 1.1f else 1f)

    val bgBrush = when {
        isRightSwipe && restoreMode -> Brush.horizontalGradient(
            listOf(
                RestoreEmerald.copy(alpha = (0.28f + progress * 0.56f).coerceAtMost(0.92f)),
                RestoreEmerald.copy(alpha = 0.16f),
                Color.Transparent,
            )
        )
        isRightSwipe && isFavorite -> Brush.horizontalGradient(
            listOf(
                DislikeSlate.copy(alpha = (0.28f + progress * 0.54f).coerceAtMost(0.90f)),
                DislikeSlate.copy(alpha = 0.16f),
                Color.Transparent,
            )
        )
        isRightSwipe -> Brush.horizontalGradient(
            listOf(
                FavoriteRose.copy(alpha = (0.30f + progress * 0.58f).coerceAtMost(0.95f)),
                FavoriteGlow.copy(alpha = 0.22f),
                Color.Transparent,
            )
        )
        else -> Brush.horizontalGradient(
            listOf(
                Color.Transparent,
                Color(0xFF450A0A).copy(alpha = (0.25f + progress * 0.42f).coerceAtMost(0.75f)),
                TrashCrimson.copy(alpha = (0.35f + progress * 0.56f).coerceAtMost(0.95f)),
            )
        )
    }

    Box(
        modifier = modifier
            .clip(shape)
            .background(bgBrush),
    ) {
        if (isRightSwipe) {
            val iconRes = when {
                restoreMode -> R.drawable.ic_restore
                isFavorite -> R.drawable.ic_heart_broken
                else -> R.drawable.ic_favorite_filled
            }
            val label = when {
                restoreMode -> strings.swipeRestoreLabel
                isFavorite -> strings.swipeDislikeLabel
                else -> strings.swipeFavoriteLabel
            }
            val badgeTint = when {
                restoreMode -> RestoreEmerald
                isFavorite -> DislikeSlate
                else -> FavoriteRose
            }

            // Pre-burst micro sparkles / heart wisps during pull
            Canvas(Modifier.fillMaxSize()) {
                val cx = 42.dp.toPx()
                val cy = size.height * 0.5f
                if (progress > 0.25f) {
                    val ringRadius = (18.dp.toPx() + progress * 24.dp.toPx())
                    drawCircle(
                        color = Color.White.copy(alpha = (progress * 0.22f).coerceAtMost(0.32f)),
                        radius = ringRadius,
                        center = Offset(cx, cy),
                        style = Stroke(width = 2.dp.toPx()),
                    )
                }
                if (armed && !isFavorite && !restoreMode) {
                    for (i in 0 until 6) {
                        val angle = (i * 60f + 15f) * (PI / 180.0)
                        val dist = 24.dp.toPx() + (progress - 1f) * 26.dp.toPx()
                        val px = cx + (cos(angle) * dist).toFloat()
                        val py = cy + (sin(angle) * dist).toFloat()
                        drawHeartShape(
                            center = Offset(px, py),
                            sizePx = 7.dp.toPx(),
                            color = Color.White.copy(alpha = 0.72f),
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .scale(iconScale)
                        .clip(CircleShape)
                        .background(badgeTint.copy(alpha = if (armed) 1f else 0.78f))
                        .border(1.5.dp, Color.White.copy(alpha = if (armed) 0.9f else 0.45f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(iconRes),
                        contentDescription = label,
                        tint = Color.White,
                        modifier = Modifier.size(24.dp),
                    )
                }
                if (progress > 0.35f) {
                    Text(
                        text = label,
                        color = Color.White,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.alpha(((progress - 0.35f) / 0.45f).coerceIn(0f, 1f)),
                    )
                }
            }
        } else {
            val label = if (deleteIsPermanent) strings.swipeDeleteForeverLabel else strings.swipeTrashLabel

            // Rising pre-smoke wisps while dragging left toward Trash
            Canvas(Modifier.fillMaxSize()) {
                val anchorX = size.width - 42.dp.toPx()
                val anchorY = size.height * 0.55f
                if (progress > 0.18f) {
                    for (i in 0 until 7) {
                        val phase = ((progress * 0.85f) + i * 0.14f)
                        val puffY = anchorY - (i * 5.dp.toPx() + progress * 22.dp.toPx())
                        val puffX = anchorX + sin(phase * 4.5f + i).toFloat() * 12.dp.toPx() - i * 4.dp.toPx()
                        val r = (6.dp.toPx() + i * 2.dp.toPx()) * progress.coerceAtMost(1.2f)
                        drawCircle(
                            color = Color(0xFFE5E7EB).copy(alpha = (0.14f * progress).coerceAtMost(0.24f)),
                            radius = r,
                            center = Offset(puffX, puffY),
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (progress > 0.35f) {
                    Text(
                        text = label,
                        color = Color.White,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.alpha(((progress - 0.35f) / 0.45f).coerceIn(0f, 1f)),
                    )
                }
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .scale(iconScale)
                        .rotate(if (armed) -10f else 0f)
                        .clip(CircleShape)
                        .background(TrashCrimson.copy(alpha = if (armed) 1f else 0.82f))
                        .border(1.5.dp, Color.White.copy(alpha = if (armed) 0.9f else 0.45f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_delete),
                        contentDescription = label,
                        tint = Color.White,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SwipeParticleOverlay(
    effect: SwipeEffectKind,
    progress: Float,
    originXFraction: Float,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val t = progress.coerceIn(0f, 1f)
        val ox = size.width * originXFraction
        val oy = size.height * 0.5f

        when (effect) {
            SwipeEffectKind.HEART_EXPLOSION -> {
                val ringRadius = (16.dp.toPx() + t * size.width * 0.42f)
                val ringAlpha = (1f - t) * 0.72f
                drawCircle(
                    color = FavoriteRose.copy(alpha = ringAlpha),
                    radius = ringRadius,
                    center = Offset(ox, oy),
                    style = Stroke(width = (4.dp.toPx() * (1f - t * 0.6f)).coerceAtLeast(1f)),
                )
                drawCircle(
                    color = FavoriteGlow.copy(alpha = (1f - t) * 0.25f),
                    radius = ringRadius * 0.65f,
                    center = Offset(ox, oy),
                )

                val particleCount = 16
                for (i in 0 until particleCount) {
                    val angle = (i.toFloat() / particleCount) * (2.0 * PI) + (i % 3) * 0.12
                    val speed = (0.65f + (i % 4) * 0.22f)
                    val maxDist = size.width * 0.36f * speed
                    val dist = t * maxDist
                    val px = ox + (cos(angle) * dist).toFloat()
                    val py = oy + (sin(angle) * dist * 0.62f).toFloat() + (t * t * 10.dp.toPx())
                    val alpha = (1f - t).coerceIn(0f, 1f)
                    if (i % 2 == 0) {
                        val heartSz = (11.dp.toPx() + (i % 3) * 3.dp.toPx()) * (1f - t * 0.35f)
                        val color = if (i % 4 == 0) Color(0xFFFFD166) else FavoriteRose
                        drawHeartShape(Offset(px, py), heartSz, color.copy(alpha = alpha))
                    } else {
                        drawCircle(
                            color = FavoriteGlow.copy(alpha = alpha),
                            radius = (3.5.dp.toPx() * (1f - t * 0.4f)),
                            center = Offset(px, py),
                        )
                    }
                }
            }
            SwipeEffectKind.HEART_DISLIKE -> {
                val alpha = (1f - t).coerceIn(0f, 1f)
                drawCircle(
                    color = DislikeSlate.copy(alpha = alpha * 0.55f),
                    radius = 16.dp.toPx() + t * 56.dp.toPx(),
                    center = Offset(ox, oy),
                    style = Stroke(width = 2.5.dp.toPx()),
                )
                for (i in 0 until 10) {
                    val angle = (i.toFloat() / 10f) * (2.0 * PI)
                    val dist = t * 52.dp.toPx()
                    val px = ox + (cos(angle) * dist).toFloat()
                    val py = oy + (sin(angle) * dist * 0.7f).toFloat() + t * 18.dp.toPx()
                    drawCircle(
                        color = DislikeSlate.copy(alpha = alpha * 0.85f),
                        radius = 3.5.dp.toPx() * (1f - t * 0.5f),
                        center = Offset(px, py),
                    )
                }
            }
            SwipeEffectKind.SMOKE_VANISH -> {
                val fade = (1f - t * 0.92f).coerceIn(0f, 1f)
                // Billowing smoke clouds drifting upward and swirling away
                for (i in 0 until 16) {
                    val seedX = (i / 15f) * 0.82f + 0.09f
                    val baseX = size.width * seedX
                    val drift = sin(t * 5f + i * 1.1f) * 18.dp.toPx()
                    val rise = t * (48.dp.toPx() + (i % 4) * 14.dp.toPx())
                    val px = baseX + drift - t * 24.dp.toPx()
                    val py = oy - rise + ((i % 3) - 1) * 10.dp.toPx()
                    val radius = (14.dp.toPx() + (i % 5) * 6.dp.toPx()) * (0.55f + t * 1.15f)
                    val smokeTint = when (i % 3) {
                        0 -> Color(0xFFD4D4D8)
                        1 -> Color(0xFFA1A1AA)
                        else -> Color(0xFF71717A)
                    }
                    drawCircle(
                        color = smokeTint.copy(alpha = fade * 0.42f),
                        radius = radius,
                        center = Offset(px, py),
                    )
                }
                // Tiny rising embers
                for (j in 0 until 10) {
                    val ex = size.width * (0.15f + (j * 0.075f)) + sin(t * 7f + j) * 10.dp.toPx()
                    val ey = oy - t * (62.dp.toPx() + (j % 3) * 18.dp.toPx())
                    val emberColor = if (j % 2 == 0) TrashCrimson else Color(0xFFF59E0B)
                    drawCircle(
                        color = emberColor.copy(alpha = fade * 0.85f),
                        radius = (2.5.dp.toPx() * (1f - t * 0.4f)),
                        center = Offset(ex, ey),
                    )
                }
            }
            SwipeEffectKind.RESTORE_SPARK -> {
                val alpha = (1f - t).coerceIn(0f, 1f)
                drawCircle(
                    color = RestoreEmerald.copy(alpha = alpha * 0.65f),
                    radius = 18.dp.toPx() + t * size.width * 0.30f,
                    center = Offset(ox, oy),
                    style = Stroke(width = 3.dp.toPx()),
                )
                for (i in 0 until 12) {
                    val angle = (i.toFloat() / 12f) * (2.0 * PI)
                    val dist = t * 68.dp.toPx()
                    val px = ox + (cos(angle) * dist).toFloat()
                    val py = oy + (sin(angle) * dist * 0.65f).toFloat() - t * 14.dp.toPx()
                    drawCircle(
                        color = RestoreEmerald.copy(alpha = alpha),
                        radius = 4.dp.toPx() * (1f - t * 0.45f),
                        center = Offset(px, py),
                    )
                }
            }
            SwipeEffectKind.NONE -> Unit
        }
    }
}

private fun DrawScope.drawHeartShape(
    center: Offset,
    sizePx: Float,
    color: Color,
) {
    val half = sizePx / 2f
    val path = Path().apply {
        moveTo(center.x, center.y + half * 0.85f)
        cubicTo(
            center.x - half * 1.45f, center.y - half * 0.05f,
            center.x - half * 0.95f, center.y - half * 1.05f,
            center.x, center.y - half * 0.35f,
        )
        cubicTo(
            center.x + half * 0.95f, center.y - half * 1.05f,
            center.x + half * 1.45f, center.y - half * 0.05f,
            center.x, center.y + half * 0.85f,
        )
        close()
    }
    drawPath(path = path, color = color)
}

package ir.mariaplayer.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ir.mariaplayer.R
import ir.mariaplayer.art.AlbumArtCache
import ir.mariaplayer.data.Track
import ir.mariaplayer.i18n.LocalStrings

private val FavoriteRose = Color(0xFFFF3366)
private val RestoreEmerald = Color(0xFF10B981)
private val SelectBlueDark = Color(0xFF4C8DFF)
private val SelectBlueLight = Color(0xFF1D4ED8)
private val SelectContainerDark = Color(0xFF16294A)
private val SelectContainerLight = Color(0xFFDBEAFE)
private val RowShape = RoundedCornerShape(14.dp)
private val ArtShape = RoundedCornerShape(10.dp)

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
    onFavLongClick: (() -> Unit)? = null,
    durationText: String? = null,
    wrapText: Boolean = false,
) {
    val context = LocalContext.current
    val strings = LocalStrings.current
    val haptics = LocalHapticFeedback.current
    val appLayoutDir = LocalLayoutDirection.current
    val tagKey = (track?.id ?: title.hashCode()).toString()

    var art by remember(track?.id, track?.artworkUrl, showAlbumArt) {
        mutableStateOf(if (showAlbumArt) track?.let { AlbumArtCache.peek(it.id) } else null)
    }
    LaunchedEffect(track?.id, track?.artworkUrl, showAlbumArt) {
        if (!showAlbumArt || track == null) {
            art = null
            return@LaunchedEffect
        }
        val isRemote = track.contentUri.startsWith("http://", true) ||
            track.contentUri.startsWith("https://", true)
        val artUri = if (isRemote) track.artworkUrl else track.contentUri
        if (artUri.isNullOrBlank()) {
            art = null
            return@LaunchedEffect
        }
        if (art == null) {
            art = AlbumArtCache.get(context, track.id, artUri)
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
        isActive -> if (isDark) {
            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.95f)
        } else {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.52f)
        }
        else -> MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = if (isDark) 0.58f else 0.86f)
    }
    val containerColor by animateColorAsState(targetContainer, tween(200), label = "rowBg")
    val borderStroke = when {
        isSelected -> BorderStroke(1.8.dp, selectAccent)
        isActive -> BorderStroke(1.25.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.72f))
        !isDark -> BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.36f))
        else -> null
    }
    val favScale by animateFloatAsState(
        targetValue = if (isFavorite) 1.12f else 1f,
        animationSpec = spring(dampingRatio = 0.52f, stiffness = Spring.StiffnessMedium),
        label = "favScale",
    )

    Surface(
        shape = RowShape,
        color = containerColor,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = borderStroke,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RowShape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 58.dp),
            ) {
                if (isActive) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(
                                Brush.horizontalGradient(
                                    listOf(
                                        MaterialTheme.colorScheme.primary.copy(alpha = if (isDark) 0.20f else 0.10f),
                                        MaterialTheme.colorScheme.secondary.copy(alpha = if (isDark) 0.08f else 0.04f),
                                        Color.Transparent,
                                    )
                                )
                            ),
                    )
                }

                // Physical-LTR container pins compact square art flush to the physical LEFT corner
                // while restoring appLayoutDir inside the text column so LTR/RTL texts flow naturally.
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                start = if (showAlbumArt) 4.dp else 14.dp,
                                end = 14.dp,
                                top = 5.dp,
                                bottom = 5.dp,
                            ),
                        verticalAlignment = if (wrapText) Alignment.Top else Alignment.CenterVertically,
                    ) {
                        if (showAlbumArt) {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(ArtShape)
                                    .background(
                                        if (isActive) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                        else MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.72f)
                                    )
                                    .then(
                                        if (isActive && !isSelected) {
                                            Modifier.border(1.4.dp, MaterialTheme.colorScheme.primary, ArtShape)
                                        } else Modifier
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                val bmp = art
                                if (bmp != null) {
                                    Image(
                                        bitmap = bmp.asImageBitmap(),
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                } else {
                                    Text(
                                        text = "♪",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.62f),
                                        fontSize = 20.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                                if (isActive) {
                                    Box(
                                        modifier = Modifier
                                            .align(AbsoluteAlignment.BottomRight)
                                            .padding(2.dp)
                                            .size(20.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primary),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            painter = painterResource(
                                                if (isPlaying) R.drawable.ic_pause else R.drawable.ic_play_arrow
                                            ),
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.size(12.dp),
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.width(9.dp))
                        }

                        CompositionLocalProvider(LocalLayoutDirection provides appLayoutDir) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(vertical = 3.dp),
                                verticalAlignment = if (wrapText) Alignment.Top else Alignment.CenterVertically,
                            ) {
                                if (selectionMode) {
                                    Box(
                                        modifier = Modifier
                                            .padding(end = 10.dp, top = if (wrapText) 2.dp else 0.dp)
                                            .size(22.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (isSelected) selectAccent
                                                else MaterialTheme.colorScheme.surface.copy(alpha = 0.65f)
                                            )
                                            .border(
                                                width = 1.5.dp,
                                                color = if (isSelected) selectAccent else selectAccent.copy(alpha = 0.78f),
                                                shape = CircleShape,
                                            ),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (isSelected) {
                                            Icon(
                                                painter = painterResource(R.drawable.ic_check),
                                                contentDescription = null,
                                                tint = Color.White,
                                                modifier = Modifier.size(14.dp),
                                            )
                                        }
                                    }
                                } else if (isActive && !showAlbumArt) {
                                    Box(
                                        modifier = Modifier
                                            .padding(end = 10.dp, top = if (wrapText) 1.dp else 0.dp)
                                            .size(24.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primary),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            painter = painterResource(
                                                if (isPlaying) R.drawable.ic_pause else R.drawable.ic_play_arrow
                                            ),
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.size(14.dp),
                                        )
                                    }
                                }

                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = title,
                                        color = when {
                                            isSelected -> if (isDark) Color(0xFFDCEBFF) else Color(0xFF1E3A8A)
                                            isActive -> MaterialTheme.colorScheme.primary
                                            else -> MaterialTheme.colorScheme.onSurface
                                        },
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            fontSize = 15.sp,
                                            letterSpacing = (-0.1).sp,
                                            textDirection = TextDirection.Content,
                                        ),
                                        fontWeight = if (isSelected || isActive) FontWeight.Bold else FontWeight.SemiBold,
                                        maxLines = if (wrapText) Int.MAX_VALUE else 1,
                                        softWrap = wrapText,
                                        overflow = if (wrapText) TextOverflow.Clip else TextOverflow.Ellipsis,
                                    )

                                    val showResumeBadge = resumeFraction > 0f && !isActive
                                    val hasMeta = !durationText.isNullOrBlank() ||
                                        subtitle.isNotBlank() ||
                                        showResumeBadge

                                    if (hasMeta) {
                                        Spacer(Modifier.height(3.dp))
                                        if (wrapText) {
                                            if (subtitle.isNotBlank()) {
                                                Text(
                                                    text = subtitle,
                                                    color = when {
                                                        isSelected -> (if (isDark) Color(0xFFDCEBFF) else Color(0xFF1E3A8A)).copy(alpha = 0.84f)
                                                        isActive -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.80f)
                                                        else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.86f)
                                                    },
                                                    style = MaterialTheme.typography.bodySmall.copy(
                                                        fontSize = 12.sp,
                                                        textDirection = TextDirection.Content,
                                                    ),
                                                    maxLines = Int.MAX_VALUE,
                                                    softWrap = true,
                                                    overflow = TextOverflow.Clip,
                                                )
                                            }
                                            if (!durationText.isNullOrBlank() || showResumeBadge) {
                                                if (subtitle.isNotBlank()) Spacer(Modifier.height(3.dp))
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                ) {
                                                    if (!durationText.isNullOrBlank()) {
                                                        DurationChipBadge(durationText, isActive, isDark)
                                                    }
                                                    if (showResumeBadge) {
                                                        ResumeChipBadge(resumeFraction, strings.resumeLabel((resumeFraction * 100).toInt()))
                                                    }
                                                }
                                            }
                                        } else {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                if (!durationText.isNullOrBlank()) {
                                                    DurationChipBadge(durationText, isActive, isDark)
                                                }
                                                if (subtitle.isNotBlank()) {
                                                    Text(
                                                        text = subtitle,
                                                        color = when {
                                                            isSelected -> (if (isDark) Color(0xFFDCEBFF) else Color(0xFF1E3A8A)).copy(alpha = 0.84f)
                                                            isActive -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.80f)
                                                            else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.86f)
                                                        },
                                                        style = MaterialTheme.typography.bodySmall.copy(
                                                            fontSize = 12.sp,
                                                            textDirection = TextDirection.Content,
                                                        ),
                                                        maxLines = 1,
                                                        softWrap = false,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.weight(1f, fill = false),
                                                    )
                                                }
                                                if (showResumeBadge) {
                                                    ResumeChipBadge(resumeFraction, strings.resumeLabel((resumeFraction * 100).toInt()))
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Background-style watermark Heart & Trash anchored on physical right without stealing text width.
                if (!selectionMode) {
                    Row(
                        modifier = Modifier
                            .align(AbsoluteAlignment.CenterRight)
                            .padding(end = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(0.dp),
                    ) {
                        if (restoreMode) {
                            if (onRestoreClick != null) {
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .clickable { onRestoreClick() }
                                        .testTag("track_restore_$tagKey"),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_restore),
                                        contentDescription = strings.swipeRestoreLabel,
                                        tint = RestoreEmerald.copy(alpha = 0.82f),
                                        modifier = Modifier.size(26.dp),
                                    )
                                }
                            }
                            if (onDeleteClick != null) {
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .clickable { onDeleteClick() }
                                        .testTag("track_delete_$tagKey"),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_delete),
                                        contentDescription = if (deleteIsPermanent) {
                                            strings.swipeDeleteForeverLabel
                                        } else {
                                            strings.swipeTrashLabel
                                        },
                                        tint = MaterialTheme.colorScheme.error.copy(alpha = 0.74f),
                                        modifier = Modifier.size(24.dp),
                                    )
                                }
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .combinedClickable(
                                        onClick = onFavClick,
                                        onLongClick = onFavLongClick?.let { cb ->
                                            {
                                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                cb()
                                            }
                                        },
                                    )
                                    .testTag("track_fav_$tagKey"),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (isFavorite) {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .background(
                                                Brush.radialGradient(
                                                    listOf(
                                                        FavoriteRose.copy(alpha = if (isDark) 0.24f else 0.16f),
                                                        Color.Transparent,
                                                    )
                                                )
                                            ),
                                    )
                                }
                                Icon(
                                    painter = painterResource(
                                        if (isFavorite) R.drawable.ic_favorite_filled
                                        else R.drawable.ic_favorite_border
                                    ),
                                    contentDescription = if (isFavorite) {
                                        strings.swipeDislikeLabel
                                    } else {
                                        strings.swipeFavoriteLabel
                                    },
                                    tint = if (isFavorite) {
                                        FavoriteRose.copy(alpha = 0.88f)
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.34f)
                                    },
                                    modifier = Modifier
                                        .size(27.dp)
                                        .scale(favScale),
                                )
                            }
                            if (onDeleteClick != null) {
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .clickable { onDeleteClick() }
                                        .testTag("track_delete_$tagKey"),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_delete),
                                        contentDescription = strings.swipeTrashLabel,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(
                                            alpha = if (isDark) 0.32f else 0.36f
                                        ),
                                        modifier = Modifier.size(24.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (resumeFraction > 0f) {
                val barHeight = if (isActive) 3.dp else 2.dp
                val trackTint = when {
                    isSelected -> selectAccent.copy(alpha = 0.90f)
                    isActive -> MaterialTheme.colorScheme.primary
                    resumeFraction >= 0.85f -> RestoreEmerald.copy(alpha = 0.85f)
                    else -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.80f)
                }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(barHeight)
                        .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.18f))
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

@Composable
private fun DurationChipBadge(
    durationText: String,
    isActive: Boolean,
    isDark: Boolean,
) {
    Surface(
        color = if (isActive) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
        } else {
            MaterialTheme.colorScheme.onSurface.copy(alpha = if (isDark) 0.08f else 0.06f)
        },
        shape = RoundedCornerShape(5.dp),
    ) {
        Text(
            text = durationText,
            color = if (isActive) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.5.sp,
                fontFeatureSettings = "tnum",
            ),
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
        )
    }
}

@Composable
private fun ResumeChipBadge(
    resumeFraction: Float,
    label: String,
) {
    val resumeColor = if (resumeFraction >= 0.85f) {
        RestoreEmerald
    } else {
        MaterialTheme.colorScheme.tertiary
    }
    Surface(
        color = resumeColor.copy(alpha = 0.16f),
        shape = RoundedCornerShape(5.dp),
    ) {
        Text(
            text = label,
            color = resumeColor,
            style = MaterialTheme.typography.labelSmall,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
        )
    }
}

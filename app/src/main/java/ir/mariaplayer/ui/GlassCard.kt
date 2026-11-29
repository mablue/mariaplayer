package ir.mariaplayer.ui

import android.graphics.Bitmap
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ir.mariaplayer.R
import ir.mariaplayer.art.AlbumArtCache
import ir.mariaplayer.audio.AudioProfile
import ir.mariaplayer.data.Track
import ir.mariaplayer.i18n.LocalStrings
import kotlin.math.abs
import kotlin.math.sin

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    containerColor: Color = Color.Unspecified,
    borderColor: Color = Color.Unspecified,
    borderWidth: Dp = 1.dp,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val base = modifier.fillMaxWidth()
    val clickable = when {
        onClick != null && onLongClick != null ->
            base.combinedClickable(onClick = onClick, onLongClick = onLongClick)
        onClick != null -> base.clickable(onClick = onClick)
        else -> base
    }
    val resolvedColor = if (containerColor == Color.Unspecified) {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f)
    } else {
        containerColor
    }
    val resolvedBorder = if (borderColor == Color.Unspecified) {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
    } else {
        borderColor
    }
    Surface(
        shape = MaterialTheme.shapes.large,
        color = resolvedColor,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(borderWidth, resolvedBorder),
        modifier = clickable,
    ) {
        Box { content() }
    }
}

@Composable
fun GlassTrackRow(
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
    track: Track? = null,
    profile: AudioProfile? = null,
    savedPositionMs: Long = 0L,
    restoreMode: Boolean = false,
    onRestoreClick: (() -> Unit)? = null,
    onHookPreviewClick: (() -> Unit)? = null,
    deleteIsPermanent: Boolean = false,
) {
    val context = LocalContext.current
    val strings = LocalStrings.current
    val art by produceState<Bitmap?>(
        initialValue = track?.let { AlbumArtCache.peek(it.id) },
        key1 = track?.id,
    ) {
        if (track != null && value == null) {
            value = AlbumArtCache.get(context, track.id, track.contentUri)
        }
    }

    val resumeFraction = if (track != null && track.durationMs > 5_000L && savedPositionMs > 1_000L) {
        (savedPositionMs.toFloat() / track.durationMs.toFloat()).coerceIn(0.03f, 0.97f)
    } else 0f

    GlassCard(
        onClick = onClick,
        onLongClick = onLongClick,
        containerColor = when {
            isSelected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
            isActive -> MaterialTheme.colorScheme.primaryContainer
            else -> MaterialTheme.colorScheme.surface.copy(alpha = 0.92f)
        },
        borderColor = when {
            isSelected -> MaterialTheme.colorScheme.primary
            isActive -> MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
            else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
        },
        borderWidth = if (isSelected || isActive) 1.5.dp else 1.dp,
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(48.dp)
                        .clip(MaterialTheme.shapes.medium)
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                                    MaterialTheme.colorScheme.secondary.copy(alpha = 0.75f),
                                )
                            )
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
                    if (isActive) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.45f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            MiniEqualizer(
                                animated = isPlaying,
                                barColor = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }

                Spacer(Modifier.width(12.dp))

                Column(Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            title,
                            color = if (isActive) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onSurface,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = if (isActive) FontWeight.Bold else FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                    if (subtitle.isNotBlank()) {
                        Text(
                            subtitle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (profile != null || resumeFraction > 0f) {
                        Spacer(Modifier.height(4.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (profile != null && profile.bpm > 0) {
                                MicroBadge(
                                    text = "${profile.bpm} BPM",
                                    tint = MaterialTheme.colorScheme.secondary,
                                )
                                MicroBadge(
                                    text = "⚡${profile.energy}",
                                    tint = MaterialTheme.colorScheme.tertiary,
                                )
                            }
                            if (resumeFraction > 0f && !isActive) {
                                MicroBadge(
                                    text = strings.resumeLabel((resumeFraction * 100).toInt()),
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }

                if (onHookPreviewClick != null && !restoreMode && !isSelected) {
                    IconButton(
                        onClick = onHookPreviewClick,
                        modifier = Modifier.minimumInteractiveComponentSize().size(36.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_forward),
                            contentDescription = strings.hookPreviewDesc,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }

                if (restoreMode && onRestoreClick != null) {
                    IconButton(
                        onClick = onRestoreClick,
                        modifier = Modifier.minimumInteractiveComponentSize().size(36.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_restore),
                            contentDescription = "Restore from trash",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                } else {
                    IconButton(
                        onClick = onFavClick,
                        modifier = Modifier.minimumInteractiveComponentSize().size(36.dp),
                    ) {
                        Icon(
                            painter = painterResource(
                                if (isFavorite) R.drawable.ic_favorite_filled
                                else R.drawable.ic_favorite_border
                            ),
                            contentDescription =
                                if (isFavorite) "Remove from favorites" else "Add to favorites",
                            tint = if (isFavorite) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                if (onDeleteClick != null) {
                    IconButton(
                        onClick = onDeleteClick,
                        modifier = Modifier.minimumInteractiveComponentSize().size(36.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_delete),
                            contentDescription = if (deleteIsPermanent) "Delete permanently" else "Delete track",
                            tint = if (deleteIsPermanent) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }

            if (resumeFraction > 0f) {
                val trackTint = MaterialTheme.colorScheme.primary.copy(
                    alpha = if (isActive) 0.9f else 0.5f
                )
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(resumeFraction)
                            .height(2.dp)
                            .background(trackTint)
                    )
                }
            }
        }
    }
}

@Composable
private fun MicroBadge(text: String, tint: Color) {
    Surface(
        color = tint.copy(alpha = 0.14f),
        contentColor = tint,
        shape = RoundedCornerShape(6.dp),
    ) {
        Text(
            text = text,
            color = tint,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
        )
    }
}

@Composable
fun MiniEqualizer(
    animated: Boolean,
    barColor: Color,
    modifier: Modifier = Modifier,
) {
    val phase = if (animated) {
        val transition = rememberInfiniteTransition(label = "eq")
        val p by transition.animateFloat(
            initialValue = 0f,
            targetValue = 6.28318f,
            animationSpec = infiniteRepeatable(
                animation = tween(900, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "eqPhase",
        )
        p
    } else 0.7f

    Canvas(modifier.size(width = 20.dp, height = 16.dp)) {
        val barW = size.width / 5f
        val gap = barW
        val phases = floatArrayOf(0f, 1.9f, 3.6f)
        for (i in 0 until 3) {
            val hFrac = if (animated) {
                0.28f + 0.72f * abs(sin(phase + phases[i]))
            } else {
                floatArrayOf(0.45f, 0.85f, 0.6f)[i]
            }
            val barH = size.height * hFrac
            val x = i * (barW + gap)
            drawRoundRect(
                color = barColor,
                topLeft = Offset(x, size.height - barH),
                size = Size(barW, barH),
                cornerRadius = CornerRadius(barW / 2f, barW / 2f),
            )
        }
    }
}

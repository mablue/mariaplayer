package ir.mariaplayer.playback

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ir.mariaplayer.R
import ir.mariaplayer.data.TrackBookmark
import ir.mariaplayer.i18n.LocalStrings
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun SeekStepButton(
    seconds: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    sizeDp: Dp = 52.dp,
    contentDescription: String? = null,
) {
    val isForward = seconds > 0
    val absSec = abs(seconds)
    val contentColor = MaterialTheme.colorScheme.onSecondaryContainer
    val containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.78f)
    val borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        val descModifier = if (contentDescription != null) {
            modifier.semantics { this.contentDescription = contentDescription }
        } else modifier

        if (compact) {
            Surface(
                onClick = onClick,
                shape = RoundedCornerShape(21.dp),
                color = containerColor,
                contentColor = contentColor,
                border = BorderStroke(1.dp, borderColor),
                modifier = descModifier
                    .minimumInteractiveComponentSize()
                    .height(40.dp)
                    .width(72.dp),
            ) {
                Row(
                    Modifier
                        .fillMaxSize()
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    if (!isForward) {
                        SeekArcIcon(
                            isForward = false,
                            tint = contentColor,
                            strokeDp = 2.dp,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "${absSec}s",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = contentColor,
                            maxLines = 1,
                        )
                    } else {
                        Text(
                            text = "${absSec}s",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = contentColor,
                            maxLines = 1,
                        )
                        Spacer(Modifier.width(4.dp))
                        SeekArcIcon(
                            isForward = true,
                            tint = contentColor,
                            strokeDp = 2.dp,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        } else {
            Surface(
                onClick = onClick,
                shape = CircleShape,
                color = containerColor,
                contentColor = contentColor,
                border = BorderStroke(1.dp, borderColor),
                modifier = descModifier
                    .minimumInteractiveComponentSize()
                    .size(sizeDp),
            ) {
                Box(
                    Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    SeekArcIcon(
                        isForward = isForward,
                        tint = contentColor,
                        strokeDp = 2.2.dp,
                        modifier = Modifier.size(sizeDp * 0.68f),
                    )
                    Text(
                        text = absSec.toString(),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = contentColor,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun SeekArcIcon(
    isForward: Boolean,
    tint: Color,
    strokeDp: Dp,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier) {
        val strokePx = strokeDp.toPx()
        val inset = strokePx * 1.45f
        val diameter = (minOf(size.width, size.height) - inset * 2f).coerceAtLeast(4f)
        val radius = diameter / 2f
        val cx = size.width / 2f
        val cy = size.height / 2f
        val topLeft = Offset(cx - radius, cy - radius)
        val arcSize = Size(diameter, diameter)

        val startDeg: Float
        val sweepDeg: Float
        val tipAngleDeg: Float
        if (!isForward) {
            startDeg = -105f
            sweepDeg = 275f
            tipAngleDeg = -105f
        } else {
            startDeg = -75f
            sweepDeg = -275f
            tipAngleDeg = -75f
        }

        drawArc(
            color = tint,
            startAngle = startDeg,
            sweepAngle = sweepDeg,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokePx, cap = StrokeCap.Round),
        )

        val theta = tipAngleDeg * (PI / 180.0)
        val ux = cos(theta).toFloat()
        val uy = sin(theta).toFloat()
        val tx = if (!isForward) uy else -uy
        val ty = if (!isForward) -ux else ux

        val px = cx + radius * ux
        val py = cy + radius * uy
        val headLen = strokePx * 2.4f
        val wingSpan = strokePx * 1.6f

        val tipX = px + tx * (headLen * 0.28f)
        val tipY = py + ty * (headLen * 0.28f)
        val backX = tipX - tx * headLen
        val backY = tipY - ty * headLen

        val arrowPath = Path().apply {
            moveTo(backX + ux * wingSpan, backY + uy * wingSpan)
            lineTo(tipX, tipY)
            lineTo(backX - ux * wingSpan, backY - uy * wingSpan)
        }
        drawPath(
            path = arrowPath,
            color = tint,
            style = Stroke(
                width = strokePx,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
            ),
        )
    }
}

@Composable
fun SeekBarWithMarkers(
    positionMs: Long,
    durationMs: Long,
    abStartMs: Long?,
    abEndMs: Long?,
    bookmarks: List<TrackBookmark>,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }

    val activeColor = MaterialTheme.colorScheme.primary
    val inactiveColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    val abColor = MaterialTheme.colorScheme.tertiary
    val bookmarkColor = MaterialTheme.colorScheme.secondary

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(
            modifier
                .fillMaxWidth()
                .height(38.dp)
                .pointerInput(durationMs) {
                    detectTapGestures { offset ->
                        if (durationMs > 0) {
                            val f = (offset.x / size.width).coerceIn(0f, 1f)
                            onSeek((f * durationMs).roundToInt().toLong())
                        }
                    }
                }
                .pointerInput(durationMs) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            if (durationMs > 0) {
                                dragging = true
                                dragFraction = (offset.x / size.width).coerceIn(0f, 1f)
                            }
                        },
                        onDragEnd = {
                            if (durationMs > 0) {
                                onSeek((dragFraction * durationMs).toLong())
                            }
                            dragging = false
                        },
                        onDragCancel = { dragging = false },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            if (durationMs > 0) {
                                dragFraction = (change.position.x / size.width).coerceIn(0f, 1f)
                            }
                        },
                    )
                },
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val cy = size.height / 2f
                val trackH = 5.dp.toPx()
                val fraction = when {
                    durationMs <= 0 -> 0f
                    dragging -> dragFraction.coerceIn(0f, 1f)
                    else -> (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
                }

                drawRoundRect(
                    color = inactiveColor,
                    topLeft = Offset(0f, cy - trackH / 2f),
                    size = Size(size.width, trackH),
                    cornerRadius = CornerRadius(trackH / 2f, trackH / 2f),
                )

                if (durationMs > 0 && abStartMs != null) {
                    val aX = (abStartMs.toFloat() / durationMs).coerceIn(0f, 1f) * size.width
                    val bX = abEndMs?.let { (it.toFloat() / durationMs).coerceIn(0f, 1f) * size.width }
                    if (bX != null && bX > aX) {
                        drawRoundRect(
                            color = abColor.copy(alpha = 0.45f),
                            topLeft = Offset(aX, cy - trackH),
                            size = Size(bX - aX, trackH * 2f),
                            cornerRadius = CornerRadius(trackH, trackH),
                        )
                    } else {
                        drawLine(
                            abColor,
                            Offset(aX, cy - 8.dp.toPx()),
                            Offset(aX, cy + 8.dp.toPx()),
                            strokeWidth = 2.dp.toPx(),
                        )
                    }
                }

                val fillW = fraction * size.width
                if (fillW > 0f) {
                    drawRoundRect(
                        color = activeColor,
                        topLeft = Offset(0f, cy - trackH / 2f),
                        size = Size(fillW, trackH),
                        cornerRadius = CornerRadius(trackH / 2f, trackH / 2f),
                    )
                }

                if (durationMs > 0) {
                    bookmarks.forEach { bm ->
                        val x = (bm.positionMs.toFloat() / durationMs).coerceIn(0f, 1f) * size.width
                        drawCircle(
                            bookmarkColor,
                            radius = 3.5.dp.toPx(),
                            center = Offset(x, cy - 10.dp.toPx()),
                        )
                    }
                }

                val thumbR = if (dragging) 9.dp.toPx() else 7.dp.toPx()
                val minX = 7.dp.toPx()
                val maxX = (size.width - minX).coerceAtLeast(minX)
                drawCircle(
                    color = activeColor,
                    radius = thumbR,
                    center = Offset(fillW.coerceIn(minX, maxX), cy),
                )
            }
        }
    }
}

@Composable
fun BookmarksDialog(
    trackId: Long,
    positionMs: Long,
    bookmarks: List<TrackBookmark>,
    onAddBookmark: (Long, Long, String) -> Unit,
    onRemoveBookmark: (Long, Long) -> Unit,
    onSeekTo: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    val s = LocalStrings.current
    var newBookmarkLabel by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                s.bookmarksTitle,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Column(Modifier.fillMaxWidth()) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = newBookmarkLabel,
                        onValueChange = { newBookmarkLabel = it },
                        singleLine = true,
                        label = { Text(s.bookmarkTimeLabel(formatClockTime(positionMs))) },
                        placeholder = { Text(s.bookmarkPlaceholder) },
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    TextButton(
                        onClick = {
                            onAddBookmark(trackId, positionMs, newBookmarkLabel)
                            newBookmarkLabel = ""
                        },
                    ) { Text(s.bookmarkAdd, fontWeight = FontWeight.SemiBold) }
                }
                Spacer(Modifier.height(12.dp))
                if (bookmarks.isEmpty()) {
                    Text(
                        s.bookmarksEmpty,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 260.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        bookmarks.forEach { bm ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable {
                                            onSeekTo(bm.positionMs)
                                            onDismiss()
                                        }
                                        .padding(start = 10.dp, end = 2.dp, top = 6.dp, bottom = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        formatClockTime(bm.positionMs),
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        bm.label,
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.weight(1f),
                                    )
                                    IconButton(
                                        onClick = { onRemoveBookmark(trackId, bm.id) },
                                        modifier = Modifier.minimumInteractiveComponentSize(),
                                    ) {
                                        Icon(
                                            painterResource(R.drawable.ic_close),
                                            contentDescription = s.deleteLabel,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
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

fun formatClockTime(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    return String.format(Locale.US, "%d:%02d", totalSec / 60L, totalSec % 60L)
}

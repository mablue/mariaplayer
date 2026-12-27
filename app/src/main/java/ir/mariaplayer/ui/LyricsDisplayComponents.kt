package ir.mariaplayer.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ir.mariaplayer.R
import ir.mariaplayer.i18n.LocalStrings
import ir.mariaplayer.lyrics.LrcLine
import ir.mariaplayer.lyrics.LrcParser
import ir.mariaplayer.lyrics.LyricsResult
import java.util.Locale
import kotlin.math.abs

internal fun sourceLabel(src: String): String = when (src) {
    "lrclib" -> "LRCLIB"
    "lrclib-search" -> "LRCLIB search"
    "netease" -> "NetEase"
    "lyrist" -> "Lyrist"
    "textyl" -> "Textyl"
    "genius" -> "Genius"
    "lyrics.ovh" -> "lyrics.ovh"
    else -> src
}

internal fun stripLrc(s: String): String =
    s.replace(Regex("\\[\\d{1,3}:\\d{2}(?:\\.\\d{1,3})?]"), "")
        .replace(Regex("\\n+"), "\n")
        .trim()

private fun formatMs(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    return String.format(Locale.US, "%d:%02d", total / 60, total % 60)
}

@Composable
internal fun LoadingBody(label: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator()
            Spacer(Modifier.height(16.dp))
            Text(
                label,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
internal fun EditForm(
    editTitle: String,
    editArtist: String,
    filename: String,
    folder: String,
    onTitleChange: (String) -> Unit,
    onArtistChange: (String) -> Unit,
    onSearch: () -> Unit,
    onPaste: () -> Unit,
) {
    val s = LocalStrings.current
    val keyboardController = LocalSoftwareKeyboardController.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val compactHeight = maxHeight < 420.dp
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(
                    horizontal = if (compactHeight) 16.dp else 24.dp,
                    vertical = if (compactHeight) 8.dp else 20.dp,
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (!compactHeight) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                    modifier = Modifier.size(56.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(R.drawable.ic_lyrics),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    s.lyricsScreenTitle,
                    color = MaterialTheme.colorScheme.onBackground,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(6.dp))
            }
            Text(
                s.lyricsEditHint,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(if (compactHeight) 10.dp else 20.dp))
            OutlinedTextField(
                value = editTitle,
                onValueChange = onTitleChange,
                label = { Text(s.lyricsTitleLabel) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth().testTag("lyrics_title_input"),
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = editArtist,
                onValueChange = onArtistChange,
                label = { Text(s.lyricsArtistLabel) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = {
                        keyboardController?.hide()
                        if (editTitle.isNotBlank()) onSearch()
                    }
                ),
                modifier = Modifier.fillMaxWidth().testTag("lyrics_artist_input"),
            )
            if (filename.isNotBlank() || folder.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                if (filename.isNotBlank()) {
                    FieldBlock(s.lyricsFileLabel, filename)
                    if (folder.isNotBlank()) Spacer(Modifier.height(6.dp))
                }
                if (folder.isNotBlank()) FieldBlock(s.lyricsFolderLabel, folder)
            }
            Spacer(Modifier.height(if (compactHeight) 14.dp else 24.dp))
            if (compactHeight) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            keyboardController?.hide()
                            onPaste()
                        },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("lyrics_paste_open"),
                    ) {
                        Text(
                            s.lyricsPasteShort,
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Button(
                        onClick = {
                            keyboardController?.hide()
                            onSearch()
                        },
                        enabled = editTitle.isNotBlank(),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .weight(1.3f)
                            .height(48.dp)
                            .testTag("lyrics_search_submit"),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_search),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            s.lyricsSearchBtn,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            } else {
                Button(
                    onClick = {
                        keyboardController?.hide()
                        onSearch()
                    },
                    enabled = editTitle.isNotBlank(),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("lyrics_search_submit"),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_search),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        s.lyricsSearchBtn,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = {
                        keyboardController?.hide()
                        onPaste()
                    },
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("lyrics_paste_open"),
                ) {
                    Text(
                        s.lyricsPasteBtn,
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun FieldBlock(label: String, value: String) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            value,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.85f),
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun ResultsListBody(
    results: List<LyricsResult>,
    onSelect: (LyricsResult) -> Unit,
    onBack: () -> Unit,
) {
    val s = LocalStrings.current
    val bySource = results.groupingBy { it.source }.eachCount()
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack, modifier = Modifier.minimumInteractiveComponentSize()) {
                Icon(
                    painter = painterResource(R.drawable.ic_arrow_back),
                    contentDescription = s.lyricsBackBtn,
                    tint = MaterialTheme.colorScheme.onBackground,
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    s.lyricsResultsCount(results.size),
                    color = MaterialTheme.colorScheme.onBackground,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    bySource.entries.joinToString(" · ") {
                        "${sourceLabel(it.key)} ${it.value}"
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
            itemsIndexed(results) { _, r ->
                ResultCard(r, onClick = { onSelect(r) })
                Spacer(Modifier.height(8.dp))
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun ResultCard(r: LyricsResult, onClick: () -> Unit) {
    val s = LocalStrings.current
    val isSynced = !r.syncedLyrics.isNullOrBlank()
    val preview = (r.plainLyrics ?: stripLrc(r.syncedLyrics ?: ""))
        .replace("\n", " ")
        .trim()
        .take(120)

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                ) {
                    Text(
                        sourceLabel(r.source),
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (isSynced) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surfaceVariant,
                ) {
                    Text(
                        if (isSynced) "♪ ${s.lyricsSyncedBadge}" else s.lyricsPlainBadge,
                        color = if (isSynced) MaterialTheme.colorScheme.onPrimaryContainer
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
                Spacer(Modifier.weight(1f))
                if (r.durationSec != null) {
                    Text(
                        formatMs(r.durationSec * 1000L),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                r.title.ifBlank { "—" },
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                softWrap = true,
            )
            if (r.artist.isNotBlank()) {
                Text(
                    r.artist,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    softWrap = true,
                )
            }
            if (preview.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    preview + if (preview.length >= 120) "…" else "",
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
internal fun PreviewBody(
    result: LyricsResult,
    onConfirm: () -> Unit,
    onBack: () -> Unit,
) {
    val s = LocalStrings.current
    val isSynced = !result.syncedLyrics.isNullOrBlank()
    val fullText = (result.syncedLyrics ?: result.plainLyrics ?: "")
        .replace(Regex("\\[\\d{1,3}:\\d{2}(?:\\.\\d{1,3})?]"), "")
        .trim()

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack, modifier = Modifier.minimumInteractiveComponentSize()) {
                Icon(
                    painter = painterResource(R.drawable.ic_arrow_back),
                    contentDescription = s.lyricsBackBtn,
                    tint = MaterialTheme.colorScheme.onBackground,
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    result.title.ifBlank { "—" },
                    color = MaterialTheme.colorScheme.onBackground,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    softWrap = true,
                )
                Text(
                    "${sourceLabel(result.source)} · " +
                        (if (isSynced) s.lyricsSyncedBadge else s.lyricsPlainBadge) +
                        (if (result.artist.isNotBlank()) " · ${result.artist}" else ""),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    softWrap = true,
                )
            }
        }

        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                fullText,
                color = MaterialTheme.colorScheme.onBackground,
                fontSize = 16.sp,
                lineHeight = 25.sp,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(32.dp))
        }

        Surface(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = onBack,
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Text(s.lyricsBackBtn)
                }
                Spacer(Modifier.weight(1f))
                Button(
                    onClick = onConfirm,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.testTag("lyrics_use_this"),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_check),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        s.lyricsUseThisBtn,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

@Composable
internal fun SyncedBody(
    lines: List<LrcLine>,
    translations: List<String>?,
    positionMs: Long,
    prefs: DisplayPrefs,
    isLandscape: Boolean,
    chromeVisible: Boolean,
    landscapeSideReserve: Dp,
    onRevealChrome: () -> Unit,
    onToggleChrome: () -> Unit,
    onSeek: (Long) -> Unit,
) {
    val listState = rememberLazyListState()
    val rawActive = LrcParser.activeIndex(lines, positionMs)
    val active = if (rawActive < 0) 0 else rawActive
    val animatedSidePad by animateDpAsState(
        targetValue = when {
            isLandscape && chromeVisible -> landscapeSideReserve
            isLandscape -> 18.dp
            else -> 0.dp
        },
        label = "syncedSidePad",
    )
    val animatedVerticalPad by animateDpAsState(
        targetValue = if (isLandscape && chromeVisible) 56.dp else 0.dp,
        label = "syncedVertPad",
    )
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onToggleChrome,
            ),
    ) {
        val vp = (if (isLandscape) maxHeight * 0.34f else maxHeight * 0.44f) + animatedVerticalPad * 0.35f
        LaunchedEffect(active, maxHeight) {
            runCatching { listState.animateScrollToItem(active) }
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = animatedSidePad,
                end = if (isLandscape && chromeVisible) 66.dp else animatedSidePad,
                top = vp,
                bottom = vp,
            ),
        ) {
            itemsIndexed(lines) { idx, line ->
                val dist = abs(idx - active)
                SyncedLine(
                    text = line.text,
                    translation = if (prefs.showTranslation) translations?.getOrNull(idx) else null,
                    isActive = idx == active,
                    distance = dist,
                    prefs = prefs,
                    onClick = {
                        if (chromeVisible) onSeek(line.timeMs) else onRevealChrome()
                    },
                )
            }
        }
    }
}

@Composable
private fun SyncedLine(
    text: String,
    translation: String?,
    isActive: Boolean,
    distance: Int,
    prefs: DisplayPrefs,
    onClick: () -> Unit,
) {
    val alpha = when {
        isActive -> 1f
        distance == 1 -> 0.65f
        distance == 2 -> 0.40f
        else -> 0.22f
    }
    val fontSize = if (isActive) prefs.activeFontSize else prefs.fontSize
    val isLightBg = MaterialTheme.colorScheme.background.luminance() > 0.5f
    val activeColor = if (prefs.colorActive == 0xFFFFFDF8L) {
        if (isLightBg) MaterialTheme.colorScheme.primary else Color(0xFFFFFDF8L)
    } else {
        Color(prefs.colorActive)
    }
    val targetLineColor = if (isActive) activeColor else MaterialTheme.colorScheme.onBackground.copy(alpha = alpha)
    val lineColor by animateColorAsState(targetValue = targetLineColor, label = "lyricsLineColor")
    val lineScale by animateFloatAsState(targetValue = if (isActive) 1.03f else 1f, label = "lyricsLineScale")

    Column(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 10.dp)
            .graphicsLayer {
                scaleX = lineScale
                scaleY = lineScale
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text.ifBlank { "♪" },
            color = lineColor,
            fontSize = fontSize.sp,
            fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
            textAlign = TextAlign.Center,
            lineHeight = (fontSize * 1.25f).sp,
        )
        if (isActive && !translation.isNullOrBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                translation,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = (fontSize * 0.62f).sp,
                fontWeight = FontWeight.Normal,
                textAlign = TextAlign.Center,
                lineHeight = (fontSize * 0.85f).sp,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
        }
    }
}

@Composable
internal fun PlainBody(
    text: String,
    translations: List<String>?,
    prefs: DisplayPrefs,
    isLandscape: Boolean,
    chromeVisible: Boolean,
    landscapeSideReserve: Dp,
    onToggleChrome: () -> Unit,
) {
    val lines = remember(text) { text.lines() }
    val showTr = prefs.showTranslation && translations != null && translations.size == lines.size
    val sideStart by animateDpAsState(
        targetValue = when {
            isLandscape && chromeVisible -> landscapeSideReserve + 8.dp
            else -> 24.dp
        },
        label = "plainSideStart",
    )
    val sideEnd by animateDpAsState(
        targetValue = if (isLandscape && chromeVisible) 72.dp else 24.dp,
        label = "plainSideEnd",
    )
    val topBotPad by animateDpAsState(
        targetValue = when {
            isLandscape && chromeVisible -> 56.dp
            isLandscape -> 20.dp
            else -> 64.dp
        },
        label = "plainVertPad",
    )
    Column(
        Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onToggleChrome,
            )
            .verticalScroll(rememberScrollState())
            .padding(
                start = sideStart,
                end = sideEnd,
                top = topBotPad,
                bottom = topBotPad,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (!showTr) {
            Text(
                text,
                color = MaterialTheme.colorScheme.onBackground,
                fontSize = 18.sp,
                lineHeight = 28.sp,
                textAlign = TextAlign.Center,
            )
        } else {
            lines.forEachIndexed { idx, line ->
                if (line.isBlank()) {
                    Spacer(Modifier.height(12.dp))
                } else {
                    Text(
                        line,
                        color = MaterialTheme.colorScheme.onBackground,
                        fontSize = 18.sp,
                        lineHeight = 26.sp,
                        textAlign = TextAlign.Center,
                    )
                    val tr = translations?.getOrNull(idx)
                    if (!tr.isNullOrBlank()) {
                        Spacer(Modifier.height(3.dp))
                        Text(
                            tr,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            textAlign = TextAlign.Center,
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                }
            }
        }
        Spacer(Modifier.height(48.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NotFoundBody(
    onEdit: () -> Unit,
    onPaste: () -> Unit,
    onGoogle: () -> Unit,
) {
    val s = LocalStrings.current
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(horizontal = 24.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.size(64.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(R.drawable.ic_lyrics),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(30.dp),
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(
                s.lyricsNotFoundTitle,
                color = MaterialTheme.colorScheme.onBackground,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                s.lyricsNotFoundHint,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(20.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalButton(onClick = onEdit, shape = RoundedCornerShape(16.dp)) {
                    Text(s.lyricsEditBtn)
                }
                FilledTonalButton(onClick = onPaste, shape = RoundedCornerShape(16.dp)) {
                    Text(s.lyricsPasteShort)
                }
                OutlinedButton(onClick = onGoogle, shape = RoundedCornerShape(16.dp)) {
                    Text(s.lyricsGoogleBtn)
                }
            }
        }
    }
}

@Composable
internal fun PasteSheetBody(onCancel: () -> Unit, onSave: (String) -> Unit) {
    val s = LocalStrings.current
    var text by remember { mutableStateOf("") }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            s.lyricsPasteTitle,
            color = MaterialTheme.colorScheme.onBackground,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            s.lyricsPasteNote,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(16.dp))
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            label = { Text(s.lyricsTextLabel) },
            minLines = 8,
            maxLines = 20,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(20.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedButton(
                onClick = onCancel,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.weight(1f).height(48.dp),
            ) {
                Text(s.cancelLabel)
            }
            Button(
                onClick = { onSave(text) },
                enabled = text.isNotBlank(),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.weight(1f).height(48.dp),
            ) {
                Text(s.lyricsSaveBtn, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
internal fun ErrorBody(msg: String, onRetry: () -> Unit, onEdit: () -> Unit) {
    val s = LocalStrings.current
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(horizontal = 24.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.size(56.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.size(26.dp),
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(
                "${s.lyricsErrorPrefix}$msg",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FilledTonalButton(onClick = onRetry, shape = RoundedCornerShape(16.dp)) {
                    Text(s.lyricsRetryBtn)
                }
                OutlinedButton(onClick = onEdit, shape = RoundedCornerShape(16.dp)) {
                    Text(s.lyricsEditBtn)
                }
            }
        }
    }
}

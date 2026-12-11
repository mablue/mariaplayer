package ir.mariaplayer.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ir.mariaplayer.R
import ir.mariaplayer.data.CollectionRule
import ir.mariaplayer.data.RuleEvalContext
import ir.mariaplayer.data.Track
import ir.mariaplayer.i18n.AppStrings
import ir.mariaplayer.i18n.LocalStrings
import androidx.compose.foundation.clickable

private data class SmartPreset(
    val chipLabel: String,
    val defaultName: String,
    val combinator: String,
    val conditions: List<CollectionRule>,
)

private val CURATED_EMOJIS = listOf(
    "🎵", "🔥", "💎", "🎧", "🇮🇷", "🌍", "🆕", "🧹",
    "🎙️", "📚", "📜", "🌙", "🚗", "🏋️", "⭐", "💔",
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CollectionRuleEditor(
    title: String,
    initialLabel: String,
    initialRule: CollectionRule,
    initialExclude: Boolean,
    allTracks: List<Track>?,
    trashedIds: Set<Long> = emptySet(),
    availableFolders: List<String> = emptyList(),
    evalContext: RuleEvalContext = RuleEvalContext.EMPTY,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onSave: (label: String, rule: CollectionRule, exclude: Boolean) -> Unit,
    onDelete: (() -> Unit)? = null,
    pinnedCount: Int = 0,
    excludedCount: Int = 0,
    onResetOverrides: (() -> Unit)? = null,
) {
    BackHandler(onBack = onDismiss)

    val strings = LocalStrings.current
    val poolTracks = remember(allTracks, trashedIds) {
        allTracks.orEmpty().filter { it.id !in trashedIds }
    }
    val derivedFolders = remember(availableFolders, poolTracks) {
        if (availableFolders.isNotEmpty()) availableFolders
        else poolTracks.asSequence()
            .map { it.folder }
            .filter { it.isNotBlank() }
            .distinct()
            .sortedWith { a, b -> a.compareTo(b, ignoreCase = true) }
            .toList()
    }
    val availableGenres = remember(poolTracks) {
        poolTracks.asSequence()
            .mapNotNull { it.genre?.trim()?.takeIf { g -> g.isNotBlank() } }
            .distinct()
            .sortedWith { a, b -> a.compareTo(b, ignoreCase = true) }
            .toList()
    }

    val presets = remember(strings) {
        listOf(
            SmartPreset(
                chipLabel = strings.studio.presetHiFiLabel,
                defaultName = strings.studio.presetHiFiName,
                combinator = "OR",
                conditions = listOf(
                    CollectionRule.Format(
                        setOf(
                            CollectionRule.Format.AudioFormat.FLAC_LOSSLESS,
                            CollectionRule.Format.AudioFormat.WAV,
                        )
                    ),
                    CollectionRule.Bitrate(minKbps = 320),
                ),
            ),
            SmartPreset(
                chipLabel = strings.studio.presetUnplayedLabel,
                defaultName = strings.studio.presetUnplayedName,
                combinator = "AND",
                conditions = listOf(CollectionRule.TrackState(CollectionRule.TrackState.StateKind.UNPLAYED)),
            ),
            SmartPreset(
                chipLabel = strings.studio.presetPersianLabel,
                defaultName = strings.studio.presetPersianName,
                combinator = "AND",
                conditions = listOf(
                    CollectionRule.Script(setOf(CollectionRule.Script.TextScript.PERSIAN_ARABIC)),
                    CollectionRule.Duration(maxMs = 10 * 60_000L),
                ),
            ),
            SmartPreset(
                chipLabel = strings.studio.presetLatinLabel,
                defaultName = strings.studio.presetLatinName,
                combinator = "AND",
                conditions = listOf(
                    CollectionRule.Script(setOf(CollectionRule.Script.TextScript.LATIN)),
                    CollectionRule.Duration(maxMs = 10 * 60_000L),
                ),
            ),
            SmartPreset(
                chipLabel = strings.studio.presetSyncedLyricsLabel,
                defaultName = strings.studio.presetSyncedLyricsName,
                combinator = "AND",
                conditions = listOf(
                    CollectionRule.TrackState(CollectionRule.TrackState.StateKind.HAS_LYRICS_SYNCED)
                ),
            ),
            SmartPreset(
                chipLabel = strings.studio.presetCleanupLabel,
                defaultName = strings.studio.presetCleanupName,
                combinator = "OR",
                conditions = listOf(
                    CollectionRule.Bitrate(maxKbps = 127),
                    CollectionRule.TrackState(CollectionRule.TrackState.StateKind.HIGH_SKIP),
                ),
            ),
            SmartPreset(
                chipLabel = strings.studio.presetMissingTagsLabel,
                defaultName = strings.studio.presetMissingTagsName,
                combinator = "AND",
                conditions = listOf(
                    CollectionRule.TrackState(CollectionRule.TrackState.StateKind.MISSING_TAGS)
                ),
            ),
            SmartPreset(
                chipLabel = strings.studio.presetUnorganizedLabel,
                defaultName = strings.studio.presetUnorganizedName,
                combinator = "AND",
                conditions = listOf(
                    CollectionRule.TrackState(CollectionRule.TrackState.StateKind.UNORGANIZED)
                ),
            ),
            SmartPreset(
                chipLabel = strings.studio.presetInProgressLabel,
                defaultName = strings.studio.presetInProgressName,
                combinator = "AND",
                conditions = listOf(
                    CollectionRule.TrackState(CollectionRule.TrackState.StateKind.IN_PROGRESS)
                ),
            ),
            SmartPreset(
                chipLabel = strings.studio.presetRecent30Label,
                defaultName = strings.studio.presetRecent30Name,
                combinator = "AND",
                conditions = listOf(
                    CollectionRule.TrackState(CollectionRule.TrackState.StateKind.RECENT_30_DAYS)
                ),
            ),
            SmartPreset(
                chipLabel = strings.presetShort,
                defaultName = strings.presetShort,
                combinator = "OR",
                conditions = listOf(CollectionRule.Duration(maxMs = 3 * 60_000L)),
            ),
            SmartPreset(
                chipLabel = strings.presetPodcast,
                defaultName = strings.presetPodcast,
                combinator = "OR",
                conditions = listOf(CollectionRule.Duration(minMs = 15 * 60_000L)),
            ),
            SmartPreset(
                chipLabel = strings.presetRemix,
                defaultName = strings.presetRemix,
                combinator = "OR",
                conditions = listOf(CollectionRule.Pattern("remix|live|acoustic|cover|unplugged")),
            ),
        )
    }

    var label by remember { mutableStateOf(initialLabel) }
    var lastAutoPresetName by remember { mutableStateOf<String?>(null) }
    var exclude by remember { mutableStateOf(initialExclude) }
    var combinator by remember {
        mutableStateOf(if (initialRule is CollectionRule.And) "AND" else "OR")
    }
    var conditions by remember {
        mutableStateOf(
            when (initialRule) {
                is CollectionRule.And ->
                    initialRule.rules.filterNot { it is CollectionRule.Manual && it.trackIds.isEmpty() }
                is CollectionRule.Or ->
                    initialRule.rules.filterNot { it is CollectionRule.Manual && it.trackIds.isEmpty() }
                is CollectionRule.All -> emptyList()
                is CollectionRule.Manual ->
                    if (initialRule.trackIds.isEmpty()) emptyList() else listOf(initialRule)
                else -> listOf(initialRule)
            }
        )
    }

    val currentRule: CollectionRule = remember(conditions, combinator) {
        when {
            conditions.isEmpty() -> CollectionRule.Manual(emptyList())
            conditions.size == 1 -> conditions[0]
            combinator == "AND" -> CollectionRule.And(conditions)
            else -> CollectionRule.Or(conditions)
        }
    }

    val hasRegexError = remember(currentRule) { containsInvalidRegex(currentRule) }

    val matchedTracks = remember(currentRule, poolTracks, evalContext) {
        if (conditions.isEmpty()) emptyList()
        else poolTracks.filter { currentRule.matches(it, evalContext) }
    }
    val totalMatchedDurationMs = remember(matchedTracks) {
        matchedTracks.sumOf { it.durationMs.coerceAtLeast(0L) }
    }
    val presetCounts = remember(presets, poolTracks, evalContext) {
        presets.associate { p ->
            val r = when {
                p.conditions.size == 1 -> p.conditions[0]
                p.combinator == "AND" -> CollectionRule.And(p.conditions)
                else -> CollectionRule.Or(p.conditions)
            }
            p.chipLabel to poolTracks.count { r.matches(it, evalContext) }
        }
    }

    var portraitTabIndex by remember { mutableIntStateOf(0) }

    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier
            .fillMaxSize()
            .testTag("smart_playlist_studio"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .imePadding(),
        ) {
            // ── Sticky Studio Header ──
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
                        .testTag("studio_close_btn"),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = strings.cancelLabel,
                    )
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (onDelete != null) {
                    TextButton(onClick = onDelete) {
                        Text(strings.deleteLabel, color = MaterialTheme.colorScheme.error)
                    }
                }
                Button(
                    enabled = label.isNotBlank() && !hasRegexError,
                    onClick = { onSave(label.trim(), currentRule, exclude) },
                    modifier = Modifier.testTag("studio_save_btn"),
                ) {
                    Text(confirmLabel)
                }
            }

            // ── Sticky Live Match Telemetry Strip ──
            val totalCount = poolTracks.size
            val ratio = if (totalCount > 0) matchedTracks.size.toFloat() / totalCount.toFloat() else 0f
            val pct = (ratio * 100f).toInt()

            Surface(
                color = if (hasRegexError) {
                    MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f)
                } else {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = strings.studio.liveMatchTelemetry(matchedTracks.size, totalCount),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (hasRegexError) {
                                    MaterialTheme.colorScheme.onErrorContainer
                                } else {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                },
                                modifier = Modifier.testTag("studio_live_match_count"),
                            )
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.75f),
                            ) {
                                Text(
                                    text = "$pct%",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                )
                            }
                        }
                        Text(
                            text = if (hasRegexError) {
                                strings.studio.regexInvalidError
                            } else {
                                strings.studio.liveMatchedTotalDuration(formatCompactDur(totalMatchedDurationMs))
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = if (hasRegexError) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                            },
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { ratio.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(999.dp)),
                    )
                }
            }

            // ── Responsive Body: Dual-Pane Landscape vs Segmented Portrait ──
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                val isWide = maxWidth >= 720.dp

                val builderContent: @Composable (Modifier) -> Unit = { mod ->
                    Column(
                        modifier = mod
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                            .animateContentSize(),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        // Identity + Emoji Row
                        OutlinedTextField(
                            value = label,
                            onValueChange = {
                                label = it
                                lastAutoPresetName = null
                            },
                            singleLine = true,
                            label = { Text(strings.listNameLabel) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("studio_name_input"),
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = strings.studio.emojiPickerLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            CURATED_EMOJIS.forEach { emoji ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (label.startsWith(emoji)) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                    },
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable {
                                            label = applyLeadingEmoji(label, emoji)
                                            lastAutoPresetName = null
                                        },
                                ) {
                                    Text(
                                        text = emoji,
                                        style = MaterialTheme.typography.titleMedium,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                    )
                                }
                            }
                        }

                        // Curated Smart Presets with Emojis + Live Counts
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = strings.presetsHeading,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.secondary,
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                presets.forEach { preset ->
                                    val count = presetCounts[preset.chipLabel] ?: 0
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        border = BorderStroke(
                                            1.dp,
                                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f),
                                        ),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(14.dp))
                                            .clickable {
                                                if (label.isBlank() || label == lastAutoPresetName) {
                                                    label = preset.defaultName
                                                    lastAutoPresetName = preset.defaultName
                                                }
                                                combinator = preset.combinator
                                                conditions = preset.conditions
                                            },
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Text(
                                                text = preset.chipLabel,
                                                style = MaterialTheme.typography.labelLarge,
                                            )
                                            Surface(
                                                shape = RoundedCornerShape(999.dp),
                                                color = MaterialTheme.colorScheme.secondaryContainer,
                                            ) {
                                                Text(
                                                    text = count.toString(),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Exclude toggle + Manual Overrides summary
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { exclude = !exclude }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = exclude, onCheckedChange = { exclude = it })
                            Text(strings.excludeOthersLabel, style = MaterialTheme.typography.bodySmall)
                        }

                        if ((pinnedCount > 0 || excludedCount > 0) && onResetOverrides != null) {
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        strings.forceOverridesSummary(pinnedCount, excludedCount),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.weight(1f),
                                    )
                                    TextButton(onClick = onResetOverrides) {
                                        Text(strings.resetOverridesBtn)
                                    }
                                }
                            }
                        }

                        // Combinator Toggle (shown when > 1 conditions)
                        if (conditions.size > 1) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = strings.matchLogicLabel,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                FilterChip(
                                    selected = combinator == "AND",
                                    onClick = { combinator = "AND" },
                                    label = { Text(strings.logicAnd) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    ),
                                )
                                FilterChip(
                                    selected = combinator == "OR",
                                    onClick = { combinator = "OR" },
                                    label = { Text(strings.logicOr) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    ),
                                )
                            }
                        }

                        // Active Condition Cards
                        conditions.forEachIndexed { idx, cond ->
                            RuleConditionCard(
                                rule = cond,
                                poolTracks = poolTracks,
                                evalContext = evalContext,
                                availableFolders = derivedFolders,
                                availableGenres = availableGenres,
                                strings = strings,
                                onChange = { newRule ->
                                    conditions = conditions.toMutableList().also { it[idx] = newRule }
                                },
                                onRemove = {
                                    conditions = conditions.toMutableList().also { it.removeAt(idx) }
                                },
                            )
                        }

                        if (conditions.isEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = strings.condManualHint,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(14.dp),
                                )
                            }
                        }

                        // Add Condition Palette (1-tap chips for every rule category)
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "+ ${strings.addConditionBtn}",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                val palette: List<Pair<String, () -> CollectionRule>> = listOf(
                                    strings.condRegex to { CollectionRule.Pattern("") },
                                    strings.studio.condBitrate to { CollectionRule.Bitrate(minKbps = 320) },
                                    strings.studio.condFormat to {
                                        CollectionRule.Format(setOf(CollectionRule.Format.AudioFormat.FLAC_LOSSLESS))
                                    },
                                    strings.studio.condTrackState to {
                                        CollectionRule.TrackState(CollectionRule.TrackState.StateKind.UNPLAYED)
                                    },
                                    strings.studio.condScript to {
                                        CollectionRule.Script(setOf(CollectionRule.Script.TextScript.PERSIAN_ARABIC))
                                    },
                                    strings.condDuration to { CollectionRule.Duration(maxMs = 5 * 60_000L) },
                                    strings.studio.condFolder to { CollectionRule.Folder(emptySet()) },
                                    strings.studio.condYear to { CollectionRule.Year(minYear = 2020) },
                                    strings.studio.condGenre to { CollectionRule.Genre("") },
                                )
                                palette.forEach { (chipTitle, factory) ->
                                    SuggestionChip(
                                        onClick = { conditions = conditions + factory() },
                                        label = { Text(chipTitle) },
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                    }
                }

                if (isWide) {
                    Row(Modifier.fillMaxSize()) {
                        builderContent(
                            Modifier
                                .weight(0.56f)
                                .fillMaxHeight()
                        )
                        VerticalDivider()
                        LiveMatchPreviewPane(
                            matchedTracks = matchedTracks,
                            evalContext = evalContext,
                            strings = strings,
                            modifier = Modifier
                                .weight(0.44f)
                                .fillMaxHeight()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                        )
                    }
                } else {
                    Column(Modifier.fillMaxSize()) {
                        SingleChoiceSegmentedButtonRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                        ) {
                            SegmentedButton(
                                selected = portraitTabIndex == 0,
                                onClick = { portraitTabIndex = 0 },
                                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                            ) {
                                Text(
                                    text = "${strings.studio.studioBuilderTab} (${conditions.size})",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            SegmentedButton(
                                selected = portraitTabIndex == 1,
                                onClick = { portraitTabIndex = 1 },
                                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                            ) {
                                Text(
                                    text = "${strings.studio.studioPreviewTab} (${matchedTracks.size})",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        HorizontalDivider()
                        if (portraitTabIndex == 0) {
                            builderContent(
                                Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                            )
                        } else {
                            LiveMatchPreviewPane(
                                matchedTracks = matchedTracks,
                                evalContext = evalContext,
                                strings = strings,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun applyLeadingEmoji(current: String, emoji: String): String {
    val trimmed = current.trimStart()
    val existingPrefix = CURATED_EMOJIS.firstOrNull { trimmed.startsWith(it) }
    val rest = if (existingPrefix != null) trimmed.removePrefix(existingPrefix).trimStart() else trimmed
    return if (rest.isBlank()) emoji else "$emoji $rest"
}

private fun containsInvalidRegex(rule: CollectionRule): Boolean = when (rule) {
    is CollectionRule.Pattern -> CollectionRule.compileRegex(rule.pattern).isFailure
    is CollectionRule.Genre -> rule.pattern.isNotBlank() && CollectionRule.compileRegex(rule.pattern).isFailure
    is CollectionRule.Not -> containsInvalidRegex(rule.rule)
    is CollectionRule.And -> rule.rules.any { containsInvalidRegex(it) }
    is CollectionRule.Or -> rule.rules.any { containsInvalidRegex(it) }
    else -> false
}

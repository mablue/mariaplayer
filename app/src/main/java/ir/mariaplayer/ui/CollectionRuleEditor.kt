package ir.mariaplayer.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.unit.sp
import ir.mariaplayer.R
import ir.mariaplayer.data.CollectionRule
import ir.mariaplayer.data.CollectionRule.Format.AudioFormat
import ir.mariaplayer.data.CollectionRule.Script.TextScript
import ir.mariaplayer.data.CollectionRule.TrackState.StateKind
import ir.mariaplayer.data.RuleEvalContext
import ir.mariaplayer.data.Track
import ir.mariaplayer.i18n.AppStrings
import ir.mariaplayer.i18n.LocalStrings

private data class SmartPreset(
    val id: String,
    val emoji: String,
    val title: String,
    val description: String,
    val rule: CollectionRule,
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

    val presets = remember(strings) { buildSmartPresets(strings) }

    var label by remember { mutableStateOf(initialLabel) }
    var selectedPresetId by remember { mutableStateOf<String?>(null) }
    var exclude by remember { mutableStateOf(initialExclude) }

    val initialUnpacked = remember(initialRule) { unpackTopRule(initialRule) }
    var combinator by remember { mutableStateOf(initialUnpacked.first) }
    var conditions by remember { mutableStateOf(initialUnpacked.second) }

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
            p.id to poolTracks.count { p.rule.matches(it, evalContext) }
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
                        // 1. Ready Smart Presets Gallery (ABOVE Name — 2 compact scrollable rows)
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = strings.presetsHeading,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            Text(
                                text = strings.studio.presetsNoobHint,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )

                            val topRowPresets = remember(presets) {
                                presets.filterIndexed { idx, _ -> idx % 2 == 0 }
                            }
                            val bottomRowPresets = remember(presets) {
                                presets.filterIndexed { idx, _ -> idx % 2 == 1 }
                            }

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                listOf(topRowPresets, bottomRowPresets).forEach { rowPresets ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        rowPresets.forEach { preset ->
                                            val count = presetCounts[preset.id] ?: 0
                                            val isSelected = selectedPresetId == preset.id
                                            PresetTemplateCard(
                                                preset = preset,
                                                matchCount = count,
                                                selected = isSelected,
                                                onClick = {
                                                    selectedPresetId = preset.id
                                                    label = preset.emoji
                                                    val (nextComb, nextConds) = unpackTopRule(preset.rule)
                                                    combinator = nextComb
                                                    conditions = nextConds
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // 2. Tab Name Input (directly underneath presets; auto-populated with preset emoji)
                        OutlinedTextField(
                            value = label,
                            onValueChange = { label = it },
                            singleLine = true,
                            label = { Text(strings.listNameLabel) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("studio_name_input"),
                        )

                        // 3. Exclude toggle + Manual Overrides summary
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

                        // 4. Top-level Combinator Toggle (shown when > 1 conditions)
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

                        // 5. Active Condition Cards (including recursive AND/OR group cards)
                        conditions.forEachIndexed { idx, cond ->
                            RuleConditionCard(
                                rule = cond,
                                poolTracks = poolTracks,
                                evalContext = evalContext,
                                availableFolders = derivedFolders,
                                availableGenres = availableGenres,
                                strings = strings,
                                onChange = { newRule ->
                                    selectedPresetId = null
                                    conditions = conditions.toMutableList().also { it[idx] = newRule }
                                },
                                onRemove = {
                                    selectedPresetId = null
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

                        // 6. Add Condition Palette (including nested AND/OR sub-group creator)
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
                                        CollectionRule.Format(setOf(AudioFormat.FLAC_LOSSLESS))
                                    },
                                    strings.studio.condTrackState to {
                                        CollectionRule.TrackState(StateKind.UNPLAYED)
                                    },
                                    strings.studio.condScript to {
                                        CollectionRule.Script(setOf(TextScript.PERSIAN_ARABIC))
                                    },
                                    strings.condDuration to { CollectionRule.Duration(maxMs = 5 * 60_000L) },
                                    strings.studio.condFolder to { CollectionRule.Folder(emptySet()) },
                                    strings.studio.condYear to { CollectionRule.Year(minYear = 2020) },
                                    strings.studio.condGenre to { CollectionRule.Genre("") },
                                    strings.studio.condGroup to {
                                        val starter = listOf(
                                            CollectionRule.Duration(maxMs = 10 * 60_000L),
                                            CollectionRule.TrackState(StateKind.UNPLAYED),
                                        )
                                        if (combinator == "AND") CollectionRule.Or(starter)
                                        else CollectionRule.And(starter)
                                    },
                                )
                                palette.forEach { (chipTitle, factory) ->
                                    SuggestionChip(
                                        onClick = {
                                            selectedPresetId = null
                                            conditions = conditions + factory()
                                        },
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

@Composable
private fun PresetTemplateCard(
    preset: SmartPreset,
    matchCount: Int,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
            },
        ),
        modifier = Modifier
            .width(184.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag("studio_preset_${preset.id}"),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = preset.emoji,
                    fontSize = 18.sp,
                )
                Text(
                    text = preset.title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = if (selected) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    modifier = Modifier.weight(1f),
                )
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (selected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.secondaryContainer
                    },
                ) {
                    Text(
                        text = matchCount.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (selected) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        },
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                    )
                }
            }
            Text(
                text = preset.description,
                style = MaterialTheme.typography.labelSmall,
                fontSize = 10.5.sp,
                color = if (selected) {
                    MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f)
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun unpackTopRule(rule: CollectionRule): Pair<String, List<CollectionRule>> = when (rule) {
    is CollectionRule.And -> "AND" to rule.rules.filterNot { it is CollectionRule.Manual && it.trackIds.isEmpty() }
    is CollectionRule.Or -> "OR" to rule.rules.filterNot { it is CollectionRule.Manual && it.trackIds.isEmpty() }
    is CollectionRule.All -> "OR" to emptyList()
    is CollectionRule.Manual -> "OR" to if (rule.trackIds.isEmpty()) emptyList() else listOf(rule)
    else -> "OR" to listOf(rule)
}

private fun buildSmartPresets(strings: AppStrings): List<SmartPreset> {
    fun meta(id: String, fallbackTitle: String, fallbackDesc: String): Pair<String, String> =
        strings.studio.presetTexts[id] ?: (fallbackTitle to fallbackDesc)

    val specs = listOf(
        Triple("unplayed", "🧌", CollectionRule.TrackState(StateKind.UNPLAYED)),
        Triple(
            "hifi",
            "💎",
            CollectionRule.Or(
                listOf(
                    CollectionRule.Format(setOf(AudioFormat.FLAC_LOSSLESS, AudioFormat.WAV)),
                    CollectionRule.Bitrate(minKbps = 320),
                )
            ),
        ),
        Triple(
            "top",
            "🔥",
            CollectionRule.Or(
                listOf(
                    CollectionRule.TrackState(StateKind.IS_FAVORITE),
                    CollectionRule.TrackState(StateKind.MOST_PLAYED),
                )
            ),
        ),
        Triple(
            "road",
            "🚗",
            CollectionRule.Or(
                listOf(
                    CollectionRule.And(
                        listOf(
                            CollectionRule.Duration(minMs = 2 * 60_000L, maxMs = 8 * 60_000L),
                            CollectionRule.Or(
                                listOf(
                                    CollectionRule.TrackState(StateKind.MOST_PLAYED),
                                    CollectionRule.TrackState(StateKind.IS_FAVORITE),
                                )
                            ),
                        )
                    ),
                    CollectionRule.Pattern("remix|dance|road|party|شاد|بندری"),
                    CollectionRule.Genre("pop|dance|electronic|rock"),
                )
            ),
        ),
        Triple(
            "chill",
            "🌙",
            CollectionRule.Or(
                listOf(
                    CollectionRule.And(
                        listOf(
                            CollectionRule.Duration(minMs = 3 * 60_000L, maxMs = 9 * 60_000L),
                            CollectionRule.Pattern("chill|lofi|acoustic|piano|sleep|night|rain|sad|آرام|شب|غم|بی‌کلام"),
                        )
                    ),
                    CollectionRule.Genre("ambient|chill|lofi|acoustic|jazz|classical|instrumental"),
                )
            ),
        ),
        Triple(
            "workout",
            "💪",
            CollectionRule.Or(
                listOf(
                    CollectionRule.And(
                        listOf(
                            CollectionRule.Duration(minMs = 2 * 60_000L, maxMs = 6 * 60_000L),
                            CollectionRule.Pattern("remix|club|bass|workout|gym|trap|power|انرژی|رپ"),
                        )
                    ),
                    CollectionRule.Genre("rock|metal|electronic|dance|hip-hop|rap|workout"),
                )
            ),
        ),
        Triple(
            "persian",
            "🇮🇷",
            CollectionRule.And(
                listOf(
                    CollectionRule.Script(setOf(TextScript.PERSIAN_ARABIC)),
                    CollectionRule.Duration(maxMs = 10 * 60_000L),
                )
            ),
        ),
        Triple(
            "latin",
            "🌍",
            CollectionRule.And(
                listOf(
                    CollectionRule.Script(setOf(TextScript.LATIN)),
                    CollectionRule.Duration(maxMs = 10 * 60_000L),
                )
            ),
        ),
        Triple(
            "lyrics",
            "📜",
            CollectionRule.Or(
                listOf(
                    CollectionRule.TrackState(StateKind.HAS_LYRICS_SYNCED),
                    CollectionRule.TrackState(StateKind.HAS_ANY_LYRICS),
                )
            ),
        ),
        Triple(
            "fresh",
            "✨",
            CollectionRule.Or(
                listOf(
                    CollectionRule.TrackState(StateKind.RECENT_30_DAYS),
                    CollectionRule.And(
                        listOf(
                            CollectionRule.Year(minYear = 2024),
                            CollectionRule.TrackState(StateKind.UNPLAYED),
                        )
                    ),
                )
            ),
        ),
        Triple("resume", "🌗", CollectionRule.TrackState(StateKind.IN_PROGRESS)),
        Triple(
            "podcast",
            "🎙️",
            CollectionRule.Or(
                listOf(
                    CollectionRule.Duration(minMs = 12 * 60_000L),
                    CollectionRule.Pattern("podcast|episode|پادکست|اپیزود|رادیو|مصاحبه"),
                    CollectionRule.Genre("podcast|speech|talk"),
                )
            ),
        ),
        Triple(
            "remix",
            "🎸",
            CollectionRule.Pattern("remix|live|acoustic|cover|unplugged|dj|mashup|رمیکس|زنده"),
        ),
        Triple(
            "albums",
            "💿",
            CollectionRule.And(
                listOf(
                    CollectionRule.Not(CollectionRule.TrackState(StateKind.MISSING_TAGS)),
                    CollectionRule.Not(CollectionRule.TrackState(StateKind.SINGLE_TRACK)),
                )
            ),
        ),
        Triple("tags", "🏷️", CollectionRule.TrackState(StateKind.MISSING_TAGS)),
        Triple("inbox", "📦", CollectionRule.TrackState(StateKind.UNORGANIZED)),
        Triple(
            "cleanup",
            "🧹",
            CollectionRule.Or(
                listOf(
                    CollectionRule.TrackState(StateKind.HIGH_SKIP),
                    CollectionRule.And(
                        listOf(
                            CollectionRule.Bitrate(maxKbps = 127),
                            CollectionRule.Not(CollectionRule.TrackState(StateKind.IS_FAVORITE)),
                        )
                    ),
                )
            ),
        ),
        Triple("short", "⚡", CollectionRule.Duration(maxMs = 3 * 60_000L)),
    )

    return specs.map { (id, emoji, rule) ->
        val (t, d) = meta(id, id, "")
        SmartPreset(id = id, emoji = emoji, title = t, description = d, rule = rule)
    }
}

private fun containsInvalidRegex(rule: CollectionRule): Boolean = when (rule) {
    is CollectionRule.Pattern -> CollectionRule.compileRegex(rule.pattern).isFailure
    is CollectionRule.Genre -> rule.pattern.isNotBlank() && CollectionRule.compileRegex(rule.pattern).isFailure
    is CollectionRule.Not -> containsInvalidRegex(rule.rule)
    is CollectionRule.And -> rule.rules.any { containsInvalidRegex(it) }
    is CollectionRule.Or -> rule.rules.any { containsInvalidRegex(it) }
    else -> false
}

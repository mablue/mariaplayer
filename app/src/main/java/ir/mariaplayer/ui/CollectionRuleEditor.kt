package ir.mariaplayer.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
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
import androidx.compose.runtime.LaunchedEffect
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
import ir.mariaplayer.data.CollectionRule.Format.AudioFormat
import ir.mariaplayer.data.CollectionRule.Script.TextScript
import ir.mariaplayer.data.CollectionRule.TrackState.StateKind
import ir.mariaplayer.data.RuleEvalContext
import ir.mariaplayer.data.Track
import ir.mariaplayer.i18n.LocalStrings

data class LocalRuleDraft(
    val label: String,
    val rule: CollectionRule,
    val exclude: Boolean,
    val canSave: Boolean,
)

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
    var draft by remember(initialLabel, initialRule, initialExclude) {
        mutableStateOf(
            LocalRuleDraft(
                label = initialLabel,
                rule = initialRule,
                exclude = initialExclude,
                canSave = initialLabel.isNotBlank() && !containsInvalidRegex(initialRule),
            )
        )
    }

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
                    enabled = draft.canSave,
                    onClick = { onSave(draft.label.trim(), draft.rule, draft.exclude) },
                    modifier = Modifier.testTag("studio_save_btn"),
                ) {
                    Text(confirmLabel)
                }
            }

            LocalRuleBuilderContent(
                initialLabel = initialLabel,
                initialRule = initialRule,
                initialExclude = initialExclude,
                allTracks = allTracks,
                trashedIds = trashedIds,
                availableFolders = availableFolders,
                evalContext = evalContext,
                pinnedCount = pinnedCount,
                excludedCount = excludedCount,
                onResetOverrides = onResetOverrides,
                onDraftChange = { draft = it },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LocalRuleBuilderContent(
    initialLabel: String,
    initialRule: CollectionRule,
    initialExclude: Boolean,
    allTracks: List<Track>?,
    trashedIds: Set<Long> = emptySet(),
    availableFolders: List<String> = emptyList(),
    evalContext: RuleEvalContext = RuleEvalContext.EMPTY,
    pinnedCount: Int = 0,
    excludedCount: Int = 0,
    onResetOverrides: (() -> Unit)? = null,
    onDraftChange: (LocalRuleDraft) -> Unit,
    modifier: Modifier = Modifier,
) {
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

    var label by remember(initialLabel) { mutableStateOf(initialLabel) }
    var selectedPresetId by remember { mutableStateOf<String?>(null) }
    var exclude by remember(initialExclude) { mutableStateOf(initialExclude) }

    val initialUnpacked = remember(initialRule) { unpackTopRule(initialRule) }
    var combinator by remember(initialRule) { mutableStateOf(initialUnpacked.first) }
    var conditions by remember(initialRule) { mutableStateOf(initialUnpacked.second) }

    val currentRule: CollectionRule = remember(conditions, combinator) {
        when {
            conditions.isEmpty() -> CollectionRule.Manual(emptyList())
            conditions.size == 1 -> conditions[0]
            combinator == "AND" -> CollectionRule.And(conditions)
            else -> CollectionRule.Or(conditions)
        }
    }

    val hasRegexError = remember(currentRule) { containsInvalidRegex(currentRule) }

    LaunchedEffect(label, currentRule, exclude, hasRegexError) {
        onDraftChange(
            LocalRuleDraft(
                label = label,
                rule = currentRule,
                exclude = exclude,
                canSave = label.isNotBlank() && !hasRegexError,
            )
        )
    }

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

    Column(modifier = modifier) {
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
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = strings.presetsHeading,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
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
                                        PresetTemplateCard(
                                            preset = preset,
                                            matchCount = count,
                                            selected = selectedPresetId == preset.id,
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

                    OutlinedTextField(
                        value = label,
                        onValueChange = { label = it },
                        singleLine = true,
                        label = { Text(strings.listNameLabel) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("studio_name_input"),
                    )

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

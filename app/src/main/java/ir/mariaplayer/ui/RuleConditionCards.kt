package ir.mariaplayer.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ir.mariaplayer.R
import ir.mariaplayer.data.CollectionRule
import ir.mariaplayer.data.RuleEvalContext
import ir.mariaplayer.data.Track
import ir.mariaplayer.i18n.AppStrings

@Composable
internal fun RuleConditionCard(
    rule: CollectionRule,
    poolTracks: List<Track>,
    evalContext: RuleEvalContext,
    availableFolders: List<String>,
    availableGenres: List<String>,
    strings: AppStrings,
    onChange: (CollectionRule) -> Unit,
    onRemove: () -> Unit,
    allowNestedGroup: Boolean = true,
) {
    val isInverted = rule is CollectionRule.Not
    val innerRule = if (rule is CollectionRule.Not) rule.rule else rule

    val singleMatchCount = remember(rule, poolTracks, evalContext) {
        poolTracks.count { rule.matches(it, evalContext) }
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(
            width = 1.dp,
            color = if (isInverted) {
                MaterialTheme.colorScheme.tertiary.copy(alpha = 0.55f)
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
            },
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = conditionTitle(innerRule, strings),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (singleMatchCount > 0) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.75f)
                    },
                ) {
                    Text(
                        text = strings.studio.conditionMatchBadge(singleMatchCount),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (singleMatchCount > 0) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.onErrorContainer
                        },
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
                if (innerRule !is CollectionRule.Manual && innerRule !is CollectionRule.All) {
                    FilterChip(
                        selected = isInverted,
                        onClick = {
                            val next = if (isInverted) innerRule else CollectionRule.Not(innerRule)
                            onChange(next)
                        },
                        label = { Text(strings.studio.invertRuleLabel, style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onTertiaryContainer,
                        ),
                    )
                }
                IconButton(
                    onClick = onRemove,
                    modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = strings.deleteLabel,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            val updateInner: (CollectionRule) -> Unit = { updated ->
                onChange(if (isInverted) CollectionRule.Not(updated) else updated)
            }

            when (innerRule) {
                is CollectionRule.Duration -> DurationFields(innerRule, strings, updateInner)
                is CollectionRule.Pattern -> PatternFields(innerRule, strings, updateInner)
                is CollectionRule.Bitrate -> BitrateFields(innerRule, strings, updateInner)
                is CollectionRule.Format -> FormatFields(innerRule, strings, updateInner)
                is CollectionRule.Year -> YearFields(innerRule, strings, updateInner)
                is CollectionRule.Genre -> GenreFields(innerRule, availableGenres, strings, updateInner)
                is CollectionRule.Script -> ScriptFields(innerRule, strings, updateInner)
                is CollectionRule.Folder -> FolderFields(innerRule, availableFolders, strings, updateInner)
                is CollectionRule.TrackState -> TrackStateFields(innerRule, strings, updateInner)
                is CollectionRule.And, is CollectionRule.Or -> if (allowNestedGroup) {
                    RuleGroupFields(
                        rule = innerRule,
                        poolTracks = poolTracks,
                        evalContext = evalContext,
                        availableFolders = availableFolders,
                        availableGenres = availableGenres,
                        strings = strings,
                        onChange = updateInner,
                        onRemoveGroup = onRemove,
                    )
                }
                is CollectionRule.Manual -> Text(
                    strings.condManualHint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                else -> {}
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RuleGroupFields(
    rule: CollectionRule,
    poolTracks: List<Track>,
    evalContext: RuleEvalContext,
    availableFolders: List<String>,
    availableGenres: List<String>,
    strings: AppStrings,
    onChange: (CollectionRule) -> Unit,
    onRemoveGroup: () -> Unit,
) {
    val isAnd = rule is CollectionRule.And
    val childRules = when (rule) {
        is CollectionRule.And -> rule.rules
        is CollectionRule.Or -> rule.rules
        else -> emptyList()
    }
    val wrapChildren: (Boolean, List<CollectionRule>) -> CollectionRule = { andMode, kids ->
        if (andMode) CollectionRule.And(kids) else CollectionRule.Or(kids)
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = isAnd,
                onClick = { onChange(wrapChildren(true, childRules)) },
                label = { Text(strings.logicAnd, style = MaterialTheme.typography.labelSmall) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                ),
            )
            FilterChip(
                selected = !isAnd,
                onClick = { onChange(wrapChildren(false, childRules)) },
                label = { Text(strings.logicOr, style = MaterialTheme.typography.labelSmall) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                ),
            )
        }

        childRules.forEachIndexed { idx, child ->
            RuleConditionCard(
                rule = child,
                poolTracks = poolTracks,
                evalContext = evalContext,
                availableFolders = availableFolders,
                availableGenres = availableGenres,
                strings = strings,
                onChange = { updatedChild ->
                    val nextKids = childRules.toMutableList().also { it[idx] = updatedChild }
                    onChange(wrapChildren(isAnd, nextKids))
                },
                onRemove = {
                    val nextKids = childRules.toMutableList().also { it.removeAt(idx) }
                    if (nextKids.isEmpty()) onRemoveGroup()
                    else onChange(wrapChildren(isAnd, nextKids))
                },
                allowNestedGroup = true,
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = strings.studio.addToGroupLabel,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                val quickFactories: List<Pair<String, () -> CollectionRule>> = listOf(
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
                quickFactories.forEach { (chipLabel, factory) ->
                    SuggestionChip(
                        onClick = { onChange(wrapChildren(isAnd, childRules + factory())) },
                        label = { Text(chipLabel, style = MaterialTheme.typography.labelSmall) },
                    )
                }
            }
        }
    }
}

private fun conditionTitle(rule: CollectionRule, s: AppStrings): String = when (rule) {
    is CollectionRule.Duration -> s.condDuration
    is CollectionRule.Pattern -> s.condRegex
    is CollectionRule.Bitrate -> s.studio.condBitrate
    is CollectionRule.Format -> s.studio.condFormat
    is CollectionRule.Year -> s.studio.condYear
    is CollectionRule.Genre -> s.studio.condGenre
    is CollectionRule.Script -> s.studio.condScript
    is CollectionRule.Folder -> s.studio.condFolder
    is CollectionRule.TrackState -> s.studio.condTrackState
    is CollectionRule.And -> "${s.studio.condGroup} · ${s.logicAnd}"
    is CollectionRule.Or -> "${s.studio.condGroup} · ${s.logicOr}"
    is CollectionRule.Manual -> s.condManual
    else -> "Rule"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DurationFields(
    rule: CollectionRule.Duration,
    strings: AppStrings,
    onChange: (CollectionRule) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val presets = listOf(
                Triple("< 3m", null, 3 * 60_000L),
                Triple("3–10m", 3 * 60_000L, 10 * 60_000L),
                Triple("10–60m", 10 * 60_000L, 60 * 60_000L),
                Triple("60m+", 60 * 60_000L, null),
            )
            presets.forEach { (lbl, minV, maxV) ->
                FilterChip(
                    selected = rule.minMs == minV && rule.maxMs == maxV,
                    onClick = { onChange(CollectionRule.Duration(minV, maxV)) },
                    label = { Text(lbl) },
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = rule.minMs?.let { (it / 60_000).toString() } ?: "",
                onValueChange = { v ->
                    val min = v.filter { it.isDigit() }.toLongOrNull()?.let { it * 60_000L }
                    onChange(rule.copy(minMs = min))
                },
                singleLine = true,
                label = { Text(strings.minMinLabel) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            OutlinedTextField(
                value = rule.maxMs?.let { (it / 60_000).toString() } ?: "",
                onValueChange = { v ->
                    val max = v.filter { it.isDigit() }.toLongOrNull()?.let { it * 60_000L }
                    onChange(rule.copy(maxMs = max))
                },
                singleLine = true,
                label = { Text(strings.maxMinLabel) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PatternFields(
    rule: CollectionRule.Pattern,
    strings: AppStrings,
    onChange: (CollectionRule) -> Unit,
) {
    val compileResult = remember(rule.pattern) { CollectionRule.compileRegex(rule.pattern) }
    val regexError = compileResult.exceptionOrNull()?.message

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = rule.pattern,
            onValueChange = { onChange(rule.copy(pattern = it)) },
            singleLine = true,
            isError = regexError != null,
            label = { Text(strings.regexPatternLabel) },
            placeholder = { Text(strings.regexPlaceholder) },
            supportingText = if (regexError != null) {
                {
                    Text(
                        text = "${strings.studio.regexInvalidError}: $regexError",
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            } else null,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("regex_pattern_input"),
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = strings.studio.regexHelperLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val helpers = listOf("|" to "| (OR)", "^" to "^ Start", "$" to "$ End", "\\b" to "\\b Word", "\\d+" to "\\d+ Num")
            helpers.forEach { (token, label) ->
                SuggestionChip(
                    onClick = { onChange(rule.copy(pattern = rule.pattern + token)) },
                    label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                )
            }
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            CollectionRule.Pattern.Field.entries.forEach { field ->
                val fLabel = when (field) {
                    CollectionRule.Pattern.Field.Title -> strings.studio.fieldTitleLabel
                    CollectionRule.Pattern.Field.Artist -> strings.studio.fieldArtistLabel
                    CollectionRule.Pattern.Field.Album -> strings.studio.fieldAlbumLabel
                    CollectionRule.Pattern.Field.Folder -> strings.studio.fieldFolderLabel
                    CollectionRule.Pattern.Field.Filename -> strings.studio.fieldFilenameLabel
                }
                FilterChip(
                    selected = field in rule.fields,
                    onClick = {
                        val next = if (field in rule.fields) rule.fields - field else rule.fields + field
                        onChange(rule.copy(fields = next))
                    },
                    label = { Text(fLabel, style = MaterialTheme.typography.labelSmall) },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BitrateFields(
    rule: CollectionRule.Bitrate,
    strings: AppStrings,
    onChange: (CollectionRule) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val presets = listOf(
                Triple("< 128 kbps", null, 127),
                Triple("128–256", 128, 256),
                Triple("≥ 256", 256, null),
                Triple("≥ 320 kbps", 320, null),
            )
            presets.forEach { (lbl, minV, maxV) ->
                FilterChip(
                    selected = rule.minKbps == minV && rule.maxKbps == maxV,
                    onClick = { onChange(CollectionRule.Bitrate(minV, maxV)) },
                    label = { Text(lbl) },
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = rule.minKbps?.toString() ?: "",
                onValueChange = { v ->
                    onChange(rule.copy(minKbps = v.filter { it.isDigit() }.toIntOrNull()))
                },
                singleLine = true,
                label = { Text(strings.studio.minKbpsLabel) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            OutlinedTextField(
                value = rule.maxKbps?.toString() ?: "",
                onValueChange = { v ->
                    onChange(rule.copy(maxKbps = v.filter { it.isDigit() }.toIntOrNull()))
                },
                singleLine = true,
                label = { Text(strings.studio.maxKbpsLabel) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FormatFields(
    rule: CollectionRule.Format,
    strings: AppStrings,
    onChange: (CollectionRule) -> Unit,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        CollectionRule.Format.AudioFormat.entries.forEach { fmt ->
            val label = when (fmt) {
                CollectionRule.Format.AudioFormat.FLAC_LOSSLESS -> strings.studio.formatFlacLossless
                CollectionRule.Format.AudioFormat.MP3 -> strings.studio.formatMp3
                CollectionRule.Format.AudioFormat.AAC_M4A -> strings.studio.formatAacM4a
                CollectionRule.Format.AudioFormat.OGG_OPUS -> strings.studio.formatOggOpus
                CollectionRule.Format.AudioFormat.WAV -> strings.studio.formatWav
                CollectionRule.Format.AudioFormat.OTHER -> strings.studio.formatOther
            }
            FilterChip(
                selected = fmt in rule.formats,
                onClick = {
                    val next = if (fmt in rule.formats) rule.formats - fmt else rule.formats + fmt
                    onChange(rule.copy(formats = next))
                },
                label = { Text(label) },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun YearFields(
    rule: CollectionRule.Year,
    strings: AppStrings,
    onChange: (CollectionRule) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val presets = listOf(
                Triple("< 2000", null, 1999),
                Triple("2000s", 2000, 2009),
                Triple("2010s", 2010, 2019),
                Triple("2020+", 2020, null),
            )
            presets.forEach { (lbl, minY, maxY) ->
                FilterChip(
                    selected = rule.minYear == minY && rule.maxYear == maxY,
                    onClick = { onChange(CollectionRule.Year(minY, maxY)) },
                    label = { Text(lbl) },
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = rule.minYear?.toString() ?: "",
                onValueChange = { v ->
                    onChange(rule.copy(minYear = v.filter { it.isDigit() }.take(4).toIntOrNull()))
                },
                singleLine = true,
                label = { Text(strings.studio.minYearLabel) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            OutlinedTextField(
                value = rule.maxYear?.toString() ?: "",
                onValueChange = { v ->
                    onChange(rule.copy(maxYear = v.filter { it.isDigit() }.take(4).toIntOrNull()))
                },
                singleLine = true,
                label = { Text(strings.studio.maxYearLabel) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GenreFields(
    rule: CollectionRule.Genre,
    availableGenres: List<String>,
    strings: AppStrings,
    onChange: (CollectionRule) -> Unit,
) {
    val err = remember(rule.pattern) {
        if (rule.pattern.isBlank()) null
        else CollectionRule.compileRegex(rule.pattern).exceptionOrNull()?.message
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedTextField(
            value = rule.pattern,
            onValueChange = { onChange(rule.copy(pattern = it)) },
            singleLine = true,
            isError = err != null,
            label = { Text(strings.studio.genrePatternLabel) },
            placeholder = { Text(strings.studio.genrePlaceholder) },
            supportingText = err?.let { { Text("${strings.studio.regexInvalidError}: $it", color = MaterialTheme.colorScheme.error) } },
            modifier = Modifier.fillMaxWidth(),
        )
        if (availableGenres.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                availableGenres.take(20).forEach { g ->
                    SuggestionChip(
                        onClick = {
                            val next = if (rule.pattern.isBlank()) Regex.escape(g)
                            else "${rule.pattern}|${Regex.escape(g)}"
                            onChange(rule.copy(pattern = next))
                        },
                        label = { Text(g) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScriptFields(
    rule: CollectionRule.Script,
    strings: AppStrings,
    onChange: (CollectionRule) -> Unit,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        CollectionRule.Script.TextScript.entries.forEach { sc ->
            val label = when (sc) {
                CollectionRule.Script.TextScript.PERSIAN_ARABIC -> strings.studio.scriptPersianArabic
                CollectionRule.Script.TextScript.LATIN -> strings.studio.scriptLatin
                CollectionRule.Script.TextScript.OTHER -> strings.studio.scriptOther
            }
            FilterChip(
                selected = sc in rule.scripts,
                onClick = {
                    val next = if (sc in rule.scripts) rule.scripts - sc else rule.scripts + sc
                    onChange(rule.copy(scripts = next))
                },
                label = { Text(label) },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FolderFields(
    rule: CollectionRule.Folder,
    availableFolders: List<String>,
    strings: AppStrings,
    onChange: (CollectionRule) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = !rule.exclude,
                onClick = { onChange(rule.copy(exclude = false)) },
                label = { Text(strings.studio.folderIncludeMode) },
            )
            FilterChip(
                selected = rule.exclude,
                onClick = { onChange(rule.copy(exclude = true)) },
                label = { Text(strings.studio.folderExcludeMode) },
            )
        }
        if (availableFolders.isEmpty()) {
            Text(
                strings.studio.folderEmptyHint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                availableFolders.forEach { fld ->
                    FilterChip(
                        selected = fld in rule.folders,
                        onClick = {
                            val next = if (fld in rule.folders) rule.folders - fld else rule.folders + fld
                            onChange(rule.copy(folders = next))
                        },
                        label = { Text(fld, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TrackStateFields(
    rule: CollectionRule.TrackState,
    strings: AppStrings,
    onChange: (CollectionRule) -> Unit,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        CollectionRule.TrackState.StateKind.entries.forEach { kind ->
            FilterChip(
                selected = rule.kind == kind,
                onClick = { onChange(CollectionRule.TrackState(kind)) },
                label = { Text(stateLabel(kind, strings), style = MaterialTheme.typography.labelSmall) },
            )
        }
    }
}

internal fun stateLabel(kind: CollectionRule.TrackState.StateKind, s: AppStrings): String = when (kind) {
    CollectionRule.TrackState.StateKind.UNPLAYED -> s.studio.stateUnplayed
    CollectionRule.TrackState.StateKind.MOST_PLAYED -> s.studio.stateMostPlayed
    CollectionRule.TrackState.StateKind.HIGH_SKIP -> s.studio.stateHighSkip
    CollectionRule.TrackState.StateKind.IN_PROGRESS -> s.studio.stateInProgress
    CollectionRule.TrackState.StateKind.HAS_LYRICS_SYNCED -> s.studio.stateSyncedLyrics
    CollectionRule.TrackState.StateKind.HAS_ANY_LYRICS -> s.studio.stateAnyLyrics
    CollectionRule.TrackState.StateKind.NO_LYRICS -> s.studio.stateNoLyrics
    CollectionRule.TrackState.StateKind.IS_FAVORITE -> s.studio.stateIsFavorite
    CollectionRule.TrackState.StateKind.HAS_BOOKMARKS -> s.studio.stateHasBookmarks
    CollectionRule.TrackState.StateKind.MISSING_TAGS -> s.studio.stateMissingTags
    CollectionRule.TrackState.StateKind.UNORGANIZED -> s.studio.stateUnorganized
    CollectionRule.TrackState.StateKind.SINGLE_TRACK -> s.studio.stateSingleTrack
    CollectionRule.TrackState.StateKind.RECENT_30_DAYS -> s.studio.stateRecent30Days
}

@Composable
internal fun LiveMatchPreviewPane(
    matchedTracks: List<Track>,
    evalContext: RuleEvalContext,
    strings: AppStrings,
    modifier: Modifier = Modifier,
) {
    var previewSearch by remember { mutableStateOf("") }
    val shown = remember(matchedTracks, previewSearch) {
        val q = previewSearch.trim().lowercase()
        if (q.isEmpty()) matchedTracks
        else matchedTracks.filter { t ->
            t.title.lowercase().contains(q) ||
                (t.artist?.lowercase()?.contains(q) == true) ||
                (t.album?.lowercase()?.contains(q) == true) ||
                t.folder.lowercase().contains(q) ||
                t.filename.lowercase().contains(q)
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        if (matchedTracks.isNotEmpty()) {
            OutlinedTextField(
                value = previewSearch,
                onValueChange = { previewSearch = it },
                singleLine = true,
                placeholder = { Text(strings.studio.filterPreviewSearchHint) },
                leadingIcon = {
                    Icon(
                        painter = painterResource(R.drawable.ic_search),
                        contentDescription = strings.searchDesc,
                        modifier = Modifier.size(18.dp),
                    )
                },
                trailingIcon = if (previewSearch.isNotEmpty()) {
                    {
                        IconButton(onClick = { previewSearch = "" }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_close),
                                contentDescription = strings.clearSearchLabel,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                } else null,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
            )
        }

        if (shown.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = if (matchedTracks.isEmpty()) strings.studio.liveNoMatchesHint else strings.noSearchResults(previewSearch),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("live_preview_list"),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(shown, key = { it.id }) { track ->
                    PreviewTrackRow(track = track, evalContext = evalContext)
                }
            }
        }
    }
}

@Composable
private fun PreviewTrackRow(
    track: Track,
    evalContext: RuleEvalContext,
) {
    val fmt = remember(track.mimeType, track.filename) {
        when (CollectionRule.detectAudioFormat(track)) {
            CollectionRule.Format.AudioFormat.FLAC_LOSSLESS -> "FLAC"
            CollectionRule.Format.AudioFormat.MP3 -> "MP3"
            CollectionRule.Format.AudioFormat.AAC_M4A -> "AAC"
            CollectionRule.Format.AudioFormat.OGG_OPUS -> "OGG"
            CollectionRule.Format.AudioFormat.WAV -> "WAV"
            CollectionRule.Format.AudioFormat.OTHER -> null
        }
    }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val sub = buildString {
                    append(track.artist ?: "Unknown")
                    if (!track.album.isNullOrBlank()) {
                        append(" · ")
                        append(track.album)
                    }
                    if (track.year > 0) {
                        append(" (${track.year})")
                    }
                }
                Text(
                    text = sub,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (track.id in evalContext.syncedLyricsIds) {
                    Text("📜", style = MaterialTheme.typography.labelSmall)
                }
                if (track.id !in evalContext.playedIds) {
                    Text("🧌", style = MaterialTheme.typography.labelSmall)
                }
                if (fmt != null || track.bitrateKbps > 0) {
                    val spec = listOfNotNull(
                        fmt,
                        if (track.bitrateKbps > 0) "${track.bitrateKbps}k" else null,
                    ).joinToString("·")
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    ) {
                        Text(
                            text = spec,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
                Text(
                    text = formatCompactDur(track.durationMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

internal fun formatCompactDur(ms: Long): String {
    val totalSec = (ms / 1_000L).coerceAtLeast(0L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0L) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

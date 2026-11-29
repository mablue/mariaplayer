package ir.mariaplayer.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import ir.mariaplayer.R
import ir.mariaplayer.audio.AudioProfile
import ir.mariaplayer.data.CollectionRule
import ir.mariaplayer.data.Track
import ir.mariaplayer.i18n.AppStrings
import ir.mariaplayer.i18n.LocalStrings

private data class SmartPreset(
    val chipLabel: String,
    val defaultName: String,
    val combinator: String,
    val conditions: List<CollectionRule>,
)

@Composable
fun CollectionRuleEditor(
    title: String,
    initialLabel: String,
    initialRule: CollectionRule,
    initialExclude: Boolean,
    allTracks: List<Track>?,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onSave: (label: String, rule: CollectionRule, exclude: Boolean) -> Unit,
    onDelete: (() -> Unit)? = null,
    audioProfiles: Map<Long, AudioProfile> = emptyMap(),
    onRequestAnalyze: (() -> Unit)? = null,
) {
    val strings = LocalStrings.current
    val presets = remember(strings) {
        listOf(
            SmartPreset(
                strings.presetRun,
                strings.presetRun,
                "AND",
                listOf(CollectionRule.Tempo(minBpm = 128), CollectionRule.Energy(minEnergy = 55)),
            ),
            SmartPreset(
                strings.presetChill,
                strings.presetChill,
                "AND",
                listOf(CollectionRule.Tempo(maxBpm = 94), CollectionRule.Energy(maxEnergy = 52)),
            ),
            SmartPreset(
                strings.presetEnergy,
                strings.presetEnergy,
                "AND",
                listOf(CollectionRule.Energy(minEnergy = 68)),
            ),
            SmartPreset(
                strings.presetWarm,
                strings.presetWarm,
                "AND",
                listOf(CollectionRule.Brightness(maxBrightness = 42)),
            ),
            SmartPreset(
                strings.presetBright,
                strings.presetBright,
                "AND",
                listOf(CollectionRule.Brightness(minBrightness = 58), CollectionRule.Energy(minEnergy = 48)),
            ),
        )
    }

    var label by remember { mutableStateOf(initialLabel) }
    var exclude by remember { mutableStateOf(initialExclude) }
    var combinator by remember {
        mutableStateOf(if (initialRule is CollectionRule.Or) "OR" else "AND")
    }
    var conditions by remember {
        mutableStateOf(
            when (initialRule) {
                is CollectionRule.And -> initialRule.rules
                is CollectionRule.Or -> initialRule.rules
                is CollectionRule.All -> emptyList()
                else -> listOf(initialRule)
            }
        )
    }

    val currentRule: CollectionRule = when {
        conditions.isEmpty() -> CollectionRule.Manual(emptyList())
        conditions.size == 1 -> conditions[0]
        combinator == "AND" -> CollectionRule.And(conditions)
        else -> CollectionRule.Or(conditions)
    }

    val previewCount = remember(currentRule, allTracks, audioProfiles) {
        allTracks?.count { currentRule.matches(it, audioProfiles[it.id]) } ?: 0
    }

    val usesAcousticRule = remember(conditions) {
        conditions.any {
            it is CollectionRule.Tempo ||
                it is CollectionRule.Energy ||
                it is CollectionRule.Brightness
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    strings.presetsHeading,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.secondary,
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    presets.forEach { preset ->
                        SuggestionChip(
                            onClick = {
                                if (label.isBlank()) label = preset.defaultName
                                combinator = preset.combinator
                                conditions = preset.conditions
                            },
                            label = { Text(preset.chipLabel) },
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))

                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    singleLine = true,
                    label = { Text(strings.listNameLabel) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = exclude, onCheckedChange = { exclude = it })
                    Text(strings.excludeOthersLabel, style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(10.dp))

                if (conditions.size > 1) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(strings.matchLogicLabel, style = MaterialTheme.typography.labelMedium)
                        FilterChip(
                            selected = combinator == "AND",
                            onClick = { combinator = "AND" },
                            label = { Text(strings.logicAnd) },
                        )
                        Spacer(Modifier.width(6.dp))
                        FilterChip(
                            selected = combinator == "OR",
                            onClick = { combinator = "OR" },
                            label = { Text(strings.logicOr) },
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                }

                conditions.forEachIndexed { idx, cond ->
                    ConditionRow(
                        rule = cond,
                        strings = strings,
                        onChange = { newRule ->
                            conditions = conditions.toMutableList().also { it[idx] = newRule }
                        },
                        onRemove = {
                            conditions = conditions.toMutableList().also { it.removeAt(idx) }
                        },
                    )
                    Spacer(Modifier.height(8.dp))
                }

                AddConditionButton(strings) { newCond -> conditions = conditions + newCond }

                if (usesAcousticRule && audioProfiles.isEmpty() && onRequestAnalyze != null) {
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                strings.notAnalyzedHint,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = onRequestAnalyze) {
                                Text(strings.analyzeNowBtn)
                            }
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                val analyzedCount = audioProfiles.size
                val totalCount = allTracks?.size ?: 0
                Text(
                    strings.previewMatchCount(previewCount) +
                        if (usesAcousticRule) strings.analyzedSuffix(analyzedCount, totalCount) else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Medium,
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = label.isNotBlank(),
                onClick = { onSave(label.trim(), currentRule, exclude) },
            ) { Text(confirmLabel) }
        },
        dismissButton = {
            Row {
                if (onDelete != null) {
                    TextButton(onClick = onDelete) {
                        Text(strings.deleteLabel, color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) { Text(strings.cancelLabel) }
            }
        },
    )
}

@Composable
private fun ConditionRow(
    rule: CollectionRule,
    strings: AppStrings,
    onChange: (CollectionRule) -> Unit,
    onRemove: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
            .padding(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val typeLabel = when (rule) {
                is CollectionRule.Tempo -> strings.condTempo
                is CollectionRule.Energy -> strings.condEnergy
                is CollectionRule.Brightness -> strings.condBrightness
                is CollectionRule.Duration -> strings.condDuration
                is CollectionRule.Pattern -> strings.condRegex
                is CollectionRule.Manual -> strings.condManual
                else -> "Rule"
            }
            Text(
                typeLabel,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onRemove, modifier = Modifier.size(28.dp)) {
                Icon(
                    painter = painterResource(R.drawable.ic_close),
                    contentDescription = strings.deleteLabel,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        when (rule) {
            is CollectionRule.Tempo -> TempoFields(rule, strings, onChange)
            is CollectionRule.Energy -> IntRangeFields(
                minVal = rule.minEnergy,
                maxVal = rule.maxEnergy,
                minLabel = strings.minEnergyLabel,
                maxLabel = strings.maxEnergyLabel,
                onChanged = { mn, mx -> onChange(CollectionRule.Energy(mn, mx)) },
            )
            is CollectionRule.Brightness -> IntRangeFields(
                minVal = rule.minBrightness,
                maxVal = rule.maxBrightness,
                minLabel = strings.minBrightnessLabel,
                maxLabel = strings.maxBrightnessLabel,
                onChanged = { mn, mx -> onChange(CollectionRule.Brightness(mn, mx)) },
            )
            is CollectionRule.Duration -> DurationFields(rule, strings, onChange)
            is CollectionRule.Pattern -> PatternFields(rule, strings, onChange)
            is CollectionRule.Manual -> Text(
                strings.condManualHint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            else -> {}
        }
    }
}

@Composable
private fun TempoFields(
    rule: CollectionRule.Tempo,
    strings: AppStrings,
    onChange: (CollectionRule) -> Unit,
) {
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOf(
                Triple(strings.tempoSlow, null, 88),
                Triple(strings.tempoMid, 88, 116),
                Triple(strings.tempoUpbeat, 116, 138),
                Triple(strings.tempoFast, 138, null),
            ).forEach { (text, mn, mx) ->
                FilterChip(
                    selected = rule.minBpm == mn && rule.maxBpm == mx,
                    onClick = { onChange(CollectionRule.Tempo(mn, mx)) },
                    label = { Text(text) },
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        IntRangeFields(
            minVal = rule.minBpm,
            maxVal = rule.maxBpm,
            minLabel = strings.minBpmLabel,
            maxLabel = strings.maxBpmLabel,
            onChanged = { mn, mx -> onChange(CollectionRule.Tempo(mn, mx)) },
        )
    }
}

@Composable
private fun IntRangeFields(
    minVal: Int?,
    maxVal: Int?,
    minLabel: String,
    maxLabel: String,
    onChanged: (Int?, Int?) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = minVal?.toString() ?: "",
            onValueChange = { v -> onChanged(v.filter { it.isDigit() }.toIntOrNull(), maxVal) },
            singleLine = true,
            label = { Text(minLabel) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        OutlinedTextField(
            value = maxVal?.toString() ?: "",
            onValueChange = { v -> onChanged(minVal, v.filter { it.isDigit() }.toIntOrNull()) },
            singleLine = true,
            label = { Text(maxLabel) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun DurationFields(
    rule: CollectionRule.Duration,
    strings: AppStrings,
    onChange: (CollectionRule) -> Unit,
) {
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

@Composable
private fun PatternFields(
    rule: CollectionRule.Pattern,
    strings: AppStrings,
    onChange: (CollectionRule) -> Unit,
) {
    var fieldsExpanded by remember { mutableStateOf(false) }

    Column {
        OutlinedTextField(
            value = rule.pattern,
            onValueChange = { onChange(rule.copy(pattern = it)) },
            singleLine = true,
            label = { Text(strings.regexPatternLabel) },
            placeholder = { Text(strings.regexPlaceholder) },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(6.dp))
        Box {
            TextButton(onClick = { fieldsExpanded = true }) {
                val summary = if (rule.fields.isEmpty()) strings.noneLabel
                else rule.fields.joinToString(", ") { it.name }
                Text(strings.fieldsPrefix + summary)
            }
            DropdownMenu(
                expanded = fieldsExpanded,
                onDismissRequest = { fieldsExpanded = false },
            ) {
                CollectionRule.Pattern.Field.entries.forEach { field ->
                    DropdownMenuItem(
                        text = {
                            Text((if (field in rule.fields) "✓ " else "    ") + field.name)
                        },
                        onClick = {
                            val newFields = if (field in rule.fields)
                                rule.fields - field
                            else rule.fields + field
                            onChange(rule.copy(fields = newFields))
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun AddConditionButton(strings: AppStrings, onAdd: (CollectionRule) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { expanded = true }) {
            Text(strings.addConditionBtn)
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            DropdownMenuItem(
                text = { Text(strings.condTempo) },
                onClick = { onAdd(CollectionRule.Tempo(minBpm = 110, maxBpm = 140)); expanded = false },
            )
            DropdownMenuItem(
                text = { Text(strings.condEnergy) },
                onClick = { onAdd(CollectionRule.Energy(minEnergy = 60)); expanded = false },
            )
            DropdownMenuItem(
                text = { Text(strings.condBrightness) },
                onClick = { onAdd(CollectionRule.Brightness(maxBrightness = 45)); expanded = false },
            )
            DropdownMenuItem(
                text = { Text(strings.condDuration) },
                onClick = { onAdd(CollectionRule.Duration()); expanded = false },
            )
            DropdownMenuItem(
                text = { Text(strings.condRegex) },
                onClick = { onAdd(CollectionRule.Pattern("")); expanded = false },
            )
        }
    }
}

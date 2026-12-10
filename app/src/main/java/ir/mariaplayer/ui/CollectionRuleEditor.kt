package ir.mariaplayer.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import ir.mariaplayer.R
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

@OptIn(ExperimentalLayoutApi::class)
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
    pinnedCount: Int = 0,
    excludedCount: Int = 0,
    onResetOverrides: (() -> Unit)? = null,
) {
    val strings = LocalStrings.current
    val presets = remember(strings) {
        listOf(
            SmartPreset(
                strings.presetShort,
                strings.presetShort,
                "OR",
                listOf(CollectionRule.Duration(maxMs = 3 * 60_000L)),
            ),
            SmartPreset(
                strings.presetPodcast,
                strings.presetPodcast,
                "OR",
                listOf(CollectionRule.Duration(minMs = 15 * 60_000L)),
            ),
            SmartPreset(
                strings.presetRemix,
                strings.presetRemix,
                "OR",
                listOf(CollectionRule.Pattern("remix|live|acoustic")),
            ),
        )
    }

    var label by remember { mutableStateOf(initialLabel) }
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

    val currentRule: CollectionRule = when {
        conditions.isEmpty() -> CollectionRule.Manual(emptyList())
        conditions.size == 1 -> conditions[0]
        combinator == "AND" -> CollectionRule.And(conditions)
        else -> CollectionRule.Or(conditions)
    }

    val previewCount = remember(currentRule, allTracks) {
        allTracks?.count { currentRule.matches(it) } ?: 0
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
        },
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
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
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
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { exclude = !exclude }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = exclude, onCheckedChange = { exclude = it })
                    Text(strings.excludeOthersLabel, style = MaterialTheme.typography.bodySmall)
                }

                if ((pinnedCount > 0 || excludedCount > 0) && onResetOverrides != null) {
                    Spacer(Modifier.height(6.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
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

                Spacer(Modifier.height(10.dp))

                if (conditions.size > 1) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            strings.matchLogicLabel,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.align(Alignment.CenterVertically),
                        )
                        FilterChip(
                            selected = combinator == "AND",
                            onClick = { combinator = "AND" },
                            label = { Text(strings.logicAnd) },
                        )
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
                if (conditions.isEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        strings.condManualHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Spacer(Modifier.height(12.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        strings.previewMatchCount(previewCount),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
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
        Spacer(Modifier.height(6.dp))
        when (rule) {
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
        FilledTonalButton(
            onClick = { expanded = true },
            shape = MaterialTheme.shapes.medium,
        ) {
            Text(strings.addConditionBtn)
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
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

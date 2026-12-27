package ir.mariaplayer.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ir.mariaplayer.data.CollectionRule
import ir.mariaplayer.data.CollectionRule.Format.AudioFormat
import ir.mariaplayer.data.CollectionRule.Script.TextScript
import ir.mariaplayer.data.CollectionRule.TrackState.StateKind
import ir.mariaplayer.i18n.AppStrings

internal data class SmartPreset(
    val id: String,
    val emoji: String,
    val title: String,
    val description: String,
    val rule: CollectionRule,
)

@Composable
internal fun PresetTemplateCard(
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

internal fun unpackTopRule(rule: CollectionRule): Pair<String, List<CollectionRule>> = when (rule) {
    is CollectionRule.And -> "AND" to rule.rules.filterNot { it is CollectionRule.Manual && it.trackIds.isEmpty() }
    is CollectionRule.Or -> "OR" to rule.rules.filterNot { it is CollectionRule.Manual && it.trackIds.isEmpty() }
    is CollectionRule.All -> "OR" to emptyList()
    is CollectionRule.Manual -> "OR" to if (rule.trackIds.isEmpty()) emptyList() else listOf(rule)
    else -> "OR" to listOf(rule)
}

internal fun containsInvalidRegex(rule: CollectionRule): Boolean = when (rule) {
    is CollectionRule.Pattern -> CollectionRule.compileRegex(rule.pattern).isFailure
    is CollectionRule.Genre -> rule.pattern.isNotBlank() && CollectionRule.compileRegex(rule.pattern).isFailure
    is CollectionRule.Not -> containsInvalidRegex(rule.rule)
    is CollectionRule.And -> rule.rules.any { containsInvalidRegex(it) }
    is CollectionRule.Or -> rule.rules.any { containsInvalidRegex(it) }
    else -> false
}

internal fun buildSmartPresets(strings: AppStrings): List<SmartPreset> {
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

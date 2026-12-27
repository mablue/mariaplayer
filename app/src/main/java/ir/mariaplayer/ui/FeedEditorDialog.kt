package ir.mariaplayer.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ir.mariaplayer.R
import ir.mariaplayer.feeds.FeedFetchResult
import ir.mariaplayer.feeds.FeedFetcherRegistry
import ir.mariaplayer.feeds.FeedSourceType
import ir.mariaplayer.feeds.FeedSubscription
import ir.mariaplayer.feeds.FeedSyncPolicy
import ir.mariaplayer.i18n.LocalStrings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class OnlineFeedDraft(
    val existingCollectionId: String? = null,
    val existingFeedId: String? = null,
    val label: String = "",
    val sourceType: FeedSourceType = FeedSourceType.PODCAST_RSS,
    val urls: List<String> = emptyList(),
    val autoSyncHours: Int = 0,
    val preloadedResult: FeedFetchResult? = null,
    val canSave: Boolean = false,
)

@Composable
fun FeedEditorDialog(
    initialCollectionId: String? = null,
    initialSubscription: FeedSubscription? = null,
    prefillUrl: String? = null,
    globalSyncHours: Int = 12,
    onDismiss: () -> Unit,
    onSave: (
        existingCollectionId: String?,
        existingFeedId: String?,
        label: String,
        sourceType: FeedSourceType,
        urls: List<String>,
        autoSyncHours: Int,
        preloadedResult: FeedFetchResult?,
    ) -> Unit,
    onDelete: (() -> Unit)? = null,
) {
    BackHandler(onBack = onDismiss)

    val s = LocalStrings.current
    val isEdit = initialSubscription != null
    var draft by remember(initialSubscription, prefillUrl) { mutableStateOf(OnlineFeedDraft()) }

    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier
            .fillMaxSize()
            .testTag("feed_editor_dialog"),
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
                        .testTag("feed_editor_close_btn"),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = s.cancelLabel,
                    )
                }
                Text(
                    text = if (isEdit) s.feeds.editorEditTitle else s.feeds.editorCreateTitle,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (onDelete != null) {
                    TextButton(onClick = onDelete) {
                        Text(s.deleteLabel, color = MaterialTheme.colorScheme.error)
                    }
                }
                Button(
                    enabled = draft.canSave,
                    onClick = {
                        onSave(
                            draft.existingCollectionId,
                            draft.existingFeedId,
                            draft.label.trim(),
                            draft.sourceType,
                            draft.urls,
                            draft.autoSyncHours,
                            draft.preloadedResult,
                        )
                    },
                    modifier = Modifier.testTag("feed_editor_save_btn"),
                ) {
                    Text(if (isEdit) s.saveLabel else s.createLabel)
                }
            }

            HorizontalDivider()

            OnlineFeedFormContent(
                initialCollectionId = initialCollectionId,
                initialSubscription = initialSubscription,
                prefillUrl = prefillUrl,
                globalSyncHours = globalSyncHours,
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
fun OnlineFeedFormContent(
    initialCollectionId: String? = null,
    initialSubscription: FeedSubscription? = null,
    prefillUrl: String? = null,
    globalSyncHours: Int = 12,
    onDraftChange: (OnlineFeedDraft) -> Unit,
    modifier: Modifier = Modifier,
) {
    val s = LocalStrings.current
    val scope = rememberCoroutineScope()

    val initialUrlText = initialSubscription?.urls?.joinToString("\n").orEmpty().ifBlank { prefillUrl.orEmpty() }
    val detectedInitialType = initialSubscription?.sourceType
        ?: prefillUrl?.takeIf { it.isNotBlank() }?.let { FeedFetcherRegistry.detectSourceType(it) }
        ?: FeedSourceType.PODCAST_RSS

    var label by remember(initialSubscription, prefillUrl) {
        mutableStateOf(
            initialSubscription?.label ?: when (detectedInitialType) {
                FeedSourceType.TELEGRAM_CHANNEL -> "🏛️ "
                FeedSourceType.GITHUB_MEDIA -> "🎼 "
                FeedSourceType.SOUNDCLOUD -> "☁️ "
                FeedSourceType.WEB_AUDIO -> "🎧 "
                FeedSourceType.PODCAST_RSS -> "🎙️ "
            }
        )
    }
    var sourceType by remember(initialSubscription, prefillUrl) { mutableStateOf(detectedInitialType) }
    var sourceManuallyPicked by remember(initialSubscription) { mutableStateOf(initialSubscription != null) }
    var urlsText by remember(initialSubscription, prefillUrl) { mutableStateOf(initialUrlText) }
    var autoSyncHours by remember(initialSubscription) { mutableIntStateOf(initialSubscription?.autoSyncHours ?: 0) }

    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<FeedFetchResult?>(null) }

    val normalizedPreviewUrls = remember(urlsText, sourceType) {
        FeedFetcherRegistry.normalizeInputUrls(urlsText, sourceType)
    }
    val canSave = label.isNotBlank() && normalizedPreviewUrls.isNotEmpty() && !testing

    LaunchedEffect(label, sourceType, normalizedPreviewUrls, autoSyncHours, testResult, canSave) {
        onDraftChange(
            OnlineFeedDraft(
                existingCollectionId = initialCollectionId,
                existingFeedId = initialSubscription?.id,
                label = label,
                sourceType = sourceType,
                urls = normalizedPreviewUrls,
                autoSyncHours = autoSyncHours,
                preloadedResult = testResult?.takeIf { it.episodes.isNotEmpty() },
                canSave = canSave,
            )
        )
    }

    val quickEmojis = remember { listOf("🎙️", "🐧", "🏛️", "☁️", "🎧", "🎼", "📻", "📡", "🐙", "🌐") }

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            quickEmojis.forEach { em ->
                SuggestionChip(
                    onClick = {
                        val stripped = label.trimStart()
                        val firstChar = quickEmojis.firstOrNull { stripped.startsWith(it) }
                        label = if (firstChar != null) {
                            "$em " + stripped.removePrefix(firstChar).trimStart()
                        } else {
                            "$em $stripped".trimEnd()
                        }
                    },
                    label = { Text(em) },
                )
            }
        }

        OutlinedTextField(
            value = label,
            onValueChange = { label = it },
            singleLine = true,
            label = { Text(s.feeds.tabLabelInput) },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("feed_editor_label_input"),
        )

        Text(
            text = s.feeds.sourceTypeHeading,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            FeedSourceType.entries.forEach { type ->
                FilterChip(
                    selected = sourceType == type,
                    onClick = {
                        sourceType = type
                        sourceManuallyPicked = true
                    },
                    label = { Text(s.feeds.sourceShortLabel(type)) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    ),
                    modifier = Modifier.testTag("feed_source_type_${type.wireId}"),
                )
            }
        }

        OutlinedTextField(
            value = urlsText,
            onValueChange = { next ->
                urlsText = next
                testResult = null
                if (!sourceManuallyPicked) {
                    val firstLine = next.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
                    if (firstLine.isNotBlank()) {
                        sourceType = FeedFetcherRegistry.detectSourceType(firstLine)
                    }
                }
            },
            minLines = 2,
            maxLines = 5,
            label = { Text(s.feeds.urlsLabel) },
            placeholder = { Text(s.feeds.urlsHint) },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("feed_editor_urls_input"),
        )

        Text(
            text = s.feeds.syncOverrideHeading,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val globalText = s.feeds.intervalLabel(globalSyncHours)
            FilterChip(
                selected = autoSyncHours == 0,
                onClick = { autoSyncHours = 0 },
                label = { Text(s.feeds.inheritGlobalSync(globalText)) },
            )
            FeedSyncPolicy.INTERVAL_OPTIONS_HOURS.forEach { hrs ->
                FilterChip(
                    selected = autoSyncHours == hrs,
                    onClick = { autoSyncHours = hrs },
                    label = { Text(s.feeds.intervalLabel(hrs)) },
                )
            }
        }
        Text(
            text = s.feeds.syncPolicyNote,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        FilledTonalButton(
            enabled = normalizedPreviewUrls.isNotEmpty() && !testing,
            onClick = {
                testing = true
                testResult = null
                val probeSub = FeedSubscription(
                    id = initialSubscription?.id ?: "probe_${System.currentTimeMillis()}",
                    label = label.trim().ifBlank { "Feed" },
                    sourceType = sourceType,
                    urls = normalizedPreviewUrls,
                )
                scope.launch {
                    val res = withContext(Dispatchers.IO) {
                        FeedFetcherRegistry.fetchSubscription(probeSub)
                    }
                    testResult = res
                    val curClean = label.trim()
                    val hasTextBeyondEmoji = curClean.any { it.isLetterOrDigit() }
                    if (!hasTextBeyondEmoji && !res.title.isNullOrBlank()) {
                        val prefix = curClean.ifEmpty { "🎙️" }
                        label = "$prefix ${res.title.take(26)}"
                    }
                    testing = false
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("feed_editor_test_btn"),
        ) {
            Text(if (testing) s.feeds.testingConnection else s.feeds.testConnectionBtn)
        }

        if (testing) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }

        testResult?.let { res ->
            val ok = res.episodes.isNotEmpty()
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (ok) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                } else {
                    MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f)
                },
                border = BorderStroke(
                    1.dp,
                    if (ok) MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                    else MaterialTheme.colorScheme.error.copy(alpha = 0.4f),
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = if (ok) {
                            s.feeds.testSuccessCount(res.episodes.size)
                        } else {
                            s.feeds.testFailedMsg(res.error ?: "No playable audio found")
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (ok) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onErrorContainer
                        },
                    )
                    if (res.episodes.isNotEmpty()) {
                        Text(
                            text = s.feeds.previewEpisodesLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        res.episodes.take(8).forEach { ep ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "• ${ep.title}",
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                if (ep.durationMs > 0L) {
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = formatDuration(ep.durationMs),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

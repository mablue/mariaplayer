package ir.mariaplayer.ui

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ir.mariaplayer.R
import ir.mariaplayer.data.Collection
import ir.mariaplayer.data.CollectionRepository
import ir.mariaplayer.data.CollectionRule
import ir.mariaplayer.data.Track
import ir.mariaplayer.i18n.LocalStrings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddToPlaylistSheet(
    tracks: List<Track>,
    workScope: CoroutineScope? = null,
    allTracks: List<Track>? = null,
    trashedIds: Set<Long> = emptySet(),
    sourceCollectionId: String? = null,
    onDismiss: () -> Unit,
) {
    if (tracks.isEmpty()) { onDismiss(); return }
    val context = LocalContext.current
    val strings = LocalStrings.current
    val localScope = rememberCoroutineScope()
    val scope = workScope ?: localScope
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val effectiveSourceId = sourceCollectionId?.takeIf {
        it != CollectionRepository.ALL_ID &&
            it != CollectionRepository.TRASH_ID &&
            it != CollectionRepository.FAVORITES_ID
    }
    val collections by produceState<List<Collection>>(initialValue = emptyList()) {
        CollectionRepository.observe(context).collectLatest { value = it }
    }
    val targets = collections.filter {
        it.id != CollectionRepository.ALL_ID &&
            it.id != CollectionRepository.TRASH_ID &&
            it.id != CollectionRepository.FAVORITES_ID &&
            !it.isFeed &&
            it.id != effectiveSourceId
    }
    val pool = allTracks ?: tracks
    val excludedIds = remember(pool, collections, trashedIds) {
        CollectionRepository.computeExcludedIds(pool, collections, trashedIds)
    }

    var newNameDialog by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(Modifier.fillMaxWidth()) {
            Text(
                when {
                    effectiveSourceId != null -> if (tracks.size == 1) strings.moveToPlaylistTitle
                    else strings.moveTracksToPlaylistTitle(tracks.size)
                    tracks.size == 1 -> strings.addToPlaylistTitle
                    else -> strings.addTracksToPlaylistTitle(tracks.size)
                },
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
            if (tracks.size == 1) {
                Text(
                    tracks[0].title,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    softWrap = true,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
            }
            LazyColumn(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                items(targets, key = { it.id }) { c ->
                    val memberIds = remember(pool, c, trashedIds, excludedIds) {
                        val ownExcl = if (c.excludeFromOthers) {
                            val ownIds = CollectionRepository.resolveTracks(
                                pool, c, trashedIds, emptySet(), emptySet()
                            ).mapTo(HashSet()) { it.id }
                            excludedIds - ownIds
                        } else excludedIds
                        CollectionRepository.resolveTracks(
                            pool, c, trashedIds, emptySet(), ownExcl
                        ).mapTo(HashSet()) { it.id }
                    }
                    val dispName = c.displayLabel(strings)

                    ListItem(
                        headlineContent = {
                            Text(
                                dispName,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        },
                        supportingContent = {
                            val sub = when (val r = c.rule) {
                                is CollectionRule.Manual -> strings.tracksUnit(r.trackIds.size)
                                else -> strings.smartPlaylistTag
                            }
                            Text(sub)
                        },
                        modifier = Modifier.clickable {
                            scope.launch {
                                val ids = tracks.mapTo(HashSet()) { it.id }
                                if (effectiveSourceId != null) {
                                    CollectionRepository.moveTracks(context, effectiveSourceId, c.id, ids)
                                    val msg = if (tracks.size == 1) {
                                        strings.movedToPlaylistToast(dispName)
                                    } else {
                                        strings.movedCountToPlaylistToast(tracks.size, dispName)
                                    }
                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                } else {
                                    var added = 0
                                    var dup = 0
                                    for (t in tracks) {
                                        if (t.id !in memberIds &&
                                            CollectionRepository.addTrack(context, c.id, t.id)
                                        ) {
                                            added++
                                        } else {
                                            dup++
                                        }
                                    }
                                    val msg = when {
                                        added == 0 -> strings.alreadyInPlaylist(dispName)
                                        dup == 0 -> if (tracks.size == 1) strings.addedToPlaylist(dispName)
                                        else strings.addedCountToPlaylist(added, dispName)
                                        else -> strings.addedPartialToPlaylist(added, dup, dispName)
                                    }
                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                }
                            }
                            onDismiss()
                        },
                    )
                    HorizontalDivider()
                }
                item {
                    ListItem(
                        headlineContent = {
                            Text(
                                strings.newPlaylistItem,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold,
                            )
                        },
                        modifier = Modifier.clickable { newName = ""; newNameDialog = true },
                    )
                }
                item {
                    Column(
                        Modifier
                            .padding(top = 16.dp)
                            .navigationBarsPadding()
                    ) {}
                }
            }
        }
    }

    if (newNameDialog) {
        AlertDialog(
            onDismissRequest = { newNameDialog = false },
            title = { Text(strings.newPlaylistDialogTitle) },
            text = {
                OutlinedTextField(
                    value = newName, onValueChange = { newName = it },
                    singleLine = true, placeholder = { Text(strings.namePlaceholder) },
                )
            },
            confirmButton = {
                TextButton(
                    enabled = newName.isNotBlank(),
                    onClick = {
                        val name = newName.trim()
                        scope.launch {
                            val id = CollectionRepository.create(
                                context, name, CollectionRule.Manual(emptyList())
                            )
                            val ids = tracks.mapTo(HashSet()) { it.id }
                            if (effectiveSourceId != null) {
                                CollectionRepository.moveTracks(context, effectiveSourceId, id, ids)
                            } else {
                                for (t in tracks) CollectionRepository.addTrack(context, id, t.id)
                            }
                            Toast.makeText(
                                context,
                                if (tracks.size == 1) strings.createdPlaylistSingle(name)
                                else strings.createdPlaylistMulti(name, tracks.size),
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                        newNameDialog = false
                        onDismiss()
                    },
                ) { Text(strings.createLabel) }
            },
            dismissButton = {
                TextButton(onClick = { newNameDialog = false }) { Text(strings.cancelLabel) }
            },
        )
    }
}

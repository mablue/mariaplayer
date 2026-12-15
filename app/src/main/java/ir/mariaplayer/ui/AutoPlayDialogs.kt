package ir.mariaplayer.ui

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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ir.mariaplayer.R
import ir.mariaplayer.autoplay.ConnectAction
import ir.mariaplayer.autoplay.DeviceKind
import ir.mariaplayer.autoplay.DeviceRule
import ir.mariaplayer.autoplay.ScheduledAlarm
import ir.mariaplayer.data.Collection
import ir.mariaplayer.data.CollectionRepository
import ir.mariaplayer.data.Track
import ir.mariaplayer.i18n.AutoPlayStrings
import ir.mariaplayer.i18n.LocalStrings
import java.util.Calendar
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DeviceRuleEditorDialog(
    initialRule: DeviceRule,
    collections: List<Collection>,
    onDismiss: () -> Unit,
    onSave: (DeviceRule) -> Unit,
) {
    val s = LocalStrings.current
    val ap = s.autoPlay
    val playableCollections = remember(collections) {
        collections.filter { it.id != CollectionRepository.TRASH_ID }
    }

    var name by remember { mutableStateOf(initialRule.name) }
    var kind by remember { mutableStateOf(initialRule.kind) }
    var connectAction by remember { mutableStateOf(initialRule.connectAction) }
    var targetCollectionId by remember {
        mutableStateOf(
            initialRule.targetCollectionId.takeIf { id ->
                playableCollections.any { it.id == id }
            } ?: CollectionRepository.ALL_ID
        )
    }
    var delaySeconds by remember { mutableIntStateOf(initialRule.delaySeconds) }
    var autoVolEnabled by remember { mutableStateOf(initialRule.autoVolumePercent != null) }
    var autoVolPercent by remember { mutableIntStateOf(initialRule.autoVolumePercent ?: 80) }
    var restoreVol by remember { mutableStateOf(initialRule.restoreVolumeOnDisconnect) }
    var pauseOnDisconnect by remember { mutableStateOf(initialRule.pauseOnDisconnect) }
    var autoCarMode by remember {
        mutableStateOf(initialRule.autoLaunchCarMode || initialRule.kind == DeviceKind.CAR)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .widthIn(max = 560.dp)
                .heightIn(max = 680.dp),
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(
                    text = ap.deviceEditorTitle,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(12.dp))

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(ap.deviceNameLabel) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    if (!initialRule.address.isNullOrBlank()) {
                        Text(
                            text = "MAC / ID: ${initialRule.address}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    Text(
                        text = ap.deviceKindLabel,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        DeviceKind.entries.forEach { k ->
                            FilterChip(
                                selected = kind == k,
                                onClick = {
                                    kind = k
                                    if (k == DeviceKind.CAR) autoCarMode = true
                                },
                                label = { Text(deviceKindLabel(k, ap)) },
                            )
                        }
                    }

                    Text(
                        text = ap.connectActionLabel,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        ConnectAction.entries.forEach { act ->
                            FilterChip(
                                selected = connectAction == act,
                                onClick = { connectAction = act },
                                label = { Text(connectActionLabel(act, ap)) },
                            )
                        }
                    }

                    if (connectAction == ConnectAction.PLAY_COLLECTION ||
                        connectAction == ConnectAction.SHUFFLE_COLLECTION
                    ) {
                        Text(
                            text = ap.targetPlaylistLabel,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            playableCollections.forEach { coll ->
                                FilterChip(
                                    selected = targetCollectionId == coll.id,
                                    onClick = { targetCollectionId = coll.id },
                                    label = {
                                        Text(
                                            if (coll.id == CollectionRepository.ALL_ID) s.allTabLabel
                                            else coll.label
                                        )
                                    },
                                )
                            }
                        }
                    }

                    Text(
                        text = ap.delaySecondsLabel(delaySeconds),
                        style = MaterialTheme.typography.labelLarge,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0, 1, 2, 3, 5, 8).forEach { sec ->
                            FilterChip(
                                selected = delaySeconds == sec,
                                onClick = { delaySeconds = sec },
                                label = { Text("${sec}s") },
                            )
                        }
                    }

                    HorizontalDivider()

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = ap.autoVolumeToggle,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        Switch(checked = autoVolEnabled, onCheckedChange = { autoVolEnabled = it })
                    }
                    if (autoVolEnabled) {
                        Text(
                            text = ap.autoVolumePercent(autoVolPercent),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Slider(
                            value = autoVolPercent.toFloat(),
                            onValueChange = { autoVolPercent = it.roundToInt().coerceIn(10, 100) },
                            valueRange = 10f..100f,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = ap.restoreVolumeToggle,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                            )
                            Switch(checked = restoreVol, onCheckedChange = { restoreVol = it })
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = ap.pauseOnDisconnectToggle,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        Switch(checked = pauseOnDisconnect, onCheckedChange = { pauseOnDisconnect = it })
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = ap.autoCarModeToggle,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        Switch(checked = autoCarMode, onCheckedChange = { autoCarMode = it })
                    }
                }

                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = onDismiss) { Text(s.cancelLabel) }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = {
                            onSave(
                                initialRule.copy(
                                    name = name.trim().ifBlank { initialRule.name },
                                    kind = kind,
                                    enabled = true,
                                    connectAction = connectAction,
                                    targetCollectionId = targetCollectionId,
                                    delaySeconds = delaySeconds,
                                    autoVolumePercent = if (autoVolEnabled) autoVolPercent else null,
                                    restoreVolumeOnDisconnect = restoreVol,
                                    pauseOnDisconnect = pauseOnDisconnect,
                                    autoLaunchCarMode = autoCarMode,
                                )
                            )
                        },
                        modifier = Modifier.testTag("save_device_rule_button"),
                    ) {
                        Text(s.saveLabel)
                    }
                }
            }
        }
    }
}

private enum class AlarmSourceMode { RESUME, PLAYLIST, TRACK }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AlarmEditorDialog(
    initialAlarm: ScheduledAlarm,
    collections: List<Collection>,
    allTracks: List<Track>,
    onDismiss: () -> Unit,
    onSave: (ScheduledAlarm) -> Unit,
) {
    val s = LocalStrings.current
    val ap = s.autoPlay
    val playableCollections = remember(collections) {
        collections.filter { it.id != CollectionRepository.TRASH_ID }
    }

    var label by remember { mutableStateOf(initialAlarm.label) }
    var hour by remember { mutableIntStateOf(initialAlarm.hour.coerceIn(0, 23)) }
    var minute by remember { mutableIntStateOf(initialAlarm.minute.coerceIn(0, 59)) }
    var repeatDays by remember { mutableStateOf(initialAlarm.repeatDays) }
    var isWakeAlarm by remember { mutableStateOf(initialAlarm.isWakeAlarm) }
    var sourceMode by remember {
        mutableStateOf(
            when {
                initialAlarm.resumeLastPlayback -> AlarmSourceMode.RESUME
                initialAlarm.specificTrackId != null -> AlarmSourceMode.TRACK
                else -> AlarmSourceMode.PLAYLIST
            }
        )
    }
    var specificTrackId by remember { mutableStateOf(initialAlarm.specificTrackId) }
    var collectionId by remember {
        mutableStateOf(
            initialAlarm.collectionId.takeIf { id ->
                playableCollections.any { it.id == id }
            } ?: CollectionRepository.ALL_ID
        )
    }
    var shuffle by remember { mutableStateOf(initialAlarm.shuffle) }
    var fadeInSeconds by remember { mutableIntStateOf(initialAlarm.fadeInSeconds) }
    var volumePercent by remember { mutableIntStateOf(initialAlarm.volumePercent) }
    var vibrate by remember { mutableStateOf(initialAlarm.vibrate) }
    var snoozeMinutes by remember { mutableIntStateOf(initialAlarm.snoozeMinutes) }
    var autoStopMinutes by remember { mutableIntStateOf(initialAlarm.autoStopMinutes) }
    var showTrackPicker by remember { mutableStateOf(false) }

    val pickedTrack = remember(specificTrackId, allTracks) {
        specificTrackId?.let { id -> allTracks.firstOrNull { it.id == id } }
    }

    if (showTrackPicker) {
        TrackPickerDialog(
            tracks = allTracks,
            onPick = { track ->
                specificTrackId = track.id
                sourceMode = AlarmSourceMode.TRACK
                showTrackPicker = false
            },
            onDismiss = { showTrackPicker = false },
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .widthIn(max = 580.dp)
                .heightIn(max = 720.dp),
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(
                    text = ap.alarmEditorTitle,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(10.dp))

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // Time selector card with quick steppers and presets
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                TimeStepperColumn(
                                    label = ap.alarmHourLabel,
                                    value = hour,
                                    onIncrement = { hour = (hour + 1) % 24 },
                                    onDecrement = { hour = (hour + 23) % 24 },
                                    incTag = "alarm_hour_inc",
                                    decTag = "alarm_hour_dec",
                                )
                                Text(
                                    ":",
                                    fontSize = 36.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                TimeStepperColumn(
                                    label = ap.alarmMinLabel,
                                    value = minute,
                                    onIncrement = { minute = (minute + 5) % 60 },
                                    onDecrement = { minute = (minute + 55) % 60 },
                                    onIncrementFine = { minute = (minute + 1) % 60 },
                                    onDecrementFine = { minute = (minute + 59) % 60 },
                                    incTag = "alarm_min_inc",
                                    decTag = "alarm_min_dec",
                                )
                            }
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(
                                    6 to 30,
                                    7 to 0,
                                    7 to 30,
                                    8 to 0,
                                    22 to 30,
                                ).forEach { (h, m) ->
                                    FilterChip(
                                        selected = hour == h && minute == m,
                                        onClick = { hour = h; minute = m },
                                        label = {
                                            Text(String.format(Locale.getDefault(), "%02d:%02d", h, m))
                                        },
                                    )
                                }
                            }
                        }
                    }

                    OutlinedTextField(
                        value = label,
                        onValueChange = { label = it },
                        label = { Text(ap.alarmLabelHint) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Text(
                        text = ap.alarmRepeatLabel,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        val dayOrder = listOf(
                            Calendar.SATURDAY,
                            Calendar.SUNDAY,
                            Calendar.MONDAY,
                            Calendar.TUESDAY,
                            Calendar.WEDNESDAY,
                            Calendar.THURSDAY,
                            Calendar.FRIDAY,
                        )
                        dayOrder.forEach { dayConst ->
                            val idx = (dayConst - Calendar.SUNDAY).coerceIn(0, 6)
                            val selected = dayConst in repeatDays
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHighest
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(42.dp)
                                    .clickable {
                                        repeatDays = if (selected) {
                                            repeatDays - dayConst
                                        } else {
                                            repeatDays + dayConst
                                        }
                                    },
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = ap.weekdayNames.getOrElse(idx) { "" },
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.onPrimary
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                        style = MaterialTheme.typography.labelMedium,
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = ap.wakeAlarmSwitch,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = ap.wakeAlarmDesc,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = isWakeAlarm, onCheckedChange = { isWakeAlarm = it })
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        FilterChip(
                            selected = sourceMode == AlarmSourceMode.RESUME,
                            onClick = { sourceMode = AlarmSourceMode.RESUME },
                            label = { Text(ap.sourceModeResume) },
                            modifier = Modifier.testTag("alarm_source_resume"),
                        )
                        FilterChip(
                            selected = sourceMode == AlarmSourceMode.PLAYLIST,
                            onClick = { sourceMode = AlarmSourceMode.PLAYLIST },
                            label = { Text(ap.sourceModePlaylist) },
                            modifier = Modifier.testTag("alarm_source_playlist"),
                        )
                        FilterChip(
                            selected = sourceMode == AlarmSourceMode.TRACK,
                            onClick = {
                                sourceMode = AlarmSourceMode.TRACK
                                if (pickedTrack == null && allTracks.isNotEmpty()) {
                                    showTrackPicker = true
                                }
                            },
                            label = { Text(ap.sourceModeTrack) },
                            modifier = Modifier.testTag("alarm_source_track"),
                        )
                    }

                    when (sourceMode) {
                        AlarmSourceMode.RESUME -> {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = ap.sourceModeResumeHint,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(12.dp),
                                )
                            }
                        }
                        AlarmSourceMode.TRACK -> {
                            OutlinedButton(
                                onClick = { showTrackPicker = true },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = pickedTrack?.title ?: ap.selectTrackBtn,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        AlarmSourceMode.PLAYLIST -> {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                playableCollections.forEach { coll ->
                                    FilterChip(
                                        selected = collectionId == coll.id,
                                        onClick = { collectionId = coll.id },
                                        label = {
                                            Text(
                                                if (coll.id == CollectionRepository.ALL_ID) s.allTabLabel
                                                else coll.label
                                            )
                                        },
                                    )
                                }
                            }
                        }
                    }

                    if (sourceMode != AlarmSourceMode.RESUME) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(ap.shuffleSwitch, modifier = Modifier.weight(1f))
                            Switch(checked = shuffle, onCheckedChange = { shuffle = it })
                        }
                    }

                    Text(ap.volumeLabel(volumePercent), style = MaterialTheme.typography.labelLarge)
                    Slider(
                        value = volumePercent.toFloat(),
                        onValueChange = { volumePercent = it.roundToInt().coerceIn(10, 100) },
                        valueRange = 10f..100f,
                    )

                    Text(ap.fadeInLabel(fadeInSeconds), style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0, 10, 20, 30, 60).forEach { sec ->
                            FilterChip(
                                selected = fadeInSeconds == sec,
                                onClick = { fadeInSeconds = sec },
                                label = { Text("${sec}s") },
                            )
                        }
                    }

                    if (isWakeAlarm) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(ap.vibrateSwitch, modifier = Modifier.weight(1f))
                            Switch(checked = vibrate, onCheckedChange = { vibrate = it })
                        }
                        Text(ap.snoozeLabel, style = MaterialTheme.typography.labelLarge)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(5, 10, 15).forEach { m ->
                                FilterChip(
                                    selected = snoozeMinutes == m,
                                    onClick = { snoozeMinutes = m },
                                    label = { Text("${m}m") },
                                )
                            }
                        }
                    }

                    Text(ap.autoStopLabel, style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0, 15, 30, 60).forEach { m ->
                            FilterChip(
                                selected = autoStopMinutes == m,
                                onClick = { autoStopMinutes = m },
                                label = { Text(if (m == 0) ap.autoStopOff else "${m}m") },
                            )
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = onDismiss) { Text(s.cancelLabel) }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = {
                            onSave(
                                initialAlarm.copy(
                                    label = label.trim(),
                                    enabled = true,
                                    hour = hour,
                                    minute = minute,
                                    repeatDays = repeatDays,
                                    isWakeAlarm = isWakeAlarm,
                                    collectionId = collectionId,
                                    specificTrackId = if (sourceMode == AlarmSourceMode.TRACK) specificTrackId else null,
                                    resumeLastPlayback = sourceMode == AlarmSourceMode.RESUME,
                                    shuffle = if (sourceMode == AlarmSourceMode.RESUME) false else shuffle,
                                    fadeInSeconds = fadeInSeconds,
                                    volumePercent = volumePercent,
                                    vibrate = vibrate,
                                    snoozeMinutes = snoozeMinutes,
                                    autoStopMinutes = autoStopMinutes,
                                )
                            )
                        },
                        modifier = Modifier.testTag("save_alarm_button"),
                    ) {
                        Text(s.saveLabel)
                    }
                }
            }
        }
    }
}

@Composable
private fun TimeStepperColumn(
    label: String,
    value: Int,
    onIncrement: () -> Unit,
    onDecrement: () -> Unit,
    onIncrementFine: (() -> Unit)? = null,
    onDecrementFine: (() -> Unit)? = null,
    incTag: String,
    decTag: String,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onIncrement, modifier = Modifier.testTag(incTag)) {
                Icon(painterResource(R.drawable.ic_arrow_up), contentDescription = "+")
            }
            if (onIncrementFine != null) {
                TextButton(onClick = onIncrementFine) { Text("+1") }
            }
        }
        Text(
            text = String.format(Locale.getDefault(), "%02d", value),
            fontSize = 36.sp,
            fontWeight = FontWeight.Bold,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onDecrement, modifier = Modifier.testTag(decTag)) {
                Icon(painterResource(R.drawable.ic_arrow_down), contentDescription = "-")
            }
            if (onDecrementFine != null) {
                TextButton(onClick = onDecrementFine) { Text("-1") }
            }
        }
    }
}

@Composable
private fun TrackPickerDialog(
    tracks: List<Track>,
    onPick: (Track) -> Unit,
    onDismiss: () -> Unit,
) {
    val s = LocalStrings.current
    var q by remember { mutableStateOf("") }
    val filtered = remember(tracks, q) {
        val trim = q.trim().lowercase()
        if (trim.isEmpty()) tracks
        else tracks.filter {
            it.title.lowercase().contains(trim) ||
                it.artist?.lowercase()?.contains(trim) == true
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(s.autoPlay.selectTrackBtn) },
        text = {
            Column(modifier = Modifier.heightIn(max = 420.dp)) {
                OutlinedTextField(
                    value = q,
                    onValueChange = { q = it },
                    placeholder = { Text(s.searchHint) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                LazyColumn(modifier = Modifier.weight(1f, fill = false)) {
                    items(filtered.take(120), key = { it.id }) { t ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onPick(t) }
                                .padding(vertical = 10.dp, horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (!t.artist.isNullOrBlank()) {
                                    Text(
                                        t.artist,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                        HorizontalDivider()
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(s.cancelLabel) } },
    )
}

fun deviceKindLabel(kind: DeviceKind, ap: AutoPlayStrings): String = when (kind) {
    DeviceKind.CAR -> ap.deviceKindCar
    DeviceKind.HEADPHONES -> ap.deviceKindHeadphones
    DeviceKind.SPEAKER -> ap.deviceKindSpeaker
    DeviceKind.WIRED_USB -> ap.deviceKindWired
    DeviceKind.OTHER -> ap.deviceKindOther
}

fun connectActionLabel(action: ConnectAction, ap: AutoPlayStrings): String = when (action) {
    ConnectAction.RESUME_LAST -> ap.actionResumeLast
    ConnectAction.PLAY_COLLECTION -> ap.actionPlayCollection
    ConnectAction.SHUFFLE_COLLECTION -> ap.actionShuffleCollection
    ConnectAction.DO_NOTHING -> ap.actionDoNothing
}

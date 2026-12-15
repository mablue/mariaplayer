package ir.mariaplayer.ui

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SecondaryScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ir.mariaplayer.R
import ir.mariaplayer.autoplay.AlarmScheduler
import ir.mariaplayer.autoplay.AudioDeviceHelper
import ir.mariaplayer.autoplay.AutoPlayConfig
import ir.mariaplayer.autoplay.AutoPlayGlobalSettings
import ir.mariaplayer.autoplay.AutoPlayLogEntry
import ir.mariaplayer.autoplay.ConnectAction
import ir.mariaplayer.autoplay.ConnectedAudioDevice
import ir.mariaplayer.autoplay.DeviceKind
import ir.mariaplayer.autoplay.DeviceRule
import ir.mariaplayer.autoplay.ScheduledAlarm
import ir.mariaplayer.autoplay.SensorTriggerRule
import ir.mariaplayer.autoplay.TriggerType
import ir.mariaplayer.autoplay.computeNextAlarmMillis
import ir.mariaplayer.autoplay.matchDeviceRule
import ir.mariaplayer.data.Collection
import ir.mariaplayer.data.CollectionRepository
import ir.mariaplayer.data.Track
import ir.mariaplayer.i18n.AutoPlayStrings
import ir.mariaplayer.i18n.LocalStrings
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AutoPlayHubScreen(
    config: AutoPlayConfig,
    detectedDevices: List<ConnectedAudioDevice>,
    collections: List<Collection>,
    allTracks: List<Track>,
    hasBtConnectPermission: Boolean,
    canScheduleExactAlarms: Boolean,
    onRequestBtPermission: () -> Unit,
    onOpenExactAlarmSettings: () -> Unit,
    onSetMasterEnabled: (Boolean) -> Unit,
    onSaveDeviceRule: (DeviceRule) -> Unit,
    onDeleteDeviceRule: (String) -> Unit,
    onToggleDeviceRule: (DeviceRule, Boolean) -> Unit,
    onSaveAlarm: (ScheduledAlarm) -> Unit,
    onDeleteAlarm: (String) -> Unit,
    onToggleAlarm: (String, Boolean) -> Unit,
    onTestAlarmNow: (ScheduledAlarm) -> Unit,
    onSaveSensorRule: (SensorTriggerRule) -> Unit,
    onUpdateGlobal: ((AutoPlayGlobalSettings) -> AutoPlayGlobalSettings) -> Unit,
    onClearLogs: () -> Unit,
    onOpenCarMode: () -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)

    val s = LocalStrings.current
    val ap = s.autoPlay
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var editingDeviceRule by remember { mutableStateOf<DeviceRule?>(null) }
    var editingAlarm by remember { mutableStateOf<ScheduledAlarm?>(null) }

    editingDeviceRule?.let { rule ->
        DeviceRuleEditorDialog(
            initialRule = rule,
            collections = collections,
            onDismiss = { editingDeviceRule = null },
            onSave = {
                onSaveDeviceRule(it)
                editingDeviceRule = null
            },
        )
    }

    editingAlarm?.let { alarm ->
        AlarmEditorDialog(
            initialAlarm = alarm,
            collections = collections,
            allTracks = allTracks,
            onDismiss = { editingAlarm = null },
            onSave = {
                onSaveAlarm(it)
                editingAlarm = null
            },
        )
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = ap.hubTitle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = FontWeight.Bold,
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("autoplay_back_button"),
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_arrow_back),
                            contentDescription = s.closeLabel,
                        )
                    }
                },
                actions = {
                    FilledTonalButton(
                        onClick = onOpenCarMode,
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .testTag("open_car_mode_button"),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_directions_car),
                            contentDescription = ap.openCarModeNowBtn,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(ap.carModeTitle, style = MaterialTheme.typography.labelLarge)
                    }
                },
            )
        },
        floatingActionButton = {
            if (selectedTab == 1) {
                FloatingActionButton(
                    onClick = { editingAlarm = ScheduledAlarm() },
                    modifier = Modifier.testTag("new_alarm_fab"),
                ) {
                    Icon(painterResource(R.drawable.ic_add), contentDescription = ap.newAlarmBtn)
                }
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 760.dp),
            ) {
                // Master Auto-Play Switch Card
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = if (config.global.masterEnabled) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_bolt),
                            contentDescription = null,
                            tint = if (config.global.masterEnabled) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(26.dp),
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = ap.masterEnableLabel,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = ap.masterEnableDesc,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                            )
                        }
                        Switch(
                            checked = config.global.masterEnabled,
                            onCheckedChange = onSetMasterEnabled,
                            modifier = Modifier.testTag("autoplay_master_switch"),
                        )
                    }
                }

                val tabs = listOf(ap.tabDevices, ap.tabAlarms, ap.tabSensors, ap.tabLogs)
                SecondaryScrollableTabRow(
                    selectedTabIndex = selectedTab,
                    edgePadding = 12.dp,
                ) {
                    tabs.forEachIndexed { idx, title ->
                        Tab(
                            selected = selectedTab == idx,
                            onClick = { selectedTab = idx },
                            text = { Text(title, maxLines = 1) },
                            modifier = Modifier.testTag("autoplay_tab_$idx"),
                        )
                    }
                }

                when (selectedTab) {
                    0 -> DevicesAndCarTab(
                        config = config,
                        detectedDevices = detectedDevices,
                        collections = collections,
                        hasBtPermission = hasBtConnectPermission,
                        onRequestBtPermission = onRequestBtPermission,
                        onOpenCarMode = onOpenCarMode,
                        onConfigureDetected = { dev ->
                            val existing = matchDeviceRule(
                                dev.name,
                                dev.address,
                                dev.kind,
                                config.deviceRules,
                            )
                            editingDeviceRule = if (existing != null &&
                                (existing.address.equals(dev.address, ignoreCase = true) ||
                                    existing.name.equals(dev.name, ignoreCase = true))
                            ) {
                                existing
                            } else {
                                DeviceRule(
                                    name = dev.name,
                                    address = dev.address,
                                    kind = dev.kind,
                                    autoLaunchCarMode = dev.kind == DeviceKind.CAR,
                                )
                            }
                        },
                        onAddGenericRule = {
                            editingDeviceRule = DeviceRule(
                                name = ap.deviceKindCar,
                                kind = DeviceKind.CAR,
                                autoLaunchCarMode = true,
                            )
                        },
                        onEditRule = { editingDeviceRule = it },
                        onDeleteRule = onDeleteDeviceRule,
                        onToggleRule = onToggleDeviceRule,
                    )
                    1 -> AlarmsAndScheduleTab(
                        config = config,
                        collections = collections,
                        allTracks = allTracks,
                        canScheduleExactAlarms = canScheduleExactAlarms,
                        onOpenExactAlarmSettings = onOpenExactAlarmSettings,
                        onAddAlarm = { editingAlarm = ScheduledAlarm() },
                        onEditAlarm = { editingAlarm = it },
                        onDeleteAlarm = onDeleteAlarm,
                        onToggleAlarm = onToggleAlarm,
                        onTestAlarmNow = onTestAlarmNow,
                    )
                    2 -> ListenersAndSafeguardsTab(
                        config = config,
                        collections = collections,
                        onSaveSensorRule = onSaveSensorRule,
                        onUpdateGlobal = onUpdateGlobal,
                    )
                    else -> ActivityLogTab(
                        logs = config.activityLog,
                        onClearLogs = onClearLogs,
                    )
                }
            }
        }
    }
}

@Composable
private fun DevicesAndCarTab(
    config: AutoPlayConfig,
    detectedDevices: List<ConnectedAudioDevice>,
    collections: List<Collection>,
    hasBtPermission: Boolean,
    onRequestBtPermission: () -> Unit,
    onOpenCarMode: () -> Unit,
    onConfigureDetected: (ConnectedAudioDevice) -> Unit,
    onAddGenericRule: () -> Unit,
    onEditRule: (DeviceRule) -> Unit,
    onDeleteRule: (String) -> Unit,
    onToggleRule: (DeviceRule, Boolean) -> Unit,
) {
    val s = LocalStrings.current
    val ap = s.autoPlay

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        painterResource(R.drawable.ic_directions_car),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(30.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = ap.carModeTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    Button(
                        onClick = onOpenCarMode,
                        modifier = Modifier.testTag("car_mode_launch_card_btn"),
                    ) {
                        Text(ap.openCarModeNowBtn)
                    }
                }
            }
        }

        if (!hasBtPermission) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = ap.grantBtPermTitle,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = ap.grantBtPermBody,
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Button(
                            onClick = onRequestBtPermission,
                            modifier = Modifier.testTag("grant_bt_permission_button"),
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_bluetooth),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(ap.grantBtPermBtn)
                        }
                    }
                }
            }
        }

        item {
            Text(
                text = ap.devicesSectionConnected,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
            )
        }

        if (detectedDevices.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = ap.noDevicesDetected,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            }
        } else {
            items(detectedDevices, key = { it.key }) { dev ->
                val hasRule = matchDeviceRule(dev.name, dev.address, dev.kind, config.deviceRules) != null
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(
                                    if (dev.isConnected) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surfaceContainerHighest
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painterResource(deviceIconRes(dev.kind, dev.isBluetooth)),
                                contentDescription = deviceKindLabel(dev.kind, ap),
                                tint = if (dev.isConnected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = dev.name,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = (if (dev.isConnected) ap.connectedBadge else ap.pairedBadge) +
                                    " · " + deviceKindLabel(dev.kind, ap),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (dev.isConnected) {
                                    MaterialTheme.colorScheme.secondary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                        FilledTonalButton(onClick = { onConfigureDetected(dev) }) {
                            Text(if (hasRule) ap.editDeviceBtn else ap.configureDeviceBtn)
                        }
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = ap.devicesSectionRules,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                OutlinedButton(
                    onClick = onAddGenericRule,
                    modifier = Modifier.testTag("add_device_rule_button"),
                ) {
                    Icon(painterResource(R.drawable.ic_add), contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(ap.addDeviceRuleBtn)
                }
            }
        }

        if (config.deviceRules.isEmpty()) {
            item {
                Text(
                    text = ap.noDeviceRulesHint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            items(config.deviceRules, key = { it.id }) { rule ->
                val targetName = collections.firstOrNull { it.id == rule.targetCollectionId }
                    ?.let { if (it.id == CollectionRepository.ALL_ID) s.allTabLabel else it.label }
                    ?: s.allTabLabel
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                painterResource(deviceIconRes(rule.kind, true)),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = rule.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                )
                                val sub = buildString {
                                    append(connectActionLabel(rule.connectAction, ap))
                                    if (rule.connectAction == ConnectAction.PLAY_COLLECTION ||
                                        rule.connectAction == ConnectAction.SHUFFLE_COLLECTION
                                    ) {
                                        append(" • ").append(targetName)
                                    }
                                    rule.autoVolumePercent?.let { append(" • $it%") }
                                    if (rule.autoLaunchCarMode) append(" • 🚗")
                                }
                                Text(
                                    text = sub,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = rule.enabled,
                                onCheckedChange = { onToggleRule(rule, it) },
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            TextButton(onClick = { onEditRule(rule) }) { Text(s.editTabLabel) }
                            TextButton(onClick = { onDeleteRule(rule.id) }) {
                                Text(s.deleteLabel, color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AlarmsAndScheduleTab(
    config: AutoPlayConfig,
    collections: List<Collection>,
    allTracks: List<Track>,
    canScheduleExactAlarms: Boolean,
    onOpenExactAlarmSettings: () -> Unit,
    onAddAlarm: () -> Unit,
    onEditAlarm: (ScheduledAlarm) -> Unit,
    onDeleteAlarm: (String) -> Unit,
    onToggleAlarm: (String, Boolean) -> Unit,
    onTestAlarmNow: (ScheduledAlarm) -> Unit,
) {
    val s = LocalStrings.current
    val ap = s.autoPlay

    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 88.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        if (!canScheduleExactAlarms) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = ap.exactAlarmBannerTitle,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = ap.exactAlarmBannerBody,
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Button(
                            onClick = onOpenExactAlarmSettings,
                            modifier = Modifier.testTag("enable_exact_alarms_button"),
                        ) {
                            Text(ap.exactAlarmBannerBtn)
                        }
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = ap.alarmsSectionTitle,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                OutlinedButton(
                    onClick = onAddAlarm,
                    modifier = Modifier.testTag("new_alarm_button"),
                ) {
                    Icon(painterResource(R.drawable.ic_add), contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(ap.newAlarmBtn)
                }
            }
        }

        if (config.alarms.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = ap.noAlarmsHint,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(18.dp),
                    )
                }
            }
        } else {
            items(config.alarms, key = { it.id }) { alarm ->
                val timeStr = String.format(Locale.getDefault(), "%02d:%02d", alarm.hour, alarm.minute)
                val targetLabel = when {
                    alarm.resumeLastPlayback -> ap.sourceModeResume
                    alarm.specificTrackId != null ->
                        allTracks.firstOrNull { it.id == alarm.specificTrackId }?.title ?: ap.sourceModeTrack
                    else -> collections.firstOrNull { it.id == alarm.collectionId }
                        ?.let { if (it.id == CollectionRepository.ALL_ID) s.allTabLabel else it.label }
                        ?: s.allTabLabel
                }
                val daysText = if (alarm.repeatDays.isEmpty()) {
                    ap.oneShotLabel
                } else {
                    alarm.repeatDays.sorted().joinToString(" ") { d ->
                        ap.weekdayNames.getOrElse((d - Calendar.SUNDAY).coerceIn(0, 6)) { "" }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = timeStr,
                                        fontSize = 30.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (alarm.isWakeAlarm) {
                                            MaterialTheme.colorScheme.primaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.secondaryContainer
                                        },
                                    ) {
                                        Text(
                                            text = if (alarm.isWakeAlarm) ap.wakeAlarmBadge else ap.scheduleBadge,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                        )
                                    }
                                }
                                val titleLine = buildString {
                                    if (alarm.label.isNotBlank()) append(alarm.label).append(" • ")
                                    append(daysText)
                                }
                                Text(
                                    text = titleLine,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                )
                                val detailLine = buildString {
                                    append(targetLabel)
                                    append(" • ").append("${alarm.volumePercent}%")
                                    if (alarm.fadeInSeconds > 0) append(" • Fade ${alarm.fadeInSeconds}s")
                                    if (alarm.enabled) {
                                        append(" • ").append(ap.alarmCountdown(formatCountdown(alarm)))
                                    }
                                }
                                Text(
                                    text = detailLine,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = alarm.enabled,
                                onCheckedChange = { onToggleAlarm(alarm.id, it) },
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            TextButton(onClick = { onTestAlarmNow(alarm) }) {
                                Text(ap.testAlarmNowBtn)
                            }
                            TextButton(onClick = { onEditAlarm(alarm) }) {
                                Text(s.editTabLabel)
                            }
                            TextButton(onClick = { onDeleteAlarm(alarm.id) }) {
                                Text(s.deleteLabel, color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ListenersAndSafeguardsTab(
    config: AutoPlayConfig,
    collections: List<Collection>,
    onSaveSensorRule: (SensorTriggerRule) -> Unit,
    onUpdateGlobal: ((AutoPlayGlobalSettings) -> AutoPlayGlobalSettings) -> Unit,
) {
    val context = LocalContext.current
    val s = LocalStrings.current
    val ap = s.autoPlay
    val playableCollections = remember(collections) {
        collections.filter { it.id != CollectionRepository.TRASH_ID }
    }
    val hasAccel = remember {
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        if (!hasAccel) {
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.4f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = ap.sensorUnavailableHint,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }
        }

        items(config.sensorRules, key = { it.type.name }) { rule ->
            val (title, desc) = sensorTitleAndDesc(rule.type, ap)
            val supportsMotionTuning = rule.type == TriggerType.PICKUP_MOTION || rule.type == TriggerType.POCKET_OR_FLIP
            val supportsRequireAudio = rule.type != TriggerType.WIRED_OR_BT_ANY && rule.type != TriggerType.APP_OPEN

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = desc,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = rule.enabled,
                            onCheckedChange = { onSaveSensorRule(rule.copy(enabled = it)) },
                            modifier = Modifier.testTag("sensor_switch_${rule.type.name.lowercase()}"),
                        )
                    }

                    if (rule.enabled) {
                        HorizontalDivider()
                        if (supportsMotionTuning) {
                            Text(ap.sensorSensitivityLabel, style = MaterialTheme.typography.labelMedium)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(1 to ap.sensLow, 2 to ap.sensMed, 3 to ap.sensHigh).forEach { (lv, lbl) ->
                                    androidx.compose.material3.FilterChip(
                                        selected = rule.sensitivity == lv,
                                        onClick = { onSaveSensorRule(rule.copy(sensitivity = lv)) },
                                        label = { Text(lbl) },
                                    )
                                }
                            }
                            Text(ap.cooldownLabel(rule.cooldownSeconds), style = MaterialTheme.typography.labelMedium)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(5, 15, 30, 60).forEach { sec ->
                                    androidx.compose.material3.FilterChip(
                                        selected = rule.cooldownSeconds == sec,
                                        onClick = { onSaveSensorRule(rule.copy(cooldownSeconds = sec)) },
                                        label = { Text("${sec}s") },
                                    )
                                }
                            }
                        }

                        if (supportsRequireAudio) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = ap.requireAudioToggle,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f),
                                )
                                Switch(
                                    checked = rule.requireAudioDevice,
                                    onCheckedChange = { onSaveSensorRule(rule.copy(requireAudioDevice = it)) },
                                )
                            }
                        }

                        Text(ap.sensorPlaylistLabel, style = MaterialTheme.typography.labelMedium)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            androidx.compose.material3.FilterChip(
                                selected = rule.collectionId == null,
                                onClick = { onSaveSensorRule(rule.copy(collectionId = null)) },
                                label = { Text(ap.resumeCurrentQueueLabel) },
                            )
                            playableCollections.forEach { coll ->
                                androidx.compose.material3.FilterChip(
                                    selected = rule.collectionId == coll.id,
                                    onClick = { onSaveSensorRule(rule.copy(collectionId = coll.id)) },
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
            }
        }

        // Global Safeguards & Background Monitor
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = ap.safeguardsTitle,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = ap.globalPauseDisconnectToggle,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        Switch(
                            checked = config.global.pauseOnAudioDisconnect,
                            onCheckedChange = { v -> onUpdateGlobal { it.copy(pauseOnAudioDisconnect = v) } },
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(ap.bgMonitorToggle, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = ap.bgMonitorDesc,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = config.global.keepBackgroundMonitor,
                            onCheckedChange = { v -> onUpdateGlobal { it.copy(keepBackgroundMonitor = v) } },
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = ap.quietHoursToggle,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        Switch(
                            checked = config.global.respectDndForSensors,
                            onCheckedChange = { v -> onUpdateGlobal { it.copy(respectDndForSensors = v) } },
                        )
                    }

                    if (config.global.respectDndForSensors) {
                        val sH = config.global.quietHoursStartMin / 60
                        val eH = config.global.quietHoursEndMin / 60
                        Text(
                            text = ap.quietHoursRange(
                                String.format(Locale.getDefault(), "%02d:00", sH),
                                String.format(Locale.getDefault(), "%02d:00", eH),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            OutlinedButton(
                                onClick = {
                                    onUpdateGlobal { it.copy(quietHoursStartMin = ((sH + 1) % 24) * 60) }
                                },
                                modifier = Modifier.weight(1f),
                            ) {
                                Text("${ap.quietStartLabel}: $sH:00")
                            }
                            OutlinedButton(
                                onClick = {
                                    onUpdateGlobal { it.copy(quietHoursEndMin = ((eH + 1) % 24) * 60) }
                                },
                                modifier = Modifier.weight(1f),
                            ) {
                                Text("${ap.quietEndLabel}: $eH:00")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActivityLogTab(
    logs: List<AutoPlayLogEntry>,
    onClearLogs: () -> Unit,
) {
    val s = LocalStrings.current
    val ap = s.autoPlay
    val fmt = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

    Column(modifier = Modifier.fillMaxSize()) {
        if (logs.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(
                    onClick = onClearLogs,
                    modifier = Modifier.testTag("clear_autoplay_logs_button"),
                ) {
                    Text(ap.clearLogsBtn)
                }
            }
        }
        if (logs.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = ap.logsEmpty,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(logs) { item ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                            ) {
                                Text(
                                    text = item.source,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.detail,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = item.outcome,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(
                                text = fmt.format(Date(item.timestampMs)),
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

private fun sensorTitleAndDesc(type: TriggerType, ap: AutoPlayStrings): Pair<String, String> = when (type) {
    TriggerType.PICKUP_MOTION -> ap.pickupTitle to ap.pickupDesc
    TriggerType.POCKET_OR_FLIP -> ap.flipTitle to ap.flipDesc
    TriggerType.CHARGER_CONNECTED -> ap.chargerTitle to ap.chargerDesc
    TriggerType.WIRED_OR_BT_ANY -> ap.wiredBtAnyTitle to ap.wiredBtAnyDesc
    TriggerType.APP_OPEN -> ap.appOpenTitle to ap.appOpenDesc
}

private fun deviceIconRes(kind: DeviceKind, isBluetooth: Boolean): Int = when (kind) {
    DeviceKind.CAR -> R.drawable.ic_directions_car
    else -> if (isBluetooth) R.drawable.ic_bluetooth else R.drawable.ic_volume_up
}

private fun formatCountdown(alarm: ScheduledAlarm): String {
    val nextMs = computeNextAlarmMillis(alarm, System.currentTimeMillis())
    val diffMin = ((nextMs - System.currentTimeMillis()).coerceAtLeast(0L) / 60_000L).toInt()
    val h = diffMin / 60
    val m = diffMin % 60
    return if (h > 0) "${h}h ${m}m" else "${m}m"
}

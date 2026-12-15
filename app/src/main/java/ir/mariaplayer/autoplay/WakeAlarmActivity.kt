package ir.mariaplayer.autoplay

import android.app.KeyguardManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ir.mariaplayer.R
import ir.mariaplayer.data.LibraryPrefs
import ir.mariaplayer.i18n.AppLanguage
import ir.mariaplayer.i18n.LocalStrings
import ir.mariaplayer.i18n.stringsFor
import ir.mariaplayer.playback.ActiveAlarmState
import ir.mariaplayer.playback.PlaybackService
import ir.mariaplayer.ui.MariaPlayerTheme
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class WakeAlarmActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        configureLockScreenWake()

        setContent {
            val lang by LibraryPrefs.observeLanguage(applicationContext)
                .collectAsState(initial = AppLanguage.AUTO)
            val resolved = AppLanguage.resolve(lang)
            val strings = remember(lang) { stringsFor(lang) }
            val activeAlarm by PlaybackService.activeAlarmState.collectAsState()

            LaunchedEffect(activeAlarm) {
                // Close only after having seen or if dismissed externally; give initial 400ms grace
                if (activeAlarm == null) {
                    delay(450L)
                    if (PlaybackService.activeAlarmState.value == null) {
                        finish()
                    }
                }
            }

            MariaPlayerTheme(darkTheme = isSystemInDarkTheme(), isRtl = resolved.isRtl) {
                CompositionLocalProvider(
                    LocalStrings provides strings,
                    LocalLayoutDirection provides if (resolved.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
                ) {
                    WakeAlarmScreen(
                        alarm = activeAlarm,
                        onSnooze = {
                            startService(PlaybackService.buildAlarmSnoozeIntent(this@WakeAlarmActivity))
                            finish()
                        },
                        onKeepPlaying = {
                            startService(PlaybackService.buildAlarmDismissIntent(this@WakeAlarmActivity, stopPlayback = false))
                            finish()
                        },
                        onStopAll = {
                            startService(PlaybackService.buildAlarmDismissIntent(this@WakeAlarmActivity, stopPlayback = true))
                            finish()
                        },
                    )
                }
            }
        }
    }

    private fun configureLockScreenWake() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
            val km = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
            km?.requestDismissKeyguard(this, null)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
            )
        }
    }
}

@Composable
private fun WakeAlarmScreen(
    alarm: ActiveAlarmState?,
    onSnooze: () -> Unit,
    onKeepPlaying: () -> Unit,
    onStopAll: () -> Unit,
) {
    val s = LocalStrings.current
    val ap = s.autoPlay
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(1_000L)
        }
    }
    val clockText = remember(nowMs) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(nowMs))
    }

    val pulse = rememberInfiniteTransition(label = "alarm_pulse")
    val ringScale by pulse.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(900),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "ring_scale",
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        MaterialTheme.colorScheme.background,
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f),
                        MaterialTheme.colorScheme.background,
                    )
                )
            )
            .systemBarsPadding()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 460.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(92.dp)
                    .scale(ringScale)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.20f)),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painterResource(R.drawable.ic_alarm),
                        contentDescription = ap.alarmScreenTitle,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(34.dp),
                    )
                }
            }

            Text(
                text = clockText,
                style = MaterialTheme.typography.displayLarge.copy(
                    fontSize = 64.sp,
                    fontWeight = FontWeight.Bold,
                ),
                color = MaterialTheme.colorScheme.onBackground,
            )

            Text(
                text = alarm?.label?.ifBlank { ap.alarmDefaultLabel } ?: ap.alarmDefaultLabel,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            )

            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = alarm?.trackTitle?.ifBlank { ap.alarmPlayingMusic } ?: ap.alarmPlayingMusic,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!alarm?.trackArtist.isNullOrBlank()) {
                        Text(
                            text = alarm?.trackArtist.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            val snoozeMin = alarm?.snoozeMinutes ?: 10
            FilledTonalButton(
                onClick = onSnooze,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(58.dp)
                    .testTag("snooze_alarm_button"),
                shape = RoundedCornerShape(18.dp),
            ) {
                Icon(painterResource(R.drawable.ic_alarm), contentDescription = null)
                Spacer(Modifier.size(10.dp))
                Text(ap.snoozeAction(snoozeMin), style = MaterialTheme.typography.titleMedium)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(
                    onClick = onKeepPlaying,
                    modifier = Modifier
                        .weight(1f)
                        .height(56.dp)
                        .testTag("dismiss_keep_playing_button"),
                    shape = RoundedCornerShape(18.dp),
                ) {
                    Text(
                        text = ap.keepPlayingDismiss,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                    )
                }

                Button(
                    onClick = onStopAll,
                    modifier = Modifier
                        .weight(1f)
                        .height(56.dp)
                        .testTag("stop_alarm_button"),
                    shape = RoundedCornerShape(18.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    Text(
                        text = ap.stopAlarmBtn,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                    )
                }
            }
        }
    }
}

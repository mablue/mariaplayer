package ir.mariaplayer.playback

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import ir.mariaplayer.LibraryTrackResolver
import ir.mariaplayer.MainActivity
import ir.mariaplayer.R
import ir.mariaplayer.autoplay.ScheduledAlarm
import ir.mariaplayer.autoplay.WakeAlarmActivity
import ir.mariaplayer.data.BookmarkStore
import ir.mariaplayer.data.CollectionRepository
import ir.mariaplayer.data.CollectionRule
import ir.mariaplayer.data.LibraryScanner
import ir.mariaplayer.data.PlaybackPrefs
import ir.mariaplayer.data.RuleEvalContext
import ir.mariaplayer.feeds.FeedRepository
import ir.mariaplayer.feeds.NetworkStatus
import ir.mariaplayer.lyrics.LyricsCache
import kotlinx.coroutines.flow.first
import java.util.Locale

/**
 * Foreground notification, alarm vibration/notification, and queue seeding helpers for PlaybackService.
 */
object PlaybackAlarmNotificationHelper {

    private const val ALARM_CHANNEL_ID = "maria_alarm_channel"
    private const val ALARM_NOTIF_ID = 4205
    private const val MONITOR_CHANNEL_ID = "maria_monitor_channel"
    private const val MONITOR_NOTIF_ID = 4206

    fun ensureForegroundContract(service: Service, contentText: String = "Starting playback…", ongoing: Boolean = false) {
        val nm = service.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm != null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    MONITOR_CHANNEL_ID,
                    "Auto-Play Background Monitor",
                    NotificationManager.IMPORTANCE_LOW,
                )
            )
        }
        val pi = PendingIntent.getActivity(
            service,
            4110,
            Intent(service, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notif = NotificationCompat.Builder(service, MONITOR_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_directions_car)
            .setContentTitle("MariaPlayer Auto-Play")
            .setContentText(contentText)
            .setOngoing(ongoing)
            .setSilent(true)
            .setContentIntent(pi)
            .build()
        try {
            service.startForeground(MONITOR_NOTIF_ID, notif)
        } catch (_: Exception) {
        }
    }

    fun applyAlarmVolume(context: Context, percent: Int) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        if (max <= 0) return
        val target = ((percent.coerceIn(10, 100) / 100f) * max).toInt().coerceIn(1, max)
        try {
            am.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
        } catch (_: SecurityException) {
        }
    }

    fun startAlarmVibration(context: Context) {
        val pattern = longArrayOf(0L, 600L, 450L, 600L, 900L)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator?.vibrate(VibrationEffect.createWaveform(pattern, 0))
            } else {
                @Suppress("DEPRECATION")
                val v = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    v?.vibrate(VibrationEffect.createWaveform(pattern, 0))
                } else {
                    @Suppress("DEPRECATION")
                    v?.vibrate(pattern, 0)
                }
            }
        } catch (_: Exception) {
        }
    }

    fun stopAlarmVibration(context: Context) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator?.cancel()
            } else {
                @Suppress("DEPRECATION")
                val v = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                v?.cancel()
            }
        } catch (_: Exception) {
        }
    }

    fun postWakeAlarmNotification(context: Context, state: ActiveAlarmState) {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(
                    ALARM_CHANNEL_ID,
                    "Wake-Up Music Alarm",
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply {
                    setSound(null, null)
                    enableVibration(false)
                }
            )
        }
        val fullScreenIntent = PendingIntent.getActivity(
            context,
            4200,
            Intent(context, WakeAlarmActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val snoozePi = PendingIntent.getService(
            context,
            4201,
            PlaybackService.buildAlarmSnoozeIntent(context),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopPi = PendingIntent.getService(
            context,
            4202,
            PlaybackService.buildAlarmDismissIntent(context, stopPlayback = true),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notif = NotificationCompat.Builder(context, ALARM_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_alarm)
            .setContentTitle(state.label)
            .setContentText(state.trackTitle)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setFullScreenIntent(fullScreenIntent, true)
            .setContentIntent(fullScreenIntent)
            .addAction(R.drawable.ic_alarm, "+${state.snoozeMinutes}m", snoozePi)
            .addAction(R.drawable.ic_close, "Stop", stopPi)
            .build()
        try {
            nm.notify(ALARM_NOTIF_ID, notif)
        } catch (_: SecurityException) {
        }
    }

    fun cancelWakeAlarmNotification(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        nm.cancel(ALARM_NOTIF_ID)
    }

    fun formatAlarmTime(alarm: ScheduledAlarm): String =
        String.format(Locale.ROOT, "%02d:%02d", alarm.hour, alarm.minute)
}

object PlaybackQueueSeeder {

    suspend fun resumeOrSeedPlayback(
        context: Context,
        player: Player,
        onNetworkBlocked: () -> Unit,
    ): Boolean {
        if (player.mediaItemCount > 0) {
            val curUri = player.currentMediaItem?.localConfiguration?.uri?.toString()
            if (NetworkStatus.isRemoteHttpUri(curUri) && !NetworkStatus.canReachRemoteUri(context, curUri)) {
                onNetworkBlocked()
                return false
            }
            if (player.playbackState == Player.STATE_IDLE) player.prepare()
            if (player.playbackState == Player.STATE_ENDED) player.seekTo(0, 0L)
            player.play()
            return true
        }
        if (!LibraryScanner.hasAudioPermission(context)) return false
        val allTracks = LibraryScanner.scan(context)
        val feedCfg = FeedRepository.snapshot(context)
        val feedTracksByFeedId = LibraryTrackResolver.buildFeedTracksByFeedId(feedCfg)
        if (allTracks.isEmpty() && feedTracksByFeedId.isEmpty()) return false
        val trashed = CollectionRepository.trashIds(context)
        val blacklisted = CollectionRepository.observeBlacklistedIds(context).first()
        val playable = (allTracks + feedTracksByFeedId.values.flatten())
            .filter { it.id !in trashed && it.id !in blacklisted }
        if (playable.isEmpty()) return false

        val saved = PlaybackPrefs.read(context)
        val idx = saved.trackId?.let { tid -> playable.indexOfFirst { it.id == tid } }
            ?.takeIf { it >= 0 } ?: 0
        val target = playable[idx]
        if (NetworkStatus.isRemoteHttpUri(target.contentUri) && !NetworkStatus.canReachRemoteUri(context, target.contentUri)) {
            onNetworkBlocked()
            return false
        }
        val modes = PlaybackPrefs.readModes(context)
        player.setMediaItems(
            playable.map(PlaybackStreamSupport::trackToMediaItem),
            idx,
            saved.positionMs.coerceAtLeast(0L),
        )
        player.shuffleModeEnabled = modes.shuffleEnabled
        player.repeatMode = when (modes.repeatMode) {
            Player.REPEAT_MODE_ONE -> Player.REPEAT_MODE_ONE
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ALL
            else -> Player.REPEAT_MODE_OFF
        }
        player.prepare()
        player.play()
        return true
    }

    suspend fun startCollectionPlayback(
        context: Context,
        player: Player,
        collectionId: String,
        shuffle: Boolean,
        specificTrackId: Long?,
        onNetworkBlocked: () -> Unit,
    ): Boolean {
        val allTracks = if (LibraryScanner.hasAudioPermission(context)) {
            LibraryScanner.scan(context)
        } else emptyList()
        val feedCfg = FeedRepository.snapshot(context)
        val feedTracksByFeedId = LibraryTrackResolver.buildFeedTracksByFeedId(feedCfg)
        if (allTracks.isEmpty() && feedTracksByFeedId.isEmpty()) return false

        val collections = CollectionRepository.snapshot(context)
        val trashed = CollectionRepository.trashIds(context)
        val blacklisted = CollectionRepository.observeBlacklistedIds(context).first()

        if (specificTrackId != null) {
            val nonTrashed = (allTracks + feedTracksByFeedId.values.flatten())
                .filter { it.id !in trashed && it.id !in blacklisted }
            val idx = nonTrashed.indexOfFirst { it.id == specificTrackId }
            if (idx >= 0) {
                val chosen = nonTrashed[idx]
                if (NetworkStatus.isRemoteHttpUri(chosen.contentUri) && !NetworkStatus.canReachRemoteUri(context, chosen.contentUri)) {
                    onNetworkBlocked()
                    return false
                }
                player.setMediaItems(nonTrashed.map(PlaybackStreamSupport::trackToMediaItem), idx, 0L)
                player.shuffleModeEnabled = shuffle
                player.repeatMode = Player.REPEAT_MODE_ALL
                player.prepare()
                player.play()
                return true
            }
        }

        val history = PlaybackPrefs.observeHistory(context).first()
        val positions = PlaybackPrefs.observePositions(context).first()
            .filterValues { it > 1_000L }.mapValues { 2_000L }
        val bookmarkedIds = BookmarkStore.observeAll(context).first().keys
        val lyricsIdx = LyricsCache.observeIndex(context).first()
        val favs = (collections.firstOrNull { it.id == CollectionRepository.FAVORITES_ID }
            ?.rule as? CollectionRule.Manual)?.trackIds?.toSet() ?: emptySet()

        val evalCtx = RuleEvalContext(
            playedIds = history.playedIds,
            playCounts = history.playCounts,
            skipCounts = history.skipCounts,
            savedPositions = positions,
            favoriteIds = favs,
            bookmarkedIds = bookmarkedIds,
            anyLyricsIds = lyricsIdx.anyIds,
            syncedLyricsIds = lyricsIdx.syncedIds,
            manualPlaylistTrackIds = CollectionRepository.buildManualPlaylistTrackIds(collections),
        )

        val targetColl = collections.firstOrNull { it.id == collectionId }
            ?: collections.firstOrNull { it.id == CollectionRepository.ALL_ID }

        val resolved = if (targetColl != null) {
            CollectionRepository.resolveTracks(
                allTracks = allTracks,
                collection = targetColl,
                trashedIds = trashed,
                blacklistedIds = blacklisted,
                excludeIds = emptySet(),
                evalContext = evalCtx,
                feedTracksByFeedId = feedTracksByFeedId,
            )
        } else {
            allTracks.filter { it.id !in trashed && it.id !in blacklisted }
        }
        val queue = resolved.ifEmpty {
            (allTracks + feedTracksByFeedId.values.flatten())
                .filter { it.id !in trashed && it.id !in blacklisted }
        }
        val online = NetworkStatus.isNetworkAvailable(context)
        val playableQueue = if (online) queue else queue.filterNot { NetworkStatus.isRemoteHttpUri(it.contentUri) }
        if (playableQueue.isEmpty()) {
            if (!online && queue.isNotEmpty()) onNetworkBlocked()
            return false
        }

        val finalQueue = if (shuffle) playableQueue.shuffled() else playableQueue
        player.setMediaItems(finalQueue.map(PlaybackStreamSupport::trackToMediaItem), 0, 0L)
        player.shuffleModeEnabled = shuffle
        player.repeatMode = Player.REPEAT_MODE_ALL
        player.prepare()
        player.play()
        return true
    }
}

package ir.mariaplayer.playback

import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import ir.mariaplayer.data.Track
import ir.mariaplayer.feeds.NetworkStatus
import ir.mariaplayer.feeds.SoundCloudProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * ExoPlayer streaming DataSource, fail-fast load error policy, reachability-guarded
 * ForwardingPlayer, and Track -> MediaItem conversion.
 */
@OptIn(UnstableApi::class)
object PlaybackStreamSupport {

    fun buildMediaSourceFactory(context: Context): MediaSource.Factory {
        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent("Mozilla/5.0 (Linux; Android 14) MariaPlayer/1.0")
            .setConnectTimeoutMs(10_000)
            .setReadTimeoutMs(12_000)
            .setAllowCrossProtocolRedirects(true)

        val loadErrorPolicy = object : DefaultLoadErrorHandlingPolicy() {
            override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
                if (PlaybackService.isUnresolvableHostError(loadErrorInfo.exception)) {
                    return C.TIME_UNSET
                }
                return super.getRetryDelayMsFor(loadErrorInfo)
            }
        }

        val resolvingDataSourceFactory = ResolvingDataSource.Factory(
            DefaultDataSource.Factory(context, httpFactory)
        ) { dataSpec ->
            val rawUri = dataSpec.uri.toString()
            if (SoundCloudProvider.isSoundCloudUrl(rawUri)) {
                val resolved = SoundCloudProvider.resolveStreamUrl(rawUri)
                    ?: throw java.io.IOException("SoundCloud stream unavailable")
                dataSpec.withUri(Uri.parse(resolved))
            } else {
                dataSpec
            }
        }

        return DefaultMediaSourceFactory(context)
            .setDataSourceFactory(resolvingDataSourceFactory)
            .setLoadErrorHandlingPolicy(loadErrorPolicy)
    }

    fun createReachabilitySessionPlayer(
        player: ExoPlayer,
        context: Context,
        scope: CoroutineScope,
        onNetworkBlocked: () -> Unit,
    ): Player = object : ForwardingPlayer(player) {
        private fun isBlockedOfflineImmediate(
            uri: String? = currentMediaItem?.localConfiguration?.uri?.toString(),
        ): Boolean {
            if (NetworkStatus.isRemoteHttpUri(uri) && !NetworkStatus.isNetworkAvailable(context)) {
                wrappedPlayer.playWhenReady = false
                onNetworkBlocked()
                return true
            }
            return false
        }

        private fun runWhenReachable(
            uri: String? = currentMediaItem?.localConfiguration?.uri?.toString(),
            onDeny: () -> Unit = { wrappedPlayer.playWhenReady = false },
            action: () -> Unit,
        ) {
            if (!NetworkStatus.isRemoteHttpUri(uri)) {
                action()
                return
            }
            if (isBlockedOfflineImmediate(uri)) {
                onDeny()
                return
            }
            if (NetworkStatus.isHostRecentlyResolved(uri)) {
                action()
                return
            }
            scope.launch {
                if (NetworkStatus.canReachRemoteUri(context, uri)) {
                    action()
                } else {
                    onDeny()
                    onNetworkBlocked()
                }
            }
        }

        override fun prepare() {
            runWhenReachable(action = { super.prepare() })
        }

        override fun play() {
            runWhenReachable(action = {
                if (wrappedPlayer.playbackState == Player.STATE_IDLE) {
                    super.prepare()
                }
                super.play()
            })
        }

        override fun setPlayWhenReady(playWhenReady: Boolean) {
            if (!playWhenReady) {
                super.setPlayWhenReady(false)
            } else {
                runWhenReachable(
                    onDeny = { super.setPlayWhenReady(false) },
                    action = {
                        if (wrappedPlayer.playbackState == Player.STATE_IDLE) {
                            super.prepare()
                        }
                        super.setPlayWhenReady(true)
                    },
                )
            }
        }

        override fun seekToNextMediaItem() {
            val nextIdx = nextMediaItemIndex
            val nextUri = if (nextIdx in 0 until mediaItemCount) {
                getMediaItemAt(nextIdx).localConfiguration?.uri?.toString()
            } else null
            runWhenReachable(
                uri = nextUri,
                onDeny = { super.setPlayWhenReady(false) },
                action = { super.seekToNextMediaItem() },
            )
        }

        override fun seekToNext() {
            val nextIdx = nextMediaItemIndex
            val nextUri = if (nextIdx in 0 until mediaItemCount) {
                getMediaItemAt(nextIdx).localConfiguration?.uri?.toString()
            } else null
            runWhenReachable(
                uri = nextUri,
                onDeny = { super.setPlayWhenReady(false) },
                action = { super.seekToNext() },
            )
        }

        override fun seekToPreviousMediaItem() {
            val prevIdx = previousMediaItemIndex
            val prevUri = if (prevIdx in 0 until mediaItemCount) {
                getMediaItemAt(prevIdx).localConfiguration?.uri?.toString()
            } else null
            runWhenReachable(
                uri = prevUri,
                onDeny = { super.setPlayWhenReady(false) },
                action = { super.seekToPreviousMediaItem() },
            )
        }

        override fun seekToPrevious() {
            val prevIdx = previousMediaItemIndex
            val prevUri = if (prevIdx in 0 until mediaItemCount) {
                getMediaItemAt(prevIdx).localConfiguration?.uri?.toString()
            } else null
            runWhenReachable(
                uri = prevUri,
                onDeny = { super.setPlayWhenReady(false) },
                action = { super.seekToPrevious() },
            )
        }
    }

    fun trackToMediaItem(t: Track): MediaItem =
        MediaItem.Builder()
            .setMediaId(t.id.toString())
            .setUri(t.contentUri)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(t.title).setArtist(t.artist).setAlbumTitle(t.album)
                    .setExtras(Bundle().apply {
                        putString("filename", t.filename)
                        putString("folder", t.folder)
                        putLong("durationMs", t.durationMs)
                    })
                    .build()
            )
            .build()
}

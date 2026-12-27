package ir.mariaplayer.feeds

import org.json.JSONArray
import org.json.JSONObject

/**
 * Compatibility facade delegating to modular [SoundCloudProvider] and [AudioSearchProviders].
 */
object ExternalAudioSources {

    fun isSoundCloudUrl(url: String?): Boolean = SoundCloudProvider.isSoundCloudUrl(url)

    fun resolveSoundCloudStreamUrl(trackPermalinkUrl: String): String? =
        SoundCloudProvider.resolveStreamUrl(trackPermalinkUrl)

    fun fetchSoundCloudSource(
        feedId: String,
        rawUrl: String,
        fallbackAlbum: String,
    ): FeedFetchResult = SoundCloudProvider.fetch(feedId, rawUrl, fallbackAlbum)

    fun parseSoundCloudTrackArray(
        feedId: String,
        arr: JSONArray,
        album: String,
        fallbackArt: String? = null,
    ): List<FeedEpisode> = SoundCloudProvider.parseTrackArray(feedId, arr, album, fallbackArt)

    fun parseSoundCloudTrack(
        feedId: String,
        t: JSONObject,
        album: String,
        fallbackArt: String? = null,
    ): FeedEpisode? = SoundCloudProvider.parseSoundCloudTrack(feedId, t, album, fallbackArt)

    fun fetchArchiveOrgItem(feedId: String, rawUrl: String, fallbackAlbum: String): FeedFetchResult =
        ArchiveOrgSearchProvider.fetchItemFeed(feedId, rawUrl, fallbackAlbum)

    fun fetchHearThisArtist(feedId: String, rawUrl: String, fallbackAlbum: String): FeedFetchResult =
        HearThisSearchProvider.fetchArtistFeed(feedId, rawUrl, fallbackAlbum)
}

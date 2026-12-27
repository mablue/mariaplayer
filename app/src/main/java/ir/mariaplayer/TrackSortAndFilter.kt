package ir.mariaplayer

import ir.mariaplayer.data.Collection
import ir.mariaplayer.data.CollectionRepository
import ir.mariaplayer.data.RuleEvalContext
import ir.mariaplayer.data.SortMode
import ir.mariaplayer.data.Track
import ir.mariaplayer.feeds.FeedConfig
import ir.mariaplayer.feeds.FeedSourceType

data class FolderInfo(
    val name: String,
    val trackCount: Int,
    val totalDurationMs: Long,
    val trackIds: Set<Long> = emptySet(),
)

/**
 * Shared track filtering, sorting, folder grouping, and collection resolution helpers.
 */
object LibraryTrackResolver {

    fun buildFeedTracksByFeedId(feedConfig: FeedConfig): Map<String, List<Track>> {
        val labelById = feedConfig.feeds.associate { it.id to it.label }
        val typeById = feedConfig.feeds.associate { it.id to it.sourceType }
        return feedConfig.cachedEpisodes.mapValues { (fid, eps) ->
            val lbl = labelById[fid].orEmpty()
            val st = typeById[fid] ?: FeedSourceType.PODCAST_RSS
            eps.map { it.toTrack(lbl, st) }
        }
    }

    fun resolveForCollection(
        allTracks: List<Track>,
        collection: Collection,
        trashedIds: Set<Long>,
        blacklistedIds: Set<Long>,
        excludedFromOthersIds: Set<Long>,
        evalContext: RuleEvalContext,
        feedTracksByFeedId: Map<String, List<Track>>,
    ): List<Track> {
        val ownExcluded = when {
            collection.id == CollectionRepository.ALL_ID -> emptySet()
            collection.excludeFromOthers -> {
                val ownIds = CollectionRepository.resolveTracks(
                    allTracks, collection, trashedIds, blacklistedIds, emptySet(), evalContext, feedTracksByFeedId
                ).mapTo(HashSet()) { it.id }
                excludedFromOthersIds - ownIds
            }
            else -> excludedFromOthersIds
        }
        return CollectionRepository.resolveTracks(
            allTracks, collection, trashedIds, blacklistedIds, ownExcluded, evalContext, feedTracksByFeedId
        )
    }

    fun groupFolders(tracks: List<Track>, lowercaseQuery: String): List<FolderInfo> =
        tracks.asSequence()
            .filter { t ->
                t.folder.isNotEmpty() && (lowercaseQuery.isEmpty() || matchesSearch(t, lowercaseQuery))
            }
            .groupBy { it.folder }
            .map { (name, list) ->
                FolderInfo(
                    name = name,
                    trackCount = list.size,
                    totalDurationMs = list.sumOf { it.durationMs.coerceAtLeast(0L) },
                    trackIds = list.mapTo(HashSet(list.size)) { it.id },
                )
            }
            .sortedWith { a, b -> a.name.compareTo(b.name, ignoreCase = true) }
}

fun matchesSearch(t: Track, q: String): Boolean =
    t.title.lowercase().contains(q) ||
        t.artist?.lowercase()?.contains(q) == true ||
        t.album?.lowercase()?.contains(q) == true ||
        t.filename.lowercase().contains(q) ||
        t.folder.lowercase().contains(q)

fun comparatorFor(mode: SortMode, ascending: Boolean): Comparator<Track> {
    val base = Comparator<Track> { a, b ->
        when (mode) {
            SortMode.TITLE -> a.title.compareTo(b.title, ignoreCase = true)
            SortMode.ARTIST -> {
                val c = (a.artist ?: "\uFFFF").compareTo(b.artist ?: "\uFFFF", ignoreCase = true)
                if (c != 0) c else a.title.compareTo(b.title, ignoreCase = true)
            }
            SortMode.ALBUM -> {
                val c = (a.album ?: "\uFFFF").compareTo(b.album ?: "\uFFFF", ignoreCase = true)
                if (c != 0) c else a.title.compareTo(b.title, ignoreCase = true)
            }
            SortMode.FILENAME -> {
                val fa = a.filename.ifBlank { a.title }
                val fb = b.filename.ifBlank { b.title }
                val c = fa.compareTo(fb, ignoreCase = true)
                if (c != 0) c else a.title.compareTo(b.title, ignoreCase = true)
            }
            SortMode.FOLDER -> {
                val c = a.folder.compareTo(b.folder, ignoreCase = true)
                if (c != 0) c else a.title.compareTo(b.title, ignoreCase = true)
            }
            SortMode.RECENT -> {
                val c = a.dateAddedSec.compareTo(b.dateAddedSec)
                when {
                    c != 0 -> c
                    a.dateAddedSec == 0L && b.dateAddedSec == 0L ->
                        a.title.compareTo(b.title, ignoreCase = true)
                    else -> a.id.compareTo(b.id)
                }
            }
            SortMode.DURATION -> {
                val c = a.durationMs.compareTo(b.durationMs)
                if (c != 0) c else a.title.compareTo(b.title, ignoreCase = true)
            }
            SortMode.SIZE -> {
                val c = a.sizeBytes.compareTo(b.sizeBytes)
                if (c != 0) c else a.title.compareTo(b.title, ignoreCase = true)
            }
        }
    }
    return if (ascending) base else base.reversed()
}

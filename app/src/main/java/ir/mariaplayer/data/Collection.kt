package ir.mariaplayer.data

data class RuleEvalContext(
    val playedIds: Set<Long> = emptySet(),
    val playCounts: Map<Long, Int> = emptyMap(),
    val skipCounts: Map<Long, Int> = emptyMap(),
    val savedPositions: Map<Long, Long> = emptyMap(),
    val favoriteIds: Set<Long> = emptySet(),
    val bookmarkedIds: Set<Long> = emptySet(),
    val anyLyricsIds: Set<Long> = emptySet(),
    val syncedLyricsIds: Set<Long> = emptySet(),
    val manualPlaylistTrackIds: Set<Long> = emptySet(),
    val nowEpochSec: Long = System.currentTimeMillis() / 1000L,
) {
    companion object {
        val EMPTY = RuleEvalContext()
    }
}

data class Collection(
    val id: String,
    val label: String,
    val rule: CollectionRule,
    val isSystem: Boolean = false,
    val sortOrder: Int = 0,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
    val excludeFromOthers: Boolean = false,
    val pinnedTrackIds: Set<Long> = emptySet(),
    val excludedTrackIds: Set<Long> = emptySet(),
) {
    fun matchesWithOverrides(track: Track, ctx: RuleEvalContext = RuleEvalContext.EMPTY): Boolean {
        if (id == CollectionRepository.ALL_ID) return true
        if (track.id in excludedTrackIds) return false
        if (track.id in pinnedTrackIds) return true
        return rule.matches(track, ctx)
    }

    val isParametric: Boolean
        get() = rule !is CollectionRule.Manual && rule !is CollectionRule.All && rule !is CollectionRule.Feed

    val isFeed: Boolean
        get() = rule is CollectionRule.Feed

    fun displayLabel(strings: ir.mariaplayer.i18n.AppStrings): String =
        if (id == CollectionRepository.ALL_ID && (label == "All" || label.isBlank())) {
            strings.allTabLabel
        } else {
            label
        }
}

sealed interface CollectionRule {
    fun matches(track: Track): Boolean = matches(track, RuleEvalContext.EMPTY)
    fun matches(track: Track, ctx: RuleEvalContext): Boolean

    object All : CollectionRule {
        override fun matches(track: Track, ctx: RuleEvalContext) = true
    }

    data class Manual(val trackIds: List<Long>) : CollectionRule {
        override fun matches(track: Track, ctx: RuleEvalContext) = track.id in trackIds
    }

    data class Feed(val feedId: String) : CollectionRule {
        override fun matches(track: Track, ctx: RuleEvalContext) = false
    }

    data class Duration(val minMs: Long? = null, val maxMs: Long? = null) : CollectionRule {
        override fun matches(track: Track, ctx: RuleEvalContext) =
            (minMs == null || track.durationMs >= minMs) &&
                (maxMs == null || track.durationMs <= maxMs)
    }

    data class Pattern(
        val pattern: String,
        val fields: Set<Field> = Field.entries.toSet(),
    ) : CollectionRule {
        enum class Field { Title, Artist, Album, Folder, Filename }

        override fun matches(track: Track, ctx: RuleEvalContext): Boolean {
            if (fields.isEmpty()) return false
            val re = compileRegex(pattern).getOrNull() ?: return false
            return fields.any { f ->
                val v = when (f) {
                    Field.Title -> track.title
                    Field.Artist -> track.artist ?: ""
                    Field.Album -> track.album ?: ""
                    Field.Folder -> track.folder
                    Field.Filename -> track.filename
                }
                re.containsMatchIn(v)
            }
        }
    }

    data class Bitrate(val minKbps: Int? = null, val maxKbps: Int? = null) : CollectionRule {
        override fun matches(track: Track, ctx: RuleEvalContext): Boolean {
            if (minKbps == null && maxKbps == null) return true
            if (track.bitrateKbps <= 0) return false
            return (minKbps == null || track.bitrateKbps >= minKbps) &&
                (maxKbps == null || track.bitrateKbps <= maxKbps)
        }
    }

    data class Format(val formats: Set<AudioFormat>) : CollectionRule {
        enum class AudioFormat { FLAC_LOSSLESS, MP3, AAC_M4A, OGG_OPUS, WAV, OTHER }

        override fun matches(track: Track, ctx: RuleEvalContext): Boolean {
            if (formats.isEmpty()) return true
            return detectAudioFormat(track) in formats
        }
    }

    data class Year(val minYear: Int? = null, val maxYear: Int? = null) : CollectionRule {
        override fun matches(track: Track, ctx: RuleEvalContext): Boolean {
            if (minYear == null && maxYear == null) return true
            if (track.year <= 0) return false
            return (minYear == null || track.year >= minYear) &&
                (maxYear == null || track.year <= maxYear)
        }
    }

    data class Genre(val pattern: String) : CollectionRule {
        override fun matches(track: Track, ctx: RuleEvalContext): Boolean {
            val g = track.genre.orEmpty()
            if (pattern.isBlank()) return g.isNotBlank()
            val re = compileRegex(pattern).getOrNull() ?: return false
            return re.containsMatchIn(g)
        }
    }

    data class Script(val scripts: Set<TextScript>) : CollectionRule {
        enum class TextScript { PERSIAN_ARABIC, LATIN, OTHER }

        override fun matches(track: Track, ctx: RuleEvalContext): Boolean {
            if (scripts.isEmpty()) return true
            val detected = detectScripts(track.title, track.artist)
            return detected.any { it in scripts }
        }
    }

    data class Folder(
        val folders: Set<String>,
        val exclude: Boolean = false,
    ) : CollectionRule {
        override fun matches(track: Track, ctx: RuleEvalContext): Boolean {
            if (folders.isEmpty()) return true
            val hit = track.folder in folders
            return if (exclude) !hit else hit
        }
    }

    data class TrackState(val kind: StateKind) : CollectionRule {
        enum class StateKind {
            UNPLAYED,
            MOST_PLAYED,
            HIGH_SKIP,
            IN_PROGRESS,
            HAS_LYRICS_SYNCED,
            HAS_ANY_LYRICS,
            NO_LYRICS,
            IS_FAVORITE,
            HAS_BOOKMARKS,
            MISSING_TAGS,
            UNORGANIZED,
            SINGLE_TRACK,
            RECENT_30_DAYS,
        }

        override fun matches(track: Track, ctx: RuleEvalContext): Boolean = when (kind) {
            StateKind.UNPLAYED -> track.id !in ctx.playedIds
            StateKind.MOST_PLAYED -> (ctx.playCounts[track.id] ?: 0) >= 3
            StateKind.HIGH_SKIP -> {
                val skips = ctx.skipCounts[track.id] ?: 0
                val plays = ctx.playCounts[track.id] ?: 0
                skips >= 2 && skips > plays
            }
            StateKind.IN_PROGRESS -> (ctx.savedPositions[track.id] ?: 0L) > 1_000L
            StateKind.HAS_LYRICS_SYNCED -> track.id in ctx.syncedLyricsIds
            StateKind.HAS_ANY_LYRICS -> track.id in ctx.anyLyricsIds
            StateKind.NO_LYRICS -> track.id !in ctx.anyLyricsIds
            StateKind.IS_FAVORITE -> track.id in ctx.favoriteIds
            StateKind.HAS_BOOKMARKS -> track.id in ctx.bookmarkedIds
            StateKind.MISSING_TAGS -> track.artist.isNullOrBlank() || track.album.isNullOrBlank()
            StateKind.UNORGANIZED -> track.id !in ctx.manualPlaylistTrackIds
            StateKind.SINGLE_TRACK -> track.album.isNullOrBlank() || track.trackNumber <= 0
            StateKind.RECENT_30_DAYS ->
                track.dateAddedSec > 0L && (ctx.nowEpochSec - track.dateAddedSec) in 0L..(30L * 86_400L)
        }
    }

    data class And(val rules: List<CollectionRule>) : CollectionRule {
        override fun matches(track: Track, ctx: RuleEvalContext) = rules.all { it.matches(track, ctx) }
    }

    data class Or(val rules: List<CollectionRule>) : CollectionRule {
        override fun matches(track: Track, ctx: RuleEvalContext) = rules.any { it.matches(track, ctx) }
    }

    data class Not(val rule: CollectionRule) : CollectionRule {
        override fun matches(track: Track, ctx: RuleEvalContext) = !rule.matches(track, ctx)
    }

    companion object {
        fun compileRegex(pattern: String): Result<Regex> =
            runCatching { Regex(pattern, RegexOption.IGNORE_CASE) }

        fun detectAudioFormat(track: Track): Format.AudioFormat {
            val mime = track.mimeType.lowercase()
            val ext = track.filename.substringAfterLast('.', "").lowercase()
            return when {
                "flac" in mime || ext == "flac" || "alac" in mime || ext == "alac" ->
                    Format.AudioFormat.FLAC_LOSSLESS
                "wav" in mime || "wave" in mime || ext == "wav" ->
                    Format.AudioFormat.WAV
                "mpeg" in mime || "mp3" in mime || ext == "mp3" ->
                    Format.AudioFormat.MP3
                "mp4" in mime || "aac" in mime || ext in setOf("m4a", "aac", "mp4") ->
                    Format.AudioFormat.AAC_M4A
                "ogg" in mime || "opus" in mime || "vorbis" in mime || ext in setOf("ogg", "opus", "oga") ->
                    Format.AudioFormat.OGG_OPUS
                else -> Format.AudioFormat.OTHER
            }
        }

        fun detectScripts(title: String, artist: String?): Set<Script.TextScript> {
            val out = HashSet<Script.TextScript>(2)
            val combined = if (artist.isNullOrBlank()) title else "$title $artist"
            for (ch in combined) {
                if (!ch.isLetter()) continue
                val code = ch.code
                when {
                    code in 0x0600..0x06FF || code in 0x0750..0x077F ||
                        code in 0xFB50..0xFDFF || code in 0xFE70..0xFEFF ->
                        out += Script.TextScript.PERSIAN_ARABIC
                    code in 0x0041..0x005A || code in 0x0061..0x007A ||
                        code in 0x00C0..0x024F ->
                        out += Script.TextScript.LATIN
                    else ->
                        out += Script.TextScript.OTHER
                }
            }
            return out
        }
    }
}

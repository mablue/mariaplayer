package ir.mariaplayer.data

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
    fun matchesWithOverrides(track: Track): Boolean {
        if (id == CollectionRepository.ALL_ID) return true
        if (track.id in excludedTrackIds) return false
        if (track.id in pinnedTrackIds) return true
        return rule.matches(track)
    }

    val isParametric: Boolean
        get() = rule !is CollectionRule.Manual && rule !is CollectionRule.All

    fun displayLabel(strings: ir.mariaplayer.i18n.AppStrings): String =
        if (id == CollectionRepository.ALL_ID && (label == "All" || label.isBlank())) {
            strings.allTabLabel
        } else {
            label
        }
}

sealed interface CollectionRule {
    fun matches(track: Track): Boolean

    object All : CollectionRule {
        override fun matches(track: Track) = true
    }

    data class Manual(val trackIds: List<Long>) : CollectionRule {
        override fun matches(track: Track) = track.id in trackIds
    }

    data class Duration(val minMs: Long? = null, val maxMs: Long? = null) : CollectionRule {
        override fun matches(track: Track) =
            (minMs == null || track.durationMs >= minMs) &&
            (maxMs == null || track.durationMs <= maxMs)
    }

    data class Pattern(
        val pattern: String,
        val fields: Set<Field> = Field.entries.toSet(),
    ) : CollectionRule {
        enum class Field { Title, Artist, Album, Folder, Filename }

        override fun matches(track: Track): Boolean {
            val re = try {
                Regex(pattern, RegexOption.IGNORE_CASE)
            } catch (_: Exception) {
                return false
            }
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

    data class And(val rules: List<CollectionRule>) : CollectionRule {
        override fun matches(track: Track) = rules.all { it.matches(track) }
    }

    data class Or(val rules: List<CollectionRule>) : CollectionRule {
        override fun matches(track: Track) = rules.any { it.matches(track) }
    }

    data class Not(val rule: CollectionRule) : CollectionRule {
        override fun matches(track: Track) = !rule.matches(track)
    }
}

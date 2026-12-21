package com.henriquesebastiao.downtify.core.model

import java.text.Normalizer

/**
 * A stable key for matching artist name variants that should share one page.
 *
 * NFKD-normalize, drop combining marks, casefold, collapse non-alphanumeric runs
 * to a single space, and trim. "Arcángel" and "Arcangel" both become "arcangel".
 */
fun artistMergeKey(name: String): String {
    val normalized = Normalizer.normalize(name, Normalizer.Form.NFKD)
    val noMarks = COMBINING_MARKS.replace(normalized, "")
    val folded = noMarks.lowercase()
    return NON_ALPHANUMERIC.replace(folded, " ").trim()
}

private val COMBINING_MARKS = Regex("""\p{Mn}+""")
private val NON_ALPHANUMERIC = Regex("""[^\p{L}\p{N}]+""")

/** The album artist used for compilations; never folded with anything else. */
const val VARIOUS_ARTISTS = "Various Artists"

/** Normalized key for [VARIOUS_ARTISTS]. */
val variousArtistsKey: String = artistMergeKey(VARIOUS_ARTISTS)

/**
 * The result of folding artist aliases into canonical pages.
 *
 * @param canonicalIdByAlias Every artist id (canonical or alias) → its canonical id.
 * @param displayNameByCanonicalId Canonical id → the chosen display name.
 * @param aliasNameById Alias id → its original spelling before folding.
 */
data class ArtistFold(
    private val canonicalIdByAlias: Map<String, String>,
    private val displayNameByCanonicalId: Map<String, String>,
    private val aliasNameById: Map<String, String> = emptyMap(),
) {
    fun canonicalId(artistId: String): String = canonicalIdByAlias[artistId] ?: artistId

    fun displayName(artistId: String): String = displayNameByCanonicalId[canonicalId(artistId)] ?: ""

    fun aliasesOf(canonicalId: String): Set<String> =
        canonicalIdByAlias.filterValues { it == canonicalId }.keys - canonicalId

    fun aliasName(aliasId: String): String = aliasNameById[aliasId] ?: ""

    fun aliasNamesOf(canonicalId: String): List<String> =
        aliasesOf(canonicalId).map { aliasName(it) }.filter { it.isNotEmpty() }

    /** Whether both ids belong to the same fold group. */
    fun sameGroup(artistId: String, otherId: String): Boolean = canonicalId(artistId) == canonicalId(otherId)

    fun isLoved(artistId: String, lovedIds: Set<String>): Boolean {
        if (artistId.isEmpty()) return false
        val canonical = canonicalId(artistId)
        return lovedIds.any { canonicalId(it) == canonical }
    }

    companion object {
        val Empty = ArtistFold(emptyMap(), emptyMap())

        fun of(artists: List<Artist>): ArtistFold = foldArtists(artists).second
    }
}

/**
 * Folds artists whose [artistMergeKey] matches exactly. Distinct acts whose
 * normalized keys differ are never merged.
 *
 * Canonical display-name rule: most tracks → most albums → prefer the
 * diacritic/original spelling → lexicographic. "Various Artists" is never folded.
 */
fun foldArtists(artists: List<Artist>): Pair<List<Artist>, ArtistFold> {
    val groups = artists.groupBy { artistMergeKey(it.name) }
    val canonicalIdByAlias = mutableMapOf<String, String>()
    val displayNameByCanonicalId = mutableMapOf<String, String>()
    val aliasNameById = mutableMapOf<String, String>()
    val folded = mutableListOf<Artist>()

    groups.forEach { (key, group) ->
        if (key == variousArtistsKey) {
            group.forEach { artist ->
                canonicalIdByAlias[artist.id] = artist.id
                displayNameByCanonicalId[artist.id] = artist.name
                aliasNameById[artist.id] = artist.name
                folded += artist
            }
            return@forEach
        }
        val canonical = group.maxWithOrNull(canonicalArtistComparator) ?: group.first()
        group.forEach { artist ->
            canonicalIdByAlias[artist.id] = canonical.id
            if (artist.id != canonical.id) {
                aliasNameById[artist.id] = artist.name
            }
        }
        displayNameByCanonicalId[canonical.id] = canonical.name

        val mergedAlbums = group
            .flatMap { it.albums }
            .distinctBy { it.id }
            .sortedWith(albumsNewestFirst)
        val mergedTracks = group
            .flatMap { it.tracks }
            .distinctBy { it.id }
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.displayTitle })
        folded += canonical.copy(albums = mergedAlbums, tracks = mergedTracks)
    }

    return folded to ArtistFold(canonicalIdByAlias, displayNameByCanonicalId, aliasNameById)
}

private val canonicalArtistComparator =
    compareBy<Artist> { it.tracks.size }
        .thenBy { it.albums.size }
        .thenBy { hasDiacritic(it.name) }
        .thenByDescending { it.name }

private fun hasDiacritic(name: String): Boolean =
    COMBINING_MARKS.containsMatchIn(Normalizer.normalize(name, Normalizer.Form.NFKD))

private val albumsNewestFirst =
    compareByDescending<Album> { it.year }
        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title }

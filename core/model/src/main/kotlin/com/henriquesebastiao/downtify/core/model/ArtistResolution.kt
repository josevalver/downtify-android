package com.henriquesebastiao.downtify.core.model

/**
 * One artist that a track's "Go to artist" action can lead to.
 * [artistId] is null for guests who own no tracks in the library: they render as plain text.
 */
data class ResolvedArtist(val name: String, val artistId: String?)

private const val VARIOUS_ARTISTS = "various artists"

/**
 * Resolves the owner artist plus every distinct credited artist that has a library page.
 * Guests without a page are included as plain-text entries; "Various Artists" is skipped.
 * Matching is casefolded so casing differences between [Track.artists] and [Artist.name] are ignored.
 *
 * @param artistByName casefolded artist name → page-owning artist (usually [LibrarySnapshot.artistsByName]).
 */
fun Track.resolveArtists(artistByName: Map<String, Artist>): List<ResolvedArtist> {
    if (artistId.isEmpty()) return emptyList()

    val ownerName = artistByName.values.firstOrNull { it.id == artistId }?.name ?: displayArtist
    val result = mutableListOf(ResolvedArtist(ownerName, artistId))
    val seen = mutableSetOf(artistId)

    artists
        .asSequence()
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .map { it.lowercase() to it }
        .distinctBy { it.first }
        .forEach { (key, originalName) ->
            if (key == VARIOUS_ARTISTS) return@forEach
            val artist = artistByName[key]
            if (artist == null || artist.id !in seen) {
                result.add(ResolvedArtist(artist?.name ?: originalName, artist?.id))
                artist?.id?.let { seen.add(it) }
            }
        }

    return result
}

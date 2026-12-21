package com.henriquesebastiao.downtify.core.model

/**
 * One artist that a track's "Go to artist" action can lead to.
 * [artistId] is null for guests who own no tracks in the library: they render as plain text.
 */
data class ResolvedArtist(val name: String, val artistId: String?)

/**
 * Resolves the owner artist plus every distinct credited artist that has a library page.
 * Guests without a page are included as plain-text entries; "Various Artists" is skipped.
 * Matching uses [artistMergeKey] so casing, diacritics and punctuation differences between
 * [Track.artists] and [Artist.name] are ignored and aliases resolve to the canonical page.
 *
 * @param artistByName [artistMergeKey] of the artist name → page-owning artist
 * (usually [LibrarySnapshot.artistsByName]).
 */
fun Track.resolveArtists(artistByName: Map<String, Artist>): List<ResolvedArtist> {
    if (artistId.isEmpty()) return emptyList()

    val ownerKey = artistMergeKey(displayArtist)
    val ownerArtist = artistByName[ownerKey]
    val ownerId = ownerArtist?.id ?: artistId
    val ownerName = ownerArtist?.name ?: displayArtist
    val result = mutableListOf(ResolvedArtist(ownerName, ownerId))
    val seen = mutableSetOf(ownerId)

    artists
        .asSequence()
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .map { artistMergeKey(it) to it }
        .distinctBy { it.first }
        .forEach { (key, originalName) ->
            if (key == variousArtistsKey) return@forEach
            val artist = artistByName[key]
            if (artist == null || artist.id !in seen) {
                result.add(ResolvedArtist(artist?.name ?: originalName, artist?.id))
                artist?.id?.let { seen.add(it) }
            }
        }

    return result
}

package com.henriquesebastiao.downtify.core.data.library

import com.henriquesebastiao.downtify.core.model.Album
import com.henriquesebastiao.downtify.core.model.Artist
import com.henriquesebastiao.downtify.core.model.ArtistFold
import com.henriquesebastiao.downtify.core.model.LibraryGrouping
import com.henriquesebastiao.downtify.core.model.RemoteSong
import com.henriquesebastiao.downtify.core.model.Track
import com.henriquesebastiao.downtify.core.model.artistMergeKey
import com.henriquesebastiao.downtify.core.model.foldArtists

/** The whole synced library, grouped once per change and shared by every screen. */
class LibrarySnapshot(val tracks: List<Track>) {
    val byId: Map<String, Track> = tracks.associateBy { it.id }
    val albums: List<Album> = LibraryGrouping.albums(tracks)
    private val rawArtists: List<Artist> = LibraryGrouping.rawArtists(tracks)
    private val foldedArtists: Pair<List<Artist>, ArtistFold> = foldArtists(rawArtists)
    private val ownerArtists: List<Artist> = foldedArtists.first

    /** Fold mapping and canonical display names for artist alias resolution. */
    val artistFold: ArtistFold = foldedArtists.second

    /** [artistMergeKey] of the artist name → page-owning artist. */
    val artistsByName: Map<String, Artist> =
        ownerArtists.associateBy { artistMergeKey(it.name) }
    val artists: List<Artist> = LibraryGrouping.artists(tracks, artistsByName)
    val albumsById: Map<String, Album> = albums.associateBy { it.id }

    /** Canonical ids and all alias ids resolve to the same folded [Artist]. */
    val artistsById: Map<String, Artist> = artists.flatMap { artist ->
        val aliases = artistFold.aliasesOf(artist.id)
        (listOf(artist.id) + aliases).map { it to artist }
    }.toMap()

    fun tracks(ids: List<String>): List<Track> = ids.mapNotNull(byId::get)

    /**
     * The library track behind a downloaded server song, matched by title
     * and artist. Files carry no id to compare against, so this is
     * best-effort: null when the sync hasn't caught up yet.
     */
    fun findSong(song: RemoteSong): Track? = findTrack(song.title, song.artist)

    /** Same match by plain title and artist (a playing stream, a queue row). */
    fun findTrack(title: String, artist: String): Track? {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) return null
        val cleanArtist = artist.trim()
        val titleKey = artistMergeKey(cleanTitle)
        val artistKey = artistMergeKey(cleanArtist)
        return tracks.firstOrNull { track ->
            artistMergeKey(track.displayTitle) == titleKey &&
                (cleanArtist.isEmpty() || artistMergeKey(track.displayArtist) == artistKey)
        }
    }

    val isEmpty: Boolean get() = tracks.isEmpty()

    companion object {
        val Empty = LibrarySnapshot(emptyList())
    }
}

package com.henriquesebastiao.downtify.core.data.library

import com.henriquesebastiao.downtify.core.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class LibrarySnapshotTest {

    private fun track(
        id: String,
        title: String = "Song $id",
        albumArtist: String = "Artist",
        artistId: String = "art-$id",
        artists: List<String> = listOf(albumArtist),
        albumId: String = "alb-$id",
    ) = Track(
        id = id,
        file = "$albumArtist - $title.flac",
        title = title,
        artist = albumArtist,
        artists = artists,
        album = "Album $id",
        albumArtist = albumArtist,
        albumId = albumId,
        artistId = artistId,
        trackNumber = 1,
        year = "2024",
        duration = 200.0,
        codec = "flac",
        bitrate = 900_000,
        sampleRate = 44_100,
        channels = 2,
        size = 1_000,
        added = 1,
        hasCover = true,
        playlists = emptyList(),
    )

    private val aliasedTracks = listOf(
        track("t1", albumArtist = "Arcángel", artistId = "a1", albumId = "alb-1"),
        track("t2", albumArtist = "Arcángel", artistId = "a1", albumId = "alb-1"),
        track("t3", albumArtist = "Arcangel", artistId = "a2", albumId = "alb-2"),
        track(
            "t4",
            albumArtist = "Other",
            artistId = "a3",
            artists = listOf("Other", "Arcangel"),
            albumId = "alb-3",
        ),
    )

    @Test
    fun `canonical and alias ids resolve to the same folded artist`() {
        val snapshot = LibrarySnapshot(aliasedTracks)

        val canonical = snapshot.artistsById["a1"]
        val alias = snapshot.artistsById["a2"]

        assertNotNull(canonical)
        assertSame(canonical, alias)
        assertEquals("Arcángel", canonical!!.name)
        assertEquals("a1", snapshot.artistFold.canonicalId("a1"))
        assertEquals("a1", snapshot.artistFold.canonicalId("a2"))
        assertEquals(setOf("arcangel", "other"), snapshot.artistsByName.keys)
        assertEquals("a1", snapshot.artistsByName.getValue("arcangel").id)
    }

    @Test
    fun `alias tracks are merged and credited tracks reach the canonical page`() {
        val snapshot = LibrarySnapshot(aliasedTracks)

        val canonical = snapshot.artistsById.getValue("a1")

        assertEquals(setOf("t1", "t2", "t3", "t4"), canonical.tracks.map { it.id }.toSet())
        assertEquals(setOf("a1", "a3"), snapshot.artists.map { it.id }.toSet())
    }

    @Test
    fun `loved status is group-wide across folded aliases`() {
        val snapshot = LibrarySnapshot(aliasedTracks)

        assertTrue(snapshot.artistFold.isLoved("a2", setOf("a1")))
        assertTrue(snapshot.artistFold.isLoved("a1", setOf("a2")))
        assertFalse(snapshot.artistFold.isLoved("a2", setOf("a3")))
    }

    @Test
    fun `findTrack matches after the same normalization as artist keys`() {
        val snapshot = LibrarySnapshot(
            listOf(
                track("t1", title = "Song: One", albumArtist = "Arcángel", artistId = "a1"),
                track("t2", title = "Thunder", albumArtist = "AC/DC", artistId = "a2"),
            ),
        )

        assertEquals("t1", snapshot.findTrack("  song one ", "arcangel")?.id)
        assertEquals("t1", snapshot.findTrack("SONG ONE", "ARCÁNGEL")?.id)
        assertEquals("t2", snapshot.findTrack("thunder", "ac dc")?.id)
        assertNull(snapshot.findTrack("song one", "ac dc"))
        assertNull(snapshot.findTrack("song one", "someone else"))
        assertNull(snapshot.findTrack("", "arcangel"))
    }
}

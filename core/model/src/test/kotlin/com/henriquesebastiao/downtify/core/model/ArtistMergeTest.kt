package com.henriquesebastiao.downtify.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtistMergeTest {

    private fun artist(id: String, name: String, trackCount: Int = 0, albumCount: Int = 0) = Artist(
        id = id,
        name = name,
        albums = List(albumCount) { index ->
            Album("$id-album-$index", "Album $index", name, id, "2024", emptyList(), 0)
        },
        tracks = List(trackCount) { index ->
            track("$id-track-$index", albumArtist = name, artistId = id)
        },
    )

    @Test
    fun `merge key ignores case, diacritics and punctuation runs`() {
        assertEquals("arcangel", artistMergeKey("Arcángel"))
        assertEquals("arcangel", artistMergeKey("ARCANGEL"))
        assertEquals("arcangel", artistMergeKey("  arcangel  "))
        assertEquals("ac dc", artistMergeKey("AC/DC"))
        assertEquals("ac dc", artistMergeKey("ac.dc"))
        assertEquals("the dream", artistMergeKey("The-Dream"))
        assertEquals("bjork", artistMergeKey("Björk"))
    }

    @Test
    fun `merge key keeps distinct names distinct`() {
        assertNotEquals(artistMergeKey("Arcangel"), artistMergeKey("Arc angels"))
        assertNotEquals(artistMergeKey("A.B"), artistMergeKey("AB"))
        assertNotEquals(artistMergeKey("The Weeknd"), artistMergeKey("Weeknd"))
    }

    @Test
    fun `only exactly equal keys fold together`() {
        val artists = listOf(
            artist("a1", "Arcangel", trackCount = 1),
            artist("a2", "Arcángel", trackCount = 3),
            artist("a3", "Arc angels", trackCount = 1),
        )

        val (folded, fold) = foldArtists(artists)

        assertEquals(listOf("a2", "a3"), folded.map { it.id }.sorted())
        assertEquals("a2", fold.canonicalId("a1"))
        assertEquals("a2", fold.canonicalId("a2"))
        assertEquals("a3", fold.canonicalId("a3"))
        assertEquals(setOf("a1"), fold.aliasesOf("a2"))
    }

    @Test
    fun `various artists is never folded`() {
        val artists = listOf(
            artist("va1", "Various Artists", trackCount = 2),
            artist("va2", "Various Artists", trackCount = 5),
            artist("a1", "Arcangel", trackCount = 1),
            artist("a2", "Arcángel", trackCount = 1),
        )

        val (folded, fold) = foldArtists(artists)

        val various = folded.filter { it.id.startsWith("va") }
        assertEquals(listOf("va1", "va2"), various.map { it.id })
        assertEquals("va1", fold.canonicalId("va1"))
        assertEquals("va2", fold.canonicalId("va2"))
        assertTrue(fold.aliasesOf("va1").isEmpty())
        assertTrue(fold.aliasesOf("va2").isEmpty())
        assertFalse(fold.sameGroup("va1", "va2"))
        // Normal variants still fold.
        assertEquals(1, folded.count { it.name == "Arcangel" || it.name == "Arcángel" })
        assertEquals(fold.canonicalId("a1"), fold.canonicalId("a2"))
    }

    @Test
    fun `canonical name prefers the spelling with the most tracks`() {
        val artists = listOf(
            artist("plain", "Arcangel", trackCount = 1, albumCount = 3),
            artist("accented", "Arcángel", trackCount = 2, albumCount = 1),
        )

        val (folded, fold) = foldArtists(artists)

        assertEquals(listOf("accented"), folded.map { it.id })
        assertEquals("Arcángel", folded.single().name)
        assertEquals("Arcángel", fold.displayName("plain"))
    }

    @Test
    fun `canonical name breaks track ties by album count`() {
        val artists = listOf(
            artist("fewer", "Arcangel", trackCount = 2, albumCount = 1),
            artist("more", "Arcángel", trackCount = 2, albumCount = 2),
        )

        val (folded, fold) = foldArtists(artists)

        assertEquals(listOf("more"), folded.map { it.id })
        assertEquals("more", fold.canonicalId("fewer"))
    }

    @Test
    fun `canonical name prefers the diacritic spelling on equal counts`() {
        val artists = listOf(
            artist("plain", "Arcangel", trackCount = 2, albumCount = 1),
            artist("accented", "Arcángel", trackCount = 2, albumCount = 1),
        )

        val (folded, _) = foldArtists(artists)

        assertEquals("Arcángel", folded.single().name)
    }

    @Test
    fun `canonical name falls back to lexicographic order`() {
        val artists = listOf(
            artist("lower", "ac dc", trackCount = 1, albumCount = 1),
            artist("upper", "AC/DC", trackCount = 1, albumCount = 1),
        )

        val (folded, _) = foldArtists(artists)

        assertEquals("AC/DC", folded.single().name)
    }

    @Test
    fun `folded tracks and albums are merged without duplicates`() {
        val sharedAlbum = Album("shared", "Album", "Arcangel", "a1", "2024", emptyList(), 0)
        val a1 = Artist(
            "a1",
            "Arcangel",
            albums = listOf(sharedAlbum),
            tracks = listOf(track("t1", albumArtist = "Arcangel", artistId = "a1")),
        )
        val a2 = Artist(
            "a2",
            "Arcángel",
            albums = listOf(sharedAlbum.copy(artistId = "a2"), sharedAlbum.copy(id = "other")),
            tracks = listOf(
                track("t1", albumArtist = "Arcangel", artistId = "a1"),
                track("t2", albumArtist = "Arcángel", artistId = "a2"),
            ),
        )

        val (folded, _) = foldArtists(listOf(a1, a2))

        // a2 wins: its raw track count is 2 vs 1, and it has two albums.
        assertEquals(listOf("a2"), folded.map { it.id })
        assertEquals(listOf("t1", "t2"), folded.single().tracks.map { it.id })
        assertEquals(setOf("shared", "other"), folded.single().albums.map { it.id }.toSet())
    }

    @Test
    fun `loved and current context checks use the whole fold group`() {
        val (_, fold) = foldArtists(
            listOf(
                artist("canonical", "Arcángel", trackCount = 2),
                artist("alias", "Arcangel", trackCount = 1),
            ),
        )

        assertTrue(fold.sameGroup("alias", "canonical"))
        assertTrue(fold.isLoved("alias", setOf("canonical")))
        assertTrue(fold.isLoved("canonical", setOf("alias")))
        assertFalse(fold.isLoved("canonical", setOf("other")))
        assertFalse(fold.isLoved("", setOf("canonical")))
    }
}

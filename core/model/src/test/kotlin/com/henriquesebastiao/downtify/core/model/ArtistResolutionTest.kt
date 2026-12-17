package com.henriquesebastiao.downtify.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class ArtistResolutionTest {

    @Test
    fun `single artist resolves to owner only`() {
        val track = track("1", albumArtist = "A", artistId = "a")
        val byName = mapOf("a" to Artist("a", "A", emptyList(), emptyList()))

        assertEquals(listOf(ResolvedArtist("A", "a")), track.resolveArtists(byName))
    }

    @Test
    fun `multiple artists include owner and credited page owners`() {
        val track = track("1", albumArtist = "A", artistId = "a", artists = listOf("A", "B"))
        val byName = mapOf(
            "a" to Artist("a", "A", emptyList(), emptyList()),
            "b" to Artist("b", "B", emptyList(), emptyList()),
        )

        assertEquals(
            listOf(ResolvedArtist("A", "a"), ResolvedArtist("B", "b")),
            track.resolveArtists(byName),
        )
    }

    @Test
    fun `guest artist without a page appears as plain text`() {
        val track = track("1", albumArtist = "A", artistId = "a", artists = listOf("A", "Guest"))
        val byName = mapOf("a" to Artist("a", "A", emptyList(), emptyList()))

        assertEquals(
            listOf(ResolvedArtist("A", "a"), ResolvedArtist("Guest", null)),
            track.resolveArtists(byName),
        )
    }

    @Test
    fun `various artists is skipped`() {
        val track = track(
            "1",
            albumArtist = "A",
            artistId = "a",
            artists = listOf("A", "Various Artists", "B"),
        )
        val byName = mapOf(
            "a" to Artist("a", "A", emptyList(), emptyList()),
            "b" to Artist("b", "B", emptyList(), emptyList()),
        )

        assertEquals(
            listOf(ResolvedArtist("A", "a"), ResolvedArtist("B", "b")),
            track.resolveArtists(byName),
        )
    }

    @Test
    fun `casefolded matching ignores casing differences`() {
        val track = track("1", albumArtist = "A", artistId = "a", artists = listOf("a", "B"))
        val byName = mapOf(
            "a" to Artist("a", "A Proper", emptyList(), emptyList()),
            "b" to Artist("b", "B", emptyList(), emptyList()),
        )

        assertEquals(
            listOf(ResolvedArtist("A Proper", "a"), ResolvedArtist("B", "b")),
            track.resolveArtists(byName),
        )
    }

    @Test
    fun `empty artistId returns empty list`() {
        val track = track("1", albumArtist = "", artistId = "")
        assertEquals(emptyList<ResolvedArtist>(), track.resolveArtists(emptyMap()))
    }
}

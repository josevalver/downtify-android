package com.henriquesebastiao.downtify.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class SongVersionsTest {

    private fun remoteSong(
        id: String,
        title: String,
        artists: List<String> = listOf("Artist"),
        album: String = "Album",
    ) = RemoteSong(
        id = id,
        title = title,
        artists = artists,
        album = album,
        coverUrl = "",
        durationSeconds = 200,
        url = "https://music.youtube.com/watch?v=$id",
        source = CatalogSource.YouTube,
        previewUrl = "",
        year = "2024",
        raw = "{}",
    )

    private fun libraryTrack(
        id: String,
        title: String,
        albumArtist: String = "Artist",
        artists: List<String>? = null,
    ) = track(
        id = id,
        title = title,
        albumArtist = albumArtist,
        artists = artists ?: listOf(albumArtist),
    )

    @Test
    fun `same base song with different version qualifiers share a key`() {
        val base = remoteSong("s1", "Believe")
        val variants = listOf(
            remoteSong("s2", "Believe (Radio Edit)"),
            remoteSong("s3", "Believe - Radio Edit"),
            remoteSong("s4", "Believe [Live]"),
            remoteSong("s5", "Believe - Live at Wembley"),
            remoteSong("s6", "Believe (Acoustic)"),
            remoteSong("s7", "Believe (Acoustic Version)"),
            remoteSong("s8", "Believe (Unplugged)"),
            remoteSong("s9", "Believe (Demo)"),
            remoteSong("s10", "Believe (Remix)"),
            remoteSong("s11", "Believe (8D Remix)"),
            remoteSong("s12", "Believe - Extended Mix"),
            remoteSong("s13", "Believe (Mono)"),
            remoteSong("s14", "Believe (Stereo)"),
            remoteSong("s15", "Believe (Remastered)"),
            remoteSong("s16", "Believe (2021 Remaster)"),
            remoteSong("s17", "Believe - 2021 Remaster"),
            remoteSong("s18", "Believe (Deluxe)"),
            remoteSong("s19", "Believe (From 'The Movie' Soundtrack)"),
            remoteSong("s20", "Believe (Bonus Track)"),
            remoteSong("s21", "Believe (Edit)"),
            remoteSong("s22", "Believe (Single Version)"),
            remoteSong("s23", "Believe (Album Version)"),
        )
        val baseKey = base.versionKey()
        variants.forEach { assertEquals(it.title, baseKey, it.versionKey()) }
    }

    @Test
    fun `different base songs keep different keys`() {
        assertNotEquals(
            remoteSong("a", "Believe").versionKey(),
            remoteSong("b", "Make Me Believe").versionKey(),
        )
        assertNotEquals(
            remoteSong("a", "Believe", artists = listOf("A")).versionKey(),
            remoteSong("b", "Believe", artists = listOf("B")).versionKey(),
        )
    }

    @Test
    fun `stacks of qualifiers are stripped together`() {
        val key = remoteSong("a", "Believe (Radio Edit) [2021 Remaster] - Live").versionKey()
        assertEquals(remoteSong("b", "Believe").versionKey(), key)
    }

    @Test
    fun `intro outro interlude skit and untitled keep their original title when stripped empty`() {
        listOf("Intro", "Outro", "Interlude", "Skit", "Untitled").forEach { title ->
            val withQualifier = remoteSong("a", "$title (Live)")
            val original = remoteSong("b", title)
            assertEquals(title, original.versionKey(), withQualifier.versionKey())
        }
    }

    @Test
    fun `featured artists are stripped from both artist and title`() {
        val noFeat = remoteSong("a", "Believe", artists = listOf("A"))
        val featTitle = remoteSong("b", "Believe (feat. B)", artists = listOf("A"))
        val featArtist = remoteSong("c", "Believe", artists = listOf("A feat. B"))
        val featDash = remoteSong("d", "Believe - feat. B", artists = listOf("A"))
        val featBoth = remoteSong("e", "Believe (ft. B)", artists = listOf("A feat. B"))

        val expected = noFeat.versionKey()
        assertEquals(expected, featTitle.versionKey())
        assertEquals(expected, featArtist.versionKey())
        assertEquals(expected, featDash.versionKey())
        assertEquals(expected, featBoth.versionKey())
    }

    @Test
    fun `feat chains are handled`() {
        val expected = remoteSong("a", "Song", artists = listOf("A")).versionKey()
        val chained = remoteSong(
            "b",
            "Song (feat. B) [feat. C Remix]",
            artists = listOf("A feat. B ft. C"),
        )
        assertEquals(expected, chained.versionKey())
    }

    @Test
    fun `artist splitting keeps the lead artist`() {
        val solo = remoteSong("a", "Song", artists = listOf("A"))
        val duo = remoteSong("b", "Song", artists = listOf("A, B"))
        val ampersand = remoteSong("c", "Song", artists = listOf("A & B"))
        val semicolon = remoteSong("d", "Song", artists = listOf("A; B"))

        val expected = solo.versionKey()
        assertEquals(expected, duo.versionKey())
        assertEquals(expected, ampersand.versionKey())
        assertEquals(expected, semicolon.versionKey())
    }

    @Test
    fun `case diacritics and punctuation are folded`() {
        val a = remoteSong("a", "Naïve", artists = listOf("K.D. Lang"))
        val b = remoteSong("b", "naive", artists = listOf("kd lang"))
        assertEquals(a.versionKey(), b.versionKey())
    }

    @Test
    fun `deduplicate against library tracks removes owned versions`() {
        val library = listOf(libraryTrack("t1", "Believe (Radio Edit)"))
        val incoming = listOf(
            remoteSong("s1", "Believe (Radio Edit)"),
            remoteSong("s2", "Believe (Live)"),
            remoteSong("s3", "Another Song"),
        )

        val (new, claimed) = incoming.deduplicateByVersionKey(library)

        assertEquals(listOf(incoming[2]), new)
        assertEquals(1, new.size)
        assertEquals(2, claimed.size)
    }

    @Test
    fun `deduplicate returns empty and claimed set unchanged when everything is owned`() {
        val library = listOf(libraryTrack("t1", "Believe"))
        val incoming = listOf(remoteSong("s1", "Believe (Live)"))

        val (new, claimed) = incoming.deduplicateByVersionKey(library)

        assertEquals(emptyList<RemoteSong>(), new)
        assertEquals(setOf(incoming.single().versionKey()), claimed)
    }

    @Test
    fun `deduplicate claims top songs first then skips them in albums`() {
        val library = emptyList<Track>()
        val topSongs = listOf(
            remoteSong("top1", "Believe (Radio Edit)"),
            remoteSong("top2", "Another Song"),
        )
        val albumTracks = listOf(
            remoteSong("alb1", "Believe (Live)"),
            remoteSong("alb2", "Third Song"),
        )

        val (top, claimedAfterTop) = topSongs.deduplicateByVersionKey(library)
        val (album, claimedAfterAlbum) = albumTracks.deduplicateByVersionKey(emptyList(), claimedAfterTop)

        assertEquals(topSongs, top)
        assertEquals(listOf(albumTracks[1]), album)
        assertEquals(3, claimedAfterAlbum.size)
    }

    @Test
    fun `track version key uses display title and display artists`() {
        val trk = track(
            id = "t1",
            title = "",
            albumArtist = "Artist",
            artists = listOf("Artist feat. Guest"),
        )
        assertEquals(
            remoteSong("x", "Artist feat Guest", artists = listOf("Artist")).versionKey(),
            trk.versionKey(),
        )
    }
}

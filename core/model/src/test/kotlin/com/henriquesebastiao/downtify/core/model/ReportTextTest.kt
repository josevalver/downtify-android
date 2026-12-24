package com.henriquesebastiao.downtify.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReportTextTest {

    @Test
    fun allFieldsAreIncluded() {
        val track = track(
            id = "track-42",
            title = "Test Song",
            album = "Test Album",
            albumArtist = "Test Artist",
        )
        val text = buildReportText(track, "Wrong song", "http://192.168.1.20:8000", "admin")
        assertTrue(text.startsWith("Downtify report: Wrong song"))
        assertTrue(text.contains("Track: Test Song — Test Artist"))
        assertTrue(text.contains("Album: Test Album"))
        assertTrue(text.contains("File: Test Artist - Test Song.flac"))
        assertTrue(text.contains("Track ID: track-42"))
        assertTrue(text.contains("Server: http://192.168.1.20:8000"))
        assertTrue(text.contains("User: admin"))
    }

    @Test
    fun blankFieldsAreSkippedGracefully() {
        val track = Track(
            id = "t1",
            file = "/music/song.mp3",
            title = "",
            artist = "",
            artists = emptyList(),
            album = "",
            albumArtist = "",
            albumId = "",
            artistId = "",
            trackNumber = 0,
            year = "",
            duration = 0.0,
            codec = "mp3",
            bitrate = 0,
            sampleRate = 0,
            channels = 0,
            size = 0L,
            added = 0L,
            hasCover = false,
            playlists = emptyList(),
        )
        val text = buildReportText(track, "Other", null, null)
        assertTrue(text.contains("Track: song — "))
        assertFalse(text.contains("Album:"))
        assertFalse(text.contains("Server:"))
        assertFalse(text.contains("User:"))
        assertTrue(text.contains("File: /music/song.mp3"))
    }

    @Test
    fun fallsBackToAlbumArtistWhenArtistIsBlank() {
        val track = track(id = "t2", title = "Title", albumArtist = "Band")
            .copy(artist = "")
        val text = buildReportText(track, "Wrong lyrics", "", "")
        assertTrue(text.contains("Track: Title — Band"))
    }

    @Test
    fun noteIsIncludedWhenPresentAndOmittedWhenBlank() {
        val track = track(id = "t3", title = "Title", albumArtist = "Artist")
        val withNote = buildReportText(track, "Other", null, null, note = "It plays the radio edit.")
        assertTrue(withNote.contains("Note: It plays the radio edit."))
        val blankNote = buildReportText(track, "Other", null, null, note = "")
        assertFalse(blankNote.contains("Note:"))
        val whitespaceNote = buildReportText(track, "Other", null, null, note = "   ")
        assertFalse(whitespaceNote.contains("Note:"))
    }
}

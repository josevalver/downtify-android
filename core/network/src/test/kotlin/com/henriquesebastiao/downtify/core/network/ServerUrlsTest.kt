package com.henriquesebastiao.downtify.core.network

import org.junit.Assert.assertEquals
import org.junit.Test

class ServerUrlsTest {

    @Test
    fun `artistPhoto builds device-token route and encodes the name`() {
        assertEquals(
            "http://server/api/v1/artists/Artist%20Name/photo?v=7",
            ServerUrls.artistPhoto("http://server", "Artist Name", "7"),
        )
    }

    @Test
    fun `artistPhoto omits version when zero or null`() {
        assertEquals(
            "http://server/api/v1/artists/Artist/photo",
            ServerUrls.artistPhoto("http://server", "Artist", "0"),
        )
        assertEquals(
            "http://server/api/v1/artists/Artist/photo",
            ServerUrls.artistPhoto("http://server", "Artist", null),
        )
    }

    @Test
    fun `artistPhoto handles reverse proxy base path`() {
        assertEquals(
            "https://music.example/downtify/api/v1/artists/Judeline/photo?v=3",
            ServerUrls.artistPhoto("https://music.example/downtify", "Judeline", "3"),
        )
    }
}

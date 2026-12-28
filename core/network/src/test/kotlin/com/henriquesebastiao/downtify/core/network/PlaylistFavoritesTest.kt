package com.henriquesebastiao.downtify.core.network

import com.henriquesebastiao.downtify.core.network.dto.PlaylistDto
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistFavoritesTest {
    @Test
    fun olderServerKeepsCanonicalNameAndDoesNotOfferUnsupportedAction() {
        val playlist = Json.decodeFromString<PlaylistDto>("""{"name":"Source playlist"}""").toModel()
        assertEquals("Source playlist", playlist.title)
        assertFalse(playlist.favorite)
        assertFalse(playlist.favoriteSupported)
    }

    @Test
    fun aliasNeverChangesPlaylistIdentityOrTrackOrder() {
        val playlist = Json.decodeFromString<PlaylistDto>(
            """{"name":"Source playlist","display_name":"Road trip","favorite":true,"track_ids":["two","one"]}""",
        ).toModel()
        assertEquals("Source playlist", playlist.name)
        assertEquals("Road trip", playlist.title)
        assertEquals(listOf("two", "one"), playlist.trackIds)
        assertTrue(playlist.favorite)
        assertTrue(playlist.favoriteSupported)
    }

    @Test
    fun ownershipAndSharingFlagsAreParsedFromNewerServers() {
        val playlist = Json.decodeFromString<PlaylistDto>(
            """{
                "name":"Shared",
                "owner":"alice",
                "visibility":"shared",
                "mine":false,
                "shared_with_me":true,
                "can_edit_tracks":true,
                "count":7
            }""".replace(" ", ""),
        ).toModel()
        assertEquals("Shared", playlist.name)
        assertEquals("alice", playlist.owner)
        assertEquals("shared", playlist.visibility)
        assertFalse(playlist.mine)
        assertTrue(playlist.sharedWithMe)
        assertTrue(playlist.canEditTracks)
    }

    @Test
    fun missingOwnershipFieldsDefaultToOwnPrivatePlaylist() {
        val playlist = Json.decodeFromString<PlaylistDto>("""{"name":"Mine"}""").toModel()
        assertEquals("", playlist.owner)
        assertEquals("private", playlist.visibility)
        assertTrue(playlist.mine)
        assertFalse(playlist.sharedWithMe)
        assertFalse(playlist.canEditTracks)
    }

    @Test
    fun manualFlagIsParsedFromNewerServers() {
        val manual = Json.decodeFromString<PlaylistDto>(
            """{"name":"Hand-picked","manual":true}""",
        ).toModel()
        assertTrue(manual.manual)
        val imported = Json.decodeFromString<PlaylistDto>(
            """{"name":"Imported"}""",
        ).toModel()
        assertFalse(imported.manual)
    }
}

package com.henriquesebastiao.downtify.feature.playlistmenu

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.henriquesebastiao.downtify.R
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import com.henriquesebastiao.downtify.core.model.Capabilities
import com.henriquesebastiao.downtify.core.model.Playlist
import com.henriquesebastiao.downtify.feature.library.PlaylistItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@Config(qualifiers = "w411dp-h914dp")
@RunWith(AndroidJUnit4::class)
class PlaylistMenuSheetTest {

    @get:Rule
    val compose = createComposeRule()

    private fun ownManual() = PlaylistItem(
        playlist = Playlist(
            name = "My Mix",
            liked = false,
            cover = "",
            trackIds = listOf("t1"),
            manual = true,
            mine = true,
        ),
        title = "My Mix",
        count = 1,
        coverTrackId = null,
    )

    private fun otherUser() = PlaylistItem(
        playlist = Playlist(
            name = "Alice",
            liked = false,
            cover = "",
            trackIds = listOf("t2"),
            manual = true,
            mine = false,
            owner = "alice",
        ),
        title = "Alice",
        count = 1,
        coverTrackId = null,
    )

    private fun imported() = PlaylistItem(
        playlist = Playlist(
            name = "Downloads",
            liked = false,
            cover = "",
            trackIds = listOf("t3"),
            manual = false,
            mine = true,
        ),
        title = "Downloads",
        count = 1,
        coverTrackId = null,
    )

    @Test
    fun `own manual playlist shows favorite rename cover share and delete`() {
        compose.setContent {
            DowntifyTheme {
                PlaylistMenuSheet(
                    item = ownManual(),
                    isAdmin = false,
                    capabilities = Capabilities(playlistEditing = true, playlistDelete = true),
                    onOption = {},
                    onDismiss = {},
                )
            }
        }
        compose.onNodeWithText("Mark as favourite").assertExists()
        compose.onNodeWithText("Rename").assertExists()
        compose.onNodeWithText("Change cover").assertExists()
        compose.onNodeWithText("Share").assertExists()
        compose.onNodeWithText("Delete").assertExists()
        compose.onNodeWithText("Change owner").assertDoesNotExist()
    }

    @Test
    fun `other users playlist only offers favourite`() {
        compose.setContent {
            DowntifyTheme {
                PlaylistMenuSheet(
                    item = otherUser(),
                    isAdmin = false,
                    capabilities = Capabilities(playlistEditing = true, playlistDelete = true),
                    onOption = {},
                    onDismiss = {},
                )
            }
        }
        compose.onNodeWithText("Mark as favourite").assertExists()
        compose.onNodeWithText("Rename").assertDoesNotExist()
        compose.onNodeWithText("Delete").assertDoesNotExist()
        compose.onNodeWithText("Change cover").assertDoesNotExist()
    }

    @Test
    fun `liked row has no options`() {
        compose.setContent {
            DowntifyTheme {
                PlaylistMenuSheet(
                    item = PlaylistItem(null, "Liked songs", 0, null),
                    isAdmin = true,
                    capabilities = Capabilities(playlistEditing = true, playlistDelete = true),
                    onOption = {},
                    onDismiss = {},
                )
            }
        }
        compose.onNodeWithText("Rename").assertDoesNotExist()
        compose.onNodeWithText("Delete").assertDoesNotExist()
        compose.onNodeWithText("Change owner").assertDoesNotExist()
    }

    @Test
    fun `admin sees change owner on manual playlists`() {
        compose.setContent {
            DowntifyTheme {
                PlaylistMenuSheet(
                    item = ownManual(),
                    isAdmin = true,
                    capabilities = Capabilities(playlistEditing = true, playlistDelete = true),
                    onOption = {},
                    onDismiss = {},
                )
            }
        }
        compose.onNodeWithText("Change owner").assertExists()
    }

    @Test
    fun `imported playlists hide rename delete cover and share`() {
        compose.setContent {
            DowntifyTheme {
                PlaylistMenuSheet(
                    item = imported(),
                    isAdmin = true,
                    capabilities = Capabilities(playlistEditing = true, playlistDelete = true),
                    onOption = {},
                    onDismiss = {},
                )
            }
        }
        compose.onNodeWithText("Rename").assertDoesNotExist()
        compose.onNodeWithText("Delete").assertDoesNotExist()
        compose.onNodeWithText("Change cover").assertDoesNotExist()
        compose.onNodeWithText("Share").assertDoesNotExist()
    }

    @Test
    fun `server without capabilities hides editing options`() {
        compose.setContent {
            DowntifyTheme {
                PlaylistMenuSheet(
                    item = ownManual(),
                    isAdmin = true,
                    capabilities = Capabilities(),
                    onOption = {},
                    onDismiss = {},
                )
            }
        }
        compose.onNodeWithText("Rename").assertDoesNotExist()
        compose.onNodeWithText("Delete").assertDoesNotExist()
        compose.onNodeWithText("Change cover").assertDoesNotExist()
        compose.onNodeWithText("Share").assertDoesNotExist()
    }

    @Test
    fun `rename dialog calls back with the new name and shows error`() {
        val item = ownManual()
        var called: String? = null
        compose.setContent {
            DowntifyTheme {
                RenameDialogContent(
                    item = item,
                    error = "A playlist with that name already exists.",
                    onConfirm = { called = it },
                    onDismiss = {},
                )
            }
        }
        compose.onNodeWithText("New name").performTextInput("Road trip")
        compose.onNodeWithText("Confirm").performClick()
        assertEquals("Road trip", called)
        compose.onNodeWithText("A playlist with that name already exists.").assertExists()
    }

    @Test
    fun `delete dialog requires a confirmation click`() {
        val item = ownManual()
        var confirmed = false
        compose.setContent {
            DowntifyTheme {
                DeleteDialog(
                    item = item,
                    onConfirm = { confirmed = true },
                    onDismiss = {},
                )
            }
        }
        compose.onNodeWithText("Delete playlist?").assertIsDisplayed()
        compose.onNodeWithText("Cancel").assertExists()
        compose.onNodeWithText("Delete").performClick()
        assertTrue(confirmed)
    }

    @Test
    fun `change owner is hidden for non admins`() {
        val options = playlistMenuOptions(
            ownManual(),
            isAdmin = false,
            capabilities = Capabilities(playlistEditing = true, playlistDelete = true),
        )
        assertTrue(options.contains(PlaylistMenuOption.Rename))
        assertFalse(options.contains(PlaylistMenuOption.ChangeOwner))
    }
}

package com.henriquesebastiao.downtify.feature.library

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import com.henriquesebastiao.downtify.core.model.Playlist
import com.henriquesebastiao.downtify.ui.common.PreviewData
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@Config(qualifiers = "w411dp-h914dp")
@RunWith(AndroidJUnit4::class)
class LibraryPlaylistMenuTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `long pressing a playlist row opens the menu`() {
        val manual = Playlist(
            name = "Deep Focus",
            liked = false,
            cover = "",
            trackIds = listOf("t1"),
            manual = true,
            mine = true,
        )
        var longPressed: PlaylistItem? = null
        compose.setContent {
            DowntifyTheme {
                LibraryScreen(
                    state = LibraryUiState(
                        loading = false,
                        tab = LibraryTab.Playlists,
                        playlists = listOf(PlaylistItem(manual, manual.title, 1, "t1")),
                    ),
                    navigation = LibraryNavigation(),
                    onSelectTab = {},
                    onSort = {},
                    onToggleLayout = {},
                    onRefresh = {},
                    onPlaySong = {},
                    onPlaylistMenu = { longPressed = it },
                )
            }
        }
        compose.onNodeWithText("Deep Focus")
            .performSemanticsAction(SemanticsActions.OnLongClick) { it() }
        assertEquals("Deep Focus", longPressed?.playlist?.title)
    }
}

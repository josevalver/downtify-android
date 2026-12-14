package com.henriquesebastiao.downtify.feature.artist

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import com.henriquesebastiao.downtify.core.model.ArtistDiscover
import com.henriquesebastiao.downtify.core.model.CatalogSource
import com.henriquesebastiao.downtify.core.model.RemoteAlbum
import com.henriquesebastiao.downtify.core.model.RemoteSong
import com.henriquesebastiao.downtify.core.model.Track
import com.henriquesebastiao.downtify.ui.common.PreviewData
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@Config(qualifiers = "w360dp-h800dp")
@RunWith(AndroidJUnit4::class)
class ArtistScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val artist = PreviewData.artists.first()

    private val remoteSong = RemoteSong(
        id = "remote-song-id",
        title = "Remote Song",
        artists = listOf(artist.name),
        album = "Remote Album",
        coverUrl = "",
        durationSeconds = 200,
        url = "https://music.youtube.com/watch?v=remote_song",
        source = CatalogSource.YouTube,
        previewUrl = "",
        year = "",
        raw = "{}",
    )

    private val remoteAlbum = RemoteAlbum(
        id = "remote-album-id",
        title = "Remote Album",
        artist = artist.name,
        coverUrl = "",
        year = "2024",
        url = "https://music.youtube.com/browse/remote_album",
        releaseType = "Album",
    )

    private fun show(
        state: ArtistUiState,
        onDownloadAll: () -> Unit = {},
        onToggleLove: () -> Unit = {},
        onQueryChange: (String) -> Unit = {},
        onToggleShowAll: () -> Unit = {},
        onPlayVisible: (Int) -> Unit = {},
    ) {
        compose.setContent {
            DowntifyTheme {
                ArtistScreen(
                    state = state,
                    onBack = {},
                    onAlbum = {},
                    onOpenLink = {},
                    onSimilar = { _, _ -> },
                    onPlayVisible = onPlayVisible,
                    onPlayOrPause = {},
                    onShuffle = {},
                    onQueryChange = onQueryChange,
                    onToggleShowAll = onToggleShowAll,
                    onToggleLove = onToggleLove,
                    discoverActions = ArtistViewModel.DiscoverActions(),
                    onDownloadAll = onDownloadAll,
                )
            }
        }
    }

    @Test
    fun theMoreFromSectionShowsSongsAndAlbums() {
        val discover = ArtistDiscover(
            remoteName = artist.name,
            coverUrl = null,
            songs = listOf(remoteSong),
            albums = listOf(remoteAlbum),
        )
        val rows = listOf(DiscoverSongRow(remoteSong, job = null, isPlaying = false, isResolving = false))
        show(
            ArtistUiState(
                loading = false,
                artist = artist.copy(albums = emptyList(), tracks = emptyList()),
                songs = emptyList(),
                topSongs = emptyList(),
                discover = ArtistDiscoverState.Ready(discover, rows, emptyMap()),
            ),
        )
        compose.onNodeWithText("Remote Song").assertExists()
        compose.onNodeWithText("Remote Album").assertExists()
    }

    @Test
    fun theMoreFromSectionIsHiddenWhenNull() {
        show(
            ArtistUiState(
                loading = false,
                artist = artist.copy(albums = emptyList(), tracks = emptyList()),
                songs = emptyList(),
                topSongs = emptyList(),
                discover = null,
            ),
        )
        compose.onNodeWithText("More from").assertDoesNotExist()
    }

    @Test
    fun theMoreFromSectionShowsRetryWhenFailed() {
        show(
            ArtistUiState(
                loading = false,
                artist = artist.copy(albums = emptyList(), tracks = emptyList()),
                songs = emptyList(),
                topSongs = emptyList(),
                discover = ArtistDiscoverState.Failed(null),
            ),
        )
        compose.onNodeWithText("Try again").assertExists()
    }

    @Test
    fun downloadAllButtonShowsWhenSectionIsReady() {
        val discover = ArtistDiscover(
            remoteName = artist.name,
            coverUrl = null,
            songs = listOf(remoteSong),
            albums = listOf(remoteAlbum),
        )
        val rows = listOf(DiscoverSongRow(remoteSong, job = null, isPlaying = false, isResolving = false))
        show(
            ArtistUiState(
                loading = false,
                artist = artist.copy(albums = emptyList(), tracks = emptyList()),
                songs = emptyList(),
                topSongs = emptyList(),
                discover = ArtistDiscoverState.Ready(discover, rows, emptyMap()),
            ),
        )
        compose.onNodeWithContentDescription("Add artist").assertExists()
    }

    @Test
    fun downloadAllButtonFiresActionOnClick() {
        var fired = 0
        val discover = ArtistDiscover(
            remoteName = artist.name,
            coverUrl = null,
            songs = listOf(remoteSong),
            albums = emptyList(),
        )
        val rows = listOf(DiscoverSongRow(remoteSong, job = null, isPlaying = false, isResolving = false))
        show(
            ArtistUiState(
                loading = false,
                artist = artist.copy(albums = emptyList(), tracks = emptyList()),
                songs = emptyList(),
                topSongs = emptyList(),
                discover = ArtistDiscoverState.Ready(discover, rows, emptyMap()),
            ),
            onDownloadAll = { fired++ },
        )
        compose.onNodeWithContentDescription("Add artist").performClick()
        assertEquals(1, fired)
    }

    @Test
    fun downloadAllButtonIsHiddenWhenDiscoverIsNull() {
        show(
            ArtistUiState(
                loading = false,
                artist = artist.copy(albums = emptyList(), tracks = emptyList()),
                songs = emptyList(),
                topSongs = emptyList(),
                discover = null,
            ),
        )
        compose.onNodeWithContentDescription("Add artist").assertDoesNotExist()
    }

    @Test
    fun downloadAllButtonIsHiddenWhenDiscoverFailed() {
        show(
            ArtistUiState(
                loading = false,
                artist = artist.copy(albums = emptyList(), tracks = emptyList()),
                songs = emptyList(),
                topSongs = emptyList(),
                discover = ArtistDiscoverState.Failed(null),
            ),
        )
        compose.onNodeWithContentDescription("Add artist").assertDoesNotExist()
    }

    @Test
    fun downloadAllButtonShowsCheckWhenNothingIsMissing() {
        val discover = ArtistDiscover(
            remoteName = artist.name,
            coverUrl = null,
            songs = emptyList(),
            albums = emptyList(),
        )
        var fired = 0
        show(
            ArtistUiState(
                loading = false,
                artist = artist.copy(albums = emptyList(), tracks = emptyList()),
                songs = emptyList(),
                topSongs = emptyList(),
                discover = ArtistDiscoverState.Ready(discover, emptyList(), emptyMap()),
            ),
            onDownloadAll = { fired++ },
        )
        compose.onNodeWithContentDescription("Added to the server").assertExists()
        compose.onNodeWithContentDescription("Add artist").assertDoesNotExist()
        compose.onNodeWithContentDescription("Added to the server").performClick()
        assertEquals(0, fired)
    }

    @Test
    fun downloadAllButtonIsDisabledWhenBusy() {
        val discover = ArtistDiscover(
            remoteName = artist.name,
            coverUrl = null,
            songs = listOf(remoteSong),
            albums = emptyList(),
        )
        val rows = listOf(DiscoverSongRow(remoteSong, job = null, isPlaying = false, isResolving = false))
        var fired = 0
        show(
            ArtistUiState(
                loading = false,
                artist = artist.copy(albums = emptyList(), tracks = emptyList()),
                songs = emptyList(),
                topSongs = emptyList(),
                discover = ArtistDiscoverState.Ready(discover, rows, emptyMap()),
                discoverDownloadBusy = true,
            ),
            onDownloadAll = { fired++ },
        )
        compose.onNodeWithContentDescription("Add artist").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Add artist").performClick()
        assertEquals(0, fired)
    }

    @Test
    fun aRemoteSongOffersAddWhenNotInLibrary() {
        val discover = ArtistDiscover(
            remoteName = artist.name,
            coverUrl = null,
            songs = listOf(remoteSong),
            albums = emptyList(),
        )
        val rows = listOf(DiscoverSongRow(remoteSong, job = null, isPlaying = false, isResolving = false))
        show(
            ArtistUiState(
                loading = false,
                artist = artist.copy(albums = emptyList(), tracks = emptyList()),
                songs = emptyList(),
                topSongs = emptyList(),
                discover = ArtistDiscoverState.Ready(discover, rows, emptyMap()),
            ),
        )
        compose.onNodeWithContentDescription("More options for Remote Song").performClick()
        compose.onNodeWithText("Add Remote Song to the server").assertExists()
    }

    @Test
    fun theSearchBarFiltersSongs() {
        val tracks = artist.tracks
        show(
            ArtistUiState(
                loading = false,
                artist = artist.copy(albums = emptyList(), tracks = tracks),
                songs = tracks,
                topSongs = tracks,
                query = "Low",
            ),
        )
        compose.onNodeWithText("Low Tide").assertExists()
        compose.onNodeWithText("Undertow").assertDoesNotExist()
    }

    @Test
    fun theSearchBarFiresQueryChanges() {
        var query: String? = null
        show(
            ArtistUiState(
                loading = false,
                artist = artist.copy(albums = emptyList(), tracks = artist.tracks),
                songs = artist.tracks,
                topSongs = artist.tracks,
            ),
            onQueryChange = { query = it },
        )
        compose.onNodeWithText("Search this artist").performTextInput("Low")
        assertEquals("Low", query)
    }

    @Test
    fun theLoveButtonFiresActionOnClick() {
        var fired = 0
        show(
            ArtistUiState(
                loading = false,
                artist = artist.copy(albums = emptyList(), tracks = artist.tracks),
                songs = artist.tracks,
                topSongs = artist.tracks,
            ),
            onToggleLove = { fired++ },
        )
        compose.onNodeWithContentDescription("Love artist").performClick()
        assertEquals(1, fired)
    }

    @Test
    fun theLoveButtonShowsFilledWhenLoved() {
        show(
            ArtistUiState(
                loading = false,
                artist = artist.copy(albums = emptyList(), tracks = artist.tracks),
                songs = artist.tracks,
                topSongs = artist.tracks,
                isLoved = true,
            ),
        )
        compose.onNodeWithContentDescription("Unlove artist").assertExists()
    }

    @Test
    fun showsOnlyTop10SongsByDefault() {
        val many = (1..15).map { index ->
            Track(
                id = "t$index",
                file = "track-$index.flac",
                title = "Song $index",
                artist = artist.name,
                artists = listOf(artist.name),
                album = "Album",
                albumArtist = artist.name,
                albumId = "album",
                artistId = artist.id,
                trackNumber = index,
                year = "2024",
                duration = 200.0,
                codec = "flac",
                bitrate = 0,
                sampleRate = 0,
                channels = 2,
                size = 0,
                added = index.toLong(),
                hasCover = true,
                playlists = emptyList(),
            )
        }
        show(
            ArtistUiState(
                loading = false,
                artist = artist.copy(albums = emptyList(), tracks = many),
                songs = many,
                topSongs = many.take(10),
            ),
        )
        compose.onNodeWithText("Show all").assertExists()
    }

    @Test
    fun showAllToggleRevealsEverySong() {
        val many = (1..15).map { index ->
            Track(
                id = "t$index",
                file = "track-$index.flac",
                title = "Song $index",
                artist = artist.name,
                artists = listOf(artist.name),
                album = "Album",
                albumArtist = artist.name,
                albumId = "album",
                artistId = artist.id,
                trackNumber = index,
                year = "2024",
                duration = 200.0,
                codec = "flac",
                bitrate = 0,
                sampleRate = 0,
                channels = 2,
                size = 0,
                added = index.toLong(),
                hasCover = true,
                playlists = emptyList(),
            )
        }
        var toggled = 0
        show(
            ArtistUiState(
                loading = false,
                artist = artist.copy(albums = emptyList(), tracks = many),
                songs = many,
                topSongs = many.take(10),
            ),
            onToggleShowAll = { toggled++ },
        )
        compose.onNodeWithText("Show all").performClick()
        assertEquals(1, toggled)
    }

    @Test
    fun aVisibleSongMapsBackToTheFullListWhenPlayed() {
        val tracks = artist.tracks
        var played = -1
        show(
            ArtistUiState(
                loading = false,
                artist = artist.copy(albums = emptyList(), tracks = tracks),
                songs = tracks,
                topSongs = tracks,
            ),
            onPlayVisible = { played = it },
        )
        compose.onNodeWithText(artist.tracks[1].displayTitle).performClick()
        assertEquals(1, played)
    }
}

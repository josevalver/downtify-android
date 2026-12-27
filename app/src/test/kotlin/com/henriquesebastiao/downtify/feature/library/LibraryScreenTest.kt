package com.henriquesebastiao.downtify.feature.library

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.henriquesebastiao.downtify.core.data.settings.LibrarySort
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import com.henriquesebastiao.downtify.core.model.Playlist
import com.henriquesebastiao.downtify.core.model.Track
import com.henriquesebastiao.downtify.core.model.formatDuration
import com.henriquesebastiao.downtify.feature.artist.LocalArtistPicker
import com.henriquesebastiao.downtify.ui.common.PreviewData
import com.henriquesebastiao.downtify.ui.common.TrackActions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

// A phone-sized screen: the lazy list only composes what fits.
@Config(qualifiers = "w411dp-h914dp")
@RunWith(AndroidJUnit4::class)
class LibraryScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private fun songsState() = LibraryUiState(
        loading = false,
        tab = LibraryTab.Songs,
        songs = PreviewData.tracks,
    )

    @Test
    fun songsTabOffersShuffle() {
        var shuffled = false
        compose.setContent {
            DowntifyTheme {
                LibraryScreen(
                    state = songsState(),
                    navigation = LibraryNavigation(),
                    onSelectTab = {},
                    onSort = {},
                    onToggleLayout = {},
                    onRefresh = {},
                    onPlaySong = {},
                    onShuffle = { shuffled = true },
                )
            }
        }
        compose.onNodeWithText("Songs").assertIsSelected()
        compose.onNodeWithText("Shuffle").assertIsEnabled().performClick()
        assertEquals(true, shuffled)
    }

    @Test
    fun everyTabOffersShuffle() {
        var shuffled = 0
        var state by mutableStateOf(
            LibraryUiState(loading = false, tab = LibraryTab.Albums, albums = PreviewData.albums),
        )
        compose.setContent {
            DowntifyTheme {
                LibraryScreen(
                    state = state,
                    navigation = LibraryNavigation(),
                    onSelectTab = {},
                    onSort = {},
                    onToggleLayout = {},
                    onRefresh = {},
                    onPlaySong = {},
                    onShuffle = { shuffled++ },
                )
            }
        }
        compose.onNodeWithText("Shuffle").assertIsEnabled().performClick()
        assertEquals(1, shuffled)
        // Nothing to pick from: no shuffle.
        state = LibraryUiState(loading = false, tab = LibraryTab.Artists)
        compose.onNodeWithText("Shuffle").assertIsNotEnabled()
    }

    @Test
    fun theTabsSwitchTheLibrarysSection() {
        var picked: LibraryTab? = null
        compose.setContent {
            DowntifyTheme {
                LibraryScreen(
                    state = songsState(),
                    navigation = LibraryNavigation(),
                    onSelectTab = { picked = it },
                    onSort = {},
                    onToggleLayout = {},
                    onRefresh = {},
                    onPlaySong = {},
                )
            }
        }
        compose.onNodeWithText("Albums").assertIsNotSelected().performClick()
        assertEquals(LibraryTab.Albums, picked)
    }

    @Test
    fun trackMenuReportItemFiresOnReport() {
        val track = PreviewData.tracks.first()
        var reported: Track? = null
        compose.setContent {
            DowntifyTheme {
                LibraryScreen(
                    state = songsState(),
                    navigation = LibraryNavigation(),
                    onSelectTab = {},
                    onSort = {},
                    onToggleLayout = {},
                    onRefresh = {},
                    onPlaySong = {},
                    trackActions = TrackActions(
                        onReport = { reported = it },
                    ),
                )
            }
        }
        compose.onNodeWithContentDescription("More options for ${track.displayTitle}").performClick()
        compose.onNodeWithText("Report").performClick()
        assertEquals(track, reported)
    }

    @Test
    fun trackMenuChangeCoverItemFiresOnChangeCover() {
        val track = PreviewData.tracks.first()
        var changed: Track? = null
        compose.setContent {
            DowntifyTheme {
                LibraryScreen(
                    state = songsState(),
                    navigation = LibraryNavigation(),
                    onSelectTab = {},
                    onSort = {},
                    onToggleLayout = {},
                    onRefresh = {},
                    onPlaySong = {},
                    trackActions = TrackActions(
                        onChangeCover = { changed = it },
                    ),
                )
            }
        }
        compose.onNodeWithContentDescription("More options for ${track.displayTitle}").performClick()
        compose.onNodeWithText("Change cover").performClick()
        assertEquals(track, changed)
    }

    @Test
    fun trackCoverLongPressFiresChangeCover() {
        val track = PreviewData.tracks.first()
        var changed: Track? = null
        compose.setContent {
            DowntifyTheme {
                LibraryScreen(
                    state = songsState(),
                    navigation = LibraryNavigation(),
                    onSelectTab = {},
                    onSort = {},
                    onToggleLayout = {},
                    onRefresh = {},
                    onPlaySong = {},
                    trackActions = TrackActions(
                        onChangeCover = { changed = it },
                    ),
                )
            }
        }
        compose.onNodeWithTag("track-cover-${track.id}")
            .performSemanticsAction(SemanticsActions.OnLongClick) { it() }
        assertEquals(track, changed)
    }

    @Test
    fun trackCoverHasNoLongClickActionWhenChangeCoverIsUnavailable() {
        val track = PreviewData.tracks.first()
        compose.setContent {
            DowntifyTheme {
                LibraryScreen(
                    state = songsState(),
                    navigation = LibraryNavigation(),
                    onSelectTab = {},
                    onSort = {},
                    onToggleLayout = {},
                    onRefresh = {},
                    onPlaySong = {},
                )
            }
        }
        val node = compose.onNodeWithTag("track-cover-${track.id}").fetchSemanticsNode()
        assertFalse(node.config.contains(SemanticsActions.OnLongClick))
    }

    @Test
    fun trackCoverClickStillPlaysTheSong() {
        val track = PreviewData.tracks.first()
        var played: Int? = null
        compose.setContent {
            DowntifyTheme {
                LibraryScreen(
                    state = songsState(),
                    navigation = LibraryNavigation(),
                    onSelectTab = {},
                    onSort = {},
                    onToggleLayout = {},
                    onRefresh = {},
                    onPlaySong = { played = it },
                )
            }
        }
        compose.onNodeWithTag("track-cover-${track.id}").performClick()
        assertEquals(0, played)
    }

    @Test
    fun theSongsListIsCompactWithoutADurationLine() {
        compose.setContent {
            DowntifyTheme {
                LibraryScreen(
                    state = songsState(),
                    navigation = LibraryNavigation(),
                    onSelectTab = {},
                    onSort = {},
                    onToggleLayout = {},
                    onRefresh = {},
                    onPlaySong = {},
                )
            }
        }
        val track = PreviewData.tracks.first()
        compose.onNodeWithText(track.displayTitle).assertExists()
        compose.onNodeWithText(formatDuration(track.duration), useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun theSortSheetPicksASortAndFlipsTheOrder() {
        var sort: LibrarySort? = null
        var descending: Boolean? = null
        compose.setContent {
            DowntifyTheme {
                LibraryScreen(
                    state = songsState(),
                    navigation = LibraryNavigation(),
                    onSelectTab = {},
                    onSort = { sort = it },
                    onSortDescending = { descending = it },
                    onToggleLayout = {},
                    onRefresh = {},
                    onPlaySong = {},
                )
            }
        }
        compose.onNodeWithContentDescription("Sort by: Recently added").performClick()
        compose.onNodeWithText("Sort by").assertExists()
        // Recently added starts newest first: the card says so, and a tap flips it.
        compose.onNodeWithText("Descending").performClick()
        assertEquals(false, descending)
        compose.onNodeWithText("Artist").performClick()
        assertEquals(LibrarySort.Artist, sort)
    }

    @Test
    fun coversSwitchBetweenGridAndListFromAnIcon() {
        var toggled = false
        compose.setContent {
            DowntifyTheme {
                LibraryScreen(
                    state = LibraryUiState(loading = false, tab = LibraryTab.Albums, albums = PreviewData.albums),
                    navigation = LibraryNavigation(),
                    onSelectTab = {},
                    onSort = {},
                    onToggleLayout = { toggled = true },
                    onRefresh = {},
                    onPlaySong = {},
                )
            }
        }
        compose.onNodeWithContentDescription("Show as list").performClick()
        assertEquals(true, toggled)
        // Icons only: the sort's name is the button's description, not a label.
        compose.onNodeWithText("Recently added").assertDoesNotExist()
    }

    @Test
    fun sharedAndPublicPlaylistsShowOwnershipBadges() {
        val shared = Playlist(
            "Friends",
            liked = false,
            cover = "",
            trackIds = listOf("t2", "t7"),
            owner = "alice",
            visibility = "shared",
            mine = false,
            sharedWithMe = true,
        )
        val public = Playlist(
            "Public Mix",
            liked = false,
            cover = "",
            trackIds = listOf("t3"),
            owner = "bob",
            visibility = "public",
            mine = false,
        )
        compose.setContent {
            DowntifyTheme {
                LibraryScreen(
                    state = LibraryUiState(
                        loading = false,
                        tab = LibraryTab.Playlists,
                        playlists = listOf(
                            PlaylistItem(shared, shared.title, 2, "t2"),
                            PlaylistItem(public, public.title, 1, "t3"),
                        ),
                    ),
                    navigation = LibraryNavigation(),
                    onSelectTab = {},
                    onSort = {},
                    onToggleLayout = {},
                    onRefresh = {},
                    onPlaySong = {},
                )
            }
        }
        compose.onNodeWithText("Shared with you · by alice · 2 songs").assertExists()
        compose.onNodeWithText("Public · by bob · 1 song").assertExists()
    }

    @Test
    fun ownPlaylistsHideOwnershipBadge() {
        val own = PreviewData.playlists[0]
        compose.setContent {
            DowntifyTheme {
                LibraryScreen(
                    state = LibraryUiState(
                        loading = false,
                        tab = LibraryTab.Playlists,
                        playlists = listOf(PlaylistItem(own, own.title, 3, "t1")),
                    ),
                    navigation = LibraryNavigation(),
                    onSelectTab = {},
                    onSort = {},
                    onToggleLayout = {},
                    onRefresh = {},
                    onPlaySong = {},
                )
            }
        }
        compose.onNodeWithText("Shared with you").assertDoesNotExist()
        compose.onNodeWithText("Public").assertDoesNotExist()
        compose.onNodeWithText("3 songs").assertExists()
    }

    @Test
    fun artistsTabOffersALovedFilter() {
        var toggled = false
        compose.setContent {
            DowntifyTheme {
                LibraryScreen(
                    state = LibraryUiState(
                        loading = false,
                        tab = LibraryTab.Artists,
                        artists = PreviewData.artists,
                    ),
                    navigation = LibraryNavigation(),
                    onSelectTab = {},
                    onSort = {},
                    onToggleLayout = {},
                    onToggleShowLoved = { toggled = true },
                    onRefresh = {},
                    onPlaySong = {},
                )
            }
        }
        compose.onNodeWithText("Loved").assertExists().performClick()
        assertEquals(true, toggled)
    }

    @Test
    fun lovedFilterShowsOnlyLovedArtists() {
        val loved = PreviewData.artists.first()
        compose.setContent {
            DowntifyTheme {
                LibraryScreen(
                    state = LibraryUiState(
                        loading = false,
                        tab = LibraryTab.Artists,
                        artists = PreviewData.artists,
                        lovedArtistIds = setOf(loved.id),
                        showLovedOnly = true,
                    ),
                    navigation = LibraryNavigation(),
                    onSelectTab = {},
                    onSort = {},
                    onToggleLayout = {},
                    onRefresh = {},
                    onPlaySong = {},
                )
            }
        }
        compose.onNodeWithText(loved.name).assertExists()
        PreviewData.artists.drop(1).forEach {
            compose.onNodeWithText(it.name).assertDoesNotExist()
        }
    }

    @Test
    fun lovedFilterEmptyStateShowsNoLovedArtistsMessage() {
        compose.setContent {
            DowntifyTheme {
                LibraryScreen(
                    state = LibraryUiState(
                        loading = false,
                        tab = LibraryTab.Artists,
                        artists = PreviewData.artists,
                        showLovedOnly = true,
                    ),
                    navigation = LibraryNavigation(),
                    onSelectTab = {},
                    onSort = {},
                    onToggleLayout = {},
                    onRefresh = {},
                    onPlaySong = {},
                )
            }
        }
        compose.onNodeWithText("No loved artists yet").assertExists()
    }

    @Test
    fun trackMenuFindsSimilarTracks() {
        var similar: Pair<String, String>? = null
        compose.setContent {
            DowntifyTheme {
                LibraryScreen(
                    state = songsState(),
                    navigation = LibraryNavigation(),
                    onSelectTab = {},
                    onSort = {},
                    onToggleLayout = {},
                    onRefresh = {},
                    onPlaySong = {},
                    trackActions = TrackActions(
                        onFindSimilar = { artist, title -> similar = artist to title },
                    ),
                )
            }
        }
        compose.onNodeWithContentDescription("More options for Low Tide").performClick()
        compose.onNodeWithText("Find similar").performClick()
        assertEquals("Kenji Aoki" to "Low Tide", similar)
    }

    @Test
    fun trackMenuGoToArtistUsesTheSharedPicker() {
        val track = PreviewData.tracks[0]
        var picked: Track? = null
        compose.setContent {
            CompositionLocalProvider(LocalArtistPicker provides { picked = it }) {
                DowntifyTheme {
                    LibraryScreen(
                        state = songsState(),
                        navigation = LibraryNavigation(),
                        onSelectTab = {},
                        onSort = {},
                        onToggleLayout = {},
                        onRefresh = {},
                        onPlaySong = {},
                        trackActions = TrackActions(
                            onGoToArtist = LocalArtistPicker.current?.let { pick ->
                                { t -> pick(t) }
                            },
                        ),
                    )
                }
            }
        }
        compose.onNodeWithContentDescription("More options for ${track.displayTitle}").performClick()
        compose.onNodeWithText("Go to artist").performClick()
        assertEquals(track, picked)
    }

    @Test
    fun trackSubtitleJoinsMultipleArtistsWithComma() {
        val track = Track(
            id = "multi",
            file = "file.flac",
            title = "Collab",
            artist = "A; B",
            artists = listOf("A", "B"),
            album = "Album",
            albumArtist = "A",
            albumId = "alb",
            artistId = "a",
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
        compose.setContent {
            DowntifyTheme {
                LibraryScreen(
                    state = LibraryUiState(loading = false, tab = LibraryTab.Songs, songs = listOf(track)),
                    navigation = LibraryNavigation(),
                    onSelectTab = {},
                    onSort = {},
                    onToggleLayout = {},
                    onRefresh = {},
                    onPlaySong = {},
                )
            }
        }
        compose.onNodeWithText("A, B").assertExists()
        compose.onNodeWithText("A; B").assertDoesNotExist()
    }
}

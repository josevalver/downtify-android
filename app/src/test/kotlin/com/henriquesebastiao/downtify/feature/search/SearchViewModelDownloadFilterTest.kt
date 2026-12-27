package com.henriquesebastiao.downtify.feature.search

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
import app.cash.turbine.test
import com.henriquesebastiao.downtify.core.data.ServerResult
import com.henriquesebastiao.downtify.core.data.catalog.CatalogRepository
import com.henriquesebastiao.downtify.core.data.catalog.ServerQueueRepository
import com.henriquesebastiao.downtify.core.data.library.LibraryRepository
import com.henriquesebastiao.downtify.core.data.library.LibrarySnapshot
import com.henriquesebastiao.downtify.core.model.CatalogSource
import com.henriquesebastiao.downtify.core.model.RemoteAlbum
import com.henriquesebastiao.downtify.core.model.RemoteSong
import com.henriquesebastiao.downtify.core.model.ServerJob
import com.henriquesebastiao.downtify.core.model.Track
import com.henriquesebastiao.downtify.core.player.NowPlayingRef
import com.henriquesebastiao.downtify.core.player.PlayerController
import com.henriquesebastiao.downtify.core.player.RemotePlayback
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SearchViewModelDownloadFilterTest {

    private val dispatcher = StandardTestDispatcher()
    private val viewModels = ViewModelStore()
    private val repository = mockk<LibraryRepository>()
    private val player = mockk<PlayerController>()
    private val catalog = mockk<CatalogRepository>()
    private val queue = mockk<ServerQueueRepository>()
    private val remotePlayback = mockk<RemotePlayback>()
    private val snapshot = MutableStateFlow<LibrarySnapshot?>(null)
    private val likes = MutableStateFlow<List<String>>(emptyList())
    private val playing = MutableStateFlow(NowPlayingRef())

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        every { repository.library } returns snapshot
        every { repository.playlists } returns MutableStateFlow(emptyList())
        every { repository.likedIds } returns likes
        every { player.nowPlaying } returns playing
        every { queue.jobs } returns MutableStateFlow<Map<String, ServerJob>>(emptyMap())
        every { catalog.requestedAlbums } returns MutableStateFlow<Map<String, List<String>>>(emptyMap())
        every { remotePlayback.resolvingId } returns MutableStateFlow<String?>(null)
    }

    @After
    fun tearDown() {
        viewModels.clear()
        Dispatchers.resetMain()
    }

    @Test
    fun `downloadAlbum filters tracks already owned in any version`() = runTest(dispatcher) {
        snapshot.value = LibrarySnapshot(
            listOf(
                track("owned", title = "Harbor Song (Radio Edit)", artist = "Nora Vale"),
            ),
        )
        val album = RemoteAlbum("alb", "Harbor Nights", "Nora Vale", "", "2021", "https://x/alb", "Album")
        val includeSlot = slot<(RemoteSong) -> Boolean>()
        coEvery { catalog.downloadAlbum(album, include = capture(includeSlot)) } returns ServerResult.Ok(Unit)

        val model = SearchViewModel(SavedStateHandle(), repository, player, catalog, queue, remotePlayback)
        viewModels.put("subject", model)
        waitForLibrary(model)

        model.downloadAlbum(album)
        advanceUntilIdle()

        val filter = includeSlot.captured
        assertFalse(
            "Owned version should be skipped",
            filter(remoteSong("s1", "Harbor Song (Live)")),
        )
        assertTrue(
            "New song should be allowed",
            filter(remoteSong("s2", "Different Song")),
        )
    }

    @Test
    fun `downloadAlbum dedupes multiple versions within the same album`() = runTest(dispatcher) {
        snapshot.value = LibrarySnapshot(emptyList())
        val album = RemoteAlbum("alb", "Harbor Nights", "Nora Vale", "", "2021", "https://x/alb", "Album")
        val includeSlot = slot<(RemoteSong) -> Boolean>()
        coEvery { catalog.downloadAlbum(album, include = capture(includeSlot)) } returns ServerResult.Ok(Unit)

        val model = SearchViewModel(SavedStateHandle(), repository, player, catalog, queue, remotePlayback)
        viewModels.put("subject", model)
        waitForLibrary(model)

        model.downloadAlbum(album)
        advanceUntilIdle()

        val filter = includeSlot.captured
        assertTrue(
            "First version of a song is kept",
            filter(remoteSong("s1", "Harbor Song (Radio Edit)")),
        )
        assertFalse(
            "Second version of the same song is skipped",
            filter(remoteSong("s2", "Harbor Song (Live)")),
        )
        assertTrue(
            "A different song is still kept",
            filter(remoteSong("s3", "Different Song")),
        )
    }

    @Test
    fun `downloadLink filters tracks already owned and dedupes within the link`() = runTest(dispatcher) {
        snapshot.value = LibrarySnapshot(
            listOf(
                track("owned", title = "Harbor Song (Radio Edit)", artist = "Nora Vale"),
            ),
        )
        val link = com.henriquesebastiao.downtify.core.model.ResolvedLink(
            url = "https://open.spotify.com/album/1",
            kind = com.henriquesebastiao.downtify.core.model.LinkKind.Album,
            name = "Harbor Nights",
            subtitle = "Nora Vale",
            coverUrl = "",
            year = "2021",
            tracks = listOf(
                remoteSong("t1", "Harbor Song (Radio Edit)"),
                remoteSong("t2", "Harbor Song (Live)"),
                remoteSong("t3", "Different Song"),
            ),
            albums = emptyList(),
        )
        val songsSlot = slot<List<RemoteSong>>()
        coEvery { catalog.download(capture(songsSlot), playlistUrl = null) } returns ServerResult.Ok(Unit)

        val model = SearchViewModel(SavedStateHandle(), repository, player, catalog, queue, remotePlayback)
        viewModels.put("subject", model)
        waitForLibrary(model)

        model.downloadLink(link)
        advanceUntilIdle()

        assertEquals(listOf(remoteSong("t3", "Different Song")), songsSlot.captured)
    }

    private suspend fun waitForLibrary(model: SearchViewModel) {
        model.uiState.test {
            while (awaitItem().library == null) {
                // Keep collecting until the mocked library snapshot is reflected.
            }
            cancelAndIgnoreRemainingEvents()
        }
    }

    private fun remoteSong(id: String, title: String) = RemoteSong(
        id = id,
        title = title,
        artists = listOf("Nora Vale"),
        album = "Harbor Nights",
        coverUrl = "",
        durationSeconds = 242,
        url = "https://x/$id",
        source = CatalogSource.YouTube,
        previewUrl = "",
        year = "2021",
        raw = "{}",
    )

    private fun track(id: String, title: String, artist: String = "Nora Vale") = Track(
        id = id,
        file = "$id.mp3",
        title = title,
        artist = artist,
        artists = listOf(artist),
        album = "Harbor Nights",
        albumArtist = artist,
        albumId = "alb",
        artistId = "artist",
        trackNumber = 1,
        year = "2021",
        duration = 242.0,
        codec = "mp3",
        bitrate = 320_000,
        sampleRate = 44_100,
        channels = 2,
        size = 1000,
        added = 1,
        hasCover = true,
        playlists = emptyList(),
    )
}

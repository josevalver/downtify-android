package com.henriquesebastiao.downtify.feature.artist

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.henriquesebastiao.downtify.core.data.ServerResult
import com.henriquesebastiao.downtify.core.data.catalog.ArtistDiscoverRepository
import com.henriquesebastiao.downtify.core.data.catalog.CatalogRepository
import com.henriquesebastiao.downtify.core.data.catalog.ServerQueueRepository
import com.henriquesebastiao.downtify.core.data.library.ArtistMergeRepository
import com.henriquesebastiao.downtify.core.data.library.CoverEditRepository
import com.henriquesebastiao.downtify.core.data.library.LibraryRepository
import com.henriquesebastiao.downtify.core.data.library.LibrarySnapshot
import com.henriquesebastiao.downtify.core.data.library.MergeProgress
import com.henriquesebastiao.downtify.core.data.session.ServerRepository
import com.henriquesebastiao.downtify.core.model.Artist
import com.henriquesebastiao.downtify.core.model.ArtistDiscover
import com.henriquesebastiao.downtify.core.model.Capabilities
import com.henriquesebastiao.downtify.core.model.CatalogSource
import com.henriquesebastiao.downtify.core.model.RemoteSong
import com.henriquesebastiao.downtify.core.model.ServerInfo
import com.henriquesebastiao.downtify.core.model.Track
import com.henriquesebastiao.downtify.core.player.NowPlayingRef
import com.henriquesebastiao.downtify.core.player.PlayerController
import com.henriquesebastiao.downtify.core.player.RemotePlayback
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@Config(sdk = [34])
@RunWith(RobolectricTestRunner::class)
class ArtistViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    private val library = mockk<LibraryRepository>()
    private val player = mockk<PlayerController>()
    private val server = mockk<ServerRepository>()
    private val discoverRepo = mockk<ArtistDiscoverRepository>()
    private val catalog = mockk<CatalogRepository>()
    private val queue = mockk<ServerQueueRepository>()
    private val remotePlayback = mockk<RemotePlayback>()
    private val mergeRepo = mockk<ArtistMergeRepository>()
    private val coverEdit = mockk<CoverEditRepository>()

    private val artist = Artist(
        id = "a1",
        name = "Artist",
        albums = emptyList(),
        tracks = emptyList(),
    )
    private val snapshot = LibrarySnapshot(
        listOf(
            track().copy(artistId = artist.id, albumArtist = artist.name),
        ),
    )
    private val serverInfo = ServerInfo(
        serverId = "s1",
        name = "Test",
        product = "Downtify",
        version = "3.10.0",
        apiVersion = 1,
        requireSignIn = false,
        capabilities = Capabilities(discover = true),
        libraryOnly = false,
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        every { library.library } returns MutableStateFlow(snapshot)
        every { library.likedIds } returns MutableStateFlow(emptyList())
        every { library.plays } returns MutableStateFlow(emptyMap())
        every { library.lovedArtistIds } returns MutableStateFlow(emptySet())
        every { library.addedArtistIds } returns MutableStateFlow(emptySet())
        coEvery { library.markArtistAdded(any()) } returns Unit
        every { library.successfulSync } returns MutableStateFlow(0L)
        every { player.nowPlaying } returns MutableStateFlow(NowPlayingRef())
        every { server.serverInfo } returns MutableStateFlow(serverInfo)
        every { server.isAdmin } returns MutableStateFlow(false)
        every { queue.jobs } returns MutableStateFlow(emptyMap())
        every { catalog.requestedAlbums } returns MutableStateFlow(emptyMap())
        every { remotePlayback.resolvingId } returns MutableStateFlow(null)
        every { mergeRepo.mergeProgress } returns MutableStateFlow(null)
        every { coverEdit.artistPhotoChanged } returns MutableSharedFlow()
        coEvery { discoverRepo.moreFrom(any()) } returns ServerResult.Unreachable
        coEvery { coverEdit.artistPhotoUrl(any()) } returns null
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `artist photo url comes from the device-token route with version`() = runTest(dispatcher) {
        coEvery { coverEdit.artistPhotoUrl(any()) } returns "http://server/api/v1/artists/Artist/photo?v=7"

        val model = model()
        val state = model.uiState.first { !it.loading && it.artistPhotoUrl != null }

        assertEquals("http://server/api/v1/artists/Artist/photo?v=7", state.artistPhotoUrl)
    }

    @Test
    fun `artist photo url refreshes after cover edit signals a change`() = runTest(dispatcher) {
        val changes = MutableSharedFlow<String>(extraBufferCapacity = 1)
        every { coverEdit.artistPhotoChanged } returns changes
        coEvery { coverEdit.artistPhotoUrl(any()) }
            .returnsMany(
                "http://server/api/v1/artists/Artist/photo?v=1",
                "http://server/api/v1/artists/Artist/photo?v=2",
            )

        val model = model()
        val before = model.uiState.first { it.artistPhotoUrl == "http://server/api/v1/artists/Artist/photo?v=1" }
        assertEquals("http://server/api/v1/artists/Artist/photo?v=1", before.artistPhotoUrl)

        changes.emit(artist.name)
        val after = model.uiState.first { it.artistPhotoUrl == "http://server/api/v1/artists/Artist/photo?v=2" }

        assertEquals("http://server/api/v1/artists/Artist/photo?v=2", after.artistPhotoUrl)
    }

    @Test
    fun `artist photo url clears when photo is removed`() = runTest(dispatcher) {
        val changes = MutableSharedFlow<String>(extraBufferCapacity = 1)
        every { coverEdit.artistPhotoChanged } returns changes
        coEvery { coverEdit.artistPhotoUrl(any()) }
            .returnsMany(
                "http://server/api/v1/artists/Artist/photo?v=3",
                null,
            )

        val model = model()
        val before = model.uiState.first { it.artistPhotoUrl == "http://server/api/v1/artists/Artist/photo?v=3" }
        assertEquals("http://server/api/v1/artists/Artist/photo?v=3", before.artistPhotoUrl)

        changes.emit(artist.name)
        val after = model.uiState.first { it.artistPhotoUrl == null }

        assertNull(after.artistPhotoUrl)
    }

    @Test
    fun `photo change for a different artist is ignored`() = runTest(dispatcher) {
        val changes = MutableSharedFlow<String>(extraBufferCapacity = 1)
        every { coverEdit.artistPhotoChanged } returns changes
        coEvery { coverEdit.artistPhotoUrl(any()) } returns "http://server/api/v1/artists/Artist/photo?v=1"

        val model = model()
        val before = model.uiState.first { it.artistPhotoUrl == "http://server/api/v1/artists/Artist/photo?v=1" }

        changes.emit("Other Artist")
        val after = model.uiState.first { it.artistPhotoUrl != null }

        assertEquals("http://server/api/v1/artists/Artist/photo?v=1", after.artistPhotoUrl)
    }

    @Test
    fun `discover all added when every top song is already in library`() = runTest(dispatcher) {
        val remoteA = remoteSong("s1", "Song A")
        val remoteB = remoteSong("s2", "Song B (Live)")
        val libraryTrackB = track().copy(
            id = "t-owned-b",
            artistId = artist.id,
            albumArtist = artist.name,
            title = "Song B",
        )
        every { library.library } returns MutableStateFlow(
            LibrarySnapshot(listOf(track().copy(artistId = artist.id, albumArtist = artist.name), libraryTrackB)),
        )
        coEvery { discoverRepo.moreFrom(artist.name) } returns ServerResult.Ok(
            artistDiscover(listOf(remoteA, remoteB)),
        )

        val model = model()
        val state = model.uiState.first { it.discover is ArtistDiscoverState.Ready }

        assertEquals(false, state.discoverAllAdded)
        val ready = state.discover as ArtistDiscoverState.Ready
        assertEquals(1, ready.songs.size)
        assertEquals("s1", ready.songs.first().song.id)
    }

    @Test
    fun `discover all added true when version variant is owned`() = runTest(dispatcher) {
        val remote = remoteSong("s1", "Song (Live)")
        val libraryTrack = track().copy(
            id = "t-owned",
            artistId = artist.id,
            albumArtist = artist.name,
            title = "Song",
        )
        every { library.library } returns MutableStateFlow(
            LibrarySnapshot(listOf(track().copy(artistId = artist.id, albumArtist = artist.name), libraryTrack)),
        )
        coEvery { discoverRepo.moreFrom(artist.name) } returns ServerResult.Ok(
            artistDiscover(listOf(remote)),
        )

        val model = model()
        val state = model.uiState.first { it.discoverAllAdded }

        assertEquals(0, (state.discover as ArtistDiscoverState.Ready).songs.size)
    }

    @Test
    fun `downloadAll completes immediately when every song is already owned`() = runTest(dispatcher) {
        val remote = remoteSong("s1", "Song (Live)")
        val libraryTrack = track().copy(
            id = "t-owned",
            artistId = artist.id,
            albumArtist = artist.name,
            title = "Song",
        )
        val libraryFlow = MutableStateFlow(
            LibrarySnapshot(listOf(track().copy(artistId = artist.id, albumArtist = artist.name), libraryTrack)),
        )
        every { library.library } returns libraryFlow
        coEvery { discoverRepo.moreFrom(artist.name) } returns ServerResult.Ok(
            artistDiscover(listOf(remote)),
        )

        val model = model()
        model.uiState.first { it.discoverAllAdded }

        model.discoverActions.downloadAll()
        advanceUntilIdle()

        assertTrue(model.discoverActions.downloadAllCompleted.value)
        assertTrue(model.uiState.value.discoverAllAdded)
        model.viewModelScope.cancel()
        advanceUntilIdle()
    }

    @Test
    fun `artistAdded true when local marker is set`() = runTest(dispatcher) {
        every { library.addedArtistIds } returns MutableStateFlow(setOf(artist.id))
        coEvery { discoverRepo.moreFrom(artist.name) } returns ServerResult.Ok(artistDiscover(emptyList()))

        val model = model()
        val state = model.uiState.first { !it.loading }

        assertTrue(state.artistAdded)
    }

    @Test
    fun `artistAdded false when no marker and discover is not all added`() = runTest(dispatcher) {
        coEvery { discoverRepo.moreFrom(artist.name) } returns ServerResult.Ok(
            artistDiscover(listOf(remoteSong("s1", "Remote Song"))),
        )

        val model = model()
        val state = model.uiState.first { it.discover is ArtistDiscoverState.Ready }

        assertEquals(false, state.artistAdded)
    }

    @Test
    fun `downloadAll marks artist added when it completes`() = runTest(dispatcher) {
        val remote = remoteSong("s1", "Song (Live)")
        val libraryTrack = track().copy(
            id = "t-owned",
            artistId = artist.id,
            albumArtist = artist.name,
            title = "Song",
        )
        val libraryFlow = MutableStateFlow(
            LibrarySnapshot(listOf(track().copy(artistId = artist.id, albumArtist = artist.name), libraryTrack)),
        )
        every { library.library } returns libraryFlow
        coEvery { discoverRepo.moreFrom(artist.name) } returns ServerResult.Ok(
            artistDiscover(listOf(remote)),
        )
        coEvery { catalog.download(any()) } returns ServerResult.Ok(Unit)

        val model = model()
        model.uiState.first { (it.discover as? ArtistDiscoverState.Ready) != null }

        model.discoverActions.downloadAll()
        advanceUntilIdle()

        coVerify { library.markArtistAdded(match { it.id == artist.id }) }
        assertTrue(model.uiState.value.artistAdded)
        model.viewModelScope.cancel()
        advanceUntilIdle()
    }

    private fun model() = ArtistViewModel(
        savedState = SavedStateHandle(mapOf("artistId" to artist.id)),
        library = library,
        player = player,
        server = server,
        discoverRepo = discoverRepo,
        catalog = catalog,
        queue = queue,
        remotePlayback = remotePlayback,
        mergeRepo = mergeRepo,
        coverEdit = coverEdit,
    )

    private fun track() = Track(
        id = "t1",
        file = "t1.flac",
        title = "Song",
        artist = "Artist",
        artists = listOf("Artist"),
        album = "Album",
        albumArtist = "Artist",
        albumId = "alb-1",
        artistId = "a1",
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

    private fun remoteSong(id: String, title: String) = RemoteSong(
        id = id,
        title = title,
        artists = listOf(artist.name),
        album = "Remote Album",
        coverUrl = "",
        durationSeconds = 200,
        url = "https://music.youtube.com/watch?v=$id",
        source = CatalogSource.YouTube,
        previewUrl = "",
        year = "",
        raw = "{}",
    )

    private fun artistDiscover(songs: List<RemoteSong>) = ArtistDiscover(
        remoteName = artist.name,
        coverUrl = null,
        songs = songs,
        albums = emptyList(),
    )
}

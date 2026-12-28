package com.henriquesebastiao.downtify.feature.cover

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.test
import com.henriquesebastiao.downtify.R
import com.henriquesebastiao.downtify.core.data.library.ArtistPhotoChange
import com.henriquesebastiao.downtify.core.data.library.CoverCandidate
import com.henriquesebastiao.downtify.core.data.library.CoverCandidatesResult
import com.henriquesebastiao.downtify.core.data.library.CoverEditRepository
import com.henriquesebastiao.downtify.core.data.library.CoverEditResult
import com.henriquesebastiao.downtify.core.data.library.LibraryRepository
import com.henriquesebastiao.downtify.core.data.podcasts.PodcastSubscriptionRepository
import com.henriquesebastiao.downtify.core.data.podcasts.SignInResult
import com.henriquesebastiao.downtify.core.model.Album
import com.henriquesebastiao.downtify.core.model.Artist
import com.henriquesebastiao.downtify.core.model.Track
import com.henriquesebastiao.downtify.core.network.ImageDownloadResult
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ChangeCoverViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val repository = mockk<CoverEditRepository>()
    private val library = mockk<LibraryRepository>()
    private val subscriptions = mockk<PodcastSubscriptionRepository>()
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        every { repository.isForkSupported } returns MutableStateFlow(null)
        every { repository.hasWebSession } returns false
        every { repository.artistPhotoChanged } returns MutableSharedFlow<ArtistPhotoChange>()
        coEvery { repository.bumpArtistPhoto(any(), any()) } returns Unit
        coEvery { repository.signalArtistPhotoChanged(any(), any()) } returns Unit
        coEvery { library.refreshPlaylists() } returns Unit
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `upload dispatches to repository and hides on success`() = runTest(dispatcher) {
        val track = track()
        coEvery { repository.probe(any()) } returns Unit
        coEvery { repository.trackCoverCandidates(any()) } returns CoverCandidatesResult.Ok(emptyList())
        coEvery { repository.updateTrackCover(any(), any(), any()) } returns CoverEditResult.Ok()
        coEvery { repository.bumpTrackRevision(any()) } returns Unit

        val model = ChangeCoverViewModel(repository, library, subscriptions, context)
        model.open(CoverEditTarget.Track(track))
        advanceUntilIdle()

        model.upload(byteArrayOf(1), "image/jpeg")
        advanceUntilIdle()

        coVerify { repository.updateTrackCover(track, byteArrayOf(1), "image/jpeg") }
        assertEquals(ChangeCoverUiState.Hidden, model.uiState.value)
    }

    @Test
    fun `apply downloads candidate on IO and hides on success`() = runTest(dispatcher) {
        val track = track()
        val candidate = CoverCandidate("spotify", "https://x/cover.jpg", 300, 300)
        coEvery { repository.probe(any()) } returns Unit
        coEvery { repository.trackCoverCandidates(any()) } returns CoverCandidatesResult.Ok(listOf(candidate))
        coEvery { repository.downloadImageBytes("https://x/cover.jpg") } returns
            ImageDownloadResult.Ok(byteArrayOf(1, 2, 3), "image/jpeg")
        coEvery { repository.updateTrackCover(any(), any(), any()) } returns CoverEditResult.Ok()
        coEvery { repository.bumpTrackRevision(any()) } returns Unit

        val model = ChangeCoverViewModel(repository, library, subscriptions, context)
        model.open(CoverEditTarget.Track(track))
        advanceUntilIdle()
        model.selectCandidate(candidate)
        model.apply()
        advanceUntilIdle()

        coVerify { repository.downloadImageBytes("https://x/cover.jpg") }
        coVerify { repository.updateTrackCover(track, byteArrayOf(1, 2, 3), "image/jpeg") }
        assertEquals(ChangeCoverUiState.Hidden, model.uiState.value)
    }

    @Test
    fun `apply with unsupported candidate shows translated error`() = runTest(dispatcher) {
        val track = track()
        val candidate = CoverCandidate("spotify", "https://x/file.txt", null, null)
        coEvery { repository.probe(any()) } returns Unit
        coEvery { repository.trackCoverCandidates(any()) } returns CoverCandidatesResult.Ok(listOf(candidate))
        coEvery { repository.downloadImageBytes("https://x/file.txt") } returns
            ImageDownloadResult.UnsupportedFormat("text/plain")

        val model = ChangeCoverViewModel(repository, library, subscriptions, context)
        model.open(CoverEditTarget.Track(track))
        advanceUntilIdle()
        model.selectCandidate(candidate)
        model.apply()
        advanceUntilIdle()

        val state = model.uiState.value as? ChangeCoverUiState.Ready
        assertTrue(state != null)
        assertEquals(
            context.getString(R.string.cover_change_candidate_unsupported),
            state?.serverMessage,
        )
    }

    @Test
    fun `failed track cover shows status and code`() = runTest(dispatcher) {
        val track = track()
        coEvery { repository.probe(any()) } returns Unit
        coEvery { repository.trackCoverCandidates(any()) } returns CoverCandidatesResult.Ok(emptyList())
        coEvery { repository.updateTrackCover(any(), any(), any()) } returns
            CoverEditResult.Failed("HTTP 404", status = 404, code = "not_found")

        val model = ChangeCoverViewModel(repository, library, subscriptions, context)
        model.open(CoverEditTarget.Track(track))
        advanceUntilIdle()
        model.upload(byteArrayOf(), "image/jpeg")
        advanceUntilIdle()

        val state = model.uiState.value as? ChangeCoverUiState.Ready
        assertEquals(
            context.getString(R.string.cover_change_failed_with_code, 404, "not_found"),
            state?.serverMessage,
        )
    }

    @Test
    fun `state flow emits initial hidden`() = runTest(dispatcher) {
        val model = ChangeCoverViewModel(repository, library, subscriptions, context)
        model.uiState.test {
            assertEquals(ChangeCoverUiState.Hidden, awaitItem())
        }
    }

    @Test
    fun `track cover preselects Apple Music and applies it without an explicit tap`() = runTest(dispatcher) {
        val track = track()
        val apple = CoverCandidate("itunes", "https://x/apple.jpg", 600, 600, isDefault = true)
        val spotify = CoverCandidate("spotify", "https://x/spotify.jpg", 300, 300)
        coEvery { repository.probe(any()) } returns Unit
        coEvery { repository.trackCoverCandidates(any()) } returns CoverCandidatesResult.Ok(
            listOf(apple, spotify),
        )
        coEvery { repository.downloadImageBytes("https://x/apple.jpg") } returns
            ImageDownloadResult.Ok(byteArrayOf(1, 2, 3), "image/jpeg")
        coEvery { repository.updateTrackCover(any(), any(), any()) } returns CoverEditResult.Ok()
        coEvery { repository.bumpTrackRevision(any()) } returns Unit

        val model = ChangeCoverViewModel(repository, library, subscriptions, context)
        model.open(CoverEditTarget.Track(track))
        advanceUntilIdle()

        val ready = model.uiState.value as? ChangeCoverUiState.Ready
        assertEquals(apple, ready?.selected)

        model.apply()
        advanceUntilIdle()

        coVerify { repository.downloadImageBytes("https://x/apple.jpg") }
        coVerify { repository.updateTrackCover(track, byteArrayOf(1, 2, 3), "image/jpeg") }
        assertEquals(ChangeCoverUiState.Hidden, model.uiState.value)
    }

    @Test
    fun `track cover keeps server order and no preselection when Apple Music absent`() = runTest(dispatcher) {
        val track = track()
        val spotify = CoverCandidate("spotify", "https://x/spotify.jpg", 300, 300)
        val deezer = CoverCandidate("deezer", "https://x/deezer.jpg", 400, 400)
        coEvery { repository.probe(any()) } returns Unit
        coEvery { repository.trackCoverCandidates(any()) } returns CoverCandidatesResult.Ok(
            listOf(spotify, deezer),
        )

        val model = ChangeCoverViewModel(repository, library, subscriptions, context)
        model.open(CoverEditTarget.Track(track))
        advanceUntilIdle()

        val ready = model.uiState.value as? ChangeCoverUiState.Ready
        assertEquals(listOf(spotify, deezer), ready?.candidates)
        assertNull(ready?.selected)
    }

    @Test
    fun `artist apply prefers fork route when server supports cover editing`() = runTest(dispatcher) {
        val artist = artist()
        val candidate = CoverCandidate("spotify", "https://x/photo.jpg", null, null)
        every { repository.isForkSupported } returns MutableStateFlow(true)
        coEvery { repository.probe(any()) } returns Unit
        coEvery { repository.artistPhotoCandidates(artist) } returns CoverCandidatesResult.Ok(
            listOf(candidate),
        )
        coEvery { repository.updateArtistPhotoFromUrlFork(artist, candidate.url) } returns
            CoverEditResult.Ok()

        val model = ChangeCoverViewModel(repository, library, subscriptions, context)
        model.open(CoverEditTarget.Artist(artist))
        advanceUntilIdle()
        model.selectCandidate(candidate)
        model.apply()
        advanceUntilIdle()

        coVerify { repository.updateArtistPhotoFromUrlFork(artist, candidate.url) }
        coVerify(exactly = 0) { repository.updateArtistPhotoFromUrlStock(any(), any(), any()) }
        assertEquals(ChangeCoverUiState.Hidden, model.uiState.value)
    }

    @Test
    fun `artist apply on stock server with expired session opens sign-in and retries`() = runTest(dispatcher) {
        val artist = artist()
        val candidate = CoverCandidate("spotify", "https://x/photo.jpg", null, null)
        every { repository.isForkSupported } returns MutableStateFlow(false)
        every { repository.hasWebSession } returns false
        coEvery { repository.probe(any()) } returns Unit
        coEvery { repository.artistPhotoCandidates(artist) } returns CoverCandidatesResult.Ok(
            listOf(candidate),
        )
        coEvery { repository.updateArtistPhotoFromUrlStock(artist, candidate.url, candidate.source) }
            .returnsMany(CoverEditResult.WebSessionExpired, CoverEditResult.Ok())
        coEvery { subscriptions.signIn("admin", "secret") } returns SignInResult.Success

        val model = ChangeCoverViewModel(repository, library, subscriptions, context)
        model.open(CoverEditTarget.Artist(artist))
        advanceUntilIdle()
        model.selectCandidate(candidate)
        model.apply()
        advanceUntilIdle()

        val signIn = model.uiState.value as? ChangeCoverUiState.WebSignIn
        assertTrue(signIn != null)
        assertTrue(signIn?.action is PendingAction.Apply)

        model.signInWebSession("admin", "secret")
        advanceUntilIdle()

        coVerify { subscriptions.signIn("admin", "secret") }
        assertEquals(ChangeCoverUiState.Hidden, model.uiState.value)
    }

    @Test
    fun `artist upload on stock server opens sign-in and retries after success`() = runTest(dispatcher) {
        val artist = artist()
        every { repository.isForkSupported } returns MutableStateFlow(false)
        every { repository.hasWebSession } returns false
        coEvery { repository.probe(any()) } returns Unit
        coEvery { repository.artistPhotoCandidates(artist) } returns CoverCandidatesResult.Ok(emptyList())
        coEvery { repository.uploadArtistPhoto(artist, any(), any()) }
            .returnsMany(CoverEditResult.WebSessionExpired, CoverEditResult.Ok())
        coEvery { subscriptions.signIn("admin", "secret") } returns SignInResult.Success

        val model = ChangeCoverViewModel(repository, library, subscriptions, context)
        model.open(CoverEditTarget.Artist(artist))
        advanceUntilIdle()
        model.upload(byteArrayOf(1), "image/jpeg")
        advanceUntilIdle()

        val signIn = model.uiState.value as? ChangeCoverUiState.WebSignIn
        assertTrue(signIn?.action is PendingAction.Upload)

        model.signInWebSession("admin", "secret")
        advanceUntilIdle()

        assertEquals(ChangeCoverUiState.Hidden, model.uiState.value)
    }

    @Test
    fun `artist remove on stock server opens sign-in and retries after success`() = runTest(dispatcher) {
        val artist = artist()
        every { repository.isForkSupported } returns MutableStateFlow(false)
        every { repository.hasWebSession } returns false
        coEvery { repository.probe(any()) } returns Unit
        coEvery { repository.artistPhotoCandidates(artist) } returns CoverCandidatesResult.Ok(emptyList())
        coEvery { repository.removeArtistPhoto(artist) }
            .returnsMany(CoverEditResult.WebSessionExpired, CoverEditResult.Ok())
        coEvery { subscriptions.signIn("admin", "secret") } returns SignInResult.Success

        val model = ChangeCoverViewModel(repository, library, subscriptions, context)
        model.open(CoverEditTarget.Artist(artist))
        advanceUntilIdle()
        model.remove()
        advanceUntilIdle()

        val signIn = model.uiState.value as? ChangeCoverUiState.WebSignIn
        assertTrue(signIn?.action is PendingAction.Remove)

        model.signInWebSession("admin", "secret")
        advanceUntilIdle()

        assertEquals(ChangeCoverUiState.Hidden, model.uiState.value)
    }

    @Test
    fun `401 from fork route shows unauthorized message`() = runTest(dispatcher) {
        val artist = artist()
        val candidate = CoverCandidate("spotify", "https://x/photo.jpg", null, null)
        every { repository.isForkSupported } returns MutableStateFlow(true)
        coEvery { repository.probe(any()) } returns Unit
        coEvery { repository.artistPhotoCandidates(artist) } returns CoverCandidatesResult.Ok(
            listOf(candidate),
        )
        coEvery { repository.updateArtistPhotoFromUrlFork(artist, candidate.url) } returns
            CoverEditResult.Failed("HTTP 401", status = 401, code = "unauthorized")

        val model = ChangeCoverViewModel(repository, library, subscriptions, context)
        model.open(CoverEditTarget.Artist(artist))
        advanceUntilIdle()
        model.selectCandidate(candidate)
        model.apply()
        advanceUntilIdle()

        val state = model.uiState.value as? ChangeCoverUiState.Ready
        assertEquals(
            context.getString(R.string.cover_change_unauthorized),
            state?.serverMessage,
        )
    }

    private fun track() = Track(
        id = "t1",
        file = "t1.flac",
        title = "Song",
        artist = "Artist",
        artists = listOf("Artist"),
        album = "Album",
        albumArtist = "Artist",
        albumId = "alb-1",
        artistId = "art-1",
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

    private fun artist() = Artist(
        id = "a1",
        name = "Artist",
        albums = emptyList(),
        tracks = emptyList(),
    )
}

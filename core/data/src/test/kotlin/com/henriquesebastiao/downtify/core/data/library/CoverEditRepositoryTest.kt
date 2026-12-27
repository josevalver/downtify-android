package com.henriquesebastiao.downtify.core.data.library

import com.henriquesebastiao.downtify.core.model.Album
import com.henriquesebastiao.downtify.core.model.Track
import com.henriquesebastiao.downtify.core.network.ApiFactory
import com.henriquesebastiao.downtify.core.network.ArtistPhotoSessionApi
import com.henriquesebastiao.downtify.core.network.DowntifyApi
import com.henriquesebastiao.downtify.core.network.ImageDownloadResult
import com.henriquesebastiao.downtify.core.network.ImageDownloader
import com.henriquesebastiao.downtify.core.network.WebApi
import com.henriquesebastiao.downtify.core.network.dto.AlbumCoverUpdateFailureDto
import com.henriquesebastiao.downtify.core.network.dto.AlbumCoverUpdateResponseDto
import com.henriquesebastiao.downtify.core.network.dto.CoverUpdateResponseDto
import com.henriquesebastiao.downtify.core.network.session.Session
import com.henriquesebastiao.downtify.core.network.session.SessionStore
import com.henriquesebastiao.downtify.core.network.session.WebSessionSource
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response

@Suppress("LargeClass")
class CoverEditRepositoryTest {

    private fun track(id: String = "t1") = Track(
        id = id,
        file = "$id.flac",
        title = "Song",
        artist = "Artist",
        artists = listOf("Artist"),
        album = "Album",
        albumArtist = "Artist",
        albumId = "alb-$id",
        artistId = "art-$id",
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

    private fun album(trackCount: Int): Album {
        val tracks = (1..trackCount).map { track("t$it") }
        return Album(
            id = "alb-1",
            title = "Album",
            artist = "Artist",
            artistId = "art-1",
            year = "2024",
            tracks = tracks,
            added = 1,
        )
    }

    private fun artist(name: String = "Artist") = com.henriquesebastiao.downtify.core.model.Artist(
        id = "a1",
        name = name,
        albums = emptyList(),
        tracks = emptyList(),
    )

    private fun newRepository(
        api: DowntifyApi = mockk(),
        webApi: WebApi = mockk(),
        sessionApi: ArtistPhotoSessionApi = mockk(),
        webStore: WebSessionSource = mockk<WebSessionSource>().also {
            every { it.current } returns null
        },
        downloader: ImageDownloader = mockk(),
    ): CoverEditRepository {
        val library = mockk<LibraryRepository>()
        every { library.library } returns MutableStateFlow(LibrarySnapshot(emptyList()))
        val sessions = mockk<SessionStore>()
        every { sessions.current } returns Session(
            baseUrl = "http://server",
            serverId = "s1",
            serverName = "Server",
            deviceId = "d1",
            token = "t1",
            role = "admin",
        )
        val apis = mockk<ApiFactory>()
        every { apis.create(any()) } returns api
        every { apis.createWeb(any()) } returns webApi
        every { apis.createArtistPhotoSession(any()) } returns sessionApi
        return CoverEditRepository(sessions, webStore, apis, library, downloader)
    }

    @Test
    fun `track cover candidates map to model`() = runTest {
        val api = mockk<DowntifyApi>()
        coEvery { api.trackCoverCandidates("t1", any()) } returns
            com.henriquesebastiao.downtify.core.network.dto.CoverCandidatesDto(
                items = listOf(
                    com.henriquesebastiao.downtify.core.network.dto.CoverCandidateDto(
                        source = "spotify",
                        url = "https://example.com/cover.jpg",
                        width = 300,
                        height = 300,
                    ),
                ),
            )
        val repo = newRepository(api = api)
        val result = repo.trackCoverCandidates(track())
        assertTrue(result is CoverCandidatesResult.Ok)
        val candidates = (result as CoverCandidatesResult.Ok).candidates
        assertEquals(1, candidates.size)
        assertEquals("spotify", candidates[0].source)
        assertEquals("https://example.com/cover.jpg", candidates[0].url)
        assertEquals(false, candidates[0].isDefault)
    }

    @Test
    fun `track cover candidates move Apple Music to front and mark default`() = runTest {
        val api = mockk<DowntifyApi>()
        coEvery { api.trackCoverCandidates("t1", any()) } returns
            com.henriquesebastiao.downtify.core.network.dto.CoverCandidatesDto(
                items = listOf(
                    com.henriquesebastiao.downtify.core.network.dto.CoverCandidateDto(
                        source = "spotify",
                        url = "https://example.com/spotify.jpg",
                        width = 300,
                        height = 300,
                    ),
                    com.henriquesebastiao.downtify.core.network.dto.CoverCandidateDto(
                        source = "itunes",
                        url = "https://example.com/apple.jpg",
                        width = 600,
                        height = 600,
                    ),
                    com.henriquesebastiao.downtify.core.network.dto.CoverCandidateDto(
                        source = "deezer",
                        url = "https://example.com/deezer.jpg",
                        width = 400,
                        height = 400,
                    ),
                ),
            )
        val repo = newRepository(api = api)
        val result = repo.trackCoverCandidates(track())
        assertTrue(result is CoverCandidatesResult.Ok)
        val candidates = (result as CoverCandidatesResult.Ok).candidates
        assertEquals(3, candidates.size)
        assertEquals("itunes", candidates[0].source)
        assertEquals("https://example.com/apple.jpg", candidates[0].url)
        assertEquals(true, candidates[0].isDefault)
        assertEquals("spotify", candidates[1].source)
        assertEquals(false, candidates[1].isDefault)
        assertEquals("deezer", candidates[2].source)
        assertEquals(false, candidates[2].isDefault)
    }

    @Test
    fun `track cover candidates keep server order when Apple Music absent`() = runTest {
        val api = mockk<DowntifyApi>()
        coEvery { api.trackCoverCandidates("t1", any()) } returns
            com.henriquesebastiao.downtify.core.network.dto.CoverCandidatesDto(
                items = listOf(
                    com.henriquesebastiao.downtify.core.network.dto.CoverCandidateDto(
                        source = "spotify",
                        url = "https://example.com/spotify.jpg",
                    ),
                    com.henriquesebastiao.downtify.core.network.dto.CoverCandidateDto(
                        source = "deezer",
                        url = "https://example.com/deezer.jpg",
                    ),
                ),
            )
        val repo = newRepository(api = api)
        val result = repo.trackCoverCandidates(track())
        assertTrue(result is CoverCandidatesResult.Ok)
        val candidates = (result as CoverCandidatesResult.Ok).candidates
        assertEquals("spotify", candidates[0].source)
        assertEquals("deezer", candidates[1].source)
        assertEquals(false, candidates.any { it.isDefault })
    }

    @Test
    fun `artist photo candidates move Apple Music to front and mark default`() = runTest {
        val webApi = mockk<WebApi>()
        coEvery { webApi.searchArtistArt("Artist") } returns listOf(
            com.henriquesebastiao.downtify.core.network.dto.ArtistPhotoCandidateDto(
                source = "spotify",
                name = "Artist",
                imageUrl = "https://example.com/spotify.jpg",
            ),
            com.henriquesebastiao.downtify.core.network.dto.ArtistPhotoCandidateDto(
                source = "itunes",
                name = "Artist",
                imageUrl = "https://example.com/apple.jpg",
            ),
        )
        coEvery { webApi.artistSpotifyCandidate(any(), any(), any()) } returns
            com.henriquesebastiao.downtify.core.network.dto.ArtistPhotoCandidateDto(
                source = "spotify",
                name = "Artist",
                imageUrl = "https://example.com/spotify2.jpg",
            )
        val repo = newRepository(webApi = webApi)
        val result = repo.artistPhotoCandidates(artist())
        assertTrue(result is CoverCandidatesResult.Ok)
        val candidates = (result as CoverCandidatesResult.Ok).candidates
        assertEquals(3, candidates.size)
        assertEquals("itunes", candidates[0].source)
        assertEquals("https://example.com/apple.jpg", candidates[0].url)
        assertEquals(true, candidates[0].isDefault)
        assertEquals("spotify", candidates[1].source)
        assertEquals(false, candidates[1].isDefault)
    }

    @Test
    fun `403 with admin_required maps to AdminRequired`() = runTest {
        val api = mockk<DowntifyApi>()
        coEvery { api.updateTrackCover(any(), any()) } throws HttpException(
            Response.error<Any>(403, """{"detail":{"code":"admin_required"}}""".toResponseBody()),
        )
        val repo = newRepository(api = api)
        val result = repo.updateTrackCover(track(), byteArrayOf(), "image/jpeg")
        assertEquals(CoverEditResult.AdminRequired, result)
    }

    @Test
    fun `404 on write route maps to Failed with status and code`() = runTest {
        val api = mockk<DowntifyApi>()
        coEvery { api.updateTrackCover(any(), any()) } throws HttpException(
            Response.error<Any>(404, """{"detail":{"code":"not_found"}}""".toResponseBody()),
        )
        val repo = newRepository(api = api)
        val result = repo.updateTrackCover(track(), byteArrayOf(), "image/jpeg")
        assertTrue(result is CoverEditResult.Failed)
        val failed = result as CoverEditResult.Failed
        assertEquals(404, failed.status)
        assertEquals("not_found", failed.code)
    }

    @Test
    fun `404 on candidate route still maps to Unsupported`() = runTest {
        val api = mockk<DowntifyApi>()
        coEvery { api.trackCoverCandidates("t1", any()) } throws HttpException(
            Response.error<Any>(404, "".toResponseBody()),
        )
        val repo = newRepository(api = api)
        val result = repo.trackCoverCandidates(track())
        assertEquals(CoverCandidatesResult.Unsupported, result)
    }

    @Test
    fun `409 file_not_writable maps to readable message`() = runTest {
        val api = mockk<DowntifyApi>()
        coEvery { api.updateTrackCover(any(), any()) } throws HttpException(
            Response.error<Any>(409, """{"detail":{"code":"file_not_writable"}}""".toResponseBody()),
        )
        val repo = newRepository(api = api)
        val result = repo.updateTrackCover(track(), byteArrayOf(), "image/jpeg")
        assertTrue(result is CoverEditResult.Failed)
        val failed = result as CoverEditResult.Failed
        assertEquals(409, failed.status)
        assertEquals("file_not_writable", failed.code)
    }

    @Test
    fun `413 maps to image too large message`() = runTest {
        val api = mockk<DowntifyApi>()
        coEvery { api.updateTrackCover(any(), any()) } throws HttpException(
            Response.error<Any>(413, "".toResponseBody()),
        )
        val repo = newRepository(api = api)
        val result = repo.updateTrackCover(track(), byteArrayOf(), "image/jpeg")
        assertTrue(result is CoverEditResult.Failed)
        assertEquals(413, (result as CoverEditResult.Failed).status)
    }

    @Test
    fun `album update with more than 200 tracks fails client side`() = runTest {
        val repo = newRepository()
        val result = repo.updateAlbumCover(album(201), byteArrayOf(), "image/jpeg")
        assertTrue(result is CoverEditResult.Failed)
        val failed = result as CoverEditResult.Failed
        assertEquals(400, failed.status)
        assertEquals("album_too_large", failed.code)
    }

    @Test
    fun `album update 400 album_not_found surfaces code`() = runTest {
        val api = mockk<DowntifyApi>()
        coEvery { api.updateAlbumCover(any(), any(), any()) } throws HttpException(
            Response.error<Any>(400, """{"detail":{"code":"album_not_found"}}""".toResponseBody()),
        )
        val repo = newRepository(api = api)
        val result = repo.updateAlbumCover(album(1), byteArrayOf(), "image/jpeg")
        assertTrue(result is CoverEditResult.Failed)
        val failed = result as CoverEditResult.Failed
        assertEquals(400, failed.status)
        assertEquals("album_not_found", failed.code)
    }

    @Test
    fun `album update with zero updated and no failures maps to album_not_found`() = runTest {
        val api = mockk<DowntifyApi>()
        coEvery { api.updateAlbumCover(any(), any(), any()) } returns AlbumCoverUpdateResponseDto(
            updated = 0,
            failed = emptyList(),
        )
        val repo = newRepository(api = api)
        val result = repo.updateAlbumCover(album(1), byteArrayOf(), "image/jpeg")
        assertTrue(result is CoverEditResult.Failed)
        val failed = result as CoverEditResult.Failed
        assertEquals(400, failed.status)
        assertEquals("album_not_found", failed.code)
    }

    @Test
    fun `album update per-track failure carries status and code`() = runTest {
        val api = mockk<DowntifyApi>()
        coEvery { api.updateAlbumCover(any(), any(), any()) } returns AlbumCoverUpdateResponseDto(
            updated = 0,
            failed = listOf(
                AlbumCoverUpdateFailureDto(
                    id = "t1",
                    error = "locked",
                    status = 409,
                    code = "file_not_writable",
                ),
            ),
        )
        val repo = newRepository(api = api)
        val result = repo.updateAlbumCover(album(1), byteArrayOf(), "image/jpeg")
        assertTrue(result is CoverEditResult.Failed)
        val failed = result as CoverEditResult.Failed
        assertEquals(409, failed.status)
        assertEquals("file_not_writable", failed.code)
    }

    @Test
    fun `track cover ok=false maps to failure`() = runTest {
        val api = mockk<DowntifyApi>()
        coEvery { api.updateTrackCover(any(), any()) } returns CoverUpdateResponseDto(
            ok = false,
            id = "t1",
            size = 0,
        )
        val repo = newRepository(api = api)
        val result = repo.updateTrackCover(track(), byteArrayOf(), "image/jpeg")
        assertTrue(result is CoverEditResult.Failed)
    }

    @Test
    fun `io exception maps to unreachable message`() = runTest {
        val api = mockk<DowntifyApi>()
        coEvery { api.trackCoverCandidates("t1", any()) } throws IOException()
        val repo = newRepository(api = api)
        val result = repo.trackCoverCandidates(track())
        assertTrue(result is CoverCandidatesResult.Failed)
    }

    @Test
    fun `bumpAlbumRevisions calls library batch method`() = runTest {
        val library = mockk<LibraryRepository>()
        every { library.library } returns MutableStateFlow(LibrarySnapshot(emptyList()))
        coEvery { library.bumpCoverRevisions(any()) } returns Unit
        val sessions = mockk<SessionStore>()
        every { sessions.current } returns Session(
            baseUrl = "http://server",
            serverId = "s1",
            serverName = "Server",
            deviceId = "d1",
            token = "t1",
            role = "admin",
        )
        val apis = mockk<ApiFactory>()
        val webStore = mockk<WebSessionSource>()
        every { webStore.current } returns null
        val repo = CoverEditRepository(sessions, webStore, apis, library, mockk())
        repo.bumpAlbumRevisions(album(3))
        coVerify { library.bumpCoverRevisions(listOf("t1", "t2", "t3")) }
    }

    @Test
    fun `artist photo from url fork downloads and uploads bytes`() = runTest {
        val api = mockk<DowntifyApi>()
        val downloader = mockk<ImageDownloader>()
        coEvery { downloader.download("https://x/photo.jpg") } returns
            ImageDownloadResult.Ok(byteArrayOf(1, 2, 3), "image/jpeg")
        coEvery { api.updateArtistPhoto(any(), any()) } returns
            com.henriquesebastiao.downtify.core.network.dto.ArtistPhotoUpdateResponseDto(
                ok = true,
                photoVersion = 5,
            )
        val repo = newRepository(api = api, downloader = downloader)
        val artist = com.henriquesebastiao.downtify.core.model.Artist(
            id = "a1",
            name = "Artist",
            albums = emptyList(),
            tracks = emptyList(),
        )
        val result = repo.updateArtistPhotoFromUrlFork(artist, "https://x/photo.jpg")
        assertTrue(result is CoverEditResult.Ok)
        assertEquals(5L, (result as CoverEditResult.Ok).newRevision)
    }

    @Test
    fun `downloadImageBytes returns unsupported format for non-image bytes`() = runTest {
        val downloader = mockk<ImageDownloader>()
        coEvery { downloader.download("https://x/file.txt") } returns
            ImageDownloadResult.UnsupportedFormat("text/plain")
        val repo = newRepository(downloader = downloader)
        val result = repo.downloadImageBytes("https://x/file.txt")
        assertTrue(result is ImageDownloadResult.UnsupportedFormat)
    }

    @Test
    fun `artist photo upload on fork server uses device-token route`() = runTest {
        val api = mockk<DowntifyApi>()
        val sessionApi = mockk<ArtistPhotoSessionApi>()
        coEvery { api.trackCoverCandidates(any(), any()) } returns
            com.henriquesebastiao.downtify.core.network.dto.CoverCandidatesDto(emptyList())
        coEvery { api.updateArtistPhoto(any(), any()) } returns
            com.henriquesebastiao.downtify.core.network.dto.ArtistPhotoUpdateResponseDto(
                ok = true,
                photoVersion = 3,
            )
        val repo = newRepository(api = api, sessionApi = sessionApi)
        repo.probe("t1")

        val artist = com.henriquesebastiao.downtify.core.model.Artist(
            id = "a1",
            name = "Artist",
            albums = emptyList(),
            tracks = emptyList(),
        )
        val result = repo.uploadArtistPhoto(artist, byteArrayOf(1, 2), "image/jpeg")

        assertTrue(result is CoverEditResult.Ok)
        assertEquals(3L, (result as CoverEditResult.Ok).newRevision)
        coVerify { api.updateArtistPhoto("Artist", any()) }
        coVerify(exactly = 0) { sessionApi.uploadArtistArt(any(), any(), any(), any()) }
    }

    @Test
    fun `artist photo upload on stock server with stale session clears and asks to sign in`() = runTest {
        val api = mockk<DowntifyApi>()
        val sessionApi = mockk<ArtistPhotoSessionApi>()
        val webStore = mockk<WebSessionSource>(relaxed = true)
        every { webStore.current } returns com.henriquesebastiao.downtify.core.network.session.WebSession(
            baseUrl = "http://server",
            username = "admin",
            cookie = "old",
        )
        coEvery { api.trackCoverCandidates(any(), any()) } throws HttpException(
            Response.error<Any>(404, "".toResponseBody()),
        )
        coEvery { sessionApi.uploadArtistArt(any(), any(), any(), any()) } throws HttpException(
            Response.error<Any>(401, "".toResponseBody()),
        )
        val repo = newRepository(api = api, sessionApi = sessionApi, webStore = webStore)
        repo.probe("t1")

        val artist = com.henriquesebastiao.downtify.core.model.Artist(
            id = "a1",
            name = "Artist",
            albums = emptyList(),
            tracks = emptyList(),
        )
        val result = repo.uploadArtistPhoto(artist, byteArrayOf(1, 2), "image/jpeg")

        assertEquals(CoverEditResult.WebSessionExpired, result)
        verify { webStore.clear() }
    }

    @Test
    fun `artist photo upload without fork support or session asks to sign in`() = runTest {
        val api = mockk<DowntifyApi>()
        coEvery { api.trackCoverCandidates(any(), any()) } throws HttpException(
            Response.error<Any>(404, "".toResponseBody()),
        )
        val repo = newRepository(api = api)
        repo.probe("t1")

        val artist = com.henriquesebastiao.downtify.core.model.Artist(
            id = "a1",
            name = "Artist",
            albums = emptyList(),
            tracks = emptyList(),
        )
        val result = repo.uploadArtistPhoto(artist, byteArrayOf(1, 2), "image/jpeg")

        assertEquals(CoverEditResult.WebSessionExpired, result)
    }

    @Test
    fun `401 on device-token route maps to unauthorized message`() = runTest {
        val api = mockk<DowntifyApi>()
        coEvery { api.trackCoverCandidates(any(), any()) } returns
            com.henriquesebastiao.downtify.core.network.dto.CoverCandidatesDto(emptyList())
        coEvery { api.updateArtistPhoto(any(), any()) } throws HttpException(
            Response.error<Any>(401, "".toResponseBody()),
        )
        val repo = newRepository(api = api)
        repo.probe("t1")

        val artist = com.henriquesebastiao.downtify.core.model.Artist(
            id = "a1",
            name = "Artist",
            albums = emptyList(),
            tracks = emptyList(),
        )
        val result = repo.uploadArtistPhoto(artist, byteArrayOf(1, 2), "image/jpeg")

        assertTrue(result is CoverEditResult.Failed)
        val failed = result as CoverEditResult.Failed
        assertEquals(401, failed.status)
        assertEquals("unauthorized", failed.code)
    }

    @Test
    fun `artistPhotoUrl builds authenticated device-token route with version`() = runTest {
        val webApi = mockk<WebApi>()
        coEvery { webApi.artistArt("Artist Name") } returns
            com.henriquesebastiao.downtify.core.network.dto.ArtistPhotoDto(
                photoUrl = "/downloads/.metadata/ArtistImage/Artist%20Name.jpg",
                photoVersion = 7,
            )
        val repo = newRepository(webApi = webApi)

        val artist = com.henriquesebastiao.downtify.core.model.Artist(
            id = "a1",
            name = "Artist Name",
            albums = emptyList(),
            tracks = emptyList(),
        )
        val url = repo.artistPhotoUrl(artist)

        assertEquals("http://server/api/v1/artists/Artist%20Name/photo?v=7", url)
    }

    @Test
    fun `artistPhotoUrl returns null when server reports no photo`() = runTest {
        val webApi = mockk<WebApi>()
        coEvery { webApi.artistArt("Artist") } returns com.henriquesebastiao.downtify.core.network.dto.ArtistPhotoDto(
            photoUrl = "",
            photoVersion = 0,
        )
        val repo = newRepository(webApi = webApi)

        val artist = com.henriquesebastiao.downtify.core.model.Artist(
            id = "a1",
            name = "Artist",
            albums = emptyList(),
            tracks = emptyList(),
        )
        val url = repo.artistPhotoUrl(artist)

        assertEquals(null, url)
    }

    @Test
    fun `bumpArtistPhoto makes artistPhotoUrl prefer the override version`() = runTest {
        val webApi = mockk<WebApi>()
        coEvery { webApi.artistArt("Artist") } returns
            com.henriquesebastiao.downtify.core.network.dto.ArtistPhotoDto(
                photoUrl = "/photo.jpg",
                photoVersion = 2,
            )
        val repo = newRepository(webApi = webApi)

        repo.bumpArtistPhoto(artist(), version = 5)
        val url = repo.artistPhotoUrl(artist())

        assertEquals("http://server/api/v1/artists/Artist/photo?v=5", url)
    }

    @Test
    fun `bumpArtistPhoto without version appends a local counter to the URL`() = runTest {
        val webApi = mockk<WebApi>()
        coEvery { webApi.artistArt("Artist") } returns
            com.henriquesebastiao.downtify.core.network.dto.ArtistPhotoDto(
                photoUrl = "/photo.jpg",
                photoVersion = 2,
            )
        val repo = newRepository(webApi = webApi)

        repo.bumpArtistPhoto(artist(), version = null)
        val url = repo.artistPhotoUrl(artist())

        assertEquals("http://server/api/v1/artists/Artist/photo?v=2-1", url)
    }

    @Test
    fun `bumpArtistPhoto keys are case and fold insensitive`() = runTest {
        val webApi = mockk<WebApi>()
        coEvery { webApi.artistArt(any()) } returns
            com.henriquesebastiao.downtify.core.network.dto.ArtistPhotoDto(
                photoUrl = "/photo.jpg",
                photoVersion = 1,
            )
        val repo = newRepository(webApi = webApi)

        repo.bumpArtistPhoto(artist("Arcángel"), version = 9)
        val url = repo.artistPhotoUrl(artist("arcangel"))

        assertEquals("http://server/api/v1/artists/arcangel/photo?v=9", url)
    }

    @Test
    fun `signalArtistPhotoChanged carries the version`() = runTest {
        val repo = newRepository()
        val received = CompletableDeferred<ArtistPhotoChange>()
        backgroundScope.launch {
            repo.artistPhotoChanged.collect { change ->
                received.complete(change)
            }
        }
        yield()

        repo.signalArtistPhotoChanged(artist(), version = 7L)
        advanceUntilIdle()

        assertEquals(ArtistPhotoChange("Artist", 7L), received.await())
    }

    @Test
    fun `artistPhotoUrl retries once when no version is available`() = runTest {
        val webApi = mockk<WebApi>()
        coEvery { webApi.artistArt("Artist") }
            .returnsMany(
                com.henriquesebastiao.downtify.core.network.dto.ArtistPhotoDto(
                    photoUrl = "/photo.jpg",
                    photoVersion = 0,
                ),
                com.henriquesebastiao.downtify.core.network.dto.ArtistPhotoDto(
                    photoUrl = "/photo.jpg",
                    photoVersion = 4,
                ),
            )
        val repo = newRepository(webApi = webApi)

        val url = repo.artistPhotoUrl(artist())

        assertEquals("http://server/api/v1/artists/Artist/photo?v=4", url)
    }

    @Test
    fun `artistPhotoUrl returns null when retry still yields no version`() = runTest {
        val webApi = mockk<WebApi>()
        coEvery { webApi.artistArt("Artist") } returns
            com.henriquesebastiao.downtify.core.network.dto.ArtistPhotoDto(
                photoUrl = "/photo.jpg",
                photoVersion = 0,
            )
        val repo = newRepository(webApi = webApi)

        val url = repo.artistPhotoUrl(artist())

        assertNull(url)
    }

    @Test
    fun `artistPhotoUrl builds url from version when photo_url is blank`() = runTest {
        val webApi = mockk<WebApi>()
        coEvery { webApi.artistArt("Artist") } returns
            com.henriquesebastiao.downtify.core.network.dto.ArtistPhotoDto(
                photoUrl = "",
                photoVersion = 1700,
            )
        val repo = newRepository(webApi = webApi)

        val url = repo.artistPhotoUrl(artist())

        assertEquals("http://server/api/v1/artists/Artist/photo?v=1700", url)
    }

    @Test
    fun `bumpArtistPhoto with equal version still changes the url`() = runTest {
        val webApi = mockk<WebApi>()
        coEvery { webApi.artistArt("Artist") } returns
            com.henriquesebastiao.downtify.core.network.dto.ArtistPhotoDto(
                photoUrl = "/photo.jpg",
                photoVersion = 5,
            )
        val repo = newRepository(webApi = webApi)

        repo.bumpArtistPhoto(artist(), version = 5)
        val first = repo.artistPhotoUrl(artist())
        repo.bumpArtistPhoto(artist(), version = 5)
        val second = repo.artistPhotoUrl(artist())

        assertEquals("http://server/api/v1/artists/Artist/photo?v=5", first)
        assertEquals("http://server/api/v1/artists/Artist/photo?v=5-1", second)
    }

    @Test
    fun `artistPhotoUrl initializes override so a same version write refreshes`() = runTest {
        val webApi = mockk<WebApi>()
        coEvery { webApi.artistArt("Artist") } returns
            com.henriquesebastiao.downtify.core.network.dto.ArtistPhotoDto(
                photoUrl = "/photo.jpg",
                photoVersion = 5,
            )
        val repo = newRepository(webApi = webApi)

        val before = repo.artistPhotoUrl(artist())
        repo.bumpArtistPhoto(artist(), version = 5)
        val after = repo.artistPhotoUrl(artist())

        assertEquals("http://server/api/v1/artists/Artist/photo?v=5", before)
        assertEquals("http://server/api/v1/artists/Artist/photo?v=5-1", after)
    }
}

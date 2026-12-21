package com.henriquesebastiao.downtify.core.data.library

import com.henriquesebastiao.downtify.core.model.Track
import com.henriquesebastiao.downtify.core.network.ApiFactory
import com.henriquesebastiao.downtify.core.network.DowntifyApi
import com.henriquesebastiao.downtify.core.network.WebApi
import com.henriquesebastiao.downtify.core.network.session.Session
import com.henriquesebastiao.downtify.core.network.session.SessionStore
import com.henriquesebastiao.downtify.core.network.session.WebSessionSource
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response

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

    private fun newRepository(api: DowntifyApi = mockk(), webApi: WebApi = mockk()): CoverEditRepository {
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
        val webStore = mockk<WebSessionSource>()
        every { webStore.current } returns null
        return CoverEditRepository(sessions, webStore, apis, library)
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
    fun `413 maps to image too large message`() = runTest {
        val api = mockk<DowntifyApi>()
        coEvery { api.updateTrackCover(any(), any()) } throws HttpException(
            Response.error<Any>(413, "".toResponseBody()),
        )
        val repo = newRepository(api = api)
        val result = repo.updateTrackCover(track(), byteArrayOf(), "image/jpeg")
        assertTrue(result is CoverEditResult.Failed)
        assertEquals("Image too large", (result as CoverEditResult.Failed).message)
    }

    @Test
    fun `io exception maps to unreachable message`() = runTest {
        val api = mockk<DowntifyApi>()
        coEvery { api.trackCoverCandidates("t1", any()) } throws IOException()
        val repo = newRepository(api = api)
        val result = repo.trackCoverCandidates(track())
        assertTrue(result is CoverCandidatesResult.Failed)
    }
}

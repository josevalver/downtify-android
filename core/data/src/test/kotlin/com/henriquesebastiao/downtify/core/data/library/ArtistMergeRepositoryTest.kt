package com.henriquesebastiao.downtify.core.data.library

import com.henriquesebastiao.downtify.core.model.Track
import com.henriquesebastiao.downtify.core.network.ApiFactory
import com.henriquesebastiao.downtify.core.network.DowntifyApi
import com.henriquesebastiao.downtify.core.network.dto.TrackMetadataBatchRequest
import com.henriquesebastiao.downtify.core.network.dto.TrackMetadataBatchResponse
import com.henriquesebastiao.downtify.core.network.dto.TrackMetadataResult
import com.henriquesebastiao.downtify.core.network.session.Session
import com.henriquesebastiao.downtify.core.network.session.SessionStore
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtistMergeRepositoryTest {

    private fun track(id: String, albumArtist: String = "Arcangel", artistId: String = "art-$id") = Track(
        id = id,
        file = "$albumArtist - $id.flac",
        title = "Song $id",
        artist = albumArtist,
        artists = listOf(albumArtist),
        album = "Album",
        albumArtist = albumArtist,
        albumId = "alb-$id",
        artistId = artistId,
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

    private fun newRepository(tracks: List<Track>, api: DowntifyApi): ArtistMergeRepository {
        val library = mockk<LibraryRepository>()
        every { library.library } returns MutableStateFlow(LibrarySnapshot(tracks))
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
        return ArtistMergeRepository(library, sessions, apis)
    }

    private fun apiReturning(
        onRequest: (TrackMetadataBatchRequest) -> TrackMetadataBatchResponse =
            { request -> TrackMetadataBatchResponse(request.trackIds.map { TrackMetadataResult(it, true) }) },
    ) = mockk<DowntifyApi>().also { api ->
        coEvery { api.editTracksMetadataBatch(any()) } answers {
            onRequest(firstArg<TrackMetadataBatchRequest>())
        }
    }

    @Test
    fun `only exact raw album artist matches merge and Various Artists is never touched`() {
        val tracks = listOf(
            track("t1", albumArtist = "Arcangel"),
            track("t2", albumArtist = "arcangel"),
            track("t3", albumArtist = "Arcángel"),
            track("t4", albumArtist = "Arcangel "),
            track("t5", albumArtist = "Various Artists"),
            track("t6", albumArtist = "various artists"),
        )
        val repository = newRepository(tracks, apiReturning())

        assertEquals(listOf("t1"), repository.tracksToMerge("Arcangel").map { it.id })
        assertTrue(repository.tracksToMerge("Various Artists").isEmpty())
        assertTrue(repository.tracksToMerge("various artists").isEmpty())
    }

    @Test
    fun `exactly 500 tracks stay in one request`() = runTest {
        val requests = mutableListOf<TrackMetadataBatchRequest>()
        val api = apiReturning { request ->
            requests += request
            TrackMetadataBatchResponse(request.trackIds.map { TrackMetadataResult(it, true) })
        }
        val tracks = (1..500).map { track("t$it") }
        val repository = newRepository(tracks, api)

        val result = repository.merge("Arcangel", "Arcángel")

        assertEquals(listOf(500), requests.map { it.trackIds.size })
        assertEquals(500, requests.single().trackIds.toSet().size)
        assertEquals("Arcángel", requests.single().changes.albumArtist)
        assertEquals(500, result.total)
        assertEquals(500, result.changed)
        assertTrue(result.failures.isEmpty())
        assertNull(repository.mergeProgress.value)
    }

    @Test
    fun `more than 500 tracks split into chunks of at most 500`() = runTest {
        val requests = mutableListOf<TrackMetadataBatchRequest>()
        val api = apiReturning { request ->
            requests += request
            TrackMetadataBatchResponse(request.trackIds.map { TrackMetadataResult(it, true) })
        }
        val tracks = (1..1001).map { track("t$it") }
        val repository = newRepository(tracks, api)

        val result = repository.merge("Arcangel", "Arcángel")

        assertEquals(listOf(500, 500, 1), requests.map { it.trackIds.size })
        val allIds = requests.flatMap { it.trackIds }
        assertEquals(tracks.map { it.id }.toSet(), allIds.toSet())
        assertEquals(1001, allIds.size)
        assertEquals(1001, result.changed)
        assertTrue(result.failures.isEmpty())
    }

    @Test
    fun `per track failures do not abort later chunks and progress resets`() = runTest {
        val requests = mutableListOf<TrackMetadataBatchRequest>()
        val progressSeen = mutableListOf<MergeProgress?>()
        lateinit var repository: ArtistMergeRepository
        val api = apiReturning { request ->
            requests += request
            progressSeen += repository.mergeProgress.value
            TrackMetadataBatchResponse(
                request.trackIds.map { id ->
                    if (id == "t1") {
                        TrackMetadataResult(id = id, ok = false, status = 422, error = "bad tag")
                    } else {
                        TrackMetadataResult(id = id, ok = true)
                    }
                },
            )
        }
        val tracks = (1..501).map { track("t$it") }
        repository = newRepository(tracks, api)

        val result = repository.merge("Arcangel", "Arcángel")

        assertEquals(listOf(500, 1), requests.map { it.trackIds.size })
        assertEquals(501, result.total)
        assertEquals(500, result.changed)
        assertEquals(1, result.failures.size)
        assertTrue(result.failures.single().contains("t1"))
        assertTrue(result.failures.single().contains("bad tag"))
        assertEquals(0, progressSeen[0]?.processed)
        assertEquals(501, progressSeen[0]?.total)
        assertEquals(500, progressSeen[1]?.processed)
        assertNull(repository.mergeProgress.value)
    }
}

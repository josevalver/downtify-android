package com.henriquesebastiao.downtify.core.data.library

import com.henriquesebastiao.downtify.core.model.ArtistAddState
import com.henriquesebastiao.downtify.core.model.ArtistAddStatus
import com.henriquesebastiao.downtify.core.network.ApiFactory
import com.henriquesebastiao.downtify.core.network.session.Session
import com.henriquesebastiao.downtify.core.network.session.SessionStore
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ArtistAddsRepositoryTest {

    private val server = MockWebServer()
    private lateinit var testScope: CoroutineScope
    private lateinit var repository: ArtistAddsRepository

    @Before
    fun setUp() {
        server.start()
        testScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val session = Session(
            baseUrl = baseUrl(),
            serverId = "s1",
            serverName = "Test",
            deviceId = "d1",
            token = "device-token",
            role = "admin",
        )
        val sessions = mockk<SessionStore>()
        every { sessions.current } returns session
        every { sessions.session } returns MutableStateFlow(session)

        val authInterceptor = Interceptor { chain ->
            chain.proceed(
                chain.request().newBuilder()
                    .header("Authorization", "Bearer device-token")
                    .build(),
            )
        }
        val defaultClient = OkHttpClient.Builder().addInterceptor(authInterceptor).build()
        repository = ArtistAddsRepository(
            sessions = sessions,
            apis = ApiFactory(defaultClient, OkHttpClient()),
            scope = testScope,
        )
    }

    @After
    fun tearDown() {
        testScope.cancel()
        server.close()
    }

    @Test
    fun `parses added artist rows with all statuses`() = runTest {
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .body(
                    """
                    {
                        "entries": [
                            {
                                "artist_add_id": "aa1",
                                "artist_id": "a1",
                                "name": "Artist",
                                "state": "added",
                                "status": "downloading",
                                "requested_tracks": 10,
                                "present_tracks": 3,
                                "failed_tracks": 0,
                                "pending_tracks": 7
                            },
                            {
                                "artist_add_id": "aa2",
                                "artist_id": "a2",
                                "name": "Other",
                                "state": "added",
                                "status": "some_failed",
                                "requested_tracks": 5,
                                "present_tracks": 4,
                                "failed_tracks": 1,
                                "pending_tracks": 0
                            }
                        ]
                    }
                    """.trimIndent(),
                )
                .build(),
        )

        val result = repository.refresh()
        assertTrue(result is ArtistAddsRefreshResult.Ok)

        val items = repository.artistAdds.first()
        assertEquals(2, items.size)
        val first = items[0]
        assertEquals("aa1", first.artistAddId)
        assertEquals("a1", first.artistId)
        assertEquals(ArtistAddState.Added, first.state)
        assertEquals(ArtistAddStatus.Downloading, first.status)
        assertEquals(10, first.requestedTracks)
        assertEquals(3, first.presentTracks)

        val request = server.takeRequest()
        assertEquals("/api/v1/artists/added", request.url.encodedPath)
        assertEquals("limit=1000", request.url.query)
        assertEquals("Bearer device-token", request.headers["Authorization"])
    }

    @Test
    fun `empty list clears cached rows`() = runTest {
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .body("""{"entries":[]}""")
                .build(),
        )

        val result = repository.refresh()
        assertTrue(result is ArtistAddsRefreshResult.Ok)
        assertTrue(repository.artistAdds.first().isEmpty())
    }

    @Test
    fun `server error returns Failed and keeps cache empty`() = runTest {
        server.enqueue(
            MockResponse.Builder()
                .code(500)
                .body("""{"detail":"server error"}""")
                .build(),
        )

        val result = repository.refresh()
        assertEquals(ArtistAddsRefreshResult.Failed(500), result)
        assertTrue(repository.artistAdds.first().isEmpty())
    }

    @Test
    fun `markAdded inserts a local row`() = runTest {
        repository.markAdded("a1", "Artist")

        val items = repository.artistAdds.first()
        assertEquals(1, items.size)
        assertEquals("a1", items.single().artistId)
        assertEquals("Artist", items.single().name)
        assertEquals(ArtistAddState.Added, items.single().state)
        assertEquals(ArtistAddStatus.Queued, items.single().status)
    }

    @Test
    fun `markAdded keeps existing server data`() = runTest {
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .body(
                    """
                    {
                        "entries": [
                            {
                                "artist_add_id": "aa1",
                                "artist_id": "a1",
                                "name": "Artist",
                                "state": "added",
                                "status": "downloading",
                                "requested_tracks": 10,
                                "present_tracks": 3,
                                "failed_tracks": 0,
                                "pending_tracks": 7
                            }
                        ]
                    }
                    """.trimIndent(),
                )
                .build(),
        )
        repository.refresh()
        repository.markAdded("a1", "Artist")

        val item = repository.artistAdds.first().single()
        assertEquals("aa1", item.artistAddId)
        assertEquals(ArtistAddState.Added, item.state)
        assertEquals(ArtistAddStatus.Downloading, item.status)
        assertEquals(10, item.requestedTracks)
    }

    private fun baseUrl() = server.url("/").toString().trimEnd('/')
}

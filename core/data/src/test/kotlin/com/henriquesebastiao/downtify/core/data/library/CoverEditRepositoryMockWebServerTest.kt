package com.henriquesebastiao.downtify.core.data.library

import com.henriquesebastiao.downtify.core.model.Artist
import com.henriquesebastiao.downtify.core.network.ApiFactory
import com.henriquesebastiao.downtify.core.network.ImageDownloadResult
import com.henriquesebastiao.downtify.core.network.ImageDownloader
import com.henriquesebastiao.downtify.core.network.session.Session
import com.henriquesebastiao.downtify.core.network.session.SessionStore
import com.henriquesebastiao.downtify.core.network.session.WebSession
import com.henriquesebastiao.downtify.core.network.session.WebSessionSource
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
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

class CoverEditRepositoryMockWebServerTest {

    private val server = MockWebServer()
    private lateinit var repository: CoverEditRepository
    private val webStore = FakeWebSessionSource()

    @Before
    fun setUp() {
        server.start()
        val sessions = mockk<SessionStore>()
        every { sessions.current } returns Session(
            baseUrl = baseUrl(),
            serverId = "s1",
            serverName = "Test",
            deviceId = "d1",
            token = "device-token",
            role = "admin",
        )
        val library = mockk<LibraryRepository>()
        every { library.library } returns MutableStateFlow(LibrarySnapshot(emptyList()))
        val downloader = mockk<ImageDownloader>()
        coEvery { downloader.download(any()) } returns
            ImageDownloadResult.Failed("offline")

        val authInterceptor = Interceptor { chain ->
            chain.proceed(
                chain.request().newBuilder()
                    .header("Authorization", "Bearer device-token")
                    .build(),
            )
        }
        val defaultClient = OkHttpClient.Builder().addInterceptor(authInterceptor).build()
        repository = CoverEditRepository(
            sessions = sessions,
            webStore = webStore,
            apis = ApiFactory(defaultClient, OkHttpClient()),
            library = library,
            downloader = downloader,
        )
    }

    @After
    fun tearDown() = server.close()

    @Test
    fun `fork-capable server uses device-token artist photo route and sends bearer token`() = runTest {
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .body("""{"items":[]}""")
                .build(),
        )
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .body("""{"ok":true,"photo_version":7}""")
                .build(),
        )

        repository.probe("t1")
        val result = repository.uploadArtistPhoto(
            Artist(id = "a1", name = "Artist", albums = emptyList(), tracks = emptyList()),
            byteArrayOf(1, 2),
            "image/jpeg",
        )

        assertTrue(result is CoverEditResult.Ok)
        assertEquals(7L, (result as CoverEditResult.Ok).newRevision)

        val probeRequest = server.takeRequest()
        assertEquals("/api/v1/tracks/t1/cover/candidates", probeRequest.url.encodedPath)
        assertEquals("Bearer device-token", probeRequest.headers["Authorization"])

        val writeRequest = server.takeRequest()
        assertEquals("/api/v1/artists/Artist/photo", writeRequest.url.encodedPath)
        assertEquals("Bearer device-token", writeRequest.headers["Authorization"])
        assertEquals(0, server.requestCount - 2)
    }

    @Test
    fun `stock server with expired web session clears session and returns WebSessionExpired`() = runTest {
        webStore.save(WebSession(baseUrl(), "admin", "expired"))
        server.enqueue(
            MockResponse.Builder()
                .code(404)
                .body("""{"detail":"not found"}""")
                .build(),
        )
        server.enqueue(
            MockResponse.Builder()
                .code(401)
                .body("""{"detail":"Not signed in"}""")
                .build(),
        )

        repository.probe("t1")
        val result = repository.uploadArtistPhoto(
            Artist(id = "a1", name = "Artist", albums = emptyList(), tracks = emptyList()),
            byteArrayOf(1, 2),
            "image/jpeg",
        )

        assertEquals(CoverEditResult.WebSessionExpired, result)
        assertEquals(null, webStore.current)

        val probeRequest = server.takeRequest()
        assertEquals("/api/v1/tracks/t1/cover/candidates", probeRequest.url.encodedPath)

        val writeRequest = server.takeRequest()
        assertEquals("/api/artists/art/upload", writeRequest.url.encodedPath)
        assertEquals(0, server.requestCount - 2)
    }

    @Test
    fun `fork route 401 maps to failed with unauthorized code`() = runTest {
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .body("""{"items":[]}""")
                .build(),
        )
        server.enqueue(
            MockResponse.Builder()
                .code(401)
                .body("""{"detail":{"code":"token_revoked"}}""")
                .build(),
        )

        repository.probe("t1")
        val result = repository.uploadArtistPhoto(
            Artist(id = "a1", name = "Artist", albums = emptyList(), tracks = emptyList()),
            byteArrayOf(1, 2),
            "image/jpeg",
        )

        assertTrue(result is CoverEditResult.Failed)
        val failed = result as CoverEditResult.Failed
        assertEquals(401, failed.status)
        assertEquals("token_revoked", failed.code)
    }

    private fun baseUrl() = server.url("/").toString().trimEnd('/')

    private class FakeWebSessionSource : WebSessionSource {
        private var value: WebSession? = null
        override val current: WebSession? get() = value
        override fun save(session: WebSession) {
            value = session
        }
        override fun clear() {
            value = null
        }
    }
}

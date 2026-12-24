package com.henriquesebastiao.downtify.core.data.report

import com.henriquesebastiao.downtify.core.network.ApiFactory
import com.henriquesebastiao.downtify.core.network.session.Session
import com.henriquesebastiao.downtify.core.network.session.SessionStore
import io.mockk.every
import io.mockk.mockk
import java.io.IOException
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ReportRepositoryTest {
    private val server = MockWebServer()
    private val sessions = mockk<SessionStore>()
    private lateinit var repository: ReportRepository

    @Before
    fun setUp() {
        server.start()
        every { sessions.current } returns Session(
            baseUrl = baseUrl(),
            serverId = "server",
            serverName = "Test",
            deviceId = "device",
            token = "device-token",
        )
        repository = ReportRepository(
            sessions = sessions,
            apis = ApiFactory(OkHttpClient(), OkHttpClient()),
        )
    }

    @After
    fun tearDown() = server.close()

    @Test
    fun `201 queues a new report`() = runTest {
        server.enqueue(
            MockResponse.Builder().code(201).body("""{"id":"r7b2","state":"open"}""").build(),
        )

        val result = repository.send("track-42", "wrong_song", "It is a cover.")

        assertTrue(result is ReportResult.Sent)
        assertEquals("r7b2", (result as ReportResult.Sent).reportId)
        assertEquals("/api/v1/reports", server.takeRequest().url.encodedPath)
    }

    @Test
    fun `200 means a duplicate open report`() = runTest {
        server.enqueue(
            MockResponse.Builder().code(200).body("""{"id":"r7b2","state":"open"}""").build(),
        )

        val result = repository.send("track-42", "wrong_song", "")

        assertTrue(result is ReportResult.Duplicate)
        assertEquals("r7b2", (result as ReportResult.Duplicate).reportId)
    }

    @Test
    fun `404 maps to track not found`() = runTest {
        server.enqueue(MockResponse.Builder().code(404).body("{}").build())

        val result = repository.send("track-42", "wrong_song", "")

        assertTrue(result is ReportResult.Failed)
        assertEquals("track_not_found", (result as ReportResult.Failed).reason)
    }

    @Test
    fun `422 maps to invalid`() = runTest {
        server.enqueue(MockResponse.Builder().code(422).body("{}").build())

        val result = repository.send("track-42", "wrong_song", "")

        assertTrue(result is ReportResult.Failed)
        assertEquals("invalid", (result as ReportResult.Failed).reason)
    }

    @Test
    fun `429 maps to rate limited`() = runTest {
        server.enqueue(MockResponse.Builder().code(429).body("{}").build())

        val result = repository.send("track-42", "wrong_song", "")

        assertTrue(result is ReportResult.Failed)
        assertEquals("rate_limited", (result as ReportResult.Failed).reason)
    }

    @Test
    fun `network error maps to network`() = runTest {
        val apis = mockk<ApiFactory>()
        every { apis.create(any()) } throws IOException("unreachable")
        repository = ReportRepository(sessions = sessions, apis = apis)

        val result = repository.send("track-42", "wrong_song", "")

        assertTrue(result is ReportResult.Failed)
        assertEquals("network", (result as ReportResult.Failed).reason)
    }

    @Test
    fun `no session maps to unavailable without a network call`() = runTest {
        every { sessions.current } returns null

        val result = repository.send("track-42", "wrong_song", "")

        assertTrue(result is ReportResult.Failed)
        assertEquals("unavailable", (result as ReportResult.Failed).reason)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `note is clamped to 2000 characters`() = runTest {
        server.enqueue(
            MockResponse.Builder().code(201).body("""{"id":"r1","state":"open"}""").build(),
        )
        val longNote = "x".repeat(3_000)

        repository.send("track-42", "wrong_song", longNote)

        val body = server.takeRequest().body?.utf8().orEmpty()
        assertTrue(body.contains("\"note\":\"" + "x".repeat(2_000) + "\""))
    }

    private fun baseUrl() = server.url("/").toString().trimEnd('/')
}

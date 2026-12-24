package com.henriquesebastiao.downtify.core.network.github

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class GitHubReleasesApiTest {
    private val server = MockWebServer()
    private val client = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .build()

    @Before
    fun setUp() {
        server.start()
    }

    @After
    fun tearDown() {
        server.close()
    }

    private fun url() = server.url("/repos/josevalver/downtify-android/releases/latest").toString()
        .replace(server.hostName, "api.github.com")
        .replace(":${server.port}", "")

    private fun apiForMock(): GitHubReleasesApi {
        val mockClient = client.newBuilder()
            .addInterceptor { chain ->
                val original = chain.request()
                val newUrl = original.url.newBuilder()
                    .host(server.hostName)
                    .port(server.port)
                    .scheme("http")
                    .build()
                chain.proceed(original.newBuilder().url(newUrl).build())
            }
            .build()
        return GitHubReleasesApi(mockClient, "josevalver/downtify-android")
    }

    @Test
    fun parsesReleaseWithDigestAndReturnsEtag() = runTest {
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .addHeader("ETag", "\"abc123\"")
                .body(
                    """
                    {
                        "id": 42,
                        "tag_name": "debug-1234567",
                        "name": "v0.5.0",
                        "body": "Bug fixes",
                        "published_at": "2026-12-24T00:00:00Z",
                        "assets": [
                            {
                                "id": 99,
                                "name": "downtify-debug-1234567.apk",
                                "size": 116000000,
                                "content_type": "application/vnd.android.package-archive",
                                "digest": "sha256:abcdef0123456789",
                                "browser_download_url": "https://github.com/josevalver/downtify-android/releases/download/debug-1234567/downtify-debug-1234567.apk"
                            }
                        ]
                    }
                    """.trimIndent(),
                )
                .build(),
        )

        val result = apiForMock().latest(null) as GitHubReleasesApi.Result.Success

        assertEquals(42, result.release.id)
        assertEquals("debug-1234567", result.release.tag)
        assertEquals("sha256:abcdef0123456789", result.release.asset.digest)
        assertEquals("\"abc123\"", result.etag)
        assertEquals("1234567", result.release.tagSha)
    }

    @Test
    fun returnsNotModifiedOn304() = runTest {
        server.enqueue(MockResponse.Builder().code(304).build())
        assertEquals(GitHubReleasesApi.Result.NotModified, apiForMock().latest("\"old\""))
        assertEquals("\"old\"", server.takeRequest().headers["If-None-Match"])
    }

    @Test
    fun rateLimitedReturnsResetTime() = runTest {
        server.enqueue(
            MockResponse.Builder()
                .code(429)
                .addHeader("X-RateLimit-Reset", "1735000000")
                .body("rate limited")
                .build(),
        )
        val result = apiForMock().latest(null) as GitHubReleasesApi.Result.RateLimited
        assertEquals(1735000000_000L, result.resetAtMillis)
    }

    @Test
    fun forbiddenReturnsMessage() = runTest {
        server.enqueue(MockResponse.Builder().code(403).body("blocked").build())
        val result = apiForMock().latest(null) as GitHubReleasesApi.Result.Forbidden
        assertEquals("blocked", result.message)
    }

    @Test
    fun legacyAssetNameIsSelected() = runTest {
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .body(
                    """
                    {
                        "id": 1,
                        "tag_name": "debug-7654321",
                        "name": "old",
                        "published_at": "",
                        "assets": [
                            { "id": 1, "name": "source.zip", "size": 1, "content_type": "application/zip", "browser_download_url": "https://x/z.zip" },
                            { "id": 2, "name": "app-debug.apk", "size": 2, "content_type": "application/octet-stream", "browser_download_url": "https://x/a.apk" }
                        ]
                    }
                    """.trimIndent(),
                )
                .build(),
        )
        val result = apiForMock().latest(null) as GitHubReleasesApi.Result.Success
        assertEquals("app-debug.apk", result.release.asset.name)
    }

    @Test
    fun missingApkAssetReturnsError() = runTest {
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .body(
                    """
                    {
                        "id": 1,
                        "tag_name": "debug-1",
                        "assets": [{ "id": 1, "name": "notes.txt", "size": 1, "content_type": "text/plain", "browser_download_url": "https://x/n.txt" }]
                    }
                    """.trimIndent(),
                )
                .build(),
        )
        val result = apiForMock().latest(null)
        assertTrue(result is GitHubReleasesApi.Result.Error)
    }

    @Test
    fun missingDigestStillParses() = runTest {
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .body(
                    """
                    {
                        "id": 1,
                        "tag_name": "debug-1",
                        "assets": [
                            { "id": 1, "name": "d.apk", "size": 1, "content_type": "application/vnd.android.package-archive", "browser_download_url": "https://x/d.apk" }
                        ]
                    }
                    """.trimIndent(),
                )
                .build(),
        )
        val result = apiForMock().latest(null) as GitHubReleasesApi.Result.Success
        assertNull(result.release.asset.digest)
    }

    @Test
    fun bodyExceedingMaxSizeReturnsError() = runTest {
        val oversized = ByteArray(1_024 * 1_024 + 1) { 'x'.code.toByte() }
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .body(String(oversized, Charsets.UTF_8))
                .build(),
        )
        val result = apiForMock().latest(null)
        assertTrue(result is GitHubReleasesApi.Result.Error)
    }
}

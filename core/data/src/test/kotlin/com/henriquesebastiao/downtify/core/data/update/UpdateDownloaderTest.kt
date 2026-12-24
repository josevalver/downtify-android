package com.henriquesebastiao.downtify.core.data.update

import com.henriquesebastiao.downtify.core.model.AppRelease
import com.henriquesebastiao.downtify.core.model.ReleaseAsset
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class UpdateDownloaderTest {
    private val server = MockWebServer()
    private val client = OkHttpClient()
    private val downloader = UpdateDownloader(client)
    private lateinit var part: File

    @Before
    fun setUp() {
        server.start()
        part = File.createTempFile("update", ".part")
        part.delete()
    }

    @After
    fun tearDown() {
        server.close()
        part.delete()
    }

    private fun url() = server.url("/update.apk").toString()

    private fun release(asset: ReleaseAsset) = AppRelease(
        id = 1,
        tag = "debug-1",
        name = "",
        body = "",
        publishedAt = "",
        asset = asset,
    )

    private fun asset(size: Long, digest: String? = null) = ReleaseAsset(
        id = 1,
        name = "update.apk",
        size = size,
        contentType = "application/vnd.android.package-archive",
        digest = digest,
        downloadUrl = url(),
    )

    @Test
    fun downloadsWholeFileAndVerifiesDigest() = runTest {
        server.enqueue(MockResponse.Builder().code(200).body("0123456789").build())
        val digest = sha256("0123456789")
        val result = downloader.download(release(asset(10, "sha256:$digest")), part)
        assertTrue(result is UpdateDownloader.Result.Success)
        assertEquals("0123456789", part.readText())
    }

    @Test
    fun wrongSizeFails() = runTest {
        server.enqueue(MockResponse.Builder().code(200).body("0123456789").build())
        val result = downloader.download(release(asset(5, "sha256:${sha256("0123456789")}")), part)
        assertTrue(result is UpdateDownloader.Result.Failed)
    }

    @Test
    fun bodyLongerThanDeclaredSizeFailsAndDeletesPart() = runTest {
        server.enqueue(MockResponse.Builder().code(200).body("1234").build())
        val result = downloader.download(release(asset(3, "sha256:${sha256("1234")}")), part)
        assertTrue(result is UpdateDownloader.Result.Failed)
        assertFalse(part.exists())
    }

    @Test
    fun missingDigestFails() = runTest {
        server.enqueue(MockResponse.Builder().code(200).body("0123456789").build())
        val result = downloader.download(release(asset(10)), part)
        assertTrue(result is UpdateDownloader.Result.Failed)
    }

    @Test
    fun wrongDigestPrefixFails() = runTest {
        server.enqueue(MockResponse.Builder().code(200).body("0123456789").build())
        val result = downloader.download(release(asset(10, "md5:${sha256("0123456789")}")), part)
        assertTrue(result is UpdateDownloader.Result.Failed)
    }

    @Test
    fun malformedDigestFails() = runTest {
        server.enqueue(MockResponse.Builder().code(200).body("0123456789").build())
        val result = downloader.download(release(asset(10, "sha256:not-hex")), part)
        assertTrue(result is UpdateDownloader.Result.Failed)
    }

    @Test
    fun digestMismatchRetriesOnce() = runTest {
        server.enqueue(MockResponse.Builder().code(200).body("bad").build())
        server.enqueue(MockResponse.Builder().code(200).body("bad").build())
        val digest = sha256("good")
        val result = downloader.download(release(asset(3, "sha256:$digest")), part)
        assertTrue(result is UpdateDownloader.Result.Failed)
    }

    @Test
    fun digestMatchSucceeds() = runTest {
        server.enqueue(MockResponse.Builder().code(200).body("good").build())
        val digest = sha256("good")
        val result = downloader.download(release(asset(4, "sha256:$digest")), part)
        assertTrue(result is UpdateDownloader.Result.Success)
    }

    @Test
    fun resumesPartialDownload() = runTest {
        part.writeText("012")
        server.enqueue(
            MockResponse.Builder()
                .code(206)
                .addHeader("Content-Range", "bytes 3-9/10")
                .body("3456789")
                .build(),
        )
        val digest = sha256("0123456789")
        val result = downloader.download(release(asset(10, "sha256:$digest")), part)
        assertTrue(result is UpdateDownloader.Result.Success)
        assertEquals("0123456789", part.readText())
    }

    @Test
    fun missingAssetIsFailed() = runTest {
        server.enqueue(MockResponse.Builder().code(404).build())
        val result = downloader.download(release(asset(1, "sha256:${sha256("")}")), part)
        assertTrue(result is UpdateDownloader.Result.Failed)
        assertFalse(part.exists())
    }

    private fun sha256(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        return digest.digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
    }
}

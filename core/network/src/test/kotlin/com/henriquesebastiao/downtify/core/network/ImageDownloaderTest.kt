package com.henriquesebastiao.downtify.core.network

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ImageDownloaderTest {

    private val server = MockWebServer()
    private val heldCertificate = HeldCertificate.Builder().build()
    private val serverCertificates = HandshakeCertificates.Builder()
        .heldCertificate(heldCertificate)
        .build()
    private val clientCertificates = HandshakeCertificates.Builder()
        .addTrustedCertificate(heldCertificate.certificate)
        .build()

    private val client: OkHttpClient = OkHttpClient.Builder()
        .sslSocketFactory(clientCertificates.sslSocketFactory(), clientCertificates.trustManager)
        .hostnameVerifier { _, _ -> true }
        .connectTimeout(2, TimeUnit.SECONDS)
        .readTimeout(2, TimeUnit.SECONDS)
        .writeTimeout(2, TimeUnit.SECONDS)
        .build()

    private val downloader = ImageDownloader(client)

    @Before
    fun setUp() {
        server.useHttps(serverCertificates.sslSocketFactory())
        server.start()
    }

    @After
    fun tearDown() = server.close()

    private fun httpsUrl(path: String): String = server.url(path).toString().replace("http://", "https://")

    @Test
    fun `rejects non-https urls`() = runTest {
        val result = downloader.download("http://example.com/cover.jpg")
        assertTrue(result is ImageDownloadResult.Failed)
        assertEquals("HTTPS required", (result as ImageDownloadResult.Failed).message)
    }

    @Test
    fun `follows redirects and returns image bytes with sniffed type`() = runTest {
        server.enqueue(
            MockResponse.Builder()
                .code(301)
                .addHeader("Location", httpsUrl("/cover.jpg"))
                .build(),
        )
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .addHeader("Content-Type", "application/octet-stream")
                .body(jpegBytes().buffer())
                .build(),
        )

        val result = downloader.download(httpsUrl("/redirect"))

        assertTrue(result is ImageDownloadResult.Ok)
        val ok = result as ImageDownloadResult.Ok
        assertEquals("image/jpeg", ok.contentType)
        assertTrue(ok.bytes.isNotEmpty())
    }

    @Test
    fun `aborts and fails when response exceeds the cap`() = runTest {
        val oversized = ByteArray(16 * 1024 * 1024 + 1) { 0xFF.toByte() }
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .body(oversized.buffer())
                .build(),
        )

        val result = downloader.download(httpsUrl("/huge.jpg"))

        assertTrue(result is ImageDownloadResult.TooLarge)
    }

    @Test
    fun `unsupported format returns UnsupportedFormat`() = runTest {
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .body("not an image")
                .build(),
        )

        val result = downloader.download(httpsUrl("/file.txt"))

        assertTrue(result is ImageDownloadResult.UnsupportedFormat)
    }

    @Test
    fun `png is detected from bytes`() = runTest {
        val png = byteArrayOf(
            0x89.toByte(), 0x50.toByte(), 0x4E.toByte(), 0x47.toByte(),
            0x0D.toByte(), 0x0A.toByte(), 0x1A.toByte(), 0x0A.toByte(),
            0x00, 0x00, 0x00, 0x00,
        )
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .body(png.buffer())
                .build(),
        )

        val result = downloader.download(httpsUrl("/cover.png"))

        assertTrue(result is ImageDownloadResult.Ok)
        assertEquals("image/png", (result as ImageDownloadResult.Ok).contentType)
    }

    @Test
    fun `adds user agent header`() = runTest {
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .body(jpegBytes().buffer())
                .build(),
        )

        downloader.download(httpsUrl("/cover.jpg"))

        val request = server.takeRequest()
        assertEquals("Downtify Android", request.headers["User-Agent"])
    }

    private fun jpegBytes(): ByteArray = byteArrayOf(
        0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(),
        0x00, 0x10, 0x4A, 0x46, 0x49, 0x46, 0x00, 0x01,
        0xFF.toByte(), 0xD9.toByte(),
    )

    private fun ByteArray.buffer(): Buffer = Buffer().also { it.write(this) }
}

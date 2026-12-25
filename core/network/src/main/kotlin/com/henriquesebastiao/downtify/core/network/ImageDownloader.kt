package com.henriquesebastiao.downtify.core.network

import android.util.Log
import com.henriquesebastiao.downtify.core.network.di.StreamingClient
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody

/** Result of downloading and validating a candidate image. */
sealed interface ImageDownloadResult {
    data class Ok(val bytes: ByteArray, val contentType: String) : ImageDownloadResult
    data class Failed(val message: String) : ImageDownloadResult
    data object TooLarge : ImageDownloadResult
    data class UnsupportedFormat(val detected: String?) : ImageDownloadResult
}

/**
 * Downloads candidate artwork through the app's streaming OkHttp client,
 * following redirects, with a bounded size cap and strict HTTPS-only URLs.
 *
 * The caller owns the returned [ByteArray]; no temp file or stream is left
 * behind after the call.
 */
@Singleton
class ImageDownloader @Inject constructor(@StreamingClient private val client: OkHttpClient) {
    /** Download [url] and validate that it is a supported image format. */
    @Suppress("TooGenericExceptionCaught")
    suspend fun download(url: String): ImageDownloadResult = withContext(Dispatchers.IO) {
        val parsed = url.toHttpUrlOrNull()
            ?: return@withContext ImageDownloadResult.Failed("Invalid URL")
        if (!parsed.isHttps) {
            return@withContext ImageDownloadResult.Failed("HTTPS required")
        }
        val request = buildRequest(parsed)

        try {
            client.newCall(request).execute().use { response ->
                processResponse(response, url)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            logFailure(url, e)
            ImageDownloadResult.Failed("Can't reach the server")
        } catch (e: Exception) {
            logFailure(url, e)
            ImageDownloadResult.Failed(e.message ?: "Download failed")
        }
    }

    private fun buildRequest(url: HttpUrl): Request = Request.Builder()
        .url(url)
        .header("User-Agent", USER_AGENT)
        .build()

    private fun processResponse(response: Response, url: String): ImageDownloadResult {
        if (!response.isSuccessful) {
            Log.w(TAG, "Image download failed for $url: HTTP ${response.code}")
            return ImageDownloadResult.Failed("HTTP ${response.code}")
        }
        return downloadAndValidate(response.body)
    }

    private fun downloadAndValidate(body: ResponseBody): ImageDownloadResult {
        val file = File.createTempFile(TEMP_PREFIX, TEMP_SUFFIX)
        return try {
            streamToFile(body, file)
            val bytes = file.readBytes()
            val detected = sniffContentType(bytes)
            if (detected == null || !isSupportedFormat(detected)) {
                ImageDownloadResult.UnsupportedFormat(detected)
            } else {
                ImageDownloadResult.Ok(bytes, detected)
            }
        } catch (_: ImageTooLargeException) {
            ImageDownloadResult.TooLarge
        } finally {
            file.delete()
        }
    }

    private fun streamToFile(body: ResponseBody, file: File) {
        val input = body.byteStream()
        val output = file.outputStream()
        try {
            copyCapped(input, output)
        } finally {
            closeQuietly(input)
            closeQuietly(output)
        }
    }

    private fun copyCapped(input: InputStream, output: OutputStream) {
        val buffer = ByteArray(BUFFER_SIZE)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read == -1) break
            total += read
            if (total > MAX_IMAGE_BYTES) {
                throw ImageTooLargeException()
            }
            output.write(buffer, 0, read)
        }
    }

    private fun closeQuietly(closeable: AutoCloseable) {
        runCatching { closeable.close() }
    }

    private fun logFailure(url: String, e: Throwable) {
        Log.w(TAG, "Image download failed for $url", e)
    }

    private class ImageTooLargeException : Exception()

    private companion object {
        const val TAG = "ImageDownloader"
        const val USER_AGENT = "Downtify Android"
        const val MAX_IMAGE_BYTES = 15L * 1024 * 1024
        const val BUFFER_SIZE = 8192
        const val TEMP_PREFIX = "cover-download-"
        const val TEMP_SUFFIX = ".tmp"
    }
}

private fun isSupportedFormat(contentType: String): Boolean = when (contentType) {
    "image/jpeg", "image/png", "image/webp", "image/gif" -> true
    else -> false
}

internal fun sniffContentType(bytes: ByteArray): String? = when {
    bytes.size >= 3 &&
        bytes[0] == 0xFF.toByte() &&
        bytes[1] == 0xD8.toByte() &&
        bytes[2] == 0xFF.toByte() -> "image/jpeg"

    bytes.size >= 8 &&
        bytes.copyOf(8).contentEquals(
            byteArrayOf(
                0x89.toByte(),
                0x50.toByte(),
                0x4E.toByte(),
                0x47.toByte(),
                0x0D.toByte(),
                0x0A.toByte(),
                0x1A.toByte(),
                0x0A.toByte(),
            ),
        ) -> "image/png"

    bytes.size >= 12 &&
        bytes.copyOf(4).contentEquals(byteArrayOf(0x52, 0x49, 0x46, 0x46)) &&
        bytes.copyOfRange(8, 12).contentEquals(byteArrayOf(0x57, 0x45, 0x42, 0x50)) -> "image/webp"

    bytes.size >= 6 &&
        (
            bytes.copyOf(6).contentEquals(byteArrayOf(0x47, 0x49, 0x46, 0x38, 0x37, 0x61)) ||
                bytes.copyOf(6).contentEquals(byteArrayOf(0x47, 0x49, 0x46, 0x38, 0x39, 0x61))
            ) -> "image/gif"

    else -> null
}

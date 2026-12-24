package com.henriquesebastiao.downtify.core.data.update

import com.henriquesebastiao.downtify.core.model.AppRelease
import com.henriquesebastiao.downtify.core.model.ReleaseAsset
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/**
 * Downloads an update APK to a part file, resuming with HTTP Range, and verifies size and digest.
 */
class UpdateDownloader(private val client: OkHttpClient) {

    sealed interface Result {
        data class Success(val file: File) : Result
        data class Failed(val message: String) : Result
    }

    suspend fun download(release: AppRelease, partFile: File, onProgress: (Long) -> Unit = {}): Result =
        withContext(Dispatchers.IO) {
            val dir = partFile.parentFile
            if (dir != null && !dir.exists() && !dir.mkdirs()) {
                return@withContext Result.Failed("Could not create update directory")
            }
            if (!hasFreeSpace(dir, release.asset.size * 2)) {
                return@withContext Result.Failed("Not enough free space for the update")
            }
            val attempt = attemptDownload(release.asset, partFile, onProgress, restarted = false)
            if (attempt is InternalResult.Failed) return@withContext Result.Failed(attempt.message)
            val success = attempt as InternalResult.Success
            if (!success.digestMatched) {
                success.file.delete()
                val retry = attemptDownload(release.asset, partFile, onProgress, restarted = false)
                if (retry is InternalResult.Failed) return@withContext Result.Failed(retry.message)
                val retrySuccess = retry as InternalResult.Success
                if (!retrySuccess.digestMatched) {
                    retrySuccess.file.delete()
                    return@withContext Result.Failed("Downloaded APK digest does not match")
                }
            }
            Result.Success(success.file)
        }

    private suspend fun attemptDownload(
        asset: ReleaseAsset,
        partFile: File,
        onProgress: (Long) -> Unit,
        restarted: Boolean,
    ): InternalResult = withContext(Dispatchers.IO) {
        val from = partFile.length()
        val request = Request.Builder()
            .url(asset.downloadUrl)
            .apply { if (from > 0) header("Range", "bytes=$from-") }
            .build()
        val call = client.newCall(request)
        currentCoroutineContext()[Job]?.invokeOnCompletion { call.cancel() }
        try {
            call.execute().use { response ->
                when {
                    response.code == HTTP_NOT_FOUND || response.code == HTTP_GONE ->
                        InternalResult.Failed("Update file no longer available")

                    response.code == HTTP_RANGE_NOT_SATISFIABLE && !restarted -> {
                        partFile.delete()
                        null
                    }

                    response.code == HTTP_PARTIAL && resumesAt(response, from) ->
                        write(response, partFile, from, asset, onProgress)

                    response.code == HTTP_OK -> write(response, partFile, 0, asset, onProgress)

                    else -> InternalResult.Failed("Download failed with HTTP ${response.code}")
                }
            } ?: attemptDownload(asset, partFile, onProgress, restarted = true)
        } catch (e: IOException) {
            ensureActive()
            InternalResult.Failed(e.message ?: "Network error while downloading")
        }
    }

    private fun resumesAt(response: Response, from: Long): Boolean =
        response.header("Content-Range")?.startsWith("bytes $from-") == true

    private fun write(
        response: Response,
        partFile: File,
        from: Long,
        asset: ReleaseAsset,
        onProgress: (Long) -> Unit,
    ): InternalResult {
        val body = response.body ?: return InternalResult.Failed("Empty response body")
        val digest = asset.digest
        if (digest.isNullOrBlank()) {
            return InternalResult.Failed("Update digest missing")
        }
        if (!isValidSha256Digest(digest)) {
            return InternalResult.Failed("Update digest malformed: $digest")
        }
        var written = from
        return try {
            body.byteStream().use { input ->
                FileOutputStream(partFile, from > 0).use { out ->
                    written = copyStreamBounded(input, out, from, asset, onProgress)
                }
            }
            if (written != asset.size) {
                InternalResult.Failed("Downloaded $written bytes, expected ${asset.size}")
            } else {
                InternalResult.Success(partFile, matchesDigest(digest, partFile))
            }
        } catch (_: SizeExceededException) {
            partFile.delete()
            InternalResult.Failed("Download exceeded declared size")
        }
    }

    private fun copyStreamBounded(
        input: InputStream,
        out: OutputStream,
        from: Long,
        asset: ReleaseAsset,
        onProgress: (Long) -> Unit,
    ): Long {
        val buffer = ByteArray(BUFFER_BYTES)
        var written = from
        var read = input.read(buffer)
        while (read >= 0) {
            val remaining = asset.size - written
            if (remaining < 0 || read > remaining) throw SizeExceededException()
            out.write(buffer, 0, read)
            written += read
            onProgress(written)
            read = input.read(buffer)
        }
        return written
    }

    private fun isValidSha256Digest(digest: String): Boolean {
        val parts = digest.split(":")
        if (parts.size != 2 || parts[0].lowercase() != "sha256") return false
        return parts[1].matches(HEX_PATTERN) && parts[1].length == 64
    }

    private fun matchesDigest(expected: String, file: File): Boolean {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(BUFFER_BYTES)
            var read = input.read(buffer)
            while (read >= 0) {
                digest.update(buffer, 0, read)
                read = input.read(buffer)
            }
        }
        val hash = digest.digest().joinToString("") { "%02x".format(it) }
        val expectedHash = expected.split(":")[1].lowercase()
        return hash == expectedHash
    }

    private class SizeExceededException : IOException()

    private fun hasFreeSpace(dir: File?, needed: Long): Boolean {
        val free = dir?.freeSpace ?: File("/").freeSpace
        return free >= needed
    }

    private sealed interface InternalResult {
        data class Success(val file: File, val digestMatched: Boolean) : InternalResult
        data class Failed(val message: String) : InternalResult
    }

    private companion object {
        const val HTTP_OK = 200
        const val HTTP_PARTIAL = 206
        const val HTTP_NOT_FOUND = 404
        const val HTTP_GONE = 410
        const val HTTP_RANGE_NOT_SATISFIABLE = 416
        const val BUFFER_BYTES = 64 * 1024
        val HEX_PATTERN = Regex("^[0-9a-fA-F]+$")
    }
}

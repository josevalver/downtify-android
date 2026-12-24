package com.henriquesebastiao.downtify.core.network.github

import com.henriquesebastiao.downtify.core.model.AppRelease
import com.henriquesebastiao.downtify.core.model.ReleaseAsset
import com.henriquesebastiao.downtify.core.network.NetworkJson
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/**
 * Client for the fork's public GitHub releases. Uses unauthenticated calls with ETags and
 * backs off on rate-limit responses. All parsing is lenient and defaults to empty values.
 */
open class GitHubReleasesApi(
    private val client: OkHttpClient,
    private val repo: String,
    private val userAgent: String = "Downtify-Android-fork",
) {
    /** Outcome of asking for the latest release. */
    sealed interface Result {
        data class Success(val release: AppRelease, val etag: String?) : Result
        data object NotModified : Result
        data class RateLimited(val resetAtMillis: Long) : Result
        data class Forbidden(val message: String) : Result
        data class Error(val message: String) : Result
    }

    private val json = NetworkJson

    /** Fetches the latest release, sending [etag] as `If-None-Match` when available. */
    open suspend fun latest(etag: String?): Result = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("https://api.github.com/repos/$repo/releases/latest")
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", userAgent)
            .apply { etag?.let { header("If-None-Match", it) } }
            .build()

        val call = client.newCall(request)
        currentCoroutineContext()[Job]?.invokeOnCompletion { call.cancel() }

        try {
            call.execute().use { response ->
                when (response.code) {
                    304 -> Result.NotModified

                    403 -> Result.Forbidden(response.body?.string()?.take(200) ?: "")

                    429 -> Result.RateLimited(rateLimitReset(response))

                    200 -> {
                        val bodyText = try {
                            response.readBodyCapped(MAX_BODY_BYTES)
                        } catch (e: IOException) {
                            return@use Result.Error("Release response body is too large: ${e.message}")
                        }
                        val dto = try {
                            json.decodeFromString(GitHubReleaseDto.serializer(), bodyText)
                        } catch (e: SerializationException) {
                            return@use Result.Error("Release JSON could not be parsed: ${e.message}")
                        }
                        val asset = dto.assets.firstOrNull { asset ->
                            asset.name.endsWith(".apk", ignoreCase = true) ||
                                asset.contentType == APK_CONTENT_TYPE
                        } ?: return@use Result.Error("No APK asset found in release ${dto.tagName}")
                        Result.Success(
                            release = AppRelease(
                                id = dto.id,
                                tag = dto.tagName,
                                name = dto.name,
                                body = dto.body ?: "",
                                publishedAt = dto.publishedAt,
                                asset = ReleaseAsset(
                                    id = asset.id,
                                    name = asset.name,
                                    size = asset.size,
                                    contentType = asset.contentType,
                                    digest = asset.digest,
                                    downloadUrl = asset.browserDownloadUrl,
                                ),
                            ),
                            etag = response.header("ETag"),
                        )
                    }

                    else -> Result.Error("GitHub returned HTTP ${response.code}")
                }
            }
        } catch (e: IOException) {
            ensureActive()
            Result.Error(e.message ?: "Network error")
        }
    }

    private fun rateLimitReset(response: Response): Long =
        response.header("X-RateLimit-Reset")?.toLongOrNull()?.times(1000) ?: 0L

    /**
     * Reads the response body up to [maxBytes]. Throws [IOException] if the body is larger.
     */
    private fun Response.readBodyCapped(maxBytes: Long): String {
        val body = this.body
        body.contentLength().let { length ->
            if (length > maxBytes) throw IOException("Response body exceeds $maxBytes bytes")
        }
        return body.byteStream().use { input ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            var total = 0L
            var read = input.read(buffer)
            while (read >= 0) {
                val remaining = maxBytes - total
                if (remaining <= 0) throw IOException("Response body exceeds $maxBytes bytes")
                val toWrite = min(read.toLong(), remaining).toInt()
                out.write(buffer, 0, toWrite)
                total += toWrite
                read = input.read(buffer)
            }
            out.toString(Charsets.UTF_8)
        }
    }

    private companion object {
        const val APK_CONTENT_TYPE = "application/vnd.android.package-archive"
        const val MAX_BODY_BYTES = 1L * 1024 * 1024
    }
}

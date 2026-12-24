package com.henriquesebastiao.downtify.core.data.update

import android.content.Context
import com.henriquesebastiao.downtify.core.model.AppRelease
import com.henriquesebastiao.downtify.core.model.UpdateCheck
import com.henriquesebastiao.downtify.core.model.isNewerThan
import com.henriquesebastiao.downtify.core.network.github.GitHubReleasesApi
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Checks the fork's GitHub releases for updates, remembers skipped releases and ETags, and
 * downloads the APK. Install and signature verification live in the app module.
 *
 * The download is written to `<releaseId>.part` and, once verified for size/digest, renamed to
 * `update-<releaseId>.apk`. The tag and asset name are validated before they reach any path.
 */
@Singleton
open class UpdateRepository @Inject constructor(
    private val context: Context,
    private val api: GitHubReleasesApi,
    private val downloader: UpdateDownloader,
    private val prefs: UpdatePreferences,
    private val enabled: Boolean,
    private val gitSha: String,
) {
    private val _state = MutableStateFlow<UpdateCheck>(UpdateCheck.UpToDate)
    open val state: StateFlow<UpdateCheck> = _state

    /** Checks for an update. When [onStart] is true, respects the 24-hour guard. */
    open suspend fun check(onStart: Boolean = false) {
        if (!enabled || gitSha == "unknown") {
            _state.value = UpdateCheck.UpToDate
            return
        }
        val now = System.currentTimeMillis()
        if (onStart) {
            val last = prefs.lastCheckMillis()
            if (now - last < CHECK_INTERVAL_MILLIS) {
                return
            }
        }
        prefs.setLastCheckMillis(now)
        when (val result = api.latest(prefs.eTag())) {
            is GitHubReleasesApi.Result.Success -> {
                prefs.setETag(result.etag)
                _state.value = decide(result.release)
            }

            GitHubReleasesApi.Result.NotModified -> {
                if (_state.value is UpdateCheck.Available) return
                _state.value = UpdateCheck.UpToDate
            }

            is GitHubReleasesApi.Result.RateLimited -> {
                _state.value = UpdateCheck.Failed("Rate limited; try again later")
            }

            is GitHubReleasesApi.Result.Forbidden -> {
                _state.value = UpdateCheck.Failed("GitHub blocked the request")
            }

            is GitHubReleasesApi.Result.Error -> {
                _state.value = UpdateCheck.Failed(result.message)
            }
        }
    }

    private suspend fun decide(release: AppRelease): UpdateCheck {
        if (!release.isNewerThan(gitSha)) {
            return UpdateCheck.UpToDate
        }
        if (prefs.skippedReleaseId() == release.id) {
            return UpdateCheck.UpToDate
        }
        if (!isValidRelease(release)) {
            return UpdateCheck.Failed("Release metadata is not safe to use")
        }
        return UpdateCheck.Available(release)
    }

    private fun isValidRelease(release: AppRelease): Boolean {
        val safeTag = release.tag.matches(SAFE_NAME_REGEX)
        val safeAssetName = release.asset.name.matches(SAFE_NAME_REGEX)
        val url = release.asset.downloadUrl.toHttpUrlOrNull()
        val safeUrl = url != null && url.scheme == "https" && url.host in ALLOWED_DOWNLOAD_HOSTS
        return safeTag && safeAssetName && safeUrl
    }

    /** Marks the currently offered release as skipped. */
    open suspend fun skip(releaseId: Long) {
        prefs.setSkippedReleaseId(releaseId)
        if (_state.value is UpdateCheck.Available) {
            _state.value = UpdateCheck.UpToDate
        }
    }

    /** Downloads the APK to a stable file and returns it, or an error message. */
    open suspend fun download(release: AppRelease, onProgress: (Long) -> Unit): UpdateDownloader.Result {
        val partFile = updatePartFile(context, release.id)
        val finalFile = updateApkFile(context, release.id)
        when (val result = downloader.download(release, partFile, onProgress)) {
            is UpdateDownloader.Result.Success -> {
                finalFile.delete()
                if (!partFile.renameTo(finalFile)) {
                    partFile.delete()
                    return UpdateDownloader.Result.Failed("Could not finalize update file")
                }
                return UpdateDownloader.Result.Success(finalFile)
            }

            is UpdateDownloader.Result.Failed -> return result
        }
    }

    /** Removes any partial or finished update file for [releaseId]. */
    open fun clearUpdateFile(releaseId: Long) {
        updatePartFile(context, releaseId).delete()
        updateApkFile(context, releaseId).delete()
    }

    private companion object {
        const val CHECK_INTERVAL_MILLIS = 24 * 60 * 60 * 1000L
        val SAFE_NAME_REGEX = Regex("^[A-Za-z0-9._-]+$")
        val ALLOWED_DOWNLOAD_HOSTS = setOf(
            "github.com",
            "objects.githubusercontent.com",
            "release-assets.githubusercontent.com",
        )

        fun updatePartFile(context: Context, releaseId: Long): File = File(context.filesDir, "updates/$releaseId.part")

        fun updateApkFile(context: Context, releaseId: Long): File =
            File(context.filesDir, "updates/update-$releaseId.apk")
    }
}

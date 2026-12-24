package com.henriquesebastiao.downtify.feature.update

import com.henriquesebastiao.downtify.core.data.update.UpdateDownloader
import com.henriquesebastiao.downtify.core.data.update.UpdatePreferences
import com.henriquesebastiao.downtify.core.data.update.UpdateRepository
import com.henriquesebastiao.downtify.core.model.AppRelease
import com.henriquesebastiao.downtify.core.model.UpdateCheck
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import okhttp3.OkHttpClient
import org.robolectric.RuntimeEnvironment

class FakeUpdateRepository :
    UpdateRepository(
        context = RuntimeEnvironment.getApplication(),
        api = com.henriquesebastiao.downtify.core.network.github.GitHubReleasesApi(
            client = OkHttpClient(),
            repo = "fake/fake",
        ),
        downloader = UpdateDownloader(OkHttpClient()),
        prefs = mockk<UpdatePreferences>(relaxed = true),
        enabled = true,
        gitSha = "a6abf17",
    ) {
    private val _state = MutableStateFlow<UpdateCheck>(UpdateCheck.UpToDate)
    override val state: StateFlow<UpdateCheck> = _state

    var lastCheckOnStart: Boolean? = null
    var lastDownloadRelease: AppRelease? = null
    var downloadResult: UpdateDownloader.Result = UpdateDownloader.Result.Success(java.io.File("/dev/null"))
    var clearedReleaseId: Long? = null

    fun emit(value: UpdateCheck) {
        _state.value = value
    }

    override suspend fun check(onStart: Boolean) {
        lastCheckOnStart = onStart
    }

    override suspend fun download(release: AppRelease, onProgress: (Long) -> Unit): UpdateDownloader.Result {
        lastDownloadRelease = release
        return downloadResult
    }

    override fun clearUpdateFile(releaseId: Long) {
        clearedReleaseId = releaseId
    }
}

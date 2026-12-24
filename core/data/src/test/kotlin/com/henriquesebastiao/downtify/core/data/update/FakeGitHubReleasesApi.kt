package com.henriquesebastiao.downtify.core.data.update

import com.henriquesebastiao.downtify.core.model.AppRelease
import com.henriquesebastiao.downtify.core.network.github.GitHubReleasesApi

class FakeGitHubReleasesApi(private val response: () -> GitHubReleasesApi.Result) :
    GitHubReleasesApi(
        client = okhttp3.OkHttpClient(),
        repo = "fake/fake",
    ) {
    var lastEtag: String? = null

    override suspend fun latest(etag: String?): GitHubReleasesApi.Result {
        lastEtag = etag
        return response()
    }
}

fun appRelease(id: Long = 1, tag: String = "debug-1234567", digest: String? = null) = AppRelease(
    id = id,
    tag = tag,
    name = "Release",
    body = "Notes",
    publishedAt = "2026-12-24",
    asset = com.henriquesebastiao.downtify.core.model.ReleaseAsset(
        id = 100,
        name = "downtify-debug-1234567.apk",
        size = 10,
        contentType = "application/vnd.android.package-archive",
        digest = digest,
        downloadUrl = "https://github.com/josevalver/downtify-android/releases/download/" +
            "debug-1234567/downtify-debug-1234567.apk",
    ),
)

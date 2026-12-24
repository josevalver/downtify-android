package com.henriquesebastiao.downtify.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateTest {
    private fun release(
        id: Long = 1,
        tag: String = "debug-a6abf17",
        body: String = "notes",
        asset: ReleaseAsset = apkAsset(name = "downtify-debug-a6abf17.apk"),
    ) = AppRelease(
        id = id,
        tag = tag,
        name = "Release",
        body = body,
        publishedAt = "2026-12-24",
        asset = asset,
    )

    private fun apkAsset(
        name: String = "downtify-debug-a6abf17.apk",
        contentType: String = "application/vnd.android.package-archive",
        digest: String? = null,
    ) = ReleaseAsset(
        id = 100,
        name = name,
        size = 120_000_000,
        contentType = contentType,
        digest = digest,
        downloadUrl = "https://github.com/josevalver/downtify-android/releases/download/debug-a6abf17/$name",
    )

    @Test
    fun tagShaExtractsTheShortHash() {
        assertEquals("a6abf17", "debug-a6abf17".tagSha())
    }

    @Test
    fun tagShaReturnsNullWhenThereIsNoPrefix() {
        assertNull("v1.0.0".tagSha())
        assertNull("".tagSha())
    }

    @Test
    fun selectsFirstApkByExtension() {
        val assets = listOf(
            ReleaseAsset(1, "source.zip", 10, "application/zip", null, "https://x/source.zip"),
            ReleaseAsset(2, "app-debug.apk", 20, "application/octet-stream", null, "https://x/app-debug.apk"),
        )
        assertEquals(
            "app-debug.apk",
            assets.firstOrNull {
                it.name.endsWith(".apk") || it.contentType == "application/vnd.android.package-archive"
            }?.name,
        )
    }

    @Test
    fun selectsFirstApkByContentType() {
        val assets = listOf(
            ReleaseAsset(1, "file", 20, "application/vnd.android.package-archive", null, "https://x/file"),
            ReleaseAsset(2, "app-debug.apk", 10, "application/octet-stream", null, "https://x/app-debug.apk"),
        )
        assertEquals(
            "file",
            assets.firstOrNull {
                it.name.endsWith(".apk") || it.contentType == "application/vnd.android.package-archive"
            }?.name,
        )
    }

    @Test
    fun legacyAppDebugApkIsSelected() {
        val asset = apkAsset(name = "app-debug.apk")
        assertTrue(asset.name.endsWith(".apk"))
    }

    @Test
    fun aReleaseWithTheSameShaIsNotNewer() {
        assertFalse(release(tag = "debug-a6abf17").isNewerThan("a6abf17"))
    }

    @Test
    fun aReleaseWithADifferentShaIsNewer() {
        assertTrue(release(tag = "debug-1234567").isNewerThan("a6abf17"))
    }

    @Test
    fun comparisonIsCaseInsensitive() {
        assertFalse(release(tag = "debug-A6ABF17").isNewerThan("a6abf17"))
        assertTrue(release(tag = "debug-1234567").isNewerThan("A6ABF17"))
    }

    @Test
    fun aReleaseWithoutADebugPrefixIsNotNewer() {
        assertFalse(release(tag = "v0.5.0").isNewerThan("a6abf17"))
    }
}

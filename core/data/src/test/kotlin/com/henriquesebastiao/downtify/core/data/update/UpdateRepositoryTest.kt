package com.henriquesebastiao.downtify.core.data.update

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.test.core.app.ApplicationProvider
import com.henriquesebastiao.downtify.core.network.github.GitHubReleasesApi
import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@Config(sdk = [34])
@RunWith(RobolectricTestRunner::class)
class UpdateRepositoryTest {
    private lateinit var context: Context
    private lateinit var store: DataStore<Preferences>
    private lateinit var prefs: UpdatePreferences
    private lateinit var filesDir: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        filesDir = File(context.filesDir, "updates").apply { mkdirs() }
        store = PreferenceDataStoreFactory.create {
            File(System.getProperty("java.io.tmpdir"), "test-${UUID.randomUUID()}.preferences_pb")
        }
        prefs = UpdatePreferences(store)
    }

    @After
    fun tearDown() {
        filesDir.listFiles()?.forEach { it.delete() }
        filesDir.delete()
    }

    private fun repository(
        result: () -> com.henriquesebastiao.downtify.core.network.github.GitHubReleasesApi.Result,
        enabled: Boolean = true,
        gitSha: String = "a6abf17",
    ) = UpdateRepository(
        context = context,
        api = FakeGitHubReleasesApi(result),
        downloader = UpdateDownloader(OkHttpClient()),
        prefs = prefs,
        enabled = enabled,
        gitSha = gitSha,
    )

    @Test
    fun whenDisabledReturnsUpToDate() = runTest {
        val repo = repository({ throw AssertionError() }, enabled = false)
        repo.check(onStart = false)
        assertEquals(com.henriquesebastiao.downtify.core.model.UpdateCheck.UpToDate, repo.state.first())
    }

    @Test
    fun whenGitShaUnknownReturnsUpToDate() = runTest {
        val repo = repository({ throw AssertionError() }, gitSha = "unknown")
        repo.check(onStart = false)
        assertEquals(com.henriquesebastiao.downtify.core.model.UpdateCheck.UpToDate, repo.state.first())
    }

    @Test
    fun sameShaMeansUpToDate() = runTest {
        val repo = repository({ GitHubReleasesApi.Result.Success(appRelease(tag = "debug-a6abf17"), null) })
        repo.check(onStart = false)
        assertEquals(com.henriquesebastiao.downtify.core.model.UpdateCheck.UpToDate, repo.state.first())
    }

    @Test
    fun differentShaIsAvailable() = runTest {
        val repo = repository({ GitHubReleasesApi.Result.Success(appRelease(tag = "debug-1234567"), "\"abc\"") })
        repo.check(onStart = false)
        val state = repo.state.first() as com.henriquesebastiao.downtify.core.model.UpdateCheck.Available
        assertEquals(1, state.release.id)
    }

    @Test
    fun skippedReleaseIsIgnored() = runTest {
        prefs.setSkippedReleaseId(1)
        val repo = repository({ GitHubReleasesApi.Result.Success(appRelease(id = 1, tag = "debug-1234567"), null) })
        repo.check(onStart = false)
        assertEquals(com.henriquesebastiao.downtify.core.model.UpdateCheck.UpToDate, repo.state.first())
    }

    @Test
    fun onStartRespects24HourGuard() = runTest {
        prefs.setLastCheckMillis(System.currentTimeMillis())
        var called = false
        val repo = repository({
            called = true
            GitHubReleasesApi.Result.NotModified
        })
        repo.check(onStart = true)
        assertEquals(false, called)
    }

    @Test
    fun storesEtagFromSuccess() = runTest {
        val repo = repository({ GitHubReleasesApi.Result.Success(appRelease(), "\"etag\"") })
        repo.check(onStart = false)
        assertEquals("\"etag\"", prefs.eTag())
    }

    @Test
    fun sendsStoredEtagOnNextCheck() = runTest {
        prefs.setETag("\"old\"")
        val api = FakeGitHubReleasesApi { GitHubReleasesApi.Result.NotModified }
        val repo = UpdateRepository(
            context = context,
            api = api,
            downloader = UpdateDownloader(OkHttpClient()),
            prefs = prefs,
            enabled = true,
            gitSha = "a6abf17",
        )
        repo.check(onStart = false)
        assertEquals("\"old\"", api.lastEtag)
    }

    @Test
    fun rateLimitReturnsFailed() = runTest {
        val repo = repository({ GitHubReleasesApi.Result.RateLimited(0) })
        repo.check(onStart = false)
        assertTrue(repo.state.first() is com.henriquesebastiao.downtify.core.model.UpdateCheck.Failed)
    }

    @Test
    fun notModifiedKeepsExistingAvailableState() = runTest {
        prefs.setETag("\"old\"")
        val repo = repository({ GitHubReleasesApi.Result.NotModified })
        repo.check(onStart = false)
        assertEquals(com.henriquesebastiao.downtify.core.model.UpdateCheck.UpToDate, repo.state.first())
    }
}

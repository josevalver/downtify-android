package com.henriquesebastiao.downtify.feature.update

import android.content.Context
import com.henriquesebastiao.downtify.core.model.AppRelease
import com.henriquesebastiao.downtify.core.model.ReleaseAsset
import com.henriquesebastiao.downtify.core.model.UpdateCheck
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@Config(sdk = [34])
@RunWith(RobolectricTestRunner::class)
class UpdateViewModelTest {
    private val testDispatcher = StandardTestDispatcher()
    private lateinit var context: Context
    private lateinit var repository: FakeUpdateRepository
    private lateinit var installer: FakeApkInstaller
    private lateinit var verifier: FakeApkSignatureVerifier

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        context = RuntimeEnvironment.getApplication()
        repository = FakeUpdateRepository()
        installer = FakeApkInstaller()
        verifier = FakeApkSignatureVerifier()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun model() = UpdateViewModel(context, repository, installer, verifier)

    private fun release(id: Long = 1) = AppRelease(
        id = id,
        tag = "debug-1234567",
        name = "v0.5.0",
        body = "notes",
        publishedAt = "2026-12-24",
        asset = ReleaseAsset(
            id = 100,
            name = "downtify-debug-1234567.apk",
            size = 10,
            contentType = "application/vnd.android.package-archive",
            digest = null,
            downloadUrl = "https://example.com/x.apk",
        ),
    )

    @Test
    fun checkOnStartIsCalledWhenCreated() = runTest {
        model()
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(true, repository.lastCheckOnStart)
    }

    @Test
    fun availableReleaseShowsDialog() = runTest {
        val model = model()
        testDispatcher.scheduler.advanceUntilIdle()
        repository.emit(UpdateCheck.Available(release()))
        testDispatcher.scheduler.advanceUntilIdle()
        assertTrue(model.uiState.value.screen is UpdateScreen.Available)
    }

    @Test
    fun updateNowWithoutPermissionShowsPermissionScreen() = runTest {
        val model = model()
        installer.canInstallResult = false
        val rel = release()
        repository.emit(UpdateCheck.Available(rel))
        model.updateNow(rel)
        assertTrue(model.uiState.value.screen is UpdateScreen.NeedsInstallPermission)
    }

    @Test
    fun openPermissionSettingsOpensSettingsAndStoresRelease() = runTest {
        val model = model()
        val rel = release()
        repository.emit(UpdateCheck.Available(rel))
        model.openInstallPermissionSettings(rel)
        assertTrue(installer.openedSettings)
    }

    @Test
    fun onResumeContinuesInstallWhenPermissionGranted() = runTest(testDispatcher) {
        val model = model()
        testDispatcher.scheduler.advanceUntilIdle()
        val file = java.io.File(context.filesDir, "updates/update-1.apk.part")
        file.parentFile?.mkdirs()
        file.writeText("apk")
        repository.downloadResult =
            com.henriquesebastiao.downtify.core.data.update.UpdateDownloader.Result.Success(file)
        val rel = release()
        repository.emit(UpdateCheck.Available(rel))
        model.openInstallPermissionSettings(rel)
        installer.canInstallResult = true
        model.onResume()
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(rel, repository.lastDownloadRelease)
        assertEquals(file, installer.installedFile)
    }

    @Test
    fun onResumeReturnsIdleWhenPermissionDenied() = runTest {
        val model = model()
        val rel = release()
        repository.emit(UpdateCheck.Available(rel))
        model.openInstallPermissionSettings(rel)
        installer.canInstallResult = false
        model.onResume()
        assertTrue(model.uiState.value.screen is UpdateScreen.Idle)
    }

    @Test
    fun updateNowWithPermissionDownloadsAndInstalls() = runTest(testDispatcher) {
        val model = model()
        testDispatcher.scheduler.advanceUntilIdle()
        val file = java.io.File(context.filesDir, "updates/update-1.apk.part")
        file.parentFile?.mkdirs()
        file.writeText("apk")
        repository.downloadResult =
            com.henriquesebastiao.downtify.core.data.update.UpdateDownloader.Result.Success(file)
        val rel = release()
        repository.emit(UpdateCheck.Available(rel))
        model.updateNow(rel)
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(rel, repository.lastDownloadRelease)
        assertEquals(file, installer.installedFile)
    }

    @Test
    fun skipUpdateCallsRepository() = runTest {
        val model = model()
        val rel = release()
        model.skipUpdate(rel)
        // skip is launched async; repository override is synchronous so this is fine.
        assertEquals(UpdateCheck.UpToDate, repository.state.value)
    }

    @Test
    fun downloadFailureShowsFailedScreen() = runTest(testDispatcher) {
        val model = model()
        repository.downloadResult =
            com.henriquesebastiao.downtify.core.data.update.UpdateDownloader.Result.Failed("network")
        val rel = release()
        repository.emit(UpdateCheck.Available(rel))
        model.updateNow(rel)
        testDispatcher.scheduler.advanceUntilIdle()
        assertTrue(model.uiState.value.screen is UpdateScreen.Failed)
    }
}

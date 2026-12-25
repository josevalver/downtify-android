package com.henriquesebastiao.downtify.feature.update

import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowApplicationPackageManager
import org.robolectric.shadows.ShadowPendingIntent

@OptIn(ExperimentalCoroutinesApi::class)
@Config(sdk = [34])
@RunWith(RobolectricTestRunner::class)
class ApkInstallerTest {

    private val testDispatcher = StandardTestDispatcher()
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        shadowPackageManager().setCanRequestPackageInstalls(true)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `status receiver is explicit and mutable on API 31 plus`() {
        val installer = AndroidApkInstaller(context)

        val pending = installer.statusReceiver(sessionId = 42)

        val shadow = Shadows.shadowOf(pending) as ShadowPendingIntent
        assertTrue(shadow.isBroadcastIntent)
        assertEquals(
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            shadow.flags,
        )
        val saved = shadow.savedIntent
        assertEquals("com.henriquesebastiao.downtify.INSTALL_RESULT", saved.action)
        assertEquals(context.packageName, saved.`package`)
        assertEquals(context.packageName, saved.component?.packageName)
        assertEquals(InstallResultReceiver::class.java.name, saved.component?.className)
    }

    @Test
    fun `install returns failed and cleans up when commit throws IllegalArgumentException`() = runTest {
        val file = File(context.filesDir, "updates/test.apk").apply {
            parentFile?.mkdirs()
            writeText("apk")
        }
        val session = mockk<PackageInstaller.Session>(relaxed = true)
        val out = ByteArrayOutputStream()
        every { session.openWrite("base.apk", 0, file.length()) } returns out
        every { session.commit(any()) } throws IllegalArgumentException(
            "The commit() status receiver should come from a mutable PendingIntent",
        )

        val installer = mockk<PackageInstaller>()
        every { installer.createSession(any()) } returns 1
        every { installer.openSession(1) } returns session

        val result = AndroidApkInstaller(context, installer).install(file)

        assertTrue(result is InstallResult.Failed)
        assertFalse(file.exists())
        verify { session.abandon() }
    }

    @Test
    fun `install returns success when commit succeeds`() = runTest {
        val file = File(context.filesDir, "updates/test.apk").apply {
            parentFile?.mkdirs()
            writeText("apk")
        }
        val session = mockk<PackageInstaller.Session>(relaxed = true)
        val out = ByteArrayOutputStream()
        every { session.openWrite("base.apk", 0, file.length()) } returns out
        every { session.commit(any()) } returns Unit

        val installer = mockk<PackageInstaller>()
        every { installer.createSession(any()) } returns 1
        every { installer.openSession(1) } returns session

        val result = AndroidApkInstaller(context, installer).install(file)

        assertEquals(InstallResult.Success, result)
        assertTrue(file.exists())
    }

    @Test
    fun `install returns failed when permission is not granted`() = runTest {
        val file = File(context.filesDir, "updates/test.apk")
        val installer = mockk<PackageInstaller>()
        shadowPackageManager().setCanRequestPackageInstalls(false)

        val result = AndroidApkInstaller(context, installer).install(file)

        assertTrue(result is InstallResult.Failed)
    }

    private fun shadowPackageManager(): ShadowApplicationPackageManager =
        Shadows.shadowOf(context.packageManager) as ShadowApplicationPackageManager
}

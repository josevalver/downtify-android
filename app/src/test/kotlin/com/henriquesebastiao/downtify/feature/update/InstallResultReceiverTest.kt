package com.henriquesebastiao.downtify.feature.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@Config(sdk = [34])
@RunWith(RobolectricTestRunner::class)
class InstallResultReceiverTest {

    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun ignoresIntentWithWrongAction() {
        InstallResultReceiver.reset()
        val receiver = InstallResultReceiver()
        val intent = Intent("wrong.action")
            .putExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_SUCCESS)
        receiver.onReceive(context, intent)
        assertTrue(InstallResultReceiver.status.value is InstallStatus.Idle)
    }

    @Test
    fun processesSuccessWithExpectedAction() {
        InstallResultReceiver.reset()
        val receiver = InstallResultReceiver()
        val intent = Intent("com.henriquesebastiao.downtify.INSTALL_RESULT")
            .putExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_SUCCESS)
        receiver.onReceive(context, intent)
        assertTrue(InstallResultReceiver.status.value is InstallStatus.Success)
    }
}

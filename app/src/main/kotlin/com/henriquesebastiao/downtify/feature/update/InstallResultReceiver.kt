package com.henriquesebastiao.downtify.feature.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import com.henriquesebastiao.downtify.BuildConfig
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Receives the result of a PackageInstaller session. The receiver is not exported; it is targeted
 * by an explicit mutable PendingIntent from AndroidApkInstaller. It updates a small state object
 * that UpdateViewModel observes.
 */
class InstallResultReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != INSTALL_ACTION) return
        val statusCode = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -1)
        when (statusCode) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val action = if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }
                action?.let {
                    it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(it)
                }
                _status.value = InstallStatus.WaitingForUser
            }

            PackageInstaller.STATUS_SUCCESS -> {
                cleanupUpdateFile(context)
                _status.value = InstallStatus.Success
            }

            else -> {
                cleanupUpdateFile(context)
                val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: ""
                _status.value = InstallStatus.Failed(message)
            }
        }
    }

    private fun cleanupUpdateFile(context: Context) {
        // The view model remembers the release id; any part file in updates/ is stale now.
        File(context.filesDir, "updates").listFiles()?.forEach { it.delete() }
    }

    companion object {
        private const val INSTALL_ACTION = "com.henriquesebastiao.downtify.INSTALL_RESULT"
        private val _status = MutableStateFlow<InstallStatus>(InstallStatus.Idle)
        val status: StateFlow<InstallStatus> = _status

        fun reset() {
            _status.value = InstallStatus.Idle
        }
    }
}

sealed interface InstallStatus {
    data object Idle : InstallStatus
    data object WaitingForUser : InstallStatus
    data object Success : InstallStatus
    data class Failed(val message: String) : InstallStatus
}

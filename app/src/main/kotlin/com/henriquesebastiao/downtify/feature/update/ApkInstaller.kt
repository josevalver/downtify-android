package com.henriquesebastiao.downtify.feature.update

import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.henriquesebastiao.downtify.BuildConfig
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Installing the downloaded APK, split from the UI so it can be faked in tests. */
interface ApkInstaller {
    fun canInstall(): Boolean
    fun openPermissionSettings()
    suspend fun install(file: File): InstallResult
}

sealed interface InstallResult {
    data object Success : InstallResult
    data class NeedsUserAction(val intent: Intent) : InstallResult
    data class Failed(val message: String) : InstallResult
}

class AndroidApkInstaller(
    private val context: Context,
    private val sessionAction: String = "com.henriquesebastiao.downtify.INSTALL_RESULT",
) : ApkInstaller {

    override fun canInstall(): Boolean = context.packageManager.canRequestPackageInstalls()

    override fun openPermissionSettings() {
        // The installer holds the application context, so the new-task flag is required.
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            ContextCompat.startActivity(context, intent, null)
        } catch (_: ActivityNotFoundException) {
            // Builds without a dedicated page for this permission get the app details instead.
            val fallback = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:${context.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { ContextCompat.startActivity(context, fallback, null) }
        }
    }

    override suspend fun install(file: File): InstallResult = withContext(Dispatchers.IO) {
        if (!canInstall()) {
            return@withContext InstallResult.Failed("Install permission not granted")
        }
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(
            PackageInstaller.SessionParams.MODE_FULL_INSTALL,
        ).apply {
            if (Build.VERSION.SDK_INT >= 26) {
                setAppPackageName(context.packageName)
            }
            setSize(file.length())
        }
        val sessionId = try {
            installer.createSession(params)
        } catch (e: IOException) {
            return@withContext InstallResult.Failed("Could not create install session: ${e.message}")
        }
        val session = installer.openSession(sessionId)
        val out = session.openWrite("base.apk", 0, file.length())
        try {
            file.inputStream().use { input ->
                input.copyTo(out)
                out.flush()
            }
            session.fsync(out)
        } catch (e: IOException) {
            out.close()
            session.abandon()
            return@withContext InstallResult.Failed("Could not write APK to install session: ${e.message}")
        }
        out.close()
        val intent = Intent(sessionAction).apply {
            setPackage(context.packageName)
        }
        val flags = if (Build.VERSION.SDK_INT >= 23) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val pending = PendingIntent.getBroadcast(context, sessionId, intent, flags)
        session.commit(pending.intentSender)
        InstallResult.Success
    }
}

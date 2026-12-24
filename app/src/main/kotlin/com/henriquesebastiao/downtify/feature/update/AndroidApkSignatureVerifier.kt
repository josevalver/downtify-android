package com.henriquesebastiao.downtify.feature.update

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.PackageManager.NameNotFoundException
import android.content.pm.Signature
import android.os.Build
import com.henriquesebastiao.downtify.BuildConfig
import java.io.File
import java.security.MessageDigest

class AndroidApkSignatureVerifier(private val context: Context) : ApkSignatureVerifier {

    override fun verify(file: File): ApkSignatureVerifier.Result {
        val flags = if (Build.VERSION.SDK_INT >= 28) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            @Suppress("DEPRECATION")
            PackageManager.GET_SIGNATURES
        }
        val info = context.packageManager.getPackageArchiveInfo(file.absolutePath, flags)
        val reason = when {
            info == null -> "Downloaded APK could not be parsed"
            info.packageName != context.packageName -> "Downloaded APK has the wrong package name"
            else -> verifyWithInstalled(info, flags)
        }
        return if (reason == null) {
            ApkSignatureVerifier.Result.Verified(file)
        } else {
            ApkSignatureVerifier.Result.Failed(reason)
        }
    }

    private fun verifyWithInstalled(info: PackageInfo, flags: Int): String? {
        val installedInfo = try {
            context.packageManager.getPackageInfo(context.packageName, flags)
        } catch (e: NameNotFoundException) {
            return "Could not read installed package info: ${e.message}"
        }
        @Suppress("DEPRECATION")
        if (info.longVersionCode < installedInfo.longVersionCode) {
            return "Downloaded APK is older than the installed version"
        }
        val fileCerts = signingCertificates(info) ?: return "No signing certificates in downloaded APK"
        val runningCerts = signingCertificates(installedInfo)
            ?: return "Could not read installed signing certificates"
        val fileDigests = fileCerts.map { sha256(it.toByteArray()) }
        val runningDigests = runningCerts.map { sha256(it.toByteArray()) }
        if (fileDigests.none { it in runningDigests }) {
            return "Downloaded APK is not signed with this app's certificate"
        }
        return if (fileDigests.any { it == BuildConfig.UPDATE_PINNED_CERTIFICATE_SHA256 }) {
            null
        } else {
            "Downloaded APK certificate does not match the pinned fingerprint"
        }
    }

    private fun signingCertificates(info: PackageInfo): List<Signature>? = if (Build.VERSION.SDK_INT >= 28) {
        info.signingInfo?.apkContentsSigners?.toList()
    } else {
        @Suppress("DEPRECATION")
        info.signatures?.toList()
    }

    private fun sha256(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256")
        return digest.digest(bytes).joinToString("") { "%02x".format(it) }
    }
}

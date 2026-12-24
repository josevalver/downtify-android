package com.henriquesebastiao.downtify.feature.update

import java.io.File

class FakeApkInstaller : ApkInstaller {
    var canInstallResult = true
    var installResult: InstallResult = InstallResult.Success
    var installedFile: File? = null
    var openedSettings = false

    override fun canInstall(): Boolean = canInstallResult

    override fun openPermissionSettings() {
        openedSettings = true
    }

    override suspend fun install(file: File): InstallResult {
        installedFile = file
        return installResult
    }
}

class FakeApkSignatureVerifier : ApkSignatureVerifier {
    var failWith: String? = null

    override fun verify(file: File): ApkSignatureVerifier.Result {
        failWith?.let { return ApkSignatureVerifier.Result.Failed(it) }
        return ApkSignatureVerifier.Result.Verified(file)
    }
}

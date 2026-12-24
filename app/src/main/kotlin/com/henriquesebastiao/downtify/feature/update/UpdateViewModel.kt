package com.henriquesebastiao.downtify.feature.update

import android.content.Context
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.henriquesebastiao.downtify.BuildConfig
import com.henriquesebastiao.downtify.core.data.update.UpdateDownloader
import com.henriquesebastiao.downtify.core.data.update.UpdateRepository
import com.henriquesebastiao.downtify.core.model.AppRelease
import com.henriquesebastiao.downtify.core.model.UpdateCheck
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class UpdateViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: UpdateRepository,
    private val installer: ApkInstaller,
    private val verifier: ApkSignatureVerifier,
) : ViewModel() {

    private val _uiState = MutableStateFlow(UpdateUiState())
    val uiState: StateFlow<UpdateUiState> = _uiState.asStateFlow()

    private val pendingPermissionRelease = MutableStateFlow<AppRelease?>(null)

    init {
        viewModelScope.launch {
            repository.state.collect { check ->
                _uiState.update {
                    when (check) {
                        is UpdateCheck.Available -> it.copy(screen = UpdateScreen.Available(check.release))

                        is UpdateCheck.Failed -> it.copy(
                            screen = UpdateScreen.Idle,
                            aboutMessage = AboutMessage.Failed(check.reason),
                        )

                        UpdateCheck.UpToDate -> it.copy(
                            screen = UpdateScreen.Idle,
                            aboutMessage = AboutMessage.UpToDate,
                        )
                    }
                }
            }
        }
        viewModelScope.launch {
            InstallResultReceiver.status.collect { status ->
                _uiState.update {
                    when (status) {
                        InstallStatus.Idle -> it

                        InstallStatus.WaitingForUser -> it.copy(screen = UpdateScreen.Installing)

                        InstallStatus.Success -> it.copy(
                            screen = UpdateScreen.Idle,
                            aboutMessage = AboutMessage.UpToDate,
                        )

                        is InstallStatus.Failed -> it.copy(screen = UpdateScreen.Failed(status.message))
                    }
                }
            }
        }
        checkForUpdate(onStart = true)
    }

    @Suppress("TooGenericExceptionCaught")
    fun checkForUpdate(onStart: Boolean = false) {
        if (!BuildConfig.FORK_UPDATES || BuildConfig.GIT_SHA == "unknown") return
        viewModelScope.launch {
            _uiState.update { it.copy(screen = UpdateScreen.Checking, aboutMessage = AboutMessage.Checking) }
            try {
                repository.check(onStart)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(screen = UpdateScreen.Idle, aboutMessage = AboutMessage.Failed(e.message ?: "Check failed"))
                }
            }
        }
    }

    fun updateNow(release: AppRelease) {
        if (!installer.canInstall()) {
            _uiState.update { it.copy(screen = UpdateScreen.NeedsInstallPermission(release)) }
            return
        }
        downloadAndInstall(release)
    }

    /** Opens the system settings for this package so the user can grant the install permission. */
    fun openInstallPermissionSettings(release: AppRelease) {
        pendingPermissionRelease.value = release
        installer.openPermissionSettings()
    }

    /** Call when the app returns to the foreground to resume an install waiting on permission. */
    fun onResume() {
        val release = pendingPermissionRelease.value ?: return
        pendingPermissionRelease.value = null
        if (installer.canInstall()) {
            downloadAndInstall(release)
        } else {
            _uiState.update { it.copy(screen = UpdateScreen.Idle) }
        }
    }

    fun skipUpdate(release: AppRelease) {
        viewModelScope.launch {
            repository.skip(release.id)
        }
    }

    fun dismissError() {
        _uiState.update { it.copy(screen = UpdateScreen.Idle) }
    }

    @Suppress("TooGenericExceptionCaught")
    private fun downloadAndInstall(release: AppRelease) {
        viewModelScope.launch {
            InstallResultReceiver.reset()
            _uiState.update { it.copy(screen = UpdateScreen.Downloading(release, progress = 0f)) }
            val downloadResult = try {
                repository.download(release) { bytes ->
                    _uiState.update {
                        val progress = if (release.asset.size > 0) bytes.toFloat() / release.asset.size else 0f
                        it.copy(screen = UpdateScreen.Downloading(release, progress.coerceIn(0f, 1f)))
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                repository.clearUpdateFile(release.id)
                _uiState.update { it.copy(screen = UpdateScreen.Failed(e.message ?: "Download failed")) }
                return@launch
            }
            when (downloadResult) {
                is UpdateDownloader.Result.Success -> {
                    _uiState.update { it.copy(screen = UpdateScreen.Verifying) }
                    when (val verify = verifier.verify(downloadResult.file)) {
                        is ApkSignatureVerifier.Result.Verified -> install(release, verify.file)

                        is ApkSignatureVerifier.Result.Failed -> {
                            repository.clearUpdateFile(release.id)
                            _uiState.update { it.copy(screen = UpdateScreen.Failed(verify.message)) }
                        }
                    }
                }

                is UpdateDownloader.Result.Failed -> {
                    repository.clearUpdateFile(release.id)
                    _uiState.update { it.copy(screen = UpdateScreen.Failed(downloadResult.message)) }
                }
            }
        }
    }

    private suspend fun install(release: AppRelease, file: File) {
        _uiState.update { it.copy(screen = UpdateScreen.Installing) }
        when (val result = installer.install(file)) {
            is InstallResult.Success -> { /* result comes through InstallResultReceiver */ }

            is InstallResult.NeedsUserAction -> {
                try {
                    ContextCompat.startActivity(context, result.intent, null)
                } catch (e: android.content.ActivityNotFoundException) {
                    repository.clearUpdateFile(release.id)
                    _uiState.update {
                        it.copy(screen = UpdateScreen.Failed("Could not start installer: ${e.message}"))
                    }
                }
            }

            is InstallResult.Failed -> {
                repository.clearUpdateFile(release.id)
                _uiState.update { it.copy(screen = UpdateScreen.Failed(result.message)) }
            }
        }
    }
}

data class UpdateUiState(
    val screen: UpdateScreen = UpdateScreen.Idle,
    val aboutMessage: AboutMessage = AboutMessage.Idle,
)

sealed interface UpdateScreen {
    data object Idle : UpdateScreen
    data object Checking : UpdateScreen
    data class Available(val release: AppRelease) : UpdateScreen
    data class Downloading(val release: AppRelease, val progress: Float) : UpdateScreen
    data object Verifying : UpdateScreen
    data class NeedsInstallPermission(val release: AppRelease) : UpdateScreen
    data object Installing : UpdateScreen
    data class Failed(val message: String) : UpdateScreen
}

sealed interface AboutMessage {
    data object Idle : AboutMessage
    data object Checking : AboutMessage
    data object UpToDate : AboutMessage
    data class Failed(val reason: String) : AboutMessage
}

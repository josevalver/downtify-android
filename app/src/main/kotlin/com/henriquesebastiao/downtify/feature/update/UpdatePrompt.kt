package com.henriquesebastiao.downtify.feature.update

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.henriquesebastiao.downtify.R
import com.henriquesebastiao.downtify.core.designsystem.component.PhonePreviews
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import com.henriquesebastiao.downtify.core.designsystem.theme.Spacing
import com.henriquesebastiao.downtify.core.model.AppRelease
import com.henriquesebastiao.downtify.core.model.ReleaseAsset

/**
 * Host for the update prompt. Hoists one [UpdateViewModel] at the shell level and shows dialogs over
 * [content] the way [com.henriquesebastiao.downtify.feature.trash.MoveToTrashHost] does.
 */
val LocalUpdateCheck = compositionLocalOf<(() -> Unit)?> { null }

@Composable
fun UpdateHost(
    state: UpdateUiState,
    onUpdate: (AppRelease) -> Unit,
    onLater: (AppRelease) -> Unit,
    onRequestPermission: (AppRelease) -> Unit,
    onDismissError: () -> Unit,
    onManualCheck: () -> Unit,
    onResume: () -> Unit,
    content: @Composable () -> Unit,
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, onResume) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            onResume()
        }
    }
    CompositionLocalProvider(LocalUpdateCheck provides onManualCheck, content = content)
    UpdatePrompt(
        state = state,
        onUpdate = onUpdate,
        onLater = onLater,
        onRequestPermission = onRequestPermission,
        onDismissError = onDismissError,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun UpdatePrompt(
    state: UpdateUiState,
    onUpdate: (AppRelease) -> Unit,
    onLater: (AppRelease) -> Unit,
    onRequestPermission: (AppRelease) -> Unit,
    onDismissError: () -> Unit,
) {
    when (val screen = state.screen) {
        is UpdateScreen.Available -> ConfirmDialog(
            release = screen.release,
            onUpdate = { onUpdate(screen.release) },
            onLater = { onLater(screen.release) },
        )

        is UpdateScreen.Downloading -> AlertDialog(
            onDismissRequest = { },
            title = { Text(stringResource(R.string.update_downloading)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.lg)) {
                    Text(stringResource(R.string.update_downloading_body))
                    LinearWavyProgressIndicator(Modifier.fillMaxWidth())
                }
            },
            confirmButton = { },
        )

        UpdateScreen.Verifying -> AlertDialog(
            onDismissRequest = { },
            title = { Text(stringResource(R.string.update_verifying)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.lg)) {
                    Text(stringResource(R.string.update_verifying_body))
                    LinearWavyProgressIndicator(Modifier.fillMaxWidth())
                }
            },
            confirmButton = { },
        )

        UpdateScreen.Installing -> AlertDialog(
            onDismissRequest = { },
            title = { Text(stringResource(R.string.update_installing)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.lg)) {
                    Text(stringResource(R.string.update_installing_body))
                    LinearWavyProgressIndicator(Modifier.fillMaxWidth())
                }
            },
            confirmButton = { },
        )

        is UpdateScreen.NeedsInstallPermission -> AlertDialog(
            onDismissRequest = { onLater(screen.release) },
            title = { Text(stringResource(R.string.update_install_permission_title)) },
            text = { Text(stringResource(R.string.update_install_permission_body)) },
            confirmButton = {
                TextButton(onClick = { onRequestPermission(screen.release) }) {
                    Text(stringResource(R.string.update_install_permission_action))
                }
            },
            dismissButton = {
                TextButton(onClick = { onLater(screen.release) }) {
                    Text(stringResource(R.string.update_later))
                }
            },
        )

        is UpdateScreen.Failed -> AlertDialog(
            onDismissRequest = onDismissError,
            title = { Text(stringResource(R.string.update_failed_title)) },
            text = { Text(screen.message) },
            confirmButton = {
                TextButton(onClick = onDismissError) { Text(stringResource(R.string.action_close)) }
            },
        )

        UpdateScreen.Idle, UpdateScreen.Checking -> Unit
    }
}

@Composable
private fun ConfirmDialog(release: AppRelease, onUpdate: () -> Unit, onLater: () -> Unit) {
    AlertDialog(
        onDismissRequest = onLater,
        title = { Text(stringResource(R.string.update_available_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                Text(
                    release.body.take(BODY_MAX_LENGTH),
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = BODY_MAX_LINES,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.heightIn(max = BODY_MAX_HEIGHT).verticalScroll(rememberScrollState()),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = onUpdate,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.primary),
            ) { Text(stringResource(R.string.update_now)) }
        },
        dismissButton = {
            TextButton(onClick = onLater) { Text(stringResource(R.string.update_later)) }
        },
    )
}

private const val BODY_MAX_LENGTH = 2000
private const val BODY_MAX_LINES = 40
private val BODY_MAX_HEIGHT = 320.dp

@PhonePreviews
@Composable
private fun UpdatePromptPreview() {
    val release = AppRelease(
        id = 1,
        tag = "debug-1234567",
        name = "v0.5.0",
        body = "Bug fixes and improvements.",
        publishedAt = "2026-12-24",
        asset = ReleaseAsset(
            id = 1,
            name = "downtify-debug-1234567.apk",
            size = 116_000_000,
            contentType = "application/vnd.android.package-archive",
            digest = null,
            downloadUrl = "https://github.com/josevalver/downtify-android/releases/download/" +
                "debug-1234567/downtify-debug-1234567.apk",
        ),
    )
    DowntifyTheme {
        UpdatePrompt(
            state = UpdateUiState(screen = UpdateScreen.Available(release)),
            onUpdate = {},
            onLater = {},
            onRequestPermission = {},
            onDismissError = {},
        )
    }
}

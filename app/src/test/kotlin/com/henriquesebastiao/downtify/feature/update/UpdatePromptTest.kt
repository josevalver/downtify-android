package com.henriquesebastiao.downtify.feature.update

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import com.henriquesebastiao.downtify.core.model.AppRelease
import com.henriquesebastiao.downtify.core.model.ReleaseAsset
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@Config(qualifiers = "w411dp-h914dp", sdk = [34])
@RunWith(AndroidJUnit4::class)
class UpdatePromptTest {
    @get:Rule
    val compose = createComposeRule()

    private fun release() = AppRelease(
        id = 1,
        tag = "debug-1234567",
        name = "v0.5.0",
        body = "Bug fixes",
        publishedAt = "2026-12-24",
        asset = ReleaseAsset(
            id = 100,
            name = "d.apk",
            size = 1,
            contentType = "application/vnd.android.package-archive",
            digest = null,
            downloadUrl = "https://example.com/d.apk",
        ),
    )

    private fun show(state: UpdateUiState, callbacks: UpdatePromptCallbacks = UpdatePromptCallbacks()) {
        compose.setContent {
            DowntifyTheme {
                UpdatePrompt(
                    state = state,
                    onUpdate = callbacks.onUpdate,
                    onLater = callbacks.onLater,
                    onRequestPermission = callbacks.onRequestPermission,
                    onDismissError = callbacks.onDismissError,
                )
            }
        }
    }

    data class UpdatePromptCallbacks(
        val onUpdate: (AppRelease) -> Unit = {},
        val onLater: (AppRelease) -> Unit = {},
        val onRequestPermission: (AppRelease) -> Unit = {},
        val onDismissError: () -> Unit = {},
    )

    @Test
    fun availableDialogShowsTitleAndButtons() {
        var updated = false
        var later = false
        val rel = release()
        show(
            UpdateUiState(screen = UpdateScreen.Available(rel)),
            UpdatePromptCallbacks(
                onUpdate = { updated = true },
                onLater = { later = true },
            ),
        )
        compose.onNodeWithText("Update available").assertExists()
        compose.onNodeWithText("Update now").performClick()
        compose.onNodeWithText("Later").performClick()
        assertEquals(true, updated)
        assertEquals(true, later)
    }

    @Test
    fun downloadingShowsProgressDialog() {
        show(UpdateUiState(screen = UpdateScreen.Downloading(release(), progress = 0.5f)))
        compose.onNodeWithText("Downloading update…").assertExists()
    }

    @Test
    fun failedDialogShowsMessageAndCanBeDismissed() {
        var dismissed = false
        show(
            UpdateUiState(screen = UpdateScreen.Failed("oops")),
            UpdatePromptCallbacks(onDismissError = {
                dismissed =
                    true
            }),
        )
        compose.onNodeWithText("oops").assertExists()
        compose.onNodeWithText("Close").performClick()
        assertEquals(true, dismissed)
    }
}

package com.henriquesebastiao.downtify.feature.artist

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import com.henriquesebastiao.downtify.core.model.ResolvedArtist
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@Config(qualifiers = "w411dp-h914dp")
@RunWith(AndroidJUnit4::class)
class ArtistPickerTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun sheetNavigatesToTheSelectedArtist() {
        var navigated: String? = null
        compose.setContent {
            DowntifyTheme {
                ArtistPickerSheet(
                    artists = listOf(
                        ResolvedArtist("A", "a"),
                        ResolvedArtist("B", "b"),
                    ),
                    onArtist = { navigated = it },
                    onDismiss = {},
                )
            }
        }
        compose.onNodeWithText("B").performClick()
        assertEquals("b", navigated)
    }

    @Test
    fun guestArtistWithoutAPageIsNotClickable() {
        compose.setContent {
            DowntifyTheme {
                ArtistPickerSheet(
                    artists = listOf(ResolvedArtist("Owner", "owner"), ResolvedArtist("Guest", null)),
                    onArtist = {},
                    onDismiss = {},
                )
            }
        }
        compose.onNodeWithText("Guest").assertIsNotEnabled()
    }
}

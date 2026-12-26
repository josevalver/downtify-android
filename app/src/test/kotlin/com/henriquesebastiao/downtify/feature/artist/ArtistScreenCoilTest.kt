package com.henriquesebastiao.downtify.feature.artist

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import coil3.ColorImage
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.decode.DataSource
import coil3.intercept.Interceptor
import coil3.request.ImageResult
import coil3.request.SuccessResult
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import com.henriquesebastiao.downtify.ui.common.PreviewData
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@OptIn(coil3.annotation.DelicateCoilApi::class)
@Config(qualifiers = "w360dp-h800dp")
@RunWith(AndroidJUnit4::class)
class ArtistScreenCoilTest {

    @get:Rule
    val compose = createComposeRule()

    private val artist = PreviewData.artists.first().copy(albums = emptyList(), tracks = emptyList())

    private val requests = mutableListOf<String>()

    @Before
    fun setUp() {
        val imageLoader = ImageLoader.Builder(ApplicationProvider.getApplicationContext())
            .components {
                add(
                    object : Interceptor {
                        override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
                            requests += chain.request.data.toString()
                            return SuccessResult(
                                image = ColorImage(),
                                request = chain.request,
                                dataSource = DataSource.MEMORY_CACHE,
                            )
                        }
                    },
                )
            }
            .build()
        SingletonImageLoader.setUnsafe(imageLoader)
    }

    @After
    fun tearDown() {
        SingletonImageLoader.reset()
    }

    @Test
    fun `artist header requests current photo once and never the fallback`() {
        var photoUrl by mutableStateOf("http://server/api/v1/artists/${artist.name}/photo?v=1")
        compose.setContent {
            DowntifyTheme {
                ArtistScreen(
                    state = ArtistUiState(
                        loading = false,
                        artist = artist,
                        songs = emptyList(),
                        topSongs = emptyList(),
                        artistPhotoUrl = photoUrl,
                    ),
                    onBack = {},
                    onAlbum = {},
                    onOpenLink = {},
                    onSimilar = { _, _ -> },
                    onPlayVisible = {},
                    onPlayOrPause = {},
                    onShuffle = {},
                    onQueryChange = {},
                    onToggleShowAll = {},
                    onToggleLove = {},
                )
            }
        }
        compose.waitForIdle()

        photoUrl = "http://server/api/v1/artists/${artist.name}/photo?v=2"
        compose.waitForIdle()

        val v1 = "http://server/api/v1/artists/${artist.name}/photo?v=1"
        val v2 = "http://server/api/v1/artists/${artist.name}/photo?v=2"
        assertEquals(2, requests.size)
        assertEquals(1, requests.count { it == v1 })
        assertEquals(1, requests.count { it == v2 })
        assertFalse(requests.any { it.contains("cover") })
    }
}

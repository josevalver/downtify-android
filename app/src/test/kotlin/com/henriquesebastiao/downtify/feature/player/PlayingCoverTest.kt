package com.henriquesebastiao.downtify.feature.player

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import coil3.ColorImage
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.decode.DataSource
import coil3.intercept.Interceptor
import coil3.request.ImageResult
import coil3.request.SuccessResult
import com.henriquesebastiao.downtify.core.designsystem.component.Artwork
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import com.henriquesebastiao.downtify.core.network.ServerUrls
import com.henriquesebastiao.downtify.core.player.PlayerState
import com.henriquesebastiao.downtify.ui.common.CoverUrls
import com.henriquesebastiao.downtify.ui.common.LocalCoverUrls
import com.henriquesebastiao.downtify.ui.common.PreviewData
import org.junit.After
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@OptIn(DelicateCoilApi::class)
@Config(qualifiers = "w360dp-h800dp")
@RunWith(AndroidJUnit4::class)
class PlayingCoverTest {

    @get:Rule
    val compose = createComposeRule()

    private val baseUrl = "https://nas"

    @Before
    fun setUp() {
        SingletonImageLoader.reset()
    }

    @After
    fun tearDown() {
        SingletonImageLoader.reset()
    }

    @Test
    fun `cover url includes the track cover revision`() {
        var url: String? = null
        compose.setContent {
            CompositionLocalProvider(LocalCoverUrls provides CoverUrls(baseUrl)) {
                url = playingCoverUrl(
                    PlayerState(track = PreviewData.tracks[0].copy(coverRevision = 7)),
                    ServerUrls.COVER_LARGE,
                )
            }
        }
        compose.waitForIdle()

        assertTrue(url!!.endsWith("/cover?size=600&v=7"))
    }

    @Test
    fun `a track without a cover returns null`() {
        var url: String? = "unexpected"
        compose.setContent {
            CompositionLocalProvider(LocalCoverUrls provides CoverUrls(baseUrl)) {
                url = playingCoverUrl(
                    PlayerState(track = PreviewData.tracks[0].copy(hasCover = false, coverRevision = 3)),
                    ServerUrls.COVER_LARGE,
                )
            }
        }
        compose.waitForIdle()

        assertNull(url)
    }

    @Test
    fun `changing revision triggers a new image request`() {
        val urls = mutableListOf<String>()
        val imageLoader = ImageLoader.Builder(ApplicationProvider.getApplicationContext())
            .components {
                add(
                    object : Interceptor {
                        override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
                            val data = chain.request.data
                            if (data is String) urls += data
                            return SuccessResult(
                                image = ColorImage(width = 100, height = 100),
                                request = chain.request,
                                dataSource = DataSource.MEMORY_CACHE,
                            )
                        }
                    },
                )
            }
            .build()
        SingletonImageLoader.setUnsafe(imageLoader)

        var track by mutableStateOf(PreviewData.tracks[0].copy(coverRevision = 7))
        compose.setContent {
            CompositionLocalProvider(LocalCoverUrls provides CoverUrls(baseUrl)) {
                DowntifyTheme {
                    Artwork(
                        url = playingCoverUrl(PlayerState(track = track), ServerUrls.COVER_LARGE),
                        contentDescription = null,
                    )
                }
            }
        }
        compose.waitForIdle()

        track = track.copy(coverRevision = 8)
        compose.waitForIdle()

        assertTrue(urls.any { it.endsWith("/cover?size=600&v=7") })
        assertTrue(urls.any { it.endsWith("/cover?size=600&v=8") })
    }
}

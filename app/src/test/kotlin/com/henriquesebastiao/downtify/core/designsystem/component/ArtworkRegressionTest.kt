package com.henriquesebastiao.downtify.core.designsystem.component

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import coil3.ColorImage
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.decode.DataSource
import coil3.intercept.Interceptor
import coil3.request.ErrorResult
import coil3.request.ImageResult
import coil3.request.SuccessResult
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@OptIn(coil3.annotation.DelicateCoilApi::class)
@Config(qualifiers = "w360dp-h800dp")
@RunWith(AndroidJUnit4::class)
class ArtworkRegressionTest {

    @get:Rule
    val compose = createComposeRule()

    @Before
    fun setUp() {
        SingletonImageLoader.reset()
    }

    @After
    fun tearDown() {
        SingletonImageLoader.reset()
    }

    @Test
    fun `onReady is true when Coil reaches Success`() {
        val imageLoader = ImageLoader.Builder(ApplicationProvider.getApplicationContext())
            .components {
                add(
                    object : Interceptor {
                        override suspend fun intercept(chain: Interceptor.Chain): ImageResult = SuccessResult(
                            image = ColorImage(),
                            request = chain.request,
                            dataSource = DataSource.MEMORY_CACHE,
                        )
                    },
                )
            }
            .build()
        SingletonImageLoader.setUnsafe(imageLoader)

        var ready: Boolean? = null
        compose.setContent {
            DowntifyTheme {
                Artwork(
                    url = "https://server/image.jpg",
                    contentDescription = null,
                    onReady = { ready = it },
                )
            }
        }
        compose.waitForIdle()

        assertTrue(ready == true)
    }

    @Test
    fun `onReady is true when Coil reaches Error`() {
        val imageLoader = ImageLoader.Builder(ApplicationProvider.getApplicationContext())
            .components {
                add(
                    object : Interceptor {
                        override suspend fun intercept(chain: Interceptor.Chain): ImageResult = ErrorResult(
                            image = null,
                            request = chain.request,
                            throwable = RuntimeException("boom"),
                        )
                    },
                )
            }
            .build()
        SingletonImageLoader.setUnsafe(imageLoader)

        var ready: Boolean? = null
        compose.setContent {
            DowntifyTheme {
                Artwork(
                    url = "https://server/image.jpg",
                    contentDescription = null,
                    onReady = { ready = it },
                )
            }
        }
        compose.waitForIdle()

        assertTrue(ready == true)
    }
}

package com.henriquesebastiao.downtify.feature.player

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import com.henriquesebastiao.downtify.core.model.PlaybackContext
import com.henriquesebastiao.downtify.core.model.PlaybackContextType
import com.henriquesebastiao.downtify.core.player.PlayerState
import com.henriquesebastiao.downtify.core.player.PlayingStream
import com.henriquesebastiao.downtify.core.player.QueueEntry
import com.henriquesebastiao.downtify.ui.common.CoverUrls
import com.henriquesebastiao.downtify.ui.common.LocalCoverUrls
import com.henriquesebastiao.downtify.ui.common.PreviewData
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h914dp")
class QueueScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val tracks = PreviewData.tracks

    private fun state(queuedCount: Int) = PlayerState(
        track = tracks[0],
        isPlaying = true,
        context = PlaybackContext(PlaybackContextType.Album, "alb", "Glass Harbor"),
        upNext = tracks.drop(1).mapIndexed { i, t ->
            QueueEntry(
                index = i + 1,
                trackId = t.id,
                title = t.displayTitle,
                artist = t.displayArtist,
                queued =
                    i < queuedCount,
            )
        },
    )

    @Test
    fun queuedSongsComeFirstUnderTheirOwnHeading() {
        var cleared = 0
        compose.setContent {
            DowntifyTheme {
                QueueScreen(
                    state = state(queuedCount = 1),
                    actions = QueueActions(onClearQueued = { cleared++ }),
                    controls = NowPlayingActions(),
                )
            }
        }
        compose.onNodeWithText("Now playing").assertExists()
        compose.onNodeWithText("Next in queue").assertExists()
        compose.onNodeWithText("Next from: Glass Harbor").assertExists()
        compose.onNodeWithText("Clear queue").performClick()
        assertEquals(1, cleared)
    }

    @Test
    fun aStreamingSongShowsAsNowPlaying() {
        val stream =
            PlayingStream(
                videoId = "dQw4w9WgXcQ",
                title = "Night Drive",
                artist = "Neon Coast",
                coverUrl = "",
                raw = "{}",
            )
        compose.setContent {
            DowntifyTheme {
                QueueScreen(
                    state = state(queuedCount = 1).copy(track = null, stream = stream),
                    actions = QueueActions(),
                    controls = NowPlayingActions(),
                )
            }
        }
        compose.onNodeWithText("Now playing").assertExists()
        compose.onNodeWithText("Night Drive").assertExists()
        compose.onNodeWithText("Next in queue").assertExists()
    }

    @Test
    fun withNothingQueuedThereIsNoQueueHeading() {
        compose.setContent {
            DowntifyTheme {
                QueueScreen(state = state(queuedCount = 0), actions = QueueActions(), controls = NowPlayingActions())
            }
        }
        compose.onNodeWithText("Next in queue").assertDoesNotExist()
        compose.onNodeWithText("Clear queue").assertDoesNotExist()
    }

    @Test
    fun tappingASongPlaysItAndTheButtonCloses() {
        var skippedTo = -1
        var closed = 0
        compose.setContent {
            DowntifyTheme {
                QueueScreen(
                    state = state(queuedCount = 0),
                    actions = QueueActions(onSkipTo = { skippedTo = it }, onClose = { closed++ }),
                    controls = NowPlayingActions(),
                )
            }
        }
        compose.onNodeWithText(tracks[2].displayTitle).performClick()
        compose.onNodeWithContentDescription("Close queue").performClick()
        assertEquals(2, skippedTo)
        assertEquals(1, closed)
    }

    @Test
    fun saysWhenNothingComesNext() {
        compose.setContent {
            DowntifyTheme {
                QueueScreen(
                    state = PlayerState(track = tracks[0]),
                    actions = QueueActions(),
                    controls = NowPlayingActions(),
                )
            }
        }
        compose.onNodeWithText("Nothing plays after this song.").assertExists()
    }

    @OptIn(DelicateCoilApi::class)
    @Before
    fun setUp() {
        SingletonImageLoader.reset()
    }

    @OptIn(DelicateCoilApi::class)
    @After
    fun tearDown() {
        SingletonImageLoader.reset()
    }

    @OptIn(DelicateCoilApi::class)
    @Test
    fun nowPlayingRowRequestsCoverWithRevision() {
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

        val track = PreviewData.tracks[0].copy(coverRevision = 5)
        compose.setContent {
            CompositionLocalProvider(LocalCoverUrls provides CoverUrls("https://nas")) {
                DowntifyTheme {
                    QueueScreen(
                        state = state(queuedCount = 0).copy(track = track),
                        actions = QueueActions(),
                        controls = NowPlayingActions(),
                    )
                }
            }
        }
        compose.waitForIdle()

        assertTrue(urls.any { it.endsWith("/cover?size=150&v=5") })
    }
}

package com.henriquesebastiao.downtify.feature.report

import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.printToLog
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.henriquesebastiao.downtify.core.data.report.ReportRepository
import com.henriquesebastiao.downtify.core.data.session.ServerRepository
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import com.henriquesebastiao.downtify.core.model.Capabilities
import com.henriquesebastiao.downtify.core.model.ServerInfo
import com.henriquesebastiao.downtify.core.model.Track
import com.henriquesebastiao.downtify.core.network.session.SessionStore
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@Config(qualifiers = "w411dp-h914dp")
@RunWith(AndroidJUnit4::class)
class ReportTrackHostTest {
    @get:Rule
    val compose = createComposeRule()

    private val sessionStore = mockk<SessionStore>()
    private val serverRepository = mockk<ServerRepository>()
    private val reportRepository = mockk<ReportRepository>()

    @Test
    fun `sheet shows reason options`() {
        compose.setContent {
            DowntifyTheme {
                ReportTrackSheet(
                    selectedReason = null,
                    note = "",
                    supportsReports = false,
                    onReasonChange = {},
                    onNoteChange = {},
                    onSubmit = {},
                    onDismiss = {},
                )
            }
        }
        compose.onNodeWithText("Wrong song").assertExists()
        compose.onNodeWithText("Share report").assertExists()
    }

    @Test
    fun `when server does not support reports the sheet shares and makes no network call`() {
        every { sessionStore.session } returns MutableStateFlow(null)
        every { serverRepository.serverInfo } returns MutableStateFlow(
            ServerInfo(
                serverId = "s1",
                name = "Test",
                product = "Downtify",
                version = "3.10.0",
                apiVersion = 1,
                requireSignIn = false,
                capabilities = Capabilities(reports = false),
            ),
        )
        coEvery { reportRepository.send(any(), any(), any()) } throws
            AssertionError("send should not be called when reports are off")

        val viewModel = ReportTrackViewModel(sessionStore, serverRepository, reportRepository)
        val messages = mutableListOf<String>()
        val track = Track(
            id = "track-42",
            file = "Artist - Song.flac",
            title = "Song",
            artist = "Artist",
            artists = emptyList(),
            album = "Album",
            albumArtist = "Artist",
            albumId = "",
            artistId = "",
            trackNumber = 0,
            year = "",
            duration = 0.0,
            codec = "flac",
            bitrate = 0,
            sampleRate = 0,
            channels = 0,
            size = 0L,
            added = 0L,
            hasCover = false,
            playlists = emptyList(),
        )

        compose.setContent {
            DowntifyTheme {
                ReportTrackHost(
                    onMessage = { messages += it },
                    viewModel = viewModel,
                ) {
                    val report = LocalReportTrack.current
                    Button(onClick = { report?.invoke(track, null) }) {
                        Text("Trigger")
                    }
                }
            }
        }

        compose.onNodeWithText("Trigger").performClick()
        compose.onNodeWithText("Wrong song").performClick()
        compose.onNodeWithText("Share report").performClick()

        coVerify(exactly = 0) { reportRepository.send(any(), any(), any()) }
        assertEquals(emptyList<String>(), messages)
    }
}

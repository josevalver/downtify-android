package com.henriquesebastiao.downtify.feature.report

import com.henriquesebastiao.downtify.core.data.report.ReportRepository
import com.henriquesebastiao.downtify.core.data.report.ReportResult
import com.henriquesebastiao.downtify.core.data.session.ServerRepository
import com.henriquesebastiao.downtify.core.model.Capabilities
import com.henriquesebastiao.downtify.core.model.ServerInfo
import com.henriquesebastiao.downtify.core.network.session.Session
import com.henriquesebastiao.downtify.core.network.session.SessionStore
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ReportTrackViewModelTest {
    private val sessionStore = mockk<SessionStore>()
    private val serverRepository = mockk<ServerRepository>()
    private val reportRepository = mockk<ReportRepository>()

    @Test
    fun `serverInfo is exposed from the server repository`() {
        val info = ServerInfo(
            serverId = "s1",
            name = "Test",
            product = "Downtify",
            version = "3.10.0",
            apiVersion = 1,
            requireSignIn = false,
            capabilities = Capabilities(reports = true),
        )
        every { serverRepository.serverInfo } returns MutableStateFlow(info)
        every { sessionStore.session } returns MutableStateFlow(null)

        val model = ReportTrackViewModel(sessionStore, serverRepository, reportRepository)

        assertEquals(info, model.serverInfo.value)
        assertTrue(model.serverInfo.value!!.capabilities.reports)
    }

    @Test
    fun `reports capability defaults to false when serverInfo is absent`() {
        every { serverRepository.serverInfo } returns MutableStateFlow(null)
        every { sessionStore.session } returns MutableStateFlow(null)

        val model = ReportTrackViewModel(sessionStore, serverRepository, reportRepository)

        assertFalse(model.serverInfo.value?.capabilities?.reports == true)
    }

    @Test
    fun `send delegates to the report repository`() = runTest {
        every { sessionStore.session } returns MutableStateFlow(
            Session("http://server", "s1", "Test", "d1", "token"),
        )
        every { serverRepository.serverInfo } returns MutableStateFlow(null)
        coEvery { reportRepository.send("track-42", "wrong_song", "note") } returns
            ReportResult.Sent("r1")

        val model = ReportTrackViewModel(sessionStore, serverRepository, reportRepository)
        val result = model.send("track-42", "wrong_song", "note")

        assertEquals(ReportResult.Sent("r1"), result)
        coVerify(exactly = 1) { reportRepository.send("track-42", "wrong_song", "note") }
    }
}

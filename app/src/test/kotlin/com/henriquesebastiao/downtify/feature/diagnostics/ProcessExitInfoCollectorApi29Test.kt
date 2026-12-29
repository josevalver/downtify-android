package com.henriquesebastiao.downtify.feature.diagnostics

import android.app.ApplicationExitInfo
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@Config(sdk = [29])
@RunWith(RobolectricTestRunner::class)
@OptIn(ExperimentalCoroutinesApi::class)
class ProcessExitInfoCollectorApi29Test {
    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun apiBelow30DoesNothing() = runTest {
        val source = FakeProcessExitSource(
            listOf(ProcessExitReport(1L, "main", ApplicationExitInfo.REASON_ANR, 0, 100, 1000, 2000)),
        )
        val collector = ProcessExitInfoCollector(
            logsDir = temp.root,
            scope = CoroutineScope(UnconfinedTestDispatcher()),
            source = source,
            breadcrumbStore = BreadcrumbStore.create(temp.root),
            clock = { 1_700_000_000_000L },
        )

        collector.collect()

        assertEquals(0, source.loadCalls)
        val dir = File(temp.root, "crash-logs")
        assertTrue(dir.listFiles { it.name.startsWith("crash-") && it.name.endsWith(".txt") }.isNullOrEmpty())
    }
}

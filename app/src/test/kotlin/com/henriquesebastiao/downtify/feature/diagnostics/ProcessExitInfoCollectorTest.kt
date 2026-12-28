package com.henriquesebastiao.downtify.feature.diagnostics

import android.app.ApplicationExitInfo
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@Config(sdk = [30])
@RunWith(RobolectricTestRunner::class)
@OptIn(ExperimentalCoroutinesApi::class)
class ProcessExitInfoCollectorTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val testDispatcher = UnconfinedTestDispatcher()
    private val scope = CoroutineScope(testDispatcher)

    @Test
    fun recordsUnexpectedDeathsOnly() = runTest {
        val source = FakeProcessExitSource(
            listOf(
                ProcessExitReport(1L, "main", ApplicationExitInfo.REASON_ANR, 0, 100, 1000, 2000),
                ProcessExitReport(2L, "main", ApplicationExitInfo.REASON_USER_REQUESTED, 0, 100, 1000, 2000),
                ProcessExitReport(3L, "main", ApplicationExitInfo.REASON_LOW_MEMORY, 0, 100, 1000, 2000),
            ),
        )

        createCollector(source).collect()

        val logs = crashLogs()
        assertEquals(2, logs.size)
        val texts = logs.map { it.readText() }
        assertTrue(texts.any { it.contains("Reason: ANR") })
        assertTrue(texts.any { it.contains("Reason: LOW_MEMORY") })
    }

    @Test
    fun deduplicatesAcrossLaunchesButKeepsDistinctEqualTimestampRecords() = runTest {
        val reportA = ProcessExitReport(1L, "main", ApplicationExitInfo.REASON_ANR, 0, 100, 1000, 2000)
        val reportB = ProcessExitReport(1L, "main", ApplicationExitInfo.REASON_ANR, 0, 100, 1000, 2000)
        val reportC = ProcessExitReport(1L, "main", ApplicationExitInfo.REASON_ANR, 1, 100, 1000, 2000)
        val source1 = FakeProcessExitSource(listOf(reportA, reportB, reportC))

        createCollector(source1).collect()
        assertEquals(2, crashLogs().size)

        // Second launch: A and C are already recorded; B is a duplicate of A and is skipped.
        val source2 = FakeProcessExitSource(listOf(reportA, reportB, reportC))
        createCollector(source2).collect()
        assertEquals(2, crashLogs().size)
    }

    @Test
    fun dedupKeyIsRecordedOnlyAfterSuccessfulDiskWrite() = runTest {
        val reportA = ProcessExitReport(1L, "main", ApplicationExitInfo.REASON_ANR, 0, 100, 1000, 2000)
        createCollector(FakeProcessExitSource(listOf(reportA))).collect()
        val keyA = reportA.identityKey()
        assertTrue("key A should be recorded", markerFile().readText().contains(keyA))

        // Pre-create the exact path the next exit report would write to as a directory,
        // so the write fails while existing crash logs and the marker file remain intact.
        val reportB = ProcessExitReport(2L, "main", ApplicationExitInfo.REASON_LOW_MEMORY, 0, 100, 1000, 2000)
        val crashLogsDir = File(temp.root, "crash-logs")
        assertTrue(crashLogsDir.exists())
        val obstacle = File(crashLogsDir, expectedExitFilename(reportB))
        assertTrue("could not create obstacle directory", obstacle.mkdirs())

        createCollector(FakeProcessExitSource(listOf(reportB))).collect()

        // The marker must still contain only key A; key B must not be recorded because the write failed.
        val markerText = markerFile().readText()
        assertTrue("marker should still contain key A", markerText.contains(keyA))
        assertFalse("key B should not be recorded", markerText.contains(reportB.identityKey()))
        assertEquals("only the first report should be persisted", 1, crashLogs().size)
    }

    @Test
    fun retentionCapsLogs() = runTest {
        val reports = (1..15).map { i ->
            ProcessExitReport(i.toLong(), "main", ApplicationExitInfo.REASON_ANR, 0, 100, 1000, 2000)
        }
        var time = 1_700_000_000_000L
        val collector = createCollector(FakeProcessExitSource(reports), clock = { time.also { time += 1_000L } })

        collector.collect()

        assertEquals(10, crashLogs().size)
    }

    @Test
    fun sourceFailureDoesNotThrow() = runTest {
        val source = FakeProcessExitSource().apply { throwOnLoad = RuntimeException("boom") }

        createCollector(source).collect()

        assertEquals(1, source.loadCalls)
        assertTrue(crashLogs().isEmpty())
    }

    private fun crashLogs(): List<File> {
        val dir = File(temp.root, "crash-logs")
        return dir.listFiles { it.isFile && it.name.startsWith("crash-") && it.name.endsWith(".txt") }
            ?.sortedByDescending { it.name }
            ?.toList()
            .orEmpty()
    }

    private fun markerFile(): File = File(temp.root, "recorded-exits.txt")

    private fun expectedExitFilename(report: ProcessExitReport): String {
        val formatter = DateTimeFormatter
            .ofPattern("yyyyMMdd-HHmmss-SSS", Locale.US)
            .withZone(ZoneId.systemDefault())
        return "crash-${formatter.format(
            Instant.ofEpochMilli(report.timestampMillis),
        )}-exit-${report.identityKey()}.txt"
    }

    private fun createCollector(source: FakeProcessExitSource, clock: () -> Long = defaultClock()) =
        ProcessExitInfoCollector(
            logsDir = temp.root,
            scope = scope,
            source = source,
            clock = clock,
        )

    private fun defaultClock(): () -> Long {
        var time = 1_700_000_000_000L
        return { time.also { time += 1_000L } }
    }
}

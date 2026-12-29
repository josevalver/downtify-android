package com.henriquesebastiao.downtify.feature.diagnostics

import android.app.ApplicationExitInfo
import com.henriquesebastiao.downtify.BuildConfig
import java.io.File
import kotlin.coroutines.cancellation.CancellationException
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CrashLogWriterTest {
    @get:Rule
    val temp = TemporaryFolder()

    @After
    fun tearDown() {
        Thread.setDefaultUncaughtExceptionHandler(null)
    }

    companion object {
        private val CRASH_EXIT_FILENAME_REGEX =
            Regex("""crash-\d{8}-\d{6}-\d{3}-exit-[0-9a-f]{64}\.txt""")
    }

    @Test
    fun recordWritesThreadNameAndStackTrace() {
        val logsDir = temp.root
        val writer = CrashLogWriter(logsDir, clock = { 1_700_000_000_000L })

        writer.record("worker-thread", RuntimeException("Test crash"))

        val files = logsDir.listFiles()?.toList().orEmpty()
        assertEquals(1, files.size)
        val content = files.single().readText()
        assertTrue("missing thread name", content.contains("Thread: worker-thread"))
        assertTrue("missing exception class", content.contains("java.lang.RuntimeException"))
        assertTrue("missing exception message", content.contains("Test crash"))
    }

    @Test
    fun recordIncludesCurrentBuildInfo() {
        val writer = CrashLogWriter(temp.root, clock = { 1_700_000_000_000L })

        writer.record("main", RuntimeException("crash"))

        val content = temp.root.listFiles()?.single()?.readText().orEmpty()
        assertTrue("missing app id", content.contains("App: ${BuildConfig.APPLICATION_ID}"))
        assertTrue("missing version", content.contains("Version: ${BuildConfig.VERSION_NAME}"))
        assertTrue("missing build sha", content.contains("Build: ${BuildConfig.GIT_SHA}"))
    }

    @Test
    fun recordProcessExitUsesEventTimestampAndIdentitySuffix() {
        val writer = CrashLogWriter(temp.root, clock = { 1_700_000_000_000L })
        val report = ProcessExitReport(
            timestampMillis = 1_600_000_000_000L,
            processName = "com.josevalver.downtify",
            reasonCode = ApplicationExitInfo.REASON_ANR,
            status = 0,
            importance = 100,
            pssKbytes = 12345,
            rssKbytes = 67890,
        )

        writer.recordProcessExit(report, report.identityKey())

        val file = temp.root.listFiles()?.single() ?: error("expected one crash log")
        assertTrue(
            "filename should use event timestamp and an opaque digest suffix",
            file.name.matches(CRASH_EXIT_FILENAME_REGEX),
        )
        val content = file.readText()
        assertTrue("missing type", content.contains("Type: OS process exit"))
        assertTrue("missing reason", content.contains("Reason: ANR (6)"))
        assertTrue("missing importance", content.contains("Importance: FOREGROUND (100)"))
        assertTrue("missing pss", content.contains("PSS: 12345 KB"))
        assertTrue("missing rss", content.contains("RSS: 67890 KB"))
        assertTrue("missing death build", content.contains("Death build: not available"))
        assertTrue("missing recording build", content.contains(BuildConfig.VERSION_NAME))
    }

    @Test
    fun sameMillisecondExitsProduceDistinctFiles() {
        val writer = CrashLogWriter(temp.root, clock = { 1_700_000_000_000L })
        val baseTime = 1_700_000_000_000L
        val reports = listOf(
            ProcessExitReport(baseTime, "main", ApplicationExitInfo.REASON_ANR, 0, 100, 1000, 2000),
            ProcessExitReport(baseTime, "main", ApplicationExitInfo.REASON_LOW_MEMORY, 0, 100, 1000, 2000),
            ProcessExitReport(baseTime, "main", ApplicationExitInfo.REASON_CRASH, 0, 100, 1000, 2000),
        )

        reports.forEach { writer.recordProcessExit(it, it.identityKey()) }

        val logs = crashLogs()
        assertEquals(3, logs.size)
        assertEquals(3, logs.map { it.name }.distinct().size)
    }

    @Test
    fun newestOrdersMixedLogsChronologically() {
        var time = 1_700_000_000_000L
        val writer = CrashLogWriter(temp.root, clock = { time })

        repeat(4) { i ->
            if (i % 2 == 0) {
                writer.record("main", RuntimeException("log-$i"))
            } else {
                val exit = ProcessExitReport(time, "log-$i", ApplicationExitInfo.REASON_ANR, 0, 100, 1000, 2000)
                writer.recordProcessExit(exit, exit.identityKey())
            }
            time += 1_000L
        }

        val newest = writer.newest(4).map { it.readText() }
        assertEquals(4, newest.size)
        assertTrue(newest[0].contains("Process: log-3\n"))
        assertTrue(newest[1].contains("RuntimeException: log-2\n"))
        assertTrue(newest[2].contains("Process: log-1\n"))
        assertTrue(newest[3].contains("RuntimeException: log-0\n"))
    }

    @Test
    fun pruneKeepsOnlyTheNewestTenFilesAcrossManagedAndExitLogs() {
        var time = 1_700_000_000_000L
        val writer = CrashLogWriter(temp.root, clock = { time })

        repeat(12) { i ->
            if (i % 2 == 0) {
                writer.record("main", RuntimeException("log-$i"))
            } else {
                val exit = ProcessExitReport(time, "log-$i", ApplicationExitInfo.REASON_ANR, 0, 100, 1000, 2000)
                writer.recordProcessExit(exit, exit.identityKey())
            }
            time += 1_000L
        }

        val kept = writer.newest(100).map { it.readText() }
        assertEquals(10, kept.size)
        (2..11).forEach { i ->
            val needle = if (i % 2 == 0) "RuntimeException: log-$i\n" else "Process: log-$i\n"
            assertTrue("missing log-$i", kept.any { it.contains(needle) })
        }
        assertTrue(
            "oldest two logs should have been pruned",
            kept.none {
                it.contains("RuntimeException: log-0\n") ||
                    it.contains("Process: log-1\n")
            },
        )
    }

    @Test
    fun pruneKeepsOnlyTheNewestTenManagedFiles() {
        val logsDir = temp.root
        var time = 1_700_000_000_000L
        val writer = CrashLogWriter(logsDir, clock = { time })

        repeat(13) {
            writer.record("main", RuntimeException("crash $it"))
            time += 1_000L
        }

        val kept = writer.newest(100)
        assertEquals(10, kept.size)
        // The oldest kept file should be crash 3, the newest crash 12.
        assertTrue(kept.first().readText().contains("crash 12"))
        assertTrue(kept.last().readText().contains("crash 3"))
    }

    @Test
    fun previousHandlerRunsEvenIfRecordThrowsError() {
        val previousCalled = mutableListOf<Throwable>()
        val previous = Thread.UncaughtExceptionHandler { _, e -> previousCalled += e }
        Thread.setDefaultUncaughtExceptionHandler(previous)

        val crash = RuntimeException("app crash")
        installUncaughtCrashHandler(previous) { _, _ -> throw OutOfMemoryError("writer boom") }

        Thread.currentThread().uncaughtExceptionHandler?.uncaughtException(Thread.currentThread(), crash)

        assertEquals(listOf(crash), previousCalled)
    }

    @Test
    fun cancellationIsNotSwallowedByHandler() {
        val previous = Thread.UncaughtExceptionHandler { _, _ -> }
        Thread.setDefaultUncaughtExceptionHandler(previous)
        installUncaughtCrashHandler(previous) { _, _ -> throw CancellationException("cancelled") }

        val handler = Thread.getDefaultUncaughtExceptionHandler()
        var thrown: Throwable? = null
        try {
            handler?.uncaughtException(Thread.currentThread(), RuntimeException("crash"))
        } catch (e: Throwable) {
            thrown = e
        }

        assertTrue("cancellation was swallowed", thrown is CancellationException)
    }

    @Test
    fun recordLastBreadcrumbIncludesAgeAndDisclaimer() {
        val now = 1_700_000_000_000L
        val writer = CrashLogWriter(temp.root, clock = { now })
        val breadcrumb = DiagnosticBreadcrumb(
            screen = ScreenBreadcrumb.Library("Playlists", "Grid"),
            layout = LayoutBreadcrumb(0, 5, 6, 12),
            memory = MemoryBreadcrumb(64_000, 128_000, 16_000),
            monotonicMillis = 12_000L,
            wallClockMillis = now - 4_000L,
        )

        writer.recordLastBreadcrumb(breadcrumb)

        val files = crashLogs()
        assertEquals(1, files.size)
        val content = files.single().readText()
        assertTrue("missing disclaimer", content.contains("Last observed state; not proof of cause"))
        assertTrue("missing age", content.contains("Age: 4s"))
        assertTrue("missing tab", content.contains("Tab: Playlists"))
        assertTrue("missing layout", content.contains("Layout mode: Grid"))
        assertTrue("missing first index", content.contains("First visible index: 0"))
        assertTrue("missing last index", content.contains("Last visible index: 5"))
        assertTrue("missing memory used", content.contains("Memory used: 64000 KB"))
        assertTrue("missing build", content.contains(BuildConfig.GIT_SHA))
        assertFalse("must not contain user content", content.contains("Liked songs"))
    }

    private fun crashLogs(): List<File> = temp.root
        .listFiles { it.name.startsWith("crash-") && it.name.endsWith(".txt") }
        ?.sortedByDescending { it.name }
        ?.toList()
        .orEmpty()
}

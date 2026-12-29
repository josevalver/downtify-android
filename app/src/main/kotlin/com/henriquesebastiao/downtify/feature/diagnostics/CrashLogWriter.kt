package com.henriquesebastiao.downtify.feature.diagnostics

import com.henriquesebastiao.downtify.BuildConfig
import java.io.File
import java.io.PrintWriter
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException

/**
 * Writes uncaught exception stack traces and OS process exit metadata to disk
 * for diagnostic builds.
 *
 * Storage failures are swallowed: logging a crash must never itself crash.
 */
class CrashLogWriter(private val logsDir: File, private val clock: () -> Long = System::currentTimeMillis) {
    /** Writes [throwable] for [threadName] and prunes old logs. */
    @Suppress("TooGenericExceptionCaught")
    fun record(threadName: String, throwable: Throwable) {
        try {
            val timestamp = formatTimestamp(clock())
            File(logsDir, "crash-$timestamp.txt").bufferedWriter().use { writer ->
                writer.appendLine("Type: Uncaught exception")
                writer.appendLine("Thread: $threadName")
                writer.appendLine("Time: $timestamp")
                writer.appendLine("App: ${BuildConfig.APPLICATION_ID}")
                writer.appendLine("Version: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                writer.appendLine("Build: ${BuildConfig.GIT_SHA}")
                writer.newLine()
                throwable.printStackTrace(PrintWriter(writer))
            }
            prune()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Ignore storage errors so the original crash handler still runs.
        }
    }

    /**
     * Writes the last saved [breadcrumb] as a crash log the user can share.
     *
     * The output is explicitly labelled "last observed state; not proof of cause"
     * and includes the breadcrumb's age in seconds so data from an unrelated
     * earlier session is easy to distinguish.
     *
     * Returns true when the report was successfully persisted.
     */
    @Suppress("TooGenericExceptionCaught")
    fun recordLastBreadcrumb(breadcrumb: DiagnosticBreadcrumb): Boolean = try {
        val timestamp = formatTimestamp(clock())
        File(logsDir, "crash-$timestamp-breadcrumb.txt").bufferedWriter().use { writer ->
            writer.appendLine("Type: Last observed state; not proof of cause")
            writer.appendLine("Time: ${formatReadableTime(breadcrumb.wallClockMillis)}")
            writer.appendLine("Age: ${(clock() - breadcrumb.wallClockMillis) / 1000}s")
            writer.appendLine("Monotonic: ${breadcrumb.monotonicMillis}ms")
            val screen = breadcrumb.screen as ScreenBreadcrumb.Library
            writer.appendLine("Screen: library")
            writer.appendLine("Tab: ${screen.tab}")
            writer.appendLine("Layout mode: ${screen.layoutMode}")
            breadcrumb.layout?.let { layout ->
                writer.appendLine("First visible index: ${layout.firstVisibleIndex}")
                writer.appendLine("Last visible index: ${layout.lastVisibleIndex}")
                writer.appendLine("Visible rows: ${layout.visibleCount}")
                writer.appendLine("Total rows: ${layout.totalCount}")
            }
            writer.appendLine("Memory used: ${breadcrumb.memory.usedKbytes} KB")
            writer.appendLine("Memory total: ${breadcrumb.memory.totalKbytes} KB")
            writer.appendLine("Memory threshold: ${breadcrumb.memory.thresholdKbytes} KB")
            writer.appendLine(
                "Recording build: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) ${BuildConfig.GIT_SHA}",
            )
        }
        prune()
        true
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }

    /**
     * Writes an OS process exit [report] and prunes old logs. The file name uses
     * the event timestamp plus a stable SHA-256 suffix derived from the exit
     * identity, so distinct exits at the same millisecond do not collide.
     *
     * Returns true when the report was successfully persisted.
     */
    @Suppress("TooGenericExceptionCaught")
    fun recordProcessExit(report: ProcessExitReport, identityKey: String): Boolean = try {
        val timestamp = formatTimestamp(report.timestampMillis)
        File(logsDir, "crash-$timestamp-exit-$identityKey.txt").bufferedWriter().use { writer ->
            writer.appendLine("Type: OS process exit")
            writer.appendLine("Time: ${formatReadableTime(report.timestampMillis)}")
            writer.appendLine("Process: ${report.processName}")
            writer.appendLine("Reason: ${ProcessExitReasons.symbol(report.reasonCode)} (${report.reasonCode})")
            writer.appendLine(
                "Importance: ${ProcessExitReasons.importanceSymbol(report.importance)} (${report.importance})",
            )
            writer.appendLine("Status: ${report.status}")
            writer.appendLine("PSS: ${report.pssKbytes} KB")
            writer.appendLine("RSS: ${report.rssKbytes} KB")
            writer.appendLine("Death build: not available")
            writer.appendLine(
                "Recording build: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) ${BuildConfig.GIT_SHA}",
            )
        }
        prune()
        true
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        // Ignore storage errors so startup is not blocked.
        false
    }

    /** The newest crash logs, most recent first, capped at [limit]. */
    fun newest(limit: Int = DEFAULT_SHARE_LIMIT): List<File> = logsDir
        .listFiles { file -> file.isFile && file.name.startsWith("crash-") && file.name.endsWith(".txt") }
        ?.sortedByDescending { it.name }
        ?.take(limit)
        .orEmpty()

    /** All crash logs, most recent first. */
    private fun all(): List<File> = newest(Int.MAX_VALUE)

    private fun prune(keep: Int = MAX_FILES) {
        val files = all()
        if (files.size > keep) {
            files.drop(keep).forEach { it.delete() }
        }
    }

    companion object {
        private const val MAX_FILES = 10
        private const val DEFAULT_SHARE_LIMIT = 3
        private val TIMESTAMP_FORMAT = DateTimeFormatter
            .ofPattern("yyyyMMdd-HHmmss-SSS", Locale.US)
            .withZone(ZoneId.systemDefault())
        private val READABLE_FORMAT = DateTimeFormatter
            .ofPattern("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
            .withZone(ZoneId.systemDefault())

        /** Creates a writer that stores logs under [filesDir]/crash-logs. */
        fun create(filesDir: File): CrashLogWriter = CrashLogWriter(
            File(filesDir, "crash-logs").also { it.mkdirs() },
        )

        /** Creates a writer that stores logs under [filesDir]/crash-logs with a custom [clock]. */
        fun create(filesDir: File, clock: () -> Long): CrashLogWriter = CrashLogWriter(
            File(filesDir, "crash-logs").also { it.mkdirs() },
            clock,
        )

        private fun formatTimestamp(epochMillis: Long): String =
            TIMESTAMP_FORMAT.format(Instant.ofEpochMilli(epochMillis))

        private fun formatReadableTime(epochMillis: Long): String =
            READABLE_FORMAT.format(Instant.ofEpochMilli(epochMillis))
    }
}

package com.henriquesebastiao.downtify.feature.diagnostics

import java.io.File
import java.io.PrintWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException

/**
 * Writes uncaught exception stack traces to disk for diagnostic builds.
 *
 * Storage failures are swallowed: logging a crash must never itself crash.
 */
class CrashLogWriter(private val logsDir: File, private val clock: () -> Long = System::currentTimeMillis) {
    /** Writes [throwable] for [threadName] and prunes old logs. */
    @Suppress("TooGenericExceptionCaught")
    fun record(threadName: String, throwable: Throwable) {
        try {
            val timestamp = TIMESTAMP_FORMAT.format(Date(clock()))
            File(logsDir, "crash-$timestamp.txt").bufferedWriter().use { writer ->
                writer.appendLine("Thread: $threadName")
                writer.appendLine("Time: $timestamp")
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
        private val TIMESTAMP_FORMAT = SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.US)

        /** Creates a writer that stores logs under [filesDir]/crash-logs. */
        fun create(filesDir: File): CrashLogWriter = CrashLogWriter(
            File(filesDir, "crash-logs").also { it.mkdirs() },
        )
    }
}

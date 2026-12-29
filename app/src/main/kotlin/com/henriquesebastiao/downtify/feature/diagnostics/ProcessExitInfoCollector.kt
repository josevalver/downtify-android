package com.henriquesebastiao.downtify.feature.diagnostics

import android.os.Build
import java.io.File
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Collects historical process exit reasons on Android 11+ and persists the
 * unexpected ones as metadata-only crash logs. Work runs on a background IO
 * dispatcher so startup is not blocked.
 *
 * A stored [DiagnosticBreadcrumb] is only merged into the crash logs when the
 * OS reports a recent unexpected process exit whose timestamp is within a small
 * tolerance of the breadcrumb. Ordinary lifecycle exits (EXIT_SELF,
 * USER_REQUESTED, USER_STOPPED) do not create breadcrumb crash reports, and an
 * unmatched breadcrumb is left in the store for a future matching death.
 */
class ProcessExitInfoCollector(
    private val logsDir: File,
    private val scope: CoroutineScope,
    private val source: ProcessExitSource,
    private val breadcrumbStore: BreadcrumbStore,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    /** Starts collection on the application scope. */
    fun start() {
        scope.launch { collect() }
    }

    /** Synchronous collection entry point for tests. */
    suspend fun collect() = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return@withContext
        try {
            val reports = source.load()
            val unexpected = reports.filter(ProcessExitReasons::isUnexpectedDeath)
            maybeMergeLastBreadcrumb(unexpected)
            val writer = CrashLogWriter.create(logsDir, clock)
            val recorded = loadRecordedKeys()
            for (report in unexpected) {
                val key = report.identityKey()
                if (key in recorded) continue
                if (writer.recordProcessExit(report, key)) {
                    recorded += key
                }
            }
            saveRecordedKeys(recorded)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Ignore diagnostics failures so startup is not blocked.
        }
    }

    /**
     * If the latest breadcrumb matches one of the [unexpected] process deaths
     * within [MATCH_TOLERANCE_MILLIS] and the breadcrumb was captured before (or
     * at most a small [CLOCK_SKEW_EPSILON_MILLIS] after) the death, merge it into
     * a crash log and clear the store. Otherwise leave the breadcrumb untouched so
     * normal restarts and startup IO races do not create misleading crash reports.
     */
    private fun maybeMergeLastBreadcrumb(unexpected: List<ProcessExitReport>) {
        if (unexpected.isEmpty()) return
        val breadcrumb = breadcrumbStore.read() ?: return
        val match = findMatchingExit(unexpected, breadcrumb)
        if (match == null) return
        val writer = CrashLogWriter.create(logsDir, clock)
        if (writer.recordLastBreadcrumb(breadcrumb)) {
            // Compare-and-clear: if a fresher breadcrumb was written between the
            // read and the successful crash-log write, leave that newer crumb in
            // the store instead of discarding it.
            breadcrumbStore.clearIfCurrent(breadcrumb)
        }
    }

    private fun findMatchingExit(
        reports: List<ProcessExitReport>,
        breadcrumb: DiagnosticBreadcrumb,
    ): ProcessExitReport? = reports
        .filter { isPlausibleMatch(it, breadcrumb) }
        .minByOrNull { abs(it.timestampMillis - breadcrumb.wallClockMillis) }

    private fun isPlausibleMatch(report: ProcessExitReport, breadcrumb: DiagnosticBreadcrumb): Boolean {
        val diff = report.timestampMillis - breadcrumb.wallClockMillis
        // The breadcrumb must not be from after the death (allow a tiny clock skew).
        // It must also be within the overall match tolerance.
        return diff >= -CLOCK_SKEW_EPSILON_MILLIS && diff <= MATCH_TOLERANCE_MILLIS
    }

    private fun loadRecordedKeys(): MutableSet<String> {
        val file = File(logsDir, RECORDED_KEYS_FILE)
        if (!file.exists()) return LinkedHashSet()
        return file.readLines()
            .filter { it.isNotBlank() }
            .toCollection(LinkedHashSet())
    }

    private fun saveRecordedKeys(keys: Set<String>) {
        val file = File(logsDir, RECORDED_KEYS_FILE)
        val tmp = File(logsDir, "$RECORDED_KEYS_FILE.tmp")
        val trimmed = keys.toList().takeLast(MAX_RECORDED_KEYS).toSet()
        val content = trimmed.joinToString("\n") + if (trimmed.isEmpty()) "" else "\n"
        try {
            tmp.writeText(content)
            if (!tmp.renameTo(file)) {
                tmp.delete()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            tmp.delete()
        }
    }

    companion object {
        private const val RECORDED_KEYS_FILE = "recorded-exits.txt"
        private const val MAX_RECORDED_KEYS = 50
        private const val MATCH_TOLERANCE_MILLIS = 60_000L
        private const val CLOCK_SKEW_EPSILON_MILLIS = 1_000L
    }
}

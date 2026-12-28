package com.henriquesebastiao.downtify.feature.diagnostics

import android.os.Build
import java.io.File
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Collects historical process exit reasons on Android 11+ and persists the
 * unexpected ones as metadata-only crash logs. Work runs on a background IO
 * dispatcher so startup is not blocked.
 */
class ProcessExitInfoCollector(
    private val logsDir: File,
    private val scope: CoroutineScope,
    private val source: ProcessExitSource,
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
            val reports = source.load().filter(ProcessExitReasons::isUnexpectedDeath)
            val writer = CrashLogWriter.create(logsDir, clock)
            val recorded = loadRecordedKeys()
            for (report in reports) {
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
    }
}

package com.henriquesebastiao.downtify.feature.diagnostics

import kotlin.coroutines.cancellation.CancellationException

/**
 * Installs a default uncaught exception handler that records the crash and then
 * chains to [previous]. The previous handler runs in a [finally] block so it is
 * invoked even if recording throws an [Error]. Cancellation is rethrown.
 */
fun installUncaughtCrashHandler(
    previous: Thread.UncaughtExceptionHandler?,
    record: (threadName: String, throwable: Throwable) -> Unit,
) {
    Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
        try {
            record(thread.name, throwable)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            // Swallow recording failures so the original handler still runs.
        } finally {
            previous?.uncaughtException(thread, throwable)
        }
    }
}

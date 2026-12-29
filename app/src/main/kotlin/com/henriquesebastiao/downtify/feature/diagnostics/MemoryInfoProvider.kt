package com.henriquesebastiao.downtify.feature.diagnostics

import android.app.ActivityManager
import android.content.Context

/** Source of process/device memory numbers for breadcrumbs. */
interface MemoryInfoProvider {
    fun snapshot(): MemoryBreadcrumb
}

/**
 * Reads the process heap from [Runtime] and the device low-memory threshold from
 * [ActivityManager]. All values are returned in kilobytes; no content is exposed.
 */
class RuntimeMemoryInfoProvider(context: Context) : MemoryInfoProvider {

    private val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager

    override fun snapshot(): MemoryBreadcrumb {
        val runtime = Runtime.getRuntime()
        val total = runtime.totalMemory()
        val free = runtime.freeMemory()
        val threshold = deviceThreshold()
        return MemoryBreadcrumb(
            usedKbytes = (total - free) / BYTES_PER_KB,
            totalKbytes = total / BYTES_PER_KB,
            thresholdKbytes = threshold / BYTES_PER_KB,
        )
    }

    private fun deviceThreshold(): Long {
        val am = activityManager ?: return 0L
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        return info.threshold
    }

    private companion object {
        const val BYTES_PER_KB = 1024L
    }
}

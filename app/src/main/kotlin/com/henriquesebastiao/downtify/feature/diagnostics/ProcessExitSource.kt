package com.henriquesebastiao.downtify.feature.diagnostics

import android.app.ActivityManager
import android.content.Context
import android.os.Build

/** Source of historical process exit reports. A fake implementation is used in tests. */
interface ProcessExitSource {
    fun load(): List<ProcessExitReport>
}

/** Real OS source backed by [ActivityManager.getHistoricalProcessExitReasons] (API 30+). */
class ActivityManagerProcessExitSource(context: Context) : ProcessExitSource {

    private val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    private val packageName = context.packageName

    override fun load(): List<ProcessExitReport> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return emptyList()
        val reasons = activityManager?.getHistoricalProcessExitReasons(packageName, 0, MAX_REASONS)
            ?: return emptyList()
        return reasons.map { info ->
            ProcessExitReport(
                timestampMillis = info.timestamp,
                processName = info.processName,
                reasonCode = info.reason,
                status = info.status,
                importance = info.importance,
                pssKbytes = info.pss,
                rssKbytes = info.rss,
            )
        }
    }

    companion object {
        private const val MAX_REASONS = 10
    }
}

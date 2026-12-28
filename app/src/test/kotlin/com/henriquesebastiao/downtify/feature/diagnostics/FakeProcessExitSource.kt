package com.henriquesebastiao.downtify.feature.diagnostics

class FakeProcessExitSource(private val reports: List<ProcessExitReport> = emptyList()) : ProcessExitSource {
    var loadCalls = 0
    var throwOnLoad: Throwable? = null

    override fun load(): List<ProcessExitReport> {
        loadCalls++
        throwOnLoad?.let { throw it }
        return reports
    }
}

package com.henriquesebastiao.downtify.feature.diagnostics

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * A small, privacy-safe snapshot of the UI the app was showing before a process death.
 *
 * Contains no names, URLs, track IDs, cover presence or other user content. All fields are either
 * safe enumerations (tab name, layout mode), row indices/counts, or memory numbers.
 */
@Serializable
data class DiagnosticBreadcrumb(
    @SerialName("screen") val screen: ScreenBreadcrumb,
    @SerialName("layout") val layout: LayoutBreadcrumb? = null,
    @SerialName("memory") val memory: MemoryBreadcrumb,
    @SerialName("monotonic") val monotonicMillis: Long,
    @SerialName("wall") val wallClockMillis: Long,
)

@Serializable
sealed class ScreenBreadcrumb {
    @Serializable
    @SerialName("library")
    data class Library(@SerialName("tab") val tab: String, @SerialName("layout") val layoutMode: String) :
        ScreenBreadcrumb()
}

@Serializable
data class LayoutBreadcrumb(
    @SerialName("first") val firstVisibleIndex: Int,
    @SerialName("last") val lastVisibleIndex: Int,
    @SerialName("visible") val visibleCount: Int,
    @SerialName("total") val totalCount: Int,
)

@Serializable
data class MemoryBreadcrumb(
    @SerialName("usedKb") val usedKbytes: Long,
    @SerialName("totalKb") val totalKbytes: Long,
    @SerialName("thresholdKb") val thresholdKbytes: Long,
)

package com.henriquesebastiao.downtify.feature.diagnostics

import java.security.MessageDigest
import java.util.Locale

/**
 * A snapshot of an Android process exit reason, extracted from
 * [android.app.ApplicationExitInfo] so the rest of the diagnostics code can stay
 * pure Kotlin and testable without a real OS source.
 */
data class ProcessExitReport(
    val timestampMillis: Long,
    val processName: String,
    val reasonCode: Int,
    val status: Int,
    val importance: Int,
    val pssKbytes: Long,
    val rssKbytes: Long,
)

/** Stable, opaque identity key for deduplication and filenames. */
fun ProcessExitReport.identityKey(): String = sha256Identity()

private fun ProcessExitReport.sha256Identity(): String {
    val input = listOf(timestampMillis, reasonCode, status, importance, pssKbytes, rssKbytes, processName)
        .joinToString("|")
    val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
    return digest.joinToString("") { "%02x".format(Locale.US, it.toInt() and 0xFF) }
}

package com.henriquesebastiao.downtify.feature.diagnostics

import java.io.File
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Persists a single latest [DiagnosticBreadcrumb] atomically.
 *
 * All reads, writes and clears are synchronized on the same lock so concurrent
 * jobs cannot observe a half-written file or race a clear against a fresh write.
 * Writes are also guarded by a monotonic timestamp so an older snapshot can never
 * overwrite a newer one.
 *
 * Writes go to a temp file and are renamed over the previous file, so a kill
 * mid-write never leaves a truncated breadcrumb. Storage failures are swallowed
 * so diagnostics can never break the app.
 */
open class BreadcrumbStore(private val file: File, private val json: Json = Json) {
    private val lock = Any()
    private var lastMonotonicMillis = Long.MIN_VALUE

    /** Overwrites the stored breadcrumb. Returns true when the write succeeded. */
    @Suppress("TooGenericExceptionCaught")
    open fun write(breadcrumb: DiagnosticBreadcrumb): Boolean = synchronized(lock) {
        if (breadcrumb.monotonicMillis < lastMonotonicMillis) return false
        try {
            val text = json.encodeToString(breadcrumb)
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(text)
            if (!tmp.renameTo(file)) {
                tmp.delete()
                false
            } else {
                lastMonotonicMillis = breadcrumb.monotonicMillis
                true
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    /** Returns the latest breadcrumb, or null if none exists or it cannot be parsed. */
    @Suppress("TooGenericExceptionCaught")
    fun read(): DiagnosticBreadcrumb? = synchronized(lock) { readUnlocked() }

    private fun readUnlocked(): DiagnosticBreadcrumb? = try {
        if (!file.exists()) return null
        json.decodeFromString<DiagnosticBreadcrumb>(file.readText())
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    /** Deletes the stored breadcrumb. */
    @Suppress("TooGenericExceptionCaught")
    fun clear(): Boolean = synchronized(lock) {
        try {
            file.delete()
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Deletes the stored breadcrumb only if it still equals [expected]. This
     * prevents the merge/clear path from losing a fresher breadcrumb that was
     * written between the read and the clear.
     */
    @Suppress("TooGenericExceptionCaught")
    fun clearIfCurrent(expected: DiagnosticBreadcrumb): Boolean = synchronized(lock) {
        if (readUnlocked() != expected) return false
        try {
            file.delete()
        } catch (_: Exception) {
            false
        }
    }

    /** The current file size in bytes. */
    fun sizeBytes(): Long = synchronized(lock) {
        if (file.exists()) file.length() else 0L
    }

    companion object {
        private const val FILENAME = "diagnostic-breadcrumb.json"

        /** Creates a store under [filesDir]. */
        fun create(filesDir: File): BreadcrumbStore = BreadcrumbStore(File(filesDir, FILENAME))
    }
}

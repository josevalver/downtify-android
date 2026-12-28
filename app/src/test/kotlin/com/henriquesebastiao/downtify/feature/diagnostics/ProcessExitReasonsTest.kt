package com.henriquesebastiao.downtify.feature.diagnostics

import android.app.ApplicationExitInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProcessExitReasonsTest {
    @Test
    fun reasonSymbols() {
        assertEquals("UNKNOWN", ProcessExitReasons.symbol(ApplicationExitInfo.REASON_UNKNOWN))
        assertEquals("LOW_MEMORY", ProcessExitReasons.symbol(ApplicationExitInfo.REASON_LOW_MEMORY))
        assertEquals("APP_CRASH", ProcessExitReasons.symbol(ApplicationExitInfo.REASON_CRASH))
        assertEquals("CRASH_NATIVE", ProcessExitReasons.symbol(ApplicationExitInfo.REASON_CRASH_NATIVE))
        assertEquals("ANR", ProcessExitReasons.symbol(ApplicationExitInfo.REASON_ANR))
        assertEquals("DEPENDENCY_DIED", ProcessExitReasons.symbol(ApplicationExitInfo.REASON_DEPENDENCY_DIED))
        assertEquals("REASON_99", ProcessExitReasons.symbol(99))
    }

    @Test
    fun importanceSymbols() {
        assertEquals("FOREGROUND", ProcessExitReasons.importanceSymbol(100))
        assertEquals("FOREGROUND_SERVICE", ProcessExitReasons.importanceSymbol(125))
        assertEquals("CACHED", ProcessExitReasons.importanceSymbol(400))
        assertEquals("IMPORTANCE_999", ProcessExitReasons.importanceSymbol(999))
    }

    @Test
    fun ordinaryUserExitsAreNotUnexpected() {
        assertFalse(isUnexpected(ApplicationExitInfo.REASON_EXIT_SELF))
        assertFalse(isUnexpected(ApplicationExitInfo.REASON_USER_REQUESTED))
        assertFalse(isUnexpected(ApplicationExitInfo.REASON_USER_STOPPED))
    }

    @Test
    fun unexpectedDeathsIncludeLowMemoryAnrNativeSignalAndUnknown() {
        assertTrue(isUnexpected(ApplicationExitInfo.REASON_LOW_MEMORY))
        assertTrue(isUnexpected(ApplicationExitInfo.REASON_ANR))
        assertTrue(isUnexpected(ApplicationExitInfo.REASON_CRASH_NATIVE))
        assertTrue(isUnexpected(ApplicationExitInfo.REASON_SIGNALED))
        assertTrue(isUnexpected(ApplicationExitInfo.REASON_UNKNOWN))
        assertTrue(isUnexpected(ApplicationExitInfo.REASON_DEPENDENCY_DIED))
    }

    private fun isUnexpected(reason: Int): Boolean = ProcessExitReasons.isUnexpectedDeath(
        ProcessExitReport(1L, "main", reason, 0, 100, 0, 0),
    )
}

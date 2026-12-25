package com.henriquesebastiao.downtify.core.data.sync

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class SyncRequestsTest {
    @Test
    fun `ordinary requests cannot replace a pending rescan`() = runTest {
        val requests = SyncRequests()
        requests.request(true)
        repeat(100) { requests.request() }
        val calls = mutableListOf<Boolean>()
        backgroundScope.launch { requests.collect { calls += it } }
        advanceTimeBy(2_000)
        runCurrent()
        assertEquals(listOf(true), calls)
    }

    @Test
    fun `requests during a sync run once afterwards and retain the rescan`() = runTest {
        val requests = SyncRequests()
        val finishFirst = CompletableDeferred<Unit>()
        val calls = mutableListOf<Boolean>()
        backgroundScope.launch {
            requests.collect {
                calls += it
                if (calls.size == 1) finishFirst.await()
            }
        }
        requests.request()
        advanceTimeBy(2_000)
        runCurrent()
        assertEquals(listOf(false), calls)
        requests.request(true)
        repeat(100) { requests.request() }
        runCurrent()
        assertEquals(listOf(false), calls)
        finishFirst.complete(Unit)
        advanceTimeBy(2_000)
        runCurrent()
        assertEquals(listOf(false, true), calls)
    }

    @Test
    fun `cancelling a session cancels its active sync`() = runTest {
        val requests = SyncRequests()
        val started = CompletableDeferred<Unit>()
        val cancelled = CompletableDeferred<Unit>()
        val session = backgroundScope.launch {
            requests.collect {
                started.complete(Unit)
                try {
                    CompletableDeferred<Unit>().await()
                } finally {
                    cancelled.complete(Unit)
                }
            }
        }
        requests.request()
        advanceTimeBy(2_000)
        runCurrent()
        check(started.isCompleted)
        session.cancel()
        runCurrent()
        check(cancelled.isCompleted)
        val calls = mutableListOf<Boolean>()
        backgroundScope.launch { requests.collect { calls += it } }
        requests.request(true)
        advanceTimeBy(2_000)
        runCurrent()
        assertEquals(listOf(true), calls)
    }

    @Test
    fun `burst of requests triggers one sync after debounce`() = runTest {
        val requests = SyncRequests()
        val calls = mutableListOf<Boolean>()
        backgroundScope.launch { requests.collect { calls += it } }
        repeat(10) { requests.request() }
        runCurrent()
        assertEquals(emptyList<Boolean>(), calls)
        advanceTimeBy(1_600)
        runCurrent()
        assertEquals(listOf(false), calls)
    }

    @Test
    fun `burst keeps refresh flag true if any request asked for rescan`() = runTest {
        val requests = SyncRequests()
        val calls = mutableListOf<Boolean>()
        backgroundScope.launch { requests.collect { calls += it } }
        repeat(5) { requests.request() }
        requests.request(true)
        repeat(5) { requests.request() }
        advanceTimeBy(1_600)
        runCurrent()
        assertEquals(listOf(true), calls)
    }
}

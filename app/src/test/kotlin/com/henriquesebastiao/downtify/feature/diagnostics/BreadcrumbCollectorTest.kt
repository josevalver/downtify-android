package com.henriquesebastiao.downtify.feature.diagnostics

import com.henriquesebastiao.downtify.core.data.settings.LibraryLayout
import com.henriquesebastiao.downtify.feature.library.LibraryTab
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class BreadcrumbCollectorTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val memory = MemoryBreadcrumb(usedKbytes = 1, totalKbytes = 2, thresholdKbytes = 3)
    private val memoryProvider = object : MemoryInfoProvider {
        override fun snapshot(): MemoryBreadcrumb = memory
    }
    private val dispatcher = StandardTestDispatcher()
    private val scope = TestScope(dispatcher)
    private val clock = { 1_700_000_000_000L }
    private val monotonic = { 5_000L }

    private fun collector(): BreadcrumbCollector = BreadcrumbCollector(
        store = BreadcrumbStore.create(temp.root),
        memoryInfo = memoryProvider,
        scope = scope,
        dispatcher = dispatcher,
        clock = clock,
        monotonicClock = monotonic,
    )

    @Test
    fun writeLibraryStoresPrivacySafeBreadcrumb() {
        val collector = collector()

        collector.writeLibrary(
            tab = LibraryTab.Playlists,
            layout = LibraryLayout.Grid,
            firstVisibleIndex = 0,
            lastVisibleIndex = 4,
            visibleCount = 5,
            totalCount = 20,
        )
        scope.advanceUntilIdle()

        val breadcrumb = BreadcrumbStore.create(temp.root).read()
        assertNotNull(breadcrumb)
        val screen = breadcrumb!!.screen as ScreenBreadcrumb.Library
        assertEquals("Playlists", screen.tab)
        assertEquals("Grid", screen.layoutMode)
        assertEquals(0, breadcrumb.layout!!.firstVisibleIndex)
        assertEquals(4, breadcrumb.layout.lastVisibleIndex)
        assertEquals(5, breadcrumb.layout.visibleCount)
        assertEquals(20, breadcrumb.layout.totalCount)
        assertEquals(memory, breadcrumb.memory)
        assertEquals(5_000L, breadcrumb.monotonicMillis)
        assertEquals(1_700_000_000_000L, breadcrumb.wallClockMillis)
    }

    @Test
    fun storeFailureDoesNotThrow() {
        // Point the store at a path whose parent is a file so writes fail.
        val parentAsFile = temp.newFile("parent")
        val store = BreadcrumbStore(File(parentAsFile, "breadcrumb.json"))
        val collector = BreadcrumbCollector(
            store = store,
            memoryInfo = memoryProvider,
            scope = scope,
            dispatcher = dispatcher,
            clock = clock,
            monotonicClock = monotonic,
        )

        collector.writeLibrary(
            tab = LibraryTab.Songs,
            layout = LibraryLayout.List,
            firstVisibleIndex = 0,
            lastVisibleIndex = 0,
            visibleCount = 0,
            totalCount = 0,
        )
        scope.advanceUntilIdle()

        assertNull(store.read())
    }

    @Test
    fun olderEventCannotOverwriteNewerWhenJobsExecuteOutOfOrder() {
        val firstStarted = CountDownLatch(1)
        val firstLatch = CountDownLatch(1)
        val memoryProvider = object : MemoryInfoProvider {
            private var calls = 0
            override fun snapshot(): MemoryBreadcrumb {
                val c = calls++
                if (c == 0) {
                    firstStarted.countDown()
                    firstLatch.await(5, TimeUnit.SECONDS)
                }
                return MemoryBreadcrumb(c.toLong() + 1, 2, 3)
            }
        }
        var mono = 1L
        val store = BreadcrumbStore.create(temp.root)
        val collector = BreadcrumbCollector(
            store = store,
            memoryInfo = memoryProvider,
            scope = CoroutineScope(Dispatchers.IO),
            dispatcher = Dispatchers.IO,
            clock = { 1_700_000_000_000L + mono },
            monotonicClock = { mono++ },
        )

        collector.writeLibrary(
            tab = LibraryTab.Playlists,
            layout = LibraryLayout.Grid,
            firstVisibleIndex = 0,
            lastVisibleIndex = 4,
            visibleCount = 5,
            totalCount = 20,
        )
        collector.writeLibrary(
            tab = LibraryTab.Songs,
            layout = LibraryLayout.List,
            firstVisibleIndex = 10,
            lastVisibleIndex = 14,
            visibleCount = 5,
            totalCount = 30,
        )

        assertTrue("first snapshot should start", firstStarted.await(5, TimeUnit.SECONDS))

        // Wait until the newer event has been persisted.
        val deadline = System.currentTimeMillis() + 5000L
        while (System.currentTimeMillis() < deadline) {
            if (store.read()?.monotonicMillis == 2L) break
            Thread.sleep(20)
        }

        // Release the older, blocked event.
        firstLatch.countDown()

        // Give it time to finish and verify it did not overwrite.
        Thread.sleep(200)
        val final = store.read()
        assertNotNull(final)
        assertEquals("older event must not overwrite newer", 2L, final!!.monotonicMillis)
        assertEquals("Songs", (final.screen as ScreenBreadcrumb.Library).tab)
    }
}

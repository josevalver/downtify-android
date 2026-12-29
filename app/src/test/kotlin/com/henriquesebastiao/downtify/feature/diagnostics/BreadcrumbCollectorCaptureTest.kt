package com.henriquesebastiao.downtify.feature.diagnostics

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.henriquesebastiao.downtify.core.data.settings.LibraryLayout
import com.henriquesebastiao.downtify.feature.library.LibraryTab
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Verifies that the capture helpers emit the first breadcrumb once per stable
 * diagnostic inputs, before the sample window, and that they map real list/grid
 * states to privacy-safe [LayoutBreadcrumb] values without user content.
 */
@Config(sdk = [34])
@RunWith(AndroidJUnit4::class)
class BreadcrumbCollectorCaptureTest {

    @get:Rule
    val compose = createComposeRule()

    @get:Rule
    val temp = TemporaryFolder()

    private val memoryProvider = object : MemoryInfoProvider {
        override fun snapshot(): MemoryBreadcrumb = MemoryBreadcrumb(1, 2, 3)
    }

    private fun collector(store: BreadcrumbStore = BreadcrumbStore.create(temp.root)): BreadcrumbCollector =
        BreadcrumbCollector(
            store = store,
            memoryInfo = memoryProvider,
            scope = CoroutineScope(Dispatchers.Unconfined),
            dispatcher = Dispatchers.Unconfined,
            clock = { 1L },
            monotonicClock = { 1L },
        )

    private inner class CountingStore(file: File) : BreadcrumbStore(file) {
        val writes = mutableListOf<DiagnosticBreadcrumb>()
        override fun write(breadcrumb: DiagnosticBreadcrumb): Boolean {
            writes += breadcrumb
            return super.write(breadcrumb)
        }
    }

    @Test
    fun captureListWritesEntryBreadcrumbDuringCompositionWithoutWaitingForSample() {
        val collector = collector()
        compose.setContent {
            val state = rememberLazyListState()
            collector.CaptureLibraryList(
                tab = LibraryTab.Playlists,
                layout = LibraryLayout.Grid,
                totalCount = 42,
                state = state,
            )
            LazyColumn(state = state, modifier = Modifier.height(200.dp)) {
                items(50) { Box(Modifier.height(50.dp)) }
            }
        }
        compose.waitForIdle()

        val breadcrumb = BreadcrumbStore.create(temp.root).read()
        assertNotNull(breadcrumb)
        val screen = breadcrumb!!.screen as ScreenBreadcrumb.Library
        assertEquals("Playlists", screen.tab)
        assertEquals("Grid", screen.layoutMode)
        assertEquals(42, breadcrumb.layout!!.totalCount)
        assertTrue("first persisted viewport should be non-empty", breadcrumb.layout.visibleCount > 0)
    }

    @Test
    fun captureGridWritesEntryBreadcrumbDuringCompositionWithoutWaitingForSample() {
        val collector = collector()
        compose.setContent {
            val state = rememberLazyGridState()
            collector.CaptureLibraryGrid(
                tab = LibraryTab.Albums,
                layout = LibraryLayout.List,
                totalCount = 100,
                state = state,
            )
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                state = state,
                modifier = Modifier.height(200.dp),
            ) {
                items(100) { Box(Modifier.height(50.dp)) }
            }
        }
        compose.waitForIdle()

        val breadcrumb = BreadcrumbStore.create(temp.root).read()
        assertNotNull(breadcrumb)
        val screen = breadcrumb!!.screen as ScreenBreadcrumb.Library
        assertEquals("Albums", screen.tab)
        assertEquals("List", screen.layoutMode)
        assertEquals(100, breadcrumb.layout!!.totalCount)
        assertTrue("first persisted viewport should be non-empty", breadcrumb.layout.visibleCount > 0)
    }

    @Test
    fun captureListEmptyTotalCountWritesBreadcrumbWithoutHanging() {
        val store = CountingStore(File(temp.root, "empty-list-breadcrumb.json"))
        val collector = collector(store)
        compose.setContent {
            val state = rememberLazyListState()
            collector.CaptureLibraryList(
                tab = LibraryTab.Songs,
                layout = LibraryLayout.List,
                totalCount = 0,
                state = state,
            )
            LazyColumn(state = state, modifier = Modifier.height(200.dp)) {}
        }
        compose.waitForIdle()

        assertEquals("empty list should still write exactly one tab/count crumb", 1, store.writes.size)
        val breadcrumb = store.writes.single()
        val screen = breadcrumb.screen as ScreenBreadcrumb.Library
        assertEquals("Songs", screen.tab)
        assertEquals(0, breadcrumb.layout!!.totalCount)
        assertEquals(0, breadcrumb.layout.visibleCount)
    }

    @Test
    fun captureGridEmptyTotalCountWritesBreadcrumbWithoutHanging() {
        val store = CountingStore(File(temp.root, "empty-grid-breadcrumb.json"))
        val collector = collector(store)
        compose.setContent {
            val state = rememberLazyGridState()
            collector.CaptureLibraryGrid(
                tab = LibraryTab.Albums,
                layout = LibraryLayout.Grid,
                totalCount = 0,
                state = state,
            )
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                state = state,
                modifier = Modifier.height(200.dp),
            ) {}
        }
        compose.waitForIdle()

        assertEquals("empty grid should still write exactly one tab/count crumb", 1, store.writes.size)
        val breadcrumb = store.writes.single()
        val screen = breadcrumb.screen as ScreenBreadcrumb.Library
        assertEquals("Albums", screen.tab)
        assertEquals(0, breadcrumb.layout!!.totalCount)
        assertEquals(0, breadcrumb.layout.visibleCount)
    }

    @Test
    fun captureListDoesNotWriteRepeatedlyAcrossStableRecompositions() {
        val store = CountingStore(File(temp.root, "counting-list-breadcrumb.json"))
        val collector = collector(store)
        var counter by mutableStateOf(0)
        compose.setContent {
            @Suppress("UNUSED_VARIABLE")
            val trigger = counter
            val state = rememberLazyListState()
            collector.CaptureLibraryList(
                tab = LibraryTab.Playlists,
                layout = LibraryLayout.Grid,
                totalCount = 42,
                state = state,
            )
            LazyColumn(state = state, modifier = Modifier.height(200.dp)) {
                items(50) { Box(Modifier.height(50.dp)) }
            }
        }
        compose.waitForIdle()
        assertEquals("initial composition should write once", 1, store.writes.size)

        repeat(5) {
            counter++
            compose.waitForIdle()
        }
        assertEquals("stable inputs should not trigger additional writes", 1, store.writes.size)
    }

    @Test
    fun captureGridDoesNotWriteRepeatedlyAcrossStableRecompositions() {
        val store = CountingStore(File(temp.root, "counting-grid-breadcrumb.json"))
        val collector = collector(store)
        var counter by mutableStateOf(0)
        compose.setContent {
            @Suppress("UNUSED_VARIABLE")
            val trigger = counter
            val state = rememberLazyGridState()
            collector.CaptureLibraryGrid(
                tab = LibraryTab.Albums,
                layout = LibraryLayout.List,
                totalCount = 100,
                state = state,
            )
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                state = state,
                modifier = Modifier.height(200.dp),
            ) {
                items(100) { Box(Modifier.height(50.dp)) }
            }
        }
        compose.waitForIdle()
        assertEquals("initial composition should write once", 1, store.writes.size)

        repeat(5) {
            counter++
            compose.waitForIdle()
        }
        assertEquals("stable inputs should not trigger additional writes", 1, store.writes.size)
    }

    @Test
    fun listStateMapsVisibleWindowWithoutUserStrings() {
        var breadcrumb: LayoutBreadcrumb? = null
        compose.setContent {
            val state = rememberLazyListState()
            LazyColumn(state = state, modifier = Modifier.height(200.dp)) {
                items(50) { Box(Modifier.height(50.dp)) }
            }
            breadcrumb = state.toLayoutBreadcrumb(totalCount = 50)
        }

        assertEquals(50, breadcrumb!!.totalCount)
        assertTrue(breadcrumb!!.visibleCount > 0)
        assertTrue(breadcrumb!!.firstVisibleIndex >= 0)
        assertTrue(breadcrumb!!.lastVisibleIndex >= breadcrumb!!.firstVisibleIndex)
    }

    @Test
    fun gridStateMapsVisibleWindowWithoutUserStrings() {
        var breadcrumb: LayoutBreadcrumb? = null
        compose.setContent {
            val state = rememberLazyGridState()
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                state = state,
                modifier = Modifier.height(200.dp),
            ) {
                items(50) { Box(Modifier.height(50.dp)) }
            }
            breadcrumb = state.toLayoutBreadcrumb(totalCount = 50)
        }

        assertEquals(50, breadcrumb!!.totalCount)
        assertTrue(breadcrumb!!.visibleCount > 0)
        assertTrue(breadcrumb!!.firstVisibleIndex >= 0)
        assertTrue(breadcrumb!!.lastVisibleIndex >= breadcrumb!!.firstVisibleIndex)
    }
}

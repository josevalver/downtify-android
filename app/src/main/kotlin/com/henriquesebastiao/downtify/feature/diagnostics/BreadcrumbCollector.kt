package com.henriquesebastiao.downtify.feature.diagnostics

import android.os.SystemClock
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import com.henriquesebastiao.downtify.core.data.settings.LibraryLayout
import com.henriquesebastiao.downtify.feature.library.LibraryTab
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.sample
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * CompositionLocal used by Library screens to write privacy-safe breadcrumbs.
 * It is provided by [DowntifyApp]; tests can substitute a fake.
 */
val LocalBreadcrumbCollector = staticCompositionLocalOf<BreadcrumbCollector?> { null }

/**
 * Captures and persists UI breadcrumbs on a background dispatcher.
 *
 * Writes are fire-and-forget: callers never block and failures are swallowed.
 * This keeps tab launches and scrolls as fast as they were before diagnostics.
 * A [Mutex] serializes the actual store calls so concurrent jobs cannot
 * interleave on the same temp file, and the store itself rejects older
 * monotonic snapshots.
 */
@OptIn(FlowPreview::class)
class BreadcrumbCollector(
    private val store: BreadcrumbStore,
    private val memoryInfo: MemoryInfoProvider,
    private val scope: CoroutineScope,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = System::currentTimeMillis,
    private val monotonicClock: () -> Long = SystemClock::elapsedRealtime,
) {
    private val writeMutex = Mutex()

    /** Writes a generic [screen] breadcrumb with optional [layout] metadata. */
    fun write(screen: ScreenBreadcrumb, layout: LayoutBreadcrumb? = null) {
        // Capture timestamps synchronously at the event so that out-of-order
        // coroutine execution cannot assign a later monotonic timestamp to an
        // older snapshot. The memory snapshot remains async inside the launched
        // block because it may touch ActivityManager/Runtime.
        val monotonicMillis = monotonicClock()
        val wallClockMillis = clock()
        scope.launch(dispatcher) {
            try {
                val breadcrumb = DiagnosticBreadcrumb(
                    screen = screen,
                    layout = layout,
                    memory = memoryInfo.snapshot(),
                    monotonicMillis = monotonicMillis,
                    wallClockMillis = wallClockMillis,
                )
                writeMutex.withLock { store.write(breadcrumb) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Ignore: diagnostics must never break the app.
            }
        }
    }

    /** Writes the state of the Library at the current tab and scroll position. */
    fun writeLibrary(
        tab: LibraryTab,
        layout: LibraryLayout,
        firstVisibleIndex: Int,
        lastVisibleIndex: Int,
        visibleCount: Int,
        totalCount: Int,
    ) = write(
        screen = ScreenBreadcrumb.Library(tab.name, layout.name),
        layout = LayoutBreadcrumb(
            firstVisibleIndex = firstVisibleIndex,
            lastVisibleIndex = lastVisibleIndex,
            visibleCount = visibleCount,
            totalCount = totalCount,
        ),
    )

    /** Captures the visible row range of a Library list tab. */
    @Composable
    fun CaptureLibraryList(tab: LibraryTab, layout: LibraryLayout, totalCount: Int, state: LazyListState) {
        val currentTotalCount by rememberUpdatedState(totalCount)

        // Run once per diagnostic input tuple. Wait for the list to measure so the
        // first persisted snapshot contains the real visible window; empty lists
        // (totalCount == 0) still write a tab/count crumb. Later distinct scroll
        // changes are throttled to avoid per-frame disk writes.
        LaunchedEffect(tab, layout, totalCount, state) {
            snapshotFlow { state.layoutInfo.visibleItemsInfo.isNotEmpty() || currentTotalCount == 0 }
                .filter { it }
                .first()
            val firstLayout = snapshotFlow { state.toLayoutBreadcrumb(currentTotalCount) }.first()
            writeLibraryBreadcrumb(tab, layout, firstLayout)
            snapshotFlow { state.toLayoutBreadcrumb(currentTotalCount) }
                .distinctUntilChanged()
                .drop(1)
                .sample(SAMPLE_MILLIS)
                .collect { writeLibraryBreadcrumb(tab, layout, it) }
        }
    }

    /** Captures the visible row range of a Library grid tab. */
    @Composable
    fun CaptureLibraryGrid(tab: LibraryTab, layout: LibraryLayout, totalCount: Int, state: LazyGridState) {
        val currentTotalCount by rememberUpdatedState(totalCount)

        // Run once per diagnostic input tuple. Wait for the grid to measure so the
        // first persisted snapshot contains the real visible window; empty grids
        // (totalCount == 0) still write a tab/count crumb. Later distinct scroll
        // changes are throttled to avoid per-frame disk writes.
        LaunchedEffect(tab, layout, totalCount, state) {
            snapshotFlow { state.layoutInfo.visibleItemsInfo.isNotEmpty() || currentTotalCount == 0 }
                .filter { it }
                .first()
            val firstLayout = snapshotFlow { state.toLayoutBreadcrumb(currentTotalCount) }.first()
            writeLibraryBreadcrumb(tab, layout, firstLayout)
            snapshotFlow { state.toLayoutBreadcrumb(currentTotalCount) }
                .distinctUntilChanged()
                .drop(1)
                .sample(SAMPLE_MILLIS)
                .collect { writeLibraryBreadcrumb(tab, layout, it) }
        }
    }

    private fun writeLibraryBreadcrumb(tab: LibraryTab, layout: LibraryLayout, breadcrumb: LayoutBreadcrumb) =
        writeLibrary(
            tab = tab,
            layout = layout,
            firstVisibleIndex = breadcrumb.firstVisibleIndex,
            lastVisibleIndex = breadcrumb.lastVisibleIndex,
            visibleCount = breadcrumb.visibleCount,
            totalCount = breadcrumb.totalCount,
        )

    private companion object {
        const val SAMPLE_MILLIS = 2_000L
    }
}

/** Maps a [LazyListState] to a privacy-safe [LayoutBreadcrumb]. */
internal fun LazyListState.toLayoutBreadcrumb(totalCount: Int): LayoutBreadcrumb {
    val visible = layoutInfo.visibleItemsInfo
    return LayoutBreadcrumb(
        firstVisibleIndex = firstVisibleItemIndex,
        lastVisibleIndex = visible.lastOrNull()?.index ?: firstVisibleItemIndex,
        visibleCount = visible.size,
        totalCount = totalCount,
    )
}

/** Maps a [LazyGridState] to a privacy-safe [LayoutBreadcrumb]. */
internal fun LazyGridState.toLayoutBreadcrumb(totalCount: Int): LayoutBreadcrumb {
    val visible = layoutInfo.visibleItemsInfo
    return LayoutBreadcrumb(
        firstVisibleIndex = firstVisibleItemIndex,
        lastVisibleIndex = visible.lastOrNull()?.index ?: firstVisibleItemIndex,
        visibleCount = visible.size,
        totalCount = totalCount,
    )
}

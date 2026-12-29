package com.henriquesebastiao.downtify.feature.diagnostics

import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BreadcrumbStoreTest {
    @get:Rule
    val temp = TemporaryFolder()

    private fun store(): BreadcrumbStore = BreadcrumbStore.create(temp.root)

    private fun libraryBreadcrumb() = DiagnosticBreadcrumb(
        screen = ScreenBreadcrumb.Library("Playlists", "Grid"),
        layout = LayoutBreadcrumb(0, 5, 6, 12),
        memory = MemoryBreadcrumb(usedKbytes = 64_000, totalKbytes = 128_000, thresholdKbytes = 16_000),
        monotonicMillis = 12_000L,
        wallClockMillis = 1_700_000_000_000L,
    )

    @Test
    fun writeAndReadRoundTrip() {
        val store = store()
        val breadcrumb = libraryBreadcrumb()

        assertTrue(store.write(breadcrumb))
        assertNotNull(store.read())
        assertEquals(breadcrumb, store.read())
    }

    @Test
    fun overwritesPreviousBreadcrumbWithLatest() {
        val store = store()
        val first = libraryBreadcrumb()
        val second = first.copy(
            screen = ScreenBreadcrumb.Library("Songs", "List"),
            layout = LayoutBreadcrumb(10, 20, 11, 100),
        )

        store.write(first)
        store.write(second)

        assertEquals(second, store.read())
    }

    @Test
    fun fileStaysUnderOneKilobyte() {
        val store = store()
        store.write(libraryBreadcrumb())

        assertTrue("breadcrumb file should stay under 1 KB", store.sizeBytes() < 1024)
    }

    @Test
    fun readReturnsNullForMissingFile() {
        assertNull(store().read())
    }

    @Test
    fun readReturnsNullForMalformedJson() {
        val file = File(temp.root, "diagnostic-breadcrumb.json")
        file.writeText("not json")

        assertNull(BreadcrumbStore(file).read())
    }

    @Test
    fun clearRemovesBreadcrumb() {
        val store = store()
        store.write(libraryBreadcrumb())

        assertTrue(store.clear())
        assertNull(store.read())
        assertEquals(0L, store.sizeBytes())
    }

    @Test
    fun writeReturnsFalseWhenParentIsNotADirectory() {
        // Parent is a file, so the temp file cannot be created inside it.
        val parentFile = temp.newFile("parent")
        val store = BreadcrumbStore(File(parentFile, "diagnostic-breadcrumb.json"))

        assertFalse(store.write(libraryBreadcrumb()))
    }

    @Test
    fun writeDoesNotLeakTempFileOnFailure() {
        val parentFile = temp.newFile("parent")
        val store = BreadcrumbStore(File(parentFile, "diagnostic-breadcrumb.json"))

        store.write(libraryBreadcrumb())

        val temps = temp.root.listFiles { it.name.endsWith(".tmp") }?.toList().orEmpty()
        assertTrue("no temp file should leak", temps.isEmpty())
    }

    @Test
    fun rejectsOlderMonotonicSnapshot() {
        val store = store()
        val first = libraryBreadcrumb().copy(monotonicMillis = 20_000L)
        val older = libraryBreadcrumb().copy(monotonicMillis = 19_999L)

        assertTrue(store.write(first))
        assertFalse("older monotonic snapshot should be rejected", store.write(older))
        assertEquals(first, store.read())
    }

    @Test
    fun concurrentWritesEndWithHighestMonotonicValue() {
        val store = store()
        val breadcrumbs = (1..50).map { i ->
            libraryBreadcrumb().copy(
                layout = LayoutBreadcrumb(i, i, i, i),
                monotonicMillis = i.toLong(),
            )
        }.shuffled()

        runBlocking {
            breadcrumbs
                .map { crumb -> async(Dispatchers.Default) { store.write(crumb) } }
                .awaitAll()
        }

        val winner = store.read()
        assertNotNull(winner)
        assertEquals(50L, winner!!.monotonicMillis)
        assertEquals(50, winner.layout!!.firstVisibleIndex)
    }

    @Test
    fun clearIfCurrentOnlyDeletesMatchingBreadcrumb() {
        val store = store()
        val first = libraryBreadcrumb()
        val second = first.copy(monotonicMillis = first.monotonicMillis + 1)

        store.write(first)
        assertTrue(store.clearIfCurrent(first))
        assertNull(store.read())

        store.write(second)
        assertFalse("non-matching clear should be rejected", store.clearIfCurrent(first))
        assertEquals(second, store.read())
    }

    @Test
    fun clearIfCurrentRejectsWhenFreshCrumbWasWrittenBetweenReadAndClear() {
        val store = store()
        val original = libraryBreadcrumb()
        val fresher = original.copy(monotonicMillis = original.monotonicMillis + 1)

        store.write(original)
        // Simulate a fresh breadcrumb being persisted after the collector read
        // [original] but before it attempted to clear the store.
        store.write(fresher)

        assertFalse("clear should be rejected because the store no longer matches", store.clearIfCurrent(original))
        assertEquals(fresher, store.read())
    }
}

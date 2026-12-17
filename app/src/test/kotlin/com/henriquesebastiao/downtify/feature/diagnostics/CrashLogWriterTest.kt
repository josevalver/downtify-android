package com.henriquesebastiao.downtify.feature.diagnostics

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CrashLogWriterTest {
    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun recordWritesThreadNameAndStackTrace() {
        val logsDir = temp.root
        val writer = CrashLogWriter(logsDir, clock = { 1_700_000_000_000L })

        writer.record("worker-thread", RuntimeException("Test crash"))

        val files = logsDir.listFiles()?.toList().orEmpty()
        assertEquals(1, files.size)
        val content = files.single().readText()
        assertTrue("missing thread name", content.contains("Thread: worker-thread"))
        assertTrue("missing exception class", content.contains("java.lang.RuntimeException"))
        assertTrue("missing exception message", content.contains("Test crash"))
    }

    @Test
    fun pruneKeepsOnlyTheNewestTenFiles() {
        val logsDir = temp.root
        var time = 1_700_000_000_000L
        val writer = CrashLogWriter(logsDir, clock = { time })

        repeat(13) {
            writer.record("main", RuntimeException("crash $it"))
            time += 1_000L
        }

        val kept = writer.newest(100)
        assertEquals(10, kept.size)
        // The oldest kept file should be crash 3, the newest crash 12.
        assertTrue(kept.first().readText().contains("crash 12"))
        assertTrue(kept.last().readText().contains("crash 3"))
    }
}

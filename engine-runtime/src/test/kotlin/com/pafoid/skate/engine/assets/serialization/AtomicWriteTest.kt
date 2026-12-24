package com.pafoid.skate.engine.assets.serialization

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.concurrent.Callable
import java.util.concurrent.Executors

class AtomicWriteTest {
    @TempDir
    lateinit var dir: File

    @Test
    fun ParallelWritersOfOneFile_AllSucceed_AndLeaveOneWholeFile() {
        val target = File(dir, "index.json")
        val contents = listOf("a", "b", "c").map { it.repeat(100_000) }
        val pool = Executors.newFixedThreadPool(contents.size)
        try {
            contents
                .map { text -> pool.submit(Callable { repeat(20) { writeAtomically(target, text.toByteArray()) } }) }
                .forEach { it.get() }
        } finally {
            pool.shutdownNow()
        }
        assertEquals(1, contents.count { it == target.readText() })
        assertEquals(listOf("index.json"), dir.list().orEmpty().toList())
    }
}

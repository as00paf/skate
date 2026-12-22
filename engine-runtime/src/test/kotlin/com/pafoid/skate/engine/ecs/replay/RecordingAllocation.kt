package com.pafoid.skate.engine.ecs.replay

import com.sun.management.ThreadMXBean
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import java.io.File
import java.lang.management.ManagementFactory

private const val MEASURED_FRAMES = 300

internal fun assertRecordingDoesNotAllocateInAJvmWithoutMocks(probe: Class<*>) {
    val java = File(System.getProperty("java.home"), "bin/java").path
    val process = ProcessBuilder(java, "-cp", System.getProperty("java.class.path"), probe.name)
        .redirectErrorStream(true).start()
    val output = process.inputStream.bufferedReader().readText().trim()
    assertEquals(0, process.waitFor(), "the probe failed: $output")
    val perFrame = output.lines().last().toLongOrNull()
    assertTrue(perFrame != null && perFrame in 0 until 64, "recording allocated bytes per frame: $output")
}

internal inline fun printAllocatedBytesPerFrame(warmUpFrames: Int, change: (Int) -> Unit, record: (Int) -> Unit) {
    val threads = ManagementFactory.getThreadMXBean() as ThreadMXBean
    val id = Thread.currentThread().id
    repeat(warmUpFrames) {
        change(it)
        record(it)
    }
    var recorded = 0L
    for (f in warmUpFrames until warmUpFrames + MEASURED_FRAMES) {
        change(f)
        val before = threads.getThreadAllocatedBytes(id)
        record(f)
        recorded += threads.getThreadAllocatedBytes(id) - before
    }
    println(recorded / MEASURED_FRAMES)
}

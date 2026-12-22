package com.pafoid.skate.engine.utils

import com.sun.management.ThreadMXBean
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import java.io.File
import java.lang.management.ManagementFactory
import java.util.concurrent.TimeUnit

private const val MEASURED_FRAMES = 300
private const val PROBE_TIMEOUT_SECONDS = 60L

internal fun assertAllocatesLessThanInFreshJvm(limitBytes: Long, probe: Class<*>, vararg jvmFlags: String) {
    val allocated = allocatedBytesInFreshJvm(probe, *jvmFlags)
    assertTrue(allocated in 0 until limitBytes, "${probe.simpleName} allocated $allocated bytes, limit $limitBytes")
}

internal fun allocatedBytesInFreshJvm(probe: Class<*>, vararg jvmFlags: String): Long {
    val java = File(System.getProperty("java.home"), "bin/java").path
    val process = ProcessBuilder(java, *jvmFlags, "-cp", System.getProperty("java.class.path"), probe.name)
        .redirectErrorStream(true).start()
    val output = process.inputStream.bufferedReader().readText().trim()
    assertTrue(process.waitFor(PROBE_TIMEOUT_SECONDS, TimeUnit.SECONDS), "the probe timed out: $output")
    assertEquals(0, process.exitValue(), "the probe failed: $output")
    return checkNotNull(output.lines().last().toLongOrNull()) { "the probe printed no byte count: $output" }
}

internal inline fun allocatedBytes(measured: () -> Unit): Long {
    val threads = ManagementFactory.getThreadMXBean() as ThreadMXBean
    check(threads.isThreadAllocatedMemorySupported && threads.isThreadAllocatedMemoryEnabled) {
        "this JVM does not count allocated bytes"
    }
    val id = Thread.currentThread().id
    threads.getThreadAllocatedBytes(id)
    val before = threads.getThreadAllocatedBytes(id)
    measured()
    return threads.getThreadAllocatedBytes(id) - before
}

internal inline fun printAllocatedBytesPerFrame(warmUpFrames: Int, change: (Int) -> Unit, record: (Int) -> Unit) {
    repeat(warmUpFrames) {
        change(it)
        record(it)
    }
    var recorded = 0L
    for (f in warmUpFrames until warmUpFrames + MEASURED_FRAMES) {
        change(f)
        recorded += allocatedBytes { record(f) }
    }
    println(recorded / MEASURED_FRAMES)
}

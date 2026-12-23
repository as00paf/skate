package com.pafoid.skate.engine.input

import com.sun.management.ThreadMXBean
import java.io.File
import java.lang.management.ManagementFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val WARM_UP_FRAMES = 200
private const val MEASURED_FRAMES = 1_000
private const val CODES = 400
private const val WITHOUT_ESCAPE_ANALYSIS = "-XX:-DoEscapeAnalysis"

class BindingListenerAllocationTest {
    @Test
    fun Gate_ReadingWhileNothingListens_AllocatesNothing() {
        val java = File(System.getProperty("java.home"), "bin/java").path
        val classPath = System.getProperty("java.class.path")
        val probe = IdleGateAllocationProbe::class.java.name
        val process = ProcessBuilder(java, WITHOUT_ESCAPE_ANALYSIS, "-cp", classPath, probe)
            .redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().readText().trim()
        assertEquals(0, process.waitFor(), "the probe failed: $output")
        val perFrame = output.lines().last().toLongOrNull()
        assertTrue(perFrame != null && perFrame in 0 until 64, "bytes allocated per frame: $output")
    }
}

object IdleGateAllocationProbe {
    private object HeldInput : RawInput by FakeRawInput() {
        override fun isKeyDown(key: Int) = true
        override fun wasKeyPressed(key: Int) = true
        override fun isMouseButtonDown(button: Int) = true
        override fun wasMouseButtonPressed(button: Int) = true
        override fun mouseDeltaX() = 1f
        override fun mouseDeltaY() = 1f
        override fun scrollY() = 1f
        override fun gamepadAxis(axis: Int, pad: Int) = 1f
        override fun isGamepadButtonDown(button: Int, pad: Int) = true
        override fun wasGamepadButtonPressed(button: Int, pad: Int) = true
    }

    @JvmStatic
    fun main(args: Array<String>) {
        val gate = BindingListener(HeldInput).gate(HeldInput)
        val threads = ManagementFactory.getThreadMXBean() as ThreadMXBean
        val id = Thread.currentThread().id
        var seen = 0f
        repeat(WARM_UP_FRAMES) { seen += readAll(gate) }
        val before = threads.getThreadAllocatedBytes(id)
        repeat(MEASURED_FRAMES) { seen += readAll(gate) }
        val allocated = threads.getThreadAllocatedBytes(id) - before
        check(seen > 0f)
        println(allocated / MEASURED_FRAMES)
    }

    private fun readAll(gate: RawInput): Float {
        var seen = gate.mouseDeltaX() + gate.mouseDeltaY() + gate.scrollY()
        for (code in 0 until CODES) {
            if (gate.isKeyDown(code) && gate.wasKeyPressed(code)) seen++
            if (gate.isMouseButtonDown(code) && gate.wasMouseButtonPressed(code)) seen++
            if (gate.isGamepadButtonDown(code, 0) && gate.wasGamepadButtonPressed(code, 0)) seen++
            seen += gate.gamepadAxis(code, 0)
        }
        return seen
    }
}

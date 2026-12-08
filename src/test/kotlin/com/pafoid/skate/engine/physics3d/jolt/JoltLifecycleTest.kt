package com.pafoid.skate.engine.physics3d.jolt

import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.physics3d.native.NativeLibraryLoader
import io.mockk.mockk
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.util.concurrent.TimeUnit

/** PHY-17e: Jolt worlds free their native resources, and single-threaded simulation is deterministic. */
class JoltLifecycleTest {

    /** Native memory and the JVM's thread count after each world of a [JoltLifecycleProbe] run. */
    private class WorldSamples(val native: LongArray, val threads: IntArray)

    /**
     * Runs [worlds] Jolt worlds in a fresh JVM ([JoltLifecycleProbe]) with a fixed heap, leaking [leakMb] of native
     * memory per world, and returns its samples. A JVM of its own: memory sampled in the test fork moves by hundreds of
     * MB with the fork's heap and the tests it ran before, under herd load more than any leak (QA-29).
     */
    private fun runWorlds(worlds: Int, leakMb: Int = 0): WorldSamples {
        val java = File(System.getProperty("java.home"), "bin/java").path
        val command = mutableListOf(java, "-Xms$CHILD_HEAP", "-Xmx$CHILD_HEAP", "-XX:+UseSerialGC", "-Xshare:off")
        System.getProperty(NativeLibraryLoader.NATIVES_DIR_PROPERTY)?.let { command += "-D${NativeLibraryLoader.NATIVES_DIR_PROPERTY}=$it" }
        command += listOf("-cp", System.getProperty("java.class.path"), JoltLifecycleProbe::class.java.name, "$worlds", "$leakMb")
        val process = ProcessBuilder(command).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().readLines()
        assertTrue(process.waitFor(2, TimeUnit.MINUTES), "probe did not exit")
        assertEquals(0, process.exitValue(), "probe failed:\n${output.joinToString("\n")}")
        val lines = output.filter { it.startsWith("WORLD ") }.map { it.split(' ') }
        assertEquals(worlds, lines.size, "probe output:\n${output.joinToString("\n")}")
        return WorldSamples(LongArray(worlds) { lines[it][2].toLong() }, IntArray(worlds) { lines[it][3].toInt() })
    }

    @Test
    fun JoltLifecycle_FiftyWorlds_FreeEverythingTheyOwn() {
        val samples = runWorlds(50)

        val growthMb = nativeGrowth(samples.native, early = 10 until 20, late = 40 until 50) / MB
        assertTrue(growthMb < LEAK_THRESHOLD_MB, "native (non-JVM) memory grew by $growthMb MB from worlds 10-19 to 40-49: ${mbList(samples.native)}")
        assertTrue(samples.threads.last() - samples.threads[9] < 8, "threads grew from ${samples.threads[9]} to ${samples.threads.last()}")
    }

    @Test
    fun JoltLifecycle_NativeLeakPerWorld_IsDetected() {
        val samples = runWorlds(30, leakMb = 32)

        val growthMb = nativeGrowth(samples.native, early = 5 until 15, late = 20 until 30) / MB
        assertTrue(growthMb >= LEAK_THRESHOLD_MB, "a 32 MB-per-world leak grew native memory by only $growthMb MB: ${mbList(samples.native)}")
    }

    @Test
    fun NativeGrowth_AllocatorDrainsOnlyInTheEarlyWindow_IsNotALeak() {
        // Sampled in the test fork, job 20261208-061559-physics-8fa5 (MB): a floor-only check saw +370 MB, peaks held at ~650
        val recorded = longArrayOf(
            614, 628, 629, 629, 363, 230, 618, 631, 631, 635, 624, 634, 634, 642, 513, 382, 254, 623, 642, 645,
            652, 641, 656, 655, 646, 644, 645, 645, 645, 513, 633, 637, 642, 645, 634, 650, 641, 649, 642, 638,
            640, 642, 628, 647, 651, 642, 624, 641, 641, 641,
        ).map { it * MB }.toLongArray()
        // The same run with 16 MB leaked per world from world 10 on
        val leaking = LongArray(recorded.size) { recorded[it] + maxOf(0, it - 9) * 16 * MB }

        assertTrue(nativeGrowth(recorded, 10 until 20, 40 until 50) / MB < LEAK_THRESHOLD_MB)
        assertTrue(nativeGrowth(leaking, 10 until 20, 40 until 50) / MB >= LEAK_THRESHOLD_MB)
    }

    @Test
    fun JoltDeterminism_SingleThread_SameSceneGivesIdenticalPoses() {
        fun run(): List<Pair<Vector3f, Quaternionf>> {
            val w = JoltPhysics3D(mockk(relaxed = true), threads = 1)
            try {
                val bodies = JoltLifecycleProbe.populate(w)
                repeat(300) { w.step(1f / 60f) }
                return bodies.map { go ->
                    val handle = go.components.filterIsInstance<RigidBody3D>().first().rawBody!!
                    handle.getLocation(Vector3f()) to handle.getRotation(Quaternionf())
                }
            } finally {
                w.destroy()
            }
        }
        JoltRuntime.ensureLoaded()

        val first = run()
        val second = run()

        assertTrue(first.drop(1).any { it.first.y < 0.6f && it.first.y > 0.4f }, "the pile should have settled")
        assertEquals(first, second)
    }

    companion object {
        private const val MB = 1024L * 1024L

        /** The probe's heap: fixed, so the JVM never grows or gives back heap between samples. */
        private const val CHILD_HEAP = "256m"

        /** A world holds a 16 MB temp allocator and a thread pool: a per-world leak over 30 worlds is at least 480 MB. */
        private const val LEAK_THRESHOLD_MB = 128

        /**
         * How much native memory rose from the [early] worlds to the [late] ones, in bytes. Leaked memory is never given
         * back, so it raises both the lowest and the highest sample; memory given back later (in a test fork, its G1
         * heap released ~130 MB per world and jumped back, QA-29) lowers only some samples. The growth is the smaller of
         * the two rises.
         */
        fun nativeGrowth(samples: LongArray, early: IntRange, late: IntRange): Long {
            val floor = samples.slice(late).min() - samples.slice(early).min()
            val peak = samples.slice(late).max() - samples.slice(early).max()
            return minOf(floor, peak)
        }

        private fun mbList(samples: LongArray) = samples.joinToString { "${it / MB}" }
    }
}

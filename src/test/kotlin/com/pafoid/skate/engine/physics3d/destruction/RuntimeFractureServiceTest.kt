package com.pafoid.skate.engine.physics3d.destruction

import com.pafoid.skate.engine.physics3d.fracture.RuntimeFracture
import com.pafoid.skate.engine.physics3d.fracture.RuntimeFractureReference
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.concurrent.Executor

/** PHY-29o §6.4.3: at most two fracture jobs at once, first breaks first, results cached by key. */
class RuntimeFractureServiceTest {
    /** Runs jobs only when the test says so. */
    private class Manual : Executor {
        val jobs = ArrayList<Runnable>()
        override fun execute(command: Runnable) { jobs += command }
        fun runAll() { val now = jobs.toList(); jobs.clear(); now.forEach { it.run() } }
    }

    private val cube = RuntimeFractureReference.voxels(setOf(Triple(0, 0, 0)), size = 1f)
    private val executor = Manual()
    private val service = RuntimeFractureService(executor = executor)

    private fun key(seed: Long) = RuntimeFractureKey.of("model:cube", seed, Vector3f(0.5f, 0.5f, 0.5f), 4, null)

    private fun submit(seed: Long, depth: Int = 0) =
        service.submit(key(seed), depth, { cube }) { RuntimeFracture.Request(it, Vector3f(0.5f, 0.5f, 0.5f), 4, seed) }

    @Test
    fun AtMostTwoJobsRun_FirstBreaksBeforeRefractures() {
        val a = submit(1)
        val b = submit(2)
        val refracture = submit(3, depth = 1)
        val c = submit(4)

        assertEquals(2, executor.jobs.size)
        assertEquals(2, service.queued)
        assertTrue(a.started && b.started)
        executor.runAll()
        service.pump()

        // The depth-0 break waiting went ahead of the earlier re-fracture
        assertTrue(c.started)
        assertTrue(refracture.started)
        assertNotNull(a.outcome)
        assertNull(c.outcome, "not run yet")
    }

    @Test
    fun SameKey_ComesFromTheCache_WithoutAJob() {
        val first = submit(9)
        executor.runAll()
        service.pump()
        val firstPieces = (first.outcome as RuntimeFractureService.Outcome.Pieces).result

        val again = submit(9)

        assertEquals(0, executor.jobs.size)
        assertSame(firstPieces, (again.outcome as RuntimeFractureService.Outcome.Pieces).result)
    }

    @Test
    fun MissingMeshOrRejectedInput_ReportFailure() {
        val missing = service.submit(key(1), 0, { null }) { RuntimeFracture.Request(it, Vector3f(), 4, 1) }
        val open = RuntimeFractureReference.voxels(setOf(Triple(0, 0, 0))).let {
            com.pafoid.skate.engine.physics3d.fracture.FractureMesh(it.positions, it.normals, it.uvs, it.indices.copyOf(30), IntArray(10))
        }
        val rejected = service.submit(key(2), 0, { open }) { RuntimeFracture.Request(it, Vector3f(), 4, 2) }
        executor.runAll()

        assertTrue(missing.outcome is RuntimeFractureService.Outcome.Failed)
        assertEquals("NOT_WATERTIGHT", (rejected.outcome as RuntimeFractureService.Outcome.Failed).reason)
    }
}

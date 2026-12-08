package com.pafoid.skate.engine.physics3d.jolt

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.attachComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.CapsuleCollider3D
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.physics3d.CharacterDescription
import com.pafoid.skate.engine.physics3d.CharacterScenes
import com.pafoid.skate.engine.physics3d.ColliderShape
import com.pafoid.skate.engine.physics3d.IPhysics3D
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.PhysicsBackends
import com.pafoid.skate.engine.physics3d.PhysicsContactListener
import com.pafoid.skate.engine.physics3d.constraints.HingeConstraint3D
import com.github.stephengold.joltjni.TempAllocatorImpl
import com.sun.management.OperatingSystemMXBean
import io.mockk.mockk
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.lang.management.ManagementFactory

/** PHY-17e: Jolt worlds free their native resources, and single-threaded simulation is deterministic. */
class JoltLifecycleTest {

    private fun IPhysics3D.body(at: Vector3f, collider: Component, mass: Float = 1f) = GameObject("Body").apply {
        addComponent(Transform(Vector3f(at)))
        addComponent(RigidBody3D(mass))
        attachComponent(collider)
        add(this)
    }

    /** A small busy scene: ground, a pile of boxes and capsules, a jointed pair, a contact listener. */
    private fun populate(w: IPhysics3D): List<GameObject> {
        w.contactListener = object : PhysicsContactListener {
            override fun onCollisionStarted(a: GameObject, b: GameObject, point: Vector3f, normal: Vector3f, impulse: Float) {}
            override fun onTriggerEnter(trigger: GameObject, other: GameObject) {}
            override fun onTriggerExit(trigger: GameObject, other: GameObject) {}
        }
        val bodies = mutableListOf(w.body(Vector3f(0f, -0.5f, 0f), BoxCollider3D(Vector3f(20f, 0.5f, 20f)), mass = 0f))
        for (i in 0 until 4) for (j in 0 until 4) for (k in 0 until 4) {
            // Small offsets so the pile topples in a non-trivial way
            val at = Vector3f(i * 1.1f + k * 0.07f, 0.5f + j * 1.05f, (i + j) * 0.03f + k * 1.1f)
            bodies += w.body(at, if ((i + j + k) % 3 == 0) CapsuleCollider3D(0.3f, 0.4f) else BoxCollider3D(Vector3f(0.5f)))
        }
        val a = w.createRigidBody(ColliderShape.Box(Vector3f(0.2f)), 1f).also { it.setLocation(Vector3f(-5f, 3f, 0f)) }
        val b = w.createRigidBody(ColliderShape.Box(Vector3f(0.2f)), 1f).also { it.setLocation(Vector3f(-5f, 2.5f, 0f)) }
        w.addConstraint(HingeConstraint3D(a, b, Vector3f(0f, -0.25f, 0f), Vector3f(0f, 0.25f, 0f), Vector3f(1f, 0f, 0f), Vector3f(1f, 0f, 0f)))
        // A walking character (PHY-19e): its CharacterVirtual, shapes, filters and inner body must be freed too
        val walker = CharacterScenes.characterObject(Vector3f(-8f, 0f, -8f))
        w.createCharacter(CharacterDescription.of(walker)!!, walker)!!.linearVelocity = Vector3f(1f, 0f, 0.5f)
        return bodies
    }

    /**
     * Process memory the JVM does not account for (native allocations such as Jolt's), in bytes, after a GC: process
     * committed memory minus the JVM's committed heap and non-heap, so heap resizing caused by other tests cancels out.
     */
    private fun nativeCommitted(os: OperatingSystemMXBean): Long {
        System.gc()
        val mem = ManagementFactory.getMemoryMXBean()
        return os.committedVirtualMemorySize - mem.heapMemoryUsage.committed - mem.nonHeapMemoryUsage.committed
    }

    /** Native memory and the JVM's thread count after each of a series of worlds. */
    private class WorldSamples(val native: LongArray, val threads: IntArray)

    /**
     * Runs [worlds] busy Jolt worlds one after the other, each destroyed after 30 steps, checks that each frees every
     * native object it owns, and samples memory and threads after each. [leak] runs on every world before it is destroyed.
     */
    private fun runWorlds(worlds: Int, leak: () -> Unit = {}): WorldSamples {
        val os = ManagementFactory.getOperatingSystemMXBean() as OperatingSystemMXBean
        val threadBean = ManagementFactory.getThreadMXBean()
        val native = LongArray(worlds)
        val threads = IntArray(worlds)
        repeat(worlds) { n ->
            val w = PhysicsBackends.create(PhysicsBackend.JOLT) as JoltPhysics3D
            populate(w)
            assertEquals(68, w.rigidBodyCount)
            repeat(30) { w.step(1f / 60f) }
            val owned = w.ownedNativeObjects()
            leak()

            w.destroy()

            val leaked = owned.filter { it.hasAssignedNativeObject() }
            assertTrue(leaked.isEmpty(), "world $n kept ${leaked.map { it::class.simpleName }}")
            native[n] = nativeCommitted(os)
            threads[n] = threadBean.threadCount
        }
        return WorldSamples(native, threads)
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
        // 32 MB of native memory per world that no world owns, kept reachable so jolt-jni's cleaner cannot free it
        val kept = mutableListOf<TempAllocatorImpl>()
        try {
            val samples = runWorlds(30) { kept += TempAllocatorImpl(32 * MB.toInt()) }

            val growthMb = nativeGrowth(samples.native, early = 5 until 15, late = 20 until 30) / MB
            assertTrue(growthMb >= LEAK_THRESHOLD_MB, "a 32 MB-per-world leak grew native memory by only $growthMb MB: ${mbList(samples.native)}")
        } finally {
            kept.forEach { it.close() }
        }
    }

    @Test
    fun NativeGrowth_AllocatorDrainsOnlyInTheEarlyWindow_IsNotALeak() {
        // Job 20261208-061559-physics-8fa5 (MB): the old floor-only check saw +370 MB, peaks held at ~650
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
                val bodies = populate(w)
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

        /** A world holds a 16 MB temp allocator and a thread pool: a per-world leak over 30 worlds is at least 480 MB. */
        private const val LEAK_THRESHOLD_MB = 128

        /**
         * How much native memory rose from the [early] worlds to the [late] ones, in bytes. The native allocator keeps
         * freed memory and gives it back to the OS irregularly: samples fall from a steady ceiling by ~130 MB per world
         * and jump back (QA-29), so a window without such a drain has a higher floor, and a window of only drains a
         * lower peak. Leaked memory is never given back and raises both the floor and the peak, so the growth is the
         * smaller of the two rises.
         */
        fun nativeGrowth(samples: LongArray, early: IntRange, late: IntRange): Long {
            val floor = samples.slice(late).min() - samples.slice(early).min()
            val peak = samples.slice(late).max() - samples.slice(early).max()
            return minOf(floor, peak)
        }

        private fun mbList(samples: LongArray) = samples.joinToString { "${it / MB}" }
    }
}

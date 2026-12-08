package com.pafoid.skate.engine.physics3d.jolt

import com.github.stephengold.joltjni.TempAllocatorImpl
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
import com.sun.management.OperatingSystemMXBean
import org.joml.Vector3f
import java.lang.management.ManagementFactory
import kotlin.system.exitProcess

/**
 * Runs Jolt worlds in a JVM of its own for [JoltLifecycleTest] (QA-29): process memory sampled inside a test fork moves
 * by hundreds of MB with that fork's heap and with the other tests it ran, which hid even a 32 MB-per-world leak. The
 * test starts this with a fixed heap, so the process holds only the JVM's steady memory and what the worlds leave.
 *
 * Arguments: the number of worlds, and the native memory (MB) to leak per world (0 for none). Prints one line per world,
 * `WORLD <n> <native bytes> <threads>`, or `KEPT <n> <classes>` and exits with 2 when a world did not free what it owns.
 */
object JoltLifecycleProbe {

    private fun IPhysics3D.body(at: Vector3f, collider: Component, mass: Float = 1f) = GameObject("Body").apply {
        addComponent(Transform(Vector3f(at)))
        addComponent(RigidBody3D(mass))
        attachComponent(collider)
        add(this)
    }

    /** A small busy scene: ground, a pile of boxes and capsules, a jointed pair, a contact listener, a character. */
    fun populate(w: IPhysics3D): List<GameObject> {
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

    /** Process memory the JVM does not account for (Jolt's allocations among them), in bytes, after a GC. */
    private fun nativeCommitted(os: OperatingSystemMXBean): Long {
        System.gc()
        val mem = ManagementFactory.getMemoryMXBean()
        return os.committedVirtualMemorySize - mem.heapMemoryUsage.committed - mem.nonHeapMemoryUsage.committed
    }

    @JvmStatic
    fun main(args: Array<String>) {
        val worlds = args[0].toInt()
        val leakBytes = args[1].toInt() * 1024 * 1024
        val os = ManagementFactory.getOperatingSystemMXBean() as OperatingSystemMXBean
        val threads = ManagementFactory.getThreadMXBean()
        // Leaked on purpose (tests of the detection): kept reachable so jolt-jni's cleaner cannot free them
        val kept = mutableListOf<TempAllocatorImpl>()
        repeat(worlds) { n ->
            val w = PhysicsBackends.create(PhysicsBackend.JOLT) as JoltPhysics3D
            populate(w)
            check(w.rigidBodyCount == 68) { "world $n has ${w.rigidBodyCount} bodies" }
            repeat(30) { w.step(1f / 60f) }
            val owned = w.ownedNativeObjects()
            if (leakBytes > 0) kept += TempAllocatorImpl(leakBytes)

            w.destroy()

            val leaked = owned.filter { it.hasAssignedNativeObject() }
            if (leaked.isNotEmpty()) {
                println("KEPT $n ${leaked.map { it::class.simpleName }}")
                exitProcess(2)
            }
            println("WORLD $n ${nativeCommitted(os)} ${threads.threadCount}")
        }
        System.out.flush()
        exitProcess(if (kept.size == (if (leakBytes > 0) worlds else 0)) 0 else 3)
    }
}

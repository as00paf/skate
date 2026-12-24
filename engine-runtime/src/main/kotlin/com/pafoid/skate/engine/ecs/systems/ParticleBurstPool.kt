package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ParticleEmitter
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.utils.WORLD_UP
import org.joml.Quaternionf
import org.joml.Vector3f
import org.joml.Vector3fc

/**
 * Pooled one-shot particle bursts: runtime-only (never saved) objects holding a [ParticleEmitter], at most [maxLive]
 * in the scene at once. A burst returns to the pool when its particles have died, when it outlived its longest
 * particle, or when something removed it from the scene. Owned by one system; not thread-safe.
 */
class ParticleBurstPool(private val baseName: String, val maxLive: Int) {

    class Burst internal constructor(val go: GameObject, val emitter: ParticleEmitter) {
        internal var age = 0f

        /** Which start this is: a burst that went back to the pool since comes out of it with another. */
        var run = 0
            internal set
    }

    private val live = ArrayList<Burst>()
    private val pool = ArrayList<Burst>()
    private var owner: Scene? = null

    val liveCount: Int get() = live.size

    /** [maxLive] bursts are live: [acquire] returns null. */
    val isFull: Boolean get() = live.size >= maxLive

    /** Objects kept for reuse (tests). */
    val pooledCount: Int get() = pool.size

    /**
     * Once per frame, before starting bursts: drops every burst when the scene changed or is not running, then recycles
     * the finished ones. False when [scene] is not running (start nothing).
     */
    fun update(scene: Scene, dt: Float): Boolean {
        if (owner !== scene) { dropAll(); owner = scene }
        if (!scene.isRunning) { dropAll(); return false }
        expire(dt)
        return true
    }

    /** A pooled or new burst to configure, then [start] or [release]; null when [maxLive] bursts are live. */
    fun acquire(): Burst? {
        if (isFull) return null
        return pool.removeLastOrNull() ?: run {
            val emitter = ParticleEmitter()
            val go = GameObject(baseName).addComponent(Transform()).addComponent(emitter)
            go.isRuntimeOnly = true
            Burst(go, emitter)
        }
    }

    /** Returns an acquired burst that was not started. */
    fun release(burst: Burst) {
        pool += burst
    }

    /**
     * Names the burst `baseName:suffix`, places it at world [point] with its +Y along [up] and adds it to [scene].
     * Its world matrix is set too, for a first step before the transforms update.
     */
    fun start(scene: Scene, burst: Burst, suffix: String, point: Vector3f, up: Vector3fc = WORLD_UP) {
        burst.go.name = "$baseName:$suffix"
        val t = burst.go.requireComponent<Transform>()
        t.translation.set(point)
        t.setOrientation(Quaternionf().rotationTo(WORLD_UP, up))
        t.worldMatrix.translationRotate(point, t.orientation)
        burst.age = 0f
        burst.run++
        scene.addChild(burst.go)
        live += burst
    }

    /**
     * Moves a burst that keeps emitting to world [point] and lets it live on from now. False when it went back to the
     * pool since the start that gave it [run].
     */
    fun follow(burst: Burst, run: Int, point: Vector3f): Boolean {
        if (burst.run != run || burst.go.parent == null) return false
        burst.go.requireComponent<Transform>().translation.set(point)
        burst.age = 0f
        return true
    }

    /** Takes every live burst out of its scene, back to the pool. */
    fun dropAll() {
        for (b in live) recycle(b)
        live.clear()
    }

    /** [dropAll], then forgets the pooled objects. */
    fun destroy() {
        dropAll()
        pool.clear()
        owner = null
    }

    private fun expire(dt: Float) {
        val it = live.iterator()
        while (it.hasNext()) {
            val b = it.next()
            b.age += dt
            if (!isDone(b)) continue
            it.remove()
            recycle(b)
        }
    }

    /** Out of the scene, every particle died (after its first step), or older than its longest particle. */
    private fun isDone(b: Burst): Boolean =
        b.go.parent == null ||
            (b.age > MIN_AGE && b.emitter.runtime.isFinished) ||
            b.age > b.emitter.lifetimeMax + GRACE

    private fun recycle(b: Burst) {
        b.go.parent?.removeChild(b.go)
        b.emitter.clear()
        pool += b
    }

    companion object {
        /** Seconds a burst is kept at least, so its first step has emitted. */
        const val MIN_AGE = 0.1f

        /** Seconds past the emitter's longest particle lifetime before a burst is recycled anyway. */
        const val GRACE = 0.5f
    }
}

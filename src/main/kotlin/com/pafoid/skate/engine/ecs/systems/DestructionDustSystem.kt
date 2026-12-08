package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ParticleEmitter
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.events.Fractured
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.particles.DustPresets
import org.joml.Vector3f
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * Dust, splinters, shards or sparks where a destructible prop breaks (PHY-29 §8, REN-73): on every [Fractured] event
 * a one-shot [ParticleEmitter] burst of the prop's `surface` ([DustPresets]) plays at the break point, stronger for a
 * shatter into many pieces or a hard hit. The bursts are runtime-only objects (never saved, not in the hierarchy),
 * pooled, at most [maxLive] at once (an explosion breaking a row of crates shows the first ones), and recycled once
 * their particles have died. Leaving play mode or changing scenes drops them.
 */
class DestructionDustSystem(eventSystem: EventSystem? = null, private val maxLive: Int = MAX_LIVE) : System() {

    private class Burst(val point: Vector3f, val surface: String, val impulse: Float, val pieces: Int)
    private class Live(val go: GameObject, val emitter: ParticleEmitter, var age: Float)

    private val pending = ConcurrentLinkedQueue<Burst>()
    private val live = ArrayList<Live>()
    private val pool = ArrayList<Live>()
    private var owner: Scene? = null
    private var seed = 0

    /** Bursts playing now (tests, stats). */
    val liveCount: Int get() = live.size

    /** Bursts started since the system was created. */
    var started = 0
        private set

    init {
        // Never unsubscribed: EventSystem.unsubscribe drops every listener of the type, gameplay's included.
        eventSystem?.subscribe<Fractured> { e -> pending.add(Burst(Vector3f(e.point), e.surface, e.impulse, e.pieces)) }
    }

    /** Queues a burst of [surface] at world [point] (the [Fractured] listener's path; scripts and tests too). */
    fun burst(point: Vector3f, surface: String, impulse: Float = 0f, pieces: Int = 0) {
        pending.add(Burst(Vector3f(point), surface, impulse, pieces))
    }

    override fun update(dt: Float) {
        if (owner !== scene) { dropAll(); owner = scene }
        if (!scene.isRunning) { dropAll(); pending.clear(); return }
        expire(dt)
        while (true) {
            val b = pending.poll() ?: break
            if (live.size >= maxLive) continue // over the cap: this break gets no dust
            start(b)
        }
    }

    private fun start(b: Burst) {
        val l = pool.removeLastOrNull() ?: run {
            val emitter = ParticleEmitter()
            val go = GameObject("Dust").addComponent(Transform()).addComponent(emitter)
            go.isRuntimeOnly = true
            Live(go, emitter, 0f)
        }
        val preset = DustPresets.of(b.surface)
        preset.applyTo(l.emitter, DustPresets.scale(b.pieces, b.impulse), seed++)
        l.go.name = "Dust:${b.surface}"
        val t = l.go.getComponent<Transform>()!!
        t.translation.set(b.point)
        t.worldMatrix.translation(b.point) // right for the first step, before the transforms update
        l.age = 0f
        scene.addChild(l.go)
        l.emitter.play()
        live += l
        started++
    }

    /** Recycles bursts whose particles have all died (or that outlived their longest particle). */
    private fun expire(dt: Float) {
        val it = live.iterator()
        while (it.hasNext()) {
            val l = it.next()
            l.age += dt
            val done = l.go.parent == null || (l.age > MIN_AGE && l.emitter.runtime.isFinished) || l.age > l.emitter.lifetimeMax + GRACE
            if (!done) continue
            it.remove()
            l.go.parent?.removeChild(l.go)
            l.emitter.clear()
            pool += l
        }
    }

    private fun dropAll() {
        for (l in live) {
            l.go.parent?.removeChild(l.go)
            l.emitter.clear()
            pool += l
        }
        live.clear()
    }

    override fun destroy() {
        dropAll()
        pool.clear()
        super.destroy()
    }

    companion object {
        const val MAX_LIVE = 24

        /** A burst is kept at least this long, so its first step has emitted. */
        private const val MIN_AGE = 0.1f
        private const val GRACE = 0.5f
    }
}

package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.events.Fractured
import com.pafoid.skate.engine.render.particles.DustPresets
import org.joml.Vector3f
import java.util.concurrent.ConcurrentLinkedQueue

/** One pooled, runtime-only particle burst per [Fractured] event, at most [maxLive] at once; dropped when play ends. */
class DestructionDustSystem(eventSystem: EventSystem? = null, maxLive: Int = MAX_LIVE) : System() {
    override val runsInEditMode: Boolean get() = true

    private class Request(val point: Vector3f, val surface: String, val impulse: Float, val pieces: Int)

    private val pending = ConcurrentLinkedQueue<Request>()
    private val bursts = ParticleBurstPool("Dust", maxLive)
    private var seed = 0

    val liveCount: Int get() = bursts.liveCount

    var started = 0
        private set

    init {
        // Never unsubscribed: EventSystem.unsubscribe drops every listener of the type, gameplay's included.
        eventSystem?.subscribe<Fractured> { e -> burst(e.point, e.surface, e.impulse, e.pieces) }
    }

    /** Queues a burst of [surface] at world [point] (the [Fractured] listener's path; scripts and tests too). */
    fun burst(point: Vector3f, surface: String, impulse: Float = 0f, pieces: Int = 0) {
        pending.add(Request(Vector3f(point), surface, impulse, pieces))
    }

    override fun update(dt: Float) {
        if (!bursts.update(scene, dt)) { pending.clear(); return }
        while (true) {
            val b = pending.poll() ?: break
            val l = bursts.acquire() ?: continue // over the cap: this break gets no dust
            DustPresets.of(b.surface).applyTo(l.emitter, DustPresets.scale(b.pieces, b.impulse), seed++)
            bursts.start(scene, l, b.surface, b.point)
            l.emitter.play()
            started++
        }
    }

    override fun destroy() {
        bursts.destroy()
        super.destroy()
    }

    companion object {
        const val MAX_LIVE = 24
    }
}

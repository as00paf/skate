package com.pafoid.skate.engine.net.session

import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.ecs.systems.SystemPhase
import kotlin.reflect.KClass
import java.lang.System as JSystem

/**
 * One network step of a [NetSession] per fixed step, after physics. Register it with the engine's systems, not a
 * scene's, so the session survives scene loads; destroying it leaves the session. [NetSessionFrameSystem] interpolates.
 */
class NetSessionSystem(
    val session: NetSession,
    private val clockMs: () -> Long = { JSystem.nanoTime() / NANOS_PER_MS },
) : System() {
    override val runsInEditMode: Boolean get() = true

    override val phase: SystemPhase get() = SystemPhase.FIXED_UPDATE
    override val runsAfter: List<KClass<out System>> get() = listOf(PhysicsSystem::class)

    override fun fixedUpdate(fixedDt: Float) = session.fixedStep(clockMs())

    override fun destroy() {
        session.leave()
        super.destroy()
    }
}

/** Writes what a client received, interpolated, before the transform and animation systems run. */
class NetSessionFrameSystem(val session: NetSession) : System() {
    override val runsInEditMode: Boolean get() = true

    override val phase: SystemPhase get() = SystemPhase.PRE_UPDATE

    override fun update(dt: Float) = session.frame(dt)
}

private const val NANOS_PER_MS = 1_000_000L

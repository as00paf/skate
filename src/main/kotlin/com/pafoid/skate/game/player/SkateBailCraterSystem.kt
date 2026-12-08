package com.pafoid.skate.game.player

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.TrailWriterComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.gameplay.trails.TrailWriters
import com.pafoid.skate.engine.getComponent
import org.joml.Vector3f
import java.util.IdentityHashMap
import kotlin.reflect.KClass

/**
 * Bail craters (GPL-50, REN-44 §11 task 6): the frame a skater with a [TrailWriterComponent] enters
 * [SkateState.BAIL], a body-sized crater along its fall is queued; `TrailStampSystem` presses it into the sand or snow
 * under it at the next fixed step (none on a rail, a ramp or concrete).
 */
class SkateBailCraterSystem : System() {

    override val runsAfter: List<KClass<out System>> get() = listOf(SkateStateSystem::class)

    private val skaters = query(SkateStateComponent::class, TrailWriterComponent::class, Transform::class, topLevelOnly = true)
    private val last = IdentityHashMap<GameObject, SkateState>()

    override fun init(scene: Scene) {
        super.init(scene)
        last.clear()
    }

    override fun update(dt: Float) {
        if (!scene.isRunning) return
        skaters.forEach { go ->
            val skate = go.getComponent<SkateStateComponent>()?.takeIf { it.enabled } ?: return@forEach
            val before = last.put(go, skate.state)
            if (!SkateBailCrater.entered(before, skate.state)) return@forEach
            val c = go.getComponent<TrailWriterComponent>()?.takeIf { it.enabled } ?: return@forEach
            val m = go.getComponent<Transform>()?.worldMatrix ?: return@forEach
            val velocity = go.getComponent<RigidBody3D>()?.linearVelocity ?: Vector3f()
            SkateBailCrater.queue(c, m.getTranslation(Vector3f()), m.positiveZ(Vector3f()), velocity)
        }
    }
}

/** The bail crater rules, pure. */
object SkateBailCrater {
    /** True on the frame a skater goes from any other state into [SkateState.BAIL]. */
    fun entered(before: SkateState?, now: SkateState): Boolean = now == SkateState.BAIL && before != null && before != SkateState.BAIL

    /**
     * Queues the crater of a bail at [feet]: along the fall ([velocity]'s heading, or [facing] below [STILL] m/s), as
     * deep as the speed warrants.
     */
    fun queue(c: TrailWriterComponent, feet: Vector3f, facing: Vector3f, velocity: Vector3f) {
        val speed = Vector3f(velocity.x, 0f, velocity.z).length()
        val direction = if (speed >= STILL) Vector3f(velocity.x, 0f, velocity.z) else facing
        TrailWriters.crater(c, feet, direction, maxOf(speed, -velocity.y))
    }

    /** Slower than this (m/s), the crater follows the facing. */
    const val STILL = 0.5f
}

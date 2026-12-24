package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.AreaEffectComponent
import com.pafoid.skate.engine.ecs.components.ParticleEmitter
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.events.HitEvent
import com.pafoid.skate.engine.gameplay.combat.Blasts
import com.pafoid.skate.engine.gameplay.combat.Exposure
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.ColliderShape
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import com.pafoid.skate.engine.physics3d.WorldPose
import com.pafoid.skate.engine.utils.WORLD_UP
import org.joml.Vector3f
import kotlin.reflect.KClass

/**
 * Ages [AreaEffectComponent]s and publishes a [HitEvent] every [TICK] seconds to each thing one burns, so standing in
 * it for its whole time costs exactly its damage per second times its seconds. Its particles stop a little before it
 * ends and fade out after it; then its object is removed.
 */
class AreaEffectSystem(
    private val events: EventSystem,
    private val queries: () -> ScenePhysicsQueries?,
) : System() {

    override val runsAfter: List<KClass<out System>> get() = listOf(ProjectileSystem::class)
    override val runsBefore: List<KClass<out System>> get() = listOf(AiSystem::class)

    private val areas = query(AreaEffectComponent::class, Transform::class)

    override fun update(dt: Float) {
        if (!scene.isRunning || scene.isPaused) return
        for (go in areas.entities.toList()) {
            val area = go.getComponent<AreaEffectComponent>()?.takeIf { it.enabled && !go.isDead } ?: continue
            step(go, area, dt)
        }
    }

    private fun step(go: GameObject, area: AreaEffectComponent, dt: Float) {
        val reach = area.reach
        area.age += dt
        val until = if (area.seconds > 0f) minOf(area.age, area.seconds) else area.age
        val elapsed = until - area.dealtUntil
        if (elapsed >= TICK || (area.over && elapsed > 0f)) {
            area.dealtUntil = until
            if (area.damagePerSecond > 0f && reach > 0f) burn(go, area, reach, area.damagePerSecond * elapsed)
        }
        if (area.seconds <= 0f) return
        val emitters = emittersOf(go)
        val fade = (emitters.maxOfOrNull { it.lifetimeMax } ?: 0f) / 2f
        if (area.age >= area.seconds - fade) emitters.forEach(ParticleEmitter::stop)
        if (area.age >= area.seconds + fade) go.destroy()
    }

    private fun emittersOf(go: GameObject): List<ParticleEmitter> =
        listOfNotNull(go.getComponent<ParticleEmitter>()) + go.children.flatMap(::emittersOf)

    private fun burn(go: GameObject, area: AreaEffectComponent, reach: Float, amount: Float) {
        val physics = queries() ?: return
        val centre = Vector3f(WorldPose.of(go).position)
        val from = Vector3f(centre).fma(LIFT, WORLD_UP)
        for (target in physics.overlap(ColliderShape.Capsule(reach, 0f, SPHERE_AXIS), centre)) {
            val damage = if (target === go) 0f else Exposure.damageTo(target, area.owner, amount)
            if (damage <= 0f) continue
            val at = Blasts.originOf(target, Exposure.bodyOf(target))
            if (Exposure.reaches(physics, from, target, at, go)) {
                events.publish(HitEvent(area.owner, target, damage, area.damageType, at, Vector3f(WORLD_UP)))
            }
        }
    }

    companion object {
        /** Seconds. */
        const val TICK = 0.5f

        /** A capsule with no straight part is a sphere; its axis does not matter. */
        private const val SPHERE_AXIS = 1

        /** Metres above the ground, so bumps in it do not shelter anyone. */
        private const val LIFT = 0.3f
    }
}

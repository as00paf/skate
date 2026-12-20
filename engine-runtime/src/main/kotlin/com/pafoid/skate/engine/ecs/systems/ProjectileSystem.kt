package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.AiComponent
import com.pafoid.skate.engine.ecs.components.ProjectileComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.events.HitEvent
import com.pafoid.skate.engine.gameplay.ai.Factions
import com.pafoid.skate.engine.gameplay.combat.Combat
import com.pafoid.skate.engine.gameplay.weapons.WeaponHit
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.ALL_LAYERS
import com.pafoid.skate.engine.physics3d.ColliderShape
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import org.joml.Vector3f
import kotlin.reflect.KClass

/**
 * Flies [ProjectileComponent]s. Each step sweeps a ray from the last position to the next, so a fast projectile cannot
 * tunnel through a wall. The first thing it meets ends it: a damageable target takes its damage, and anything within
 * its splash radius takes the splash damage falling off linearly to the edge (the direct target and the shooter are
 * left out of the splash; an AI's shots spare its own faction). A projectile with no hit is removed after its lifetime.
 */
class ProjectileSystem(
    private val events: EventSystem,
    private val queries: () -> ScenePhysicsQueries?,
) : System() {

    override val runsAfter: List<KClass<out System>> get() = listOf(WeaponSystem::class)

    private val projectiles = query(ProjectileComponent::class, Transform::class)

    override fun update(dt: Float) {
        if (!scene.isRunning || scene.isPaused) return
        val q = queries()
        val flying = ArrayList<GameObject>()
        projectiles.forEach { flying += it }
        for (go in flying) {
            if (go.isDead) continue
            go.getComponent<ProjectileComponent>()?.takeIf { it.enabled }?.let { step(q, go, it, dt) }
        }
    }

    private fun step(q: ScenePhysicsQueries?, go: GameObject, p: ProjectileComponent, dt: Float) {
        p.age += dt
        if (p.age > p.lifetime) {
            go.destroy()
            return
        }
        p.velocity.y -= GRAVITY * p.gravityScale * dt
        val next = Vector3f(p.velocity).mul(dt).add(p.position)
        val hit = q?.raycast(p.position, next, ALL_LAYERS, p.owner?.let(::bodyOf))
        if (hit == null) {
            p.position.set(next)
            go.getComponent<Transform>()?.translation?.set(next)
            return
        }
        val direct = Combat.damageable(hit.gameObject, p.owner)
        if (direct != null) damage(p, direct, p.damage, hit.point, hit.normal)
        if (p.splashRadius > 0f) splash(q, p, hit.point, direct)
        go.destroy()
    }

    private fun splash(q: ScenePhysicsQueries, p: ProjectileComponent, center: Vector3f, direct: GameObject?) {
        val sphere = ColliderShape.Capsule(p.splashRadius.coerceAtLeast(MIN_RADIUS), 1e-3f, 1)
        val targets = q.overlap(sphere, center, excludeBody = p.owner?.let(::bodyOf))
            .mapNotNull { Combat.damageable(it, p.owner) }
            .distinct()
            .filter { it !== direct }
        for (target in targets) {
            val at = target.getComponent<Transform>()?.worldMatrix?.getTranslation(Vector3f()) ?: Vector3f(center)
            val amount = Combat.falloff(p.splashDamage, at.distance(center), p.splashRadius)
            if (amount <= 0f) continue
            val normal = Vector3f(at).sub(center).let {
                if (it.lengthSquared() < EPSILON) it.set(0f, 1f, 0f) else it.normalize()
            }
            damage(p, target, amount, at, normal)
        }
    }

    private fun damage(p: ProjectileComponent, target: GameObject, amount: Float, point: Vector3f, normal: Vector3f) {
        val owner = p.owner
        if (owner?.getComponent<AiComponent>() != null && Factions.allied(owner, target)) return
        events.publish(HitEvent(owner, target, amount, p.damageType, Vector3f(point), Vector3f(normal)))
        if (owner != null) events.publish(WeaponHit(owner, p.weaponId, target, Vector3f(point), amount))
    }

    private fun bodyOf(go: GameObject): IPhysicsBody3D? =
        go.components.firstOrNull { it is IPhysicsBody3D } as? IPhysicsBody3D

    private companion object {
        const val GRAVITY = 9.81f
        const val MIN_RADIUS = 0.01f
        const val EPSILON = 1e-8f
    }
}

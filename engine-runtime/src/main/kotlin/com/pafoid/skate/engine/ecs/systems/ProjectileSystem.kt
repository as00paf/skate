package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.AiComponent
import com.pafoid.skate.engine.ecs.components.ProjectileComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.events.HitEvent
import com.pafoid.skate.engine.gameplay.ai.Factions
import com.pafoid.skate.engine.gameplay.combat.Blast
import com.pafoid.skate.engine.gameplay.combat.Blasts
import com.pafoid.skate.engine.gameplay.combat.Combat
import com.pafoid.skate.engine.gameplay.weapons.ImpactSurface
import com.pafoid.skate.engine.gameplay.weapons.WeaponHit
import com.pafoid.skate.engine.gameplay.weapons.WeaponImpact
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.ALL_LAYERS
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.PhysicsHit
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import org.joml.Vector3f
import kotlin.reflect.KClass

/**
 * Flies [ProjectileComponent]s. Each step sweeps a ray from the last position to the next, so a fast projectile cannot
 * tunnel through a wall. The first thing it meets ends it: a damageable target takes its damage, then a projectile with
 * a splash radius explodes there ([Blasts]) and any other publishes a [WeaponImpact]. The direct target takes no splash
 * damage; the shooter takes half; an AI's shots spare its own faction. One with no hit is removed after its lifetime.
 */
class ProjectileSystem(
    private val events: EventSystem,
    private val surfaces: ImpactSurface = ImpactSurface(),
    private val queries: () -> ScenePhysicsQueries?,
) : System() {

    override val runsAfter: List<KClass<out System>> get() = listOf(WeaponSystem::class)

    private val blasts = Blasts(events, queries)
    private val projectiles = query(ProjectileComponent::class, Transform::class)

    override fun update(dt: Float) {
        if (scene.isPaused) return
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
        val explodes = p.splashRadius > 0f
        if (!explodes) {
            val normal = Vector3f(hit.normal)
            events.publish(
                WeaponImpact(p.owner, p.weaponId, hit.gameObject, Vector3f(hit.point), normal, surfaces.of(hit)),
            )
        }
        val direct = Combat.damageable(hit.gameObject, p.owner)
        if (direct != null) damage(p, direct, p.damage, hit.point, hit.normal)
        if (explodes) explode(p, hit, direct)
        go.destroy()
    }

    private fun explode(p: ProjectileComponent, hit: PhysicsHit, direct: GameObject?) {
        val blast = Blast(
            Vector3f(hit.point), p.splashRadius, p.splashDamage, p.splashImpulse, p.damageType, p.owner,
            normal = Vector3f(hit.normal), surface = surfaces.of(hit), undamaged = direct,
            weaponId = p.weaponId,
        )
        val owner = p.owner
        blasts.explode(blast).forEach {
            if (owner != null && it.damage > 0f && it.target !== owner) {
                events.publish(WeaponHit(owner, p.weaponId, it.target, Vector3f(it.point), it.damage))
            }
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
    }
}

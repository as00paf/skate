package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.AreaEffectComponent
import com.pafoid.skate.engine.ecs.components.ProjectileComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.combat.Blasts
import com.pafoid.skate.engine.gameplay.combat.Combat
import com.pafoid.skate.engine.gameplay.weapons.BouncingFlight
import com.pafoid.skate.engine.gameplay.weapons.FlashWentOff
import com.pafoid.skate.engine.gameplay.weapons.ImpactSurface
import com.pafoid.skate.engine.gameplay.weapons.ProjectileContact
import com.pafoid.skate.engine.gameplay.weapons.ProjectileEffects
import com.pafoid.skate.engine.gameplay.weapons.ProjectileEnd
import com.pafoid.skate.engine.gameplay.weapons.StickyAnchor
import com.pafoid.skate.engine.gameplay.weapons.WeaponImpact
import com.pafoid.skate.engine.gameplay.weapons.ownerBody
import com.pafoid.skate.engine.gameplay.weapons.place
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.ALL_LAYERS
import com.pafoid.skate.engine.physics3d.PhysicsHit
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import com.pafoid.skate.engine.utils.WORLD_UP
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.reflect.KClass

/**
 * Flies [ProjectileComponent]s. Each step sweeps a ray from the last position to the next, so a fast projectile cannot
 * tunnel through a wall. The first thing it meets ends it, unless it bounces or sticks ([ProjectileContact]): then it
 * waits for its fuse, or for its thrower to set it off. Where it ends, a damageable target it hit takes its damage and
 * it does what its definition has of a blast ([Blasts]), a flash ([FlashWentOff]) and an [AreaEffectComponent]; with
 * none of these it publishes a [WeaponImpact]. The direct target takes no splash damage; the shooter takes half; an
 * AI's shots spare its own faction. One with no hit, no fuse and nothing to stick to is removed after its lifetime.
 *
 * Bullet misses a surface less than 1 cm from the start of a ray, so each sweep reaches past its own step: one that
 * ended just short of a surface is never where the next starts.
 */
class ProjectileSystem(
    private val events: EventSystem,
    private val surfaces: ImpactSurface = ImpactSurface(),
    private val spawn: (String) -> GameObject? = { null },
    private val queries: () -> ScenePhysicsQueries?,
) : System() {

    override val runsAfter: List<KClass<out System>> get() = listOf(WeaponSystem::class)

    private val effects = ProjectileEffects(events, queries, spawn) { scene.addChild(it) }
    private val projectiles = query(ProjectileComponent::class, Transform::class)

    override fun update(dt: Float) {
        if (scene.isPaused) return
        val q = queries()
        for (go in projectiles.entities.toList()) {
            if (go.isDead) continue
            go.getComponent<ProjectileComponent>()?.takeIf { it.enabled }?.let { step(q, go, it, dt) }
        }
    }

    private fun step(q: ScenePhysicsQueries?, go: GameObject, p: ProjectileComponent, dt: Float) {
        p.age += dt
        val fuse = p.spec.fuseSeconds
        when {
            p.triggered || (fuse > 0f && p.age >= fuse) -> effects.goOff(go, p, endOf(q, p))
            fuse <= 0f && p.anchor == null && p.age > p.lifetime -> go.destroy()
            else -> p.anchor?.let { stay(go, p, it) } ?: fly(q, go, p, dt)
        }
    }

    private fun stay(go: GameObject, p: ProjectileComponent, anchor: StickyAnchor) {
        if (anchor.holds) {
            p.place(go, anchor.point())
            turn(go, Vector3f(WORLD_UP), anchor.normal())
        } else {
            p.anchor = null
            p.velocity.zero()
            p.flown = 0f
            p.lifetime = p.age + p.spec.lifetime
        }
    }

    private fun fly(q: ScenePhysicsQueries?, go: GameObject, p: ProjectileComponent, dt: Float) {
        p.velocity.y -= GRAVITY * p.gravityScale * dt
        val speed = p.velocity.length()
        if (speed == 0f) return
        val direction = Vector3f(p.velocity).div(speed)
        val next = Vector3f(p.position).fma(speed * dt, direction)
        if (p.spec.contact == ProjectileContact.BOUNCE) {
            BouncingFlight(q, go, p, dt).fly(direction, next)
            return
        }
        val from = Vector3f(p.position).fma(-minOf(p.flown, BouncingFlight.SWEEP_MARGIN), direction)
        val hit = q?.raycast(from, next, ALL_LAYERS, p.ownerBody())
        if (hit == null) {
            p.flown += speed * dt
            p.place(go, next)
            turn(go, FORWARD_AXIS, p.velocity)
        } else if (p.spec.contact == ProjectileContact.STICK) {
            stick(go, p, hit)
        } else {
            strike(go, p, hit)
        }
    }

    private fun stick(go: GameObject, p: ProjectileComponent, hit: PhysicsHit) {
        val anchor = StickyAnchor(hit.gameObject, hit.point, hit.normal, surfaces.of(hit))
        p.anchor = anchor
        p.velocity.zero()
        stay(go, p, anchor)
    }

    private fun strike(go: GameObject, p: ProjectileComponent, hit: PhysicsHit) {
        val point = Vector3f(hit.point)
        val normal = Vector3f(hit.normal)
        val surface = surfaces.of(hit)
        if (!p.spec.goesOff) {
            events.publish(WeaponImpact(p.owner, p.weaponId, hit.gameObject, point, normal, surface))
        }
        val direct = Combat.damageable(hit.gameObject, p.owner)
        if (direct != null) effects.hit(p, direct, point, normal)
        effects.goOff(go, p, ProjectileEnd(point, normal, surface, direct))
    }

    private fun endOf(q: ScenePhysicsQueries?, p: ProjectileComponent): ProjectileEnd {
        p.anchor?.let { return ProjectileEnd(it.point(), it.normal(), it.surface) }
        val below = Vector3f(p.position).sub(0f, GROUND_REACH, 0f)
        val ground = q?.raycast(p.position, below, ALL_LAYERS, p.ownerBody())
        return if (ground == null) {
            ProjectileEnd(Vector3f(p.position))
        } else {
            ProjectileEnd(Vector3f(p.position), Vector3f(ground.normal), surfaces.of(ground))
        }
    }

    internal companion object {
        private const val GRAVITY = 9.81f
        private const val GROUND_REACH = 0.3f
        private val FORWARD_AXIS = Vector3f(0f, 0f, 1f)

        fun turn(go: GameObject, axis: Vector3f, direction: Vector3f) {
            if (direction.lengthSquared() > 0f) {
                go.getComponent<Transform>()?.setOrientation(Quaternionf().rotationTo(axis, direction))
            }
        }

        fun turnAhead(go: GameObject, direction: Vector3f) = turn(go, FORWARD_AXIS, direction)
    }
}

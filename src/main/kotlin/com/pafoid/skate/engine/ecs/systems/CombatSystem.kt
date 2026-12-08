package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.AttackComponent
import com.pafoid.skate.engine.ecs.components.InputSource
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.events.AttackRequest
import com.pafoid.skate.engine.events.AttackResolved
import com.pafoid.skate.engine.events.HitEvent
import com.pafoid.skate.engine.gameplay.combat.AttackKind
import com.pafoid.skate.engine.gameplay.combat.Combat
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.ColliderShape
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import org.joml.Vector3f
import kotlin.math.cos
import kotlin.math.sin
import kotlin.reflect.KClass

/**
 * Resolves attacks (GPL-28, GPL-24 §4.3) with the scene queries of PHY-22 ([queries]; a fake in tests), never the
 * physics backend itself:
 * - [AttackRequest]s are queued as they are published and resolved on the next update: a ranged attack is a ray whose
 *   first hit is damaged when it can be (a wall stops it); a melee swing sweeps a sphere of the swing's radius and
 *   damages the first thing it touches; an area attack damages everything inside its sphere, falling off linearly to
 *   its edge ([Combat.falloff]). The attacker's own body is skipped, and nothing it carries is hurt.
 * - each target gets a [HitEvent] (`HealthSystem` applies it), then the request gets an [AttackResolved].
 * - every [AttackComponent] turns its action press (Local Input State only) or its [AttackComponent.interval] into a
 *   request, from its object's position and forward.
 *
 * Attacks run in Play only; a paused Play keeps them queued.
 */
class CombatSystem(
    private val events: EventSystem,
    private val queries: () -> ScenePhysicsQueries?,
) : System() {

    override val runsAfter: List<KClass<out System>> get() = listOf(InputSampleSystem::class)

    private val attackers = query(AttackComponent::class, Transform::class)
    private val pending = ArrayDeque<AttackRequest>()

    init {
        events.subscribe<AttackRequest> { pending.addLast(it) }
    }

    override fun update(dt: Float) {
        if (!scene.isRunning) {
            pending.clear()
            return
        }
        if (scene.isPaused) return
        attackers.forEach { go -> go.getComponent<AttackComponent>()?.let { attack(go, it, dt) } }
        val q = queries() ?: return
        repeat(pending.size) { resolve(q, pending.removeFirst()) }
    }

    private fun attack(go: GameObject, a: AttackComponent, dt: Float) {
        if (!a.enabled) return
        a.cooldownLeft = (a.cooldownLeft - dt).coerceAtLeast(0f)
        var fire = false
        if (a.actionId.isNotEmpty()) {
            val input = characterOf(go).getComponent<InputStateComponent>()
            if (input?.source == InputSource.LOCAL && input.action(a.actionId).pressed) fire = true
        }
        if (a.interval > 0f) {
            a.intervalLeft -= dt
            if (a.intervalLeft <= 0f) {
                a.intervalLeft += a.interval
                if (a.intervalLeft <= 0f) a.intervalLeft = a.interval
                fire = true
            }
        }
        if (!fire || a.cooldownLeft > 0f) return
        a.cooldownLeft = a.cooldown
        events.publish(requestOf(go, a) ?: return)
    }

    /**
     * [a] made by [go] now: from [AttackComponent.height] above its origin, along its forward (+Z); the attacker is
     * [go]'s character ([characterOf]). A RANGED ray tilts to the character's aim pitch ([PlayerController.aimPitch],
     * a first-person look, GPL-73); other attacks stay level.
     */
    fun requestOf(go: GameObject, a: AttackComponent): AttackRequest? {
        val world = go.getComponent<Transform>()?.worldMatrix ?: return null
        val origin = world.getTranslation(Vector3f()).add(0f, a.height, 0f)
        val forward = world.transformDirection(Vector3f(0f, 0f, 1f))
        forward.y = 0f
        if (forward.lengthSquared() < 1e-8f) forward.set(0f, 0f, 1f)
        forward.normalize()
        val character = characterOf(go)
        if (a.kind == AttackKind.RANGED) {
            character.getComponent<PlayerController>()?.aimPitch?.takeUnless { it.isNaN() }?.let { pitch -> tilt(forward, pitch) }
        }
        return AttackRequest(character, a.kind, origin, forward, a.damage, a.damageType, a.range, a.radius)
    }

    /** Tilts the level unit [direction] down by [pitchDegrees] (negative: up), in place. */
    internal fun tilt(direction: Vector3f, pitchDegrees: Float): Vector3f {
        val p = Math.toRadians(pitchDegrees.toDouble())
        val c = cos(p).toFloat()
        return direction.set(direction.x * c, -sin(p).toFloat(), direction.z * c)
    }

    /** Resolves [request] now against [q]; returns its targets (also published as [AttackResolved]). */
    fun resolve(q: ScenePhysicsQueries, request: AttackRequest): List<GameObject> {
        val direction = Vector3f(request.direction).let { if (it.lengthSquared() < 1e-8f) it.set(0f, 0f, 1f) else it.normalize() }
        val end = Vector3f(direction).mul(request.range).add(request.origin)
        val own = request.attacker?.let(::bodyOf)
        val targets = ArrayList<GameObject>()
        when (request.kind) {
            AttackKind.RANGED -> q.raycast(request.origin, end, request.layerMask, own)?.let { hit ->
                Combat.damageable(hit.gameObject, request.attacker)?.let { hitTarget(request, it, request.damage, hit.point, hit.normal, targets) }
            }
            AttackKind.MELEE -> q.shapeCast(sphere(request.radius), request.origin, end, request.layerMask, own)?.let { hit ->
                Combat.damageable(hit.gameObject, request.attacker)?.let { hitTarget(request, it, request.damage, hit.point, hit.normal, targets) }
            }
            AttackKind.AREA -> q.overlap(sphere(request.radius), request.origin, layerMask = request.layerMask, excludeBody = own)
                .mapNotNull { Combat.damageable(it, request.attacker) }.distinct().forEach { target ->
                    val at = target.getComponent<Transform>()?.worldMatrix?.getTranslation(Vector3f()) ?: Vector3f(request.origin)
                    val amount = Combat.falloff(request.damage, at.distance(request.origin), request.radius)
                    if (amount > 0f) {
                        val normal = Vector3f(at).sub(request.origin).let { if (it.lengthSquared() < 1e-8f) it.set(0f, 1f, 0f) else it.normalize() }
                        hitTarget(request, target, amount, at, normal, targets)
                    }
                }
        }
        events.publish(AttackResolved(request, targets))
        return targets
    }

    private fun hitTarget(request: AttackRequest, target: GameObject, amount: Float, point: Vector3f, normal: Vector3f, out: MutableList<GameObject>) {
        events.publish(HitEvent(request.attacker, target, amount, request.type, Vector3f(point), Vector3f(normal)))
        out += target
    }

    private fun sphere(radius: Float) = ColliderShape.Capsule(radius.coerceAtLeast(0.01f), 1e-3f, 1)

    /** [go], or the nearest object above it with an Input State or a physics body (the character it belongs to). */
    fun characterOf(go: GameObject): GameObject {
        var at: GameObject? = go
        while (at != null) {
            if (at.getComponent<InputStateComponent>() != null || bodyOf(at) != null) return at
            at = at.parent
        }
        return go
    }

    private fun bodyOf(go: GameObject): IPhysicsBody3D? = go.components.firstOrNull { it is IPhysicsBody3D } as? IPhysicsBody3D
}

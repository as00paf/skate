package com.pafoid.skate.engine.gameplay.combat

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.AiComponent
import com.pafoid.skate.engine.events.AttackRequest
import com.pafoid.skate.engine.gameplay.CharacterBodies
import com.pafoid.skate.engine.gameplay.ai.Factions
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.ColliderShape
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import org.joml.Quaternionf
import org.joml.Vector3f

/** An AI never hurts its own faction. */
internal fun AttackRequest.spares(target: GameObject): Boolean =
    attacker?.getComponent<AiComponent>() != null && Factions.allied(attacker, target)

/** What a [AttackKind.MELEE] [request] along [direction] (unit) lands on; [own] is the attacker's body. */
internal class MeleeSwing(
    private val physics: ScenePhysicsQueries,
    private val request: AttackRequest,
    private val direction: Vector3f,
    private val own: IPhysicsBody3D?,
) {
    class Landed(val target: GameObject, val point: Vector3f, val normal: Vector3f)

    private val radius = request.radius.coerceAtLeast(MIN_SIZE)
    private val end = Vector3f(request.origin).fma(request.range, direction)

    /** The first thing it meets, when that can be damaged. Allies do not stop it. */
    fun target(): Landed? {
        val sphere = ColliderShape.Capsule(radius, SPHERE_HEIGHT, 1)
        val hit = physics.shapeCast(sphere, request.origin, end, request.layerMask, own)
        val first = Combat.damageable(hit?.gameObject, request.attacker)
        return when {
            hit == null || first == null -> null
            request.spares(first) -> pastAllies()
            else -> Landed(first, hit.point, hit.normal)
        }
    }

    /** The nearest thing the whole swing touches that is no ally, unless a wall shelters it. */
    private fun pastAllies(): Landed? {
        val swept = ColliderShape.Capsule(radius, request.range.coerceAtLeast(MIN_SIZE), 2)
        val middle = Vector3f(request.origin).lerp(end, 0.5f)
        val turned = Quaternionf().rotationTo(Vector3f(0f, 0f, 1f), direction)
        val target = physics.overlap(swept, middle, turned, request.layerMask, own)
            .mapNotNull { Combat.damageable(it, request.attacker) }.distinct()
            .filterNot(request::spares)
            .sortedBy { CharacterBodies.positionOf(it).distanceSquared(request.origin) }
            .firstOrNull { Exposure.reaches(physics, request.origin, it, CharacterBodies.positionOf(it)) }
        return target?.let {
            val at = CharacterBodies.positionOf(it).setComponent(1, request.origin.y)
            Landed(it, at, Vector3f(direction).negate())
        }
    }

    private companion object {
        const val MIN_SIZE = 0.01f
        const val SPHERE_HEIGHT = 1e-3f
    }
}

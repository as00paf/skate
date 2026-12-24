package com.pafoid.skate.engine.gameplay.combat

import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.events.Exploded
import com.pafoid.skate.engine.events.HitEvent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.ALL_LAYERS
import com.pafoid.skate.engine.physics3d.ColliderShape
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import com.pafoid.skate.engine.physics3d.WorldPose
import com.pafoid.skate.engine.physics3d.destruction.DAMAGE_TYPE_EXPLOSION
import com.pafoid.skate.engine.physics3d.destruction.explosionFalloff
import com.pafoid.skate.engine.utils.WORLD_UP
import org.joml.Vector3f

/** [damage] and [impulse] are those at the centre; both fall off linearly to nothing at [radius]. */
data class Blast(
    val position: Vector3f,
    /** Metres. */
    val radius: Float,
    val damage: Float,
    /** Newton-seconds. */
    val impulse: Float = 0f,
    val type: String = DAMAGE_TYPE_EXPLOSION,
    /** Who set it off: takes [Blasts.OWN_DAMAGE_SCALE] of the damage, and an AI spares its own faction. */
    val attacker: GameObject? = null,
    /** The object that went off; it never shelters anything. */
    val origin: GameObject? = attacker,
    /** Of the surface it went off against, else up. */
    val normal: Vector3f = Vector3f(WORLD_UP),
    /** Surface id it went off against; blank in the air. */
    val surface: String = "",
    /** Pushed but not damaged: what a shell already hit. */
    val undamaged: GameObject? = null,
    val layerMask: Int = ALL_LAYERS,
    /** Shown in place of the built-in explosion; blank for that one. */
    val prefab: String = "",
    /** The weapon whose shell it is; blank for any other blast. */
    val weaponId: String = "",
) {
    internal val isValid: Boolean
        get() = radius.isFinite() && radius > 0f && listOf(damage, impulse).all { it.isFinite() && it >= 0f }
}

/** [damage] is 0 for a target that was only pushed. */
data class BlastHit(val target: GameObject, val damage: Float, val point: Vector3f)

/**
 * The one explosion every shell and explosive prop uses. It publishes [Exploded], then a [HitEvent] per damaged
 * target, so characters and props take it as any other hit, and pushes dynamic bodies and characters. Walls shelter
 * what is behind them; bodies that move and things that can be damaged do not.
 */
class Blasts(private val events: EventSystem, private val queries: () -> ScenePhysicsQueries?) {

    private class Reached(val body: IPhysicsBody3D?, val at: Vector3f, val share: Float)

    /** What it damaged or pushed, nearest first. */
    fun explode(blast: Blast): List<BlastHit> {
        val physics = queries()
        if (physics == null || !blast.isValid) return emptyList()
        events.publish(
            Exploded(
                blast.origin ?: blast.attacker, blast.attacker, Vector3f(blast.position), Vector3f(blast.normal),
                blast.surface, blast.radius, blast.prefab, blast.weaponId,
            ),
        )
        val sphere = ColliderShape.Capsule(blast.radius, 0f, SPHERE_AXIS)
        val hits = LinkedHashMap<GameObject, BlastHit>()
        for (go in physics.overlap(sphere, blast.position, layerMask = blast.layerMask)) {
            val isSpentProp = go === blast.origin && go !== blast.attacker
            val reached = (if (isSpentProp) null else reach(physics, blast, go)) ?: continue
            val target = Combat.damageable(go, null) ?: go
            val pushed = push(blast, reached)
            val amount = if (target in hits) 0f else damageTo(blast, target) * reached.share
            if (amount > 0f) {
                val away = awayFrom(blast.position, reached.at)
                events.publish(HitEvent(blast.attacker, target, amount, blast.type, Vector3f(reached.at), away))
            }
            if (pushed || amount > 0f) hits.putIfAbsent(target, BlastHit(target, amount, reached.at))
        }
        return hits.values.toList()
    }

    private fun reach(physics: ScenePhysicsQueries, blast: Blast, go: GameObject): Reached? {
        val body = Exposure.bodyOf(go)
        val at = originOf(go, body)
        val share = explosionFalloff(at.distance(blast.position), blast.radius)
        if (share <= 0f) return null
        val from = Vector3f(blast.normal).mul(SURFACE_GAP).add(blast.position)
        return if (Exposure.reaches(physics, from, go, at, blast.origin)) Reached(body, at, share) else null
    }

    private fun damageTo(blast: Blast, target: GameObject): Float =
        if (target === blast.undamaged) 0f else Exposure.damageTo(target, blast.attacker, blast.damage)

    private fun push(blast: Blast, reached: Reached): Boolean {
        val body = reached.body
        if (blast.impulse <= 0f || body == null || !isPushable(body)) return false
        val centre = Vector3f(reached.at)
        if (body is CharacterBody3D) centre.y += body.standingHeight / 2f
        body.applyImpulse(awayFrom(blast.position, centre).mul(blast.impulse * reached.share))
        return true
    }

    private fun isPushable(body: IPhysicsBody3D): Boolean = when (body) {
        is RigidBody3D -> body.rawBody != null && Exposure.isLoose(body) && body.mass > 0f && !body.isTrigger
        is CharacterBody3D -> body.rawCharacter != null
        else -> false
    }

    companion object {
        const val OWN_DAMAGE_SCALE = 0.5f

        /** A capsule with no straight part is a sphere (every backend accepts it); its axis does not matter. */
        private const val SPHERE_AXIS = 1
        private const val MIN_DISTANCE_SQ = 1e-6f

        /** Metres off the surface it went off against, so rays do not start inside it. */
        private const val SURFACE_GAP = 0.05f

        private fun awayFrom(centre: Vector3f, at: Vector3f): Vector3f {
            val away = Vector3f(at).sub(centre)
            return if (away.lengthSquared() < MIN_DISTANCE_SQ) away.set(WORLD_UP) else away.normalize()
        }

        /** Where a blast measures [go] from: its body's current position, else its Transform's world position. */
        fun originOf(go: GameObject, body: IPhysicsBody3D? = go.getComponent<RigidBody3D>()): Vector3f {
            val handle = (body as? RigidBody3D)?.rawBody
            return when {
                handle != null -> handle.getLocation(Vector3f())
                body is CharacterBody3D -> body.getWorldPosition()
                else -> Vector3f(WorldPose.of(go).position)
            }
        }
    }
}

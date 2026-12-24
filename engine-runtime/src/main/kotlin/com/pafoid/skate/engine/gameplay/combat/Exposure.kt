package com.pafoid.skate.engine.gameplay.combat

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.AiComponent
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.Collider3D
import com.pafoid.skate.engine.ecs.components.HealthComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.gameplay.ai.Factions
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import com.pafoid.skate.engine.physics3d.WorldPose
import org.joml.Vector3f

/**
 * What a blast, a fire or a flash reaches. Walls shelter what is behind them; bodies that move and things that can be
 * damaged do not.
 */
internal object Exposure {
    private const val MIN_DISTANCE_SQ = 1e-6f
    private const val PROP_LIFT = 0.3f

    /** Shares of a character's height. */
    private val CHARACTER_HEIGHTS = listOf(0.5f, 0.9f, 0.2f)

    /** The body whose position an effect measures [go] from. */
    fun bodyOf(go: GameObject): IPhysicsBody3D? = go.getComponent<RigidBody3D>() ?: go.getComponent<CharacterBody3D>()

    /** Whether nothing shelters [go], which stands at [at], from [from]. [origin] never shelters anything. */
    fun reaches(
        physics: ScenePhysicsQueries,
        from: Vector3f,
        go: GameObject,
        at: Vector3f,
        origin: GameObject? = null,
    ): Boolean = aimPoints(go, at).any { isOpen(physics, from, it, origin) }

    fun isOpen(physics: ScenePhysicsQueries, from: Vector3f, to: Vector3f, origin: GameObject? = null): Boolean =
        from.distanceSquared(to) < MIN_DISTANCE_SQ ||
            physics.raycastAll(from, to).none { shelters(it.gameObject, origin) }

    /** What [amount] of damage by [attacker] comes to on [target]: half on oneself, none on an AI's own faction. */
    fun damageTo(target: GameObject, attacker: GameObject?, amount: Float): Float = when {
        Combat.damageable(target, null) !== target -> 0f
        target.getComponent<HealthComponent>()?.dead == true -> 0f
        target === attacker -> amount * Blasts.OWN_DAMAGE_SCALE
        attacker?.getComponent<AiComponent>() != null && Factions.allied(attacker, target) -> 0f
        else -> amount
    }

    fun isLoose(body: RigidBody3D?) = body?.bodyType == BodyType.Dynamic

    /** Several, so ground bumps and low kerbs do not hide a target. */
    private fun aimPoints(go: GameObject, at: Vector3f): List<Vector3f> {
        val body = bodyOf(go)
        if (body is CharacterBody3D) {
            return CHARACTER_HEIGHTS.map { Vector3f(at).add(0f, it * body.standingHeight, 0f) }
        }
        val offset = Vector3f((go.components.firstOrNull { it is Collider3D } as? Collider3D)?.offset ?: Vector3f())
        WorldPose.of(go).rotation.transform(offset)
        return listOf(offset.add(at), Vector3f(at).add(0f, PROP_LIFT, 0f))
    }

    private fun shelters(go: GameObject?, origin: GameObject?): Boolean = when {
        go == null -> true
        go === origin || go.isDead || isLoose(go.getComponent<RigidBody3D>()) -> false
        else -> !Combat.isCharacter(go) && Combat.damageable(go, null) == null
    }
}

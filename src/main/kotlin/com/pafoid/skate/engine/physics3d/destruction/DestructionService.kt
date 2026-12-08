package com.pafoid.skate.engine.physics3d.destruction

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.physics3d.ALL_LAYERS
import org.joml.Vector3f

/**
 * Damage and breaks for props with a `DestructibleComponent`, for scripts, weapons and gameplay. The
 * scene's `DestructionSystem` implements it.
 */
interface DestructionService {
    /**
     * Deals [amount] damage of [type] to [target] at the world [point]. Returns false when [target] is not a live,
     * unbroken destructible or [amount] is not positive. A prop brought to 0 integrity breaks within a few fixed steps
     * (at most 4 breaks run per fixed step, the rest wait).
     */
    fun damage(target: GameObject, amount: Float, point: Vector3f, type: String = DAMAGE_TYPE_SCRIPT): Boolean

    /**
     * Breaks [target] at the world [point] whatever its integrity; false when it is not a live, unbroken destructible.
     * [impulse] is what its `Fractured` reports (a client replaying a server's break passes the server's). [seed], when
     * given, is the runtime cut to use instead of a new one: the server's `Fractured.seed`, so a runtime fracture gives
     * the same pieces on every machine (PHY-55). Pre-fractured, SWAP and REMOVE props ignore it.
     */
    fun breakNow(target: GameObject, point: Vector3f, impulse: Float = 0f, seed: Long? = null): Boolean

    /**
     * Shows [target] as already broken (PHY-29 §9, PHY-55): its remains without debris, `Fractured` events or effects,
     * for loads and players joining late. A pre-fractured SHATTER prop with anchored pieces keeps an invisible marker
     * beside its remains; a runtime one gets its base cut again from [seed] and [localPoint] (prop-local, the server's
     * `fractureSeed` and `fracturePoint`; the component's own values when null); SWAP puts its broken prefab in
     * place; anything else is removed. False when [target] is not a live, unbroken destructible.
     */
    fun showBroken(target: GameObject, seed: Long? = null, localPoint: Vector3f? = null): Boolean

    /**
     * An explosion at the world [position] (PHY-29 §5.1, slice 29d): every body within [radius] (a sphere overlap on
     * [layerMask]; triggers are not hit) takes its share of [damage] if it is a destructible, and dynamic bodies and
     * characters are pushed away from the centre with up to [impulse] N·s. Both fall off linearly from full at the
     * centre to nothing at [radius], measured to each object's origin ([explosionFalloff]). Returns the objects
     * affected, nearest first; empty when there is no physics world or the arguments are not positive.
     */
    fun explode(
        position: Vector3f,
        radius: Float,
        damage: Float,
        impulse: Float,
        type: String = DAMAGE_TYPE_EXPLOSION,
        layerMask: Int = ALL_LAYERS,
    ): List<GameObject>
}

/** Share (1 at the centre, 0 at and beyond [radius]) an explosion deals at [distance] from its centre. */
fun explosionFalloff(distance: Float, radius: Float): Float =
    if (radius <= 0f || !distance.isFinite()) 0f else (1f - distance / radius).coerceIn(0f, 1f)

const val DAMAGE_TYPE_IMPACT = "impact"
const val DAMAGE_TYPE_SCRIPT = "script"
const val DAMAGE_TYPE_EXPLOSION = "explosion"

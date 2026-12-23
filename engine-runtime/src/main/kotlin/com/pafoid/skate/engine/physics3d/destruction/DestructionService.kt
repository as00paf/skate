package com.pafoid.skate.engine.physics3d.destruction

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.physics3d.ALL_LAYERS
import org.joml.Vector3f

/** Implemented by the scene's `DestructionSystem`. */
interface DestructionService {
    /**
     * False when [target] is not a live, unbroken destructible or [amount] is not positive. At most 4 breaks run per
     * fixed step.
     */
    fun damage(target: GameObject, amount: Float, point: Vector3f, type: String = DAMAGE_TYPE_SCRIPT): Boolean

    /**
     * [seed], when given, replays a server's runtime cut, so every machine gets the same pieces. False when [target] is
     * not a live, unbroken destructible.
     */
    fun breakNow(target: GameObject, point: Vector3f, impulse: Float = 0f, seed: Long? = null): Boolean

    /**
     * Remains without debris, events or effects, for loads and late joiners; a runtime cut is replayed from [seed] and
     * [localPoint].
     */
    fun showBroken(target: GameObject, seed: Long? = null, localPoint: Vector3f? = null): Boolean

    /**
     * Hurts characters, breaks props and pushes bodies that no wall shelters. [damage] and [impulse] fall off linearly
     * to nothing at [radius], measured to each object's origin. Returns the objects affected, nearest first.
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

package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.ecs.GameObject
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.joml.Vector3f
import kotlin.math.sqrt
import kotlin.jvm.Transient as JvmTransient

/**
 * A sphere round its object that hurts what is inside ([damagePerSecond], walls shelter) or hides it from AIs
 * ([blocksSight]): what a molotov or a smoke grenade leaves, or a hazard placed in the scene. After [seconds] it ends
 * and its object is removed.
 */
@Serializable
class AreaEffectComponent(
    @Range(min = 0.0, max = 100.0) var radius: Float = 3f,
    /** 0 = for good. */
    @Range(min = 0.0, max = 3600.0) var seconds: Float = 0f,
    /** Seconds to reach the full [radius]. */
    @Range(min = 0.0, max = 60.0) var growSeconds: Float = 0f,
    @Range(min = 0.0, max = 10000.0) var damagePerSecond: Float = 0f,
    var damageType: String = "fire",
    var blocksSight: Boolean = false,
) : Component() {
    /** Who made it: takes half its damage. Null for a hazard of the scene. */
    @Transient
    @JvmTransient
    var owner: GameObject? = null

    @Transient
    @JvmTransient
    var age = 0f

    /** Up to this [age] its damage has been dealt. */
    @Transient
    @JvmTransient
    internal var dealtUntil = 0f

    val over: Boolean get() = seconds > 0f && age >= seconds

    /** Metres now. */
    val reach: Float
        get() = when {
            over -> 0f
            growSeconds > 0f -> radius * (age / growSeconds).coerceIn(0f, 1f)
            else -> radius
        }

    /** Whether the straight line between two points goes through enough of it, centred on [centre], to hide one. */
    fun hides(centre: Vector3f, from: Vector3f, to: Vector3f): Boolean =
        blocksSight && enabled && reach > 0f && depth(centre, from, to) >= minOf(HIDING_DEPTH, reach)

    /** Metres of the segment inside the sphere. */
    private fun depth(centre: Vector3f, from: Vector3f, to: Vector3f): Float {
        val direction = Vector3f(to).sub(from)
        val length = direction.length()
        if (length <= 0f) return 0f
        direction.div(length)
        val along = Vector3f(centre).sub(from).dot(direction)
        val offSq = Vector3f(from).fma(along, direction).distanceSquared(centre)
        val half = sqrt((reach * reach - offSq).coerceAtLeast(0f))
        return (minOf(along + half, length) - maxOf(along - half, 0f)).coerceAtLeast(0f)
    }

    override fun reset() {
        age = 0f
        dealtUntil = 0f
        owner = null
    }
}

/** Metres of smoke that hide what is behind; two people closer than that inside a cloud see each other. */
private const val HIDING_DEPTH = 1.2f

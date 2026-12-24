package com.pafoid.skate.engine.ecs.components

import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlin.jvm.Transient as JvmTransient

/** A living object keeps some health, whatever its stat. */
private const val MIN_MAX_FACTOR = 0.01f

/**
 * [max] is multiplied by the `maxHealth` stat while the scene runs, and [current] with it. [resistances] are per damage
 * type (`physical`, `fire`, …), 0..0.9 after equipment.
 */
@Serializable
class HealthComponent(
    @Range(min = 0.0, max = 1_000_000.0) var max: Float = 100f,
    @Range(min = 0.0, max = 1_000_000.0) var current: Float = max,
    var dead: Boolean = false,
    val resistances: MutableMap<String, Float> = linkedMapOf(),
) : Component() {

    @Transient
    @JvmTransient
    private var unscaledMax = max

    @Transient
    @JvmTransient
    private var scaledMax = max

    @Transient
    @JvmTransient
    private var maxFactor = 1f

    /** A [max] set by someone else since the last call is taken as already multiplied. */
    internal fun scaleMax(factor: Float) {
        val wanted = factor.coerceAtLeast(MIN_MAX_FACTOR)
        if (wanted == maxFactor) return
        if (max != scaledMax) unscaledMax = max / maxFactor
        val full = current == max
        max = unscaledMax * wanted
        current = if (full) max else current * (wanted / maxFactor)
        scaledMax = max
        maxFactor = wanted
    }
}

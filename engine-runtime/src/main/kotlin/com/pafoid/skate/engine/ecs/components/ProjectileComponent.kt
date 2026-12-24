package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.ecs.GameObject
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.joml.Vector3f
import kotlin.jvm.Transient as JvmTransient

/**
 * A shot the weapon system spawned. [ProjectileSystem] flies it, sweeping from its last position to the next each step
 * so a fast one cannot pass through a wall. It is gone at its first hit or after [lifetime] seconds.
 */
@Suppress("LongParameterList") // Every field is a serialized inspector property.
@Serializable
class ProjectileComponent(
    @Range(min = 0.0, max = 10000.0) var damage: Float = 10f,
    var damageType: String = "physical",
    @Range(min = 0.0, max = 1000.0) var speed: Float = 40f,
    @Range(min = 0.0, max = 10.0) var gravityScale: Float = 0f,
    @Range(min = 0.0, max = 60.0) var lifetime: Float = 5f,
    @Range(min = 0.0, max = 100.0) var splashRadius: Float = 0f,
    @Range(min = 0.0, max = 10000.0) var splashDamage: Float = 0f,
    @Range(min = 0.0, max = 100000.0) var splashImpulse: Float = 0f,
) : Component() {
    @Transient
    @JvmTransient
    var owner: GameObject? = null

    @Transient
    @JvmTransient
    var weaponId: String = ""

    @Transient
    @JvmTransient
    val position = Vector3f()

    @Transient
    @JvmTransient
    val velocity = Vector3f()

    @Transient
    @JvmTransient
    var age = 0f
}

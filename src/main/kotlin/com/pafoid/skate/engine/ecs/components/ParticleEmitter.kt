package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.render.particles.ParticleRuntime
import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.joml.Vector3f
import org.joml.Vector4f

/** In the emitter's local space; +Y is up. */
@Serializable
enum class EmissionShape {
    POINT,

    SPHERE,

    BOX,

    CONE,
}

/**
 * Particles live in world space, so they stay behind when the emitter moves. Simulated only while the scene runs. Size
 * and colour lerp from start to end over each life.
 */
@Serializable
class ParticleEmitter(
    var playOnStart: Boolean = true,
    var looping: Boolean = true,
    var duration: Float = 5f,
    var maxParticles: Int = 256,
    var emissionRate: Float = 20f,
    var burstCount: Int = 0,
    var shape: EmissionShape = EmissionShape.CONE,
    var shapeRadius: Float = 0.2f,
    var coneAngle: Float = 20f,
    @Contextual val boxSize: Vector3f = Vector3f(1f, 1f, 1f),
    var lifetimeMin: Float = 1f,
    var lifetimeMax: Float = 2f,
    var speedMin: Float = 1f,
    var speedMax: Float = 2f,
    /** 1 = constant speed, 0 = slows to a stop. */
    var endSpeedScale: Float = 1f,
    /** World space. */
    @Contextual val gravity: Vector3f = Vector3f(0f, 0f, 0f),
    var startSize: Float = 0.3f,
    var endSize: Float = 0.1f,
    @Contextual val startColor: Vector4f = Vector4f(1f, 1f, 1f, 1f),
    @Contextual val endColor: Vector4f = Vector4f(1f, 1f, 1f, 0f),
    /** Empty draws a soft round dot. */
    var texturePath: String = "",
    var atlasColumns: Int = 1,
    var atlasRows: Int = 1,
    var animateFrames: Boolean = true,
    /** Otherwise alpha blending. */
    var additive: Boolean = false,
    /** 0 picks a random one each start. */
    var seed: Int = 0,
) : Component() {

    @Transient
    val runtime: ParticleRuntime = ParticleRuntime()

    fun play() = runtime.restart(this)

    /** Live particles finish their lives. */
    fun stop() {
        runtime.playing = false
    }

    fun clear() = runtime.reset()

    override fun reset() = runtime.reset()

    override fun destroy() = runtime.reset()
}

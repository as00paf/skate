package com.pafoid.skate.engine.gameplay.weapons

import com.pafoid.skate.engine.ecs.components.EmissionShape
import com.pafoid.skate.engine.ecs.components.ParticleEmitter
import org.joml.Vector3f
import org.joml.Vector4f

/** The built-in particles of an [AreaDefinition] without a prefab. */
internal object AreaLooks {
    fun of(area: AreaDefinition): ParticleEmitter = if (area.blocksSight) smoke(area.radius) else fire(area.radius)

    private fun smoke(radius: Float) = ParticleEmitter(
        maxParticles = 160, emissionRate = 36f, burstCount = 24,
        shape = EmissionShape.SPHERE, shapeRadius = radius * 0.6f,
        lifetimeMin = 3f, lifetimeMax = 4f, speedMin = 0.05f, speedMax = 0.3f,
        startSize = radius * 0.5f, endSize = radius,
        startColor = Vector4f(0.72f, 0.73f, 0.75f, 0.85f), endColor = Vector4f(0.62f, 0.63f, 0.65f, 0f),
        lit = true,
    )

    private fun fire(radius: Float) = ParticleEmitter(
        maxParticles = 200, emissionRate = 45f * radius, burstCount = 20,
        shape = EmissionShape.BOX, boxSize = Vector3f(radius * 1.6f, 0.1f, radius * 1.6f),
        lifetimeMin = 0.4f, lifetimeMax = 0.9f, speedMin = 0.8f, speedMax = 2.2f,
        startSize = 0.7f, endSize = 0.15f,
        startColor = Vector4f(1f, 0.55f, 0.12f, 0.8f), endColor = Vector4f(0.8f, 0.1f, 0.02f, 0f),
        additive = true,
    )
}

package com.pafoid.skate.templates

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.SceneSun
import com.pafoid.skate.engine.ecs.components.DirectionalLightComponent
import com.pafoid.skate.engine.ecs.components.EmissionShape
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.OceanComponent
import com.pafoid.skate.engine.ecs.components.ParticleEmitter
import com.pafoid.skate.engine.ecs.components.ShoreMask
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.config.FogMode
import com.pafoid.skate.engine.environment.GerstnerWave
import org.joml.Vector3f
import org.joml.Vector4f

internal object MarbleRunEffects {
    const val SEA_MATERIAL = "Assets/Materials/lagoon.skmat"

    fun goalSparks() = ParticleEmitter(
        maxParticles = 96, emissionRate = 22f, shape = EmissionShape.BOX, boxSize = Vector3f(2f, 0.1f, 2f),
        additive = true, softness = 0f,
        lifetimeMin = 1.4f, lifetimeMax = 2.4f, speedMin = 0.5f, speedMax = 1.1f, gravity = Vector3f(0f, 0.15f, 0f),
        startSize = 0.11f, endSize = 0.02f, startColor = Vector4f(1f, 0.75f, 0.25f, 0.9f),
        endColor = Vector4f(1f, 0.45f, 0.05f, 0f),
    )

    fun bursts(): List<GameObject> = listOf(
        "GemBurst" to ParticleEmitter(
            maxParticles = 96, shape = EmissionShape.SPHERE, shapeRadius = 0.15f, additive = true, softness = 0f,
            lifetimeMin = 0.35f, lifetimeMax = 0.8f, speedMin = 1.5f, speedMax = 3.6f, endSpeedScale = 0.2f,
            gravity = Vector3f(0f, -2f, 0f),
            startSize = 0.16f, endSize = 0.02f, startColor = Vector4f(0.1f, 0.75f, 1f, 1f),
            endColor = Vector4f(0.05f, 0.5f, 1f, 0f),
        ),
        "GoalBurst" to ParticleEmitter(
            maxParticles = 256, coneAngle = 32f, shapeRadius = 1f, additive = true, softness = 0f,
            lifetimeMin = 0.9f, lifetimeMax = 1.9f, speedMin = 3.5f, speedMax = 7f, gravity = Vector3f(0f, -5f, 0f),
            startSize = 0.17f, endSize = 0.05f, startColor = Vector4f(1f, 0.8f, 0.3f, 1f),
            endColor = Vector4f(1f, 0.4f, 0.05f, 0f),
        ),
        "Dust" to ParticleEmitter(
            maxParticles = 128, shape = EmissionShape.SPHERE, shapeRadius = 0.22f, lit = true,
            lifetimeMin = 0.35f, lifetimeMax = 0.8f, speedMin = 0.3f, speedMax = 1.1f, endSpeedScale = 0.1f,
            gravity = Vector3f(0f, 0.3f, 0f),
            startSize = 0.18f, endSize = 0.5f, startColor = Vector4f(0.93f, 0.86f, 0.72f, 0.7f),
            endColor = Vector4f(0.93f, 0.86f, 0.72f, 0f),
        ),
    ).map { (name, emitter) ->
        emitter.playOnStart = false
        emitter.looping = false
        emitter.emissionRate = 0f
        GameObject(name).addComponent(Transform()).addComponent(emitter)
    }

    fun environment() = EnvironmentComponent(
        skyTexture = Texture(filePath = EngineDefaults.Textures.SKY_HDRI),
        fogColor = Vector3f(0.66f, 0.8f, 0.88f), fogMode = FogMode.EXP2, fogDensity = 0.0022f,
        ambientColor = Vector3f(1f, 0.93f, 0.82f), ambientIntensity = 0.2f, windSpeed = 2f,
    )

    fun sun(): GameObject = SceneSun.create(DirectionalLightComponent(
        direction = Vector3f(-0.5f, -0.8f, -0.62f), color = Vector3f(1f, 0.86f, 0.64f), intensity = 1.7f,
        shadowDistance = 70f,
    ))

    fun sea(): GameObject = GameObject("Sea").addComponent(Transform()).addComponent(OceanComponent(
        seaLevel = MarbleRunPier.SEA, material = SEA_MATERIAL, windDrivenWaves = false, shoreMask = ShoreMask.NONE,
        waves = mutableListOf(
            GerstnerWave(directionDeg = 20f, wavelength = 23f, amplitude = 0.07f, steepness = 0.3f),
            GerstnerWave(directionDeg = 97f, wavelength = 13.7f, amplitude = 0.05f, steepness = 0.3f),
            GerstnerWave(directionDeg = -48f, wavelength = 7.3f, amplitude = 0.03f, steepness = 0.3f),
        ),
    ))
}

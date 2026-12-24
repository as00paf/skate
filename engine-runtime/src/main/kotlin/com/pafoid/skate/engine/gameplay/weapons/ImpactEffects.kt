package com.pafoid.skate.engine.gameplay.weapons

import com.pafoid.skate.engine.render.marks.HoleTexture
import com.pafoid.skate.engine.render.particles.DustPreset
import org.joml.Vector4f

/** What a bullet does to a surface. No [hole] in what cannot keep one, such as water or sand. */
data class ImpactEffect(
    val particles: DustPreset,
    val hole: HoleTexture?,
    /** Degrees from the surface's normal the particles fly at most. */
    val spread: Float,
)

/** Bullet impacts by surface id. A surface in neither map gives [DEFAULT]. */
object ImpactEffects {
    val WOOD = ImpactEffect(
        DustPreset(
            count = 14, speedMin = 1.2f, speedMax = 3.5f, lifetimeMin = 0.35f, lifetimeMax = 0.8f,
            startSize = 0.035f, endSize = 0.02f, gravity = 9f, endSpeedScale = 0.7f, softness = 0f,
            startColor = Vector4f(0.66f, 0.47f, 0.27f, 1f), endColor = Vector4f(0.55f, 0.4f, 0.25f, 0f),
        ),
        HoleTexture.WOOD, spread = 40f,
    )
    val METAL = ImpactEffect(
        DustPreset(
            count = 16, speedMin = 3f, speedMax = 8f, lifetimeMin = 0.12f, lifetimeMax = 0.35f,
            startSize = 0.025f, endSize = 0.008f, gravity = 9.8f, endSpeedScale = 1f, additive = true, softness = 0f,
            startColor = Vector4f(1f, 0.8f, 0.4f, 1f), endColor = Vector4f(1f, 0.35f, 0.05f, 0f),
        ),
        HoleTexture.METAL, spread = 60f,
    )
    val CONCRETE = ImpactEffect(
        DustPreset(
            count = 12, speedMin = 0.5f, speedMax = 1.8f, lifetimeMin = 0.4f, lifetimeMax = 0.9f,
            startSize = 0.06f, endSize = 0.22f, gravity = 0.8f,
            startColor = Vector4f(0.7f, 0.69f, 0.66f, 0.6f), endColor = Vector4f(0.74f, 0.73f, 0.7f, 0f),
        ),
        HoleTexture.CONCRETE, spread = 30f,
    )
    val BRICK = ImpactEffect(
        CONCRETE.particles.copy(
            startColor = Vector4f(0.66f, 0.36f, 0.27f, 0.6f), endColor = Vector4f(0.7f, 0.46f, 0.37f, 0f),
        ),
        HoleTexture.DEFAULT, spread = 30f,
    )
    val DEFAULT = ImpactEffect(CONCRETE.particles, HoleTexture.DEFAULT, spread = 30f)
    val DIRT = ImpactEffect(
        DustPreset(
            count = 14, speedMin = 0.8f, speedMax = 2.6f, lifetimeMin = 0.4f, lifetimeMax = 0.9f,
            startSize = 0.05f, endSize = 0.16f, gravity = 5f,
            startColor = Vector4f(0.45f, 0.34f, 0.22f, 0.85f), endColor = Vector4f(0.48f, 0.38f, 0.27f, 0f),
        ),
        hole = null, spread = 30f,
    )
    val SAND = ImpactEffect(
        DIRT.particles.copy(
            startColor = Vector4f(0.86f, 0.78f, 0.56f, 0.8f), endColor = Vector4f(0.88f, 0.82f, 0.64f, 0f),
        ),
        hole = null, spread = 30f,
    )
    val SNOW = ImpactEffect(
        DIRT.particles.copy(
            startColor = Vector4f(0.95f, 0.97f, 1f, 0.9f), endColor = Vector4f(0.95f, 0.97f, 1f, 0f),
        ),
        hole = null, spread = 30f,
    )
    val WATER = ImpactEffect(
        DustPreset(
            count = 18, speedMin = 1.5f, speedMax = 4f, lifetimeMin = 0.3f, lifetimeMax = 0.7f,
            startSize = 0.04f, endSize = 0.02f, gravity = 9.8f, endSpeedScale = 1f, softness = 0f,
            startColor = Vector4f(0.78f, 0.88f, 0.96f, 0.75f), endColor = Vector4f(0.85f, 0.92f, 1f, 0f),
        ),
        hole = null, spread = 20f,
    )

    val effects: MutableMap<String, ImpactEffect> = linkedMapOf(
        "wood" to WOOD, "metal" to METAL, "concrete" to CONCRETE, "brick" to BRICK, "dirt" to DIRT, "sand" to SAND,
        "snow" to SNOW, "water" to WATER,
    )

    val aliases: MutableMap<String, String> = linkedMapOf(
        "plywood" to "wood", "coping" to "metal", "park_concrete" to "concrete", "grass" to "dirt", "gravel" to "dirt",
        "mud" to "dirt",
    )

    fun of(surface: String): ImpactEffect {
        val key = surface.lowercase()
        return effects[key] ?: aliases[key]?.let(effects::get) ?: DEFAULT
    }
}

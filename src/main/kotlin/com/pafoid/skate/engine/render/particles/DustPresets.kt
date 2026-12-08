package com.pafoid.skate.engine.render.particles

import com.pafoid.skate.engine.ecs.components.EmissionShape
import com.pafoid.skate.engine.ecs.components.ParticleEmitter
import org.joml.Vector3f
import org.joml.Vector4f

/**
 * One break burst (PHY-29 §8, REN-73): how many particles, how they fly and what colour they are, for a
 * `DestructibleComponent.surface`.
 */
data class DustPreset(
    val count: Int,
    val speedMin: Float,
    val speedMax: Float,
    val lifetimeMin: Float,
    val lifetimeMax: Float,
    val startSize: Float,
    val endSize: Float,
    val gravity: Float,
    val startColor: Vector4f,
    val endColor: Vector4f,
    val additive: Boolean = false,
    /** Speed left at the end of a particle's life: low for dust that hangs, 1 for shards that keep flying. */
    val endSpeedScale: Float = 0.3f,
    /**
     * How much a ground colour replaces the preset's own colour (REN-64): 0 keeps it (sparks, glass), 1 takes the
     * ground's colour (sand dust that matches the beach). Alpha is never tinted.
     */
    val tint: Float = 0f,
) {
    /**
     * Sets [emitter] to one burst of this preset, [scale] times the count (clamped), with [seed]. A [ground] colour
     * (rgb 0..1, e.g. the terrain's macro colour at the contact point) is mixed in by [tint].
     */
    fun applyTo(emitter: ParticleEmitter, scale: Float, seed: Int, ground: Vector3f? = null) {
        val n = (count * scale).toInt().coerceIn(1, MAX_PARTICLES)
        emitter.playOnStart = false
        emitter.looping = false
        emitter.duration = 0.05f
        emitter.emissionRate = 0f
        emitter.burstCount = n
        emitter.maxParticles = n
        emitter.shape = EmissionShape.SPHERE
        emitter.shapeRadius = 0.15f
        emitter.lifetimeMin = lifetimeMin; emitter.lifetimeMax = lifetimeMax
        emitter.speedMin = speedMin; emitter.speedMax = speedMax
        emitter.endSpeedScale = endSpeedScale
        emitter.gravity.set(0f, -gravity, 0f)
        emitter.startSize = startSize; emitter.endSize = endSize
        emitter.startColor.set(startColor); emitter.endColor.set(endColor)
        if (ground != null && tint > 0f) {
            val k = tint.coerceIn(0f, 1f)
            mixRgb(emitter.startColor, ground, k)
            mixRgb(emitter.endColor, ground, k)
        }
        emitter.additive = additive
        emitter.texturePath = ""
        emitter.seed = seed
    }

    companion object {
        const val MAX_PARTICLES = 160

        private fun mixRgb(c: Vector4f, ground: Vector3f, k: Float) {
            c.x += (ground.x - c.x) * k; c.y += (ground.y - c.y) * k; c.z += (ground.z - c.z) * k
        }
    }
}

/**
 * Break bursts by surface (PHY-29 §8, REN-73). Keys are `DestructibleComponent.surface` values, which are free strings
 * like the built-in surface ids; aliases map the surface types that break the same way (concrete, brick and rock
 * raise stone dust). Games can add or replace entries in [presets] and [aliases]; unknown surfaces use [DEFAULT].
 */
object DustPresets {
    val WOOD = DustPreset(
        count = 40, speedMin = 1.5f, speedMax = 4f, lifetimeMin = 0.6f, lifetimeMax = 1.4f, startSize = 0.09f, endSize = 0.04f,
        gravity = 9f, startColor = Vector4f(0.62f, 0.45f, 0.27f, 1f), endColor = Vector4f(0.55f, 0.42f, 0.3f, 0f), endSpeedScale = 0.8f,
    )
    val STONE = DustPreset(
        count = 60, speedMin = 0.6f, speedMax = 2.2f, lifetimeMin = 1.2f, lifetimeMax = 2.4f, startSize = 0.25f, endSize = 0.7f,
        gravity = 0.6f, startColor = Vector4f(0.72f, 0.7f, 0.66f, 0.8f), endColor = Vector4f(0.75f, 0.73f, 0.7f, 0f),
    )
    val GLASS = DustPreset(
        count = 50, speedMin = 2f, speedMax = 5f, lifetimeMin = 0.4f, lifetimeMax = 0.9f, startSize = 0.05f, endSize = 0.02f,
        gravity = 9.8f, startColor = Vector4f(0.85f, 0.95f, 1f, 0.9f), endColor = Vector4f(0.8f, 0.9f, 1f, 0f), additive = true,
        endSpeedScale = 1f,
    )
    val METAL = DustPreset(
        count = 30, speedMin = 3f, speedMax = 7f, lifetimeMin = 0.25f, lifetimeMax = 0.6f, startSize = 0.04f, endSize = 0.01f,
        gravity = 9.8f, startColor = Vector4f(1f, 0.75f, 0.3f, 1f), endColor = Vector4f(1f, 0.35f, 0.05f, 0f), additive = true,
        endSpeedScale = 1f,
    )
    val DIRT = DustPreset(
        count = 50, speedMin = 0.8f, speedMax = 2.5f, lifetimeMin = 1f, lifetimeMax = 2f, startSize = 0.2f, endSize = 0.55f,
        gravity = 1.5f, startColor = Vector4f(0.5f, 0.38f, 0.24f, 0.85f), endColor = Vector4f(0.5f, 0.4f, 0.3f, 0f),
    )
    val DEFAULT = STONE.copy(count = 40)

    val presets: MutableMap<String, DustPreset> = linkedMapOf(
        "wood" to WOOD, "stone" to STONE, "glass" to GLASS, "metal" to METAL, "dirt" to DIRT,
    )

    val aliases: MutableMap<String, String> = linkedMapOf(
        "plywood" to "wood", "concrete" to "stone", "park_concrete" to "stone", "asphalt" to "stone", "brick" to "stone",
        "rock" to "stone", "tile" to "stone", "ice" to "glass", "coping" to "metal", "gravel" to "dirt", "sand" to "dirt",
        "mud" to "dirt",
    )

    /** The burst of [surface]: its own preset, an alias's, or [DEFAULT]. */
    fun of(surface: String): DustPreset {
        val key = surface.lowercase()
        return presets[key] ?: aliases[key]?.let { presets[it] } ?: DEFAULT
    }

    /**
     * How strong a break looks: 1 for a removal or swap; a shatter into more pieces raises more dust (up to 2×), and a
     * hard impact a little more (up to +50 %).
     */
    fun scale(pieces: Int, impulse: Float): Float {
        val byPieces = 1f + (pieces.coerceAtLeast(0) / 12f).coerceAtMost(1f)
        val byImpulse = 1f + (impulse.coerceAtLeast(0f) / 400f).coerceAtMost(0.5f)
        return byPieces * byImpulse
    }
}

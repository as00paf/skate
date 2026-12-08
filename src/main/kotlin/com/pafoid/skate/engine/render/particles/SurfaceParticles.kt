package com.pafoid.skate.engine.render.particles

import com.pafoid.skate.engine.ecs.components.ParticleEmitter
import com.pafoid.skate.engine.terrain.TerrainLayout
import com.pafoid.skate.engine.terrain.TerrainMacro
import com.pafoid.skate.engine.terrain.surface.SurfaceType
import org.joml.Vector3f
import org.joml.Vector4f

/**
 * Surface particle presets (REN-44 §7, REN-64): the burst a board or a body raises on a surface, keyed by
 * [SurfaceType.particles]. Gameplay triggers them on landings, sharp turns and bails at the contact point (a GPL
 * follow-up) with [emit], passing the terrain's macro colour there ([macroColorAt]) so the dust matches the ground:
 * beach sand gives pale dust, red desert sand red dust.
 *
 * Games can add or replace entries in [presets] and [aliases]. An empty id means no particles; an unknown id too, so a
 * typo in a custom surface never spawns the wrong effect.
 */
object SurfaceParticles {
    val SAND_PUFF = DustPreset(
        count = 30, speedMin = 0.5f, speedMax = 1.8f, lifetimeMin = 0.8f, lifetimeMax = 1.6f, startSize = 0.15f, endSize = 0.5f,
        gravity = 1.2f, startColor = Vector4f(0.86f, 0.78f, 0.56f, 0.7f), endColor = Vector4f(0.88f, 0.82f, 0.64f, 0f), tint = 0.75f,
    )
    val SNOW_SPRAY = DustPreset(
        count = 50, speedMin = 1.5f, speedMax = 4f, lifetimeMin = 0.5f, lifetimeMax = 1.1f, startSize = 0.08f, endSize = 0.25f,
        gravity = 4f, startColor = Vector4f(0.95f, 0.97f, 1f, 0.9f), endColor = Vector4f(0.95f, 0.97f, 1f, 0f), endSpeedScale = 0.5f,
        tint = 0.3f,
    )
    val DIRT_KICK = DustPreset(
        count = 35, speedMin = 0.8f, speedMax = 2.4f, lifetimeMin = 0.7f, lifetimeMax = 1.5f, startSize = 0.12f, endSize = 0.4f,
        gravity = 3f, startColor = Vector4f(0.5f, 0.38f, 0.24f, 0.85f), endColor = Vector4f(0.52f, 0.42f, 0.3f, 0f), tint = 0.7f,
    )
    val WATER_SPLASH = DustPreset(
        count = 45, speedMin = 2f, speedMax = 4.5f, lifetimeMin = 0.4f, lifetimeMax = 0.9f, startSize = 0.07f, endSize = 0.03f,
        gravity = 9.8f, startColor = Vector4f(0.78f, 0.88f, 0.96f, 0.75f), endColor = Vector4f(0.85f, 0.92f, 1f, 0f), endSpeedScale = 1f,
    )
    val GRIND_SPARKS = DustPreset(
        count = 25, speedMin = 3f, speedMax = 7f, lifetimeMin = 0.2f, lifetimeMax = 0.5f, startSize = 0.035f, endSize = 0.01f,
        gravity = 9.8f, startColor = Vector4f(1f, 0.8f, 0.35f, 1f), endColor = Vector4f(1f, 0.35f, 0.05f, 0f), additive = true,
        endSpeedScale = 1f,
    )
    val CONCRETE_DUST = DustPreset(
        count = 18, speedMin = 0.4f, speedMax = 1.2f, lifetimeMin = 0.6f, lifetimeMax = 1.2f, startSize = 0.12f, endSize = 0.35f,
        gravity = 0.5f, startColor = Vector4f(0.7f, 0.7f, 0.68f, 0.5f), endColor = Vector4f(0.74f, 0.74f, 0.72f, 0f), tint = 0.6f,
    )
    val BRICK_DUST = DustPreset(
        count = 20, speedMin = 0.4f, speedMax = 1.3f, lifetimeMin = 0.6f, lifetimeMax = 1.3f, startSize = 0.12f, endSize = 0.38f,
        gravity = 0.8f, startColor = Vector4f(0.68f, 0.36f, 0.26f, 0.6f), endColor = Vector4f(0.7f, 0.45f, 0.36f, 0f), tint = 0.4f,
    )

    val presets: MutableMap<String, DustPreset> = linkedMapOf(
        "sand_puff" to SAND_PUFF, "snow_spray" to SNOW_SPRAY, "dirt_kick" to DIRT_KICK, "water_splash" to WATER_SPLASH,
        "grind_sparks" to GRIND_SPARKS, "concrete_dust" to CONCRETE_DUST, "brick_dust" to BRICK_DUST,
    )

    val aliases: MutableMap<String, String> = linkedMapOf(
        "dust" to "concrete_dust", "splash" to "water_splash", "sparks" to "grind_sparks",
    )

    /** The preset of a particles id ([SurfaceType.particles]): its own, an alias's, or null (none). */
    fun of(id: String): DustPreset? {
        if (id.isEmpty()) return null
        val key = id.lowercase()
        return presets[key] ?: aliases[key]?.let { presets[it] }
    }

    fun of(surface: SurfaceType): DustPreset? = of(surface.particles)

    /**
     * Sets [emitter] to the burst of [surface] ([scale] times its count, [seed]), tinted by [ground] (rgb 0..1, null:
     * the preset's own colour), and plays it. False, and the emitter untouched, when the surface raises nothing.
     */
    fun emit(emitter: ParticleEmitter, surface: SurfaceType, scale: Float, seed: Int, ground: Vector3f? = null): Boolean {
        val preset = of(surface) ?: return false
        preset.applyTo(emitter, scale, seed, ground)
        emitter.play()
        return true
    }

    /**
     * The [macro] colour at terrain-local ([x], [z]) of a terrain laid out as [layout], filtered between texel centres
     * like the far field samples it; clamped at the edges. Writes [out] and returns it; allocates nothing.
     */
    fun macroColorAt(macro: TerrainMacro, layout: TerrainLayout, x: Float, z: Float, out: Vector3f): Vector3f {
        val fx = ((x + layout.half) / macro.metresPerTexel - 0.5f).coerceIn(0f, (macro.width - 1).toFloat())
        val fz = ((z + layout.half) / macro.metresPerTexel - 0.5f).coerceIn(0f, (macro.height - 1).toFloat())
        val x0 = fx.toInt(); val z0 = fz.toInt()
        val x1 = minOf(x0 + 1, macro.width - 1); val z1 = minOf(z0 + 1, macro.height - 1)
        val tx = fx - x0; val tz = fz - z0
        for (ch in 0 until 3) {
            val a = channel(macro, x0, z0, ch) + (channel(macro, x1, z0, ch) - channel(macro, x0, z0, ch)) * tx
            val b = channel(macro, x0, z1, ch) + (channel(macro, x1, z1, ch) - channel(macro, x0, z1, ch)) * tx
            out.setComponent(ch, a + (b - a) * tz)
        }
        return out
    }

    private fun channel(macro: TerrainMacro, tx: Int, tz: Int, ch: Int): Float =
        (macro.rgb[(tz * macro.width + tx) * 3 + ch].toInt() and 255) / 255f
}

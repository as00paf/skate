package com.pafoid.skate.engine.gameplay.vehicle

import com.pafoid.skate.engine.render.particles.DustPreset
import com.pafoid.skate.engine.render.particles.SurfaceParticles
import com.pafoid.skate.engine.terrain.surface.SurfaceType
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import org.joml.Vector4f

/** What a slipping tyre does to a surface. */
data class TyreEffect(
    /** Its count is the particles per second of one wheel at full slip. Null raises nothing. */
    val particles: DustPreset?,
    /** Share of the vehicle's mark darkness this surface takes: 1 for rubber on a road, 0 for no marks. */
    val marks: Float,
)

/**
 * Tyre effects by surface id, then by the surface's own particles (`SurfaceType.particles`), so a project's surface
 * that kicks up dirt gives dirt dust. Every other surface is hard and gives [ROAD].
 */
object TyreEffects {
    val ROAD = TyreEffect(
        DustPreset(
            count = 90, speedMin = 0.3f, speedMax = 1.3f, lifetimeMin = 0.9f, lifetimeMax = 1.8f,
            startSize = 0.5f, endSize = 2.2f, gravity = -0.5f,
            startColor = Vector4f(0.86f, 0.86f, 0.88f, 0.2f), endColor = Vector4f(0.92f, 0.92f, 0.94f, 0f),
        ),
        marks = 1f,
    )
    val DIRT = loose(SurfaceParticles.DIRT_KICK, marks = 0.5f)
    val SAND = loose(SurfaceParticles.SAND_PUFF, marks = 0.35f)
    val SNOW = loose(SurfaceParticles.SNOW_SPRAY, marks = 0.25f)
    val GRASS = TyreEffect(
        dust(SurfaceParticles.DIRT_KICK).copy(
            startColor = Vector4f(0.36f, 0.36f, 0.18f, 0.35f), endColor = Vector4f(0.44f, 0.42f, 0.26f, 0f),
        ),
        marks = 0.5f,
    )
    val WATER =
        TyreEffect(SurfaceParticles.WATER_SPLASH.copy(count = 90, startSize = 0.12f, endSize = 0.06f), marks = 0f)
    val NONE = TyreEffect(null, marks = 0f)

    val bySurface: MutableMap<String, TyreEffect> =
        linkedMapOf(SurfaceTypes.GRASS.id to GRASS, SurfaceTypes.ICE.id to NONE)

    val byParticles: MutableMap<String, TyreEffect> =
        linkedMapOf("dirt_kick" to DIRT, "sand_puff" to SAND, "snow_spray" to SNOW, "water_splash" to WATER)

    fun of(surface: SurfaceType): TyreEffect = bySurface[surface.id] ?: byParticles[surface.particles] ?: ROAD

    private fun loose(preset: DustPreset, marks: Float) = TyreEffect(dust(preset), marks)

    private fun dust(preset: DustPreset) = preset.copy(
        count = 90, lifetimeMin = 0.7f, lifetimeMax = 1.5f, startSize = 0.4f, endSize = 1.6f,
        startColor = Vector4f(preset.startColor).apply { w = 0.35f },
    )
}

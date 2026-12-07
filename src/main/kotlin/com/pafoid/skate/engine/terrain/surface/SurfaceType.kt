package com.pafoid.skate.engine.terrain.surface

/** How a surface takes trails (REN-44 §3.1): none, wheel and foot grooves, or footprints only. */
enum class SurfaceDeform { NONE, TRAIL, PRINT }

/**
 * One engine-wide surface (REN-44 §3.1) that physics, the skater, audio, particles and the debug view all read the
 * same way. Terrain layers and materials name it by [id]. Pure data.
 */
data class SurfaceType(
    /** Stable id stored in terrain layers and `.skmat` files. */
    val id: String,
    /** Coulomb friction for bodies and feet. */
    val friction: Float,
    /** Fraction of speed lost per second by wheels. */
    val rollingResistance: Float,
    /** How far feet and wheels visually sink, and how deep trails are, in metres. */
    val sinkDepth: Float,
    /** Lateral grip multiplier for the board (1 = concrete). */
    val skateGrip: Float,
    /** Whether the skater can push off (false: walk instead). */
    val pushable: Boolean,
    val deform: SurfaceDeform,
    /** Game seconds for a trail to fade fully; [NEVER] keeps it until reset. */
    val trailRecoverySeconds: Float,
    /** Prefix of the sound sets: `.footstep`, `.roll`, `.land`, `.slide`. */
    val audio: String,
    /** Particle preset for landings, turns and bails; empty for none. */
    val particles: String,
    /** Shading hints: wet darkening and glints, 0..1. */
    val wetness: Float,
    val sparkle: Float,
    /** Colour of the surface debug view, `0xRRGGBB`: picked to tell surfaces apart, not to look like them. */
    val debugColor: Int,
) {
    val debugRed: Float get() = ((debugColor shr 16) and 255) / 255f
    val debugGreen: Float get() = ((debugColor shr 8) and 255) / 255f
    val debugBlue: Float get() = (debugColor and 255) / 255f

    companion object {
        const val NEVER = Float.POSITIVE_INFINITY
    }
}

/**
 * The built-in surfaces (REN-44 §3.1, human Q1): 13 general and 6 skate-specific ones. Values are first guesses for
 * tuning in the Showcase "Surfaces" area. Unknown ids read as [DEFAULT] (concrete), so a typo or a removed surface
 * never breaks a scene.
 */
object SurfaceTypes {
    private fun s(
        id: String, friction: Float, rolling: Float, grip: Float, pushable: Boolean, color: Int,
        sink: Float = 0f, deform: SurfaceDeform = SurfaceDeform.NONE, recovery: Float = 0f, particles: String = "",
        wetness: Float = 0f, sparkle: Float = 0f,
    ) = SurfaceType(id, friction, rolling, sink, grip, pushable, deform, recovery, "surface.$id", particles, wetness, sparkle, color)

    val CONCRETE = s("concrete", 0.7f, 0.02f, 1f, true, 0x9E9E9E, particles = "concrete_dust")
    val ASPHALT = s("asphalt", 0.75f, 0.03f, 0.95f, true, 0x3C3C46, particles = "concrete_dust")
    val WOOD = s("wood", 0.5f, 0.02f, 0.9f, true, 0xA0642D)
    val METAL = s("metal", 0.35f, 0.015f, 0.8f, true, 0x7896B4, particles = "grind_sparks")
    val GRASS = s("grass", 0.6f, 0.25f, 0.5f, false, 0x3CB43C, sink = 0.01f)
    val DIRT = s("dirt", 0.65f, 0.15f, 0.6f, true, 0x825A32, sink = 0.02f, deform = SurfaceDeform.PRINT, recovery = 300f, particles = "dirt_kick")
    val GRAVEL = s("gravel", 0.6f, 0.2f, 0.5f, true, 0xB4A08C, sink = 0.02f, deform = SurfaceDeform.PRINT, recovery = 120f, particles = "dirt_kick")
    val SAND = s("sand", 0.55f, 0.35f, 0.3f, false, 0xF0D282, sink = 0.04f, deform = SurfaceDeform.TRAIL, recovery = 600f, particles = "sand_puff")
    val SNOW = s("snow", 0.12f, 0.08f, 0.15f, false, 0xFFFFFF, sink = 0.12f, deform = SurfaceDeform.TRAIL, recovery = SurfaceType.NEVER, particles = "snow_spray", sparkle = 0.3f)
    val ICE = s("ice", 0.03f, 0.01f, 0.05f, true, 0x8CE6FF, wetness = 0.3f, sparkle = 0.5f)
    val MUD = s("mud", 0.4f, 0.4f, 0.3f, false, 0x503C1E, sink = 0.08f, deform = SurfaceDeform.TRAIL, recovery = 900f, particles = "dirt_kick", wetness = 0.8f)
    val ROCK = s("rock", 0.75f, 0.05f, 0.8f, true, 0x8250B4)
    val WATER = s("water", 0.05f, 0.6f, 0.1f, false, 0x1E64FF, particles = "water_splash", wetness = 1f)

    val PARK_CONCRETE = s("park_concrete", 0.65f, 0.01f, 1f, true, 0xDCDCD2, particles = "concrete_dust")
    val COPING = s("coping", 0.25f, 0.015f, 0.8f, true, 0xFF8C00, particles = "grind_sparks")
    val PLYWOOD = s("plywood", 0.55f, 0.015f, 0.95f, true, 0xE6BE78)
    val BRICK = s("brick", 0.7f, 0.06f, 0.9f, true, 0xB43C28, particles = "brick_dust")
    val TILE = s("tile", 0.5f, 0.025f, 0.85f, true, 0xC8A0DC)
    val CARPET = s("carpet", 0.9f, 0.45f, 0.6f, false, 0xC8285A)

    /** The general built-ins, in the design note's order. */
    val GENERAL: List<SurfaceType> = listOf(CONCRETE, ASPHALT, WOOD, METAL, GRASS, DIRT, GRAVEL, SAND, SNOW, ICE, MUD, ROCK, WATER)

    /** The skate-specific built-ins (human Q1, rev 2). */
    val SKATE: List<SurfaceType> = listOf(PARK_CONCRETE, COPING, PLYWOOD, BRICK, TILE, CARPET)

    val ALL: List<SurfaceType> = GENERAL + SKATE

    /** What meshes and unknown ids use (`MaterialAsset.surface`'s default). */
    val DEFAULT: SurfaceType = CONCRETE

    /** Surfaces of the default terrain layers by role: sand, grass, rock, snow. */
    private val LAYER_ROLES = listOf(SAND, GRASS, ROCK, SNOW)

    private val byId: Map<String, SurfaceType> = ALL.associateBy { it.id }

    /** The surface [id] names, or null when it is not a built-in. */
    fun find(id: String): SurfaceType? = byId[id]

    /** The surface [id] names, [DEFAULT] when unknown. */
    operator fun get(id: String): SurfaceType = byId[id] ?: DEFAULT

    /** The surface of terrain layer [index] when the layer names none: the default layers' roles, then grass. */
    fun forLayerRole(index: Int): SurfaceType = LAYER_ROLES.getOrElse(index) { GRASS }
}

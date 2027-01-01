package com.pafoid.skate.engine.terrain.surface

import com.pafoid.skate.engine.assets.surface.ProjectSurfaces

/** None, wheel and foot grooves, or footprints only. */
enum class SurfaceDeform { NONE, TRAIL, PRINT }

/**
 * Physics, the skater, audio, particles and the debug view all read it the same way. Terrain layers and materials name
 * it by [id].
 */
data class SurfaceType(
    /** Stored in terrain layers and `.skmat` files. */
    val id: String,
    /** Coulomb friction for bodies and feet. */
    val friction: Float,
    /** Fraction of speed lost per second by wheels. */
    val rollingResistance: Float,
    /** Metres: how far feet and wheels visually sink, and how deep trails are. */
    val sinkDepth: Float,
    /** Lateral grip multiplier for the board (1 = concrete). */
    val skateGrip: Float,
    /** False: walk instead. */
    val pushable: Boolean,
    val deform: SurfaceDeform,
    /** Game seconds; [NEVER] keeps it until reset. */
    val trailRecoverySeconds: Float,
    /** Whose engine sounds are heard: `surface.<id>` of a built-in or zone-only surface. */
    val audio: String,
    /** Empty for none. */
    val particles: String,
    /** Wet darkening and glints, 0..1. */
    val wetness: Float,
    val sparkle: Float,
    /** `0xRRGGBB`, picked to tell surfaces apart, not to look like them. */
    val debugColor: Int,
    /** Clips by kind (`roll`, `footstep`...) heard instead of those of [audio]; an empty list is silent. */
    val sounds: Map<String, List<String>> = emptyMap(),
) {
    val debugRed: Float get() = ((debugColor shr 16) and 255) / 255f
    val debugGreen: Float get() = ((debugColor shr 8) and 255) / 255f
    val debugBlue: Float get() = (debugColor and 255) / 255f

    companion object {
        const val NEVER = Float.POSITIVE_INFINITY
    }
}

/** Unknown ids read as [DEFAULT] (concrete), so a typo or a removed surface never breaks a scene. */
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

    val GENERAL: List<SurfaceType> = listOf(CONCRETE, ASPHALT, WOOD, METAL, GRASS, DIRT, GRAVEL, SAND, SNOW, ICE, MUD, ROCK, WATER)

    val SKATE: List<SurfaceType> = listOf(PARK_CONCRETE, COPING, PLYWOOD, BRICK, TILE, CARPET)

    /** In a fixed order. */
    val BUILT_IN: List<SurfaceType> = GENERAL + SKATE

    /**
     * The built-ins, each replaced by the project's `.sksurface` of the same id, then the project's new ids. Built-in
     * positions never move, so saved trail surface bytes stay valid.
     */
    val ALL: List<SurfaceType> get() = resolved().all

    /** Concrete, or the project's override of it. */
    val DEFAULT: SurfaceType get() = resolved().byId.getValue(CONCRETE.id)

    /** Sand, grass, rock, snow. */
    private val LAYER_ROLES = listOf(SAND, GRASS, ROCK, SNOW)

    private val builtInById: Map<String, SurfaceType> = BUILT_IN.associateBy { it.id }

    private class Resolved(val version: Long, val all: List<SurfaceType>, val byId: Map<String, SurfaceType>, val codes: Map<String, Int>)

    @Volatile
    private var cache: Resolved? = null

    /** Rebuilt when [ProjectSurfaces.version] changes. */
    private fun resolved(): Resolved {
        val version = ProjectSurfaces.version
        val project = ProjectSurfaces.current
        cache?.let { if (it.version == version) return it }
        val all = ArrayList<SurfaceType>(BUILT_IN.size + project.size)
        for (s in BUILT_IN) all += project[s.id] ?: s
        for ((id, s) in project) if (id !in builtInById) all += s
        val byId = all.associateBy { it.id }
        val codes = HashMap<String, Int>()
        all.forEachIndexed { i, s -> if (i < MAX_CODE) codes[s.id] = i + 1 }
        return Resolved(version, all, byId, codes).also { cache = it }
    }

    /** Ignores the project's surfaces. */
    fun builtIn(id: String): SurfaceType? = builtInById[id]

    /** The project's first, then the built-ins. */
    fun find(id: String): SurfaceType? = resolved().byId[id]

    operator fun get(id: String): SurfaceType = find(id) ?: DEFAULT

    /** Position in [ALL] + 1; 0 when unknown (or past 255). */
    fun code(surface: SurfaceType): Int = resolved().codes[surface.id] ?: 0

    /** Null for 0 or a surface the project no longer has. */
    fun byCode(code: Int): SurfaceType? = if (code <= 0) null else resolved().all.getOrNull(code - 1)

    private const val MAX_CODE = 255

    /** The default layers' roles, then grass. */
    fun forLayerRole(index: Int): SurfaceType = get(LAYER_ROLES.getOrElse(index) { GRASS }.id)
}

package com.pafoid.skate.templates.showcase

import org.joml.Vector3f
import org.joml.Vector4f

object ShowcaseLayout {

    class Zone(
        val key: String,
        val origin: Vector3f,
        val color: Vector4f,
        val floorReachesX: Float? = null,
        val floorReachesZ: Float? = null,
    )

    class Footprint(val minX: Float, val maxX: Float, val minZ: Float, val maxZ: Float) {
        val centerX: Float get() = (minX + maxX) / 2f
        val centerZ: Float get() = (minZ + maxZ) / 2f

        fun contains(p: Vector3f) = p.x in minX..maxX && p.z in minZ..maxZ

        fun gapTo(o: Footprint): Float = maxOf(maxOf(o.minX - maxX, minX - o.maxX), maxOf(o.minZ - maxZ, minZ - o.maxZ))

        fun union(o: Footprint) =
            Footprint(minOf(minX, o.minX), maxOf(maxX, o.maxX), minOf(minZ, o.minZ), maxOf(maxZ, o.maxZ))

        fun movedBy(by: Vector3f) = Footprint(minX + by.x, maxX + by.x, minZ + by.z, maxZ + by.z)
    }

    fun aroundPad(halfSize: Vector3f) = Footprint(
        -halfSize.x - FOOTPRINT_MARGIN, halfSize.x + FOOTPRINT_MARGIN,
        -halfSize.z - FOOTPRINT_MARGIN, halfSize.z + FOOTPRINT_MARGIN,
    )

    class Placement(
        val area: String,
        val zone: Zone,
        val offset: Vector3f,
        val halfSize: Vector3f,
        val localFootprint: Footprint = aroundPad(halfSize),
    ) {
        val center: Vector3f get() = Vector3f(zone.origin).add(offset)
        val footprint: Footprint get() = localFootprint.movedBy(center)
        val padFootprint: Footprint get() = aroundPad(halfSize).movedBy(center)
    }

    const val FOOTPRINT_MARGIN = 1f
    const val FOOTPRINT_CLEARANCE = 6f
    const val WEAPONS_HALF_LENGTH = 14f

    val WORLD = Zone("world", Vector3f(), Vector4f(0.43f, 0.51f, 0.42f, 1f))

    const val LEGACY_FLOOR_RIGHT_EDGE = 30f
    const val LEGACY_FLOOR_LEFT_EDGE = -30f
    const val LEGACY_FLOOR_FAR_EDGE = -34f
    private const val SYSTEMS_ORIGIN_X = 44f
    private const val SYSTEMS_ORIGIN_Z = -16f
    const val ZONE_FLOOR_MARGIN = 3f

    val SYSTEMS = Zone(
        "systems", Vector3f(SYSTEMS_ORIGIN_X, 0f, SYSTEMS_ORIGIN_Z), Vector4f(0.41f, 0.48f, 0.56f, 1f),
        floorReachesX = LEGACY_FLOOR_RIGHT_EDGE,
    )

    private const val CHARACTERS_ORIGIN_X = -70f
    private const val CHARACTERS_ORIGIN_Z = 3f

    val CHARACTERS = Zone(
        "characters", Vector3f(CHARACTERS_ORIGIN_X, 0f, CHARACTERS_ORIGIN_Z), Vector4f(0.55f, 0.44f, 0.46f, 1f),
        floorReachesX = LEGACY_FLOOR_LEFT_EDGE,
    )

    const val LEGACY_FLOOR_NEAR_EDGE = 36f
    private const val SOUTH_ZONES_Z = 52f
    private const val RENDERING_ORIGIN_X = -68f
    private const val PHYSICS_ORIGIN_X = 16f

    const val RENDERING_FLOOR_EAST_EDGE = -1f

    val RENDERING = Zone(
        "rendering", Vector3f(RENDERING_ORIGIN_X, 0f, SOUTH_ZONES_Z), Vector4f(0.47f, 0.44f, 0.54f, 1f),
        floorReachesZ = LEGACY_FLOOR_NEAR_EDGE,
    )

    val PHYSICS = Zone(
        "physics", Vector3f(PHYSICS_ORIGIN_X, 0f, SOUTH_ZONES_Z), Vector4f(0.56f, 0.50f, 0.40f, 1f),
        floorReachesX = RENDERING_FLOOR_EAST_EDGE, floorReachesZ = LEGACY_FLOOR_NEAR_EDGE,
    )

    val ZONES = listOf(RENDERING, PHYSICS, WORLD, CHARACTERS, SYSTEMS)

    val AUDIO_PUDDLE_SLOT = Footprint(8f, 16f, -4f, 4f)

    private const val FAR = -27f
    private const val NEAR = 28.5f
    private const val NATURE_X = -16f
    private const val TERRAIN_X = 6f
    private const val CITY_X = 24f
    private const val ITEMS_Z = -9f
    private const val REPLAY_Z = 14f

    private val SWIM_FOOTPRINT = Footprint(-16.5f, 3.6f, -9f, 7.5f)

    private val STANDARD = Vector3f(6f, 0f, 5f)
    private val SMALL = Vector3f(3.5f, 0f, 4f)
    private val SERVICE_PAD = Vector3f(3f, 0f, 2f)

    private const val SYSTEMS_COLUMN = 14f
    private const val SYSTEMS_ROW = 12f
    private const val SYSTEMS_WIDE_ROW = 26f
    private const val SYSTEMS_AUDIO_ROW = 43f
    private const val SYSTEMS_WIDE_X = 3f
    private const val SYSTEMS_NETCODE_X = 24f
    private const val SYSTEMS_SKILLS_X = 29.5f

    private const val ZONE_COLUMN = 20f
    private const val RENDERING_ROW = 18f
    private const val CLOUDS_ROW = 32f
    private const val FOG_X = 58f
    private const val FOG_Z = 27.5f
    private const val PHYSICS_ROW = 26f
    private const val SURFACES_X = 32f

    private val FOG_FOOTPRINT = Footprint(-5f, 6f, -33.5f, 5f)

    private val PHYSICS_FOOTPRINT = Footprint(-7f, 7f, -6f, 11f)

    private const val CHARACTERS_AI_X = 24f
    private const val CHARACTERS_AI_Z = 2.5f
    private const val CHARACTERS_LANE_X = 12.5f
    private const val CHARACTERS_PREFABS_ROW = -17f
    private const val CHARACTERS_WEAPONS_ROW = -31.5f

    private fun Zone.place(area: String, x: Float, z: Float, half: Vector3f, reach: Footprint = aroundPad(half)) =
        Placement(area, this, Vector3f(x, 0f, z), Vector3f(half), reach)

    val PLACEMENTS: List<Placement> = listOf(
        RENDERING.place("lights", 0f, 0f, STANDARD),
        RENDERING.place("shadows", ZONE_COLUMN, 0f, STANDARD),
        RENDERING.place("materials", 2 * ZONE_COLUMN, 0f, STANDARD),
        RENDERING.place("particles", 0f, RENDERING_ROW, STANDARD),
        RENDERING.place("postfx", ZONE_COLUMN, RENDERING_ROW, SMALL),
        RENDERING.place(ShowcaseSigns.AREA, 2 * ZONE_COLUMN, RENDERING_ROW, STANDARD),
        RENDERING.place(ShowcaseClouds.AREA, ZONE_COLUMN, CLOUDS_ROW, Vector3f(3.5f, 0f, 2f)),
        RENDERING.place(ShowcaseGameUi.AREA, 2 * ZONE_COLUMN, CLOUDS_ROW, Vector3f(3.5f, 0f, 2f)),
        RENDERING.place("fog", FOG_X, FOG_Z, Vector3f(4f, 0f, 4f), FOG_FOOTPRINT),
        PHYSICS.place("physics", 0f, 0f, STANDARD, PHYSICS_FOOTPRINT),
        PHYSICS.place("joints", ZONE_COLUMN, 0f, STANDARD),
        PHYSICS.place("vehicle", 2 * ZONE_COLUMN, 0f, STANDARD, ShowcaseDriver.FOOTPRINT),
        PHYSICS.place("destruction", 0f, PHYSICS_ROW, Vector3f(4f, 0f, 5f)),
        PHYSICS.place("surfaces", SURFACES_X, PHYSICS_ROW, Vector3f(20f, 0f, 7f), Footprint(-21f, 21f, -8f, 10f)),
        WORLD.place("nature", NATURE_X, FAR, Vector3f(7.5f, 0f, 5f)),
        WORLD.place("terrain", TERRAIN_X, FAR, STANDARD),
        WORLD.place("city", CITY_X, FAR, SMALL),
        WORLD.place("items", TERRAIN_X, ITEMS_Z, SMALL),
        WORLD.place(ShowcaseReplay.AREA, TERRAIN_X, REPLAY_Z, SMALL),
        WORLD.place("swim", -27f, NEAR, Vector3f(2.6f, 0f, 6f), SWIM_FOOTPRINT),
        SYSTEMS.place("achievements", 0f, 0f, SERVICE_PAD),
        SYSTEMS.place("quests", SYSTEMS_COLUMN, 0f, SERVICE_PAD),
        SYSTEMS.place("coop", 2 * SYSTEMS_COLUMN, 0f, SERVICE_PAD),
        SYSTEMS.place("currency", 0f, SYSTEMS_ROW, SERVICE_PAD),
        SYSTEMS.place("stats", SYSTEMS_COLUMN, SYSTEMS_ROW, SERVICE_PAD),
        SYSTEMS.place("ratios", 2 * SYSTEMS_COLUMN, SYSTEMS_ROW, SERVICE_PAD),
        SYSTEMS.place("online", SYSTEMS_WIDE_X, SYSTEMS_WIDE_ROW, Vector3f(6f, 0f, 2f)),
        SYSTEMS.place("netcode", SYSTEMS_NETCODE_X, SYSTEMS_WIDE_ROW, SMALL),
        SYSTEMS.place(
            "audio", SYSTEMS_WIDE_X, SYSTEMS_AUDIO_ROW, STANDARD, Footprint(-7f, AUDIO_PUDDLE_SLOT.maxX, -6f, 6f),
        ),
        SYSTEMS.place(ShowcaseSkills.AREA, SYSTEMS_SKILLS_X, SYSTEMS_AUDIO_ROW, Vector3f(3.5f, 0f, 2f)),
        CHARACTERS.place("animation", 0f, 0f, SMALL, ShowcaseGallery.FOOTPRINT),
        CHARACTERS.place("ai", CHARACTERS_AI_X, CHARACTERS_AI_Z, Vector3f(4.5f, 0f, 2.3f)),
        CHARACTERS.place("prefabs", CHARACTERS_LANE_X, CHARACTERS_PREFABS_ROW, Vector3f(15f, 0f, 5f)),
        CHARACTERS.place("weapons", CHARACTERS_LANE_X, CHARACTERS_WEAPONS_ROW, Vector3f(WEAPONS_HALF_LENGTH, 0f, 1.5f)),
    )

    private val BY_AREA = PLACEMENTS.associateBy { it.area }

    fun placement(area: String): Placement = BY_AREA[area] ?: error("no placement for showcase area '$area'")

    fun center(area: String): Vector3f = placement(area).center

    fun halfSize(area: String): Vector3f = Vector3f(placement(area).halfSize)

    fun footprint(area: String): Footprint = placement(area).footprint

    fun placements(zone: Zone): List<Placement> = PLACEMENTS.filter { it.zone === zone }

    private val WORLD_FLOOR = Footprint(
        LEGACY_FLOOR_LEFT_EDGE, LEGACY_FLOOR_RIGHT_EDGE, LEGACY_FLOOR_FAR_EDGE, LEGACY_FLOOR_NEAR_EDGE,
    )

    fun extent(zone: Zone): Footprint = placements(zone).fold(floor(zone)) { box, p -> box.union(p.footprint) }

    fun floor(zone: Zone): Footprint {
        if (zone === WORLD) return WORLD_FLOOR
        val boxes = placements(zone).map { it.footprint }
        val minX = boxes.minOf { it.minX } - ZONE_FLOOR_MARGIN
        val maxX = boxes.maxOf { it.maxX } + ZONE_FLOOR_MARGIN
        val minZ = boxes.minOf { it.minZ } - ZONE_FLOOR_MARGIN
        val maxZ = boxes.maxOf { it.maxZ } + ZONE_FLOOR_MARGIN
        val reachX = zone.floorReachesX ?: minX
        val reachZ = zone.floorReachesZ ?: minZ
        return Footprint(minOf(reachX, minX), maxOf(reachX, maxX), minOf(reachZ, minZ), maxOf(reachZ, maxZ))
    }
}

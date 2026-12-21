package com.pafoid.skate.templates.showcase

import org.joml.Vector3f

object ShowcaseLayout {

    class Zone(val key: String, val origin: Vector3f, val floorReachesX: Float? = null)

    class Footprint(val minX: Float, val maxX: Float, val minZ: Float, val maxZ: Float) {
        val centerX: Float get() = (minX + maxX) / 2f
        val centerZ: Float get() = (minZ + maxZ) / 2f

        fun contains(p: Vector3f) = p.x in minX..maxX && p.z in minZ..maxZ

        fun gapTo(o: Footprint): Float = maxOf(maxOf(o.minX - maxX, minX - o.maxX), maxOf(o.minZ - maxZ, minZ - o.maxZ))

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

    val LEGACY_FLOOR = Zone("legacy", Vector3f())

    const val LEGACY_FLOOR_RIGHT_EDGE = 30f
    const val LEGACY_FLOOR_LEFT_EDGE = -30f
    private const val SYSTEMS_ORIGIN_X = 44f
    private const val SYSTEMS_ORIGIN_Z = -16f
    const val ZONE_FLOOR_MARGIN = 3f

    val SYSTEMS = Zone(
        "systems", Vector3f(SYSTEMS_ORIGIN_X, 0f, SYSTEMS_ORIGIN_Z), floorReachesX = LEGACY_FLOOR_RIGHT_EDGE,
    )

    private const val CHARACTERS_ORIGIN_X = -70f
    private const val CHARACTERS_ORIGIN_Z = 3f

    val CHARACTERS = Zone(
        "characters", Vector3f(CHARACTERS_ORIGIN_X, 0f, CHARACTERS_ORIGIN_Z), floorReachesX = LEGACY_FLOOR_LEFT_EDGE,
    )

    val ZONES = listOf(LEGACY_FLOOR, SYSTEMS, CHARACTERS)

    val AUDIO_PUDDLE_SLOT = Footprint(8f, 16f, -4f, 4f)

    private const val BACK = -12f
    private const val MIDDLE = 2f
    private const val FRONT = 14.5f
    private const val FAR = -27f
    private const val NEAR = 28.5f

    private val STANDARD = Vector3f(6f, 0f, 5f)
    private val SMALL = Vector3f(3.5f, 0f, 4f)
    private val SERVICE_PAD = Vector3f(3f, 0f, 2f)

    private const val SYSTEMS_COLUMN = 14f
    private const val SYSTEMS_ROW = 12f
    private const val SYSTEMS_WIDE_ROW = 26f
    private const val SYSTEMS_AUDIO_ROW = 43f
    private const val SYSTEMS_WIDE_X = 3f
    private const val SYSTEMS_NETCODE_X = 24f

    private const val CHARACTERS_AI_X = 24f
    private const val CHARACTERS_AI_Z = 2.5f
    private const val CHARACTERS_LANE_X = 12.5f
    private const val CHARACTERS_PREFABS_ROW = -17f
    private const val CHARACTERS_WEAPONS_ROW = -31.5f

    private fun place(area: String, x: Float, z: Float, half: Vector3f, reach: Footprint = aroundPad(half)) =
        Placement(area, LEGACY_FLOOR, Vector3f(x, 0f, z), Vector3f(half), reach)

    private fun system(area: String, x: Float, z: Float, half: Vector3f, reach: Footprint = aroundPad(half)) =
        Placement(area, SYSTEMS, Vector3f(x, 0f, z), Vector3f(half), reach)

    private fun character(area: String, x: Float, z: Float, half: Vector3f, reach: Footprint = aroundPad(half)) =
        Placement(area, CHARACTERS, Vector3f(x, 0f, z), Vector3f(half), reach)

    val PLACEMENTS: List<Placement> = listOf(
        place("lights", -22f, BACK, STANDARD),
        place("shadows", -7f, BACK, STANDARD),
        place("materials", 8f, BACK, STANDARD),
        place("particles", 22f, BACK, STANDARD),
        place("physics", -22f, MIDDLE, STANDARD),
        place("joints", -7f, MIDDLE, STANDARD),
        place("vehicle", 8f, MIDDLE, STANDARD),
        place("fog", 24f, FRONT, Vector3f(4f, 0f, 4f), Footprint(-5f, 6f, -33.5f, 5f)),
        place("nature", -15f, FAR, Vector3f(7.5f, 0f, 5f)),
        place("terrain", 6f, FAR, STANDARD),
        place("items", 17f, FAR, SMALL),
        place("postfx", 25.5f, FAR, SMALL),
        place("city", -3.9f, FAR, SMALL),
        place("surfaces", 0f, NEAR, Vector3f(20f, 0f, 7f), Footprint(-21f, 21f, -8f, 10f)),
        place("destruction", 25f, NEAR, Vector3f(4f, 0f, 5f)),
        place("swim", -27f, NEAR, Vector3f(2.6f, 0f, 6f), Footprint(-14.5f, 3.6f, -7f, 7f)),
        system("achievements", 0f, 0f, SERVICE_PAD),
        system("quests", SYSTEMS_COLUMN, 0f, SERVICE_PAD),
        system("coop", 2 * SYSTEMS_COLUMN, 0f, SERVICE_PAD),
        system("currency", 0f, SYSTEMS_ROW, SERVICE_PAD),
        system("stats", SYSTEMS_COLUMN, SYSTEMS_ROW, SERVICE_PAD),
        system("ratios", 2 * SYSTEMS_COLUMN, SYSTEMS_ROW, SERVICE_PAD),
        system("online", SYSTEMS_WIDE_X, SYSTEMS_WIDE_ROW, Vector3f(6f, 0f, 2f)),
        system("netcode", SYSTEMS_NETCODE_X, SYSTEMS_WIDE_ROW, SMALL),
        system("audio", SYSTEMS_WIDE_X, SYSTEMS_AUDIO_ROW, STANDARD, Footprint(-7f, AUDIO_PUDDLE_SLOT.maxX, -6f, 6f)),
        character("animation", 0f, 0f, SMALL, Footprint(-4.5f, 11.8f, -5f, 7.4f)),
        character("ai", CHARACTERS_AI_X, CHARACTERS_AI_Z, Vector3f(4.5f, 0f, 2.3f)),
        character("prefabs", CHARACTERS_LANE_X, CHARACTERS_PREFABS_ROW, Vector3f(15f, 0f, 5f)),
        character("weapons", CHARACTERS_LANE_X, CHARACTERS_WEAPONS_ROW, Vector3f(WEAPONS_HALF_LENGTH, 0f, 1.5f)),
    )

    private val BY_AREA = PLACEMENTS.associateBy { it.area }

    fun placement(area: String): Placement = BY_AREA[area] ?: error("no placement for showcase area '$area'")

    fun center(area: String): Vector3f = placement(area).center

    fun halfSize(area: String): Vector3f = Vector3f(placement(area).halfSize)

    fun footprint(area: String): Footprint = placement(area).footprint

    fun placements(zone: Zone): List<Placement> = PLACEMENTS.filter { it.zone === zone }

    fun floor(zone: Zone): Footprint? {
        val reach = zone.floorReachesX ?: return null
        val boxes = placements(zone).map { it.footprint }
        return Footprint(
            minOf(reach, boxes.minOf { it.minX } - ZONE_FLOOR_MARGIN),
            maxOf(reach, boxes.maxOf { it.maxX } + ZONE_FLOOR_MARGIN),
            boxes.minOf { it.minZ } - ZONE_FLOOR_MARGIN, boxes.maxOf { it.maxZ } + ZONE_FLOOR_MARGIN,
        )
    }
}

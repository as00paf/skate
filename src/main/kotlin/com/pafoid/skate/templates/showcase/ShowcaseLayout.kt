package com.pafoid.skate.templates.showcase

import org.joml.Vector3f

object ShowcaseLayout {

    class Zone(val key: String, val origin: Vector3f)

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

    val ZONES = listOf(LEGACY_FLOOR)

    private const val BACK = -12f
    private const val MIDDLE = 2f
    private const val FRONT = 14.5f
    private const val FAR = -27f
    private const val NEAR = 28.5f
    private const val SERVICE_ROW = -19.5f

    private val STANDARD = Vector3f(6f, 0f, 5f)
    private val SMALL = Vector3f(3.5f, 0f, 4f)
    private val SERVICE_PAD = Vector3f(3f, 0f, 2f)

    private fun place(area: String, x: Float, z: Float, half: Vector3f, reach: Footprint = aroundPad(half)) =
        Placement(area, LEGACY_FLOOR, Vector3f(x, 0f, z), Vector3f(half), reach)

    val PLACEMENTS: List<Placement> = listOf(
        place("lights", -22f, BACK, STANDARD),
        place("shadows", -7f, BACK, STANDARD),
        place("materials", 8f, BACK, STANDARD),
        place("particles", 22f, BACK, STANDARD),
        place("physics", -22f, MIDDLE, STANDARD),
        place("joints", -7f, MIDDLE, STANDARD),
        place("vehicle", 8f, MIDDLE, STANDARD),
        place("audio", 22f, MIDDLE, STANDARD),
        place("prefabs", -13f, FRONT, Vector3f(15f, 0f, 5f)),
        place("netcode", 6f, FRONT, SMALL),
        place("animation", 13.5f, FRONT, SMALL, Footprint(-4.5f, 11.8f, -5f, 7.4f)),
        place("fog", 24f, FRONT, Vector3f(4f, 0f, 4f), Footprint(-5f, 6f, -33.5f, 5f)),
        place("nature", -15f, FAR, Vector3f(7.5f, 0f, 5f)),
        place("terrain", 6f, FAR, STANDARD),
        place("items", 17f, FAR, SMALL),
        place("postfx", 25.5f, FAR, SMALL),
        place("city", -3.9f, FAR, SMALL),
        place("surfaces", 0f, NEAR, Vector3f(20f, 0f, 7f), Footprint(-21f, 21f, -8f, 10f)),
        place("destruction", 25f, NEAR, Vector3f(4f, 0f, 5f)),
        place("swim", -27f, NEAR, Vector3f(2.6f, 0f, 6f), Footprint(-14.5f, 3.6f, -7f, 7f)),
        place("ai", 25f, 21f, Vector3f(4.5f, 0f, 2.3f)),
        place("achievements", -22f, SERVICE_ROW, SERVICE_PAD),
        place("quests", -14.5f, SERVICE_ROW, SERVICE_PAD),
        place("coop", -7f, SERVICE_ROW, SERVICE_PAD),
        place("currency", 0f, SERVICE_ROW, SERVICE_PAD),
        place("online", 7.5f, SERVICE_ROW, Vector3f(6f, 0f, 2f)),
        place("stats", 14.5f, SERVICE_ROW, SERVICE_PAD),
        place("ratios", 22f, SERVICE_ROW, SERVICE_PAD),
        place("weapons", 0f, -5f, Vector3f(WEAPONS_HALF_LENGTH, 0f, 1.5f)),
    )

    private val BY_AREA = PLACEMENTS.associateBy { it.area }

    fun placement(area: String): Placement = BY_AREA[area] ?: error("no placement for showcase area '$area'")

    fun center(area: String): Vector3f = placement(area).center

    fun halfSize(area: String): Vector3f = Vector3f(placement(area).halfSize)

    fun footprint(area: String): Footprint = placement(area).footprint
}

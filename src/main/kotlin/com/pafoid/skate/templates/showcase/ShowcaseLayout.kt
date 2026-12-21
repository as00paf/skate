package com.pafoid.skate.templates.showcase

import org.joml.Vector3f

object ShowcaseLayout {

    class Zone(val key: String, val origin: Vector3f)

    class Placement(val area: String, val zone: Zone, val offset: Vector3f, val halfSize: Vector3f) {
        val center: Vector3f get() = Vector3f(zone.origin).add(offset)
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

    private fun place(area: String, x: Float, z: Float, half: Vector3f) =
        Placement(area, LEGACY_FLOOR, Vector3f(x, 0f, z), Vector3f(half))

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
        place("animation", 13.5f, FRONT, SMALL),
        place("fog", 24f, FRONT, Vector3f(4f, 0f, 4f)),
        place("nature", -15f, FAR, Vector3f(7.5f, 0f, 5f)),
        place("terrain", 6f, FAR, STANDARD),
        place("items", 17f, FAR, SMALL),
        place("postfx", 25.5f, FAR, SMALL),
        place("city", -3.9f, FAR, SMALL),
        place("surfaces", 0f, NEAR, Vector3f(20f, 0f, 7f)),
        place("destruction", 25f, NEAR, Vector3f(4f, 0f, 5f)),
        place("swim", -27f, NEAR, Vector3f(2.6f, 0f, 6f)),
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
}

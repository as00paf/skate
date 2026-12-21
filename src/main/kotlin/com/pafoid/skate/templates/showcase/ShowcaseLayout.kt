package com.pafoid.skate.templates.showcase

import org.joml.Vector3f

/**
 * Where each Feature Showcase area sits (SMP-44, design docs/design/SMP-showcase-layout.md): the one table to edit
 * to move or add an area. [FeatureShowcase.Area.center] and [FeatureShowcase.Area.size] read it.
 *
 * An area's pad is placed in a [Zone] at [Placement.offset] from the zone's origin. Until the zone slices land
 * (SMP-43 slices 3-6) every area is in the single [LEGACY] zone at the world origin, on today's rows and columns.
 */
object ShowcaseLayout {

    class Zone(val key: String, val origin: Vector3f)

    /** [halfSize] is the pad's half extents (x, z; y is 0). */
    class Placement(val area: String, val zone: Zone, val offset: Vector3f, val halfSize: Vector3f) {
        val center: Vector3f get() = Vector3f(zone.origin).add(offset)
    }

    /** Margin from an area's pad to its footprint, the room its objects may use around the pad. */
    const val PAD_MARGIN = 1f

    /** Minimum gap between two areas' footprints. */
    const val CLEARANCE = 6f

    /** Half the length of the Weapons range, its pad's half width along x. */
    const val WEAPONS_HALF_LENGTH = 14f

    /** The flat floor of the showcase before the zones: every area sits on it. */
    val LEGACY = Zone("legacy", Vector3f())

    val ZONES = listOf(LEGACY)

    // Today's rows (z) and columns (x) on the legacy floor.
    private const val BACK = -12f
    private const val MIDDLE = 2f
    private const val FRONT = 14.5f
    private const val FAR = -27f
    private const val NEAR = 28.5f

    /** The strip of small service pads between the back row (z >= -17) and the far row (z <= -22). */
    private const val SERVICE = -19.5f

    private val STANDARD = Vector3f(6f, 0f, 5f)
    private val SMALL = Vector3f(3.5f, 0f, 4f)
    private val SERVICE_PAD = Vector3f(3f, 0f, 2f)

    private fun place(area: String, x: Float, z: Float, half: Vector3f) =
        Placement(area, LEGACY, Vector3f(x, 0f, z), Vector3f(half))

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
        // Between the pool's east wall (x = -8.8) and the Terrain pad (x = 0).
        place("city", -3.9f, FAR, SMALL),
        place("surfaces", 0f, NEAR, Vector3f(20f, 0f, 7f)),
        place("destruction", 25f, NEAR, Vector3f(4f, 0f, 5f)),
        place("swim", -27f, NEAR, Vector3f(2.6f, 0f, 6f)),
        // Between Fog (z <= 18.5) and Destruction (z >= 23.5), east of the Walker.
        place("ai", 25f, 21f, Vector3f(4.5f, 0f, 2.3f)),
        // The service strip, west to east: under the Nature pool's west half, then up to Particles.
        place("achievements", -22f, SERVICE, SERVICE_PAD),
        place("quests", -14.5f, SERVICE, SERVICE_PAD),
        place("coop", -7f, SERVICE, SERVICE_PAD),
        place("currency", 0f, SERVICE, SERVICE_PAD),
        place("online", 7.5f, SERVICE, Vector3f(6f, 0f, 2f)),
        place("stats", 14.5f, SERVICE, SERVICE_PAD),
        place("ratios", 22f, SERVICE, SERVICE_PAD),
        // The free strip between the back and middle rows.
        place("weapons", 0f, -5f, Vector3f(WEAPONS_HALF_LENGTH, 0f, 1.5f)),
    )

    private val BY_AREA = PLACEMENTS.associateBy { it.area }

    fun placement(area: String): Placement = BY_AREA[area] ?: error("no placement for showcase area '$area'")

    fun center(area: String): Vector3f = placement(area).center

    fun halfSize(area: String): Vector3f = Vector3f(placement(area).halfSize)
}

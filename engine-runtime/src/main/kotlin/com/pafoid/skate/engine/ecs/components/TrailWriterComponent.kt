package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.gameplay.trails.TrailStampRequest
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.joml.Vector3f

/**
 * Lengths in metres; strengths are the share (0..1) of each surface's sink depth. Feet print where they come
 * down, or on each `footstep` animation marker, and not while riding a mount. Feet that are not seen to walk (no
 * GroundStateComponent, no legs, off screen) print by the distance walked.
 */
@Suppress("LongParameterList")
@Serializable
class TrailWriterComponent(
    var wheels: Boolean = false,
    @Range(min = 0.0) var wheelHalfTrack: Float = 0.08f,
    /** Half the distance between the front and back wheels (0: one axle). */
    @Range(min = 0.0) var wheelHalfBase: Float = 0.23f,
    /**
     * Local height of the wheels' ground contact relative to the object's origin (negative: below). Put it where the
     * wheels touch flat ground: bumps may take it up to [contactDistance] under the surface.
     */
    @Range(min = -5.0, max = 5.0) var wheelHeight: Float = 0f,
    @Range(min = 0.01) var wheelRadius: Float = 0.035f,
    @Range(min = 0.0, max = 1.0) var wheelStrength: Float = 0.5f,
    /** Footprints while walking on the ground (the object's origin at the feet). */
    var feet: Boolean = false,
    @Range(min = 0.01) var footRadius: Float = 0.06f,
    @Range(min = 0.02) var footLength: Float = 0.26f,
    @Range(min = 0.0) var footSpacing: Float = 0.11f,
    @Range(min = 0.0, max = 1.0) var footStrength: Float = 1f,
    /** Seconds after a footstep marker during which automatic prints wait (the markers plant the feet). */
    @Range(min = 0.0) var markerTimeout: Float = 1f,
    /** Slowest walk (m/s) that leaves automatic prints. */
    @Range(min = 0.0) var minFootSpeed: Float = 0.3f,
    @Range(min = 0.05) var bodyRadius: Float = 0.28f,
    @Range(min = 0.1) var bodyLength: Float = 1.5f,
    @Range(min = 0.0, max = 1.0) var bodyStrength: Float = 1f,
    /** Bail speed (m/s) that presses a crater to [bodyStrength]; slower bails press less (down to 40 %). */
    @Range(min = 0.1) var bodyFullSpeed: Float = 6f,
    /** How far above or under the ground a wheel, foot or body still leaves its trail. */
    @Range(min = 0.0) var contactDistance: Float = 0.12f,
) : Component() {

    @Transient val pending = ArrayList<TrailStampRequest>()
    /** Where each wheel touched last fixed step (null: it was off the ground). */
    @Transient var lastWheels: Array<Vector3f?> = emptyArray()
    @Transient var lastFeet: Vector3f? = null
    @Transient var strideTravel = 0f
    @Transient var nextLeft = true
    @Transient var lastMarkerTime = Float.NEGATIVE_INFINITY

    /** Footstep markers plant the feet now. */
    @Transient internal var hearsMarkers = false

    @Transient internal var lastTeleportTime = Float.NEGATIVE_INFINITY

    @Transient internal var lastStep = 0L

    @Transient internal var lastSwitchOff = 0L

    /** The next contact starts a new line and a new stride, as after a jump. */
    fun endLines() {
        lastWheels = emptyArray()
        lastFeet = null
        strideTravel = 0f
    }

    fun wheelPoints(): List<Vector3f> {
        val out = ArrayList<Vector3f>(4)
        for (z in floatArrayOf(wheelHalfBase, -wheelHalfBase)) for (x in floatArrayOf(-wheelHalfTrack, wheelHalfTrack)) {
            val p = Vector3f(x, wheelHeight, z)
            if (out.none { it.distanceSquared(p) < 1e-8f }) out += p
        }
        return out
    }

    override fun reset() {
        pending.clear()
        endLines()
        nextLeft = true
        lastMarkerTime = Float.NEGATIVE_INFINITY
        hearsMarkers = false
        lastTeleportTime = Float.NEGATIVE_INFINITY
    }
}

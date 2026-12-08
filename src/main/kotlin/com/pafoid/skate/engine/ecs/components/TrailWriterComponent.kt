package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.gameplay.trails.TrailStampRequest
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.joml.Vector3f

/**
 * Leaves trails in deformable ground (sand, snow, mud; REN-44 §4, GPL-50): wheel lines, footprints and bail craters,
 * pressed into the terrain under the object each fixed step by `TrailStampSystem`. Lengths in metres; strengths are
 * the share (0..1) of each surface's sink depth.
 *
 * - **Wheels:** four contact points at ±[wheelHalfTrack] across and ±[wheelHalfBase] along the object (local, at
 *   [wheelHeight]), for boards, carts and vehicles.
 * - **Feet:** a print on each `footstep` animation marker, or every [strideLength] walked when the clips have none.
 *   Not while riding a mount.
 * - **Body:** a crater when the character bails (the game asks for it).
 */
@Serializable
class TrailWriterComponent(
    /** Wheel lines where the contact points touch the ground. */
    var wheels: Boolean = false,
    /** Half the distance between the left and right wheels. */
    @Range(min = 0.0) var wheelHalfTrack: Float = 0.08f,
    /** Half the distance between the front and back wheels (0: one axle). */
    @Range(min = 0.0) var wheelHalfBase: Float = 0.23f,
    /** Local height of the wheels' ground contact below the object's origin (negative: below). */
    var wheelHeight: Float = 0f,
    /** Half the width of a wheel line. */
    @Range(min = 0.01) var wheelRadius: Float = 0.035f,
    @Range(min = 0.0, max = 1.0) var wheelStrength: Float = 0.5f,
    /** Footprints while walking on the ground (the object's origin at the feet). */
    var feet: Boolean = false,
    /** Half the width of a footprint, and its length heel to toe. */
    @Range(min = 0.01) var footRadius: Float = 0.06f,
    @Range(min = 0.02) var footLength: Float = 0.26f,
    /** Distance from the body's centre line to each foot's print. */
    @Range(min = 0.0) var footSpacing: Float = 0.11f,
    @Range(min = 0.0, max = 1.0) var footStrength: Float = 1f,
    /** Distance walked between two automatic prints, when no footstep markers arrive. */
    @Range(min = 0.1) var strideLength: Float = 0.7f,
    /** Seconds after a footstep marker during which automatic prints wait (the markers plant the feet). */
    @Range(min = 0.0) var markerTimeout: Float = 1f,
    /** Slowest walk (m/s) that leaves automatic prints. */
    @Range(min = 0.0) var minFootSpeed: Float = 0.3f,
    /** Half the width of a bail crater, and its length along the fall. */
    @Range(min = 0.05) var bodyRadius: Float = 0.28f,
    @Range(min = 0.1) var bodyLength: Float = 1.5f,
    @Range(min = 0.0, max = 1.0) var bodyStrength: Float = 1f,
    /** Bail speed (m/s) that presses a crater to [bodyStrength]; slower bails press less (down to 40 %). */
    @Range(min = 0.1) var bodyFullSpeed: Float = 6f,
    /** How far below a wheel, foot or body the ground may be and still take the stamp. */
    @Range(min = 0.0) var contactDistance: Float = 0.12f,
) : Component() {

    /** Stamps queued since the last fixed step. */
    @Transient val pending = ArrayList<TrailStampRequest>()
    /** Where each wheel touched last fixed step (null: it was off the ground). */
    @Transient var lastWheels: Array<Vector3f?> = emptyArray()
    /** Feet position last fixed step, distance walked since the last automatic print, and the next foot. */
    @Transient var lastFeet: Vector3f? = null
    @Transient var strideTravel = 0f
    @Transient var nextLeft = true
    /** Game time of the last footstep marker. */
    @Transient var lastMarkerTime = Float.NEGATIVE_INFINITY

    /** The wheel contact points (local), without duplicates when the track or base is 0. */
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
        lastWheels = emptyArray()
        lastFeet = null
        strideTravel = 0f
        nextLeft = true
        lastMarkerTime = Float.NEGATIVE_INFINITY
    }
}

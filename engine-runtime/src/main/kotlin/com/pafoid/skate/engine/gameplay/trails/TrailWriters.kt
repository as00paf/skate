package com.pafoid.skate.engine.gameplay.trails

import com.pafoid.skate.engine.ecs.components.TrailWriterComponent
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.gameplay.gait.Footfall
import com.pafoid.skate.engine.gameplay.gait.StrideLength
import com.pafoid.skate.engine.terrain.surface.TrailStampKind
import org.joml.Matrix4f
import org.joml.Vector3f

/**
 * A capsule from ([ax], [az]) to ([bx], [bz]), its middle at world height [y], pressed to [strength] of the surface's
 * sink depth.
 */
data class TrailStampRequest(
    val ax: Float, val az: Float, val bx: Float, val bz: Float, val y: Float,
    val radius: Float, val strength: Float, val kind: TrailStampKind,
)

fun interface TrailStampSink {
    fun stamp(ax: Float, az: Float, bx: Float, bz: Float, radius: Float, strength: Float, kind: TrailStampKind): Boolean
}

/**
 * Where a stamp at the first thing within reach below a point goes; null when that takes no trails, so a wheel on a
 * ramp over sand leaves none in the sand below. The sink is good until the next call.
 */
fun interface TrailGround {
    fun under(x: Float, y: Float, z: Float, reach: Float): TrailStampSink?
}

/** One foot, its [middle] on the ground, pointing along [way]. */
private fun TrailWriterComponent.press(middle: Vector3f, way: Vector3f) {
    val half = (footLength / 2f - footRadius).coerceAtLeast(0f)
    pending += TrailStampRequest(
        middle.x - way.x * half, middle.z - way.z * half, middle.x + way.x * half, middle.z + way.z * half, middle.y,
        footRadius, footStrength, TrailStampKind.FOOT,
    )
}

/**
 * Each fixed step turns wheel contacts, foot plants and bail impacts into queued stamps, then [flush] presses them.
 * A wheel draws from where it touched last step, so a rolling wheel leaves one continuous line. A foot prints where it
 * comes down, or on the clips' `footstep` markers. Only a character whose legs are not seen to walk prints every
 * [StrideLength].
 */
object TrailWriters {

    /** An object upside down leaves nothing. */
    fun wheels(c: TrailWriterComponent, world: Matrix4f, ground: TrailGround) {
        val points = c.wheelPoints()
        if (c.lastWheels.size != points.size) c.lastWheels = Array(points.size) { null }
        val upright = world.m11() / world.getScale(scratch).y.coerceAtLeast(1e-6f) >= MIN_UPRIGHT
        for (i in points.indices) {
            val p = world.transformPosition(Vector3f(points[i]))
            val touching = upright && groundAt(c, ground, p.x, p.y, p.z) != null
            val last = c.lastWheels[i]
            if (!touching) {
                c.lastWheels[i] = null
                continue
            }
            if (last != null && last.distance(p) <= MAX_GAP) {
                c.pending += TrailStampRequest(
                    last.x, last.z, p.x, p.z, (last.y + p.y) * 0.5f,
                    c.wheelRadius, c.wheelStrength, TrailStampKind.WHEEL,
                )
            }
            c.lastWheels[i] = p
        }
    }

    /** Where the foot is drawn. Waits, as [stride], while footstep markers arrive. */
    fun footfall(c: TrailWriterComponent, foot: Footfall, facing: Vector3f) {
        if (c.hearsMarkers) return
        val along = Vector3f(foot.toe).sub(foot.heel)
        val middle = Vector3f(foot.heel).lerp(foot.toe, 0.5f).setComponent(1, minOf(foot.heel.y, foot.toe.y))
        c.press(middle, horizontal(if (MotionMath.flatLength(along) > NO_TOES) along else facing))
        c.nextLeft = !foot.left
    }

    /** Waits while footstep markers arrived within [TrailWriterComponent.markerTimeout]: they plant instead. */
    fun stride(c: TrailWriterComponent, feet: Vector3f, forward: Vector3f, grounded: Boolean, dt: Float, now: Float) {
        c.hearsMarkers = now - c.lastMarkerTime < c.markerTimeout
        val last = c.lastFeet
        c.lastFeet = Vector3f(feet)
        if (last == null || !grounded) {
            c.strideTravel = 0f
            return
        }
        val moved = Vector3f(feet.x - last.x, 0f, feet.z - last.z).length()
        if (dt <= 0f || moved / dt < c.minFootSpeed || c.hearsMarkers) return
        c.strideTravel += moved
        val stride = StrideLength.at(moved / dt)
        if (c.strideTravel < stride) return
        c.strideTravel -= stride
        plant(c, feet, forward, c.nextLeft)
        c.nextLeft = !c.nextLeft
    }

    fun footstep(c: TrailWriterComponent, marker: String, feet: Vector3f, forward: Vector3f, now: Float) {
        c.lastMarkerTime = now
        c.hearsMarkers = true
        val left = sideOf(marker) ?: c.nextLeft
        plant(c, feet, forward, left)
        c.nextLeft = !left
    }

    /** From a marker's name: `footstep_l`, `footstep.right`, `FootstepL`; null for neither. */
    fun sideOf(marker: String): Boolean? {
        val tail = marker.lowercase().removePrefix("footstep").trimStart('_', '.', '-', ' ')
        return when {
            tail == "l" || tail.startsWith("left") -> true
            tail == "r" || tail.startsWith("right") -> false
            else -> null
        }
    }

    fun plant(c: TrailWriterComponent, feet: Vector3f, forward: Vector3f, left: Boolean) {
        val f = horizontal(forward)
        val side = if (left) 1f else -1f
        c.press(Vector3f(f.z, 0f, -f.x).mul(c.footSpacing * side).add(feet), f)
    }

    /** A bail at [speed] m/s presses `speed / bodyFullSpeed` of the body strength, at least [MIN_CRATER_SHARE] of it. */
    fun crater(c: TrailWriterComponent, at: Vector3f, direction: Vector3f, speed: Float) {
        val d = horizontal(direction)
        val length = (c.bodyLength - 2f * c.bodyRadius).coerceAtLeast(0f)
        val share = (speed / c.bodyFullSpeed.coerceAtLeast(0.1f)).coerceIn(MIN_CRATER_SHARE, 1f)
        val strength = c.bodyStrength * share
        if (strength <= 0f) return
        c.pending += TrailStampRequest(at.x, at.z, at.x + d.x * length, at.z + d.z * length, at.y, c.bodyRadius, strength, TrailStampKind.BODY)
    }

    /** Only where [ground] takes trails under a stamp's middle. Returns how many changed the ground. */
    fun flush(c: TrailWriterComponent, ground: TrailGround): Int {
        var changed = 0
        for (r in c.pending) {
            val mx = (r.ax + r.bx) * 0.5f
            val mz = (r.az + r.bz) * 0.5f
            val sink = groundAt(c, ground, mx, r.y, mz) ?: continue
            if (sink.stamp(r.ax, r.az, r.bx, r.bz, r.radius, r.strength, r.kind)) changed++
        }
        c.pending.clear()
        return changed
    }

    /**
     * The contact may be as far under the ground as above it. Something over it that takes no trails (the rider's legs)
     * hides nothing: the second look starts just above the contact.
     */
    private fun groundAt(c: TrailWriterComponent, ground: TrailGround, x: Float, y: Float, z: Float): TrailStampSink? {
        val reach = c.contactDistance
        val deep = if (reach > PROBE_LIFT) ground.under(x, y + reach, z, 2f * reach) else null
        return deep ?: ground.under(x, y + PROBE_LIFT, z, PROBE_LIFT + reach)
    }

    private fun horizontal(v: Vector3f): Vector3f {
        val h = Vector3f(v.x, 0f, v.z)
        return if (h.lengthSquared() < 1e-8f) Vector3f(0f, 0f, 1f) else h.normalize()
    }

    private val scratch = Vector3f()

    /** Inside the wheel or the sole, so the ground at the contact is a hit. */
    const val PROBE_LIFT = 0.05f
    /** Cosine to world up. */
    const val MIN_UPRIGHT = 0.5f
    /** A bail standing still. */
    const val MIN_CRATER_SHARE = 0.4f

    /** Metres from heel to toe. */
    private const val NO_TOES = 0.02f

    /** Metres: farther than a wheel goes in a step, so a respawn, which starts a new line. */
    private const val MAX_GAP = 4f
}

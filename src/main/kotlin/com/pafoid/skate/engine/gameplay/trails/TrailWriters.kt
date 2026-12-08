package com.pafoid.skate.engine.gameplay.trails

import com.pafoid.skate.engine.ecs.components.TrailWriterComponent
import com.pafoid.skate.engine.terrain.surface.TrailStampKind
import org.joml.Matrix4f
import org.joml.Vector3f

/**
 * One stamp waiting for the next fixed step (REN-44 §4.1): a capsule from ([ax], [az]) to ([bx], [bz]) at height [y]
 * (world), of [radius], pressed to [strength] of the surface's sink depth.
 */
data class TrailStampRequest(
    val ax: Float, val az: Float, val bx: Float, val bz: Float, val y: Float,
    val radius: Float, val strength: Float, val kind: TrailStampKind,
)

/** Where stamps go: `SurfaceQueries.stamp` in the engine, a list in tests. */
fun interface TrailStampSink {
    fun stamp(ax: Float, az: Float, bx: Float, bz: Float, radius: Float, strength: Float, kind: TrailStampKind): Boolean
}

/**
 * Whether deformable ground (a terrain) is under ([x], [y], [z]), at most [reach] metres down. The engine casts a
 * ray and accepts terrain hits only, so a wheel on a ramp over sand leaves no trail in the sand below.
 */
fun interface TrailGround {
    fun under(x: Float, y: Float, z: Float, reach: Float): Boolean
}

/**
 * The trail stamp writers (GPL-50, REN-44 §4.1, §11 task 6), pure and free of ECS: each fixed step they turn wheel
 * contacts, foot plants and bail impacts into [TrailStampRequest]s on a [TrailWriterComponent], then [flush] presses
 * them into the ground.
 *
 * - **Wheels:** each wheel contact point that touches the ground draws a capsule from where it touched last step, so a
 *   rolling wheel leaves one continuous line; a wheel off the ground (a jump, the board carried) starts a new one.
 * - **Feet:** a `footstep` animation marker plants a foot (left or right from its name). A character whose clips have
 *   no markers plants a foot every [TrailWriterComponent.strideLength] metres walked instead, alternating sides.
 * - **Bodies:** a bail presses a body-sized crater along the fall ([crater]).
 */
object TrailWriters {

    /**
     * Wheel contacts of [c] for one fixed step: its contact points through [world] (the object's world matrix). A
     * point that touches [ground] continues its line; one that does not ends it. An object upside down leaves nothing.
     */
    fun wheels(c: TrailWriterComponent, world: Matrix4f, ground: TrailGround) {
        val points = c.wheelPoints()
        if (c.lastWheels.size != points.size) c.lastWheels = Array(points.size) { null }
        val upright = world.m11() / world.getScale(scratch).y.coerceAtLeast(1e-6f) >= MIN_UPRIGHT
        for (i in points.indices) {
            val p = world.transformPosition(Vector3f(points[i]))
            val touching = upright && ground.under(p.x, p.y + PROBE_LIFT, p.z, PROBE_LIFT + c.contactDistance)
            val last = c.lastWheels[i]
            if (!touching) {
                c.lastWheels[i] = null
                continue
            }
            if (last != null) c.pending += TrailStampRequest(last.x, last.z, p.x, p.z, p.y, c.wheelRadius, c.wheelStrength, TrailStampKind.WHEEL)
            c.lastWheels[i] = p
        }
    }

    /**
     * Automatic foot plants for one fixed step of [dt]: walking on the ground at [feet] (world) facing [forward], the
     * character plants a foot every stride. Waits while footstep markers arrived within
     * [TrailWriterComponent.markerTimeout] (they plant instead), or below [TrailWriterComponent.minFootSpeed].
     */
    fun stride(c: TrailWriterComponent, feet: Vector3f, forward: Vector3f, grounded: Boolean, dt: Float, now: Float) {
        val last = c.lastFeet
        c.lastFeet = Vector3f(feet)
        if (last == null || !grounded) {
            c.strideTravel = 0f
            return
        }
        val moved = Vector3f(feet.x - last.x, 0f, feet.z - last.z).length()
        if (dt <= 0f || moved / dt < c.minFootSpeed || now - c.lastMarkerTime < c.markerTimeout) return
        c.strideTravel += moved
        val stride = c.strideLength.coerceAtLeast(MIN_STRIDE)
        if (c.strideTravel < stride) return
        c.strideTravel -= stride
        plant(c, feet, forward, c.nextLeft)
        c.nextLeft = !c.nextLeft
    }

    /** A footstep marker named [marker] fired at [now] on the character at [feet] facing [forward]: plants that foot. */
    fun footstep(c: TrailWriterComponent, marker: String, feet: Vector3f, forward: Vector3f, now: Float) {
        c.lastMarkerTime = now
        val left = sideOf(marker) ?: c.nextLeft
        plant(c, feet, forward, left)
        c.nextLeft = !left
    }

    /** Left (true), right (false) or neither (null) from a marker's name: `footstep_l`, `footstep.right`, `FootstepL`. */
    fun sideOf(marker: String): Boolean? {
        val tail = marker.lowercase().removePrefix("footstep").trimStart('_', '.', '-', ' ')
        return when {
            tail == "l" || tail.startsWith("left") -> true
            tail == "r" || tail.startsWith("right") -> false
            else -> null
        }
    }

    /** Queues one foot print beside [feet]: an oval along [forward], [TrailWriterComponent.footSpacing] to the side. */
    fun plant(c: TrailWriterComponent, feet: Vector3f, forward: Vector3f, left: Boolean) {
        val f = horizontal(forward)
        // Right-handed, +Y up: facing +Z, the left is +X.
        val side = if (left) 1f else -1f
        val cx = feet.x + f.z * c.footSpacing * side
        val cz = feet.z - f.x * c.footSpacing * side
        val half = (c.footLength / 2f - c.footRadius).coerceAtLeast(0f)
        c.pending += TrailStampRequest(cx - f.x * half, cz - f.z * half, cx + f.x * half, cz + f.z * half, feet.y, c.footRadius, c.footStrength, TrailStampKind.FOOT)
    }

    /**
     * Queues a bail crater: a body-sized capsule from [at] (the feet, world) along [direction] (the fall: the velocity,
     * or the facing when still). A bail at [speed] m/s presses `speed / bodyFullSpeed` of
     * [TrailWriterComponent.bodyStrength], at least [MIN_CRATER_SHARE] of it.
     */
    fun crater(c: TrailWriterComponent, at: Vector3f, direction: Vector3f, speed: Float) {
        val d = horizontal(direction)
        val length = (c.bodyLength - 2f * c.bodyRadius).coerceAtLeast(0f)
        val share = (speed / c.bodyFullSpeed.coerceAtLeast(0.1f)).coerceIn(MIN_CRATER_SHARE, 1f)
        val strength = c.bodyStrength * share
        if (strength <= 0f) return
        c.pending += TrailStampRequest(at.x, at.z, at.x + d.x * length, at.z + d.z * length, at.y, c.bodyRadius, strength, TrailStampKind.BODY)
    }

    /**
     * Presses [c]'s queued stamps into [sink], each only where [ground] is under its middle (feet and bodies above a
     * ramp or a rail leave nothing in the sand below). Returns how many changed the ground.
     */
    fun flush(c: TrailWriterComponent, ground: TrailGround, sink: TrailStampSink): Int {
        var changed = 0
        for (r in c.pending) {
            val mx = (r.ax + r.bx) * 0.5f
            val mz = (r.az + r.bz) * 0.5f
            if (!ground.under(mx, r.y + PROBE_LIFT, mz, PROBE_LIFT + c.contactDistance)) continue
            if (sink.stamp(r.ax, r.az, r.bx, r.bz, r.radius, r.strength, r.kind)) changed++
        }
        c.pending.clear()
        return changed
    }

    private fun horizontal(v: Vector3f): Vector3f {
        val h = Vector3f(v.x, 0f, v.z)
        return if (h.lengthSquared() < 1e-8f) Vector3f(0f, 0f, 1f) else h.normalize()
    }

    private val scratch = Vector3f()

    /** Probes start this far above a contact point (inside the wheel or the sole) so the ground at it is a hit. */
    const val PROBE_LIFT = 0.05f
    /** The object's up must be at least this close to world up (cosine) for its wheels to touch. */
    const val MIN_UPRIGHT = 0.5f
    /** The shallowest crater, as a share of [TrailWriterComponent.bodyStrength] (a bail standing still). */
    const val MIN_CRATER_SHARE = 0.4f
    private const val MIN_STRIDE = 0.1f
}

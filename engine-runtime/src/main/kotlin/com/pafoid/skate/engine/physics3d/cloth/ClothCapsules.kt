package com.pafoid.skate.engine.physics3d.cloth

import org.joml.Vector3f
import kotlin.math.sqrt

/** Body capsules of a [ClothSolver], interpolated from last frame's ends to this frame's on every sub-step. */
class ClothCapsules {
    var count = 0
        private set

    private var from = FloatArray(0)
    private var to = FloatArray(0)
    private var sub = FloatArray(0)
    private var radius = FloatArray(0)
    private var fresh = BooleanArray(0)
    private val normal = FloatArray(3)
    private var margin = 0f
    private var mu = 0f

    fun resize(n: Int) {
        if (n > radius.size) {
            from = from.copyOf(n * 6)
            to = to.copyOf(n * 6)
            sub = sub.copyOf(n * 6)
            radius = radius.copyOf(n)
            fresh = fresh.copyOf(n)
        }
        for (c in count until n) fresh[c] = true
        count = n
    }

    /** A capsule from [a] to [b]; one set for the first time does not sweep in from the origin. */
    fun set(c: Int, a: Vector3f, b: Vector3f, r: Float) {
        require(c < count) { "capsule $c out of $count; resize first" }
        val o = c * 6
        to[o] = a.x; to[o + 1] = a.y; to[o + 2] = a.z
        to[o + 3] = b.x; to[o + 4] = b.y; to[o + 5] = b.z
        radius[c] = r
        if (fresh[c]) {
            to.copyInto(from, o, o, o + 6)
            fresh[c] = false
        }
    }

    /** Sets [a] and [b] to the ends of capsule [c] in this frame's pose and returns its radius. */
    fun get(c: Int, a: Vector3f, b: Vector3f): Float {
        require(c < count) { "capsule $c out of $count" }
        val o = c * 6
        a.set(to[o], to[o + 1], to[o + 2])
        b.set(to[o + 3], to[o + 4], to[o + 5])
        return radius[c]
    }

    internal fun endFrame() {
        to.copyInto(from)
    }

    internal fun beginSubStep(f: Float, margin: Float, friction: Float) {
        this.margin = margin
        mu = friction
        for (j in 0 until count * 6) sub[j] = from[j] + (to[j] - from[j]) * f
    }

    /**
     * Pushes particle offset [o] of [x] out of every capsule grown by the margin, then cancels sliding measured from
     * [base] by at most the friction times the penetration (Coulomb), which keeps the result continuous at first
     * contact.
     */
    internal fun collide(x: FloatArray, base: FloatArray, fallback: FloatArray, o: Int) {
        for (c in 0 until count) {
            val depth = pushOut(x, fallback, o, c, radius[c] + margin)
            if (depth > 0f && mu > 0f) applyFriction(x, base, o, mu * depth)
        }
    }

    private fun pushOut(x: FloatArray, fallback: FloatArray, o: Int, c: Int, r: Float): Float {
        val k = c * 6
        val ax = sub[k]; val ay = sub[k + 1]; val az = sub[k + 2]
        val abx = sub[k + 3] - ax; val aby = sub[k + 4] - ay; val abz = sub[k + 5] - az
        val ab2 = abx * abx + aby * aby + abz * abz
        val along = (x[o] - ax) * abx + (x[o + 1] - ay) * aby + (x[o + 2] - az) * abz
        val t = if (ab2 < 1e-12f) 0f else (along / ab2).coerceIn(0f, 1f)
        val cx = ax + abx * t; val cy = ay + aby * t; val cz = az + abz * t
        val dx = x[o] - cx; val dy = x[o + 1] - cy; val dz = x[o + 2] - cz
        val d2 = dx * dx + dy * dy + dz * dz
        if (d2 >= r * r) return 0f
        val d = sqrt(d2)
        if (d > 1e-6f) {
            normal[0] = dx / d; normal[1] = dy / d; normal[2] = dz / d
        } else {
            direction(fallback[o] - cx, fallback[o + 1] - cy, fallback[o + 2] - cz)
        }
        x[o] = cx + normal[0] * r; x[o + 1] = cy + normal[1] * r; x[o + 2] = cz + normal[2] * r
        return r - d
    }

    private fun direction(dx: Float, dy: Float, dz: Float) {
        val l = sqrt(dx * dx + dy * dy + dz * dz)
        if (l > 1e-6f) {
            normal[0] = dx / l; normal[1] = dy / l; normal[2] = dz / l
        } else {
            normal[0] = 0f; normal[1] = 1f; normal[2] = 0f
        }
    }

    private fun applyFriction(x: FloatArray, base: FloatArray, o: Int, limit: Float) {
        val nx = normal[0]; val ny = normal[1]; val nz = normal[2]
        val mx = x[o] - base[o]; val my = x[o + 1] - base[o + 1]; val mz = x[o + 2] - base[o + 2]
        val along = mx * nx + my * ny + mz * nz
        val tx = mx - along * nx; val ty = my - along * ny; val tz = mz - along * nz
        val slide = sqrt(tx * tx + ty * ty + tz * tz)
        if (slide > 1e-9f) {
            val share = (limit / slide).coerceAtMost(1f)
            x[o] -= share * tx; x[o + 1] -= share * ty; x[o + 2] -= share * tz
        }
    }
}

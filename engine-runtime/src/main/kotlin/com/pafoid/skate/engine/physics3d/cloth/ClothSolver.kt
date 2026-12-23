package com.pafoid.skate.engine.physics3d.cloth

import com.pafoid.skate.engine.environment.WindField
import com.pafoid.skate.engine.gameplay.STANDARD_GRAVITY
import org.joml.Vector3f
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * XPBD cloth in world space, backend-free. Each frame: set every particle's animated target ([setTarget]) and the
 * body [capsules], then [advance] by the frame time. The solver steps at [fixedDt] with [ClothProfile.subSteps]
 * sub-steps, interpolating targets and capsules across the frame, so the result does not depend on the frame rate.
 * [renderPosition] puts every particle at its offset from the target, taken between the last two steps, on this frame's
 * target, so a cloth on a fast wearer never trails behind its pinned row by a part of a step. A target that jumps
 * farther than [ClothProfile.resetDistance] in one frame snaps the cloth to the targets.
 */
class ClothSolver(val topology: ClothTopology, val profile: ClothProfile, val fixedDt: Float = DEFAULT_CLOTH_FIXED_DT) {
    val particleCount = topology.particleCount
    val gravity = Vector3f(0f, -STANDARD_GRAVITY, 0f)
    val capsules = ClothCapsules()
    var wind: WindField? = null

    /** Seconds; the time the wind is sampled at, advanced by every sub-step. Set it to the scene's wind clock. */
    var time = 0f

    /** Halves iterations and sub-steps (graphics quality LOW). */
    var lowQuality = false

    var resetCount = 0
        private set

    private val n = particleCount
    private val x = FloatArray(n * 3)
    private val v = FloatArray(n * 3)
    private val base = FloatArray(n * 3)
    private val lastOffset = FloatArray(n * 3)
    private val targetFrom = FloatArray(n * 3)
    private val targetTo = FloatArray(n * 3)
    private val subFrom = FloatArray(n * 3)
    private val subTo = FloatArray(n * 3)
    private val accel = FloatArray(n * 3)
    private val invMass = FloatArray(n)
    private val lambda = FloatArray(topology.edges.count)
    private val air = ClothAir(n)
    private val backstop = topology.around?.let { ClothBackstop(it, topology.pinned) }
    private var accumulator = 0.0
    private var initialized = false

    init {
        val freeInvMass = n / profile.mass.coerceAtLeast(MIN_MASS)
        for (i in 0 until n) invMass[i] = if (topology.pinned[i]) 0f else freeInvMass
        topology.rest.copyInto(targetTo)
    }

    fun setTarget(i: Int, px: Float, py: Float, pz: Float) {
        targetTo[i * 3] = px; targetTo[i * 3 + 1] = py; targetTo[i * 3 + 2] = pz
    }

    /** Snaps every particle to its target with zero velocity. */
    fun reset() {
        targetTo.copyInto(targetFrom)
        targetTo.copyInto(x)
        lastOffset.fill(0f)
        targetTo.copyInto(subTo)
        v.fill(0f)
        capsules.endFrame()
        initialized = true
        resetCount++
    }

    fun advance(frameDt: Float) {
        if (!initialized || exceeds(targetFrom, targetTo, profile.resetDistance)) reset()
        val dt = frameDt.coerceIn(0f, fixedDt * MAX_STEPS_PER_FRAME)
        if (dt > 0f) {
            val subs = halved(profile.subSteps, lowQuality)
            val hs = fixedDt / subs
            val accBefore = accumulator
            accumulator += dt
            var k = 1
            while (accumulator >= fixedDt) {
                accumulator -= fixedDt
                for (j in lastOffset.indices) lastOffset[j] = x[j] - subTo[j]
                for (s in 1..subs) {
                    val tau = k * fixedDt.toDouble() - accBefore - fixedDt + s * hs.toDouble()
                    subStep(hs, (tau / dt).toFloat().coerceIn(-MAX_EXTRAPOLATED_FRAMES, 1f))
                }
                k++
            }
        }
        targetTo.copyInto(targetFrom)
        capsules.endFrame()
    }

    /** The solver's last step; what collision and max distance were enforced on. */
    fun position(i: Int, out: Vector3f): Vector3f = out.set(x[i * 3], x[i * 3 + 1], x[i * 3 + 2])

    /** The animated target last set by [setTarget]. */
    fun target(i: Int, out: Vector3f): Vector3f = out.set(targetTo[i * 3], targetTo[i * 3 + 1], targetTo[i * 3 + 2])

    fun velocity(i: Int, out: Vector3f): Vector3f = out.set(v[i * 3], v[i * 3 + 1], v[i * 3 + 2])

    fun renderPosition(i: Int, out: Vector3f): Vector3f {
        val o = i * 3
        if (topology.pinned[i]) return out.set(targetFrom[o], targetFrom[o + 1], targetFrom[o + 2])
        val a = (accumulator / fixedDt).toFloat()
        return out.set(
            targetFrom[o] + lerp(lastOffset[o], x[o] - subTo[o], a),
            targetFrom[o + 1] + lerp(lastOffset[o + 1], x[o + 1] - subTo[o + 1], a),
            targetFrom[o + 2] + lerp(lastOffset[o + 2], x[o + 2] - subTo[o + 2], a),
        )
    }

    private fun subStep(h: Float, f: Float) {
        subTo.copyInto(subFrom)
        for (j in 0 until n * 3) subTo[j] = lerp(targetFrom[j], targetTo[j], f)
        capsules.beginSubStep(f, profile.collisionMargin, profile.friction.coerceAtLeast(0f))
        val inertia = profile.inertiaScale.coerceIn(0f, 1f)
        air.sample(wind, profile.windScale, time, x)
        air.subtractVelocity(v, (1f - inertia) / h, subFrom, subTo)
        air.accelerate(topology, profile, x, invMass, accel)
        integrate(inertia, h)
        lambda.fill(0f)
        backstop?.aim(subTo)
        repeat(halved(profile.iterations, lowQuality)) {
            solveDistances(topology.edges, x, invMass, lambda, h)
            for (i in 0 until n) if (invMass[i] != 0f) capsules.collide(x, base, subTo, i * 3)
            backstop?.push(x, subTo, profile.maxInset)
        }
        clampToTargets(x, subTo, topology.maxDistance, invMass)
        val inv = 1f / h
        for (i in 0 until n) {
            if (invMass[i] != 0f) for (j in i * 3 until i * 3 + 3) v[j] = (x[j] - base[j]) * inv
        }
        time += h
    }

    private fun integrate(inertia: Float, h: Float) {
        val keep = (1f - profile.damping.coerceIn(0f, 1f)).pow(h * TICKS_PER_SECOND)
        val tv = inertia / h
        for (i in 0 until n) {
            val o = i * 3
            if (invMass[i] == 0f) {
                for (j in o until o + 3) {
                    x[j] = subTo[j]; base[j] = subTo[j]; v[j] = tv * (subTo[j] - subFrom[j])
                }
            } else {
                integrateFree(o, inertia, tv, keep, h)
            }
        }
    }

    private fun integrateFree(o: Int, inertia: Float, tv: Float, keep: Float, h: Float) {
        var rx = (v[o] - tv * (subTo[o] - subFrom[o])) * keep
        var ry = (v[o + 1] - tv * (subTo[o + 1] - subFrom[o + 1])) * keep
        var rz = (v[o + 2] - tv * (subTo[o + 2] - subFrom[o + 2])) * keep
        val sq = rx * rx + ry * ry + rz * rz
        val maxSpeed = profile.maxParticleSpeed
        if (sq > maxSpeed * maxSpeed) {
            val s = maxSpeed / sqrt(sq)
            rx *= s; ry *= s; rz *= s
        }
        v[o] = tv * (subTo[o] - subFrom[o]) + rx + (gravity.x + accel[o]) * h
        v[o + 1] = tv * (subTo[o + 1] - subFrom[o + 1]) + ry + (gravity.y + accel[o + 1]) * h
        v[o + 2] = tv * (subTo[o + 2] - subFrom[o + 2]) + rz + (gravity.z + accel[o + 2]) * h
        for (j in o until o + 3) {
            base[j] = x[j] + (1f - inertia) * (subTo[j] - subFrom[j])
            x[j] = base[j] + v[j] * h
        }
    }
}

const val DEFAULT_CLOTH_FIXED_DT = 1f / 60f

private const val MAX_STEPS_PER_FRAME = 8
private const val MAX_EXTRAPOLATED_FRAMES = 4f
private const val MIN_MASS = 1e-3f
private const val TICKS_PER_SECOND = 60f

private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

private fun halved(count: Int, low: Boolean) = if (low) max(1, count / 2) else max(1, count)

private fun exceeds(from: FloatArray, to: FloatArray, distance: Float): Boolean {
    val limit = distance * distance
    var i = 0
    var hit = false
    while (!hit && i < from.size) {
        val dx = to[i] - from[i]; val dy = to[i + 1] - from[i + 1]; val dz = to[i + 2] - from[i + 2]
        hit = dx * dx + dy * dy + dz * dz > limit
        i += 3
    }
    return hit
}

private fun solveDistances(edges: ClothEdges, x: FloatArray, invMass: FloatArray, lambda: FloatArray, h: Float) {
    val pairs = edges.indices
    val invH2 = 1f / (h * h)
    for (e in 0 until edges.count) {
        val ia = pairs[e * 2]; val ib = pairs[e * 2 + 1]
        val wa = invMass[ia]; val wb = invMass[ib]
        val a = ia * 3; val b = ib * 3
        val dx = x[a] - x[b]; val dy = x[a + 1] - x[b + 1]; val dz = x[a + 2] - x[b + 2]
        val len = sqrt(dx * dx + dy * dy + dz * dz)
        if (wa + wb > 0f && len > 1e-9f) {
            val alpha = edges.compliance[e] * invH2
            val dl = (edges.restLength[e] - len - alpha * lambda[e]) / (wa + wb + alpha)
            lambda[e] += dl
            val s = dl / len
            x[a] += wa * s * dx; x[a + 1] += wa * s * dy; x[a + 2] += wa * s * dz
            x[b] -= wb * s * dx; x[b + 1] -= wb * s * dy; x[b + 2] -= wb * s * dz
        }
    }
}

private fun clampToTargets(x: FloatArray, target: FloatArray, maxDistance: FloatArray, invMass: FloatArray) {
    for (i in maxDistance.indices) {
        val o = i * 3
        val dx = x[o] - target[o]; val dy = x[o + 1] - target[o + 1]; val dz = x[o + 2] - target[o + 2]
        val d2 = dx * dx + dy * dy + dz * dz
        val m = maxDistance[i]
        if (invMass[i] != 0f && d2 > m * m) {
            val s = m / sqrt(d2)
            x[o] = target[o] + dx * s; x[o + 1] = target[o + 1] + dy * s; x[o + 2] = target[o + 2] + dz * s
        }
    }
}

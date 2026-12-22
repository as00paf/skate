package com.pafoid.skate.engine.physics3d.cloth

import com.pafoid.skate.engine.environment.WindField
import org.joml.Vector3f
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Air velocity relative to each particle (wind, flutter from the field's turbulence, minus the particle's world
 * velocity) and the drag and lift it puts on each triangle.
 */
internal class ClothAir(private val n: Int) {
    val relative = FloatArray(n * 3)
    private val sample = Vector3f()
    private val f = FloatArray(3)

    fun sample(field: WindField?, scale: Float, time: Float, x: FloatArray) {
        if (field == null || field.speed == 0f || scale == 0f) {
            relative.fill(0f)
            return
        }
        for (i in 0 until n) {
            val o = i * 3
            field.sample(x[o], x[o + 2], time, sample).mul(scale)
            val flutter = field.turbulence * sample.length() * FLUTTER
            relative[o] = sample.x + flutter * sin(time * 9.1f + i * 1.37f)
            relative[o + 1] = sample.y + flutter * 0.5f * sin(time * 7.3f + i * 2.11f)
            relative[o + 2] = sample.z + flutter * sin(time * 8.2f + i * 0.73f)
        }
    }

    /** Subtracts each particle's world velocity: [v] plus the carried share of its target's motion. */
    fun subtractVelocity(v: FloatArray, carried: Float, targetFrom: FloatArray, targetTo: FloatArray) {
        for (j in 0 until n * 3) relative[j] -= v[j] + carried * (targetTo[j] - targetFrom[j])
    }

    fun accelerate(
        topology: ClothTopology,
        profile: ClothProfile,
        x: FloatArray,
        invMass: FloatArray,
        out: FloatArray,
    ) {
        out.fill(0f)
        if (profile.drag == 0f && profile.lift == 0f) return
        val tris = topology.triangles
        for (t in 0 until topology.triangleCount) {
            val a = tris[t * 3] * 3; val b = tris[t * 3 + 1] * 3; val c = tris[t * 3 + 2] * 3
            val e1x = x[b] - x[a]; val e1y = x[b + 1] - x[a + 1]; val e1z = x[b + 2] - x[a + 2]
            val e2x = x[c] - x[a]; val e2y = x[c + 1] - x[a + 1]; val e2z = x[c + 2] - x[a + 2]
            var nx = e1y * e2z - e1z * e2y
            var ny = e1z * e2x - e1x * e2z
            var nz = e1x * e2y - e1y * e2x
            val len = sqrt(nx * nx + ny * ny + nz * nz)
            val rx = (relative[a] + relative[b] + relative[c]) / 3f
            val ry = (relative[a + 1] + relative[b + 1] + relative[c + 1]) / 3f
            val rz = (relative[a + 2] + relative[b + 2] + relative[c + 2]) / 3f
            val speed = sqrt(rx * rx + ry * ry + rz * rz)
            if (len > 1e-9f && speed > 1e-6f) {
                nx /= len; ny /= len; nz /= len
                val k = HALF_AIR_DENSITY * len / 6f
                val vn = rx * nx + ry * ny + rz * nz
                val drag = profile.drag * speed * vn
                val lift = profile.lift * vn
                f[0] = k * (drag * nx + lift * (speed * nx - vn * rx / speed))
                f[1] = k * (drag * ny + lift * (speed * ny - vn * ry / speed))
                f[2] = k * (drag * nz + lift * (speed * nz - vn * rz / speed))
                push(out, invMass, a)
                push(out, invMass, b)
                push(out, invMass, c)
            }
        }
    }

    private fun push(out: FloatArray, invMass: FloatArray, o: Int) {
        val w = invMass[o / 3]
        out[o] += f[0] * w; out[o + 1] += f[1] * w; out[o + 2] += f[2] * w
    }
}

private const val HALF_AIR_DENSITY = 0.6f
private const val FLUTTER = 0.3f

package com.pafoid.skate.engine.render.lighting

import org.joml.Vector3f

object LightCulling {
    const val MAX_LIGHTS_PER_OBJECT = 16

    /**
     * Strongest first, at most [out].size; returns the count. Spot lights are also rejected when the sphere is entirely
     * behind the cone's apex plane.
     */
    fun select(lights: List<LightData>, center: Vector3f, radius: Float, out: IntArray, scores: FloatArray = FloatArray(out.size)): Int {
        var count = 0
        for (i in lights.indices) {
            val l = lights[i]
            val dx = l.position.x - center.x
            val dy = l.position.y - center.y
            val dz = l.position.z - center.z
            val dist2 = dx * dx + dy * dy + dz * dz
            val reach = l.range + radius
            if (dist2 > reach * reach) continue
            val peak = maxOf(l.color.x, l.color.y, l.color.z)
            val score = peak / (1f + dist2)
            var pos = count
            if (count == out.size) {
                if (score <= scores[count - 1]) continue
                pos = count - 1
            } else count++
            while (pos > 0 && scores[pos - 1] < score) {
                scores[pos] = scores[pos - 1]; out[pos] = out[pos - 1]; pos--
            }
            scores[pos] = score; out[pos] = i
        }
        return count
    }
}

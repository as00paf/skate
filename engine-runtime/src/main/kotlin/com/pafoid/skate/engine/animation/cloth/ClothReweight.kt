package com.pafoid.skate.engine.animation.cloth

import com.pafoid.skate.engine.animation.retarget.JointRemap
import com.pafoid.skate.engine.assets.data.models.MeshPart
import kotlin.math.sqrt

/**
 * Moves each free vertex's cloth share from its body bones to its nearest particles, then prunes to four influences.
 * Until the palette order is known a particle is stored as a negative joint ([jointOf]).
 */
internal class ClothReweight(private val proxy: ClothProxy) {
    private val nearest = IntArray(minOf(NEIGHBOURS + 1, proxy.particleCount))
    private val distance = FloatArray(nearest.size)
    private val share = FloatArray(NEIGHBOURS)
    private val influences = Influences(JointRemap.SLOTS + NEIGHBOURS)

    /** [joints] are the wearer's bone indices, one array per part. */
    fun apply(parts: List<MeshPart>, joints: List<IntArray>, region: ClothRegion): List<SkinWeights> {
        val out = parts.mapIndexed { p, part -> SkinWeights(joints[p].copyOf(), part.weights.copyOf()) }
        region.forEachFree { p, v -> reweight(out[p], v, region.weights[p][v], parts[p].vertices) }
        return out
    }

    private fun reweight(skin: SkinWeights, vertex: Int, cloth: Float, xyz: FloatArray) {
        val slots = vertex * JointRemap.SLOTS until (vertex + 1) * JointRemap.SLOTS
        var body = 0f
        for (k in slots) body += skin.weights[k]
        influences.clear()
        if (body > 0f) for (k in slots) influences.add(skin.joints[k], skin.weights[k] / body * (1f - cloth))
        val count = shares(xyz[vertex * 3], xyz[vertex * 3 + 1], xyz[vertex * 3 + 2])
        for (k in 0 until count) influences.add(jointOf(nearest[k]), share[k] * cloth)
        influences.write(skin.joints, skin.weights, slots.first)
    }

    /**
     * Inverse distance, less that of the next particle out, so a particle's share fades to zero before another takes
     * its place and neighbouring vertices never jump.
     */
    private fun shares(x: Float, y: Float, z: Float): Int {
        findNearest(x, y, z)
        val count = minOf(NEIGHBOURS, nearest.size)
        val cutoff = if (nearest.size > NEIGHBOURS) 1f / distance[NEIGHBOURS] else 0f
        var sum = 0f
        for (k in 0 until count) {
            share[k] = 1f / distance[k] - cutoff
            sum += share[k]
        }
        if (sum <= 0f) share.fill(1f / count) else for (k in 0 until count) share[k] /= sum
        return count
    }

    private fun findNearest(x: Float, y: Float, z: Float) {
        distance.fill(Float.MAX_VALUE)
        for (i in 0 until proxy.particleCount) {
            val dx = proxy.positions[i * 3] - x
            val dy = proxy.positions[i * 3 + 1] - y
            val dz = proxy.positions[i * 3 + 2] - z
            val d = sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(MIN_DISTANCE)
            var k = nearest.size
            while (k > 0 && distance[k - 1] > d) k--
            if (k < nearest.size) {
                distance.copyInto(distance, k + 1, k, nearest.size - 1)
                nearest.copyInto(nearest, k + 1, k, nearest.size - 1)
                distance[k] = d
                nearest[k] = i
            }
        }
    }

    companion object {
        private const val NEIGHBOURS = 4
        private const val MIN_DISTANCE = 1e-5f

        fun jointOf(particle: Int): Int = -1 - particle

        fun particleOf(joint: Int): Int = -1 - joint
    }
}

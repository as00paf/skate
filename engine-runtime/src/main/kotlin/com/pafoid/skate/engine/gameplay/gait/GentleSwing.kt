package com.pafoid.skate.engine.gameplay.gait

/**
 * Takes the jerks out of the way a foot swings between two stances: of the ways that stay near the given one, the one
 * with the least acceleration. [times] has two keys of the stance at either end, which stay as they are.
 */
internal class GentleSwing(private val times: FloatArray) {
    private val size = times.size

    fun smooth(values: FloatArray): FloatArray {
        val change = FloatArray(size)
        val rest = pull(values).also { all -> all.indices.forEach { all[it] = -all[it] } }
        val way = rest.copyOf()
        var left = dot(rest, rest)
        val enough = left * ENOUGH
        var round = 0
        while (left > enough && round++ < MOST_ROUNDS) {
            val turned = pull(way)
            for (i in turned.indices) turned[i] += way[i] * HOLD
            val step = left / dot(way, turned)
            for (i in change.indices) {
                change[i] += step * way[i]
                rest[i] -= step * turned[i]
            }
            val next = dot(rest, rest)
            for (i in way.indices) way[i] = rest[i] + next / left * way[i]
            left = next
        }
        return FloatArray(size) { values[it] + change[it] }
    }

    /** How the sum of the squared accelerations grows with each free value, halved. */
    private fun pull(values: FloatArray): FloatArray {
        val pull = FloatArray(size)
        for (i in 1 until size - 1) {
            val before = 2f / ((times[i] - times[i - 1]) * (times[i + 1] - times[i - 1]))
            val after = 2f / ((times[i + 1] - times[i]) * (times[i + 1] - times[i - 1]))
            val bend = values[i - 1] * before - values[i] * (before + after) + values[i + 1] * after
            pull[i - 1] += bend * before
            pull[i] -= bend * (before + after)
            pull[i + 1] += bend * after
        }
        for (i in 0 until FIXED) {
            pull[i] = 0f
            pull[size - 1 - i] = 0f
        }
        return pull
    }

    private fun dot(a: FloatArray, b: FloatArray): Float {
        var sum = 0f
        for (i in a.indices) sum += a[i] * b[i]
        return sum
    }

    companion object {
        /** Keys at either end that stay. */
        const val FIXED = 2

        /** 1/s⁴: jerks much shorter than 0.04 s go. */
        private const val HOLD = 1f / (0.04f * 0.04f * 0.04f * 0.04f)
        private const val ENOUGH = 1e-7f
        private const val MOST_ROUNDS = 200
    }
}

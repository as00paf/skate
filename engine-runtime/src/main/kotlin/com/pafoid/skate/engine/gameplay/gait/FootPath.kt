package com.pafoid.skate.engine.gameplay.gait

import com.pafoid.skate.engine.animation.MotionWarp
import com.pafoid.skate.engine.gameplay.gait.GaitClip.Companion.KEYS

/** When each key shows, in seconds; steps go quicker while a foot is planted, as a runner's do. */
internal class GaitTiming(private val keys: FloatArray) {
    val duration: Float get() = keys[KEYS]

    /** [key] may be past the end: the clip goes round. */
    fun at(key: Int): Float = keys[Math.floorMod(key, KEYS)] + Math.floorDiv(key, KEYS) * duration

    /** Of a moment of the original clip, 0..1. */
    fun atShare(share: Float): Float {
        val place = share.coerceIn(0f, 1f) * KEYS
        val key = place.toInt().coerceAtMost(KEYS - 1)
        return at(key) + (at(key + 1) - at(key)) * (place - key)
    }

    companion object {
        private const val QUICKER = 0.6f
        private const val SMOOTH = 0.04f * KEYS

        fun of(duration: Float, stances: List<Stance>): GaitTiming {
            val planted = FloatArray(KEYS) { key -> stances.count { it.holds(key) }.toFloat() }
            val mean = planted.average().toFloat()
            val shares = smoothedRound(FloatArray(KEYS) { 1f - QUICKER * (planted[it] - mean) }, SMOOTH)
            val each = duration / shares.sum()
            val keys = FloatArray(KEYS + 1)
            for (key in 0 until KEYS) {
                keys[key + 1] = keys[key] + each * (shares[key] + shares[(key + 1) % KEYS]) / 2f
            }
            return GaitTiming(keys)
        }
    }
}

/** What is added to a foot of the clip, by key: metres along the way, to its side, and up. */
internal class FootPath(val along: FloatArray, val aside: FloatArray, val up: FloatArray)

/** Keeps a planted foot where it came down and brings it forward again without a jerk. */
internal class FootPathBuilder(
    private val leg: GaitLeg,
    private val stance: Stance,
    private val timing: GaitTiming,
) {
    private val edge = (stance.keys / EDGE_SHARE).coerceAtLeast(2)

    /** What makes up for the [slips] of the clip and a body that moves at [speed], without a shift. */
    fun planted(slips: FloatArray, keySeconds: Float, speed: Float): FloatArray {
        val along = FloatArray(stance.keys + 1)
        for (i in 1..stance.keys) {
            val key = stance.first + i
            val slipped = (slips[Math.floorMod(key - 1, KEYS)] + slips[Math.floorMod(key, KEYS)]) / 2f * keySeconds
            along[i] = along[i - 1] - speed * (timing.at(key) - timing.at(key - 1)) - slipped
        }
        val middle = along[along.size / 2]
        return FloatArray(along.size) { along[it] - middle }
    }

    /** [shift] centres the foot under the body. */
    fun whole(planted: FloatArray, aside: FloatArray, shift: Float): FootPath =
        FootPath(swung(FloatArray(planted.size) { planted[it] + shift }), swung(aside), raised())

    private fun swung(planted: FloatArray): FloatArray {
        val lifts = timing.at(stance.last)
        val whole = timing.at(stance.first + KEYS) - lifts
        val off = Bridge(planted.last(), endSpeed(planted), planted.first(), startSpeed(planted))
        return byKey { i, time -> if (i <= stance.keys) planted[i] else off.at(time - lifts, whole) }
    }

    private fun raised(): FloatArray {
        val raised = FloatArray(stance.keys + 1) {
            CLEARANCE + landing(it) - leg.lowest[Math.floorMod(stance.first + it, KEYS)]
        }
        val lifts = timing.at(stance.last)
        val half = (timing.at(stance.first + KEYS) - lifts) / 2f
        val rise = Bridge(raised.last(), endSpeed(raised), SWINGS_OVER, 0f)
        val fall = Bridge(SWINGS_OVER, 0f, raised.first(), startSpeed(raised))
        return byKey { i, at ->
            val time = at - lifts
            when {
                i <= stance.keys -> raised[i]
                time < half -> rise.at(time, half)
                else -> fall.at(time - half, half)
            }
        }
    }

    /** [value] gets the keys since the foot came down, and the moment. */
    private fun byKey(value: (Int, Float) -> Float): FloatArray {
        val values = FloatArray(KEYS)
        for (i in 0 until KEYS) values[Math.floorMod(stance.first + i, KEYS)] = value(i, timing.at(stance.first + i))
        return values
    }

    /** Metres over the ground [i] keys into the stance: the foot goes with the ground before it touches it. */
    private fun landing(i: Int): Float =
        SWINGS_OVER * (1f - MotionWarp.ease(minOf(i, stance.keys - i).toFloat() / LANDS))

    private fun startSpeed(values: FloatArray): Float =
        (values[edge] - values[0]) / (timing.at(stance.first + edge) - timing.at(stance.first))

    private fun endSpeed(values: FloatArray): Float =
        (values.last() - values[values.size - 1 - edge]) / (timing.at(stance.last) - timing.at(stance.last - edge))

    private companion object {
        const val EDGE_SHARE = 12

        /** Metres under the sole, so that no lift out of the ground is asked for. */
        const val CLEARANCE = 0.01f

        /** Metres more for a foot that is not planted. */
        const val SWINGS_OVER = 0.015f

        /** Keys. */
        const val LANDS = 3
    }
}

/** From one value and speed to another, without acceleration at either end. */
private class Bridge(private val from: Float, private val out: Float, private val to: Float, private val into: Float) {
    fun at(time: Float, length: Float): Float {
        val t = (time / length).coerceIn(0f, 1f)
        val gap = to - from
        val a = out * length
        val b = into * length
        val cubic = 10f * gap - 6f * a - 4f * b
        val quartic = -15f * gap + 8f * a + 7f * b
        val quintic = 6f * gap - 3f * (a + b)
        return from + t * (a + t * t * (cubic + t * (quartic + t * quintic)))
    }
}

package com.pafoid.skate.engine.gameplay.gait

import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.gameplay.gait.GaitClip.Companion.KEYS
import com.pafoid.skate.engine.gameplay.ik.FootIkLegs
import com.pafoid.skate.engine.gameplay.ik.LegIk
import com.pafoid.skate.engine.utils.WORLD_UP
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * A walk or run [clip] made to cover the ground at a given speed, so that a planted foot stands still on it: what
 * is missing comes from quicker and from longer steps, about half each.
 */
class StrideFit private constructor(
    val clip: Animation,
    /** Steps of one foot after the other, per second. */
    val stepsPerSecond: Float,
    /** Metres from one foot to the other. */
    val stepLength: Float,
) {
    companion object {
        /** [speed] is in model units per second. Null for a clip that does not step with two feet on its own floor. */
        fun of(clip: Animation, skeleton: Skeleton, speed: Float): StrideFit? {
            val wanted = LegIk.humanoid()
            val legs = wanted.mapNotNull { FootIkLegs.resolve(it, skeleton) }
            val moves = speed > 0f && clip.duration > 0f && clip.channels.isNotEmpty()
            if (!moves || legs.size < wanted.size) return null
            return Stride.of(GaitClip(clip, skeleton), legs, speed)?.fitted()?.let { fitted ->
                StrideFit(fitted, legs.size / fitted.duration, speed * fitted.duration / legs.size)
            }
        }
    }
}

private class Stride(
    private val gait: GaitClip,
    private val legs: List<GaitLeg>,
    private val way: Vector3f,
    private val pace: Float,
    private val speed: Float,
) {
    private val side = Vector3f(WORLD_UP).cross(way)
    private val length = legs.minOf { it.length }
    private val duration = gait.clip.duration * pace / speed * stretch()
    private val keySeconds = gait.clip.duration / KEYS

    private class Plan(
        val timing: GaitTiming, val stances: List<Stance>, val paths: List<FootPath>, val drop: FloatArray,
    )

    /** How much longer the steps are. */
    private fun stretch(): Float = (speed / pace).pow(LONGER).coerceIn(1f / MOST_STRETCH, MOST_STRETCH)

    fun fitted(): Animation? {
        val stances = legs.mapNotNull { it.stance(way, pace) }
        val steps = stances.size == legs.size && legs.zip(stances).all { (leg, stance) -> stepsOnFloor(leg, stance) }
        return if (steps) write(plan(stances)) else null
    }

    private fun stepsOnFloor(leg: GaitLeg, stance: Stance): Boolean =
        stance.keys >= LEAST_STANCE * KEYS && stance.keys < MOST_STANCE * KEYS &&
            abs(leg.lowest[(stance.first + stance.last) / 2 % KEYS]) <= length * FLOATS

    private fun write(plan: Plan): Animation {
        val steps = legs.indices.map { steps(legs[it], plan.stances[it], plan.paths[it], plan.timing, plan.drop) }
        val longer = speed * plan.timing.duration / (pace * gait.clip.duration)
        return StrideClip(gait, way, plan.timing, steps, plan.drop, longer).write()
    }

    /** A foot comes down later and leaves earlier until the legs reach that far. */
    private fun plan(widest: List<Stance>): Plan {
        val walks = widest.all { it.keys > KEYS / 2 }
        val least = (if (walks) WALK_STANCE else LEAST_STANCE) * KEYS
        var stances = widest
        var plan = planOf(stances)
        while (plan.drop.max() > length * EASY_DROP && stances.all { it.keys - 2 >= least }) {
            stances = stances.map { Stance(it.first + 1, it.last - 1) }
            plan = planOf(stances)
        }
        return plan
    }

    private fun planOf(stances: List<Stance>): Plan {
        val timing = GaitTiming.of(duration, stances)
        val drop = FloatArray(KEYS)
        val paths = legs.zip(stances).map { (leg, stance) ->
            val builder = FootPathBuilder(leg, stance, timing)
            val planted = builder.planted(leg.slipAlong(way), keySeconds, speed)
            val aside = builder.planted(leg.slipAlong(side), keySeconds, 0f)
            val tries = (-SHIFTS..SHIFTS).map { builder.whole(planted, aside, it * length * SHIFT_STEP) }
            tries.minBy { path -> (0..stance.keys).maxOf { dropFor(leg, path, stance.first + it) } }.also { path ->
                for (i in 0..stance.keys) {
                    val key = (stance.first + i) % KEYS
                    drop[key] = maxOf(drop[key], dropFor(leg, path, key))
                }
            }
        }
        val reach = (2f * DROP_SMOOTH * KEYS).toInt()
        val spread = FloatArray(KEYS) { key -> (-reach..reach).maxOf { drop[Math.floorMod(key + it, KEYS)] } }
        return Plan(timing, stances, paths, smoothedRound(spread, DROP_SMOOTH * KEYS))
    }

    private fun target(leg: GaitLeg, path: FootPath, key: Int): Vector3f =
        Vector3f(leg.ankles[key]).fma(path.along[key], way).fma(path.aside[key], side).add(0f, path.up[key], 0f)

    /** How far the hips have to come down for the foot to get to its place. */
    private fun dropFor(leg: GaitLeg, path: FootPath, at: Int): Float {
        val key = Math.floorMod(at, KEYS)
        val toFoot = target(leg, path, key).sub(leg.hips[key])
        val reach = leg.length * REACH
        val aside = toFoot.x * toFoot.x + toFoot.z * toFoot.z
        return (-toFoot.y - sqrt((reach * reach - aside).coerceAtLeast(0f))).coerceAtLeast(0f)
    }

    /** Where a foot is by key; its swing is smoothed. */
    private fun steps(leg: GaitLeg, stance: Stance, path: FootPath, timing: GaitTiming, drop: FloatArray): Steps {
        val ankles = List(KEYS) { key ->
            val hip = Vector3f(leg.hips[key]).add(0f, -drop[key], 0f)
            val toFoot = target(leg, path, key).sub(hip)
            val share = toFoot.length() / leg.length
            toFoot.mul(LegReach.reached(share, stance.away(key)) * LegReach.folded(share)).add(hip)
        }
        val turns = List(KEYS) { Quaternionf(leg.turns[it]) }
        val swing = (stance.last - GentleSwing.FIXED + 1..stance.first + KEYS + GentleSwing.FIXED - 1).toList()
        val gentle = GentleSwing(FloatArray(swing.size) { timing.at(swing[it]) })
        fun smooth(read: (Int) -> Float, write: (Int, Float) -> Unit) {
            val values = gentle.smooth(FloatArray(swing.size) { read(swing[it] % KEYS) })
            swing.forEachIndexed { i, key -> write(key % KEYS, values[i]) }
        }
        for (axis in 0..2) smooth({ ankles[it][axis] }, { key, value -> ankles[key].setComponent(axis, value) })
        swing.zipWithNext { a, b -> if (turns[a % KEYS].dot(turns[b % KEYS]) < 0f) turns[b % KEYS].mul(-1f) }
        smooth({ turns[it].x }, { key, value -> turns[key].x = value })
        smooth({ turns[it].y }, { key, value -> turns[key].y = value })
        smooth({ turns[it].z }, { key, value -> turns[key].z = value })
        smooth({ turns[it].w }, { key, value -> turns[key].w = value })
        return Steps(leg, stance, ankles, turns.onEach { it.normalize() })
    }

    companion object {
        const val MOST_STRETCH = 1.6f

        /** Share of a higher speed that comes from longer steps, the rest from quicker ones. */
        const val LONGER = 0.54f

        /** Shares of the clip a foot is planted. */
        const val LEAST_STANCE = 0.22f
        const val WALK_STANCE = 0.55f
        const val MOST_STANCE = 0.9f

        /** Shares of the leg. */
        const val REACH = 0.97f
        const val EASY_DROP = 0.05f
        const val FLOATS = 0.15f
        const val SHIFT_STEP = 0.015f
        const val SHIFTS = 18

        /** Share of the clip. */
        const val DROP_SMOOTH = 0.03f

        fun of(gait: GaitClip, resolved: List<LegIk>, speed: Float): Stride? {
            val legs = resolved.map { GaitLeg(gait, it) }
            val push = legs.fold(Vector3f()) { sum, leg -> sum.add(leg.push()) }
            if (push.length() < legs[0].length) return null
            val way = push.normalize().negate()
            val paces = legs.mapNotNull { it.paceAlong(way) }
            return if (paces.size < legs.size) null else Stride(gait, legs, way, paces.average().toFloat(), speed)
        }
    }
}

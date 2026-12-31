package com.pafoid.skate.engine.gameplay.ik

import org.joml.Vector3f
import kotlin.math.abs
import kotlin.math.atan

/**
 * Keeps one animated foot out of the ground: pitches it toward the ground under its heel and toes as far as that
 * helps, then raises it by what is left. A foot above the ground is never moved, and one that was raised comes down no
 * faster than [FALL_SPEED].
 */
internal class FootLift {
    private val ground = SoleGround()

    /** Metres the ankle is raised. */
    var height = 0f
        private set

    /** Radians around [axis], toes up. */
    var pitch = 0f
        private set

    /** How much of the correction shows, 0..1. */
    var strength = 0f
        private set

    val axis: Vector3f get() = ground.axis

    /** The foot was seen clear of the ground in the last frame. */
    private var clear = false

    private val ankleBefore = Vector3f()
    private var shownY = 0f
    private var known = false

    val active: Boolean get() = strength > 0f && (height > 0f || abs(pitch) > 0f)

    fun reset() {
        height = 0f
        pitch = 0f
        strength = 0f
        clear = false
        known = false
    }

    /** A foot that is clear of the ground needs no fade: there is no correction to see yet. */
    fun fade(goal: Float, dt: Float, seconds: Float) {
        strength = if (clear && goal > strength) goal else FootPlacement.weightStep(strength, goal, dt, seconds)
        if (strength <= 0f) reset()
    }

    /** Call while [strength] is above 0; [place] fills in the sole's [points] of the animated pose. */
    fun step(ankle: Vector3f, points: Int, setting: LiftSetting, dt: Float, place: (List<SolePoint>) -> Unit) {
        ground.look(ankle, points, setting, place)
        pitch = FootPlacement.smooth(pitch, wantedPitch(ankle, setting.config.maxPitch), dt, PITCH_SECONDS)
        if (abs(pitch) < TINY) pitch = 0f
        val least = ground.deepest(ankle, pitch).coerceAtLeast(0f)
        val released = if (known) minOf(height, shownY - FALL_SPEED * dt - ankle.y) else 0f
        val early = if (known && dt > 0f) minOf(stepAhead(ankle, setting, dt), height + RISE_SPEED * dt) else 0f
        height = maxOf(least, released, early)
        if (height < TINY) height = 0f
        clear = height == 0f && pitch == 0f
        remember(ankle)
    }

    /** Instead of [step] while a move with its own pose takes over: the correction fades out, the ground adds none. */
    fun hold(ankle: Vector3f) = remember(ankle)

    private fun remember(ankle: Vector3f) {
        shownY = ankle.y + height
        ankleBefore.set(ankle)
        known = true
    }

    /** The smallest pitch that leaves the least to raise; the sole turns no further than flat on the ground. */
    private fun wantedPitch(ankle: Vector3f, most: Float): Float {
        if (ground.count < 2 || !ground.found || ground.deepest(ankle, 0f) <= 0f) return 0f
        val flat = ground.soleSlope()
        val deepestToe = (1 until ground.count).maxBy { ground.depth(it, ankle, 0f) }
        val down = (ground.slopeAt(0) - flat).coerceIn(-most, 0f)
        val up = (ground.slopeAt(deepestToe) - flat).coerceIn(0f, most)
        var angle = 0f
        repeat(PITCH_ROUNDS) { angle = (angle + pitchStep(ankle, angle)).coerceIn(down, up) }
        return angle
    }

    private fun pitchStep(ankle: Vector3f, angle: Float): Float {
        val heelReach = ground.reach(0, ankle, angle)
        if (heelReach > -SHORTEST) return 0f
        val heelDepth = ground.depth(0, ankle, angle)
        var toesFree = Float.NEGATIVE_INFINITY
        var together = Float.NEGATIVE_INFINITY
        for (i in 1 until ground.count) {
            val reach = ground.reach(i, ankle, angle).coerceAtLeast(SHORTEST)
            val deep = ground.depth(i, ankle, angle)
            toesFree = maxOf(toesFree, deep / reach)
            together = maxOf(together, (deep - heelDepth) / (reach - heelReach))
        }
        val heelFree = heelDepth / heelReach
        return if (toesFree <= heelFree) (-angle).coerceIn(toesFree, heelFree) else atan(together)
    }

    /** What a moving foot has to rise for the step it is about to cross; 0 on one slope. */
    private fun stepAhead(ankle: Vector3f, setting: LiftSetting, dt: Float): Float {
        val velocity = Vector3f(ankle).sub(ankleBefore).div(dt).sub(setting.groundVelocity)
        val ahead = Vector3f()
        val config = setting.config
        val moves = ground.found && FootPlacement.landingPoint(
            ground.tip, velocity, AHEAD_SECONDS, config.maxLookahead, config.swingSpeed, ahead,
        )
        val hit = if (moves) ground.under(ahead, setting) else null
        val step = hit?.let(ground::aboveTip) ?: 0f
        return if (hit == null || step < LOWEST_STEP) 0f else hit.point.y - ground.lowest
    }

    private companion object {
        const val PITCH_ROUNDS = 3
        const val TINY = 1e-3f

        /** m/s in the world. */
        const val FALL_SPEED = 4f
        const val RISE_SPEED = 4f

        /** Long enough to rise a stair at [RISE_SPEED]. */
        const val AHEAD_SECONDS = 0.05f
        const val PITCH_SECONDS = 0.04f
        const val SHORTEST = 0.01f
    }
}

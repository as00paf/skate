package com.pafoid.skate.engine.gameplay.ik

import com.pafoid.skate.engine.gameplay.ground.GroundMath
import org.joml.Vector3f
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.sqrt
import kotlin.math.withSign

/**
 * Keeps one animated foot out of the ground: pitches it toward the ground under its heel and toes as far as that
 * helps, then raises it by what is left. It starts to rise before the foot reaches a step, so the leg speeds up and
 * slows down by no more than [ACCELERATION]. A foot that stays above the ground is never moved.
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

    /** Its height is the one above the character. */
    private val ankleBefore = Vector3f()

    /** m/s of the animated ankle: over the ground, and up from the character. */
    private val velocity = Vector3f()

    /** m/s² the swing over the ground slows down by. */
    private var slowing = 0f
    private var known = false

    /** m/s of [height]. */
    private var speed = 0f

    /** m/s² that [speed] needs to clear the ground ahead in time; NaN when the foot is high enough already. */
    private var haste = Float.NaN

    val active: Boolean get() = strength > 0f && (height > 0f || abs(pitch) > 0f)

    fun reset() {
        height = 0f
        pitch = 0f
        strength = 0f
        speed = 0f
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
        watch(ankle, setting, dt)
        val sinking = -setting.rise(AHEAD_SECONDS / LOOKS)
        val sinks = ground.deepest(ankle, pitch, sinking).takeIf { height > 0f || it > SETTLING } ?: 0f
        val goal = maxOf(least, sinks, needAhead(setting))
        if (sinks > height) haste = faster(haste, gentle(sinks - height, speed, AHEAD_SECONDS / LOOKS))
        when {
            dt.isInfinite() -> height = least
            dt > 0f -> move(goal, least, dt)
            else -> height = maxOf(height, least)
        }
        if (height < TINY && speed <= 0f) {
            height = 0f
            speed = 0f
        }
        clear = height == 0f && pitch == 0f
    }

    /** Instead of [step] while a move with its own pose takes over: the correction fades out, the ground adds none. */
    fun hold() {
        known = false
        speed = 0f
    }

    private fun watch(ankle: Vector3f, setting: LiftSetting, dt: Float) {
        val now = Vector3f(ankle).sub(0f, setting.origin.y, 0f)
        val before = overGround(velocity)
        if (known && dt > 0f) {
            velocity.set(now).sub(ankleBefore).div(dt).sub(setting.groundVelocity.x(), 0f, setting.groundVelocity.z())
            slowing = if (before > 0f) ((before - overGround(velocity)) / dt).coerceAtLeast(0f) else 0f
        } else {
            velocity.zero()
            slowing = 0f
        }
        ankleBefore.set(now)
        known = true
    }

    /** Towards [goal] so that it stops there, but never under [least]. */
    private fun move(goal: Float, least: Float, dt: Float) {
        val gap = goal - height
        val most = if (gap > 0f) ACCELERATION else SINKING
        val change = most * dt
        val braking = sqrt(2f * most * abs(gap) + change * change / 4f) - change / 2f
        val wanted = minOf(braking, abs(gap) / dt, MAX_SPEED).withSign(gap)
        val faster = (wanted - speed).coerceIn(-change, change)
        speed += if (haste.isNaN()) faster else minOf(faster, maxOf(haste * dt, -change))
        val moved = height + speed * dt
        if (moved < least) speed = ((least - height) / dt).coerceIn(-MAX_SPEED, MAX_SPEED)
        height = maxOf(moved, least)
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

    /** What a moving foot has to be raised by to clear the ground it is about to cross. */
    private fun needAhead(setting: LiftSetting): Float {
        haste = Float.NaN
        if (!ground.found) return 0f
        var most = 0f
        for (i in 1..LOOKS) {
            val seconds = AHEAD_SECONDS * i / LOOKS
            val need = needIn(seconds, setting)
            if (need > height) haste = faster(haste, gentle(need - height, speed, seconds))
            most = maxOf(most, need)
        }
        return most
    }

    private fun needIn(seconds: Float, setting: LiftSetting): Float {
        val config = setting.config
        val ahead = Vector3f()
        val pace = overGround(velocity)
        val reached = (pace - slowing * seconds / 2f).coerceAtLeast(pace / 2f) * seconds
        val swings = FootPlacement.landingPoint(ground.tip, velocity, seconds, reached, config.swingSpeed, ahead)
        val hit = if (swings) ground.under(ahead, setting) else null
        val step = hit?.let(ground::aboveTip) ?: 0f
        if (hit == null) return 0f
        val sole = maxOf(ground.lowest + velocity.y * seconds / 2f, minOf(ground.lowest, setting.origin.y))
        val need = hit.point.y - sole - setting.rise(seconds)
        return if (height <= 0f && maxOf(step, need) < LOWEST_STEP) 0f else need
    }

    private companion object {
        const val PITCH_ROUNDS = 3
        const val TINY = 2e-3f

        /** Metres a body sinks as it comes to rest: no reason to start to raise a foot. */
        const val SETTLING = 5e-3f

        /** m/s, from the animated foot. */
        const val MAX_SPEED = 4f

        /** m/s². */
        const val ACCELERATION = 80f

        /** m/s² on the way down: the next step may already be near. */
        const val SINKING = 50f

        /** Long enough to rise a stair with [ACCELERATION], looked at in [LOOKS] places. */
        const val AHEAD_SECONDS = 0.2f
        const val LOOKS = 8
        const val PITCH_SECONDS = 0.04f
        const val SHORTEST = 0.01f

        /** The acceleration that the gentlest way over [gap] in [seconds] starts with, from [speed] to rest. */
        fun gentle(gap: Float, speed: Float, seconds: Float) = (6f * gap / seconds - 4f * speed) / seconds

        fun faster(haste: Float, other: Float) = if (haste.isNaN()) other else maxOf(haste, other)
    }
}

private fun overGround(velocity: Vector3f): Float = GroundMath.horizontalLength(velocity.x, velocity.z)

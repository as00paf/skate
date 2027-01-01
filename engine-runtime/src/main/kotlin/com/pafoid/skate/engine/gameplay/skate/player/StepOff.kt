package com.pafoid.skate.engine.gameplay.skate.player

import com.pafoid.skate.engine.gameplay.CharacterInput
import com.pafoid.skate.engine.gameplay.CharacterMotion
import com.pafoid.skate.engine.gameplay.skate.skateboard.PreferredStance
import org.joml.Vector3f
import kotlin.math.PI

/**
 * The step from the board to the ground at the toe side. The body goes there while the clip moves the feet, and keeps
 * the speed of the ride; the board rolls on without it. The distances and times are those of the step-off clips.
 */
class StepOff {
    private var time = Float.NaN
    private val travel = Vector3f()
    private val aside = Vector3f()
    private var heading = Float.NaN

    val active: Boolean get() = !time.isNaN()

    /** m/s over the ground. */
    var speed = 0f
        private set

    /** How far he is down from the board's height, 0 to 1. */
    val lowered: Float
        get() = (if (active) time / DOWN else 1f).coerceAtMost(1f).let { it * it * (3f - 2f * it) }

    /** [backward]: the body turns to where the board goes. */
    fun start(input: CharacterInput, stance: PreferredStance, backward: Boolean) {
        time = 0f
        travel.set(input.horizontalVelocity.x, 0f, input.horizontalVelocity.y)
        speed = travel.length()
        heading = if (backward) input.yaw + PI.toFloat() else Float.NaN
        val toes = if (stance == PreferredStance.GOOFY) 1f else -1f
        aside.set(toes, 0f, 0f).rotateY(input.yaw)
    }

    fun stop() {
        time = Float.NaN
        speed = 0f
    }

    /** False once he walks. */
    fun advance(dt: Float): Boolean {
        time += dt
        if (time >= SECONDS) stop()
        return active
    }

    fun motion(clip: String): CharacterMotion {
        val share = (time / ACROSS).coerceIn(0f, 1f)
        val step = ASIDE / ACROSS * 6f * share * (1f - share)
        return CharacterMotion(
            NAME,
            horizontalVelocity = Vector3f(aside).mul(step).add(travel),
            targetYaw = heading,
            snapYaw = true,
            animation = clip,
            animationTime = time,
        )
    }

    companion object {
        /** The key in the skater's `animations`. */
        const val NAME = "STEP_OFF"

        private const val SECONDS = 0.56f
        private const val ACROSS = 0.4f
        private const val DOWN = 0.3f

        /** Metres. */
        private const val ASIDE = 0.42f
    }
}

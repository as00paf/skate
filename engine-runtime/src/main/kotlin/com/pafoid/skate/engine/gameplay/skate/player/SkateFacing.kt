package com.pafoid.skate.engine.gameplay.skate.player

import com.pafoid.skate.engine.ecs.components.SkateStateComponent
import com.pafoid.skate.engine.gameplay.CharacterInput
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sign

/** Where a rider looks: the way he goes, and into a spin before the body gets there. */
class SkateFacing {
    /** 0: over the front of the board; 1: over the back, as in fakie. */
    var backward: Float = 0f
        private set

    /** How far the shoulders are ahead of the hips in a spin: 1 = to the left, -1 = to the right. */
    var spinLead: Float = 0f
        private set

    private var rode = false

    /** On foot it stays as it was when he left the board: the clip that took him off it still fades out. */
    fun update(s: SkateStateComponent, input: CharacterInput, mounted: Boolean, dt: Float) {
        if (!mounted) {
            if (s.bailing.active) backward = toward(backward, if (backward >= HALF) 1f else 0f, AIR_SECONDS, dt)
            spinLead = toward(spinLead, 0f, LEAD_SECONDS, dt)
            rode = false
            return
        }
        if (!rode) backward = 0f
        rode = true
        val airborne = s.state == SkateState.AIR
        val goal = cos(turnedAway(s, input))
        backward = toward(backward, (1f - goal) / 2f, if (airborne) AIR_SECONDS else GROUND_SECONDS, dt)
        spinLead = toward(spinLead, lead(s, input), LEAD_SECONDS, dt)
    }

    fun reset() {
        backward = 0f
        spinLead = 0f
        rode = false
    }

    /**
     * Radians between the front of the board and where he goes, a moment ahead while he spins. The clips of a
     * boardslide look that way themselves, and off one that went back first he keeps looking over his shoulder.
     */
    private fun turnedAway(s: SkateStateComponent, input: CharacterInput): Float {
        val slides = s.leavesSliding || s.state == SkateState.GRIND && s.grindType == GrindType.BOARDSLIDE ||
            s.slidesBackFirst && s.state == SkateState.AIR && s.previousState == SkateState.GRIND && !s.spinning
        val offTheGround = s.state == SkateState.AIR || s.state == SkateState.GRIND
        if (slides || !offTheGround || input.velocityYaw.isNaN()) return if (s.fakie) PI.toFloat() else 0f
        val ahead = if (s.state == SkateState.AIR) timeLeft(input).coerceAtMost(LOOK_AHEAD) else 0f
        val rate = if (s.spinning) s.tricks.spinTurnRate else 0f
        return input.yaw - s.move.x * rate * ahead - input.velocityYaw
    }

    /** He winds up against the spin in the crouch, leads it in the air, and is square again to land. */
    private fun lead(s: SkateStateComponent, input: CharacterInput): Float {
        val steer = s.move.x
        if (abs(steer) <= s.tricks.spinStickThreshold) return 0f
        return when {
            s.state == SkateState.AIR && s.spinning && timeLeft(input) > SQUARE_UP -> -sign(steer)
            s.state != SkateState.AIR && !s.crouchTime.isNaN() -> sign(steer) * WIND_UP
            else -> 0f
        }
    }

    private fun timeLeft(input: CharacterInput): Float =
        input.landingIn.takeIf { it.isFinite() }?.coerceAtLeast(0f) ?: Float.MAX_VALUE

    private fun toward(now: Float, goal: Float, seconds: Float, dt: Float): Float =
        goal + (now - goal) * exp(-dt / seconds)

    private companion object {
        const val HALF = 0.5f

        /** Seconds. */
        const val AIR_SECONDS = 0.07f
        const val GROUND_SECONDS = 0.2f
        const val LEAD_SECONDS = 0.1f
        const val LOOK_AHEAD = 0.12f
        const val SQUARE_UP = 0.15f

        const val WIND_UP = 0.7f
    }
}

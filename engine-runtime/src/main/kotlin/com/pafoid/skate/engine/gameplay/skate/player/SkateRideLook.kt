package com.pafoid.skate.engine.gameplay.skate.player

import com.pafoid.skate.engine.ecs.components.SkateStateComponent
import com.pafoid.skate.engine.gameplay.CharacterMotion
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.gameplay.skate.skateboard.PreferredStance
import kotlin.math.exp

/** Which clip shows how the skater rolls, and how fast it plays. */
internal object SkateRideLook {
    /**
     * In fakie the other foot goes in front. The mongo push and the foot brake have their own request, for a skater
     * whose `animations` name them.
     */
    fun of(s: SkateStateComponent, motion: CharacterMotion, speed: Float, mounted: Boolean): CharacterMotion {
        if (!mounted) return motion
        val inFront = s.intent.pushFoot?.let { it.isMongo(s.preferredStance) != s.fakie } == true
        val mongo = s.state == SkateState.PUSH && inFront
        val own = when {
            mongo -> MONGO
            s.state == SkateState.RIDE && s.brakeHeld -> BRAKE
            else -> null
        }?.let { name -> s.animations[name]?.let { motion.copy(state = name, animation = it) } }
        return (own ?: motion).copy(otherRates = pushRates(s, speed))
    }

    /** Also of the push that starts from standing, a state of the controller named like the push with [START] added. */
    private fun pushRates(s: SkateStateComponent, speed: Float): Map<String, Float> {
        val rolling = (speed / CLIP_SPEED).coerceIn(SLOWEST, FASTEST)
        val starting = (speed / START_SPEED).coerceIn(1f, FASTEST)
        return listOfNotNull(s.animations[SkateState.PUSH.name], s.animations[MONGO])
            .flatMap { listOf(it to rolling, it + START to starting) }.toMap()
    }

    /** Leans him by the sideways pull of the turn. */
    fun carve(s: SkateStateComponent, speed: Float, dt: Float) {
        val ride = s.ride
        val rate = MotionMath.lerpClamped(speed, ride.slowSpeed, ride.fastSpeed, ride.turnRateSlow, ride.turnRateFast)
        val toes = if ((s.preferredStance == PreferredStance.GOOFY) != s.fakie) -1f else 1f
        val rolls = s.state == SkateState.RIDE || s.state == SkateState.PUSH
        val steer = s.move.x.takeIf { rolls && it.isFinite() } ?: 0f
        val goal = (toes * steer * rate * speed / FULL_CARVE).coerceIn(-1f, 1f)
        val keep = exp(-dt / CARVE_SECONDS)
        s.carveLead = goal + (s.carveLead - goal) * keep
        s.carve = s.carveLead + (s.carve - s.carveLead) * keep
    }

    private const val MONGO = "PUSH_MONGO"
    private const val BRAKE = "BRAKE"

    /** m/s the push clips are made for. */
    private const val CLIP_SPEED = 3.75f
    private const val START_SPEED = 2.1f
    private const val START = "_start"
    private const val SLOWEST = 0.8f
    private const val FASTEST = 1.35f

    /** m/s² that lean him all the way. */
    private const val FULL_CARVE = 6f
    private const val CARVE_SECONDS = 0.1f
}

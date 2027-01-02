package com.pafoid.skate.engine.gameplay.skate.player

import com.pafoid.skate.engine.ecs.components.RagdollComponent
import com.pafoid.skate.engine.gameplay.MountLaunch
import com.pafoid.skate.engine.physics3d.ragdoll.RagdollBuilder
import org.joml.Vector3f
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.sign

/** [speed] over the ground and [impact] down, in m/s. */
internal fun BailCause.falls(speed: Float, impact: Float, tuning: BailTuning): Boolean = when (this) {
    BailCause.LANDED_HARD, BailCause.KNOCKED_OFF -> true
    BailCause.LANDED_SIDEWAYS, BailCause.HELD_ON -> speed >= tuning.sidewaysFallSpeed || impact >= tuning.fallImpact
    BailCause.TRICK_MISSED -> speed >= tuning.fallSpeed || impact >= tuning.fallImpact
    BailCause.FELL_BACK, BailCause.FELL_FORWARD -> speed >= tuning.fallSpeed
    BailCause.STALLED -> false
}

/** What the board does in a bail on the [way] he goes; [side] as in [Bail.side]. */
internal class BailLaunch(
    private val cause: BailCause, private val way: Vector3f, private val speed: Float, private val side: Float,
    private val rollsAtMost: Float,
) {
    /** Away from him: past him, out to his heel side, or back out when it stops across his way. */
    fun board(boardYaw: Float, goofy: Boolean): MountLaunch {
        val heels = Vector3f(if (goofy) -1f else 1f, 0f, 0f).rotateY(boardYaw)
        fun go(along: Float, out: Float, up: Float = 0f) =
            Vector3f(way).mul(along).add(heels.x * out, up, heels.z * out)

        fun launch(velocity: Vector3f, spin: Vector3f) = MountLaunch(velocity, spin, rollsAtMost)

        fun roll(spin: Float, turn: Float) = Vector3f(way).mul(spin).add(0f, turn, 0f)
        return when {
            cause == BailCause.FELL_BACK -> launch(go(speed + 2.2f, 0.9f), roll(0f, 1.5f))
            cause == BailCause.FELL_FORWARD -> launch(go(speed * 0.3f - 1f, 1.2f), roll(0f, -1.5f))
            abs(side) > HALF ->
                launch(go((speed * 0.35f - 1.7f).coerceAtMost(-1f), 0f, 0.3f), roll(0f, 2.5f * sign(side)))
            cause == BailCause.LANDED_HARD -> launch(go(speed + 1.5f, 1.5f, 1.2f), roll(5f, 2f))
            cause == BailCause.TRICK_MISSED -> launch(go(speed, 1.6f, 0.8f), roll(-4f, 1.5f))
            else -> launch(go(speed, 1.5f), roll(0f, 1f))
        }
    }

    private companion object {
        const val HALF = 0.5f
    }
}

/** [yaw]: where his head is on his belly, and his feet on his back; a get-up clip starts that way. */
internal class Lying(val onHisBack: Boolean, val yaw: Float)

internal fun RagdollComponent.liesAlong(): Lying? {
    fun way(from: String, to: String) = placeOf(from)?.let { placeOf(to)?.sub(it) }
    val up = way("Hips", "Spine2")
    val left = way("RightUpLeg", "LeftUpLeg")
    if (up == null || left == null) return null
    val onHisBack = left.cross(up).y > 0f
    if (onHisBack) up.negate()
    return Lying(onHisBack, atan2(up.x, up.z))
}

internal fun RagdollComponent.bone(name: String) =
    boneBodies.entries.firstOrNull { RagdollBuilder.baseName(it.key) == name }?.value

internal fun RagdollComponent.placeOf(name: String): Vector3f? = bone(name)?.getLocation(Vector3f())

internal fun ease(share: Float): Float = share.coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }

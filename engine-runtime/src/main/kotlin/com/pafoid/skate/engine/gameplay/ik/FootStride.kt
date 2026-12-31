package com.pafoid.skate.engine.gameplay.ik

import com.pafoid.skate.engine.animation.MotionWarp
import org.joml.Matrix4f
import org.joml.Vector3f

/** Clip seconds: the foot leaves the deck, stands on the ground, leaves it, and is back. */
class StrideTimes(val stepOff: Float, val plant: Float, val toeOff: Float, val stepOn: Float)

/** The character's [world] matrix, the [up] of the board in model space, and the seconds of this frame. */
class StrideFrame(val world: Matrix4f, val up: Vector3f, val dt: Float)

/**
 * Keeps a pushing foot still on the ground whatever the speed of the board: a clip is made for one speed. The foot
 * comes down where half of the difference is ahead of the clip's spot and half behind it, and is back in its clip when
 * it is back on the deck.
 */
class FootStride {
    /** Model space. */
    val offset = Vector3f()
    private val anchor = Vector3f()
    private val released = Vector3f()

    /** The foot stands on the ground. */
    var held = false
        private set

    /** It has pushed and goes back to the deck. */
    var leaving = false
        private set

    /** No push plays. */
    fun rest(dt: Float) {
        leaving = false
        held = false
        approach(ZERO, dt)
    }

    /**
     * At [time] of the clip the ball of the foot is at [ball] (model space, without [offset]). [half] is half of what
     * the ground moves more than the clip's foot while the foot is down.
     */
    fun step(time: Float, times: StrideTimes, ball: Vector3f, half: Vector3f, frame: StrideFrame) {
        leaving = time >= times.toeOff
        when {
            time < times.stepOff || time >= times.stepOn -> rest(frame.dt)
            time < times.plant -> {
                held = false
                approach(Vector3f(half).mul(share(time, times.stepOff, times.plant)), frame.dt)
            }
            time < times.toeOff -> stand(ball, frame.up, frame.world)
            else -> {
                held = false
                offset.set(released).mul(1f - share(time, times.toeOff, times.stepOn))
            }
        }
    }

    private fun stand(ball: Vector3f, up: Vector3f, world: Matrix4f) {
        if (!held) world.transformPosition(Vector3f(ball).add(offset), anchor)
        held = true
        Matrix4f(world).invert().transformPosition(anchor, offset).sub(ball)
        offset.fma(-offset.dot(up), up)
        if (offset.length() > MAX_OFFSET) offset.normalize(MAX_OFFSET)
        released.set(offset)
    }

    private fun approach(goal: Vector3f, dt: Float) {
        val gap = Vector3f(goal).sub(offset)
        val step = SPEED * dt
        if (gap.length() <= step) offset.set(goal) else offset.add(gap.normalize(step))
    }

    private fun share(time: Float, from: Float, to: Float): Float =
        MotionWarp.ease(((time - from) / (to - from)).coerceIn(0f, 1f))

    private companion object {
        val ZERO = Vector3f()

        /** m/s. */
        const val SPEED = 4f

        /** Metres; a leg reaches no further. */
        const val MAX_OFFSET = 0.45f
    }
}

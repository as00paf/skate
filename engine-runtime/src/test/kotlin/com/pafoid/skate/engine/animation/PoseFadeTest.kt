package com.pafoid.skate.engine.animation

import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs
import kotlin.math.asin

class PoseFadeTest {
    private val fade = PoseFade(1)
    private val pose = arrayOf(Matrix4f())
    private var left = 0f
    private var time = 0f

    /** Turns at [speed] radians a second from [angle], [side] metres off. */
    private inner class Clip(val angle: Float, val speed: Float, val side: Float) {
        fun at(t: Float): Matrix4f = Matrix4f().translation(side, 0f, 0f).rotateX(angle + speed * t)
    }

    private fun Matrix4f.angleTo(other: Matrix4f): Float {
        val turn = getNormalizedRotation(Quaternionf()).conjugate()
        return turn.mul(other.getNormalizedRotation(Quaternionf())).normalize().let {
            2f * asin(Vector3f(it.x, it.y, it.z).length().coerceAtMost(1f))
        }
    }

    private fun play(clip: Clip, frames: Int, blend: Float? = null): List<Matrix4f> {
        if (blend != null) {
            left = blend
            time = 0f
            fade.start()
        }
        return List(frames) {
            time += DT
            left = maxOf(0f, left - DT)
            pose[0].set(clip.at(time))
            fade.show(pose, clip, DT, left)
            Matrix4f(pose[0])
        }
    }

    private fun assertSteady(frames: List<Matrix4f>) = frames.windowed(3).forEachIndexed { i, (a, b, c) ->
        val first = a.angleTo(b)
        val second = b.angleTo(c)
        assertTrue(abs(second - first) < 0.15f, "frame $i turns by $first, then $second")
        val change = c.m30() - 2 * b.m30() + a.m30()
        assertTrue(abs(change) < 0.05f, "frame $i moves by ${b.m30() - a.m30()}, then ${c.m30() - b.m30()}")
    }

    @Test
    fun Fade_InterruptedTwice_NeverJumps_AndEndsOnTheClip() {
        val run = Clip(0f, 4f, 0f)
        val jump = Clip(1.5f, -3f, 0.6f)
        val grab = Clip(-1f, 0f, -0.5f)
        val shown = play(run, 10) + play(jump, 1, FADE) + play(grab, 5, FADE) + play(run, 30, FADE)
        assertSteady(shown)
        val end = shown.size - 30 + 22
        val own = run.at(23 * DT)
        assertEquals(0f, shown[end].angleTo(own), 1e-3f, "the last frame of the longest fade is the clip's own")
        assertEquals(0f, shown[end].m30(), 1e-5f)
    }

    @Test
    fun Fade_AfterACutOrAPause_DoesNotCarryASpeedThatWasNeverSeen() {
        val low = Clip(0f, 0f, 0f)
        val high = Clip(1f, 0f, 0.5f)
        play(low, 5)
        play(high, 1, 0f)
        val afterCut = play(low, 1, FADE).single()
        assertEquals(0.5f, afterCut.m30(), 1e-5f)

        val fast = Clip(0f, 6f, 0f)
        val paused = play(fast, 20).last()
        fade.hold()
        assertEquals(0f, play(low, 1, FADE).single().angleTo(paused), 1e-3f)
    }

    private companion object {
        const val DT = 1f / 60f
        const val FADE = 0.2f
    }
}

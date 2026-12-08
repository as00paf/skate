package com.pafoid.skate.engine.animation

import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.PI

/** ANI-47: the pure motion warp solver. */
class MotionWarpTest {
    /** 1 s straight walk along +Z, 2 m, sampled every 0.05 s. */
    private val path = (0..20).map { i -> WarpPoint(i * 0.05f, Vector3f(0f, 0f, i * 0.1f)) }
    private val land = WarpWindow("land", 0.2f, 0.8f)

    private fun assertPoint(expected: Vector3f, actual: WarpPoint, message: String = "") {
        assertEquals(expected.x, actual.position.x, 1e-4f, "x $message")
        assertEquals(expected.y, actual.position.y, 1e-4f, "y $message")
        assertEquals(expected.z, actual.position.z, 1e-4f, "z $message")
    }

    @Test
    fun WindowEnd_ReachesTheTarget_AndTheStartIsUntouched() {
        val target = WarpPoint(0.8f, Vector3f(0.2f, 0f, 1.8f))
        val warped = MotionWarp.solve(path, listOf(land), mapOf("land" to target))
        assertPoint(Vector3f(0f, 0f, 0.2f), MotionWarp.sample(warped, 0.1f), "before the window")
        assertPoint(Vector3f(0f, 0f, 0.4f), MotionWarp.sample(warped, 0.2f), "at its start")
        assertPoint(target.position, MotionWarp.sample(warped, 0.8f), "at its end")
        assertPoint(Vector3f(0.2f, 0f, 2.2f), MotionWarp.sample(warped, 1f), "after it, the clip carries on from the target")
        val mid = MotionWarp.sample(warped, 0.5f)
        assertEquals(0.1f, mid.position.x, 1e-4f, "smoothstep: half the correction half way")
    }

    @Test
    fun NoTarget_PlaysUnwarped() {
        assertEquals(path, MotionWarp.solve(path, listOf(land), emptyMap()))
        assertEquals(path, MotionWarp.solve(path, emptyList(), mapOf("land" to WarpPoint(0f, Vector3f(5f, 0f, 0f)))))
    }

    @Test
    fun ChainedWindows_EachLandsOnItsTarget() {
        val plant = WarpWindow("plant", 0.1f, 0.4f)
        val second = WarpWindow("land", 0.5f, 0.9f)
        val targets = mapOf("plant" to WarpPoint(0f, Vector3f(0.1f, 0f, 0.85f)), "land" to WarpPoint(0f, Vector3f(-0.1f, 0f, 1.9f)))
        val warped = MotionWarp.solve(path, listOf(second, plant), targets)
        assertPoint(targets.getValue("plant").position, MotionWarp.sample(warped, 0.4f))
        assertPoint(Vector3f(0.1f, 0f, 0.95f), MotionWarp.sample(warped, 0.45f), "between them: carried on from the first target")
        assertPoint(targets.getValue("land").position, MotionWarp.sample(warped, 0.9f))
    }

    @Test
    fun YawTarget_TurnsTheEnd_AndTheRestOfThePathTurnsWithIt() {
        val turn = (PI / 6).toFloat()
        val warped = MotionWarp.solve(path, listOf(land), mapOf("land" to WarpPoint(0f, Vector3f(0f, 0f, 1.6f), turn)))
        assertEquals(turn, MotionWarp.sample(warped, 0.8f).yaw, 1e-4f)
        // The 0.4 m after the window go 30 degrees to the side.
        val end = MotionWarp.sample(warped, 1f).position
        assertEquals(0.4f * kotlin.math.sin(turn), end.x, 1e-4f)
        assertEquals(1.6f + 0.4f * kotlin.math.cos(turn), end.z, 1e-4f)
    }

    @Test
    fun Limits_KeepTheBendWithinRange_AndSaySo() {
        // The window moves 1.2 m: at most 30 % of it (0.36 m) and 45 degrees of correction.
        val far = MotionWarp.error(land, WarpPoint(0.2f, Vector3f(0f, 0f, 0.4f)), WarpPoint(0.8f, Vector3f(0f, 0f, 1.6f)), WarpPoint(0f, Vector3f(0f, 0f, 3f), 2f))
        assertTrue(far.clamped)
        assertEquals(0.36f, far.translation.length(), 1e-4f)
        assertEquals(Math.toRadians(45.0).toFloat(), far.yaw, 1e-4f)
        val near = MotionWarp.error(land, WarpPoint(0.2f, Vector3f(0f, 0f, 0.4f)), WarpPoint(0.8f, Vector3f(0f, 0f, 1.6f)), WarpPoint(0f, Vector3f(0.1f, 0f, 1.7f)))
        assertFalse(near.clamped)
        // A window that may not bend up ignores the height of its target.
        assertEquals(0f, MotionWarp.error(land, WarpPoint(0f, Vector3f()), WarpPoint(0f, Vector3f(0f, 0f, 1f)), WarpPoint(0f, Vector3f(0f, 0.3f, 1f))).translation.y)
    }

    @Test
    fun Run_StepsAddUpToTheSolvedPath() {
        val authored = { a: Float, b: Float, out: RootDelta -> out.clear().also { it.translation.set(0f, 0f, (b - a) * 2f) } }
        val error = WarpError(Vector3f(0.2f, 0f, 0.2f), 0f, false)
        val run = WarpRun(land, 0.2f, 0.2f, 0.8f, error, authored)
        val total = RootDelta()
        var t = 0.2f
        while (t < 0.8f - 1e-6f) { total.append(run.step(t, t + 0.05f, RootDelta())); t += 0.05f }
        assertEquals(0.2f, total.translation.x, 1e-4f)
        assertEquals(1.4f, total.translation.z, 1e-4f, "1.2 m authored plus 0.2 m")
    }
}

package com.pafoid.skate.engine.gameplay.ik

import com.pafoid.skate.engine.physics3d.PhysicsHit
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.floor

/** GPL-54 (ANI-33 §4.5): the swinging foot lands on the next tread, and the pelvis does not bob down stairs. */
class StairsFootIkTest {

    /** Stairs rising along +Z: tread i spans z in [i * TREAD, (i + 1) * TREAD) with its top at i * RISER. */
    private val stairs: (Vector3f, Vector3f) -> PhysicsHit? = { from, _ ->
        val i = floor(from.z / TREAD).coerceAtLeast(0f)
        PhysicsHit(null, Vector3f(from.x, i * RISER, from.z), Vector3f(0f, 1f, 0f), 0.5f)
    }

    private fun place(foot: Vector3f, velocity: Vector3f, leg: FootIkLeg = FootIkLeg()): FootIkLeg {
        val ahead = Vector3f()
        val swinging = FootPlacement.landingPoint(foot, velocity, LOOKAHEAD, MAX_LOOKAHEAD, SWING_SPEED, ahead)
        FootPlacement.probeSwing(foot, ahead.takeIf { swinging }, 0f, 0.4f, 0.6f, 0.4f, leg, stairs)
        return leg
    }

    @Test
    fun `a swinging foot going up targets the next tread before it gets there`() {
        // Over the first tread, 0.1 m short of the second, swinging forward at 2 m/s.
        val leg = place(Vector3f(0f, 0.05f, 0.2f), Vector3f(0f, 0f, 2f))
        assertTrue(leg.swinging && leg.valid)
        assertEquals(0.5f, leg.landing.z, 1e-4f, "0.15 s ahead at 2 m/s, capped at 0.3 m")
        assertEquals(RISER, leg.targetOffset, 1e-4f, "the next tread's height")
        assertEquals(RISER, leg.hit.y, 1e-4f)
    }

    @Test
    fun `a planted foot stays on the tread under it`() {
        val leg = place(Vector3f(0f, 0f, 0.2f), Vector3f(0f, 0f, 0.2f))
        assertFalse(leg.swinging)
        assertEquals(0f, leg.targetOffset, 1e-4f)

        val off = Vector3f()
        assertFalse(FootPlacement.landingPoint(Vector3f(0f, 0f, 0.2f), Vector3f(0f, 0f, 3f), 0f, MAX_LOOKAHEAD, SWING_SPEED, off), "lookahead 0 is off")
        assertEquals(Vector3f(0f, 0f, 0.2f), off)
    }

    @Test
    fun `a swinging foot going down keeps its tread until it passes the edge`() {
        // Over the second tread, swinging back toward the first.
        val leg = place(Vector3f(0f, 0.2f, 0.4f), Vector3f(0f, 0f, -2f))
        assertTrue(leg.swinging)
        assertEquals(RISER, leg.targetOffset, 1e-4f, "never pushed down into the tread it is over")

        val past = place(Vector3f(0f, 0.1f, 0.25f), Vector3f(0f, 0f, -2f))
        assertEquals(0f, past.targetOffset, 1e-4f, "past the edge, the lower tread")
    }

    /** ANI-50: walking at 2.5 m/s with a slower clip stride, the planted foot drifts forward at 1.2 m/s: not a swing. */
    @Test
    fun `while the body moves only a foot faster than the body swings`() {
        val threshold = FootPlacement.swingThreshold(SWING_SPEED, 2.5f)
        val planted = Vector3f()
        assertFalse(FootPlacement.landingPoint(Vector3f(0f, 0f, 0.2f), Vector3f(0f, 0f, 1.2f), LOOKAHEAD, MAX_LOOKAHEAD, threshold, planted))
        assertTrue(FootPlacement.landingPoint(Vector3f(0f, 0f, 0.2f), Vector3f(0f, 0f, 3.8f), LOOKAHEAD, MAX_LOOKAHEAD, threshold, planted))
        assertEquals(SWING_SPEED, FootPlacement.swingThreshold(SWING_SPEED, 0f), "standing or walking in place: the fixed threshold")
    }

    @Test
    fun `the lookahead runs along the horizontal velocity only`() {
        val out = Vector3f()
        assertTrue(FootPlacement.landingPoint(Vector3f(1f, 0.3f, 0f), Vector3f(1f, 5f, 0f), 0.2f, 1f, SWING_SPEED, out))
        assertEquals(Vector3f(1.2f, 0.3f, 0f), out)
    }

    @Test
    fun `walking down stairs the pelvis bob stays under maxHipDrop`() {
        fun bob(maxDrop: Float): Pair<Float, Float> {
            var pelvis = 0f
            var lowest = 0f
            var highest = -1f
            val dt = 1f / 60f
            // Each foot lands a riser lower than the other in turn (0.25 s a step), with the floor between them.
            repeat(240) { frame ->
                val t = frame * dt
                val lower = if ((t / 0.25f).toInt() % 2 == 0) 0 else 1
                val offsets = listOf(if (lower == 0) -0.17f else 0f, if (lower == 1) -0.17f else 0f)
                pelvis = FootPlacement.smooth(pelvis, FootPlacement.hipDrop(offsets, 1f, maxDrop), dt, 0.08f)
                if (frame > 60) { lowest = minOf(lowest, pelvis); highest = maxOf(highest, pelvis) }
            }
            return lowest to highest
        }
        val (low, high) = bob(MAX_HIP_DROP)
        assertTrue(low >= -MAX_HIP_DROP - 1e-5f, "pelvis never below -$MAX_HIP_DROP: $low")
        assertTrue(high - low <= MAX_HIP_DROP + 1e-5f, "bob ${high - low}")

        val (freeLow, _) = bob(Float.MAX_VALUE)
        assertTrue(freeLow < -MAX_HIP_DROP, "without the cap it drops a whole riser: $freeLow")
        assertEquals(-0.1f, FootPlacement.hipDrop(listOf(0f, -0.3f), 1f, 0.1f), 1e-6f)
        assertEquals(0f, FootPlacement.hipDrop(listOf(0f, -0.3f), 1f, 0f), 1e-6f, "0 keeps the pelvis still")
    }

    private companion object {
        const val TREAD = 0.3f
        const val RISER = 0.15f
        const val LOOKAHEAD = 0.15f
        const val MAX_LOOKAHEAD = 0.3f
        const val SWING_SPEED = 0.4f
        const val MAX_HIP_DROP = 0.1f
    }
}

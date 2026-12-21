package com.pafoid.skate.engine.net

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import org.joml.Quaternionf
import org.joml.Quaternionfc
import org.joml.Vector3f
import kotlin.math.asin
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TransformReplicatorTest {
    private val r = TransformReplicator
    private val at = TransformReplicator.QUAT_FIELD

    /**
     * Rotation angle between two unit quaternions, in degrees (q and −q are the same rotation). Uses the chord
     * |a − b| = 2 sin(θ/4), which stays precise for tiny angles where acos of a float dot product does not.
     */
    private fun angleDeg(a: Quaternionfc, b: Quaternionfc): Double {
        fun chord(s: Double) = sqrt(sq(a.x() - s * b.x()) + sq(a.y() - s * b.y()) + sq(a.z() - s * b.z()) + sq(a.w() - s * b.w()))
        return Math.toDegrees(4 * asin(min(1.0, min(chord(1.0), chord(-1.0)) / 2)))
    }

    private fun sq(v: Double) = v * v

    private fun roundTrip(q: Quaternionfc): Quaternionf {
        val out = IntArray(r.fieldCount)
        r.encodeQuaternion(q, out, at)
        return r.decodeQuaternion(out, at, Quaternionf())
    }

    private fun objectWith(q: Quaternionfc) =
        GameObject("o").also { go -> go.addComponent(Transform(Vector3f(1f, 2f, 3f)).also { it.setOrientation(q) }) }

    @Test
    fun SmallestThree_RoundTripsWithinAHundredthOfADegree() {
        val rng = java.util.Random(42)
        repeat(2000) {
            val q = Quaternionf(rng.nextGaussian().toFloat(), rng.nextGaussian().toFloat(), rng.nextGaussian().toFloat(), rng.nextGaussian().toFloat()).normalize()
            val back = roundTrip(q)
            assertTrue(angleDeg(q, back) < 0.01, "error ${angleDeg(q, back)}° for $q")
        }
    }

    @Test
    fun SmallestThree_KeepsPitchNearNinetyDegreesContinuous() {
        // Euler replication flipped X and Z by 180° around ±90° pitch; a quaternion has no such seam.
        for (pitch in listOf(88f, 89.5f, 90f, 90.5f, 92f, -90f)) {
            val q = Quaternionf().rotationXYZ(Math.toRadians(30.0).toFloat(), Math.toRadians(pitch.toDouble()).toFloat(), Math.toRadians(-40.0).toFloat())
            assertTrue(angleDeg(q, roundTrip(q)) < 0.01, "pitch $pitch")
        }
    }

    @Test
    fun SmallestThree_IsDeterministicAndSignInvariant() {
        val q = Quaternionf().rotationXYZ(0.3f, -1.2f, 2.5f)
        val a = IntArray(4).also { r.encodeQuaternion(q, it, 0) }
        val b = IntArray(4).also { r.encodeQuaternion(Quaternionf(-q.x, -q.y, -q.z, -q.w), it, 0) }
        val c = IntArray(4).also { r.encodeQuaternion(q, it, 0) }
        assertContentEquals(a, b)
        assertContentEquals(a, c)
    }

    @Test
    fun SmallestThree_ZeroFieldsDecodeToIdentity() {
        val q = r.decodeQuaternion(IntArray(4), 0, Quaternionf(1f, 2f, 3f, 4f))
        assertTrue(q.equals(Quaternionf(), 0f), "got $q")
    }

    @Test
    fun CaptureApply_CopiesTheOrientationNotTheEulerAngles() {
        val q = Quaternionf().rotationXYZ(0.4f, Math.toRadians(90.0).toFloat(), -0.7f)
        val values = IntArray(r.fieldCount)
        r.capture(objectWith(q), values, 0)
        val target = objectWith(Quaternionf())
        r.apply(target, values, 0)
        val t = target.getComponent<Transform>()!!
        assertTrue(angleDeg(q, t.orientation) < 0.01, "got ${t.orientation}")
        assertEquals(1f, t.translation.x)
        assertEquals(1f, t.scale.z)
    }

    @Test
    fun Blend_SlerpsTheShortWayAndKeepsEndpointsExact() {
        val a = IntArray(r.fieldCount).also { r.encodeQuaternion(Quaternionf().rotationY(Math.toRadians(170.0).toFloat()), it, at) }
        val b = IntArray(r.fieldCount).also { r.encodeQuaternion(Quaternionf().rotationY(Math.toRadians(-170.0).toFloat()), it, at) }
        val out = IntArray(r.fieldCount)
        r.blend(a, b, 0.5f, out, 0)
        val mid = r.decodeQuaternion(out, at, Quaternionf())
        assertTrue(angleDeg(mid, Quaternionf().rotationY(Math.PI.toFloat())) < 0.01, "got $mid")
        r.blend(a, b, 0f, out, 0); assertContentEquals(a, out)
        r.blend(a, b, 1f, out, 0); assertContentEquals(b, out)
    }

    @Test
    fun Blend_ThroughNinetyDegreesPitchStaysOnTheArc() {
        val a = Quaternionf().rotationX(Math.toRadians(80.0).toFloat())
        val b = Quaternionf().rotationX(Math.toRadians(100.0).toFloat())
        val sa = IntArray(r.fieldCount).also { r.encodeQuaternion(a, it, at) }
        val sb = IntArray(r.fieldCount).also { r.encodeQuaternion(b, it, at) }
        val out = IntArray(r.fieldCount)
        r.blend(sa, sb, 0.5f, out, 0)
        val mid = r.decodeQuaternion(out, at, Quaternionf())
        assertTrue(angleDeg(mid, Quaternionf().rotationX(Math.toRadians(90.0).toFloat())) < 0.01, "got $mid")
    }
}

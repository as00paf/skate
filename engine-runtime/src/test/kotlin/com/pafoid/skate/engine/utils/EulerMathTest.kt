package com.pafoid.skate.engine.utils

import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs
import kotlin.random.Random

class EulerMathTest {

    private fun angle(random: Random, limit: Float) = random.nextFloat() * 2f * limit - limit

    private fun quat(x: Float, y: Float, z: Float) = EulerMath.quatFromEulerDegrees(Vector3f(x, y, z))

    private fun assertSameRotation(expected: Quaternionf, actual: Quaternionf, eps: Float = 1e-5f) {
        assertTrue(abs(expected.dot(actual)) > 1f - eps, "expected $expected, was $actual")
    }

    private fun assertVec(expected: Vector3f, actual: Vector3f, eps: Float = 1e-3f) {
        assertEquals(expected.x, actual.x, eps, "x of $actual")
        assertEquals(expected.y, actual.y, eps, "y of $actual")
        assertEquals(expected.z, actual.z, eps, "z of $actual")
    }

    @Test
    fun QuatFromEulerDegrees_MatchesRxRyRzOrder() {
        val expected = Quaternionf().rotateX(0.3f).rotateY(-0.7f).rotateZ(1.1f)
        assertSameRotation(expected, quat(0.3f.toDegreesF(), (-0.7f).toDegreesF(), 1.1f.toDegreesF()))
    }

    @Test
    fun EulerDegrees_RoundTripsAwayFromGimbalLock() {
        val random = Random(69)
        repeat(500) {
            val e = Vector3f(angle(random, 180f), angle(random, 85f), angle(random, 180f))
            val q = quat(e.x, e.y, e.z)
            assertSameRotation(q, EulerMath.quatFromEulerDegrees(EulerMath.eulerDegrees(q)))
            assertVec(e, EulerMath.eulerDegrees(q), 2e-2f)
        }
    }

    @Test
    fun ClosestEulerDegrees_ReturnsTheHintForItsOwnRotation() {
        val random = Random(70)
        repeat(500) {
            val e = Vector3f(angle(random, 500f), angle(random, 85f), angle(random, 500f))
            assertVec(e, EulerMath.closestEulerDegrees(quat(e.x, e.y, e.z), e), 2e-2f)
        }
    }

    @Test
    fun ClosestEulerDegrees_KeepsTypedValuesPast180() {
        assertVec(Vector3f(0f, 180f, 0f), EulerMath.closestEulerDegrees(quat(0f, 180f, 0f), Vector3f(0f, 180f, 0f)))
        assertVec(Vector3f(370f, 0f, 0f), EulerMath.closestEulerDegrees(quat(370f, 0f, 0f), Vector3f(370f, 0f, 0f)))
    }

    @Test
    fun ClosestEulerDegrees_IsContinuousPast180Yaw() {
        val hint = Vector3f()
        var y = 0f
        while (y <= 400f) {
            val q = Quaternionf().rotationY(y.toRadiansF())
            val previous = Vector3f(hint)
            EulerMath.closestEulerDegrees(q, hint, hint)
            assertVec(Vector3f(0f, y, 0f), hint)
            assertTrue(previous.distance(hint) < 2f, "jump at $y: $previous -> $hint")
            y += 1f
        }
    }

    @Test
    fun ClosestEulerDegrees_IsContinuousThroughGimbalLockOfTheMiddleAngle() {
        val hint = Vector3f(20f, 80f, -30f)
        var y = 80f
        while (y <= 100f) {
            val q = quat(20f, y, -30f)
            val previous = Vector3f(hint)
            EulerMath.closestEulerDegrees(q, hint, hint)
            assertSameRotation(q, EulerMath.quatFromEulerDegrees(hint))
            assertTrue(previous.distance(hint) < 1f, "jump at $y: $previous -> $hint")
            y += 0.25f
        }
        assertVec(Vector3f(20f, 100f, -30f), hint, 5e-2f)
    }

    @Test
    fun ClosestEulerDegrees_RotationAboutTheMiddleAxisReadsAsOneAngle() {
        val start = quat(0f, 0f, 0f)
        val hint = Vector3f()
        for (deg in 0..200) {
            val q = Quaternionf().rotationY(deg.toFloat().toRadiansF()).mul(start)
            EulerMath.closestEulerDegrees(q, hint, hint)
        }
        assertVec(Vector3f(0f, 200f, 0f), hint)
    }

    @Test
    fun ClosestEulerDegrees_AtGimbalLockKeepsTheHintZ() {
        for (middle in listOf(90f, -90f)) {
            val q = quat(10f, middle, 25f)
            val result = EulerMath.closestEulerDegrees(q, Vector3f(0f, middle, 40f))
            assertEquals(40f, result.z, 0f)
            assertEquals(middle, result.y, 1e-3f)
            assertSameRotation(q, EulerMath.quatFromEulerDegrees(result))
        }
    }

    @Test
    fun EulerDegrees_AtGimbalLockRecomposes() {
        for (middle in listOf(90f, -90f)) {
            val q = quat(10f, middle, 25f)
            val e = EulerMath.eulerDegrees(q)
            assertEquals(0f, e.z, 0f)
            assertSameRotation(q, EulerMath.quatFromEulerDegrees(e))
        }
    }
}

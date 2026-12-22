package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.utils.EulerMath
import com.pafoid.skate.engine.utils.toDegreesF
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Quaternionfc
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2

class TransformOrientationTest {

    private fun quat(x: Float, y: Float, z: Float) = EulerMath.quatFromEulerDegrees(Vector3f(x, y, z))

    private fun assertSameRotation(expected: Quaternionfc, actual: Quaternionfc, eps: Float = 1e-5f) {
        assertTrue(abs(Quaternionf(expected).dot(Quaternionf(actual))) > 1f - eps, "expected $expected, was $actual")
    }

    @Test
    fun Orientation_IsBuiltFromAuthoredRotation() {
        val t = Transform(rotation = Vector3f(30f, -60f, 45f))
        assertSameRotation(quat(30f, -60f, 45f), t.orientation)
    }

    @Test
    fun SetOrientationWithHint_RestoresBothExactlyWithNoRebuild() {
        val saved = Transform(rotation = Vector3f(10f, 370f, -20f))
        val q = Quaternionf(saved.orientation)
        val hint = Vector3f(saved.rotation)
        val t = Transform().setOrientation(Quaternionf().rotationX(1f))

        t.setOrientation(q, hint)
        assertEquals(hint, t.rotation, "the Euler view is the saved one, not a decomposition")
        assertEquals(q, Quaternionf(t.orientation), "the quaternion is not rebuilt from the Euler view")
    }

    @Test
    fun SetOrientation_DerivesRotationThatRoundTrips() {
        val q = Quaternionf().rotationAxis(1.2f, Vector3f(1f, 2f, -0.5f).normalize())
        val t = Transform().setOrientation(q)
        assertSameRotation(q, t.orientation)
        assertSameRotation(q, EulerMath.quatFromEulerDegrees(t.rotation))
    }

    @Test
    fun SetOrientation_Normalizes() {
        val t = Transform().setOrientation(Quaternionf(0f, 0f, 0f, 3f))
        assertEquals(1f, t.orientation.lengthSquared(), 1e-6f)
    }

    @Test
    fun LastWriteWins_EulerAfterQuaternion() {
        val t = Transform().setOrientation(quat(10f, 20f, 30f))
        t.rotation.set(0f, 90f, 0f)
        assertSameRotation(quat(0f, 90f, 0f), t.orientation)
    }

    @Test
    fun LastWriteWins_QuaternionAfterEuler() {
        val t = Transform()
        t.rotation.y = 45f
        val q = quat(-20f, 0f, 70f)
        t.setOrientation(q)
        assertSameRotation(q, t.orientation)
        assertSameRotation(q, EulerMath.quatFromEulerDegrees(t.rotation))
    }

    @Test
    fun SetOrientation_IsNotRebuiltFromItsEuler() {
        val q = Quaternionf(0.1f, 0.7f, -0.2f, 0.4f).normalize()
        val t = Transform().setOrientation(q)
        val stored = Quaternionf(t.orientation)
        TransformSystem().updateTransform(t)
        val after = t.orientation
        assertEquals(stored, after)
        assertEquals(Quaternionf(q).normalize(), after)
    }

    @Test
    fun Orientation_ReturnsTheSameInstanceWithoutRebuilding() {
        val t = Transform(rotation = Vector3f(5f, 6f, 7f))
        val first = t.orientation
        assertSame(first, t.orientation)
    }

    @Test
    fun SetEulerDegrees_SetsBothViews() {
        val t = Transform().setOrientation(quat(1f, 2f, 3f))
        t.setEulerDegrees(0f, 180f, 0f)
        assertEquals(Vector3f(0f, 180f, 0f), t.rotation)
        assertSameRotation(quat(0f, 180f, 0f), t.orientation)
    }

    @Test
    fun Rotate_AppliesInLocalAxes() {
        val start = quat(0f, 90f, 0f)
        val delta = Quaternionf().rotationX(0.5f)
        val t = Transform().setOrientation(start).rotate(delta)
        assertSameRotation(Quaternionf(start).mul(delta), t.orientation)
    }

    @Test
    fun RotateWorld_AppliesInParentAxes() {
        val start = quat(0f, 90f, 0f)
        val delta = Quaternionf().rotationX(0.5f)
        val t = Transform().setOrientation(start).rotateWorld(delta)
        assertSameRotation(Quaternionf(delta).mul(start), t.orientation)
    }

    @Test
    fun Rotate_SeesAnInPlaceEulerWrite() {
        val t = Transform()
        t.rotation.y = 90f
        t.rotate(Quaternionf())
        assertSameRotation(quat(0f, 90f, 0f), t.orientation)
    }

    @Test
    fun SetOrientation_RotationIsContinuousThroughNinetyDegreesOfTheMiddleAngle() {
        val t = Transform()
        var previous = Vector3f(t.rotation)
        for (step in 0..180) {
            val angle = step.toFloat()
            t.setOrientation(Quaternionf().rotationY(Math.toRadians(angle.toDouble()).toFloat()))
            assertTrue(previous.distance(t.rotation) < 2f, "jump at $angle: $previous -> ${t.rotation}")
            previous = Vector3f(t.rotation)
        }
        assertEquals(180f, t.rotation.y, 1e-2f)
    }

    @Test
    fun CopyFrom_CopiesTheQuaternionExactly() {
        val q = Quaternionf(0.3f, -0.5f, 0.1f, 0.8f).normalize()
        val source = Transform(translation = Vector3f(1f, 2f, 3f), scale = Vector3f(2f)).setOrientation(q)
        val copy = Transform()
        copy.copyFrom(source)
        assertEquals(source.orientation, copy.orientation)
        assertEquals(source.rotation, copy.rotation)
        assertEquals(source, copy)
    }

    @Test
    fun CopyFrom_SourceWithUnsyncedEulerWriteCopiesTheEuler() {
        val source = Transform().setOrientation(quat(10f, 20f, 30f))
        source.rotation.set(0f, 45f, 0f)
        val copy = Transform()
        copy.copyFrom(source)
        assertSameRotation(quat(0f, 45f, 0f), copy.orientation)
    }

    @Test
    fun Reset_RestoresTheAuthoredRotationExactly() {
        val t = Transform(rotation = Vector3f(30f, 370f, -45f))
        val authored = Quaternionf(t.orientation)
        t.setOrientation(Quaternionf(0.2f, 0.3f, 0.4f, 0.5f))
        t.reset()
        assertEquals(Vector3f(30f, 370f, -45f), t.rotation)
        assertEquals(authored, t.orientation)
    }

    @Test
    fun Equals_IgnoresTheQuaternionAndComparesSerializedState() {
        val a = Transform(rotation = Vector3f(0f, 90f, 0f))
        val b = Transform(rotation = Vector3f(0f, 90f, 0f))
        a.orientation
        assertEquals(a, b)
        assertEquals(a.hashCode(), b.hashCode())
    }

    @Test
    fun LookAt_MatchesTheEulerCameraConvention() {
        val eye = Vector3f(3f, 4f, -2f)
        val targets = listOf(Vector3f(0f, 0f, 0f), Vector3f(10f, 4f, -2f), Vector3f(3f, -1f, 5f), Vector3f(-7f, 9f, 1f))
        for (target in targets) {
            val t = Transform(translation = Vector3f(eye))
            t.lookAt(target)
            val dir = Vector3f(target).sub(eye).normalize()
            val legacy = quat(asin(-dir.y).toDegreesF(), atan2(dir.x, -dir.z).toDegreesF(), 0f)
            assertSameRotation(legacy, t.orientation)
            val mapped = t.orientation.transform(Vector3f(dir))
            assertEquals(-1f, mapped.z, 1e-5f)
            assertEquals(0f, t.rotation.z, 1e-3f)
        }
    }

    @Test
    fun LookAt_StraightDownPitchesNinety() {
        val t = Transform(translation = Vector3f(0f, 5f, 0f))
        t.lookAt(Vector3f())
        assertEquals(Vector3f(90f, 0f, 0f), t.rotation)
    }

    @Test
    fun LookAt_AtItsOwnPositionChangesNothing() {
        val t = Transform(translation = Vector3f(1f, 1f, 1f), rotation = Vector3f(10f, 20f, 0f))
        t.lookAt(Vector3f(1f, 1f, 1f))
        assertEquals(Vector3f(10f, 20f, 0f), t.rotation)
    }

    @Test
    fun TransformSystem_LocalMatrixMatchesTheEulerChain() {
        val t = Transform(Vector3f(1f, 2f, 3f), Vector3f(2f, 0.5f, 1f), Vector3f(30f, -60f, 45f))
        TransformSystem().updateTransform(t)
        val expected = Matrix4f().translate(1f, 2f, 3f)
            .rotateX(Math.toRadians(30.0).toFloat()).rotateY(Math.toRadians(-60.0).toFloat())
            .rotateZ(Math.toRadians(45.0).toFloat()).scale(2f, 0.5f, 1f)
        assertTrue(expected.equals(t.localMatrix, 1e-5f), "expected $expected, was ${t.localMatrix}")
    }

    @Test
    fun SetWorldPose_UnderARotatedParentStoresTheLocalOrientation() {
        val parent = GameObject("parent").apply { addComponent(Transform(rotation = Vector3f(0f, 90f, 0f))) }
        val child = GameObject("child").apply { addComponent(Transform()) }
        parent.addChild(child)
        val world = Quaternionf().rotationAxis(0.8f, Vector3f(1f, 1f, 0f).normalize())
        child.setWorldPose(Vector3f(1f, 2f, 3f), world)
        assertSameRotation(world, child.worldRotation)
        assertTrue(Vector3f(1f, 2f, 3f).distance(child.worldPosition) < 1e-5f)
        assertSameRotation(Quaternionf(quat(0f, -90f, 0f)).mul(world), child.requireComponent<Transform>().orientation)
    }
}

private inline fun <reified T : Component> GameObject.requireComponent(): T =
    requireNotNull(getComponent<T>()) { "$name has no ${T::class.simpleName}" }

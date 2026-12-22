package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.utils.toRadiansF
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs

class WorldPoseOrientationTest {

    @Test
    fun writeLocal_PitchesAcrossGimbal_StoresTheQuaternionWithAContinuousEulerView() {
        val parent = WorldPose().apply {
            position.set(1f, 2f, 3f)
            rotation.rotationY(30f.toRadiansF())
        }
        val t = Transform().apply { rotation.set(0f, 88f, 0f) }
        var previous = Vector3f(t.rotation)
        for (tenths in 880..920) {
            val local = Quaternionf().rotationY((tenths / 10f).toRadiansF())
            val world = Quaternionf(parent.rotation).mul(local)

            WorldPose.writeLocal(t, parent, Vector3f(1f, 2f, 3f), world)

            assertEquals(1f, abs(local.dot(Quaternionf(t.orientation))), 1e-6f)
            val r = t.rotation
            assertTrue(abs(r.x - previous.x) < 1f && abs(r.y - previous.y) < 1f && abs(r.z - previous.z) < 1f) {
                "Euler view jumped from $previous to $r"
            }
            previous = Vector3f(r)
        }
    }

    @Test
    fun localRotation_ReadsTheTransformOrientation() {
        val q = Quaternionf().rotationXYZ(0.3f, 1.5707f, -0.2f)
        val t = Transform().setOrientation(q)

        assertEquals(1f, abs(WorldPose.localRotation(t).dot(q)), 1e-6f)
    }
}

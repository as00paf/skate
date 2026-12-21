package com.pafoid.skate.engine.gameplay.camera

import com.pafoid.skate.engine.ecs.components.FollowCameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.CameraPreset
import org.joml.Vector2f
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** The player's camera settings scale the arm, raise the pivot and invert the look, at once on a change. */
class FollowCameraSettingsRigTest {

    private val dt = 1f / 60f
    private val out = Transform()

    private fun camera() = FollowCameraComponent(
        distance = 4f, pivotHeight = 1.5f, pitch = 10f, followSharpness = 1000f, autoAlign = false,
    )

    private fun target(
        settings: CameraSettings = CameraSettings.DEFAULT,
        look: Vector2f = Vector2f(),
        preset: CameraPreset? = null,
    ) = FollowTarget(Vector3f(), 0f, 0f, look, preset, settings = settings)

    @Test
    fun defaults_KeepTheAuthoredCamera() {
        FollowCameraRig.update(camera(), FollowTarget(Vector3f(), 0f), dt, null, out)
        val expected = Vector3f(out.translation)
        FollowCameraRig.update(camera(), target(CameraSettings.DEFAULT), dt, null, out)

        assertEquals(expected, out.translation)
    }

    @Test
    fun distanceScale_LengthensTheArm_AndScalesAPresetToo() {
        val farther = CameraSettings(distanceScale = 1.5f)
        val cam = camera()
        FollowCameraRig.update(cam, target(farther), dt, null, out)
        assertEquals(6f, cam.state.armLength, 1e-4f)
        assertEquals(6f, out.translation.distance(cam.state.pivot), 1e-3f)

        val ridden = camera()
        FollowCameraRig.update(ridden, target(farther, preset = CameraPreset(2f, 1f)), dt, null, out)
        assertEquals(3f, ridden.state.armLength, 1e-4f)
    }

    @Test
    fun heightOffset_RaisesThePivotAboveTheTarget() {
        val cam = camera()
        FollowCameraRig.update(cam, target(CameraSettings(heightOffset = 0.4f)), dt, null, out)
        assertEquals(1.9f, cam.state.pivot.y, 1e-4f)
    }

    @Test
    fun aChange_JumpsToTheNewDistanceAndHeight_EvenWithNoTimePassing() {
        val cam = camera()
        FollowCameraRig.update(cam, target(), dt, null, out)

        // A paused game: the system steps the rig with dt 0, which would never ease.
        val nearLow = CameraSettings(distanceScale = 0.75f, heightOffset = -0.3f)
        FollowCameraRig.update(cam, target(nearLow), 0f, null, out)

        assertEquals(3f, cam.state.armLength, 1e-4f)
        assertEquals(1.2f, cam.state.pivot.y, 1e-4f)
        assertEquals(3f, out.translation.distance(cam.state.pivot), 1e-3f)
    }

    @Test
    fun invertX_TurnsTheOrbitTheOtherWay_AndInvertYThePitch() {
        val look = Vector2f(5f, 4f)
        val normal = camera()
        FollowCameraRig.update(normal, target(), dt, null, out)
        val yaw0 = normal.state.yaw
        val pitch0 = normal.state.pitch
        FollowCameraRig.update(normal, target(look = look), dt, null, out)

        val inverted = camera()
        val both = CameraSettings(invertX = true, invertY = true)
        FollowCameraRig.update(inverted, target(both), dt, null, out)
        FollowCameraRig.update(inverted, target(both, look), dt, null, out)

        assertEquals(yaw0 + 5f, normal.state.yaw, 1e-4f)
        assertEquals(pitch0 + 4f, normal.state.pitch, 1e-4f)
        assertEquals(yaw0 - 5f, inverted.state.yaw, 1e-4f)
        assertEquals(pitch0 - 4f, inverted.state.pitch, 1e-4f)
    }

    @Test
    fun invertYOnly_LeavesTheTurnAlone() {
        val cam = camera()
        val y = CameraSettings(invertY = true)
        FollowCameraRig.update(cam, target(y), dt, null, out)
        val yaw0 = cam.state.yaw
        val pitch0 = cam.state.pitch
        FollowCameraRig.update(cam, target(y, Vector2f(3f, 2f)), dt, null, out)

        assertEquals(yaw0 + 3f, cam.state.yaw, 1e-4f)
        assertEquals(pitch0 - 2f, cam.state.pitch, 1e-4f)
    }
}

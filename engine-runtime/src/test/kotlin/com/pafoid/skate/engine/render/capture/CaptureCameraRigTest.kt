package com.pafoid.skate.engine.render.capture

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.CameraManager
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import org.joml.Vector4f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class CaptureCameraRigTest {

    private val rig = CaptureCameraRig()

    @Test
    fun Entity_MatchesTheMatricesCameraManagerComputesForIt() {
        val lens = CameraComponent(fov = 70f, nearPlane = 0.3f, farPlane = 500f, zoom = 0.9f)
        val pose = Transform(Vector3f(3f, 4f, 5f), rotation = Vector3f(20f, 35f, 5f)).also { it.worldMatrix.translation(3f, 4f, 5f) }
        val go = GameObject("Cam").addComponent(lens).addComponent(pose)

        val manager = CameraManager(EventSystem())
        manager.camera = CameraComponent(fov = 70f, nearPlane = 0.3f, farPlane = 500f, zoom = 0.9f).also {
            it.viewportWidth = 1280; it.viewportHeight = 720
        }
        manager.transform = pose
        manager.update(0f)

        assertTrue(rig.aim(CaptureCamera.Entity(go), 1280, 720))
        assertMatrix(manager.camera.projection, rig.camera.projection, "projection")
        assertMatrix(manager.camera.view, rig.camera.view, "view")
        assertEquals(Vector3f(3f, 4f, 5f), rig.transform.worldMatrix.getTranslation(Vector3f()))
        assertEquals(1280, rig.camera.viewportWidth)
    }

    @Test
    fun Entity_UsesTheSourceQuaternionAsIs_NotRebuiltFromEuler() {
        val pitchedPast90 = Quaternionf().rotationXYZ(Math.toRadians(100.0).toFloat(), 0.3f, -0.2f).normalize()
        val pose = Transform().setOrientation(pitchedPast90).also { it.worldMatrix.translation(1f, 2f, 3f) }
        val go = GameObject("Cam").addComponent(CameraComponent()).addComponent(pose)

        rig.aim(CaptureCamera.Entity(go), 640, 480)

        assertEquals(Quaternionf(pose.orientation), Quaternionf(rig.transform.orientation))
        assertMatrix(Matrix4f().rotation(pose.orientation).translate(-1f, -2f, -3f), rig.camera.view, "view")
    }

    @Test
    fun Replay_FilmsFromTheRecordedCamera_OrKeepsTheGames() {
        val turn = Quaternionf().rotationXYZ(0.2f, 0.9f, 0f)
        val recorded = ReplayCameraSource { lens, position, rotation ->
            lens.fov = 35f
            position.set(1f, 2f, 3f)
            rotation.set(turn)
            true
        }
        assertTrue(rig.aim(CaptureCamera.Replay(recorded), 640, 480))
        assertEquals(35f, rig.camera.fov)
        assertMatrix(Matrix4f().rotation(turn).translate(-1f, -2f, -3f), rig.camera.view, "view")
        assertFalse(rig.aim(CaptureCamera.Replay { _, _, _ -> false }, 640, 480))
    }

    @Test
    fun Entity_LeavesTheEntitysOwnCameraUntouched() {
        val lens = CameraComponent(fov = 50f)
        val go = GameObject("Cam").addComponent(lens).addComponent(Transform())
        val before = Matrix4f(lens.projection)

        rig.aim(CaptureCamera.Entity(go), 400, 300)

        assertEquals(1920, lens.viewportWidth)
        assertEquals(before, lens.projection)
    }

    @Test
    fun FreeLookingAt_PutsTheTargetAtTheFrameCentre() {
        val target = Vector3f(4f, 0.5f, -7f)
        rig.aim(CaptureCamera.Free.lookingAt(Vector3f(-6f, 9f, 3f), target), 1280, 720)

        val ndc = project(target)
        assertEquals(0f, ndc.x, 1e-4f)
        assertEquals(0f, ndc.y, 1e-4f)
        assertTrue(ndc.z in -1f..1f, "target clipped: z ${ndc.z}")
    }

    @Test
    fun Free_PositiveYawTurnsTowardPlusX_AndPositivePitchLooksDown() {
        rig.aim(CaptureCamera.Free(Vector3f(), yaw = 90f), 800, 800)
        assertCentred(Vector3f(10f, 0f, 0f))

        rig.aim(CaptureCamera.Free(Vector3f(), pitch = 30f), 800, 800)
        assertCentred(Vector3f(0f, -1f, -1.7320508f))
    }

    @Test
    fun Free_AspectFollowsTheFrameSize() {
        rig.aim(CaptureCamera.Free(Vector3f(), fov = 60f), 800, 600)

        val p = rig.camera.projection
        assertEquals(4f / 3f, p.m11() / p.m00(), 1e-4f)
        // fov is vertical: the top edge of a 60 degree frame is at 30 degrees
        assertEquals(1f, project(Vector3f(0f, kotlin.math.tan(Math.toRadians(30.0)).toFloat(), -1f)).y, 1e-4f)
    }

    @Test
    fun Game_KeepsTheActiveCamera_AndFitActiveFixesAStaleAspect() {
        assertFalse(rig.aim(CaptureCamera.Game, 400, 400))

        val active = CameraComponent() // 1920 x 1080 until resized
        rig.fitActive(active, 400, 400)

        assertEquals(1f, active.aspectRatio)
        assertEquals(active.projection.m00(), active.projection.m11(), 1e-5f)
    }

    @Test
    fun FitActive_LeavesACameraThatAlreadyHasTheSize() {
        val active = CameraComponent().also { it.viewportWidth = 640; it.viewportHeight = 480 }
        active.projection.m00(42f)

        rig.fitActive(active, 640, 480)

        assertEquals(42f, active.projection.m00())
    }

    @Test
    fun CaptureCamera_RejectsEntitiesWithoutCameras_AndDegenerateFreeCameras() {
        assertThrows<IllegalArgumentException> { CaptureCamera.Entity(GameObject("NoCam").addComponent(Transform())) }
        assertThrows<IllegalArgumentException> { CaptureCamera.Free.lookingAt(Vector3f(1f, 2f, 3f), Vector3f(1f, 2f, 3f)) }
        assertThrows<IllegalArgumentException> { CaptureCamera.Free(Vector3f(), fov = 0f) }
        assertThrows<IllegalArgumentException> { CaptureCamera.Free(Vector3f(), nearPlane = 5f, farPlane = 1f) }
    }

    private fun assertCentred(point: Vector3f) {
        val ndc = project(point)
        assertEquals(0f, ndc.x, 1e-4f, "x of $point")
        assertEquals(0f, ndc.y, 1e-4f, "y of $point")
        assertTrue(ndc.z in -1f..1f, "$point clipped or behind: z ${ndc.z}")
    }

    private fun project(point: Vector3f): Vector3f {
        val clip = Matrix4f(rig.camera.projection).mul(rig.camera.view).transform(Vector4f(point, 1f))
        assertTrue(clip.w > 0f, "$point is behind the camera")
        return Vector3f(clip.x / clip.w, clip.y / clip.w, clip.z / clip.w)
    }

    private fun assertMatrix(expected: Matrix4f, actual: Matrix4f, what: String) {
        val e = FloatArray(16).also { expected.get(it) }
        val a = FloatArray(16).also { actual.get(it) }
        for (i in 0 until 16) assertEquals(e[i], a[i], 1e-4f, "$what[$i]: expected $expected, was $actual")
    }
}

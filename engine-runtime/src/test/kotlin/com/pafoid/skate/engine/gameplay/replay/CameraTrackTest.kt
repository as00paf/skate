package com.pafoid.skate.engine.gameplay.replay

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.replay.ReplayBuffer
import com.pafoid.skate.engine.getComponent
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.PI

class CameraTrackTest {

    private val camera = GameObject("Camera").addComponent(Transform()).addComponent(CameraComponent(fov = 60f))
    private val scene = Scene("S").apply { addChild(camera) }
    private var active: GameObject? = camera
    private val track = CameraTrack { active }
    private val buffer = ReplayBuffer(8, listOf(track))

    private val transform: Transform get() = requireNotNull(camera.getComponent<Transform>()) { "no transform" }
    private val lens: CameraComponent get() = requireNotNull(camera.getComponent<CameraComponent>()) { "no lens" }

    private fun place(x: Float, yaw: Float, fov: Float) {
        transform.translation.set(x, 1f, 0f)
        transform.setOrientation(Quaternionf().rotateY(yaw))
        transform.worldMatrix.translationRotateScale(transform.translation, transform.orientation, transform.scale)
        lens.fov = fov
    }

    @Test
    fun CameraTrack_InterpolatesTheRecordedWorldPoseAndLens() {
        place(0f, 0f, 60f)
        buffer.record(scene, 0.0)
        place(10f, (PI / 2).toFloat(), 90f)
        buffer.record(scene, 1.0)

        track.enterReplay(scene)
        track.apply(scene, 0, 1, 0.5f)

        val recorded = track.recorded
        assertTrue(recorded.valid)
        assertEquals(5f, recorded.position.x, 1e-5f)
        assertEquals(75f, recorded.fov, 1e-4f)
        val angle = Quaternionf(recorded.rotation).difference(Quaternionf().rotateY((PI / 4).toFloat())).angle()
        assertTrue(angle < 1e-3f, "rotation off by $angle rad")
    }

    @Test
    fun CameraTrack_LeavingTheReplayRestoresTheLiveCameraPoseAndLens() {
        place(0f, 0f, 60f)
        buffer.record(scene, 0.0)
        place(3f, 0.4f, 70f)
        val liveEuler = Vector3f(transform.rotation)

        track.enterReplay(scene)
        assertSame(camera, track.liveCamera)
        transform.translation.set(50f, 50f, 50f)
        transform.setEulerDegrees(10f, 20f, 0f)
        lens.fov = 30f
        lens.isOrthographic = true
        track.exitReplay(scene)

        assertEquals(Vector3f(3f, 1f, 0f), transform.translation)
        assertEquals(liveEuler, transform.rotation)
        assertEquals(70f, lens.fov)
        assertFalse(lens.isOrthographic)
        assertNull(track.liveCamera)
    }

    @Test
    fun CameraTrack_FramesWithNoActiveCameraPlayAsTheirNeighbour_NoneAtAllIsInvalid() {
        active = null
        buffer.record(scene, 0.0)
        active = camera
        place(4f, 0f, 50f)
        buffer.record(scene, 1.0)

        track.apply(scene, 0, 1, 0.25f)
        assertEquals(4f, track.recorded.position.x, 1e-5f)

        buffer.clear()
        active = null
        buffer.record(scene, 0.0)
        track.apply(scene, 0, 0, 0f)
        assertFalse(track.recorded.valid)
    }
}

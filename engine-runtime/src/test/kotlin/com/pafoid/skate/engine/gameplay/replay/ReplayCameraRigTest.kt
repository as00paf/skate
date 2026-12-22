package com.pafoid.skate.engine.gameplay.replay

import com.pafoid.skate.engine.gameplay.camera.CameraSettings
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ReplayCameraRigTest {

    private val tuning = ReplayComponent(
        followDistance = 4f, followHeight = 1.5f, followPitch = 0f, followSharpness = 4f,
        orbitDistance = 5f, orbitMinDistance = 2f, orbitMaxDistance = 10f, orbitMinPitch = -10f, orbitMaxPitch = 80f,
        freeSpeed = 6f, freeFastMultiplier = 3f, lookSensitivity = 0.15f, stickLookSpeed = 120f,
    )

    @Test
    fun Mode_NextCyclesThroughEveryCameraAndWraps() {
        val seen = generateSequence(ReplayCameraMode.GAME) { it.next() }.take(5).toList()

        assertEquals(ReplayCameraMode.entries + ReplayCameraMode.GAME, seen)
        assertEquals(listOf("GAME", "FOLLOW", "ORBIT", "FREE"), ReplayCameraMode.entries.map { it.name })
    }

    @Test
    fun StartFrom_RecoversTheYawAndPitchOfAView() {
        val view = ReplayCameraState().apply { yaw = 30f; pitch = 20f }
        val rotation = view.rotation(Quaternionf())
        val state = ReplayCameraState()

        ReplayCameraRig.startFrom(state, Vector3f(1f, 2f, 3f), rotation)

        assertEquals(30f, state.yaw, 1e-3f)
        assertEquals(20f, state.pitch, 1e-3f)
        assertEquals(Vector3f(1f, 2f, 3f), state.position)
        val viewForward = Quaternionf(rotation).conjugate().transform(Vector3f(0f, 0f, -1f))
        assertTrue(viewForward.distance(state.forward()) < 1e-4f, "forward $viewForward vs ${state.forward()}")
    }

    @Test
    fun Follow_SnapsBehindTheTargetAtThePlayersDistanceAndHeight() {
        val state = ReplayCameraState()
        val settings = CameraSettings(distanceScale = 2f, heightOffset = 0.5f)

        ReplayCameraRig.follow(state, ReplayCameraTuning(tuning, settings), Vector3f(0f, 0f, 0f), 0f, 1f / 60f)

        assertTrue(state.position.distance(Vector3f(0f, 2f, -8f)) < 1e-4f, "camera at ${state.position}")
        assertEquals(Vector3f(0f, 2f, 0f), state.pivot)
    }

    @Test
    fun Follow_EasesTowardATargetThatJumped() {
        val state = ReplayCameraState()
        val defaults = ReplayCameraTuning(tuning, CameraSettings.DEFAULT)
        ReplayCameraRig.follow(state, defaults, Vector3f(), 0f, 1f / 60f)

        ReplayCameraRig.follow(state, defaults, Vector3f(10f, 0f, 0f), 0f, 1f / 60f)

        assertTrue(state.pivot.x > 0f && state.pivot.x < 1f, "pivot moved to ${state.pivot.x}")
    }

    @Test
    fun Orbit_LookTurnsAroundTheTarget_InvertXTurnsTheOtherWay() {
        val input = ReplayCameraInput().apply { mouseLook.set(100f, 0f) }
        val normal = ReplayCameraState().apply { yaw = 0f; pitch = 10f }
        val inverted = ReplayCameraState().apply { yaw = 0f; pitch = 10f }

        ReplayCameraRig.orbit(normal, ReplayCameraTuning(tuning, CameraSettings.DEFAULT), Vector3f(), input, 1f / 60f)
        val invertX = ReplayCameraTuning(tuning, CameraSettings(invertX = true))
        ReplayCameraRig.orbit(inverted, invertX, Vector3f(), input, 1f / 60f)

        assertEquals(15f, normal.yaw, 1e-4f)
        assertEquals(-15f, inverted.yaw, 1e-4f)
        assertEquals(5f, normal.position.distance(normal.pivot), 1e-4f)
    }

    @Test
    fun Orbit_ZoomAndPitchStayWithinTheLimits() {
        val state = ReplayCameraState()
        val zoomIn = ReplayCameraInput().apply { zoom = 100f; mouseLook.set(0f, 10_000f) }

        ReplayCameraRig.orbit(state, ReplayCameraTuning(tuning, CameraSettings.DEFAULT), Vector3f(), zoomIn, 1f / 60f)

        assertEquals(2f, state.distance, 1e-5f)
        assertEquals(80f, state.pitch, 1e-5f)
    }

    @Test
    fun Orbit_StickLookTurnsAtTheStickSpeed() {
        val state = ReplayCameraState()
        val input = ReplayCameraInput().apply { stickLook.set(1f, 0f) }

        ReplayCameraRig.orbit(state, ReplayCameraTuning(tuning, CameraSettings.DEFAULT), Vector3f(), input, 0.05f)

        assertEquals(6f, state.yaw, 1e-4f)
    }

    @Test
    fun Free_FliesAlongTheViewAtTheSpeed_FasterWhenFast() {
        val state = ReplayCameraState().apply { yaw = 180f; pitch = 0f }
        val input = ReplayCameraInput().apply { move.set(0f, 0f, 1f) }

        ReplayCameraRig.free(state, ReplayCameraTuning(tuning, CameraSettings.DEFAULT), input, 0.05f)
        val slow = Vector3f(state.position)
        input.fast = true
        ReplayCameraRig.free(state, ReplayCameraTuning(tuning, CameraSettings.DEFAULT), input, 0.05f)

        assertTrue(slow.distance(Vector3f(0f, 0f, 0.3f)) < 1e-4f, "after one step: $slow")
        assertEquals(0.9f, state.position.distance(slow), 1e-4f)
    }

    @Test
    fun Free_InvertYLooksUpWhenTheMouseMovesDown() {
        val state = ReplayCameraState()
        val input = ReplayCameraInput().apply { mouseLook.set(0f, 100f) }

        ReplayCameraRig.free(state, ReplayCameraTuning(tuning, CameraSettings(invertY = true)), input, 1f / 60f)

        assertEquals(-15f, state.pitch, 1e-4f)
    }
}

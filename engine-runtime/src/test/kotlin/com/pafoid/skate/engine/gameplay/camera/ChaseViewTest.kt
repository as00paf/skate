package com.pafoid.skate.engine.gameplay.camera

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.FollowCameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.applyFov
import org.joml.Vector2f
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.tan

class ChaseViewTest {

    private val dt = 1f / 60f
    private val out = Transform()

    private fun halfTan(degrees: Float) = tan(Math.toRadians(degrees.toDouble()) / 2.0)

    @Test
    fun SpeedFov_WidensThePlayersFovInProportion_AndStoppingPlayRestoresTheAuthoredOne() {
        val lens = CameraComponent(fov = 45f)
        val follow = FollowCameraComponent().apply { speedFov = 13f }
        val camera = GameObject("Camera").addComponent(lens).addComponent(follow)
        follow.state.speedShare = 1f

        applyFov(camera, follow, CameraSettings.DEFAULT, running = true)
        assertEquals(58f, lens.fov, 1e-3f)

        applyFov(camera, follow, CameraSettings(fov = 90f), running = true)
        assertEquals(halfTan(58f) / halfTan(45f), halfTan(lens.fov) / halfTan(90f), 1e-4)

        applyFov(camera, follow, CameraSettings.DEFAULT, running = false)
        assertEquals(45f, lens.fov, 0f)
    }

    @Test
    fun LookAhead_TurnsWithTheTargetUpToItsLimit_AndGivesWayToThePlayersLook() {
        val cam = FollowCameraComponent().apply {
            autoAlignDelay = 0.5f
            lookAhead = 1f
            lookAheadMax = 8f
        }
        val turning = FollowTarget(Vector3f(), 0f, speed = 20f, turnRate = 1f)
        repeat(180) { FollowCameraRig.update(cam, turning, dt, null, out) }
        assertEquals(-8f, cam.state.lookAhead, 0.05f, "the camera's yaw falls as the target's grows")
        assertEquals(cam.state.yaw + cam.state.lookAhead, out.rotation.y, 1e-4f)

        repeat(120) { FollowCameraRig.update(cam, turning.copy(look = Vector2f(0.01f, 0f)), dt, null, out) }
        assertTrue(cam.state.lookAhead > -0.05f, "still turned by ${cam.state.lookAhead}")
    }

    @Test
    fun LookAhead_TurnsTheOtherWayWhileLookingBack() {
        val cam = FollowCameraComponent().apply {
            autoAlignDelay = 0f
            lookAhead = 1f
            lookAheadMax = 8f
        }
        cam.state.yawOffset = 180f
        val turning = FollowTarget(Vector3f(), 0f, speed = 20f, turnRate = 1f)
        repeat(180) { FollowCameraRig.update(cam, turning, dt, null, out) }
        assertEquals(cam.state.yaw + 180f + 8f, out.rotation.y, 0.05f)
    }
}

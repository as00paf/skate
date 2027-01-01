package com.pafoid.skate.engine.gameplay.camera

import com.pafoid.skate.engine.ecs.components.FirstPersonCameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import org.joml.Vector2f
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.PI
import kotlin.math.abs

class FirstPersonCameraLookTest {

    private val dt = 1f / 60f
    private val out = Transform()

    private fun target(lookX: Float = 0f, lookY: Float = 0f, yaw: Float = 0f) =
        FollowTarget(position = Vector3f(1f, 0f, 2f), yaw = yaw, look = Vector2f(lookX, lookY))

    private fun FirstPersonCameraComponent.frames(n: Int, t: FollowTarget, looking: Boolean = true, steering: Boolean = true) =
        repeat(n) { FirstPersonCameraRig.update(this, t, dt, out, looking, steering) }

    @Test
    fun LookY_PitchesTheCamera_DownForPositive_UpForNegative() {
        val camera = FirstPersonCameraComponent(pitch = 10f)
        camera.frames(1, target())
        assertEquals(10f, out.rotation.x, 1e-4f, "starts at Pitch")
        camera.frames(5, target(lookY = 2f))
        assertEquals(20f, out.rotation.x, 1e-4f)
        camera.frames(10, target(lookY = -3f))
        assertEquals(-10f, out.rotation.x, 1e-4f)
        assertEquals(-10f, camera.state.lookPitch, 1e-4f)
    }

    @Test
    fun TheCamera_StaysAheadOfTheEyes_WhenHeRunsOrLeans() {
        val camera = FirstPersonCameraComponent(forwardOffset = 0.25f, followSharpness = 25f)
        val feet = Vector3f()
        val eyes = Vector3f(0f, 1.5f, 0.3f)
        repeat(60) {
            feet.z += 8f * dt
            FirstPersonCameraRig.update(camera, FollowTarget(Vector3f(feet), 0f, eyes = eyes), dt, out)
            assertTrue(out.translation.z >= feet.z + eyes.z, "frame $it: ${out.translation.z - feet.z}")
        }
    }

    @Test
    fun Pitch_StaysWithinTheLimits_HoweverFarTheLookGoes() {
        val camera = FirstPersonCameraComponent(minPitch = -60f, maxPitch = 45f)
        camera.frames(200, target(lookY = 5f))
        assertEquals(45f, out.rotation.x, 1e-4f, "down to Max Pitch")
        camera.frames(400, target(lookY = -5f))
        assertEquals(-60f, out.rotation.x, 1e-4f, "up to Min Pitch")
        for (look in listOf(-50f, -7f, 0.3f, 9f, 80f)) {
            camera.frames(3, target(lookY = look))
            assertTrue(out.rotation.x in -60f..45f, "pitch ${out.rotation.x} after look $look")
        }
    }

    @Test
    fun SensitivityScales_AndInvertFlips_TheLook() {
        val camera = FirstPersonCameraComponent(pitch = 0f, lookSensitivity = 0.5f)
        camera.frames(4, target(lookY = 2f))
        assertEquals(4f, out.rotation.x, 1e-4f)
        val inverted = FirstPersonCameraComponent(pitch = 0f, invertY = true)
        inverted.frames(4, target(lookY = 2f))
        assertEquals(-8f, out.rotation.x, 1e-4f)
    }

    @Test
    fun LookX_WhileSteering_TurnsTheHeadingRight_AndTheViewAtOnce() {
        val camera = FirstPersonCameraComponent(followSharpness = 5f)
        camera.frames(1, target())
        camera.frames(1, target(lookX = 90f))
        assertEquals(-PI.toFloat() / 2f, camera.state.lookYaw, 1e-4f, "a right turn of 90 degrees from +Z faces -X")
        assertEquals(FollowCameraRig.yawBehind(camera.state.lookYaw), out.rotation.y, 1e-3f, "no easing on a look turn")
    }

    @Test
    fun NotSteering_TheHeadingStaysTheBodys_ButTheLookStillPitches() {
        val camera = FirstPersonCameraComponent(followSharpness = 0f, pitch = 0f)
        camera.frames(3, target(lookX = 30f, lookY = 2f, yaw = 0.5f), steering = false)
        assertEquals(0.5f, camera.state.lookYaw, 1e-5f)
        assertEquals(FollowCameraRig.yawBehind(0.5f), out.rotation.y, 1e-3f)
        assertEquals(6f, out.rotation.x, 1e-4f)
    }

    @Test
    fun NotLooking_KeepsPitch_AndFollowsTheBody_AsBefore() {
        val camera = FirstPersonCameraComponent(followSharpness = 0f, pitch = 12f)
        camera.frames(5, target(lookX = 30f, lookY = 5f, yaw = 1f), looking = false)
        assertEquals(12f, out.rotation.x, 1e-4f)
        assertEquals(FollowCameraRig.yawBehind(1f), out.rotation.y, 1e-3f)
        assertEquals(12f, camera.state.lookPitch, 1e-4f, "the next look starts from Pitch")
    }

    @Test
    fun DeadTarget_TheCameraFallsAndTipsOver_AndStandsUpWithIt() {
        val camera = FirstPersonCameraComponent(
            pitch = 0f, followSharpness = 0f, deathEyeHeight = 0.25f, deathRoll = 90f, deathFallSeconds = 0.5f,
        )
        camera.frames(1, target())
        assertEquals(1.6f, out.translation.y, 1e-4f)
        camera.frames(15, target().copy(dead = true))
        assertEquals(1.6f - 1.35f / 4f, out.translation.y, 1e-2f, "slow at first")
        camera.frames(30, target().copy(dead = true))
        assertEquals(0.25f, out.translation.y, 1e-4f)
        val up = out.orientation.transform(Vector3f(0f, 1f, 0f))
        assertEquals(0f, up.y, 1e-3f, "the world's up lies sideways in the view: $up")
        assertEquals(1f, abs(up.x), 1e-3f)
        camera.frames(1, target())
        assertEquals(1.6f, out.translation.y, 1e-4f)
        assertEquals(0f, out.rotation.z, 1e-4f)
    }
}

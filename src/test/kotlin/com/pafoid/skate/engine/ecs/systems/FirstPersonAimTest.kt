package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.FirstPersonCameraComponent
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** GPL-73: the active first-person camera turns its target's look input into the target's aim, no GL. */
class FirstPersonAimTest {

    private val dt = 1f / 60f
    private val scene = Scene("aim")
    private val player = GameObject("Player").addComponent(Transform(Vector3f()))
        .addComponent(PlayerController()).addComponent(LocomotionComponent()).addComponent(InputStateComponent())
    private val eyes = GameObject("Eyes").addComponent(CameraComponent()).addComponent(Transform())
        .addComponent(FirstPersonCameraComponent(targetName = "Player", pitch = 0f, minPitch = -70f, maxPitch = 70f))
    private val other = CameraComponent()
    private var active: CameraComponent? = eyes.getComponent<CameraComponent>()
    private val system = CameraCycleSystem(null, { active }) { _, _ -> }

    private val controller get() = player.getComponent<PlayerController>()!!
    private val look get() = player.getComponent<InputStateComponent>()!!.cameraLook

    init {
        scene.addChild(player)
        scene.addChild(eyes)
        system.init(scene)
        scene.isRunning = true
        system.update(dt) // first sight: records the settings
    }

    private fun frames(n: Int, x: Float = 0f, y: Float = 0f) = repeat(n) {
        look.set(x, y)
        system.update(dt)
    }

    @Test
    fun LookInput_PitchesTheActiveCamera_WithinItsLimits_AndAimsThePlayer() {
        frames(10, y = 3f)
        assertEquals(30f, eyes.getComponent<Transform>()!!.rotation.x, 1e-4f)
        assertEquals(30f, controller.aimPitch, 1e-4f)
        frames(100, y = 3f)
        assertEquals(70f, controller.aimPitch, 1e-4f, "held at Max Pitch")
        frames(100, y = -4f)
        assertEquals(-70f, eyes.getComponent<Transform>()!!.rotation.x, 1e-4f, "and at Min Pitch")
    }

    @Test
    fun LookX_WhileWalking_SetsTheHeadingTheBodyFaces() {
        frames(1, x = 90f)
        assertEquals(-Math.PI.toFloat() / 2f, controller.aimYaw, 1e-4f)
    }

    @Test
    fun Riding_TheLookOnlyPitches_TheBodyKeepsItsHeading() {
        player.addComponent(MountRiderComponent().also { it.mounted = true })
        frames(3, x = 40f, y = 2f)
        assertTrue(controller.aimYaw.isNaN(), "no heading while riding")
        assertEquals(6f, controller.aimPitch, 1e-4f)
    }

    @Test
    fun AnInactiveOrLookOffCamera_LeavesNoAim() {
        frames(3, x = 10f, y = 2f)
        active = other
        frames(1, y = 2f)
        assertTrue(controller.aimPitch.isNaN() && controller.aimYaw.isNaN(), "cleared once it is not the active camera")
        active = eyes.getComponent<CameraComponent>()
        eyes.getComponent<FirstPersonCameraComponent>()!!.look = false
        frames(2) // the edit snaps
        frames(3, y = 2f)
        assertTrue(controller.aimPitch.isNaN())
        assertEquals(0f, eyes.getComponent<Transform>()!!.rotation.x, 1e-4f, "keeps Pitch")
    }
}

package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.CameraCycleComponent
import com.pafoid.skate.engine.ecs.components.FirstPersonCameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.camera.CameraCycle
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.InputReader
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.ui.UIButtonComponent
import com.pafoid.skate.testing.orFail
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CameraCycleSystemTest {

    private val dt = 1f / 60f
    private var pressed = false
    private val reader = mockk<InputReader>().also {
        every { it.wasActionPressed(any()) } answers { pressed && firstArg<String>() == CameraCycle.ACTION }
    }

    private val scene = Scene("test")
    private val third = camera("Camera", isDefault = true)
    private val firstPerson = camera("FirstPersonCamera").addComponent(FirstPersonCameraComponent(targetName = "Skater"))
    private val fixed = camera("FixedCamera")
    private val button = GameObject("CameraButton").addComponent(UIButtonComponent("hud.camera"))
    private var active: CameraComponent? = third.getComponent<CameraComponent>()
    private val switches = ArrayList<String>()
    private val system = CameraCycleSystem(reader, { active }) { camera, transform ->
        val go = listOf(third, firstPerson, fixed).single { it.getComponent<CameraComponent>() === camera }
        assertSame(go.getComponent<Transform>(), transform)
        active = camera
        switches += go.name
    }

    init {
        third.addComponent(CameraCycleComponent("Camera, FirstPersonCamera, FixedCamera", buttonName = "CameraButton"))
        scene.addChild(GameObject("Skater").addComponent(Transform(Vector3f(2f, 0f, 0f))))
        listOf(third, firstPerson, fixed, GameObject("HUD").also { it.addChild(button) }).forEach { scene.addChild(it) }
        system.init(scene)
    }

    private fun camera(name: String, isDefault: Boolean = false) =
        GameObject(name).addComponent(CameraComponent(isDefault = isDefault)).addComponent(Transform())

    private fun press() {
        pressed = true
        system.update(dt)
        pressed = false
        system.update(dt)
    }

    private val activeName get() = listOf(third, firstPerson, fixed).singleOrNull { it.getComponent<CameraComponent>() === active }?.name

    @Test
    fun action_CyclesThirdPersonFirstPersonFixedAndBack() {
        scene.isRunning = true

        repeat(4) { press() }

        assertEquals(listOf("FirstPersonCamera", "FixedCamera", "Camera", "FirstPersonCamera"), switches)
    }

    @Test
    fun hudButton_IsBoundByNameAndCyclesLikeTheAction() {
        scene.isRunning = true
        system.update(dt)
        val onClick = button.requireComponent<UIButtonComponent>().onClick
        assertNotNull(onClick)

        onClick.orFail()()
        system.update(dt)
        onClick()
        onClick()
        system.update(dt)

        assertEquals(listOf("FirstPersonCamera", "Camera"), switches)
    }

    @Test
    fun editMode_NeitherActionNorClicksSwitch() {
        system.update(dt)
        button.requireComponent<UIButtonComponent>().onClick.orFail()()
        press()

        scene.isRunning = true
        system.update(dt)

        assertEquals(emptyList<String>(), switches)
    }

    @Test
    fun cycleFollowsTheActiveCamera_SoRestartingOnTheDefaultStartsOver() {
        scene.isRunning = true
        press()
        press()
        assertEquals("FixedCamera", activeName)

        active = third.getComponent<CameraComponent>()
        press()
        assertEquals("FirstPersonCamera", activeName)

        active = CameraComponent()
        press()
        assertEquals("Camera", activeName)
    }

    @Test
    fun missingCamerasAreSkipped() {
        scene.removeChild(firstPerson)
        scene.isRunning = true

        press()

        assertEquals("FixedCamera", activeName)
    }

    @Test
    fun firstPersonCamera_SitsAtTheTargetsEyesLookingTheWayItFaces() {
        scene.isRunning = true
        press()

        val t = firstPerson.requireComponent<Transform>()
        val fp = firstPerson.requireComponent<FirstPersonCameraComponent>()
        assertEquals(Vector3f(2f, fp.eyeHeight, fp.forwardOffset), t.translation)
        assertEquals(180f, t.rotation.y, 1e-3f)
        assertEquals(fp.pitch, t.rotation.x, 0f)
        val look = Transform(Vector3f(t.translation)).apply { lookAt(Vector3f(t.translation).add(0f, 0f, 1f)) }
        assertEquals(look.rotation.y, t.rotation.y, 1e-3f)
    }

    @Test
    fun firstPersonCamera_EasesAfterTheTargetOnceSnapped() {
        scene.isRunning = true
        system.update(dt)
        val skater = scene.findFirstByName("Skater").orFail().requireComponent<Transform>()
        skater.translation.add(0f, 0f, 1f)

        system.update(dt)

        val z = firstPerson.requireComponent<Transform>().translation.z
        assertTrue(z > 0.25f && z < 1.25f, "z=$z")
    }

    @Test
    fun editMode_LeavesThePlacedFirstPersonCameraAlone() {
        firstPerson.requireComponent<Transform>().translation.set(5f, 5f, 5f)

        repeat(2) { system.update(dt) }

        assertEquals(Vector3f(5f, 5f, 5f), firstPerson.requireComponent<Transform>().translation)
    }

    @Test
    fun editMode_AnEditMovesThePlacedCameraToItsEyePose() {
        firstPerson.requireComponent<Transform>().translation.set(5f, 5f, 5f)
        system.update(dt)
        val fp = firstPerson.requireComponent<FirstPersonCameraComponent>()

        fp.eyeHeight = 1.2f
        system.update(dt)

        assertEquals(Vector3f(2f, 1.2f, fp.forwardOffset), firstPerson.requireComponent<Transform>().translation)
    }

    @Test
    fun paused_RunsButNeitherSwitchesNorMovesTheCamera() {
        assertTrue(system.runsWhilePaused)
        scene.isRunning = true
        system.update(dt)
        val before = Vector3f(firstPerson.requireComponent<Transform>().translation)
        scene.isPaused = true
        scene.findFirstByName("Skater").orFail().requireComponent<Transform>().translation.add(0f, 0f, 3f)

        press()

        assertEquals(emptyList<String>(), switches)
        assertEquals(before, firstPerson.requireComponent<Transform>().translation)
    }
}

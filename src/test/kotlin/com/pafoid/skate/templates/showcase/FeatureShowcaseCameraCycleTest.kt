package com.pafoid.skate.templates.showcase

import com.pafoid.skate.editor.imgui.components.InputActionRefs
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.CameraCycleComponent
import com.pafoid.skate.engine.ecs.systems.CameraCycleSystem
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.ecs.systems.GameObjectManager
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.events.CameraAction
import com.pafoid.skate.engine.gameplay.camera.CameraCycle
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.ActionInputReader
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.input.FakeRawInput
import com.pafoid.skate.templates.DiskSceneRig
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

class FeatureShowcaseCameraCycleTest {

    private val dir: File = kotlin.io.path.createTempDirectory("showcase-cycle").toFile()

    @AfterEach
    fun cleanup() { runCatching { dir.deleteRecursively() } }

    private val rig = DiskSceneRig(dir, logger = LoggerService().apply { consoleSink = { _, _ -> } })
    private val events = rig.events

    private val raw = FakeRawInput(connected = false)
    private val keys get() = raw.keys

    // Engine.uiSystems adds camera.cycle to every game's actions.
    private val reader = ActionInputReader(raw, ActionMap().also(CameraCycle::bindDefaults))
    private val cameraManager = CameraManager(events)

    private fun loadShowcaseFromDisk(): Scene {
        return rig.load(
            FeatureShowcase.SCENE_NAME,
            listOf(
                GameObjectManager(), TransformSystem(), cameraManager,
                // As Engine wires it: a switch publishes CameraAction.SetCamera, which CameraManager applies.
                CameraCycleSystem(reader, { cameraManager.camera }) { camera, transform -> events.publish(CameraAction.SetCamera(camera, transform)) },
            ),
        )
    }

    /** InputSystem updates the reader first, then the systems run. */
    private fun frame(scene: Scene) {
        reader.update()
        scene.isRunning = true
        rig.systems.update(1f / 60f)
        scene.update(1f / 60f)
    }

    private fun pressC(scene: Scene) {
        keys += 'C'.code
        frame(scene)
        keys.clear()
        frame(scene)
    }

    @Test
    fun CycleObject_ShowsTheActionPicker_AndItsActionCyclesTheShowcaseCamerasInPlay() {
        val scene = loadShowcaseFromDisk()
        val cycleObject = scene.findFirstByName(FeatureShowcase.CAMERA_CYCLE)!!
        val cycle = cycleObject.getComponent<CameraCycleComponent>()!!

        assertTrue(InputActionRefs.isInputActionRef(CameraCycleComponent::class.java.getDeclaredField("actionId")))
        assertEquals(CameraCycle.ACTION, cycle.actionId)
        assertTrue(!InputActionRefs.isUnknown(cycle.actionId, reader.actions.names), "picker shows no unknown-action flag")

        val cameras = FeatureShowcase.CAMERA_CYCLE_CAMERAS.map { scene.findFirstByName(it)!!.getComponent<CameraComponent>()!! }
        assertEquals(4, cameras.size)

        frame(scene)
        events.publish(CameraAction.SetCamera(cameras[0], null))
        frame(scene)
        assertSame(cameras[0], cameraManager.camera)
        pressC(scene)
        assertSame(cameras[1], cameraManager.camera, "C makes [Camera] FirstPerson the active camera")
        pressC(scene)
        assertSame(cameras[2], cameraManager.camera, "C again makes [Surfaces] Camera the active camera")
        pressC(scene)
        assertSame(cameras[3], cameraManager.camera, "C a third time makes [Ratios] Camera (FIT) the active camera")
        pressC(scene)
        assertSame(cameras[0], cameraManager.camera, "C a fourth time returns to Camera")
    }
}

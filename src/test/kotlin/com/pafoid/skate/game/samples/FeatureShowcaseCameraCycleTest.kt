package com.pafoid.skate.game.samples

import com.pafoid.skate.editor.imgui.components.InputActionRefs
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.CameraCycleComponent
import com.pafoid.skate.engine.events.CameraAction
import com.pafoid.skate.engine.ecs.systems.CameraCycleSystem
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.ecs.systems.GameObjectManager
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.gameplay.camera.CameraCycle
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.ActionInputReader
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.input.RawInput
import com.pafoid.skate.templates.createDefaultScenes
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * EDT-119 rule 12: the showcase's `[Camera] Cycle` object, saved and reloaded like the editor opens it. Its `actionId`
 * is an input action reference (the inspector shows the action picker) set to an action the engine defines, and
 * pressing that action's key (C) in Play makes the next camera of its list the active one.
 */
class FeatureShowcaseCameraCycleTest {

    private val dir: File = kotlin.io.path.createTempDirectory("showcase-cycle").toFile()

    @AfterEach
    fun cleanup() { runCatching { dir.deleteRecursively() } }

    private val serializer = Serializer()
    private val logger = LoggerService().apply { consoleSink = { _, _ -> } }
    private val events = EventSystem()
    private val systems = SystemManager()
    private val assets = mockk<AssetsManager>(relaxed = true).also {
        every { it.loadModel(any()) } answers { `3dModel`(firstArg(), skeleton = Skeleton(Bone(0, "root"), 1)) }
        every { it.loadAnimationSync(any()) } answers { Animation("clip", emptyList(), 1f, firstArg()) }
        every { it.getTexture(any()) } answers { Texture(filePath = firstArg()) }
    }
    private val sceneManager = SceneManager(assets, events, serializer, systems, logger)

    /** Keyboard keys held this frame. */
    private val keys = HashSet<Int>()
    private val raw = object : RawInput {
        override fun isKeyDown(key: Int) = key in keys
        override fun wasKeyPressed(key: Int) = key in keys
        override fun isMouseButtonDown(button: Int) = false
        override fun wasMouseButtonPressed(button: Int) = false
        override fun mouseX() = 0f
        override fun mouseY() = 0f
        override fun mouseDeltaX() = 0f
        override fun mouseDeltaY() = 0f
        override fun scrollY() = 0f
        override fun isGamepadConnected(pad: Int) = false
        override fun gamepadAxis(axis: Int, pad: Int) = 0f
        override fun isGamepadButtonDown(button: Int, pad: Int) = false
        override fun wasGamepadButtonPressed(button: Int, pad: Int) = false
    }

    // The engine's action map: Engine.uiSystems adds camera.cycle to every game's actions.
    private val reader = ActionInputReader(raw, ActionMap().also(CameraCycle::bindDefaults))
    private val cameraManager = CameraManager(events)

    private fun loadShowcaseFromDisk(): Scene {
        val engine = mockk<Engine>(relaxed = true)
        every { engine.assetsManager } returns assets
        every { engine.sceneManager } returns sceneManager
        every { engine.logger } returns logger
        val scenesDir = File(dir, "Scenes")
        PrefabsGenerator(engine).apply { projectAssetsDir = File(dir, "Assets").path + File.separator }
            .createDefaultScenes(serializer, scenesDir)
        sceneManager.closeAllScenes()
        listOf(
            GameObjectManager(), TransformSystem(), cameraManager,
            // As Engine wires it: a switch publishes CameraAction.SetCamera, which CameraManager applies.
            CameraCycleSystem(reader, { cameraManager.camera }) { camera, transform -> events.publish(CameraAction.SetCamera(camera, transform)) },
        ).forEach { systems.addSystem(it) }
        systems.start()
        val text = File(scenesDir, "${FeatureShowcase.SCENE_NAME}.scene").readText()
        val scene = serializer.decodeFile<Scene?>(FileKind.SCENE, text)!!
        sceneManager.openScenes(listOf(scene))
        return scene
    }

    /** One Play frame (InputSystem updates the reader first, then the systems run). */
    private fun frame(scene: Scene) {
        reader.update()
        scene.isRunning = true
        systems.update(1f / 60f)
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

        // Selecting it in the editor: the field is an action reference, set to an action the map knows (no flag).
        assertTrue(InputActionRefs.isInputActionRef(CameraCycleComponent::class.java.getDeclaredField("actionId")))
        assertEquals(CameraCycle.ACTION, cycle.actionId)
        assertTrue(!InputActionRefs.isUnknown(cycle.actionId, reader.actions.names), "picker shows no unknown-action flag")

        val cameras = FeatureShowcase.CAMERA_CYCLE_CAMERAS.map { scene.findFirstByName(it)!!.getComponent<CameraComponent>()!! }
        assertEquals(3, cameras.size)

        // Play: the default camera first; C switches to the first-person camera, then the Surfaces follow camera, then back.
        frame(scene)
        events.publish(CameraAction.SetCamera(cameras[0], null))
        frame(scene)
        assertSame(cameras[0], cameraManager.camera)
        pressC(scene)
        assertSame(cameras[1], cameraManager.camera, "C makes [Camera] FirstPerson the active camera")
        pressC(scene)
        assertSame(cameras[2], cameraManager.camera, "C again makes [Surfaces] Camera the active camera")
        pressC(scene)
        assertSame(cameras[0], cameraManager.camera, "C a third time returns to Camera")
    }
}

package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.events.ViewportAction
import com.pafoid.skate.editor.systems.PlayMode
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.editor.ui.actions.PlayRequest
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.events.EngineAction
import com.pafoid.skate.engine.events.SceneAction
import com.pafoid.skate.engine.getComponent
import io.mockk.every
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test
import java.io.File

class SceneSwitchDuringPlayTest {
    private var playing = false
    private val rig = EditorSceneRig { playing }
    private val events = rig.events
    private val sceneManager = rig.sceneManager
    private val cameras = CameraManager(events)
    private val engine = rig.engine.also {
        every { it.paused } returns false
        every { it.cameraManager } returns cameras
    }
    private val undo = rig.undo
    private val playMode = PlayModeHandler(engine, undo).also { it.init() }

    init {
        events.subscribe<EngineAction.SetRuntimePlaying> { playing = it.playing }
        rig.sceneActions(projectIn(null))
        EditorViews.play = playMode
    }

    @AfterEach
    fun tearDown() = EditorViews.reset()

    private fun scene(name: String, y: Float) = Scene(name).apply {
        addChild(GameObject("Box").addComponent(Transform(Vector3f(0f, y, 0f))))
    }

    private fun Scene.boxY() = children.single { it.name == "Box" }.getComponent<Transform>()!!.translation.y

    private fun playOnMain(): Pair<Scene, Scene> {
        val main = scene("Main", 1f)
        val showcase = scene("Showcase", 2f)
        sceneManager.openScene(main)
        sceneManager.openScene(showcase)
        sceneManager.switchScene(main)
        playMode.request(PlayRequest.Play)
        playMode.update()
        main.children[0].getComponent<Transform>()!!.translation.y = -10f
        return main to showcase
    }

    @Test
    fun SceneSwitch_InEdit_SwitchesRightAway() {
        val main = scene("Main", 1f)
        val showcase = scene("Showcase", 2f)
        sceneManager.openScene(main)
        sceneManager.openScene(showcase)
        sceneManager.switchScene(main)

        events.publish(ViewportAction.TabSelected(showcase))

        assertEquals("Showcase", sceneManager.currentScene?.name)
        assertEquals(PlayMode.EDIT, playMode.controller.mode)
    }

    @Test
    fun SceneTabs_CloseAndCloseOthers_TargetTheSceneInTheEvent_AfterTheTabsReorder() {
        val a = scene("A", 0f)
        val b = scene("B", 0f)
        val c = scene("C", 0f)
        val d = scene("D", 0f)
        listOf(a, b, c, d).forEach(sceneManager::openScene)
        // Reordered tabs: an index-based handler would close the wrong scene
        sceneManager.openScenes.apply { clear(); addAll(listOf(d, c, a, b)) }
        sceneManager.switchScene(a)

        events.publish(SceneAction.CloseRequested(c))
        assertEquals(listOf("D", "A", "B"), sceneManager.openScenes.map { it.name })

        events.publish(SceneAction.CloseOthersRequested(b))
        assertEquals(listOf("B"), sceneManager.openScenes.map { it.name })
    }

    @Test
    fun SceneSwitch_TabDuringPlay_StopsRestoresThenSwitches() {
        val (_, showcase) = playOnMain()

        events.publish(ViewportAction.TabSelected(showcase))
        // Nothing happens while ImGui is drawing: the stop and the switch run at the start of the next frame
        assertEquals(PlayMode.PLAYING, playMode.controller.mode)
        assertEquals("Main", sceneManager.currentScene?.name)

        playMode.update()

        assertEquals(PlayMode.EDIT, playMode.controller.mode)
        assertEquals("Showcase", sceneManager.currentScene?.name)
        assertEquals(1f, sceneManager.openScenes.single { it.name == "Main" }.boxY())
        sceneManager.openScenes.forEach { assertFalse(it.isRunning, it.name) }
    }

    @Test
    fun SceneSwitch_TabWhilePaused_AlsoStops() {
        val (_, showcase) = playOnMain()
        every { engine.paused } returns true

        events.publish(ViewportAction.TabSelected(showcase))
        playMode.update()

        assertEquals(PlayMode.EDIT, playMode.controller.mode)
        assertEquals("Showcase", sceneManager.currentScene?.name)
    }

    @Test
    fun SceneSwitch_OpenSceneFileDuringPlay_StopsBeforeOpening() {
        playOnMain()
        val modeWhenOpening = mutableListOf<PlayMode>()
        events.subscribe<SceneAction.OpenFailed> { modeWhenOpening += playMode.controller.mode }

        events.publish(SceneAction.OpenSceneFile(File("missing-${System.nanoTime()}.scene")))
        assertEquals(emptyList<PlayMode>(), modeWhenOpening)
        playMode.update()

        assertEquals(listOf(PlayMode.EDIT), modeWhenOpening)
        assertEquals(1f, sceneManager.openScenes.single { it.name == "Main" }.boxY())
    }

    @Test
    fun SceneSwitch_ScriptSwitchDuringPlay_KeepsPlaying() {
        val (_, showcase) = playOnMain()

        // ScriptingSystem applies a script's Scene.load by switching the SceneManager directly
        sceneManager.switchScene(showcase)
        playMode.update()

        assertEquals(PlayMode.PLAYING, playMode.controller.mode)
        assertEquals("Showcase", sceneManager.currentScene?.name)
        assertEquals(-10f, sceneManager.openScenes.single { it.name == "Main" }.boxY())
    }

    @Test
    fun SceneSwitch_ScriptSwitchDuringPlay_KeepsTheNewScenesCamera() {
        val (_, showcase) = playOnMain()
        val gameCamera = CameraComponent()
        assertFalse(showcase.isRunning)

        cameras.camera = gameCamera
        sceneManager.switchScene(showcase)

        assertSame(gameCamera, cameras.camera)
    }

    @Test
    fun SceneSwitch_InEdit_ShowsTheEditorCamera() {
        val main = scene("Main", 1f)
        val showcase = scene("Showcase", 2f)
        sceneManager.openScene(main)
        sceneManager.openScene(showcase)
        val sceneCamera = CameraComponent()
        cameras.camera = sceneCamera

        sceneManager.switchScene(main)

        assertNotSame(sceneCamera, cameras.camera)
    }

    @Test
    fun SceneSwitch_StopThen_RunsAfterTheRestore() {
        playOnMain()
        var boxYSeenByAction = 0f
        playMode.request(PlayRequest.StopThen { boxYSeenByAction = sceneManager.currentScene!!.boxY() })

        playMode.update()

        assertEquals(1f, boxYSeenByAction)
    }
}

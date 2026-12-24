package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.events.ProjectEvent
import com.pafoid.skate.editor.systems.PlayMode
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.ui.actions.PlayRequest
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.InputSystem
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.events.EngineAction
import com.pafoid.skate.engine.input.InputProvider
import com.pafoid.skate.engine.input.InputTimeline
import com.pafoid.skate.engine.input.NoInputBackend
import com.pafoid.skate.engine.input.TimelineAt
import com.pafoid.skate.engine.input.TimelineEvent
import com.pafoid.skate.engine.input.TimelineInput
import com.pafoid.skate.engine.input.UiNavigationActions
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class PlayModeHandlerTest {
    private val events = EventSystem()
    private val serializer = Serializer()
    private val sceneManager = SceneManager(mockk(relaxed = true), events, serializer, mockk(relaxed = true), mockk(relaxed = true))
    private var playing = false
    private val engine = mockk<Engine>(relaxed = true).also {
        every { it.eventSystem } returns events
        every { it.sceneManager } returns sceneManager
        every { it.serializer } returns serializer
        every { it.runtimePlaying } answers { playing }
        every { it.paused } returns false
    }
    private val undo = mockk<UndoRedoManager>(relaxed = true)
    private val handler = PlayModeHandler(engine, undo).also { it.init() }

    init {
        events.subscribe<EngineAction.SetRuntimePlaying> { playing = it.playing }
    }

    private fun scene(name: String, y: Float) = Scene(name).apply {
        addChild(GameObject("Box").addComponent(Transform(Vector3f(0f, y, 0f))))
    }

    private fun Scene.boxY() = children.single { it.name == "Box" }.requireComponent<Transform>().translation.y

    private fun open(sceneManager: SceneManager): Pair<Scene, Scene> {
        val main = scene("Main", 1f)
        val showcase = scene("Showcase", 2f)
        sceneManager.openScene(main)
        sceneManager.openScene(showcase)
        sceneManager.switchScene(main)
        return main to showcase
    }

    private fun playAndChangeBoth(main: Scene, showcase: Scene) {
        handler.request(PlayRequest.Play)
        handler.update()
        main.children[0].requireComponent<Transform>().translation.y = -10f
        sceneManager.switchScene(showcase)
        showcase.isRunning = true
        showcase.children[0].requireComponent<Transform>().translation.y = -20f
        showcase.addChild(GameObject("Spawned"))
    }

    @Test
    fun PlayModeHandler_ActionsWaitForTheNextFrame() {
        open(sceneManager)
        handler.request(PlayRequest.Play)
        assertEquals(PlayMode.EDIT, handler.controller.mode)
        handler.update()
        assertEquals(PlayMode.PLAYING, handler.controller.mode)
    }

    @Test
    fun PlayModeHandler_StopRestoresEveryOpenSceneAndTheActiveOne() {
        val (main, showcase) = open(sceneManager)
        playAndChangeBoth(main, showcase)

        handler.request(PlayRequest.Stop)
        handler.update()

        assertEquals(PlayMode.EDIT, handler.controller.mode)
        val (newMain, newShowcase) = sceneManager.openScenes
        assertNotSame(main, newMain)
        assertNotSame(showcase, newShowcase)
        assertEquals(listOf("Main", "Showcase"), sceneManager.openScenes.map { it.name })
        assertEquals(1f, newMain.boxY())
        assertEquals(2f, newShowcase.boxY())
        assertEquals(listOf("Box"), newShowcase.children.map { it.name })
        assertEquals("Main", sceneManager.currentScene?.name)
        sceneManager.openScenes.forEach { assertFalse(it.isRunning, it.name) }
        verify { undo.clear() }
    }

    @Test
    fun PlayModeHandler_ResetRestoresEverySceneAndKeepsPlaying() {
        val (main, showcase) = open(sceneManager)
        playAndChangeBoth(main, showcase)

        handler.request(PlayRequest.Reset)
        handler.update()

        assertEquals(PlayMode.PLAYING, handler.controller.mode)
        assertEquals(1f, sceneManager.openScenes[0].boxY())
        assertEquals(2f, sceneManager.openScenes[1].boxY())
        assertEquals("Main", sceneManager.currentScene?.name)
    }

    @Test
    fun PlayModeHandler_SceneClosedDuringPlayIsSkipped() {
        val (main, showcase) = open(sceneManager)
        playAndChangeBoth(main, showcase)
        sceneManager.closeScene(main)

        handler.request(PlayRequest.Stop)
        handler.update()

        assertEquals(listOf("Showcase"), sceneManager.openScenes.map { it.name })
        assertEquals(2f, sceneManager.openScenes[0].boxY())
    }

    @Test
    fun PlayModeHandler_ProjectClosingStopsAtOnceAndDropsQueuedActions() {
        val (main, showcase) = open(sceneManager)
        playAndChangeBoth(main, showcase)
        handler.request(PlayRequest.Reset)

        events.publish(ProjectEvent.Closing(mockk(relaxed = true)))

        assertEquals(PlayMode.EDIT, handler.controller.mode)
        assertEquals(1f, sceneManager.openScenes[0].boxY())
        handler.update()
        assertEquals(PlayMode.EDIT, handler.controller.mode)
    }

    /** A handler whose engine has a real input system, for the Play input take. */
    private inner class Recording(dir: File) {
        val systems = SystemManager().also {
            it.addSystem(InputSystem(InputProvider(LoggerService(), NoInputBackend), events))
        }
        val recorded = ArrayList<File>()
        val handler: PlayModeHandler

        init {
            every { engine.systemManager } returns systems
            handler = PlayModeHandler(engine, undo, projectDir = { dir }, onInputRecorded = { recorded.add(it) })
            handler.init()
            sceneManager.openScene(scene("Main", 1f))
            systems.loadScene(sceneManager.currentScene.orFail())
        }

        fun toggle() {
            handler.request(PlayRequest.ToggleInputRecording)
            handler.update()
        }

        fun frames(n: Int) = repeat(n) { systems.update(1f / 60f) }
    }

    @Test
    fun PlayModeHandler_RecordInputFromEditStartsPlay_AndAClickSavesTheTake(@TempDir dir: File) {
        val r = Recording(dir)
        r.toggle()
        assertEquals(PlayMode.PLAYING, r.handler.controller.mode, "recording from edit mode starts Play")
        assertTrue(r.handler.inputRecorder.isRecording)
        r.frames(3)

        r.toggle()
        assertFalse(r.handler.inputRecorder.isRecording)
        assertEquals(PlayMode.PLAYING, r.handler.controller.mode, "ending the take keeps playing")
        assertEquals(1, r.recorded.size)
        val take = r.recorded.single()
        assertTrue(take.isFile && take.parentFile == File(dir, "Captures/input"), "$take")
    }

    @Test
    fun PlayModeHandler_StoppingPlayEndsAndSavesTheTake(@TempDir dir: File) {
        val r = Recording(dir)
        r.toggle()
        r.frames(2)
        r.handler.request(PlayRequest.Stop)
        r.handler.update()
        assertEquals(PlayMode.EDIT, r.handler.controller.mode)
        assertFalse(r.handler.inputRecorder.isRecording)
        assertEquals(1, r.recorded.size)
    }

    @Test
    fun PlayModeHandler_PlayEndedElsewhereEndsTheTake(@TempDir dir: File) {
        val r = Recording(dir)
        r.toggle()
        r.frames(2)
        events.publish(EngineAction.SetRuntimePlaying(false))
        r.handler.update()
        assertFalse(r.handler.inputRecorder.isRecording)
        assertEquals(1, r.recorded.size)
    }

    @Test
    fun PlayModeHandler_LaunchTimeline_PlaysFromTheNextPlay_AndStopsWithIt(@TempDir dir: File) {
        val r = Recording(dir)
        val input = r.systems.getSystem<InputSystem>().orFail()
        val action = UiNavigationActions.CONFIRM
        val timeline = InputTimeline(
            listOf(
                TimelineEvent(TimelineAt.Seconds(0.05f), action, TimelineInput.Press(true)),
                TimelineEvent(TimelineAt.Seconds(5f), "jump", TimelineInput.Tap),
            ),
        )
        val started = ArrayList<List<String>>()
        r.handler.playInputAtNextPlay(timeline) { started.add(it) }

        r.handler.update()
        r.frames(10)
        assertTrue(started.isEmpty(), "the timeline waits for Play")
        assertFalse(input.reader.isActionDown(action))

        r.handler.request(PlayRequest.Play)
        r.handler.update()
        assertEquals(listOf(listOf("jump")), started, "started once, with the actions the game does not define")
        r.frames(1)
        assertFalse(input.reader.isActionDown(action), "frame 0 is before the first event")
        r.frames(5)
        assertTrue(input.reader.isActionDown(action), "the timeline pressed the action in Play")

        r.handler.request(PlayRequest.Stop)
        r.handler.update()
        r.frames(1)
        assertEquals(null, input.timeline, "stopping Play stops the timeline")
        assertFalse(input.reader.isActionDown(action), "and lets go of its actions")

        r.handler.request(PlayRequest.Play)
        r.handler.update()
        r.frames(6)
        assertEquals(1, started.size, "the launch timeline plays once")
        assertFalse(input.reader.isActionDown(action))
    }
}

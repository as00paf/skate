package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.FirstPersonCameraComponent
import com.pafoid.skate.engine.ecs.components.FollowCameraComponent
import com.pafoid.skate.engine.ecs.components.InputSource
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.input.ContextBlocking
import com.pafoid.skate.engine.input.CursorMode
import com.pafoid.skate.engine.input.FakeInputBackend
import com.pafoid.skate.engine.input.InputContext
import com.pafoid.skate.engine.input.InputProvider
import com.pafoid.skate.engine.input.KeyAction
import com.pafoid.skate.engine.input.Keys
import com.pafoid.skate.engine.input.MouseButtons
import com.pafoid.skate.engine.removeComponent
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class InputSystemCursorCaptureTest {

    private val backend = FakeInputBackend()
    private val provider = InputProvider(mockk<LoggerService>(relaxed = true), backend)
    private val scene = Scene("Level")
    private val player = InputStateComponent(source = InputSource.LOCAL)
    private val camera = CameraComponent()
    private val cameraObject = GameObject("Main Camera").addComponent(camera)
    private var active: CameraComponent? = camera
    private val system = InputSystem(provider, EventSystem(), activeCamera = { active })

    @BeforeEach
    fun setup() {
        provider.attach()
        backend.mouse.orFail().mousePosCallback(0L, 100.0, 100.0)
        scene.children.add(GameObject("Runner").addComponent(player))
        scene.children.add(cameraObject.addComponent(FollowCameraComponent(targetName = "Runner")))
        scene.isRunning = true
        system.init(scene)
    }

    private fun frame(esc: Boolean = false, click: Boolean = false) {
        if (esc) backend.keys.orFail().keyCallback(0L, Keys.ESCAPE, 0, KeyAction.PRESS, 0)
        if (click) backend.mouse.orFail().mouseButtonCallback(0L, MouseButtons.LEFT, KeyAction.PRESS, 0)
        system.update(1f / 60f)
        provider.endFrame()
        if (esc) backend.keys.orFail().keyCallback(0L, Keys.ESCAPE, 0, KeyAction.RELEASE, 0)
        if (click) backend.mouse.orFail().mouseButtonCallback(0L, MouseButtons.LEFT, KeyAction.RELEASE, 0)
    }

    @Test
    fun Play_WithTheActiveCameraFollowingALocalPlayer_CapturesTheCursor() {
        frame()
        assertEquals(CursorMode.CAPTURED, backend.cursor)
        assertTrue(system.reader.isCursorCaptured(), "mouse look reads the deltas")
    }

    @Test
    fun Escape_Releases_ClickInTheGameView_Recaptures() {
        frame()
        frame(esc = true)
        assertEquals(CursorMode.NORMAL, backend.cursor)
        frame()
        assertEquals(CursorMode.NORMAL, backend.cursor, "stays released until a click")
        frame(click = true)
        assertEquals(CursorMode.CAPTURED, backend.cursor)
    }

    @Test
    fun ClickOutsideTheGameView_DoesNotRecapture() {
        frame()
        frame(esc = true)
        backend.mouse.orFail().mousePosCallback(0L, 5000.0, 5000.0)
        frame(click = true)
        assertEquals(CursorMode.NORMAL, backend.cursor)
    }

    @Test
    fun Stop_Releases_AndTheNextPlayCapturesWithoutAClick() {
        frame()
        frame(esc = true)
        scene.isRunning = false
        frame()
        assertEquals(CursorMode.NORMAL, backend.cursor)
        scene.isRunning = true
        frame()
        assertEquals(CursorMode.CAPTURED, backend.cursor)
    }

    @Test
    fun Pause_Releases_Resume_Recaptures() {
        frame()
        scene.isPaused = true
        frame()
        assertEquals(CursorMode.NORMAL, backend.cursor)
        scene.isPaused = false
        frame()
        assertEquals(CursorMode.CAPTURED, backend.cursor)
    }

    @Test
    fun ModalMenu_Releases_ClosingItRecaptures() {
        frame()
        val menu = system.contexts.push(InputContext("pause"), priority = 2000, blocking = ContextBlocking.ALL)
        frame()
        assertEquals(CursorMode.NORMAL, backend.cursor)
        system.contexts.pop(menu)
        frame()
        assertEquals(CursorMode.CAPTURED, backend.cursor)
    }

    @Test
    fun NoCapture_ForAnotherCamera_ANonLocalTarget_OrADisabledInput() {
        active = CameraComponent().also { GameObject("Fly Cam").addComponent(it) }
        frame()
        assertEquals(CursorMode.NORMAL, backend.cursor, "the active camera follows nobody")

        active = camera
        player.source = InputSource.AI
        frame()
        assertEquals(CursorMode.NORMAL, backend.cursor, "an AI drives the target")

        player.source = InputSource.LOCAL
        player.enabled = false
        frame()
        assertEquals(CursorMode.NORMAL, backend.cursor)
        assertEquals(0, backend.cursorSets)
    }

    @Test
    fun FirstPersonCamera_WithLook_Captures() {
        cameraObject.removeComponent<FollowCameraComponent>()
        cameraObject.addComponent(FirstPersonCameraComponent(targetName = "Runner"))
        frame()
        assertEquals(CursorMode.CAPTURED, backend.cursor)
    }

    @Test
    fun GameTurnsCaptureOff_CursorIsReleased() {
        frame()
        system.cursorCapture.enabled = false
        frame()
        assertEquals(CursorMode.NORMAL, backend.cursor)
    }

    @Test
    fun WhileCaptured_ClicksReachTheGame_WhereverTheHiddenPointerIs() {
        frame()
        backend.mouse.orFail().mousePosCallback(0L, 5000.0, 5000.0)
        backend.mouse.orFail().mouseButtonCallback(0L, MouseButtons.LEFT, KeyAction.PRESS, 0)
        assertTrue(system.reader.wasMouseButtonPressed(MouseButtons.LEFT))
        assertTrue(system.reader.isMouseButtonDown(MouseButtons.LEFT))
    }
}

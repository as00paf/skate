package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.FollowCameraComponent
import com.pafoid.skate.engine.ecs.components.FreeFlyCameraComponent
import com.pafoid.skate.engine.ecs.components.InputSource
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.TakeControlComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.camera.TakeControl
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.InputReader
import com.pafoid.skate.engine.ui.UIButtonComponent
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** GPL-62: taking and giving back control of a character (action, button, script), without GL or a window. */
class TakeControlSystemTest {

    private val dt = 1f / 60f
    private var pressed = false
    private val reader = mockk<InputReader>().also {
        every { it.wasActionPressed(any()) } answers { pressed && firstArg<String>() == TakeControl.ACTION }
    }

    private val scene = Scene("test")
    private val free = camera("Camera", Vector3f(0f, 2f, 0f)).addComponent(FreeFlyCameraComponent())
    private val walker = character("Walker", Vector3f(1f, 0f, 0f))
    private val skater = character("Skater", Vector3f(40f, 0f, 0f))
    private val walkerCamera = camera("WalkerCamera", Vector3f(1f, 2f, 4f)).addComponent(FollowCameraComponent(targetName = "Walker"))
    private val skaterCamera = camera("SkaterCamera", Vector3f(40f, 2f, 4f)).addComponent(FollowCameraComponent(targetName = "Skater"))
    private val button = GameObject("WalkButton").addComponent(UIButtonComponent("hud.walk"))
    private val cameras = listOf(free, walkerCamera, skaterCamera)
    private var active: CameraComponent? = free.getComponent<CameraComponent>()
    private val switches = ArrayList<String>()
    private val system = TakeControlSystem(reader, { active }) { camera, transform ->
        val go = cameras.single { it.getComponent<CameraComponent>() === camera }
        assertSame(go.getComponent<Transform>(), transform)
        active = camera
        switches += go.name
    }

    init {
        walker.addComponent(TakeControlComponent(buttonName = "WalkButton"))
        skater.addComponent(TakeControlComponent(cameraName = "SkaterCamera"))
        listOf(free, walker, skater, walkerCamera, skaterCamera, GameObject("HUD").also { it.addChild(button) }).forEach { scene.addChild(it) }
        system.init(scene)
        scene.isRunning = true
    }

    private fun camera(name: String, at: Vector3f) =
        GameObject(name).addComponent(CameraComponent()).addComponent(Transform(at))

    private fun character(name: String, at: Vector3f) =
        GameObject(name).addComponent(Transform(at)).addComponent(InputStateComponent(source = InputSource.NONE))

    private fun press() {
        pressed = true
        system.update(dt)
        pressed = false
    }

    private fun source(go: GameObject) = go.getComponent<InputStateComponent>()!!.source
    private fun control(go: GameObject) = go.getComponent<TakeControlComponent>()!!
    private val fly get() = free.getComponent<FreeFlyCameraComponent>()!!

    @Test
    fun `the action takes the character nearest the view, then gives the free camera back`() {
        press()
        assertEquals(InputSource.LOCAL, source(walker), "the walker gets the input")
        assertEquals(InputSource.NONE, source(skater), "the far skater does not")
        assertTrue(control(walker).controlled)
        assertEquals(listOf("WalkerCamera"), switches, "found by its Follow Camera's target")
        assertFalse(walkerCamera.getComponent<FollowCameraComponent>()!!.state.initialized, "snaps behind the walker")
        assertFalse(fly.enabled, "the free camera holds still, so WASD only walks")

        system.update(dt)
        assertEquals(InputSource.LOCAL, source(walker), "held until pressed again")

        press()
        assertEquals(InputSource.NONE, source(walker))
        assertFalse(control(walker).controlled)
        assertEquals(listOf("WalkerCamera", "Camera"), switches, "the free camera is back")
        assertTrue(fly.enabled)
    }

    @Test
    fun `a script takes and releases control, one character at a time`() {
        control(skater).take()
        system.update(dt)
        assertEquals(InputSource.LOCAL, source(skater))
        assertEquals(listOf("SkaterCamera"), switches, "the camera named on the component")

        control(walker).take()
        system.update(dt)
        assertEquals(InputSource.NONE, source(skater), "taking the walker gives the skater back")
        assertEquals(InputSource.LOCAL, source(walker))
        assertFalse(fly.enabled, "still held")

        control(walker).release()
        system.update(dt)
        assertEquals(InputSource.NONE, source(walker))
        assertEquals("Camera", switches.last(), "back to the camera active before the first take")
        assertTrue(fly.enabled)
    }

    @Test
    fun `the button toggles control, and Stop gives it back`() {
        system.update(dt)
        val onClick = button.getComponent<UIButtonComponent>()!!.onClick
        assertNotNull(onClick, "bound by name")
        onClick!!()
        system.update(dt)
        assertEquals(InputSource.LOCAL, source(walker))

        scene.isRunning = false
        system.update(dt)
        assertEquals(InputSource.NONE, source(walker), "Stop restores the source")
        assertFalse(control(walker).controlled)
        assertTrue(fly.enabled)
    }

    @Test
    fun `a paused Play waits, and a character that had a Local source keeps it`() {
        scene.isPaused = true
        press()
        assertEquals(InputSource.NONE, source(walker), "nothing switches while paused")
        scene.isPaused = false

        walker.getComponent<InputStateComponent>()!!.source = InputSource.LOCAL
        control(walker).toggle()
        system.update(dt)
        control(walker).toggle()
        system.update(dt)
        assertEquals(InputSource.LOCAL, source(walker), "its own source comes back")
    }

    @Test
    fun `a release source hands the character to its AI, and Stop puts the old source back`() {
        control(walker).releaseSource = InputSource.AI
        control(walker).take()
        system.update(dt)
        assertEquals(InputSource.LOCAL, source(walker))
        control(walker).release()
        system.update(dt)
        assertEquals(InputSource.AI, source(walker), "the enemy fights again")

        control(walker).take()
        system.update(dt)
        scene.isRunning = false
        system.update(dt)
        assertEquals(InputSource.AI, source(walker), "Stop restores the source it had when taken")
    }

    @Test
    fun `the nearest character to the view`() {
        val view = Vector3f(10f, 0f, 0f)
        assertEquals(1, TakeControl.nearest(listOf(Vector3f(0f), Vector3f(9f, 0f, 0f), Vector3f(30f, 0f, 0f)), view))
        assertEquals(-1, TakeControl.nearest(emptyList(), view))
    }
}

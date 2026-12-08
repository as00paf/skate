package com.pafoid.skate.editor.gizmos

import com.pafoid.skate.editor.data.EditorInputState
import com.pafoid.skate.editor.settings.EditorSettings
import com.pafoid.skate.editor.systems.EditorSettingsManager
import com.pafoid.skate.editor.systems.GizmoSystem
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.ecs.components.WheelConfig
import com.pafoid.skate.engine.input.InputProvider
import com.pafoid.skate.engine.render.renderer.DebugRenderer
import com.pafoid.skate.engine.utils.Ray
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * PHY-32 through the editor's path: [GizmoSystem.update] each frame with the mouse over the viewport and the Move tool
 * active. The selected car sits at x = 2, turned 90 degrees left (its +X, right, points to world -Z), with two wheels.
 */
class WheelGizmoTest {
    private val debug = mockk<DebugRenderer>(relaxed = true)
    private var ray = Ray(Vector3f(0f, 0f, 10f), Vector3f(0f, 0f, -1f))
    private var down = false
    private var pressed = false
    private val input = mockk<InputProvider>(relaxed = true) {
        every { screenToRay(any()) } answers { ray }
        every { isLeftMouseButtonDown(any()) } answers { down }
        every { leftMouseButtonBeginPress() } answers { pressed }
        every { isInsideViewport() } returns true
        every { isControlKeyDown() } returns false
        every { isKeyPressed(any()) } returns false
    }
    private val scene = Scene("Wheel gizmo")
    private val engine = mockk<Engine>(relaxed = true) {
        every { inputProvider } returns input
        every { sceneManager.currentScene } returns scene
        every { renderer.renderResources.renderers.debug } returns debug
    }
    private val undo = UndoRedoManager(mockk(relaxed = true), mockk(relaxed = true))
    private val settings = mockk<EditorSettingsManager> { every { editorSettings } returns EditorSettings() }
    private val camera = EditorCamera(mockk(relaxed = true), EditorInputState())
    private val gizmos = GizmoSystem(engine, settings, undo, camera, EditorInputState()).apply { usingGizmo = GizmoTool.TRANSLATE_GIZMO }

    private val front = Vector3f(0.8f, 0f, 1.2f)
    private val back = Vector3f(-0.8f, 0f, -1.2f)
    private val vehicle = VehicleComponent().apply {
        wheels.clear()
        wheels += WheelConfig(offset = Vector3f(front), steerable = true)
        wheels += WheelConfig(offset = Vector3f(back), driven = true, suspensionMaxLength = 0.8f)
    }
    private val turn = Quaternionf().rotationY(Math.toRadians(90.0).toFloat())
    private val transform = Transform().apply {
        translation.set(2f, 0f, 0f)
        rotation.set(0f, 90f, 0f)
        worldMatrix.translationRotateScale(translation, turn, Vector3f(1f))
    }
    private val car = GameObject("Car").apply {
        addComponent(transform)
        addComponent(vehicle)
        scene.addChild(this)
        scene.selectedGameObject = this
    }

    init {
        camera.camera.apply {
            fov = 45f
            viewportHeight = 1080
            zoom = 1f
            isOrthographic = false
        }
    }

    private fun world(local: Vector3f) = Vector3f(local).rotate(turn).add(2f, 0f, 0f)

    /** One editor frame with the pointer on the ray from the camera through [target]. */
    private fun frame(target: Vector3f, mouseDown: Boolean, press: Boolean = false) {
        ray = Ray(Vector3f(camera.transform.translation), Vector3f(target).sub(camera.transform.translation).normalize())
        down = mouseDown
        pressed = press
        gizmos.update(1f / 60f)
    }

    private fun dragFrom(from: Vector3f, to: Vector3f) {
        frame(from, mouseDown = false)
        frame(from, mouseDown = true, press = true)
        frame(Vector3f(from).lerp(to, 0.5f), mouseDown = true)
        frame(to, mouseDown = true)
        frame(to, mouseDown = false)
    }

    /** Looks straight down on [at] from 10 m above, so drags move in the horizontal plane. */
    private fun lookDownOn(at: Vector3f) = camera.transform.translation.set(at.x, 10f, at.z)

    @Test
    fun DraggingAWheelHandle_MovesItsOffsetInChassisSpace_OneUndoStep_AndUndoRestoresIt() {
        val handle = world(front)
        lookDownOn(handle)

        // 1 m towards world -Z is 1 m towards the car's right (+X)
        dragFrom(handle, Vector3f(handle).add(0f, 0f, -1f))

        assertTrue(vehicle.wheels[0].offset.distance(Vector3f(front).add(1f, 0f, 0f)) < 1e-3f, "offset ${vehicle.wheels[0].offset}")
        assertEquals(back, vehicle.wheels[1].offset, "the other wheel stays")
        assertEquals(Vector3f(2f, 0f, 0f), transform.translation, "the Move tool must not take the drag")
        assertTrue(scene.isDirty)
        assertEquals(1, undo.getUndoCount(), "one drag, one undo step")

        undo.undo()
        assertEquals(front, vehicle.wheels[0].offset)
        assertTrue(vehicle.wheels[0].steerable, "the rest of the wheel comes back too")
        undo.redo()
        assertTrue(vehicle.wheels[0].offset.distance(Vector3f(front).add(1f, 0f, 0f)) < 1e-3f)
    }

    @Test
    fun ASecondDrag_LeavesTheFirstUndoStepIntact() {
        val handle = world(back)
        lookDownOn(handle)
        dragFrom(handle, Vector3f(handle).add(1f, 0f, 0f))
        undo.undo()
        assertEquals(back, vehicle.wheels[1].offset)

        // The list now holds the wheels the undo put back; a new drag must not change them in place
        dragFrom(handle, Vector3f(handle).add(0f, 0f, 2f))
        undo.undo()
        assertEquals(back, vehicle.wheels[1].offset)
        undo.redo()
        assertTrue(vehicle.wheels[1].offset.distance(Vector3f(back).add(-2f, 0f, 0f)) < 1e-3f, "offset ${vehicle.wheels[1].offset}")
    }

    @Test
    fun AClickWithoutMoving_RecordsNothing_AndAMissDoesNotGrabAWheel() {
        val handle = world(front)
        lookDownOn(handle)
        dragFrom(handle, handle)
        assertEquals(0, undo.getUndoCount())

        lookDownOn(Vector3f(10f, 0f, 10f))
        dragFrom(Vector3f(10f, 0f, 10f), Vector3f(11f, 0f, 10f))
        assertEquals(front, vehicle.wheels[0].offset)
        assertEquals(back, vehicle.wheels[1].offset)
    }

    @Test
    fun HandlesAndWheels_AreDrawnAtTheMounts_InEditModeOnly() {
        lookDownOn(world(front))
        frame(Vector3f(10f, 0f, 10f), mouseDown = false)
        val ends = mutableListOf<Vector3f>()
        verify { debug.addLine3D(capture(ends), capture(ends), WheelGizmo.WIRE, any()) }
        // The suspension line starts at each mount
        assertTrue(ends.any { it.distance(world(front)) < 1e-4f }, "front mount among the wheel lines")
        assertTrue(ends.any { it.distance(world(back)) < 1e-4f }, "back mount among the wheel lines")
        // ... and ends at the hub, the suspension's full extension below it (PHY-19c; EDT-151)
        vehicle.wheels.forEachIndexed { i, wheel ->
            val hub = world(if (i == 0) front else back).sub(0f, wheel.suspensionMaxLength, 0f)
            assertTrue(ends.any { it.distance(hub) < 1e-4f }, "hub of wheel $i at ${wheel.suspensionMaxLength} m below its mount: $ends")
        }

        clearMocks(debug, answers = false)
        scene.isRunning = true
        frame(world(front), mouseDown = true, press = true)
        verify(exactly = 0) { debug.addLine3D(any(), any(), WheelGizmo.WIRE, any()) }
        assertEquals(front, vehicle.wheels[0].offset)
        assertFalse(scene.isDirty)
    }
}

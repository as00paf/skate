package com.pafoid.skate.editor.gizmos

import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.input.InputProvider
import com.pafoid.skate.engine.utils.Ray
import io.mockk.every
import io.mockk.mockk
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

class RotationGizmoTest {
    private val cameraPosition = Vector3f(0f, CAMERA_HEIGHT, 0f)
    private val camera = CameraComponent()
    private val radius = GizmoMath.gizmoSize(camera, CAMERA_HEIGHT)
    private var ray = Ray(Vector3f(cameraPosition), Vector3f(0f, -1f, 0f))
    private var down = false
    private val input = mockk<InputProvider>(relaxed = true) {
        every { screenToRay(any()) } answers { ray }
        every { isLeftMouseButtonDown(any()) } answers { down }
        every { leftMouseButtonBeginPress() } answers { down }
        every { isInsideViewport() } returns true
    }
    private val scene = Scene("Rotation gizmo")
    private val engine = mockk<Engine>(relaxed = true) {
        every { inputProvider } returns input
        every { sceneManager.currentScene } returns scene
    }
    private val undo = UndoRedoManager(mockk(relaxed = true), mockk(relaxed = true))
    private val gizmo = RotationGizmo(engine, undo, mockk(relaxed = true))
    private val transform = Transform()
    private val target = GameObject("Target").addComponent(transform).also(scene::addChild)

    init {
        EditorViews.session = EditorSession(engine, mockk(relaxed = true), undo)
    }

    @AfterEach
    fun resetViews() = EditorViews.reset()

    private fun pointAt(yawDegrees: Float) {
        val yaw = Math.toRadians(yawDegrees.toDouble()).toFloat()
        ray = Ray(Vector3f(radius * cos(yaw), CAMERA_HEIGHT, -radius * sin(yaw)), Vector3f(0f, -1f, 0f))
        gizmo.update(listOf(target), camera, cameraPosition)
    }

    private fun dragYaw(toDegrees: Int, eachStep: () -> Unit = {}) {
        down = true
        for (yaw in 0..toDegrees step STEP) {
            pointAt(yaw.toFloat())
            eachStep()
        }
    }

    private fun release() {
        down = false
        gizmo.update(listOf(target), camera, cameraPosition)
    }

    @Test
    fun Drag_AroundYPastAHalfTurn_ReadsOneContinuousAngle() {
        dragYaw(200)

        assertTrue(transform.rotation.equals(Vector3f(0f, 200f, 0f), 0.01f), "${transform.rotation}")
    }

    @Test
    fun Drag_OfATiltedObject_TurnsItsExactOrientationWithoutJumpsInTheAngles() {
        val start = Quaternionf().rotationXYZ(0.3f, 1.2f, -0.4f)
        transform.setOrientation(start)
        val previous = Vector3f(transform.rotation)

        dragYaw(120) {
            val change = Vector3f(transform.rotation).sub(previous)
            assertTrue(maxOf(abs(change.x), abs(change.y), abs(change.z)) < 90f, "$previous to ${transform.rotation}")
            previous.set(transform.rotation)
        }

        val expected = Quaternionf().rotationY(Math.toRadians(120.0).toFloat()).mul(start)
        assertTrue(abs(expected.dot(Quaternionf(transform.orientation))) > 1f - 1e-5f)
    }

    @Test
    fun Drag_InLocalSpace_TurnsAroundTheObjectsOwnAxis() {
        gizmo.localSpace = true
        val start = Quaternionf().rotationX(Math.toRadians(-90.0).toFloat())
        transform.setOrientation(start)

        dragYaw(40)

        val expected = Quaternionf(start).rotateZ(Math.toRadians(40.0).toFloat())
        assertTrue(abs(expected.dot(Quaternionf(transform.orientation))) > 1f - 1e-5f)
    }

    @Test
    fun Release_RecordsOneUndoStepThatRestoresTheStartPoseExactly() {
        transform.setOrientation(Quaternionf().rotationXYZ(0.3f, 1.5706f, -0.4f))
        val rotation = Vector3f(transform.rotation)
        val orientation = Quaternionf(transform.orientation)

        dragYaw(60)
        release()
        undo.undo()

        assertEquals(rotation, transform.rotation)
        assertEquals(orientation, Quaternionf(transform.orientation))
    }
}

private const val CAMERA_HEIGHT = 10f
private const val STEP = 20

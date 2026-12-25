package com.pafoid.skate.editor.gizmos

import com.pafoid.skate.editor.data.EditorInputState
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.editor.ui.windows.viewport.SceneViewport
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.TransformSystem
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

class ChildGizmoTest {
    private val camera = CameraComponent()
    private val size = GizmoMath.gizmoSize(camera, HEIGHT)
    private var ray = Ray(Vector3f(), Vector3f(0f, -1f, 0f))
    private var down = false
    private val input = mockk<InputProvider>(relaxed = true) {
        every { screenToRay(any()) } answers { ray }
        every { isLeftMouseButtonDown(any()) } answers { down }
        every { leftMouseButtonBeginPress() } answers { down }
        every { isInsideViewport() } returns true
    }
    private val scene = Scene("Child gizmo")
    private val engine = mockk<Engine>(relaxed = true) {
        every { inputProvider } returns input
        every { sceneManager.currentScene } returns scene
    }
    private val undo = UndoRedoManager(mockk(relaxed = true), mockk(relaxed = true))
    private val parent = Transform(Vector3f(4f, 0f, 2f), Vector3f(2f), Vector3f(0f, 90f, 0f))
    private val rack = GameObject("Rack").addComponent(parent).also(scene::addChild)
    private val near = child("Near", Vector3f(-3f, 1f, 0f))
    private val far = child("Far", Vector3f(-3f, 1f, 1f))
    private val nearPlace = Vector3f(4f, 2f, 8f)
    private val farPlace = Vector3f(6f, 2f, 8f)

    init {
        EditorViews.session = EditorSession(engine, mockk(relaxed = true), undo)
        updateMatrices()
    }

    @AfterEach
    fun resetViews() = EditorViews.reset()

    private fun child(name: String, at: Vector3f) = GameObject(name).addComponent(Transform(at)).also(rack::addChild)

    private fun GameObject.transform() = components.filterIsInstance<Transform>().single()

    private fun updateMatrices() =
        listOf(parent, near.transform(), far.transform()).forEach(TransformSystem()::updateTransform)

    private fun place(go: GameObject) = go.transform().worldMatrix.getTranslation(Vector3f())

    private fun turn(go: GameObject) = go.transform().worldMatrix.getNormalizedRotation(Quaternionf())

    private fun drag(pivot: Vector3f, from: Vector3f, to: Vector3f, update: (Vector3f) -> Unit) {
        val eye = Vector3f(pivot).add(0f, HEIGHT, 0f)
        down = true
        for (offset in listOf(from, Vector3f(from).lerp(to, 0.5f), to)) {
            ray = Ray(Vector3f(eye).add(offset), Vector3f(0f, -1f, 0f))
            update(eye)
            updateMatrices()
        }
        down = false
        update(eye)
    }

    private fun assertNear(expected: Vector3f, actual: Vector3f) =
        assertTrue(expected.distance(actual) < 1e-3f, "expected $expected, was $actual")

    private fun assertTurned(degrees: Float, go: GameObject) {
        val expected = Quaternionf().rotationY(Math.toRadians(degrees.toDouble()).toFloat())
        assertTrue(abs(expected.dot(turn(go))) > 1f - 1e-5f, "${turn(go)}")
    }

    @Test
    fun Rings_AroundAChild_TurnItWhereItStands() {
        val gizmo = RotationGizmo(engine, undo, mockk(relaxed = true))

        drag(nearPlace, Vector3f(size, 0f, 0f), Vector3f(0f, 0f, -size)) {
            gizmo.update(listOf(near), camera, it)
        }

        assertTurned(180f, near)
        assertNear(nearPlace, place(near))
    }

    @Test
    fun Rings_AboutASceneAxisTheParentIsTiltedAgainst_TurnAboutThatAxis() {
        parent.setEulerDegrees(90f, 0f, 0f)
        updateMatrices()
        val start = turn(near)
        val gizmo = RotationGizmo(engine, undo, mockk(relaxed = true))

        drag(place(near), Vector3f(size, 0f, 0f), Vector3f(0f, 0f, -size)) {
            gizmo.update(listOf(near), camera, it)
        }

        val expected = Quaternionf().rotationY(Math.toRadians(90.0).toFloat()).mul(start)
        assertTrue(abs(expected.dot(turn(near))) > 1f - 1e-5f, "${turn(near)}")
    }

    @Test
    fun Rings_AroundTwoChildren_TurnThemAboutTheirMiddleInTheScene() {
        val gizmo = RotationGizmo(engine, undo, mockk(relaxed = true))
        val middle = Vector3f(5f, 2f, 8f)

        drag(middle, Vector3f(size, 0f, 0f), Vector3f(0f, 0f, -size)) {
            gizmo.update(listOf(near, far), camera, it)
        }

        assertNear(Vector3f(5f, 2f, 9f), place(near))
        assertNear(Vector3f(5f, 2f, 7f), place(far))
    }

    @Test
    fun ScaleHandle_OfAChild_LiesAlongTheAxisItScales() {
        val gizmo = ScaleGizmo(engine, undo, mockk(relaxed = true)).apply { localSpace = false }

        drag(nearPlace, Vector3f(0f, 0f, -size), Vector3f(0f, 0f, -1.5f * size)) {
            gizmo.update(listOf(near), camera, it)
        }

        assertNear(Vector3f(1.5f, 1f, 1f), near.transform().scale)
        assertNear(nearPlace, place(near))
    }

    @Test
    fun ScaleHandle_OfTwoChildren_SpreadsThemAlongItInTheScene() {
        val gizmo = ScaleGizmo(engine, undo, mockk(relaxed = true)).apply { localSpace = false }

        drag(Vector3f(5f, 2f, 8f), Vector3f(size, 0f, 0f), Vector3f(2f * size, 0f, 0f)) {
            gizmo.update(listOf(near, far), camera, it)
        }

        assertNear(Vector3f(3f, 2f, 8f), place(near))
        assertNear(Vector3f(7f, 2f, 8f), place(far))
    }

    @Test
    fun Focus_OnAChild_LooksAtItsPlaceInTheScene() {
        val editorCamera = EditorCamera(engine, EditorInputState())
        scene.selectedGameObject = far

        SceneViewport(engine, editorCamera, mockk(relaxed = true), mockk(relaxed = true)).focusSelected()

        val eye = editorCamera.transform.translation
        val forward = EditorVisuals.viewBasis(editorCamera.transform.rotation).forward
        val toChild = Vector3f(farPlace).sub(eye)
        assertTrue(toChild.length() < 10f, "$eye")
        assertEquals(1f, toChild.normalize().dot(forward), 1e-3f)
    }
}

private const val HEIGHT = 10f

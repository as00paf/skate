package com.pafoid.skate.editor.gizmos

import com.pafoid.skate.editor.data.EditorInputState
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.settings.EditorSettings
import com.pafoid.skate.editor.systems.EditorSettingsManager
import com.pafoid.skate.editor.systems.GizmoSystem
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.input.InputProvider
import com.pafoid.skate.engine.render.renderer.DebugRenderer
import com.pafoid.skate.engine.utils.Ray
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

class ColliderGizmoTest {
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
    private val scene = Scene("Collider gizmo")
    private val events = EventSystem(mockk(relaxed = true))
    private val engine = mockk<Engine>(relaxed = true) {
        every { inputProvider } returns input
        every { eventSystem } returns events
        every { sceneManager.currentScene } returns scene
        every { renderer.renderResources.renderers.debug } returns debug
    }
    private val undo = UndoRedoManager(mockk(relaxed = true), mockk(relaxed = true))
    init {
        EditorViews.session = EditorSession(engine, mockk(relaxed = true), undo)
    }

    @AfterEach
    fun resetViews() = EditorViews.reset()
    private val settings = mockk<EditorSettingsManager> { every { editorSettings } returns EditorSettings() }
    private val camera = EditorCamera(mockk(relaxed = true), EditorInputState())
    private val gizmos = GizmoSystem(engine, settings, undo, camera, EditorInputState()).apply { usingGizmo = GizmoTool.TRANSLATE_GIZMO }

    private val box = BoxCollider3D(Vector3f(0.5f, 0.5f, 0.5f))
    private val transform = Transform().apply {
        translation.set(2f, 0f, 0f)
        scale.set(2f, 1f, 1f)
        worldMatrix.translation(translation).scale(scale)
    }
    private val crate = GameObject("Crate").apply {
        addComponent(transform)
        addComponent(box)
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

    private fun frame(target: Vector3f, mouseDown: Boolean, press: Boolean = false) {
        ray = Ray(Vector3f(camera.transform.translation), Vector3f(target).sub(camera.transform.translation).normalize())
        down = mouseDown
        pressed = press
        gizmos.update(1f / 60f)
    }

    private fun dragFrom(from: Vector3f, to: Vector3f) {
        frame(from, mouseDown = false)
        frame(from, mouseDown = true, press = true)
        frame(to, mouseDown = true)
        frame(to, mouseDown = false)
    }

    @Test
    fun SelectedCollider_DrawsAsAWireframeInWorldSpace() {
        camera.transform.translation.set(3f, 0f, 10f)
        frame(Vector3f(0f, 5f, 0f), mouseDown = false)

        val ends = mutableListOf<Vector3f>()
        verify { debug.addLine3D(capture(ends), capture(ends), ColliderGizmo.WIRE, any()) }
        assertTrue(ends.any { it.distance(Vector3f(3f, 0.5f, 0.5f)) < 1e-4f }, "corner (3, 0.5, 0.5) among $ends")
        assertTrue(ends.none { it.x < 1f - 1e-4f || it.x > 3f + 1e-4f }, "the box spans x 1..3")
    }

    @Test
    fun FaceHandleDrag_ResizesThatSide_OneUndoStep_AndTheObjectStaysPut() {
        gizmos.usingGizmo = GizmoTool.NONE
        camera.transform.translation.set(3f, 0f, 10f)

        dragFrom(Vector3f(3f, 0f, 0f), Vector3f(4f, 0f, 0f))

        assertEquals(0.75f, box.halfExtents.x, 1e-3f)
        assertEquals(0.25f, box.offset.x, 1e-3f)
        assertEquals(Vector3f(2f, 0f, 0f), transform.translation)
        assertTrue(scene.isDirty)
        assertEquals(1, undo.getUndoCount(), "one drag, one undo step")

        undo.undo()
        assertEquals(Vector3f(0.5f, 0.5f, 0.5f), box.halfExtents)
        assertEquals(Vector3f(), box.offset)
        undo.redo()
        assertEquals(0.75f, box.halfExtents.x, 1e-3f)
    }

    @Test
    fun CentreHandleDrag_MovesTheOffsetInTheViewPlane() {
        gizmos.usingGizmo = GizmoTool.NONE
        camera.transform.translation.set(2f, 5f, 10f)

        dragFrom(Vector3f(2f, 0f, 0f), Vector3f(2.5f, 0f, 0f))

        assertEquals(0.25f, box.offset.x, 1e-3f)
        assertEquals(0f, box.offset.y, 1e-3f)
        assertEquals(Vector3f(0.5f, 0.5f, 0.5f), box.halfExtents)
        undo.undo()
        assertEquals(Vector3f(), box.offset)
    }

    @Test
    fun MoveTool_CentreAndArrowOverTheCollidersHandles_MoveTheObject() {
        camera.transform.translation.set(3f, 0f, 10f)

        dragFrom(Vector3f(2f, 0f, 0f), Vector3f(2.5f, 0f, 0f))
        val centre = Vector3f(transform.translation)
        transform.translation.set(2f, 0f, 0f)
        dragFrom(Vector3f(3f, 0f, 0f), Vector3f(4f, 0f, 0f))

        assertTrue(centre.x > 2.4f, "$centre")
        assertEquals(3f, transform.translation.x, 1e-3f)
        assertColliderUntouched()
    }

    @Test
    fun ScaleTool_CentreOverTheCollidersHandle_ScalesTheObject() {
        gizmos.usingGizmo = GizmoTool.SCALE_GIZMO
        camera.transform.translation.set(2f, 5f, 10f)
        every { input.getMouseDy() } returns -50f

        dragFrom(Vector3f(2f, 0f, 0f), Vector3f(2f, 0.5f, 0f))

        assertTrue(transform.scale.y > 1.4f, "${transform.scale}")
        assertEquals(2f, transform.scale.x / transform.scale.y, 1e-3f)
        assertColliderUntouched()
    }

    @ParameterizedTest
    @ValueSource(ints = [GizmoTool.TRANSLATE_GIZMO, GizmoTool.SCALE_GIZMO, GizmoTool.NONE])
    fun LockedObject_NeitherItNorItsColliderFollowsADrag(tool: Int) {
        gizmos.usingGizmo = tool
        crate.isLocked = true
        dragFrom(Vector3f(2f, 0f, 0f), Vector3f(2.5f, 0.5f, 0f))

        assertEquals(Vector3f(2f, 0f, 0f), transform.translation)
        assertEquals(Vector3f(2f, 1f, 1f), transform.scale)
        assertColliderUntouched()
    }

    private fun assertColliderUntouched() {
        assertEquals(Vector3f(0.5f, 0.5f, 0.5f), box.halfExtents)
        assertEquals(Vector3f(), box.offset)
    }

    @Test
    fun PressAwayFromHandles_LeavesTheColliderToTheTools() {
        camera.transform.translation.set(3f, 0f, 10f)

        dragFrom(Vector3f(0f, 3f, 0f), Vector3f(1f, 3f, 0f))

        assertEquals(Vector3f(0.5f, 0.5f, 0.5f), box.halfExtents)
        assertEquals(0, undo.getUndoCount())
    }

    @Test
    fun WhilePlaying_NoHandles() {
        camera.transform.translation.set(3f, 0f, 10f)
        scene.isRunning = true

        dragFrom(Vector3f(3f, 0f, 0f), Vector3f(4f, 0f, 0f))

        assertEquals(Vector3f(0.5f, 0.5f, 0.5f), box.halfExtents)
    }
}

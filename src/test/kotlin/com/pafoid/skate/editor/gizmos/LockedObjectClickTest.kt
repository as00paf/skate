package com.pafoid.skate.editor.gizmos

import com.pafoid.skate.editor.data.EditorInputState
import com.pafoid.skate.editor.imgui.ImGuiTestHarness
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.settings.EditorSettings
import com.pafoid.skate.editor.systems.EditorSettingsManager
import com.pafoid.skate.editor.systems.GizmoSystem
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.editor.ui.windows.viewport.ViewportRenderer
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.PointLightComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.input.InputProvider
import com.pafoid.skate.engine.input.KeyAction
import com.pafoid.skate.engine.input.MouseButtons
import com.pafoid.skate.engine.input.ViewRect
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UIImageComponent
import com.pafoid.skate.engine.ui.UiLayoutSystem
import com.pafoid.skate.engine.ui.UiScreenSize
import imgui.ImGui
import imgui.flag.ImGuiWindowFlags
import io.mockk.every
import io.mockk.mockk
import org.joml.Matrix4f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension

class LockedObjectClickTest {
    @JvmField
    @RegisterExtension
    val imgui = ImGuiTestHarness.PerTest(WIDTH, HEIGHT)

    private val scene = Scene("Locked")
    private val input = InputProvider(LoggerService(), mockk(relaxed = true)).apply {
        mouseListener.setViewRect(ViewRect(0f, 0f, WIDTH, HEIGHT))
        mouseListener.mousePosCallback(0L, WIDTH / 2.0, HEIGHT / 2.0)
    }
    private val events = EventSystem(mockk(relaxed = true))
    private val engine = mockk<Engine>(relaxed = true) {
        every { inputProvider } returns input
        every { eventSystem } returns events
        every { sceneManager.currentScene } returns scene
        every { renderer.readPixel(any(), any()) } returns NOTHING_DRAWN
    }
    private val undo = UndoRedoManager(mockk(relaxed = true), mockk(relaxed = true))
    private val settings = mockk<EditorSettingsManager> { every { editorSettings } returns EditorSettings() }
    private val state = EditorInputState()
    private val gizmos by lazy {
        val camera = EditorCamera(engine, state).apply {
            transform.translation.set(0f, 0f, DISTANCE)
            camera.projection.set(Matrix4f().perspective(1f, WIDTH / HEIGHT, 0.1f, 100f))
            camera.view.set(Matrix4f().translation(0f, 0f, -DISTANCE))
        }
        GizmoSystem(engine, settings, undo, camera, state).apply { usingGizmo = GizmoTool.SELECTION_GIZMO }
    }

    private val view = ViewportRenderer(engine).apply {
        imageSizeX = WIDTH
        imageSizeY = HEIGHT
    }
    private val rectGizmo = UiRectGizmo(view)

    init {
        EditorViews.session = EditorSession(engine, mockk(relaxed = true), undo)
    }

    @AfterEach
    fun resetViews() = EditorViews.reset()

    private fun clickTheIcon() {
        input.mouseListener.mouseButtonCallback(0L, MouseButtons.LEFT, KeyAction.PRESS, 0)
        gizmos.update(1f / 60f)
        input.endFrame()
        input.mouseListener.mouseButtonCallback(0L, MouseButtons.LEFT, KeyAction.RELEASE, 0)
        input.endFrame()
    }

    private fun assertLockStopsTheIconClick(go: GameObject) {
        scene.addChild(go)
        go.isLocked = true
        clickTheIcon()
        assertNull(scene.selectedGameObject, "locked")

        go.isLocked = false
        clickTheIcon()
        assertSame(go, scene.selectedGameObject, "unlocked")
    }

    @Test
    fun Click_OnALockedLight_DoesNotSelectIt() =
        assertLockStopsTheIconClick(GameObject("Light").addComponent(Transform()).addComponent(PointLightComponent()))

    @Test
    fun Click_OnALockedCamera_DoesNotSelectIt() =
        assertLockStopsTheIconClick(GameObject("Camera").addComponent(Transform()).addComponent(CameraComponent()))

    private val button = GameObject("Button")
        .addComponent(UIElementComponent().placed(0f, 0f, 300f, 300f, 200f, 100f)).addComponent(UIImageComponent())
    private val hud = GameObject("Hud").addComponent(UICanvasComponent()).also { it.addChild(button) }

    private fun uiFrame() = ImGuiTestHarness.frame {
        ImGui.setNextWindowPos(0f, 0f)
        ImGui.setNextWindowSize(WIDTH, HEIGHT)
        ImGui.begin("View", ImGuiWindowFlags.NoDecoration or ImGuiWindowFlags.NoMove)
        rectGizmo.render(scene)
        ImGui.end()
    }

    private fun showHud() {
        scene.addChild(hud)
        UiLayoutSystem(screen = { UiScreenSize(0, 0) }).layoutCanvas(hud, UiScreenSize(WIDTH.toInt(), HEIGHT.toInt()))
    }

    private fun dragButton(dx: Float) {
        val k = hud.requireComponent<UICanvasComponent>().scale
        val rect = button.requireComponent<UIElementComponent>().rect
        val x = (rect.x + rect.w / 2f) * k
        val y = (rect.y + rect.h / 2f) * k
        val io = ImGui.getIO()
        io.addMousePosEvent(x, y)
        repeat(2) { uiFrame() }
        io.addMouseButtonEvent(0, true)
        uiFrame()
        io.addMousePosEvent(x + dx, y)
        uiFrame()
        io.addMouseButtonEvent(0, false)
        uiFrame()
    }

    @Test
    fun Click_OnALockedUiElement_DoesNotSelectIt() {
        showHud()
        button.isLocked = true
        dragButton(0f)
        assertNull(scene.selectedGameObject, "locked")

        button.isLocked = false
        dragButton(0f)
        assertSame(button, scene.selectedGameObject, "unlocked")
    }

    @Test
    fun Drag_OnTheHandlesOfALockedUiElement_MovesNothing() {
        showHud()
        val element = button.requireComponent<UIElementComponent>()
        val x = element.x
        scene.selectedGameObject = button
        button.isLocked = true
        dragButton(80f)
        assertEquals(x, element.x, "locked")
        assertEquals(0, undo.getUndoCount())

        button.isLocked = false
        dragButton(80f)
        assertEquals(1, undo.getUndoCount(), "unlocked: x ${element.x}")
    }

    private companion object {
        const val WIDTH = 1280f
        const val HEIGHT = 720f
        const val DISTANCE = 10f
        const val NOTHING_DRAWN = -1
    }
}

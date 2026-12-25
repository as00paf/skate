package com.pafoid.skate.editor.gizmos

import com.pafoid.skate.editor.data.EditorInputState
import com.pafoid.skate.editor.data.ViewportFocusReport
import com.pafoid.skate.editor.imgui.ImGuiCaptureHooks
import com.pafoid.skate.editor.imgui.ImGuiTestHarness
import com.pafoid.skate.editor.settings.EditorSettings
import com.pafoid.skate.editor.systems.EditorSettingsManager
import com.pafoid.skate.editor.ui.handlers.EditorInputHandler
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.input.InputProvider
import com.pafoid.skate.engine.input.KeyAction
import com.pafoid.skate.engine.input.MouseButtons
import com.pafoid.skate.engine.input.PointerSource
import com.pafoid.skate.engine.input.ViewRect
import imgui.ImGui
import imgui.flag.ImGuiCond
import imgui.flag.ImGuiWindowFlags
import io.mockk.every
import io.mockk.mockk
import org.joml.Matrix4f
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource

class CoveredViewportTest {
    enum class Cover { WINDOW, MENU_OF_THE_VIEW, POPUP_OF_ANOTHER_WINDOW }

    enum class Handles { MOVE, ROTATE, SCALE }

    @JvmField
    @RegisterExtension
    val imgui = ImGuiTestHarness.PerTest(WIDTH, HEIGHT)

    private val input = InputProvider(LoggerService(), mockk(relaxed = true))
    private val focus = ViewportFocusReport()
    private val state = EditorInputState()
    private val scene = Scene("Covered viewport")
    private val before = GameObject("Selected").also(scene::addChild)
    private val behind = GameObject("Behind").addComponent(Transform()).also(scene::addChild)
    private val engine = mockk<Engine>(relaxed = true) {
        every { inputProvider } returns input
        every { sceneManager.currentScene } returns scene
        every { renderer.readPixel(any(), any()) } returns behind.uId
    }
    private val settings = mockk<EditorSettingsManager>(relaxed = true) {
        every { editorSettings } returns EditorSettings()
    }
    private val handler = EditorInputHandler(state, engine, settings, focus)
    private val camera = EditorCamera(engine, state).apply {
        transform.translation.set(0f, 0f, DISTANCE)
        camera.projection.set(Matrix4f().perspective(1f, WIDTH / HEIGHT, 0.1f, 100f))
        camera.view.set(Matrix4f().translation(0f, 0f, -DISTANCE))
    }
    private val select = SelectionGizmo(mockk(relaxed = true), engine).apply { inUse = true }
    private val move = TranslateGizmo(engine, mockk(relaxed = true), mockk(relaxed = true))
    private val rotate = RotationGizmo(engine, mockk(relaxed = true), mockk(relaxed = true))
    private val scale = ScaleGizmo(engine, mockk(relaxed = true), mockk(relaxed = true))
    private var tool: () -> Unit = {}
    private var cover: Cover? = null
    private var opening = true

    init {
        ImGuiCaptureHooks.install(input, { false }, { false }, { !focus.pointerOver })
        input.mouseListener.pointerSource = PointerSource { out ->
            out[0] = ImGui.getMousePosX()
            out[1] = ImGui.getMousePosY()
        }
        input.mouseListener.setViewRect(ViewRect(0f, 0f, WIDTH, HEIGHT))
        scene.selectedGameObject = before
    }

    private fun frame() {
        handler.update()
        camera.update(1f / 60f)
        tool()
        ImGuiTestHarness.frame {
            focus.beginFrame()
            ImGui.setNextWindowPos(0f, 0f)
            ImGui.setNextWindowSize(WIDTH, HEIGHT)
            ImGui.begin("View", VIEW_FLAGS)
            if (cover == Cover.MENU_OF_THE_VIEW) popup()
            focus.trackPointer()
            focus.report(focused = true, hovered = true)
            ImGui.end()
            if (cover == Cover.WINDOW) window { ImGui.button("Held", COVER_WIDTH - 40f, 200f) }
            if (cover == Cover.POPUP_OF_ANOTHER_WINDOW) window { popup() }
        }
        input.endFrame()
    }

    private fun window(content: () -> Unit) {
        ImGui.setNextWindowPos(COVER_X, 100f, ImGuiCond.Always)
        ImGui.setNextWindowSize(COVER_WIDTH, 700f)
        ImGui.begin("Floating", ImGuiWindowFlags.NoMove)
        content()
        ImGui.end()
    }

    private fun popup() {
        if (opening) ImGui.openPopup("Menu")
        opening = false
        ImGui.setNextWindowPos(COVER_X, 100f)
        ImGui.setNextWindowSize(COVER_WIDTH, 700f)
        if (ImGui.beginPopup("Menu")) {
            ImGui.text("Item")
            ImGui.endPopup()
        }
    }

    private fun cover(with: Cover?) {
        cover = with
        moveTo(COVERED_X)
        frame()
        frame()
    }

    private fun moveTo(x: Float, y: Float = HEIGHT / 2f) {
        ImGui.getIO().addMousePosEvent(x, y)
        input.mouseListener.mousePosCallback(0L, x.toDouble(), y.toDouble())
        frame()
        frame()
    }

    private fun button(button: Int, down: Boolean) {
        ImGui.getIO().addMouseButtonEvent(button, down)
        input.mouseListener.mouseButtonCallback(0L, button, if (down) KeyAction.PRESS else KeyAction.RELEASE, 0)
        frame()
    }

    private fun useMove() = apply {
        tool = { move.update(listOf(behind), camera.camera, camera.transform.translation) }
    }

    private val place get() = Vector3f(behind.transform().translation)

    private fun GameObject.transform() = components.filterIsInstance<Transform>().single()

    @ParameterizedTest
    @EnumSource(Cover::class)
    fun Click_OnWhatCoversTheView_KeepsTheSelection(with: Cover) {
        tool = { select.update(scene) }
        cover(with)

        button(MouseButtons.LEFT, true)
        button(MouseButtons.LEFT, false)

        assertSame(before, scene.selectedGameObject)
    }

    @Test
    fun Click_OnTheUncoveredPartOfTheView_StillSelects() {
        tool = { select.update(scene) }
        cover(Cover.WINDOW)
        moveTo(200f)

        button(MouseButtons.LEFT, true)

        assertSame(behind, scene.selectedGameObject)
    }

    @Test
    fun Click_InTheViewWithAMenuOpen_OnlyClosesTheMenu() {
        tool = { select.update(scene) }
        cover(Cover.MENU_OF_THE_VIEW)
        moveTo(200f)

        button(MouseButtons.LEFT, true)
        button(MouseButtons.LEFT, false)
        assertSame(before, scene.selectedGameObject)

        button(MouseButtons.LEFT, true)
        assertSame(behind, scene.selectedGameObject)
    }

    @ParameterizedTest
    @EnumSource(Cover::class)
    fun Drag_OnWhatCoversTheGizmo_LeavesTheObject(with: Cover) {
        useMove().cover(with)

        button(MouseButtons.LEFT, true)
        moveTo(COVERED_X + 100f)

        assertEquals(Vector3f(), place)
    }

    @ParameterizedTest
    @EnumSource(Handles::class)
    fun Drag_ThatStartedInAWindow_NeverGrabsAHandleItReaches(handles: Handles) {
        use(handles)
        cover(Cover.WINDOW)
        button(MouseButtons.LEFT, true)
        cover = null
        for (step in 1..30) moveTo(COVERED_X + step * 10f, HEIGHT / 2f - step * 6f)

        assertNotMoved()
    }

    @ParameterizedTest
    @EnumSource(Handles::class)
    fun Drag_ThatStartedBesideTheHandles_NeverGrabsAHandleItReaches(handles: Handles) {
        use(handles)
        moveTo(200f)
        button(MouseButtons.LEFT, true)
        for (step in 1..60) moveTo(200f + step * 20f)

        assertNotMoved()
    }

    private fun use(handles: Handles) {
        val eye = camera.transform.translation
        tool = {
            when (handles) {
                Handles.MOVE -> move.update(listOf(behind), camera.camera, eye)
                Handles.ROTATE -> rotate.update(listOf(behind), camera.camera, eye)
                Handles.SCALE -> scale.update(listOf(behind), camera.camera, eye)
            }
        }
    }

    private fun assertNotMoved() {
        val transform = behind.transform()
        assertEquals(Vector3f(), transform.translation)
        assertEquals(Vector3f(), transform.rotation)
        assertEquals(Vector3f(1f), transform.scale)
    }

    @Test
    fun Drag_OfAHandleInTheView_KeepsGoingOverAWindow() {
        useMove().cover(null)
        button(MouseButtons.LEFT, true)
        cover = Cover.WINDOW
        moveTo(COVERED_X + 100f)
        val first = place
        moveTo(COVERED_X + 200f)

        assertNotEquals(Vector3f(), first)
        assertNotEquals(first, place)
    }

    @ParameterizedTest
    @EnumSource(Cover::class)
    fun WheelAndMiddleDrag_OnWhatCoversTheView_LeaveTheCamera(with: Cover) {
        cover(with)
        val zoom = camera.camera.zoom

        input.mouseListener.mouseScrollCallback(0L, 0.0, 3.0)
        frame()
        button(MouseButtons.MIDDLE, true)
        moveTo(COVERED_X + 50f)
        moveTo(200f)
        moveTo(300f)

        assertEquals(zoom, camera.camera.zoom)
        assertEquals(Vector3f(), camera.transform.rotation)
    }

    @Test
    fun MiddleDrag_ThatBeganInTheView_KeepsTurningTheCameraOverAWindow() {
        cover(Cover.WINDOW)
        moveTo(COVER_X - 100f)
        button(MouseButtons.MIDDLE, true)
        moveTo(COVERED_X)
        val turned = camera.transform.rotation.y
        moveTo(COVERED_X + 50f)

        assertNotEquals(0f, turned)
        assertNotEquals(turned, camera.transform.rotation.y)
    }

    private companion object {
        const val WIDTH = 1600f
        const val HEIGHT = 1000f
        const val COVER_X = 700f
        const val COVER_WIDTH = 500f
        const val COVERED_X = WIDTH / 2f
        const val DISTANCE = 10f
        const val VIEW_FLAGS = ImGuiWindowFlags.NoDecoration or
            ImGuiWindowFlags.NoBringToFrontOnFocus or ImGuiWindowFlags.NoMove
    }
}

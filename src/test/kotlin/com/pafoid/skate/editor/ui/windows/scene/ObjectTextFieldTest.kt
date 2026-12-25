package com.pafoid.skate.editor.ui.windows.scene

import com.pafoid.skate.editor.imgui.ImGuiTestHarness
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.systems.SceneObjects
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import imgui.ImGui
import imgui.flag.ImGuiKey
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension

class ObjectTextFieldTest {
    @JvmField
    @RegisterExtension
    val imGuiContext = ImGuiTestHarness.PerTest(themes = false)

    private val logger = LoggerService().apply { consoleSink = { _, _ -> } }
    private val strings = StringManager(logger, "en").apply { assertTrue(loadStrings(Assets.Strings.EDITOR_STRINGS)) }
    private val events = EventSystem()
    private val undo = UndoRedoManager(events, logger)
    private val scene = Scene("main")
    private val ammo = GameObject("MyAmmo")
    private val other = GameObject("Other").apply { tag = "Kept" }
    private val field = TagField(strings)
    private val nameField = NameField(strings)
    private var shown: GameObject = ammo
    private var center = 0f to 0f
    private var nameCenter = 0f to 0f

    @BeforeEach
    fun setup() {
        scene.addChild(ammo)
        scene.addChild(other)
        val engine = mockk<Engine>(relaxed = true) {
            every { stringManager } returns strings
            every { eventSystem } returns events
            every { logger } returns this@ObjectTextFieldTest.logger
            every { sceneManager.currentScene } returns scene
        }
        val session = EditorSession(engine, mockk(relaxed = true), undo)
        EditorViews.objects = SceneObjects(session, mockk(relaxed = true), { null })
        repeat(2) { frame() }
    }

    @AfterEach
    fun teardown() = EditorViews.reset()

    private fun frame() = ImGuiTestHarness.frame {
        ImGui.setNextWindowPos(20f, 20f)
        ImGui.setNextWindowSize(480f, 300f)
        ImGui.begin("tag")
        nameField.leaveUnless(shown, scene)
        field.leaveUnless(shown, scene)
        nameField.render(shown)
        nameCenter = itemCenter()
        field.render(shown)
        center = itemCenter()
        ImGui.end()
    }

    private fun itemCenter() = (ImGui.getItemRectMinX() + ImGui.getItemRectMaxX()) / 2f to
        (ImGui.getItemRectMinY() + ImGui.getItemRectMaxY()) / 2f

    private fun clickAt(x: Float, y: Float) {
        val io = ImGui.getIO()
        io.addMousePosEvent(x, y)
        frame()
        io.addMouseButtonEvent(0, true)
        frame()
        io.addMouseButtonEvent(0, false)
        frame()
    }

    private fun type(text: String) {
        clickAt(center.first, center.second)
        text.forEach { ImGui.getIO().addInputCharacter(it.code) }
        repeat(2) { frame() }
        assertEquals("", ammo.tag, "nothing is set while typing")
    }

    private fun typeName(text: String) {
        clickAt(nameCenter.first, nameCenter.second)
        text.forEach { ImGui.getIO().addInputCharacter(it.code) }
        repeat(2) { frame() }
        assertEquals("MyAmmo", ammo.name, "nothing is set while typing")
    }

    @Test
    fun NameField_ClickElsewhereKeepsTheName() {
        typeName("Crate")
        clickAt(900f, 700f)

        assertEquals("Crate", ammo.name)
        assertEquals(1, undo.getUndoCount())
        undo.undo()
        assertEquals("MyAmmo", ammo.name)
    }

    @Test
    fun NameField_SelectingAnotherObjectKeepsTheNameOfTheEditedOne() {
        typeName("Crate")
        shown = other
        repeat(3) { frame() }

        assertEquals("Crate", ammo.name)
        assertEquals("Other", other.name)
        assertEquals(1, undo.getUndoCount())
    }

    @Test
    fun NameField_EscapeAndABlankNameChangeNothing() {
        typeName("Crate")
        ImGui.getIO().addKeyEvent(ImGuiKey.Escape, true)
        repeat(2) { frame() }
        ImGui.getIO().addKeyEvent(ImGuiKey.Escape, false)
        repeat(2) { frame() }
        assertEquals("MyAmmo", ammo.name)

        typeName(" ")
        clickAt(900f, 700f)
        assertEquals("MyAmmo", ammo.name)
        assertEquals(0, undo.getUndoCount())
    }

    @Test
    fun TagField_EnterSetsTheTagAsOneUndoStep() {
        type("AmmoWidget")
        ImGui.getIO().addKeyEvent(ImGuiKey.Enter, true)
        repeat(2) { frame() }

        assertEquals("AmmoWidget", ammo.tag)
        assertEquals(1, undo.getUndoCount())
        undo.undo()
        assertEquals("", ammo.tag)
    }

    @Test
    fun TagField_ClickElsewhereSetsTheTag() {
        type("AmmoWidget")
        clickAt(900f, 700f)

        assertEquals("AmmoWidget", ammo.tag)
        assertEquals(1, undo.getUndoCount())
    }

    @Test
    fun TagField_SelectingAnotherObjectSetsTheTagOfTheEditedOne() {
        type("AmmoWidget")
        shown = other
        repeat(3) { frame() }

        assertEquals("AmmoWidget", ammo.tag)
        assertEquals("Kept", other.tag)
        assertEquals(1, undo.getUndoCount())
    }

    @Test
    fun TagField_AnObjectRemovedWhileTypingIsNotChanged() {
        type("AmmoWidget")
        scene.removeChild(ammo)
        shown = other
        repeat(3) { frame() }

        assertEquals("", ammo.tag)
        assertEquals(0, undo.getUndoCount())
    }
}

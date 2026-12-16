package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.commands.objects.EditComponentFieldsCommand
import com.pafoid.skate.editor.imgui.ImGuiTestHarness
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.components.ActionValue
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import imgui.ImGui
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class InputStateListEditorRenderTest {
    private val input = InputStateComponent()
    private val tracker = InspectorEditTracker { 0L }
    private val edits = ArrayList<InspectorEditTracker.Edit>()
    private var playing = false
    private lateinit var engine: Engine

    @BeforeEach
    fun setup() {
        val io = ImGuiTestHarness.open(theme = "dark")
        val strings = mockk<StringManager>(relaxed = true)
        every { strings.getString(any()) } answers { firstArg<String>().substringAfterLast('.') }
        every { strings.getString(any(), *anyVararg()) } answers { firstArg<String>().substringAfterLast('.') }
        engine = mockk(relaxed = true) {
            every { stringManager } returns strings
            every { sceneManager.currentScene?.isRunning } answers { playing }
        }
        StringListEditor.lastRects.clear()
        frames()
    }

    @AfterEach
    fun teardown() {
        ImGuiTestHarness.close()
    }

    private fun frames(n: Int = 3) = repeat(n) {
        var active = false
        ImGuiTestHarness.windowFrame("Inspector", 20f, 20f, width = 500f, height = 700f) {
            tracker.track(input) { input.imgui(engine) }
            active = ImGui.isAnyItemActive()
        }
        edits += tracker.settle(active)
    }

    private fun rect(key: String) = StringListEditor.lastRects[key] ?: error("$key not drawn; drawn: ${StringListEditor.lastRects.keys}")

    private fun click(key: String) {
        val r = rect(key)
        val io = ImGui.getIO()
        io.addMousePosEvent((r[0] + r[2]) / 2f, (r[1] + r[3]) / 2f)
        frames(1)
        io.addMouseButtonEvent(0, true)
        frames(1)
        io.addMouseButtonEvent(0, false)
        frames(2)
    }

    private fun type(list: String, index: Int, text: String) {
        click("$list.$index.value")
        ImGui.getIO().addInputCharactersUTF8(text)
        frames(2)
        val io = ImGui.getIO()
        io.addMousePosEvent(1200f, 900f)
        frames(1)
        io.addMouseButtonEvent(0, true)
        frames(1)
        io.addMouseButtonEvent(0, false)
        frames(2)
    }

    @Test
    fun InputStateLists_AddTypeReorderRemoveThenUndo() {
        click("actionBindings.header")
        click("actionBindings.add")
        assertEquals(listOf(""), input.actionBindings, "add works on the read-only emptyList() default")
        type("actionBindings", 0, "jump")
        click("actionBindings.add")
        type("actionBindings", 1, "crouch")
        assertEquals(listOf("jump", "crouch"), input.actionBindings)
        click("actionBindings.0.down")
        assertEquals(listOf("crouch", "jump"), input.actionBindings)
        click("actionBindings.1.up")
        assertEquals(listOf("jump", "crouch"), input.actionBindings)
        click("actionBindings.0.remove")
        assertEquals(listOf("crouch"), input.actionBindings)

        click("contexts.header")
        click("contexts.add")
        type("contexts", 0, "vehicle")
        assertEquals(listOf("vehicle"), input.contexts)

        val fieldEdits = edits.flatMap { e -> e.changes.map { (f, c) -> EditComponentFieldsCommand(e.component, mapOf(f to c)) } }
        assertEquals(9, fieldEdits.size, "add, type, add, type, down, up, remove, then add and type for contexts")
        fieldEdits.asReversed().forEach { it.undo() }
        assertEquals(emptyList<String>(), input.actionBindings)
        assertEquals(emptyList<String>(), input.contexts)
    }

    @Test
    fun InputStateActions_ShowLiveInPlayWithoutEditing() {
        playing = true
        input.actionBindings = listOf("jump")
        input.sampled["jump"] = ActionValue().also { it.set(true, true, false, 1f) }
        frames()
        assertTrue(edits.isEmpty(), "drawing the live actions records no edit")
        assertEquals(listOf("jump"), input.actionBindings)
    }
}

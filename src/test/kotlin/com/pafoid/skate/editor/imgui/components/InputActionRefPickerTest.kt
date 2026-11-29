package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.ImGuiStyleManager
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.loadFonts
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.ui.handlers.ComponentFieldActionHandler
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.CameraCycleComponent
import com.pafoid.skate.engine.ecs.systems.InputSystem
import com.pafoid.skate.engine.gameplay.camera.CameraCycle
import com.pafoid.skate.engine.input.ActionDefinition
import com.pafoid.skate.engine.input.ActionOrigin
import com.pafoid.skate.engine.input.InputContext
import com.pafoid.skate.engine.input.ProjectActionSet
import com.pafoid.skate.engine.input.ProjectContext
import imgui.ImGui
import imgui.assertion.ImAssertCallback
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** EDT-119: review of INP-12's input action picker (translated group headers, tooltips, the pick as one undo step). */
class InputActionRefPickerTest {

    // --- labels ---

    @Test
    fun Entries_ShowTheTranslatedContextAndCategory_LikeKeyBindings() {
        val fr = mapOf(
            "lbl.keybindings.context.gameplay" to "Jeu",
            "lbl.keybindings.category.camera" to "Caméra",
        )
        val project = ProjectActionSet(contexts = listOf(ProjectContext("vehicle", name = "Véhicule")))
        val defs = listOf(
            ActionDefinition(CameraCycle.ACTION, InputContext.GAMEPLAY, "Camera"),
            ActionDefinition("horn", InputContext("vehicle"), "Sound", origin = ActionOrigin.PROJECT),
            ActionDefinition("other", InputContext("unknown_ctx"), "Misc"),
        )
        val entries = InputActionRefs.entries(defs, fr::get, project).associateBy { it.id }

        assertEquals("Jeu", entries.getValue(CameraCycle.ACTION).contextLabel, "built-in context: its translation, not `gameplay`")
        assertEquals("Jeu / Caméra", entries.getValue(CameraCycle.ACTION).where)
        assertEquals("Véhicule", entries.getValue("horn").contextLabel, "project context: its name")
        assertEquals("Sound", entries.getValue("horn").categoryLabel, "untranslated category: as written")
        assertEquals("unknown_ctx", entries.getValue("other").contextLabel, "nothing known: the id")
    }

    // --- the human's path: open the field's combo in the inspector, click an action, undo ---

    private val asserts = mutableListOf<String>()
    private val logger = LoggerService().apply { consoleSink = { _, _ -> } }
    private val strings = StringManager(logger)

    @AfterEach
    fun teardown() {
        MImGui.strings = null
    }

    @Test
    fun PickingAnActionInTheInspector_SetsTheField_AndUndoRestoresIt() {
        val events = EventSystem()
        val undo = UndoRedoManager(events, logger)
        ComponentFieldActionHandler(events, undo)
        val input = InputSystem(mockk(relaxed = true), mockk(relaxed = true))
        CameraCycle.bindDefaults(input.actionMap)
        input.actionMap.define(ActionDefinition("jump", InputContext.GAMEPLAY, "Movement"))
        val engine = mockk<Engine>(relaxed = true) {
            every { stringManager } returns strings
            every { eventSystem } returns events
            every { logger } returns this@InputActionRefPickerTest.logger
            every { systemManager.systems } returns listOf(input)
        }
        // The default skate scene's camera rig (MainScene): its cycle action is the field the human edits.
        val cycle = CameraCycleComponent()
        GameObject("Third Person Camera").addComponent(cycle)
        assertEquals(CameraCycle.ACTION, cycle.actionId)

        MImGui.strings = strings
        ImGui.createContext()
        ImGui.setAssertCallback(object : ImAssertCallback() {
            override fun imAssertCallback(assertion: String, line: Int, file: String) {
                asserts += "$assertion ($file:$line)"
            }
        })
        try {
            val io = ImGui.getIO()
            io.iniFilename = null
            io.loadFonts(javaClass.getResourceAsStream(Assets.Fonts.FONTS_FILE)!!.readAllBytes())
            io.setDisplaySize(1280f, 900f)
            io.deltaTime = 1f / 60f
            ImGuiStyleManager.invalidate()
            ImGuiStyleManager.sync("dark")
            fun frame() {
                ImGui.newFrame()
                ImGui.setNextWindowPos(20f, 20f)
                ImGui.setNextWindowSize(520f, 800f)
                ImGui.begin("Properties##action_ref_probe")
                cycle.imgui(engine)
                ImGui.end()
                ImGui.render()
            }
            fun click(rect: FloatArray) {
                io.addMousePosEvent((rect[0] + rect[2]) / 2f, (rect[1] + rect[3]) / 2f)
                frame()
                io.addMouseButtonEvent(0, true)
                frame()
                io.addMouseButtonEvent(0, false)
                frame()
            }

            InputActionRefPicker.lastCombo = null
            repeat(2) { frame() }
            val combo = InputActionRefPicker.lastCombo
            assertNotNull(combo, "the action field draws its picker")
            click(combo!!)
            frame()
            val jump = InputActionRefPicker.lastRows["jump"]
            assertNotNull(jump, "the open combo lists the map's actions: ${InputActionRefPicker.lastRows.keys}")
            assertTrue(CameraCycle.ACTION in InputActionRefPicker.lastRows, "and the current one")
            // Gameplay, then the UI navigation actions every map has; no translation tables are loaded, so the ids.
            assertEquals(listOf("gameplay", "ui"), InputActionRefPicker.lastHeaders)
            click(jump!!)
            frame()
        } finally {
            ImGui.destroyContext()
        }

        assertTrue(asserts.isEmpty(), "ImGui asserts: $asserts")
        assertEquals("jump", cycle.actionId, "the click set the field")
        assertEquals(1, undo.getUndoCount(), "one undo step")
        undo.undo()
        assertEquals(CameraCycle.ACTION, cycle.actionId, "undo restores the previous action")
    }
}
